package app.karaage.wallpaper.render

import android.graphics.Bitmap
import android.os.SystemClock
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.render.gl.Egl
import app.karaage.wallpaper.scene.WallpaperScene

object Thumbnails {
    private const val TIMEOUT_MS = 20_000L

    fun render(scene: WallpaperScene, width: Int, height: Int, scenes: List<Scene>, time: Double = 2.0): List<Bitmap> {
        val egl = Egl()
        try {
            val renderer = SceneRenderer(scene)
            try {
                renderer.resize(width, height)
                val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
                while (!renderer.isReady() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(10)
                return scenes.map {
                    renderer.moveTo(it, false, time, animated = false)
                    renderer.snapshot(width, height, time)
                }
            } finally {
                renderer.release()
            }
        } finally {
            egl.release()
        }
    }
}
