package app.karaage.wallpaper.animation

import app.karaage.wallpaper.scene.KeyPath
import kotlin.math.floor

enum class CalculationMode { LINEAR, DISCRETE, PACED, CUBIC }

class PropertyAnimation(
    val key: KeyPath,
    val values: List<FloatArray>,
    val images: List<String> = emptyList(),
    keyTimes: List<Float> = emptyList(),
    val duration: Double = 1.0,
    val autoreverses: Boolean = false,
    val repeatCount: Double = 1.0,
    val repeatDuration: Double = 0.0,
    val speed: Double = 1.0,
    val beginTime: Double = 0.0,
    val timeOffset: Double = 0.0,
    val mode: CalculationMode = CalculationMode.LINEAR,
    val timing: TimingCurve = TimingCurve.LINEAR,
    val segmentTiming: List<TimingCurve> = emptyList(),
    val fillForwards: Boolean = false,
    val fillBackwards: Boolean = false,
    val additive: Boolean = false,
) {
    private companion object {
        const val SETTLE = 0.05
    }

    val count: Int get() = if (key == KeyPath.CONTENTS) images.size else values.size

    private val times: FloatArray = resolveTimes(keyTimes)

    val activeDuration: Double = run {
        val cycle = if (autoreverses) duration * 2 else duration
        when {
            repeatCount.isInfinite() || repeatDuration.isInfinite() -> Double.POSITIVE_INFINITY
            repeatDuration > 0 -> repeatDuration
            else -> cycle * (if (repeatCount > 0) repeatCount else 1.0)
        }
    }

    val loops: Boolean get() = activeDuration.isInfinite() && speed != 0.0 && count > 1

    fun isRunning(layerTime: Double): Boolean {
        if (speed == 0.0 || count == 0) return false
        if (loops) return true
        if (activeDuration.isInfinite()) return false
        val t = (layerTime - beginTime) * speed + timeOffset
        return if (speed > 0) t <= activeDuration + SETTLE else t >= -SETTLE
    }

    fun progress(layerTime: Double): Double? {
        if (duration <= 0 || count == 0) return null
        var t = (layerTime - beginTime) * speed + timeOffset
        if (t < 0) {
            if (!fillBackwards) return null
            t = 0.0
        }
        if (t >= activeDuration) {
            if (!fillForwards) return null
            t = activeDuration
            if (!autoreverses && t % duration == 0.0) return timing.ease(1.0)
        }
        val cycle = floor(t / duration)
        val fraction = t / duration - cycle
        val directed = if (autoreverses && cycle % 2.0 == 1.0) 1 - fraction else fraction
        return timing.ease(directed)
    }

    fun imageAt(layerTime: Double): String? {
        val p = progress(layerTime) ?: return null
        return images.getOrNull(imageIndex(p))
    }

    fun imageIndex(progress: Double): Int {
        if (images.size < 2) return 0
        return if (mode == CalculationMode.DISCRETE) {
            segment(progress)
        } else {
            val i = segment(progress)
            val span = times[i + 1] - times[i]
            val u = if (span > 0) (progress - times[i]) / span else 1.0
            if (u < 0.5) i else i + 1
        }
    }

    fun valueAt(layerTime: Double): FloatArray? {
        val p = progress(layerTime) ?: return null
        if (values.size == 1) return values[0]
        val i = segment(p)
        if (mode == CalculationMode.DISCRETE) return values[i]
        val span = times[i + 1] - times[i]
        var u = if (span > 0) ((p - times[i]) / span).coerceIn(0.0, 1.0) else 1.0
        segmentTiming.getOrNull(i)?.let { u = it.ease(u) }
        return if (mode == CalculationMode.CUBIC) cubic(i, u.toFloat()) else lerp(values[i], values[i + 1], u.toFloat())
    }

    private fun segment(progress: Double): Int {
        val last = if (mode == CalculationMode.DISCRETE) count - 1 else count - 2
        if (last <= 0) return 0
        var i = (progress * last).toInt().coerceIn(0, last)
        while (i > 0 && progress < times[i]) i--
        while (i < last && progress >= times[i + 1]) i++
        return i
    }

    private fun cubic(i: Int, u: Float): FloatArray {
        val p1 = values[i]
        val p2 = values[i + 1]
        val p0 = values.getOrElse(i - 1) { p1 }
        val p3 = values.getOrElse(i + 2) { p2 }
        val size = minOf(p0.size, p1.size, minOf(p2.size, p3.size))
        return FloatArray(size) { k ->
            0.5f * (
                2 * p1[k] + (p2[k] - p0[k]) * u +
                    (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * u * u +
                    (3 * p1[k] - p0[k] - 3 * p2[k] + p3[k]) * u * u * u
                )
        }
    }

    private fun resolveTimes(given: List<Float>): FloatArray {
        val n = count
        if (n == 0) return FloatArray(0)
        val needed = if (mode == CalculationMode.DISCRETE) n + 1 else n
        val ordered = given.zipWithNext().all { (a, b) -> a <= b }
        if (mode != CalculationMode.PACED && ordered) {
            if (given.size == needed) return given.toFloatArray()
            if (mode == CalculationMode.DISCRETE && given.size == n) return (given + 1f).toFloatArray()
        }
        if (mode == CalculationMode.PACED && values.size == n && n > 1) {
            val lengths = values.zipWithNext { a, b ->
                kotlin.math.sqrt(a.zip(b).sumOf { (p, q) -> ((q - p) * (q - p)).toDouble() })
            }
            val total = lengths.sum()
            if (total > 0) {
                var sum = 0.0
                return FloatArray(n) { i ->
                    if (i > 0) sum += lengths[i - 1]
                    (sum / total).toFloat()
                }
            }
        }
        val divisor = if (mode == CalculationMode.DISCRETE) n else maxOf(1, n - 1)
        return FloatArray(needed) { it.toFloat() / divisor }
    }
}

fun lerp(a: FloatArray, b: FloatArray, u: Float): FloatArray =
    FloatArray(minOf(a.size, b.size)) { a[it] + (b[it] - a[it]) * u }
