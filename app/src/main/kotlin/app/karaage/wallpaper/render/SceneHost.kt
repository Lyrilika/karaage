package app.karaage.wallpaper.render

import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Surface
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.format.TendiesPackage
import app.karaage.wallpaper.library.Pacing
import app.karaage.wallpaper.render.gl.Egl
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max

class SceneHost(name: String, private val display: () -> Display?) {
    private val thread = HandlerThread(name, Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val choreographer by lazy { Choreographer.getInstance() }
    private val frame = Choreographer.FrameCallback { onFrame(it) }
    private var egl: Egl? = null
    private var renderer: SceneRenderer? = null
    private var file: File? = null
    private var width = 0
    private var height = 0
    private var visible = false
    private var scheduled = false
    private var dirty = true
    private var ready = false
    private var dark = false
    private var target = Scene.LOCKED
    private var waiting: Scene? = null
    private var origin = System.nanoTime()
    private var lastTick = 0L
    private var failures = 0
    private var healthyFrames = 0
    private var idleInterval = 1_000_000_000L / 60
    private var rate = 60
    private var saving = false
    private var panelRate = 0f
    private var uneven = false
    private var paced = false
    private var due = 0L
    private var requested = 0f
    private var drawnFrames = 0L
    private var lastChange = 0.0
    private var resting = false

    @Volatile
    var onFirstFrame: (() -> Unit)? = null

    @Volatile
    var onTick: (() -> Unit)? = null

    private fun now(): Double = (System.nanoTime() - origin) / 1e9

    private inline fun post(crossinline block: () -> Unit) {
        handler.post {
            try {
                block()
            } catch (e: Exception) {
                Log.e(TAG, "Render failure", e)
            }
        }
    }

    fun load(next: File?) = post {
        if (next == file && renderer != null) return@post
        file = next
        failures = 0
        open()
        invalidate()
    }

    private fun open() {
        renderer?.release()
        renderer = null
        ready = false
        val source = file ?: return
        runCatching { TendiesPackage.load(source) }
            .onFailure { Log.e(TAG, "Cannot load the wallpaper", it) }
            .onSuccess { scene ->
                if (egl == null) egl = Egl().also { created -> surface?.let(created::attach) }
                origin = System.nanoTime()
                lastChange = 0.0
                waiting = null
                renderer = SceneRenderer(scene).also { it.moveTo(target, dark, 0.0, false) }
            }
    }

    private fun recover() {
        runCatching { renderer?.release() }
        renderer = null
        runCatching { egl?.release() }
        egl = null
        healthyFrames = 0
        if (++failures > MAX_FAILURES) return
        handler.postDelayed(
            {
                try {
                    if (egl == null && renderer == null) {
                        open()
                        invalidate()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Recovery failed", e)
                    recover()
                }
            },
            RETRY_MS * failures,
        )
    }

    fun trim() = post { renderer?.trim() }

    private var surface: Surface? = null

    fun attach(next: Surface) = post {
        surface = next
        requested = 0f
        if (egl == null) egl = Egl()
        egl?.attach(next)
        if (renderer == null && file != null) {
            failures = 0
            open()
        }
        invalidate()
    }

    fun resize(w: Int, h: Int) = post {
        width = w
        height = h
        invalidate()
    }

    fun detach() {
        val latch = CountDownLatch(1)
        val accepted = handler.post {
            try {
                surface = null
                egl?.detach()
            } catch (e: Exception) {
                Log.e(TAG, "Detach failed", e)
            } finally {
                latch.countDown()
            }
        }
        if (accepted) latch.await(2, TimeUnit.SECONDS)
    }

    fun setVisible(next: Boolean) = post {
        if (BuildFlags.LOG && visible && !next) Log.d(TAG, "${thread.name} hidden after $drawnFrames frames")
        visible = next
        if (next) {
            waiting?.let { renderer?.moveTo(it, dark, now(), ready) }
            waiting = null
            invalidate()
        }
    }

    fun setPacing(pacing: Pacing) = post {
        rate = pacing.rate.coerceIn(10, 240)
        saving = pacing.saving
        val modes = Pacing.modes(display())
        panelRate = pacing.panelRate(modes)
        uneven = pacing.isUneven(modes)
        idleInterval = 1_000_000_000L / rate
        invalidate()
    }

    private fun requestDisplayRate(smooth: Boolean) {
        val wanted = if (smooth) panelRate else 0f
        val target = surface ?: return
        if (wanted == requested || !target.isValid) return
        requested = wanted
        runCatching { target.setFrameRate(wanted, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
    }

    fun setDark(next: Boolean) = post {
        if (dark == next) return@post
        dark = next
        renderer?.moveTo(target, dark, now(), visible)
        wake()
    }

    fun moveTo(next: Scene, animated: Boolean) = post {
        if (BuildFlags.LOG) Log.d(TAG, "${thread.name} scene $target -> $next animated=$animated visible=$visible")
        target = next
        if (animated && !visible) {
            waiting = next
            return@post
        }
        waiting = null
        renderer?.moveTo(next, dark, now(), animated && ready)
        wake()
    }

    fun setTilt(x: Float, y: Float) = post {
        val current = renderer ?: return@post
        if (current.tiltX == x && current.tiltY == y) return@post
        current.tiltX = x
        current.tiltY = y
        if (!scheduled || resting) wake()
    }

    fun release() {
        detach()
        post {
            try {
                stop()
                failures = MAX_FAILURES
                renderer?.release()
                renderer = null
                egl?.release()
                egl = null
            } finally {
                thread.quitSafely()
            }
        }
    }

    private fun invalidate() {
        dirty = true
        wake()
    }

    private fun wake() {
        stop()
        schedule()
    }

    private fun stop() {
        if (!scheduled) return
        scheduled = false
        choreographer.removeFrameCallback(frame)
    }

    private fun schedule(interval: Long = 0) {
        if (scheduled || !visible || egl?.hasWindow != true || width == 0) return
        scheduled = true
        paced = uneven && interval == idleInterval
        val next = if (paced) due - DUE_SLACK else lastTick + interval - FRAME_SLACK
        val delay = if (interval > 0) (next - System.nanoTime()) / 1_000_000 else 0
        if (delay >= WORTH_SLEEPING_MS) choreographer.postFrameCallbackDelayed(frame, delay) else choreographer.postFrameCallback(frame)
    }

    private fun onFrame(vsync: Long) {
        scheduled = false
        if (!visible || egl?.hasWindow != true) return
        if (paced && vsync < due - DUE_SLACK) {
            schedule(idleInterval)
            return
        }
        due = due.coerceIn(vsync - idleInterval, vsync + DUE_SLACK) + idleInterval
        try {
            onTick?.invoke()
            render(vsync)
        } catch (e: Exception) {
            Log.e(TAG, "Render failure", e)
            recover()
        }
    }

    private fun render(vsync: Long) {
        val current = renderer
        if (current == null) {
            if (dirty && file == null) {
                dirty = false
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glClearColor(0f, 0f, 0f, 1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                egl?.swap()
            }
            return
        }
        lastTick = vsync
        current.resize(width, height)
        if (!ready) {
            if (!current.isReady()) {
                schedule()
                return
            }
            ready = true
        }
        val time = max(0L, vsync - origin) / 1e9
        val transitioning = current.isTransitioning(time)
        val changed = current.update(time)
        if (changed || dirty || transitioning || current.isLoading) lastChange = time
        if (changed || dirty) {
            current.render()
            check(egl?.swap() == true) { "Cannot present the frame" }
            dirty = false
            drawnFrames++
            if (++healthyFrames > HEALTHY_FRAMES) failures = 0
            onFirstFrame?.let {
                onFirstFrame = null
                it()
            }
        }
        val idle = time - lastChange > current.cycle * 2 + SETTLE
        val smooth = transitioning || current.smooth && !idle
        resting = idle && current.animates
        requestDisplayRate(smooth)
        when {
            transitioning -> schedule(if (saving) idleInterval else 0)
            resting -> schedule(WATCH_INTERVAL)
            current.smooth -> schedule(idleInterval)
            current.animates || current.isLoading -> schedule(max(idleInterval, STEPPED_INTERVAL))
        }
    }

    private companion object {
        const val TAG = "KaraageScene"
        const val FRAME_SLACK = 3_000_000L
        const val DUE_SLACK = 1_000_000L
        const val WORTH_SLEEPING_MS = 6L
        const val SETTLE = 1.0
        const val WATCH_INTERVAL = 250_000_000L
        const val STEPPED_INTERVAL = 1_000_000_000L / 60
        const val MAX_FAILURES = 4
        const val HEALTHY_FRAMES = 300
        const val RETRY_MS = 250L
    }
}

object BuildFlags {
    val LOG = app.karaage.wallpaper.BuildConfig.DEBUG
}
