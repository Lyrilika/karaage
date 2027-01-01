package app.karaage.wallpaper.render.texture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMapTest {
    private fun map(size: Int, alpha: (Int, Int) -> Int): TileMap =
        TileMap.of(size, size) { y -> IntArray(size) { x -> alpha(x, y) shl 24 } }

    @Test
    fun sortsTilesByTheirAlpha() {
        val tiles = map(480) { x, _ -> if (x < 200) 0 else if (x < 300) 128 else 255 }
        assertEquals(10, tiles.columns)
        assertEquals(TileMap.EMPTY, tiles[0, 0])
        assertEquals(TileMap.MIXED, tiles[4, 5])
        assertEquals(TileMap.OPAQUE, tiles[9, 9])
        assertFalse(tiles.isOpaque)
    }

    @Test
    fun aSinglePixelNearATileKeepsItFromBeingSkipped() {
        val tiles = map(480) { x, y -> if (x == 100 && y == 100) 1 else 0 }
        assertEquals(TileMap.MIXED, tiles[2, 2])
        assertEquals(TileMap.MIXED, tiles[1, 1])
        assertEquals(TileMap.EMPTY, tiles[4, 4])
    }

    @Test
    fun aSingleHoleKeepsATileFromBeingOpaque() {
        val tiles = map(480) { x, y -> if (x == 240 && y == 240) 254 else 255 }
        assertEquals(TileMap.MIXED, tiles[5, 5])
        assertEquals(TileMap.OPAQUE, tiles[0, 0])
        assertFalse(tiles.isOpaque)
        assertTrue(map(100) { _, _ -> 255 }.isOpaque)
    }
}
