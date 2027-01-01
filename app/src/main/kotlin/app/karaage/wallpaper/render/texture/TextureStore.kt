package app.karaage.wallpaper.render.texture

import android.opengl.GLES30
import android.opengl.GLUtils
import android.system.Os
import android.system.OsConstants
import app.karaage.wallpaper.scene.SceneDocument
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class TextureStore {
    private class Loaded(val slot: Slot, val decoded: ImageDecoding.Decoded?)

    private val slots = HashMap<SceneDocument, HashMap<String, Slot>>()
    private val streamed = ArrayList<Slot>()
    private val ready = ConcurrentLinkedQueue<Loaded>()
    private val decoder: ExecutorService = Executors.newFixedThreadPool(3) { Thread(it, "karaage-decode") }
    private var streamedBytes = 0L
    private var clock = 0L
    private var waiting = 0

    @Volatile
    private var pinnedBytes = 0L
    private val maxSide = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0].coerceAtMost(4096)

    val isLoading: Boolean get() = waiting > 0

    fun slot(document: SceneDocument, source: String): Slot =
        slots.getOrPut(document) { HashMap() }.getOrPut(source) { Slot(document, source) }

    fun tick() {
        clock++
    }

    fun touch(slot: Slot) {
        slot.lastUse = clock
        slot.shown = true
    }

    fun request(slot: Slot, width: Float, height: Float, strip: Strip? = null) {
        if (slot.pending || slot.failed) return
        val existing = slot.texture
        if (existing != null && (!existing.reduced || width <= slot.width && height <= slot.height)) return
        slot.pending = true
        slot.width = width
        slot.height = height
        waiting++
        val pinned = slot.pinned
        decoder.execute {
            val decoded = runCatching {
                slot.document.file(slot.source)?.let { ImageDecoding.decode(it, width, height, sideLimit()) }
                    ?.let { examine(slot, it, strip.takeUnless { pinned }) }
            }.getOrNull()
            ready.add(Loaded(slot, decoded))
        }
    }

    private fun examine(slot: Slot, decoded: ImageDecoding.Decoded, strip: Strip?): ImageDecoding.Decoded {
        val width = decoded.bitmap.width
        val height = decoded.bitmap.height
        slot.known?.takeIf { it.width == width && it.height == height }?.let { known ->
            return known.crop?.let { ImageDecoding.cut(decoded, it) } ?: decoded
        }
        val result = if (strip == null || !strip.isWorthTrimming) decoded else trim(decoded, strip)
        slot.known = Known(width, height, result.box, TileMap.of(result.bitmap))
        return result
    }

    private fun trim(decoded: ImageDecoding.Decoded, strip: Strip): ImageDecoding.Decoded =
        ImageDecoding.trim(decoded).also { strip.note(it !== decoded) }

    private fun sideLimit(): Int = if (pinnedBytes > PINNED_BUDGET) CROWDED_SIDE else maxSide

    fun uploadReady() {
        while (true) {
            val loaded = ready.poll() ?: break
            waiting--
            val slot = loaded.slot
            slot.pending = false
            val decoded = loaded.decoded
            if (decoded == null) {
                if (slot.texture == null) slot.failed = true
                continue
            }
            drop(slot)
            val texture = upload(decoded, slot.pinned, slot.known?.tiles)
            decoded.bitmap.recycle()
            slot.texture = texture
            slot.shown = false
            slot.lastUse = clock
            if (slot.pinned) {
                pinnedBytes += texture.bytes
            } else {
                streamed.add(slot)
                streamedBytes += texture.bytes
            }
        }
        if (streamedBytes > STREAM_BUDGET) evict(STREAM_BUDGET)
    }

    fun trim() = evict(0)

    private fun evict(limit: Long) {
        while (streamedBytes > limit) {
            val victim = streamed.filter { it.shown && it.lastUse < clock - 1 }.maxByOrNull { it.lastUse }
                ?: streamed.filter { it.lastUse < clock - STALE_FRAMES }.minByOrNull { it.lastUse }
                ?: return
            drop(victim)
        }
    }

    private fun drop(slot: Slot) {
        val texture = slot.texture ?: return
        GLES30.glDeleteTextures(1, intArrayOf(texture.id), 0)
        slot.texture = null
        if (streamed.remove(slot)) streamedBytes -= texture.bytes else pinnedBytes -= texture.bytes
    }

    fun upload(image: ImageDecoding.Decoded, mipmaps: Boolean, tiles: TileMap? = null): Texture {
        val bitmap = image.bitmap
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        if (mipmaps) GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER,
            if (mipmaps) GLES30.GL_LINEAR_MIPMAP_LINEAR else GLES30.GL_LINEAR,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        val bytes = bitmap.width.toLong() * bitmap.height * 4
        return Texture(
            id[0], image.sourceWidth, image.sourceHeight, if (mipmaps) bytes * 4 / 3 else bytes,
            tiles?.isOpaque == true, image.reduced, image.crop, tiles, bitmap.width, bitmap.height, mipmaps,
        )
    }

    fun release() {
        decoder.shutdownNow()
        for (document in slots.values) {
            for (slot in document.values) slot.texture?.let { GLES30.glDeleteTextures(1, intArrayOf(it.id), 0) }
        }
        slots.clear()
        streamed.clear()
        ready.clear()
    }

    private companion object {
        const val STALE_FRAMES = 240
        const val MEGABYTE = 1024L * 1024
        const val CROWDED_SIDE = 1024
        val MEMORY = runCatching {
            Os.sysconf(OsConstants._SC_PHYS_PAGES) * Os.sysconf(OsConstants._SC_PAGESIZE)
        }.getOrDefault(0L)
        val STREAM_BUDGET = (MEMORY / 28).coerceIn(160 * MEGABYTE, 448 * MEGABYTE)
        val PINNED_BUDGET = (MEMORY / 12).coerceIn(512 * MEGABYTE, 1024 * MEGABYTE)
    }
}
