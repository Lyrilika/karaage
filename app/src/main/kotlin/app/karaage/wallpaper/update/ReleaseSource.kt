package app.karaage.wallpaper.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class UpdateException(message: String, val isFinal: Boolean = false) : Exception(message)

object ReleaseSource {
    private val HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )
    private const val MAX_REDIRECTS = 3
    private const val MAX_INDEX = 1024 * 1024

    fun latest(): Release? = open(Release.LATEST) { connection ->
        val bytes = connection.inputStream.use { it.readNBytes(MAX_INDEX + 1) }
        if (bytes.size > MAX_INDEX) throw IOException("The response is too large")
        Release.parse(String(bytes, Charsets.UTF_8))
    }

    fun download(release: Release, file: File, onProgress: (Float) -> Unit) = open(release.address) { connection ->
        val digest = MessageDigest.getInstance("SHA-256")
        var done = 0L
        connection.inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    done += count
                    if (done > release.size) throw UpdateException("The update is damaged")
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    onProgress(done.toFloat() / release.size)
                }
            }
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if (done != release.size || sum != release.sha256) throw UpdateException("The update is damaged")
    }

    fun isTrusted(url: URL): Boolean = url.protocol == "https" && url.host in HOSTS && url.port in setOf(-1, 443)

    private fun <T> open(address: String, use: (HttpURLConnection) -> T): T {
        var url = URL(address)
        repeat(MAX_REDIRECTS + 1) {
            if (!isTrusted(url)) throw IOException("Unexpected address")
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0")
                when (val code = connection.responseCode) {
                    in 200..299 -> return use(connection)
                    HttpURLConnection.HTTP_NOT_FOUND -> throw UpdateException("No release has been published yet")
                    in 300..399 -> url = URL(url, connection.getHeaderField("Location") ?: throw IOException("No address"))
                    else -> throw IOException("Server answered $code")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}
