package app.karaage.wallpaper.format

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlistTest {
    private val binary = Base64.getDecoder().decode(
        "YnBsaXN0MDDYAQIDBAUGBwgJCg4PEBUWF1NiaWdUbGlzdFFuVG5hbWVWbmVzdGVkUm9rUXJTdWlkEgABEXCjCwwNEAFTdHdvQgECE//////////5aQBGAGkAeAB0AHUAcgBlACAnE9ERElFh0RMUUWJRYwkjP/gAAAAAAACABQgZHSIkKTAzNTk+QkRIS1RnamxvcXN0fQAAAAAAAAEBAAAAAAAAABgAAAAAAAAAAAAAAAAAAAB/",
    )

    @Test
    fun readsBinaryPlist() {
        val map = Plist.parse(binary).asDict()!!
        assertEquals("Fixture ✓", map["name"])
        assertEquals(-7L, map["n"])
        assertEquals(70000L, map["big"])
        assertEquals(1.5, map["r"])
        assertEquals(true, map["ok"])
        assertEquals(PlistUid(5), map["uid"])
        assertEquals("c", map["nested"].asDict()!!["a"].asDict()!!["b"])
        val list = map["list"] as List<*>
        assertEquals(listOf(1L, "two"), list.take(2))
        assertArrayEquals(byteArrayOf(1, 2), list[2] as ByteArray)
    }

    @Test
    fun readsXmlPlistWithDoctype() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict><key>rootDocument</key><string>main.caml</string>
            <key>w</key><real>390</real><key>end</key><real>+infinity</real><key>f</key><false/></dict></plist>
        """.trimIndent()
        val map = Plist.parse(xml.toByteArray()).asDict()!!
        assertEquals("main.caml", map["rootDocument"])
        assertEquals(390.0, map["w"])
        assertEquals(Double.POSITIVE_INFINITY, map["end"])
        assertEquals(false, map["f"])
    }

    @Test
    fun corruptBinaryPlistFailsCleanly() {
        for (i in 8 until binary.size) {
            for (value in listOf(0x00, 0x7f, 0xff, 0xd1, 0xaf)) {
                val damaged = binary.copyOf().also { it[i] = value.toByte() }
                try {
                    Plist.parse(damaged)
                } catch (_: PlistException) {
                }
            }
        }
        assertThrows(PlistException::class.java) { Plist.parse(binary.copyOf(20)) }
    }

    @Test
    fun selfReferencingPlistIsRejected() {
        val bytes = "bplist00".toByteArray() + byteArrayOf(0xa1.toByte(), 0, 8) +
            ByteArray(6) + byteArrayOf(1, 1) + ByteArray(7) + 1 + ByteArray(8) + ByteArray(7) + 10
        assertThrows(PlistException::class.java) { Plist.parse(bytes) }
    }

    @Test
    fun refusesDataRepeatedManyTimes() {
        val length = 4 * 1024 * 1024
        val count = 200
        val out = java.io.ByteArrayOutputStream()
        out.write("bplist00".toByteArray())
        out.write(byteArrayOf(0xaf.toByte(), 0x11, 0, count.toByte()))
        repeat(count) { out.write(1) }
        val data = out.size()
        out.write(byteArrayOf(0x4f, 0x12, 0, 0x40, 0, 0))
        out.write(ByteArray(length))
        val table = out.size()
        val trailer = java.nio.ByteBuffer.allocate(8 + 32)
        trailer.putInt(8).putInt(data).position(8 + 6)
        trailer.put(4).put(1).putLong(2).putLong(0).putLong(table.toLong())
        out.write(trailer.array())
        val error = assertThrows(PlistException::class.java) { Plist.parse(out.toByteArray()) }
        assertEquals("Plist too large", error.message)
    }
}
