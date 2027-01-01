package app.karaage.wallpaper.render

import app.karaage.wallpaper.render.texture.TileMap
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshTest {
    private val pad = 0.01f

    private fun area(mesh: Mesh, from: Int, count: Int): Double {
        fun at(i: Int, axis: Int): Double {
            val o = i * Mesh.STRIDE
            return (mesh.vertices[o + axis] + mesh.vertices[o + axis + 2] * pad).toDouble()
        }
        var sum = 0.0
        for (i in from until from + count step 3) {
            sum += abs(
                (at(i + 1, 0) - at(i, 0)) * (at(i + 2, 1) - at(i, 1)) - (at(i + 2, 0) - at(i, 0)) * (at(i + 1, 1) - at(i, 1)),
            ) / 2
        }
        return sum
    }

    @Test
    fun coversAFullPictureOnceWithARimOutsideIt() {
        for (merged in listOf(true, false)) {
            val mesh = Mesh.of(TileMap(4, 6, ByteArray(24) { TileMap.OPAQUE }), merged)
            val inside = (1 - 2 * pad).toDouble()
            val outside = (1 + 2 * pad).toDouble()
            assertEquals(inside * inside, area(mesh, 0, mesh.opaque), 1e-4)
            assertEquals(0, mesh.mixed)
            assertEquals(outside * outside - inside * inside, area(mesh, mesh.opaque, mesh.edge), 1e-4)
        }
    }

    @Test
    fun mergingKeepsTheSameAreaWithFewerTriangles() {
        val kinds = ByteArray(64) { ((it * 7 + it / 8) % 3).toByte() }
        val apart = Mesh.of(TileMap(8, 8, kinds), false)
        val merged = Mesh.of(TileMap(8, 8, kinds), true)
        assertTrue(merged.vertices.size < apart.vertices.size)
        assertEquals(area(apart, 0, apart.opaque), area(merged, 0, merged.opaque), 1e-4)
        assertEquals(area(apart, apart.opaque, apart.mixed), area(merged, merged.opaque, merged.mixed), 1e-4)
        assertEquals(
            area(apart, apart.opaque + apart.mixed, apart.edge),
            area(merged, merged.opaque + merged.mixed, merged.edge),
            1e-4,
        )
    }

    @Test
    fun drawsNothingForAnEmptyPicture() {
        assertEquals(0, Mesh.of(TileMap(3, 3, ByteArray(9)), true).vertices.size)
    }
}
