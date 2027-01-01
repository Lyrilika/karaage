package app.karaage.wallpaper.animation

import app.karaage.wallpaper.scene.KeyPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnimationTest {
    private val inf = Double.POSITIVE_INFINITY

    private fun values(vararg v: Float) = v.map { floatArrayOf(it) }

    @Test
    fun linearLoopWrapsAround() {
        val a = PropertyAnimation(KeyPath.POSITION_X, values(0f, 10f), duration = 4.0, repeatCount = inf)
        assertEquals(2.5f, a.valueAt(1.0)!![0], 1e-4f)
        assertEquals(2.5f, a.valueAt(5.0)!![0], 1e-4f)
    }

    @Test
    fun autoreverseMirrorsTheEasedPass() {
        val a = PropertyAnimation(
            KeyPath.POSITION_Y, values(353f, 199f, 443f), duration = 12.0, autoreverses = true,
            repeatCount = inf, timing = TimingCurve.named("easeInEaseOut"),
        )
        assertEquals(353f, a.valueAt(0.0)!![0], 1e-3f)
        assertEquals(199f, a.valueAt(6.0)!![0], 1e-2f)
        assertEquals(443f, a.valueAt(12.0)!![0], 1e-2f)
        assertEquals(a.valueAt(3.0)!![0], a.valueAt(21.0)!![0], 1e-2f)
    }

    @Test
    fun keyTimesControlSegments() {
        val a = PropertyAnimation(
            KeyPath.POSITION_X, values(0f, 0f, 10f), keyTimes = listOf(0f, 0.9f, 1f), duration = 10.0, repeatCount = inf,
        )
        assertEquals(0f, a.valueAt(8.0)!![0], 1e-4f)
        assertEquals(5f, a.valueAt(9.5)!![0], 1e-3f)
    }

    @Test
    fun discreteAnimationHoldsEachValueEqually() {
        val a = PropertyAnimation(
            KeyPath.CONTENTS, emptyList(), images = listOf("a", "b", "c", "d"), duration = 4.0,
            repeatCount = inf, mode = CalculationMode.DISCRETE,
        )
        assertEquals(listOf("a", "b", "c", "d", "a"), listOf(0.5, 1.5, 2.5, 3.5, 4.5).map { a.imageAt(it) })
    }

    @Test
    fun finiteAnimationIsRemovedUnlessItFillsForwards() {
        val removed = PropertyAnimation(KeyPath.OPACITY, values(0f, 1f), duration = 1.0)
        assertNull(removed.valueAt(1.5))
        val kept = PropertyAnimation(KeyPath.OPACITY, values(0f, 1f), duration = 1.0, fillForwards = true)
        assertArrayEquals(floatArrayOf(1f), kept.valueAt(1.5), 0f)
    }

    @Test
    fun easeInEaseOutMatchesReferencePoints() {
        val curve = TimingCurve.named("easeInEaseOut")
        assertEquals(0.5, curve.ease(0.5), 1e-6)
        assertEquals(0.12916, curve.ease(0.25), 1e-4)
        assertEquals(1 - curve.ease(0.25), curve.ease(0.75), 1e-6)
    }

    @Test
    fun knowsWhenItHasFinished() {
        val once = PropertyAnimation(KeyPath.POSITION_X, values(0f, 10f), duration = 2.0, beginTime = 1.0)
        assertEquals(listOf(true, true, true, false), listOf(0.0, 1.5, 3.0, 3.2).map { once.isRunning(it) })
        val loop = PropertyAnimation(KeyPath.POSITION_X, values(0f, 10f), duration = 2.0, repeatCount = inf)
        assertEquals(true, loop.isRunning(1e6))
        val paused = PropertyAnimation(KeyPath.POSITION_X, values(0f, 10f), repeatCount = inf, speed = 0.0)
        assertEquals(false, paused.isRunning(0.5))
        val constant = PropertyAnimation(KeyPath.POSITION_X, values(4f), repeatCount = inf)
        assertEquals(false, constant.isRunning(0.5))
    }

    @Test
    fun longSequencesPickTheSameImageAsAPlainScan() {
        val images = (0 until 360).map { "$it.webp" }
        for (mode in listOf(CalculationMode.LINEAR, CalculationMode.DISCRETE)) {
            val count = if (mode == CalculationMode.DISCRETE) images.size else images.size - 1
            val times = (0..count).map { it.toFloat() / count }
            val a = PropertyAnimation(KeyPath.CONTENTS, emptyList(), images, duration = 12.0, repeatCount = inf, mode = mode)
            for (step in 0 until 5_000) {
                val p = step / 5_000.0
                var i = 0
                while (i < count - 1 && p >= times[i + 1]) i++
                val u = (p - times[i]) / (times[i + 1] - times[i])
                val expected = if (mode == CalculationMode.DISCRETE || u < 0.5) i else i + 1
                assertEquals(expected, a.imageIndex(p))
            }
        }
    }

    @Test
    fun unevenKeyTimesPickTheRightImage() {
        val a = PropertyAnimation(
            KeyPath.CONTENTS, emptyList(), listOf("a", "b", "c", "d"), keyTimes = listOf(0f, 0.9f, 0.9f, 0.95f, 1f),
            duration = 1.0, repeatCount = inf, mode = CalculationMode.DISCRETE,
        )
        assertEquals(listOf("a", "a", "c", "d"), listOf(0.0, 0.89, 0.92, 0.97).map { a.imageAt(it) })
    }
}
