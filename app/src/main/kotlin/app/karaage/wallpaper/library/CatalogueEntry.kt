package app.karaage.wallpaper.library

import kotlin.random.Random

data class CatalogueEntry(
    val key: String,
    val name: String,
    val creator: String,
    val description: String,
    val file: String,
    val preview: String,
    val source: CatalogueSource,
    val order: Long,
    val award: String?,
)

enum class CatalogueOrder(val title: String, val symbol: String) {
    RANDOM("Random", "shuffle"),
    NEWEST("Newest", "arrow.up"),
    OLDEST("Oldest", "arrow.down"),
    ;

    fun arrange(entries: List<CatalogueEntry>, seed: Long): List<CatalogueEntry> = when (this) {
        RANDOM -> entries.shuffled(Random(seed))
        NEWEST -> entries.sortedByDescending { it.order }
        OLDEST -> entries.sortedBy { it.order }
    }
}

enum class CatalogueSource(val title: String, val index: String, val base: String, val page: String) {
    CAPLAYGROUND(
        "CAP",
        "https://raw.githubusercontent.com/CAPlayground/wallpapers/main/wallpapers.json",
        "https://raw.githubusercontent.com/CAPlayground/wallpapers/main/",
        "https://github.com/CAPlayground/wallpapers",
    ),
    NUGGET(
        "Nugget",
        "https://raw.githubusercontent.com/SerStars/nugget-wallpapers/main/wallpapers-custom.json",
        "https://raw.githubusercontent.com/SerStars/nugget-wallpapers/main/",
        "https://github.com/SerStars/nugget-wallpapers",
    ),
    APPLE(
        "Apple",
        "https://raw.githubusercontent.com/SerStars/nugget-wallpapers/main/wallpapers-apple.json",
        "https://raw.githubusercontent.com/SerStars/nugget-wallpapers/main/",
        "https://github.com/SerStars/nugget-wallpapers",
    ),
}
