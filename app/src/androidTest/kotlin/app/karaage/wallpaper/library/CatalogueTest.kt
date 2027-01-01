package app.karaage.wallpaper.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogueTest {
    @Test
    fun readsGalleryEntries() {
        val entry = Catalogue.parse(
            CatalogueSource.CAPLAYGROUND,
            """{"wallpapers":[{"name":"One","creator":"Ann","file":"wallpapers/a b.tendies","preview":"p/a.gif","date":5}]}""",
        ).single()
        assertEquals("Ann", entry.creator)
        assertEquals(CatalogueSource.CAPLAYGROUND.base + "wallpapers/a%20b.tendies", entry.file)
        assertNull(entry.award)
    }

    @Test
    fun rejectsFilesOutsideTheRepository() {
        val list = """[{"id":1,"name":"Out","url":"https://example.com/x.tendies","preview":"p.png"},
            {"id":2,"name":"Up","url":"../x.tendies","preview":"p.png"},
            {"id":3,"name":"Good","url":"x.tendies","preview":"p.png","contest":"First"}]"""
        val entry = Catalogue.parse(CatalogueSource.APPLE, list).single()
        assertEquals("Good", entry.name)
        assertEquals("First", entry.award)
    }

    @Test
    fun arrangesByAgeAndKeepsRandomOrderStable() {
        val list = (1..9).joinToString(",", "[", "]") { """{"id":$it,"name":"$it","url":"$it.tendies","preview":"$it.png"}""" }
        val entries = Catalogue.parse(CatalogueSource.NUGGET, list)
        assertEquals("9", CatalogueOrder.NEWEST.arrange(entries, 0).first().name)
        assertEquals("1", CatalogueOrder.OLDEST.arrange(entries, 0).first().name)
        assertEquals(CatalogueOrder.RANDOM.arrange(entries, 7), CatalogueOrder.RANDOM.arrange(entries, 7))
    }
}
