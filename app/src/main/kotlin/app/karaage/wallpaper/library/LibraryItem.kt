package app.karaage.wallpaper.library

import java.io.File

data class LibraryItem(
    val id: String,
    val name: String,
    val creator: String?,
    val added: Long,
    val warnings: List<String>,
    val directory: File,
) {
    val scene: File get() = File(directory, "scene")
    val lockedThumbnail: File get() = File(directory, "locked.webp")
    val homeThumbnail: File get() = File(directory, "home.webp")
}
