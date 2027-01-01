package app.karaage.wallpaper.format

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Inflater
import kotlin.math.abs

class RawImage(val width: Int, val height: Int, val rgba: ByteArray)

object ApplePng {
    private const val HEADER = 8
    private const val MAX_PIXELS = 40_000_000L

    fun matches(data: ByteArray): Boolean =
        data.size > 16 && data[1] == 'P'.code.toByte() && String(data, 12, 4, Charsets.ISO_8859_1) == "CgBI"

    fun decode(data: ByteArray): RawImage? {
        if (!matches(data)) return null
        val buffer = ByteBuffer.wrap(data)
        var offset = HEADER
        var width = 0
        var height = 0
        var channels = 0
        val packed = ByteArrayOutputStream()
        while (offset + 12 <= data.size) {
            val length = buffer.getInt(offset)
            val start = offset + 8
            if (length < 0 || length > data.size - start - 4) return null
            when (String(data, offset + 4, 4, Charsets.ISO_8859_1)) {
                "IHDR" -> {
                    if (length < 13) return null
                    width = buffer.getInt(start)
                    height = buffer.getInt(start + 4)
                    channels = when (data[start + 9].toInt()) {
                        2 -> 3
                        6 -> 4
                        else -> return null
                    }
                    if (data[start + 8].toInt() != 8 || data[start + 12].toInt() != 0) return null
                }
                "IDAT" -> packed.write(data, start, length)
                "IEND" -> offset = data.size
            }
            offset += length + 12
            if (offset < 0) break
        }
        if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) return null
        val stride = width * channels
        val rows = inflate(packed.toByteArray(), (stride + 1) * height) ?: return null
        return RawImage(width, height, unfilter(rows, width, height, channels))
    }

    private fun inflate(packed: ByteArray, size: Int): ByteArray? {
        val inflater = Inflater(true)
        try {
            inflater.setInput(packed)
            val out = ByteArray(size)
            var filled = 0
            while (filled < size) {
                val count = inflater.inflate(out, filled, size - filled)
                if (count == 0) return null
                filled += count
            }
            return out
        } catch (_: java.util.zip.DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
    }

    private fun unfilter(rows: ByteArray, width: Int, height: Int, channels: Int): ByteArray {
        val stride = width * channels
        val rgba = ByteArray(width * height * 4)
        var above = ByteArray(stride)
        var line = ByteArray(stride)
        for (y in 0 until height) {
            val base = y * (stride + 1)
            val filter = rows[base].toInt()
            for (i in 0 until stride) {
                val a = if (i >= channels) line[i - channels].toInt() and 255 else 0
                val b = above[i].toInt() and 255
                val c = if (i >= channels) above[i - channels].toInt() and 255 else 0
                val guess = when (filter) {
                    1 -> a
                    2 -> b
                    3 -> (a + b) / 2
                    4 -> paeth(a, b, c)
                    else -> 0
                }
                line[i] = (rows[base + 1 + i] + guess).toByte()
            }
            for (x in 0 until width) {
                val from = x * channels
                val to = (y * width + x) * 4
                rgba[to] = line[from + 2]
                rgba[to + 1] = line[from + 1]
                rgba[to + 2] = line[from]
                rgba[to + 3] = if (channels == 4) line[from + 3] else -1
            }
            val swap = above
            above = line
            line = swap
        }
        return rgba
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }
}
