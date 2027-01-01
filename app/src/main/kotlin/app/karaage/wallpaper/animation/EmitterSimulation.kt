package app.karaage.wallpaper.animation

import app.karaage.wallpaper.scene.Layer
import app.karaage.wallpaper.scene.Props
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class EmitterSimulation(private val layer: Layer, seed: Int = layer.id.hashCode()) {
    val sets = layer.cells.map { cell ->
        val rate = cell.birthRate.coerceAtLeast(0f) * layer.base.birthRate.coerceAtLeast(0f)
        val expected = rate * (cell.lifetime + cell.lifetimeRange)
        ParticleSet(cell, (expected * 1.5f + 16).coerceIn(16f, MAX_PARTICLES.toFloat()).toInt())
    }
    private val random = Random(seed)
    private var last = Double.NaN

    val isEmpty: Boolean get() = sets.all { it.count == 0 }

    fun isActive(props: Props): Boolean = !isEmpty || props.birthRate > 0 && layer.cells.any { it.birthRate > 0 }

    fun advance(time: Double, props: Props) {
        if (last.isNaN()) {
            val warmUp = min(MAX_WARM_UP, layer.cells.maxOfOrNull { (it.lifetime + it.lifetimeRange).toDouble() } ?: 0.0)
            repeat((warmUp / WARM_UP_STEP).toInt()) { step(WARM_UP_STEP.toFloat(), props) }
        } else {
            if (time <= last) return
            var remaining = (time - last).coerceIn(0.0, MAX_CATCH_UP)
            while (remaining > 1e-6) {
                val dt = min(remaining, WARM_UP_STEP)
                step(dt.toFloat(), props)
                remaining -= dt
            }
        }
        last = time
    }

    private fun step(dt: Float, props: Props) {
        for (set in sets) {
            val cell = set.cell
            val d = set.data
            var i = 0
            while (i < set.count) {
                val o = i * ParticleSet.STRIDE
                d[o + ParticleSet.AGE] += dt
                if (d[o + ParticleSet.AGE] >= d[o + ParticleSet.LIFE]) {
                    set.count--
                    d.copyInto(d, o, set.count * ParticleSet.STRIDE, (set.count + 1) * ParticleSet.STRIDE)
                    continue
                }
                d[o + ParticleSet.VX] += cell.xAcceleration * dt
                d[o + ParticleSet.VY] += cell.yAcceleration * dt
                d[o] += d[o + ParticleSet.VX] * dt
                d[o + ParticleSet.Y] += d[o + ParticleSet.VY] * dt
                d[o + ParticleSet.SCALE] += cell.scaleSpeed * dt
                d[o + ParticleSet.ANGLE] += d[o + ParticleSet.SPIN] * dt
                for (c in 0..3) d[o + ParticleSet.RED + c] += cell.colorSpeed[c] * dt
                i++
            }
            set.debt += (cell.birthRate * props.birthRate * dt).coerceIn(0f, MAX_PARTICLES.toFloat())
            while (set.debt >= 1f) {
                set.debt -= 1f
                if ((set.count + 1) * ParticleSet.STRIDE <= d.size) spawn(set, props)
            }
        }
    }

    private fun spread(range: Float) = (random.nextFloat() - 0.5f) * range

    private fun spawn(set: ParticleSet, props: Props) {
        val cell = set.cell
        val d = set.data
        val o = set.count * ParticleSet.STRIDE
        val offset = place(props)
        val angle = cell.emissionLongitude + spread(cell.emissionRange)
        val speed = cell.velocity + spread(cell.velocityRange * 2)
        d[o + ParticleSet.X] = props.emitterX + offset.first
        d[o + ParticleSet.Y] = props.emitterY + offset.second
        d[o + ParticleSet.VX] = cos(angle) * speed
        d[o + ParticleSet.VY] = sin(angle) * speed
        d[o + ParticleSet.AGE] = 0f
        d[o + ParticleSet.LIFE] = (cell.lifetime + spread(cell.lifetimeRange * 2)).coerceAtLeast(0.01f)
        d[o + ParticleSet.SCALE] = cell.scale + spread(cell.scaleRange * 2)
        d[o + ParticleSet.ANGLE] = 0f
        d[o + ParticleSet.SPIN] = cell.spin + spread(cell.spinRange * 2)
        for (c in 0..3) d[o + ParticleSet.RED + c] = cell.color[c] + spread(cell.colorRange[c])
        set.count++
    }

    private fun place(props: Props): Pair<Float, Float> {
        val w = props.emitterWidth
        val h = props.emitterHeight
        val outline = layer.emitterMode == "outline"
        return when (layer.emitterShape) {
            "line" -> spread(w) to 0f
            "rectangle", "cuboid" -> if (outline && w + h > 0) {
                val p = random.nextFloat() * 2 * (w + h)
                when {
                    p < w -> p - w / 2 to -h / 2
                    p < 2 * w -> p - w * 1.5f to h / 2
                    p < 2 * w + h -> -w / 2 to p - 2 * w - h / 2
                    else -> w / 2 to p - 2 * w - h * 1.5f
                }
            } else {
                spread(w) to spread(h)
            }
            "circle", "sphere" -> {
                val a = random.nextFloat() * 2 * PI.toFloat()
                val r = w * if (outline) 1f else sqrt(random.nextFloat())
                cos(a) * r to sin(a) * r
            }
            else -> 0f to 0f
        }
    }

    private companion object {
        const val MAX_PARTICLES = 2000
        const val MAX_WARM_UP = 20.0
        const val WARM_UP_STEP = 1.0 / 30
        const val MAX_CATCH_UP = 1.0
    }
}
