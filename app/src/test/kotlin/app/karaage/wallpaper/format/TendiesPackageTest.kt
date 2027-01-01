package app.karaage.wallpaper.format

import app.karaage.wallpaper.Fixtures
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TendiesPackageTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, data) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun extract(bytes: ByteArray, limits: TendiesArchive.Limits = TendiesArchive.Limits()): File {
        val target = folder.newFolder()
        TendiesArchive.extract(bytes.inputStream(), target, limits)
        return target
    }

    private val layered = """
        <plist version="1.0"><dict><key>name</key><string>Sample</string><key>assets</key><dict>
        <key>lockAndHome</key><dict><key>default</key><dict><key>type</key><string>LayeredAnimation</string>
        <key>foregroundAnimationFileName</key><string>c.ca</string>
        <key>floatingAnimationFileNameKey</key><string>a.ca</string>
        <key>backgroundAnimationFileName</key><string>b.ca</string>
        </dict></dict></dict></dict></plist>
    """.trimIndent().toByteArray()

    @Test
    fun loadsLayersInBackToFrontOrder() {
        val base = "descriptors/ID/versions/1/contents/x.wallpaper"
        val root = extract(
            zip(
                "$base/Wallpaper.plist" to layered,
                "$base/a.ca/main.caml" to Fixtures.caml().toByteArray(),
                "$base/b.ca/main.caml" to Fixtures.caml().toByteArray(),
                "$base/b.ca/assets/pic one.png" to byteArrayOf(1),
                "$base/b.ca/assets/Root_Layer.js" to "alert(1)".toByteArray(),
                "$base/c.ca/main.caml" to Fixtures.caml().toByteArray(),
                "__MACOSX/$base/._Wallpaper.plist" to byteArrayOf(0),
            ),
        )
        val bundle = TendiesPackage.wallpapers(root).single()
        val scene = TendiesPackage.load(bundle)
        assertEquals("Sample", scene.name)
        assertEquals(listOf("b.ca", "a.ca", "c.ca"), scene.documents.map { it.directory.name })
        assertTrue(scene.documents[0].file("assets/pic%20one.png")!!.isFile)
        assertNull(scene.documents[0].file("../a.ca/main.caml"))
        assertTrue(root.walk().none { it.extension == "js" || it.name.startsWith("._") })
    }

    @Test
    fun rejectsPathTraversal() {
        for (name in listOf("../evil.png", "a/../../evil.png", "/etc/evil.png", "a\\..\\evil.png")) {
            assertThrows(ImportException::class.java) { extract(zip(name to byteArrayOf(1))) }
        }
        assertFalse(File(folder.root, "evil.png").exists())
    }

    @Test
    fun rejectsOversizedContents() {
        val bomb = zip("a.png" to ByteArray(100_000), "b.png" to ByteArray(100_000))
        assertThrows(ImportException::class.java) { extract(bomb, TendiesArchive.Limits(entryBytes = 50_000)) }
        assertThrows(ImportException::class.java) { extract(bomb, TendiesArchive.Limits(totalBytes = 150_000)) }
        assertThrows(ImportException::class.java) { extract(bomb, TendiesArchive.Limits(entries = 1)) }
        val hidden = zip("payload.bin" to ByteArray(100_000))
        val ignored = extract(hidden, TendiesArchive.Limits(totalBytes = 50_000))
        assertTrue(ignored.walkTopDown().none { it.isFile })
    }

    @Test
    fun rejectsFilesThatAreNotPackages() {
        assertThrows(ImportException::class.java) { extract("hello".toByteArray()) }
    }

    private fun photo(image: String) = """
        <plist version="1.0"><dict><key>logicalScreenClass</key><string>375w-812h@3x~iphone</string><key>assets</key><dict>
        <key>lockAndHome</key><dict><key>default</key><dict><key>type</key><string>Still</string>
        <key>fullSizeImageFileName</key><string>$image</string></dict></dict></dict></dict></plist>
    """.trimIndent().toByteArray()

    @Test
    fun loadsPhotoWallpaperAsOneLayer() {
        val root = extract(zip("x.wallpaper/Wallpaper.plist" to photo("a&amp;b.heic"), "x.wallpaper/a&b.heic" to ByteArray(4)))
        val scene = TendiesPackage.load(TendiesPackage.wallpapers(root).single())
        val layer = scene.documents.single().document.root
        assertEquals(375f, layer.base.width, 0f)
        assertEquals(812f, layer.base.height, 0f)
    }

    @Test
    fun refusesPhotoOutsideTheWallpaper() {
        val root = extract(zip("x.wallpaper/Wallpaper.plist" to photo("../secret.heic"), "secret.heic" to ByteArray(4)))
        assertThrows(ImportException::class.java) { TendiesPackage.load(TendiesPackage.wallpapers(root).single()) }
    }

    @Test
    fun findsWallpapersInsideAContainerLayout() {
        val base = "Container/Library/Application Support/Store/61/Extensions/id/descriptors/A/versions/0/contents/x.wallpaper"
        val root = extract(zip("$base/Wallpaper.plist" to photo("a.heic"), "$base/a.heic" to ByteArray(4)))
        assertEquals("x.wallpaper", TendiesPackage.wallpapers(root).single().name)
    }

    @Test
    fun refusesATruncatedPackage() {
        val whole = zip("a.plist" to ByteArray(400), "b.plist" to ByteArray(400))
        assertThrows(ImportException::class.java) { extract(whole.copyOf(whole.size - 40)) }
    }
}
