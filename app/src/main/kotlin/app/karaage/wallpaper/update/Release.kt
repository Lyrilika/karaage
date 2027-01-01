package app.karaage.wallpaper.update

import org.json.JSONObject

data class Release(val version: Version, val address: String, val size: Long, val sha256: String) {
    companion object {
        const val LATEST = "https://api.github.com/repos/Lyrilika/karaage/releases/latest"
        private const val DOWNLOADS = "https://github.com/Lyrilika/karaage/releases/download/"
        private const val FILE = "Karaage.apk"
        private const val MAX_SIZE = 100L * 1024 * 1024
        private val DIGEST = Regex("sha256:([0-9a-f]{64})")

        fun parse(text: String): Release? {
            val release = JSONObject(text)
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
            val tag = release.optString("tag_name")
            val version = Version.parse(tag) ?: return null
            val assets = release.optJSONArray("assets") ?: return null
            val asset = (0 until assets.length()).mapNotNull(assets::optJSONObject)
                .firstOrNull { it.optString("name") == FILE } ?: return null
            val digest = DIGEST.matchEntire(asset.optString("digest"))?.groupValues?.get(1) ?: return null
            val size = asset.optLong("size")
            val address = asset.optString("browser_download_url")
            if (size !in 1..MAX_SIZE || address != "$DOWNLOADS$tag/$FILE") return null
            return Release(version, address, size, digest)
        }
    }
}
