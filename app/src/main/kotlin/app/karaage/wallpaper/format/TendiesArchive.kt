package app.karaage.wallpaper.format

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

class ImportException(message: String) : Exception(message)

object TendiesArchive {
    const val MAX_ENTRIES = 5_000
    const val MAX_ENTRY_BYTES = 200L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 700L * 1024 * 1024
    private const val RESERVED_BYTES = 100L * 1024 * 1024
    private val allowed = setOf("plist", "caml", "xml", "png", "jpg", "jpeg", "webp", "gif", "heic", "heif", "bmp")

    class Limits(
        val entries: Int = MAX_ENTRIES,
        val entryBytes: Long = MAX_ENTRY_BYTES,
        val totalBytes: Long = MAX_TOTAL_BYTES,
    )

    fun extract(source: InputStream, destination: File, limits: Limits = Limits()) {
        val root = destination.canonicalFile
        root.mkdirs()
        val archive = File.createTempFile("package", ".zip", root)
        try {
            source.use { input -> archive.outputStream().use { copy(input, it, limits.totalBytes) } }
            ZipFile(archive).use { unpack(it, root, limits) }
        } catch (_: ZipException) {
            throw ImportException("This is not a valid .tendies package")
        } finally {
            archive.delete()
        }
    }

    private fun unpack(zip: ZipFile, root: File, limits: Limits) {
        if (zip.size() == 0) throw ImportException("This is not a .tendies package")
        if (zip.size() > limits.entries) throw ImportException("The package has too many files")
        val expected = zip.entries().asSequence().filter { isUseful(it.name) }.sumOf { it.size.coerceIn(0, limits.entryBytes) }
        if (expected > limits.totalBytes) throw ImportException("The package is too large when unpacked")
        if (expected > root.usableSpace - RESERVED_BYTES) throw ImportException("There is not enough free space for this wallpaper")
        var left = limits.totalBytes
        for (entry in zip.entries()) {
            val target = resolve(root, entry)
            if (entry.isDirectory || !isUseful(entry.name)) continue
            target.parentFile?.mkdirs()
            if (target.exists()) throw ImportException("The package contains duplicate files")
            left -= zip.getInputStream(entry).use { input ->
                target.outputStream().use { copy(input, it, minOf(left, limits.entryBytes)) }
            }
        }
    }

    private fun copy(input: InputStream, output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(64 * 1024)
        var written = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return written
            written += read
            if (written > limit) throw ImportException("The package is too large when unpacked")
            output.write(buffer, 0, read)
        }
    }

    private fun isUseful(name: String): Boolean {
        val file = name.substringAfterLast('/')
        if (name.startsWith("__MACOSX/") || file.startsWith("._")) return false
        return file.substringAfterLast('.', "").lowercase() in allowed
    }

    private fun resolve(root: File, entry: ZipEntry): File {
        val name = entry.name
        if (name.isEmpty() || '\u0000' in name || '\\' in name || name.startsWith("/") ||
            name.split('/').any { it == ".." }
        ) {
            throw ImportException("The package contains an unsafe path")
        }
        val target = File(root, name).canonicalFile
        if (target != root && !target.path.startsWith(root.path + File.separator)) {
            throw ImportException("The package contains an unsafe path")
        }
        return target
    }
}
