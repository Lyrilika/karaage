package app.karaage.wallpaper.service

import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.format.TendiesPackage
import app.karaage.wallpaper.library.Library
import app.karaage.wallpaper.library.LibraryItem
import app.karaage.wallpaper.library.Pacing
import app.karaage.wallpaper.render.BuildFlags
import app.karaage.wallpaper.render.SceneHost
import app.karaage.wallpaper.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class KaraageWallpaperService : WallpaperService() {
    private val engines = LinkedHashSet<SceneEngine>()

    override fun onCreate() {
        super.onCreate()
        Updater.get(this).schedule()
    }

    override fun onCreateEngine(): Engine = SceneEngine()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engines.forEach { it.updateTheme() }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) engines.forEach { it.trim() }
    }

    private inner class SceneEngine : Engine() {
        private val host = SceneHost("karaage-engine") { displayContext?.display }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val keyguard = getSystemService(KeyguardManager::class.java)
        private val power = getSystemService(PowerManager::class.java)
        private val handler = Handler(Looper.getMainLooper())
        private val tilt = TiltSensor(this@KaraageWallpaperService) { x, y -> host.setTilt(x, y) }
        private var scene = Scene.LOCKED
        private var usesTilt = false
        private var colors: WallpaperColors? = null
        private var visible = false

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                log("broadcast ${intent.action}")
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> go(Scene.SLEEP)
                    Intent.ACTION_USER_PRESENT -> go(Scene.HOME)
                }
            }
        }

        @Volatile
        private var lastCheck = 0L

        private val poll = object : Runnable {
            override fun run() {
                if (!visible || scene != Scene.LOCKED) return
                val recent = SystemClock.uptimeMillis() - lastCheck < POLL_MS
                if (recent || keyguard.isKeyguardLocked) {
                    handler.postDelayed(this, if (recent) BACKUP_MS else POLL_MS)
                } else {
                    unlocked()
                }
            }
        }

        private val detected = Runnable { if (visible && scene == Scene.LOCKED) unlocked() }

        private val check: () -> Unit = {
            val now = SystemClock.uptimeMillis()
            if (now - lastCheck >= CHECK_MS) {
                lastCheck = now
                if (!keyguard.isKeyguardLocked) {
                    host.onTick = null
                    handler.post(detected)
                }
            }
        }

        private fun unlocked() {
            stopPolling()
            if (keyguard.isDeviceSecure) handler.postDelayed(reveal, SECURE_REVEAL_MS) else go(Scene.HOME)
        }

        private val reveal = Runnable { if (!keyguard.isKeyguardLocked) go(Scene.HOME) else startPolling() }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            engines.add(this)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(false)
            scene = settled()
            host.moveTo(scene, animated = false)
            updateTheme()
            if (!isPreview) {
                registerReceiver(
                    receiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_USER_PRESENT)
                    },
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }
            val library = Library.get(this@KaraageWallpaperService)
            scope.launch {
                library.activeId.collectLatest { id ->
                    val item = library.item(id)
                    host.load(item?.scene)
                    usesTilt = item != null && withContext(Dispatchers.IO) {
                        runCatching { TendiesPackage.load(item.scene).parallax }.getOrDefault(false)
                    }
                    updateTilt()
                    updateColors(item)
                }
            }
            scope.launch { Pacing.watch(this@KaraageWallpaperService).collectLatest(host::setPacing) }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) = host.attach(holder.surface)

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
            host.resize(width, height)

        override fun onSurfaceDestroyed(holder: SurfaceHolder) = host.detach()

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            log("visible=$visible locked=${keyguard.isKeyguardLocked} interactive=${power.isInteractive}")
            if (visible) {
                val next = settled()
                if (scene == Scene.SLEEP && next != Scene.SLEEP) {
                    host.setVisible(true)
                    go(next)
                } else {
                    go(next, animated = false)
                    host.setVisible(true)
                }
                startPolling()
            } else {
                stopPolling()
                host.setVisible(false)
            }
            updateTilt()
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            log("command $action")
            if (!isPreview) {
                when (action) {
                    COMMAND_GOING_AWAY -> go(Scene.HOME)
                    COMMAND_APPEARING -> go(Scene.LOCKED)
                    COMMAND_GOING_TO_SLEEP -> go(Scene.SLEEP)
                    COMMAND_WAKING_UP -> go(if (keyguard.isKeyguardLocked) Scene.LOCKED else Scene.HOME)
                }
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onDestroy() {
            engines.remove(this)
            scope.cancel()
            stopPolling()
            tilt.stop()
            if (!isPreview) unregisterReceiver(receiver)
            host.release()
            super.onDestroy()
        }

        fun trim() {
            if (!visible) host.trim()
        }

        fun updateTheme() {
            val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            host.setDark(mode == Configuration.UI_MODE_NIGHT_YES)
        }

        override fun onComputeColors(): WallpaperColors? = colors

        override fun onWallpaperFlagsChanged(which: Int) {
            super.onWallpaperFlagsChanged(which)
            val library = Library.get(this@KaraageWallpaperService)
            scope.launch { updateColors(library.item(library.activeId.value)) }
        }

        private suspend fun updateColors(item: LibraryItem?) {
            val lockOnly = Build.VERSION.SDK_INT >= 34 && wallpaperFlags == WallpaperManager.FLAG_LOCK
            val image = if (lockOnly) item?.lockedThumbnail else item?.homeThumbnail
            val next = withContext(Dispatchers.IO) {
                image?.let { BitmapFactory.decodeFile(it.path) }?.let { bitmap ->
                    WallpaperColors.fromBitmap(bitmap).also { bitmap.recycle() }
                }
            }
            if (next == colors) return
            colors = next
            log("colors ${next?.primaryColor}")
            notifyColorsChanged()
        }

        private fun homeOnly(): Boolean = Build.VERSION.SDK_INT >= 34 && wallpaperFlags == WallpaperManager.FLAG_SYSTEM

        private fun settled(): Scene = when {
            isPreview -> if (homeOnly()) Scene.HOME else Scene.LOCKED
            !power.isInteractive -> Scene.SLEEP
            keyguard.isKeyguardLocked -> Scene.LOCKED
            else -> Scene.HOME
        }

        private fun go(next: Scene, animated: Boolean = true) {
            if (next == scene) return
            log("scene $scene -> $next")
            scene = next
            host.moveTo(next, animated)
            startPolling()
        }

        private fun startPolling() {
            stopPolling()
            if (isPreview || !visible || scene != Scene.LOCKED) return
            host.onTick = check
            handler.postDelayed(poll, POLL_MS)
        }

        private fun stopPolling() {
            host.onTick = null
            handler.removeCallbacks(poll)
            handler.removeCallbacks(reveal)
            handler.removeCallbacks(detected)
        }

        private fun updateTilt() {
            if (visible && usesTilt) tilt.start() else tilt.stop()
        }

        private fun log(message: String) {
            if (BuildFlags.LOG) Log.d(TAG, "$message flags=${if (Build.VERSION.SDK_INT >= 34) wallpaperFlags else -1} preview=$isPreview")
        }
    }

    private companion object {
        const val TAG = "KaraageService"
        const val CHECK_MS = 14L
        const val POLL_MS = 32L
        const val BACKUP_MS = 250L
        const val SECURE_REVEAL_MS = 80L
        const val COMMAND_GOING_AWAY = "android.wallpaper.keyguardgoingaway"
        const val COMMAND_APPEARING = "android.wallpaper.keyguardappearing"
        const val COMMAND_GOING_TO_SLEEP = "android.wallpaper.goingtosleep"
        const val COMMAND_WAKING_UP = "android.wallpaper.wakingup"
    }
}
