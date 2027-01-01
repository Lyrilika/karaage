package app.karaage.wallpaper.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.net.Uri
import app.karaage.wallpaper.format.ImportException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Catalogue(context: Context) {
    private val cache = File(context.cacheDir, "previews").apply { mkdirs() }
    private val slots = Semaphore(4)
    private val stored = AtomicInteger()

    suspend fun load(source: CatalogueSource): List<CatalogueEntry> = withContext(Dispatchers.IO) {
        val text = open(source.index).use { String(readLimited(it, MAX_INDEX), Charsets.UTF_8) }
        parse(source, text)
    }

    suspend fun still(entry: CatalogueEntry): Bitmap? = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256").digest(entry.preview.toByteArray())
        val file = File(cache, digest.joinToString("") { "%02x".format(it) }.take(32) + ".webp")
        runCatching {
            if (file.isFile) {
                val kept = runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) }.getOrNull()
                if (kept != null) {
                    file.setLastModified(System.currentTimeMillis())
                    return@runCatching kept
                }
                file.delete()
            }
            val limit = if (entry.preview.endsWith(".png", true)) MAX_PREVIEW else STILL_BYTES
            val bytes = slots.withPermit { open(entry.preview, range = limit).use { readUpTo(it, limit) } }
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setOnPartialImageListener { true }
                val scale = STILL_WIDTH.toFloat() / info.size.width
                if (scale < 1) decoder.setTargetSize(STILL_WIDTH, maxOf(1, (info.size.height * scale).toInt()))
            }
            keep(bitmap, file)
            bitmap
        }.getOrNull()
    }

    suspend fun animated(entry: CatalogueEntry): Drawable? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = open(entry.preview).use { readLimited(it, MAX_PREVIEW) }
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_ANIMATED_SIDE) {
                    val scale = MAX_ANIMATED_SIDE.toFloat() / longest
                    decoder.setTargetSize(
                        maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()),
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun download(
        entry: CatalogueEntry,
        library: Library,
        onProgress: (Float?) -> Unit,
    ): List<LibraryItem> = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()
        val file = File.createTempFile("download", ".tendies", cache.parentFile)
        try {
            val response = open(entry.file)
            LimitedStream(response, MAX_PACKAGE).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        job.ensureActive()
                        val n = input.read(buffer, 0, buffer.size)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (response.length > 0) onProgress((done.toFloat() / response.length).coerceAtMost(1f))
                    }
                }
            }
            if (!isArchive(file)) throw ImportException("This wallpaper is no longer available in the gallery")
            onProgress(null)
            file.inputStream().use { library.import(it, entry.name + ".tendies", entry.creator.ifEmpty { null }) }
        } finally {
            file.delete()
        }
    }

    private fun isArchive(file: File): Boolean =
        file.inputStream().use { it.readNBytes(2) }.contentEquals(byteArrayOf('P'.code.toByte(), 'K'.code.toByte()))

    private fun keep(bitmap: Bitmap, file: File) {
        val draft = File.createTempFile("still", ".part", cache)
        try {
            draft.outputStream().use { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }
            draft.renameTo(file)
        } finally {
            draft.delete()
        }
        if (stored.incrementAndGet() % TRIM_EVERY == 1) trim()
    }

    private fun trim() {
        val files = cache.listFiles().orEmpty().filter { it.name.endsWith(".webp") }.sortedByDescending { it.lastModified() }
        var total = 0L
        for (file in files) {
            total += file.length()
            if (total > MAX_CACHE) file.delete()
        }
    }

    private class Response(private val connection: HttpURLConnection) : FilterInputStream(connection.inputStream) {
        val length: Long = connection.contentLengthLong

        override fun close() {
            try {
                super.close()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun open(address: String, range: Int? = null): Response {
        val url = URL(address)
        if (url.protocol != "https" || url.host !in HOSTS) throw IOException("Unexpected address")
        val connection = url.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        if (range != null) connection.setRequestProperty("Range", "bytes=0-${range - 1}")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Server answered $code")
            return Response(connection)
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    private class LimitedStream(private val source: InputStream, private var left: Long) : InputStream() {
        override fun close() = source.close()
        override fun read(): Int = source.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            source.read(b, off, len).also { if (it > 0) count(it) }

        private fun count(n: Int) {
            left -= n
            if (left < 0) throw ImportException("The download is too large")
        }
    }

    companion object {
        private val HOSTS = setOf("raw.githubusercontent.com")
        private const val MAX_INDEX = 8 * 1024 * 1024
        private const val MAX_PREVIEW = 40 * 1024 * 1024
        private const val MAX_PACKAGE = 400L * 1024 * 1024
        private const val STILL_BYTES = 700 * 1024
        private const val STILL_WIDTH = 540
        private const val MAX_ANIMATED_SIDE = 2400
        private const val MAX_CACHE = 80L * 1024 * 1024
        private const val TRIM_EVERY = 64

        fun parse(source: CatalogueSource, text: String): List<CatalogueEntry> {
            val array = if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("wallpapers")
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val file = o.optString("file").ifEmpty { o.optString("url") }
                val preview = o.optString("preview")
                if (!file.endsWith(".tendies") || preview.isEmpty()) return@mapNotNull null
                CatalogueEntry(
                    key = "${source.name}/$file",
                    name = o.optString("name").trim().ifEmpty { "Wallpaper" },
                    creator = o.optString("creator").ifEmpty { o.optString("authors") },
                    description = o.optString("description").trim(),
                    file = resolve(source, file) ?: return@mapNotNull null,
                    preview = resolve(source, preview) ?: return@mapNotNull null,
                    source = source,
                    order = o.optLong("date", o.optLong("id")),
                    award = o.optString("contest").trim().ifEmpty { null },
                )
            }.distinctBy { it.key }
        }

        private fun resolve(source: CatalogueSource, path: String): String? {
            if ("://" in path || path.startsWith("/") || path.split('/').any { it == ".." }) return null
            return source.base + Uri.encode(path, "/")
        }

        private fun readLimited(stream: InputStream, limit: Int): ByteArray {
            val bytes = readUpTo(stream, limit + 1)
            if (bytes.size > limit) throw IOException("The response is too large")
            return bytes
        }

        private fun readUpTo(stream: InputStream, limit: Int): ByteArray = stream.readNBytes(limit)
    }
}
