package app.karaage.wallpaper.render

import app.karaage.wallpaper.scene.LayerFilter
import kotlin.math.cos
import kotlin.math.sin

class ColorTransform(val matrix: FloatArray, val bias: FloatArray)

object ColorFilters {
    private const val R = 0.2126f
    private const val G = 0.7152f
    private const val B = 0.0722f

    fun combine(filters: List<LayerFilter>): ColorTransform? {
        var result: ColorTransform? = null
        for (filter in filters) {
            val next = transform(filter) ?: continue
            result = result?.let { chain(it, next) } ?: next
        }
        return result
    }

    private fun chain(first: ColorTransform, second: ColorTransform): ColorTransform {
        val m = FloatArray(16)
        val b = FloatArray(4)
        for (row in 0..3) {
            for (column in 0..3) {
                for (k in 0..3) m[column * 4 + row] += second.matrix[k * 4 + row] * first.matrix[column * 4 + k]
            }
            b[row] = second.bias[row]
            for (k in 0..3) b[row] += second.matrix[k * 4 + row] * first.bias[k]
        }
        return ColorTransform(m, b)
    }

    private fun rows(vararg v: Float, bias: Float = 0f) = ColorTransform(
        floatArrayOf(
            v[0], v[3], v[6], 0f,
            v[1], v[4], v[7], 0f,
            v[2], v[5], v[8], 0f,
            0f, 0f, 0f, 1f,
        ),
        floatArrayOf(bias, bias, bias, 0f),
    )

    private fun transform(filter: LayerFilter): ColorTransform? {
        val a = filter.amount
        return when (filter.type) {
            "colorHueRotate" -> {
                val c = cos(a)
                val s = sin(a)
                rows(
                    R + c * (1 - R) - s * R, G - c * G - s * G, B - c * B + s * (1 - B),
                    R - c * R + s * 0.143f, G + c * (1 - G) + s * 0.140f, B - c * B - s * 0.283f,
                    R - c * R - s * (1 - R), G - c * G + s * G, B + c * (1 - B) + s * B,
                )
            }
            "colorSaturate" -> rows(
                R + (1 - R) * a, G - G * a, B - B * a,
                R - R * a, G + (1 - G) * a, B - B * a,
                R - R * a, G - G * a, B + (1 - B) * a,
            )
            "colorMonochrome" -> transform(LayerFilter("colorSaturate", 1 - a))
            "colorContrast" -> rows(a, 0f, 0f, 0f, a, 0f, 0f, 0f, a, bias = 0.5f - 0.5f * a)
            "colorBrightness" -> rows(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, bias = a)
            "colorInvert" -> rows(-1f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, -1f, bias = 1f)
            "CISepiaTone" -> rows(
                1 - 0.607f * a, 0.769f * a, 0.189f * a,
                0.349f * a, 1 - 0.314f * a, 0.168f * a,
                0.272f * a, 0.534f * a, 1 - 0.869f * a,
            )
            else -> null
        }
    }
}
