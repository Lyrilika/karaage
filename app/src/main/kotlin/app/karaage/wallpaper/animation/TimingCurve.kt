package app.karaage.wallpaper.animation

import app.karaage.wallpaper.math.parseNumbers
import kotlin.math.abs

class TimingCurve(private val x1: Double, private val y1: Double, private val x2: Double, private val y2: Double) {
    fun ease(x: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        if (x1 == y1 && x2 == y2) return x
        var low = 0.0
        var high = 1.0
        var t = x
        repeat(40) {
            val error = bezier(t, x1, x2) - x
            if (abs(error) < 1e-7) return bezier(t, y1, y2)
            if (error > 0) high = t else low = t
            val slope = slope(t, x1, x2)
            val next = if (abs(slope) > 1e-6) t - error / slope else Double.NaN
            t = if (next > low && next < high) next else (low + high) / 2
        }
        return bezier(t, y1, y2)
    }

    private fun bezier(t: Double, a: Double, b: Double): Double {
        val u = 1 - t
        return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t
    }

    private fun slope(t: Double, a: Double, b: Double): Double {
        val u = 1 - t
        return 3 * u * u * a + 6 * u * t * (b - a) + 3 * t * t * (1 - b)
    }

    companion object {
        val LINEAR = TimingCurve(0.0, 0.0, 1.0, 1.0)
        private val EASE_IN = TimingCurve(0.42, 0.0, 1.0, 1.0)
        private val EASE_OUT = TimingCurve(0.0, 0.0, 0.58, 1.0)
        private val EASE_IN_OUT = TimingCurve(0.42, 0.0, 0.58, 1.0)
        private val DEFAULT = TimingCurve(0.25, 0.1, 0.25, 1.0)

        fun named(name: String?): TimingCurve = when (name?.trim()) {
            "easeIn" -> EASE_IN
            "easeOut" -> EASE_OUT
            "easeInEaseOut" -> EASE_IN_OUT
            "default" -> DEFAULT
            null, "", "linear" -> LINEAR
            else -> parseNumbers(name).takeIf { it.size == 4 }?.let {
                TimingCurve(
                    it[0].toDouble().coerceIn(0.0, 1.0),
                    it[1].toDouble(),
                    it[2].toDouble().coerceIn(0.0, 1.0),
                    it[3].toDouble(),
                )
            } ?: LINEAR
        }
    }
}
