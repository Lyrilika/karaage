package app.karaage.wallpaper.update

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    private fun release(
        tag: String = "v1.2.0",
        address: String = "https://github.com/Lyrilika/karaage/releases/download/$tag/Karaage.apk",
        size: Long = 1000,
        digest: String = "sha256:" + "ab".repeat(32),
        prerelease: Boolean = false,
    ) = """{"tag_name":"$tag","draft":false,"prerelease":$prerelease,"assets":[
        {"name":"Karaage.apk.sha256","size":70,"digest":"$digest","browser_download_url":"$address.sha256"},
        {"name":"Karaage.apk","size":$size,"digest":"$digest","browser_download_url":"$address"}]}"""

    @Test
    fun readsTheLatestRelease() {
        val release = Release.parse(release())!!
        assertEquals(Version(1, 2, 0), release.version)
        assertEquals(1000, release.size)
        assertEquals("ab".repeat(32), release.sha256)
    }

    @Test
    fun ignoresReleasesItCannotTrust() {
        assertNull(Release.parse(release(prerelease = true)))
        assertNull(Release.parse(release(tag = "nightly")))
        assertNull(Release.parse(release(address = "https://example.com/Karaage.apk")))
        assertNull(Release.parse(release(address = "https://github.com/other/karaage/releases/download/v1.2.0/Karaage.apk")))
        assertNull(Release.parse(release(size = 0)))
        assertNull(Release.parse(release(size = 1L shl 40)))
        assertNull(Release.parse(release(digest = "")))
        assertNull(Release.parse("""{"tag_name":"v1.2.0","assets":[]}"""))
    }

    @Test
    fun refusesFilesThatAreNotANewerKaraage() {
        val installer = UpdateInstaller(context)
        val broken = File.createTempFile("download", ".apk", context.cacheDir).apply { writeText("not an app") }
        assertThrows(UpdateException::class.java) { installer.verify(broken) }
        broken.delete()
        assertThrows(UpdateException::class.java) { installer.verify(File(context.packageCodePath)) }
        assertThrows(UpdateException::class.java) { installer.verify(File(testContext.packageCodePath)) }
    }
}
