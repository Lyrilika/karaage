package app.karaage.wallpaper.animation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface TransitionCurve {
    val delay: Double
    val length: Double
    fun displacement(t: Double, start: Double, velocity: Double): Double
    fun velocity(t: Double, start: Double, velocity: Double): Double {
        val h = 1e-4
        val a = maxOf(0.0, t - h)
        return (displacement(t + h, start, velocity) - displacement(a, start, velocity)) / (t + h - a)
    }
}

class SpringCurve(
    mass: Double,
    stiffness: Double,
    damping: Double,
    val initialVelocity: Double = 0.0,
    override val delay: Double = 0.0,
) : TransitionCurve {
    private val omega: Double
    private val zeta: Double

    init {
        val m = mass.takeIf { it > 0 && it.isFinite() } ?: 1.0
        val k = stiffness.takeIf { it > 0 && it.isFinite() } ?: 100.0
        omega = sqrt(k / m)
        zeta = (damping.takeIf { it >= 0 && it.isFinite() } ?: 10.0) / (2 * sqrt(k * m))
    }

    override val length: Double = run {
        val decay = if (zeta <= 1) zeta * omega else omega * (zeta - sqrt(zeta * zeta - 1))
        (LOG_REST / maxOf(decay, 1e-3)).coerceIn(0.1, MAX_LENGTH)
    }

    override fun displacement(t: Double, start: Double, velocity: Double): Double {
        if (t <= 0) return start
        if (t >= length) return 0.0
        val v0 = velocity - start * initialVelocity
        return when {
            abs(zeta - 1) < 1e-4 -> exp(-omega * t) * (start + (v0 + omega * start) * t)
            zeta < 1 -> {
                val damped = omega * sqrt(1 - zeta * zeta)
                exp(-zeta * omega * t) *
                    (start * cos(damped * t) + (v0 + zeta * omega * start) / damped * sin(damped * t))
            }
            else -> {
                val root = omega * sqrt(zeta * zeta - 1)
                val r1 = -zeta * omega + root
                val r2 = -zeta * omega - root
                val c2 = (v0 - r1 * start) / (r2 - r1)
                (start - c2) * exp(r1 * t) + c2 * exp(r2 * t)
            }
        }
    }

    companion object {
        private const val LOG_REST = 9.0
        private const val MAX_LENGTH = 10.0
        val STANDARD = SpringCurve(mass = 2.0, stiffness = 300.0, damping = 50.0)
    }
}

class TimedCurve(
    duration: Double,
    private val timing: TimingCurve,
    override val delay: Double = 0.0,
) : TransitionCurve {
    override val length = duration.coerceIn(0.0, 60.0)

    override fun displacement(t: Double, start: Double, velocity: Double): Double = when {
        t <= 0 -> start
        t >= length -> 0.0
        else -> start * (1 - timing.ease(t / length))
    }
}
