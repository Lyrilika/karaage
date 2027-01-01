package app.karaage.wallpaper.ui.preview

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import app.karaage.wallpaper.render.SceneHost

internal class SceneTexture(private val host: SceneHost) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture).also { host.attach(it) }
        host.resize(width, height)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = host.resize(width, height)

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        host.detach()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
