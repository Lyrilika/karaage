package app.karaage.wallpaper.format

import app.karaage.wallpaper.scene.CamlDocument
import app.karaage.wallpaper.scene.SceneDocument
import app.karaage.wallpaper.scene.WallpaperScene
import java.io.File

object TendiesPackage {
    private val layeredKeys = listOf(
        "backgroundAnimationFileName",
        "floatingAnimationFileNameKey",
        "floatingAnimationFileName",
        "foregroundAnimationFileName",
    )

    fun wallpapers(root: File): List<File> {
        val bundles = root.walkTopDown().maxDepth(MAX_DEPTH)
            .filter { it.isDirectory && File(it, "Wallpaper.plist").isFile }
            .sortedBy { it.path }.toList()
        if (bundles.isNotEmpty()) return bundles
        return root.walkTopDown().maxDepth(MAX_DEPTH)
            .filter { it.isDirectory && it.name.endsWith(".ca") }
            .mapNotNull { it.parentFile }.distinct().sortedBy { it.path }.toList()
    }

    fun load(wallpaper: File): WallpaperScene {
        val plist = File(wallpaper, "Wallpaper.plist").takeIf { it.isFile }
            ?.let { runCatching { Plist.read(it).asDict() }.getOrNull() }
        val asset = plist?.get("assets").asDict()?.let { assets ->
            (assets["lockAndHome"] ?: assets["lock"] ?: assets.values.firstOrNull()).asDict()
        }?.let { (it["default"] ?: it["light"] ?: it.values.firstOrNull()).asDict() }
        val names = asset?.let { fields ->
            val single = fields["assetFileName"] as? String
            if (single != null) listOf(single) else layeredKeys.mapNotNull { fields[it] as? String }.distinct()
        }.orEmpty()
        val base = wallpaper.canonicalFile
        var bundles = names.map { File(base, it).canonicalFile }
            .filter { it.path.startsWith(base.path + File.separator) && it.isDirectory }
        if (bundles.isEmpty()) {
            bundles = base.listFiles().orEmpty().filter { it.isDirectory && it.name.endsWith(".ca") }.sortedBy { order(it.name) }
        }
        if (bundles.isEmpty()) {
            val still = asset?.get("fullSizeImageFileName") as? String
            val image = still?.let { File(base, it).canonicalFile }
                ?.takeIf { it.path.startsWith(base.path + File.separator) && it.isFile }
                ?: throw ImportException("This wallpaper uses artwork built into iOS, so it cannot be shown here")
            val title = (plist?.get("name") as? String).orEmpty()
            val screen = plist?.get("logicalScreenClass") as? String ?: image.name
            return WallpaperScene(title, listOf(SceneDocument(base, still(image.name, screen))))
        }
        val documents = bundles.map { bundle -> SceneDocument(bundle, readDocument(bundle)) }
        val name = (plist?.get("name") as? String).orEmpty()
        return WallpaperScene(name, documents)
    }

    private fun still(file: String, screen: String): CamlDocument {
        val size = Regex("""(\d{2,5})w-(\d{2,5})h""").find(screen)?.destructured
        val (width, height) = size?.let { (w, h) -> w.toInt() to h.toInt() } ?: (390 to 844)
        val source = file.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
        val text = """<caml><CALayer id="root" bounds="0 0 $width $height" position="${width / 2.0} ${height / 2.0}">
            <contents type="CGImage" src="$source"/></CALayer></caml>"""
        return CamlParser.parse(text.byteInputStream())
    }

    private fun order(name: String): Int = when {
        name.contains("background", ignoreCase = true) -> 0
        name.contains("floating", ignoreCase = true) -> 1
        name.contains("foreground", ignoreCase = true) -> 2
        else -> 1
    }

    private fun readDocument(bundle: File): CamlDocument {
        val root = bundle.canonicalFile
        val declared = File(root, "index.xml").takeIf { it.isFile }
            ?.let { runCatching { Plist.read(it).asDict()?.get("rootDocument") as? String }.getOrNull() }
        val file = listOfNotNull(declared, "main.caml").map { File(root, it).canonicalFile }
            .firstOrNull { it.path.startsWith(root.path + File.separator) && it.isFile }
            ?: throw ImportException("A layer bundle has no CAML document")
        if (file.length() > MAX_CAML_BYTES) throw ImportException("A CAML document is too large")
        return file.inputStream().buffered().use { CamlParser.parse(it) }
    }

    private const val MAX_DEPTH = 24
    private const val MAX_CAML_BYTES = 40L * 1024 * 1024
}
