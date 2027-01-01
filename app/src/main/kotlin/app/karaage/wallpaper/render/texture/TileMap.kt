package app.karaage.wallpaper.render.texture

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

class TileMap(val columns: Int, val rows: Int, val kinds: ByteArray) {
    operator fun get(column: Int, row: Int): Byte = kinds[row * columns + column]

    val isOpaque: Boolean get() = kinds.all { it == OPAQUE }

    companion object {
        const val EMPTY: Byte = 0
        const val MIXED: Byte = 1
        const val OPAQUE: Byte = 2
        const val REACH = 8
        private const val CELL = 48
        private const val MAX_COLUMNS = 32
        private const val MAX_ROWS = 64

        val WHOLE = TileMap(1, 1, byteArrayOf(MIXED))

        fun of(bitmap: Bitmap): TileMap {
            if (!bitmap.hasAlpha()) return TileMap(1, 1, byteArrayOf(OPAQUE))
            val row = IntArray(bitmap.width)
            return of(bitmap.width, bitmap.height) { y ->
                bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
                row
            }
        }

        fun of(width: Int, height: Int, pixels: (Int) -> IntArray): TileMap {
            val columns = (width / CELL).coerceIn(1, MAX_COLUMNS)
            val rows = (height / CELL).coerceIn(1, MAX_ROWS)
            val starts = IntArray(columns) { max(0, it * width / columns - REACH) }
            val ends = IntArray(columns) { min(width, (it + 1) * width / columns + 1 + REACH) }
            val low = IntArray(columns * rows) { 255 }
            val high = IntArray(columns * rows)
            for (y in 0 until height) {
                val line = pixels(y)
                val first = max(0, ((y - REACH - 1).toLong() * rows / height).toInt())
                val last = min(rows - 1, ((y + REACH).toLong() * rows / height).toInt())
                for (column in 0 until columns) {
                    var all = 255
                    var any = 0
                    for (x in starts[column] until ends[column]) {
                        val alpha = line[x] ushr 24
                        all = all and alpha
                        any = any or alpha
                    }
                    for (r in first..last) {
                        val i = r * columns + column
                        low[i] = low[i] and all
                        high[i] = high[i] or any
                    }
                }
            }
            return TileMap(columns, rows, ByteArray(columns * rows) { if (high[it] == 0) EMPTY else if (low[it] == 255) OPAQUE else MIXED })
        }
    }
}
