package app.karaage.wallpaper.update

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test
    fun comparesNumbersInsteadOfText() {
        assertTrue(Version(1, 10, 0) > Version(1, 9, 9))
        assertTrue(Version(2, 0, 0) > Version(1, 99, 99))
        assertTrue(Version(1, 0, 1) > Version(1, 0, 0))
        assertEquals(0, Version(1, 0, 0).compareTo(Version(1, 0, 0)))
    }

    @Test
    fun readsReleaseTags() {
        assertEquals(Version(1, 2, 3), Version.parse("v1.2.3"))
        assertEquals(Version(1, 2, 3), Version.parse("1.2.3"))
        assertEquals("1.2.3", Version(1, 2, 3).toString())
        listOf("", "v1.2", "v1.2.3-beta", "1.2.3/../x", "v1.2.9999999999").forEach { assertNull(Version.parse(it)) }
    }

    @Test
    fun trustsOnlyGitHubOverHttps() {
        assertTrue(ReleaseSource.isTrusted(URL("https://github.com/a")))
        assertTrue(ReleaseSource.isTrusted(URL("https://release-assets.githubusercontent.com/a")))
        assertFalse(ReleaseSource.isTrusted(URL("http://github.com/a")))
        assertFalse(ReleaseSource.isTrusted(URL("https://github.com.example.com/a")))
        assertFalse(ReleaseSource.isTrusted(URL("https://github.com:8443/a")))
        assertFalse(ReleaseSource.isTrusted(URL("https://github.com@example.com/a")))
    }
}
