package app.karaage.wallpaper.render

import app.karaage.wallpaper.render.texture.TileMap

class Mesh(val vertices: FloatArray, val opaque: Int, val mixed: Int, val edge: Int) {
    private class Floats(limit: Int) {
        val data = FloatArray(limit)
        var size = 0

        fun add(value: Float) {
            data[size++] = value
        }
    }

    companion object {
        const val STRIDE = 4
        private const val EDGE: Byte = 3

        fun of(tiles: TileMap, merged: Boolean): Mesh {
            val columns = tiles.columns + 2
            val rows = tiles.rows + 2
            val kinds = ByteArray(columns * rows)
            for (row in 0 until rows) for (column in 0 until columns) {
                val inner = tiles[(column - 1).coerceIn(0, tiles.columns - 1), (row - 1).coerceIn(0, tiles.rows - 1)]
                val rim = row == 0 || column == 0 || row == rows - 1 || column == columns - 1
                kinds[row * columns + column] = if (rim && inner != TileMap.EMPTY) EDGE else inner
            }
            val out = Floats(kinds.count { it != TileMap.EMPTY } * 6 * STRIDE)
            val opaque = gather(kinds, columns, rows, TileMap.OPAQUE, merged, out)
            val mixed = gather(kinds, columns, rows, TileMap.MIXED, merged, out)
            val edge = gather(kinds, columns, rows, EDGE, merged, out)
            return Mesh(out.data.copyOf(out.size), opaque, mixed, edge)
        }

        private fun gather(kinds: ByteArray, columns: Int, rows: Int, kind: Byte, merged: Boolean, out: Floats): Int {
            val from = out.size
            val left = kinds.copyOf()
            for (row in 0 until rows) {
                var column = 0
                while (column < columns) {
                    if (left[row * columns + column] != kind) {
                        column++
                        continue
                    }
                    var right = column + 1
                    var bottom = row + 1
                    if (merged) {
                        while (right < columns && left[row * columns + right] == kind) right++
                        while (bottom < rows && (column until right).all { left[bottom * columns + it] == kind }) bottom++
                    }
                    for (y in row until bottom) left.fill(0, y * columns + column, y * columns + right)
                    rectangle(column, row, right, bottom, columns, rows, out)
                    column = right
                }
            }
            return (out.size - from) / STRIDE
        }

        private fun rectangle(x0: Int, y0: Int, x1: Int, y1: Int, columns: Int, rows: Int, out: Floats) {
            corner(x0, y0, columns, rows, out)
            corner(x1, y0, columns, rows, out)
            corner(x0, y1, columns, rows, out)
            corner(x0, y1, columns, rows, out)
            corner(x1, y0, columns, rows, out)
            corner(x1, y1, columns, rows, out)
        }

        private fun corner(x: Int, y: Int, columns: Int, rows: Int, out: Floats) {
            out.add(place(x, columns))
            out.add(place(y, rows))
            out.add(push(x, columns))
            out.add(push(y, rows))
        }

        private fun place(line: Int, count: Int): Float = ((line - 1).toFloat() / (count - 2)).coerceIn(0f, 1f)

        private fun push(line: Int, count: Int): Float = when (line) {
            0, count - 1 -> -1f
            1, count -> 1f
            else -> 0f
        }
    }
}
