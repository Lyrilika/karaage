package app.karaage.wallpaper.format

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.Deflater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ApplePngTest {
    private fun png(width: Int, height: Int, rows: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val data = DataOutputStream(out)
        data.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun chunk(name: String, body: ByteArray) {
            data.writeInt(body.size)
            data.writeBytes(name)
            data.write(body)
            data.writeInt(0)
        }
        chunk("CgBI", ByteArray(4))
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(width)
            writeInt(height)
            write(byteArrayOf(8, 6, 0, 0, 0))
        }
        chunk("IHDR", header.toByteArray())
        val deflater = Deflater(9, true).apply {
            setInput(rows)
            finish()
        }
        val packed = ByteArray(200)
        chunk("IDAT", packed.copyOf(deflater.deflate(packed)))
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    @Test
    fun swapsChannelsAndUndoesFilters() {
        val rows = byteArrayOf(1, 10, 20, 30, 40, 1, 1, 1, 1, 2, 5, 5, 5, 5, 0, 0, 0, 0)
        val image = ApplePng.decode(png(2, 2, rows))!!
        val expected = byteArrayOf(30, 20, 10, 40, 31, 21, 11, 41, 35, 25, 15, 45, 31, 21, 11, 41)
        assertArrayEquals(expected, image.rgba)
    }

    @Test
    fun refusesDamagedOrOversizedImages() {
        assertNull(ApplePng.decode(png(2, 2, ByteArray(5))))
        assertNull(ApplePng.decode(png(60_000, 60_000, ByteArray(5))))
        assertFalse(ApplePng.matches("not a picture at all".toByteArray()))
    }
}
