package app.karaage.wallpaper.scene

import app.karaage.wallpaper.format.CamlParser
import java.io.File

class SceneDocument(val directory: File, val document: CamlDocument) {
    private val root = directory.canonicalFile

    val canvas: Pair<Float, Float> = run {
        val p = document.root.base
        val named = SCREEN.find(directory.name)?.destructured?.let { (w, h, scale) ->
            w.toFloat() * scale.toFloat() to h.toFloat() * scale.toFloat()
        }
        named?.takeIf { it.first > 0 && it.second > 0 && it.first <= p.width && it.second <= p.height }
            ?: (p.width to p.height)
    }

    fun file(source: String): File? {
        val file = File(root, CamlParser.cleanPath(source)).canonicalFile
        return file.takeIf { it.path.startsWith(root.path + File.separator) && it.isFile }
    }

    private companion object {
        val SCREEN = Regex("""(\d{2,4})w-(\d{2,4})h@(\d)x""")
    }
}

class WallpaperScene(val name: String, val documents: List<SceneDocument>) {
    val warnings: Set<String> = documents.flatMapTo(LinkedHashSet()) { it.document.warnings }
    val parallax: Boolean = documents.any { it.document.parallax.isNotEmpty() }
}
