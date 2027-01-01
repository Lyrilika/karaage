package app.karaage.wallpaper.math

import app.karaage.wallpaper.format.parseNumber
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

class Transform {
    var tx = 0f
    var ty = 0f
    var tz = 0f
    var sx = 1f
    var sy = 1f
    var sz = 1f
    var rx = 0f
    var ry = 0f
    var rz = 0f
    var matrix: Mat4? = null

    fun set(o: Transform) {
        tx = o.tx; ty = o.ty; tz = o.tz
        sx = o.sx; sy = o.sy; sz = o.sz
        rx = o.rx; ry = o.ry; rz = o.rz
        matrix = o.matrix
    }

    fun applyTo(target: Mat4) {
        target.translate(tx, ty, tz)
        target.rotate(rz, 0f, 0f, 1f)
        target.rotate(ry, 0f, 1f, 0f)
        target.rotate(rx, 1f, 0f, 0f)
        target.scale(sx, sy, sz)
        matrix?.let { target.multiply(it) }
    }

    companion object {
        private val call = Regex("""([a-zA-Z0-9]+)\s*\(([^)]*)\)""")

        fun parse(text: String): Transform {
            val calls = call.findAll(text).toList()
            if (calls.isEmpty()) {
                val numbers = parseNumbers(text)
                return when {
                    numbers.size == 16 -> fromMatrix(Mat4(numbers))
                    numbers.size == 6 -> fromMatrix(affine(numbers))
                    else -> Transform()
                }
            }
            val simple = toComponents(calls)
            if (simple != null) return simple
            return fromMatrix(toMatrix(text))
        }

        fun toMatrix(text: String): Mat4 {
            val result = Mat4()
            for (c in call.findAll(text)) {
                val name = c.groupValues[1].lowercase()
                val args = c.groupValues[2].split(',', ' ').filter { it.isNotBlank() }
                val n = args.map { angleOrNumber(it) }
                when (name) {
                    "translate" -> result.translate(n.at(0), n.at(1), n.at(2))
                    "translatex" -> result.translate(n.at(0), 0f)
                    "translatey" -> result.translate(0f, n.at(0))
                    "scale" -> result.scale(n.at(0, 1f), n.at(1, n.at(0, 1f)), n.at(2, 1f))
                    "rotate" -> if (n.size >= 4) {
                        result.rotate(n[0], n[1], n[2], n[3])
                    } else {
                        result.rotate(n.at(0), 0f, 0f, 1f)
                    }
                    "perspective" -> result.perspective(n.at(0))
                    "matrix", "matrix3d" -> when (n.size) {
                        16 -> result.multiply(Mat4(n.toFloatArray()))
                        6 -> result.multiply(affine(n.toFloatArray()))
                    }
                }
            }
            return result
        }

        fun toMatrixOrNumbers(text: String): FloatArray? = when {
            '(' in text -> toMatrix(text).m
            text.trim() == "identity" -> Mat4().m
            else -> parseNumbers(text).takeIf { it.size == 16 }
        }

        private fun List<Float>.at(i: Int, default: Float = 0f) = getOrElse(i) { default }

        private fun angleOrNumber(text: String): Float {
            val t = text.trim().lowercase()
            return when {
                t.endsWith("deg") -> ((t.removeSuffix("deg").toDoubleOrNull() ?: 0.0) * PI / 180).toFloat()
                t.endsWith("rad") -> t.removeSuffix("rad").toFloatOrNull() ?: 0f
                else -> t.toFloatOrNull() ?: 0f
            }
        }

        private fun affine(n: FloatArray) = Mat4(
            floatArrayOf(
                n[0], n[1], 0f, 0f,
                n[2], n[3], 0f, 0f,
                0f, 0f, 1f, 0f,
                n[4], n[5], 0f, 1f,
            ),
        )

        private fun toComponents(calls: List<MatchResult>): Transform? {
            val out = Transform()
            var stage = 0
            for (c in calls) {
                val args = c.groupValues[2].split(',', ' ').filter { it.isNotBlank() }.map { angleOrNumber(it) }
                val (order, apply) = when (c.groupValues[1].lowercase()) {
                    "translate" -> 0 to { out.tx = args.at(0); out.ty = args.at(1); out.tz = args.at(2) }
                    "rotate" -> {
                        val angle = args.at(0)
                        when {
                            args.size < 4 || (args[1] == 0f && args[2] == 0f && args[3] == 1f) ->
                                1 to { out.rz = angle }
                            args[1] == 0f && args[2] == 1f && args[3] == 0f -> 2 to { out.ry = angle }
                            args[1] == 1f && args[2] == 0f && args[3] == 0f -> 3 to { out.rx = angle }
                            else -> return null
                        }
                    }
                    "scale" -> 4 to {
                        out.sx = args.at(0, 1f)
                        out.sy = args.at(1, out.sx)
                        out.sz = args.at(2, 1f)
                    }
                    else -> return null
                }
                if (order < stage) return null
                stage = order + 1
                apply()
            }
            return out
        }

        fun fromMatrix(source: Mat4): Transform {
            val m = source.m
            val planar = m[2] == 0f && m[3] == 0f && m[6] == 0f && m[7] == 0f &&
                m[8] == 0f && m[9] == 0f && m[11] == 0f && m[15] == 1f
            val shear = m[0] * m[4] + m[1] * m[5]
            if (!planar || kotlin.math.abs(shear) > 1e-3f) return Transform().apply { matrix = source }
            return Transform().apply {
                tx = m[12]; ty = m[13]; tz = m[14]
                sx = sqrt(m[0] * m[0] + m[1] * m[1])
                sy = sqrt(m[4] * m[4] + m[5] * m[5])
                if (m[0] * m[5] - m[1] * m[4] < 0) sy = -sy
                sz = m[10]
                rz = atan2(m[1], m[0])
            }
        }
    }
}

fun parseNumbers(text: String?): FloatArray =
    text.orEmpty().split(' ', ',', '\n', '\t', ';', '[', ']', '(', ')')
        .mapNotNull { parseNumber(it)?.toFloat() }
        .toFloatArray()
