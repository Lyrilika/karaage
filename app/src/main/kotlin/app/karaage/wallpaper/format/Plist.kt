package app.karaage.wallpaper.format

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.Base64

class PlistException(message: String) : Exception(message)

data class PlistUid(val value: Long)

object Plist {
    private const val MAX_OBJECTS = 200_000
    private const val MAX_DEPTH = 64
    private const val MAX_COPIED = 32L * 1024 * 1024
    const val MAX_BYTES = 8L * 1024 * 1024

    fun read(file: File): Any? {
        if (file.length() > MAX_BYTES) throw PlistException("Plist too large")
        return parse(file.readBytes())
    }

    fun parse(bytes: ByteArray): Any? =
        if (bytes.size >= 8 && String(bytes, 0, 6, Charsets.US_ASCII) == "bplist") {
            BinaryReader(bytes).read()
        } else {
            parseXml(bytes)
        }

    private class BinaryReader(private val bytes: ByteArray) {
        private val buffer = ByteBuffer.wrap(bytes)
        private var offsetSize = 0
        private var refSize = 0
        private var objectCount = 0
        private var tableOffset = 0
        private var visited = 0
        private var copied = 0L

        fun read(): Any? {
            if (bytes.size < 40) throw PlistException("Truncated binary plist")
            val trailer = bytes.size - 32
            offsetSize = bytes[trailer + 6].toInt() and 0xff
            refSize = bytes[trailer + 7].toInt() and 0xff
            val count = buffer.getLong(trailer + 8)
            val top = buffer.getLong(trailer + 16)
            val table = buffer.getLong(trailer + 24)
            if (offsetSize !in 1..8 || refSize !in 1..8) throw PlistException("Bad plist trailer")
            if (count !in 1..MAX_OBJECTS.toLong() || top !in 0 until count) throw PlistException("Bad object count")
            if (table < 8 || table > trailer || count * offsetSize > trailer - table) {
                throw PlistException("Bad offset table")
            }
            objectCount = count.toInt()
            tableOffset = table.toInt()
            return readObject(top.toInt(), 0)
        }

        private fun sized(offset: Int, size: Int): Long {
            require(offset, size)
            var value = 0L
            for (i in 0 until size) value = (value shl 8) or (bytes[offset + i].toLong() and 0xff)
            return value
        }

        private fun require(offset: Int, size: Int) {
            if (offset < 0 || size < 0 || offset > bytes.size - size) throw PlistException("Plist read out of bounds")
        }

        private fun claim(offset: Int, size: Int) {
            require(offset, size)
            copied += size
            if (copied > MAX_COPIED) throw PlistException("Plist too large")
        }

        private fun readObject(index: Int, depth: Int): Any? {
            if (depth > MAX_DEPTH) throw PlistException("Plist nested too deeply")
            if (++visited > MAX_OBJECTS) throw PlistException("Plist too large")
            if (index !in 0 until objectCount) throw PlistException("Bad object reference")
            val rawOffset = sized(tableOffset + index * offsetSize, offsetSize)
            if (rawOffset !in 8 until tableOffset.toLong()) throw PlistException("Bad object offset")
            val offset = rawOffset.toInt()
            val marker = bytes[offset].toInt() and 0xff
            val low = marker and 0x0f
            return when (marker shr 4) {
                0x0 -> when (low) {
                    0x8 -> false
                    0x9 -> true
                    else -> null
                }
                0x1 -> {
                    val size = 1 shl low
                    if (size > 16) throw PlistException("Bad integer size")
                    if (size == 16) sized(offset + 9, 8) else sized(offset + 1, size)
                }
                0x2 -> when (low) {
                    2 -> Float.fromBits(sized(offset + 1, 4).toInt()).toDouble()
                    3 -> Double.fromBits(sized(offset + 1, 8))
                    else -> throw PlistException("Bad real size")
                }
                0x3 -> Double.fromBits(sized(offset + 1, 8))
                0x4 -> withLength(offset, low) { start, length ->
                    claim(start, length)
                    bytes.copyOfRange(start, start + length)
                }
                0x5 -> withLength(offset, low) { start, length ->
                    claim(start, length)
                    String(bytes, start, length, Charsets.US_ASCII)
                }
                0x6 -> withLength(offset, low) { start, length ->
                    if (length > bytes.size / 2) throw PlistException("Bad string length")
                    claim(start, length * 2)
                    String(bytes, start, length * 2, Charsets.UTF_16BE)
                }
                0x8 -> PlistUid(sized(offset + 1, low + 1))
                0xa, 0xc -> withLength(offset, low) { start, length ->
                    checkRefs(start, length.toLong())
                    List(length) { readObject(ref(start, it), depth + 1) }
                }
                0xd -> withLength(offset, low) { start, length ->
                    checkRefs(start, length * 2L)
                    val map = LinkedHashMap<String, Any?>()
                    for (i in 0 until length) {
                        val key = readObject(ref(start, i), depth + 1) as? String
                            ?: throw PlistException("Dictionary key is not a string")
                        map[key] = readObject(ref(start, length + i), depth + 1)
                    }
                    map
                }
                else -> throw PlistException("Unknown plist marker $marker")
            }
        }

        private fun checkRefs(start: Int, count: Long) {
            if (count * refSize > bytes.size - start) throw PlistException("Bad collection length")
        }

        private fun ref(start: Int, index: Int): Int {
            val value = sized(start + index * refSize, refSize)
            if (value !in 0 until objectCount.toLong()) throw PlistException("Bad object reference")
            return value.toInt()
        }

        private inline fun <T> withLength(offset: Int, low: Int, block: (Int, Int) -> T): T {
            if (low != 0x0f) return block(offset + 1, low)
            require(offset + 1, 1)
            val marker = bytes[offset + 1].toInt() and 0xff
            if (marker shr 4 != 1 || marker and 0x0f > 3) throw PlistException("Bad length marker")
            val size = 1 shl (marker and 0x0f)
            val length = sized(offset + 2, size)
            if (length !in 0..bytes.size.toLong()) throw PlistException("Bad length")
            return block(offset + 2 + size, length.toInt())
        }
    }

    private fun parseXml(bytes: ByteArray): Any? {
        val root = XmlTree.parse(ByteArrayInputStream(bytes))
        if (root.name != "plist") throw PlistException("Not a property list")
        return root.children.firstOrNull()?.let { fromXml(it) }
    }

    private fun fromXml(node: XmlNode): Any? = when (node.name) {
        "dict" -> {
            val map = LinkedHashMap<String, Any?>()
            var i = 0
            while (i + 1 < node.children.size) {
                if (node.children[i].name != "key") throw PlistException("Expected a key")
                map[node.children[i].text] = fromXml(node.children[i + 1])
                i += 2
            }
            map
        }
        "array" -> node.children.map { fromXml(it) }
        "string" -> node.text
        "integer" -> node.text.trim().toLongOrNull() ?: throw PlistException("Bad integer")
        "real" -> parseNumber(node.text) ?: throw PlistException("Bad real")
        "true" -> true
        "false" -> false
        "date" -> node.text
        "data" -> Base64.getMimeDecoder().decode(node.text)
        else -> throw PlistException("Unknown plist element ${node.name}")
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asDict(): Map<String, Any?>? = this as? Map<String, Any?>
