package app.karaage.wallpaper.render.texture

import app.karaage.wallpaper.scene.SceneDocument
import java.util.concurrent.atomic.AtomicInteger

class Texture(
    val id: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val bytes: Long,
    val opaque: Boolean = false,
    val reduced: Boolean = false,
    val crop: FloatArray? = null,
    val tiles: TileMap? = null,
    val width: Int = 0,
    val height: Int = 0,
    val mipmapped: Boolean = false,
)

class Strip {
    private val tried = AtomicInteger()

    @Volatile
    private var useful = false

    val isWorthTrimming: Boolean get() = useful || tried.get() < TRIES

    fun note(trimmed: Boolean) {
        if (trimmed) useful = true
        tried.incrementAndGet()
    }

    private companion object {
        const val TRIES = 6
    }
}

class Known(val width: Int, val height: Int, val crop: IntArray?, val tiles: TileMap)

class Slot(internal val document: SceneDocument, internal val source: String) {
    var texture: Texture? = null
        internal set
    internal var pinned = false
    internal var pending = false
    internal var failed = false
    internal var shown = false
    internal var width = 0f
    internal var height = 0f
    internal var lastUse = 0L

    @Volatile
    internal var known: Known? = null

    val isResolved: Boolean get() = texture != null || failed
}
