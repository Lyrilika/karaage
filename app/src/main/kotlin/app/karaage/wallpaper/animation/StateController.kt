package app.karaage.wallpaper.animation

import app.karaage.wallpaper.scene.CamlDocument
import app.karaage.wallpaper.scene.KeyPath
import app.karaage.wallpaper.scene.Layer
import app.karaage.wallpaper.scene.Props
import app.karaage.wallpaper.scene.TransitionElement

enum class Scene(val stateName: String) {
    LOCKED("Locked"),
    HOME("Unlock"),
    SLEEP("Sleep"),
}

class StateController(private val document: CamlDocument) {
    private class Channel(val layer: Layer, val key: KeyPath) {
        var target = FloatArray(0)
        var start = FloatArray(0)
        var startVelocity = FloatArray(0)
        var startTime = 0.0
        var curve: TransitionCurve = SpringCurve.STANDARD

        fun value(time: Double): FloatArray {
            val t = time - startTime - curve.delay
            if (t >= curve.length) return target
            return FloatArray(target.size) {
                target[it] + curve.displacement(t, start[it].toDouble(), startVelocity[it].toDouble()).toFloat()
            }
        }

        fun velocity(time: Double): FloatArray {
            val t = time - startTime - curve.delay
            if (t <= 0 || t >= curve.length) return FloatArray(target.size)
            return FloatArray(target.size) {
                curve.velocity(t, start[it].toDouble(), startVelocity[it].toDouble()).toFloat()
            }
        }

        fun settledAt(): Double = startTime + curve.delay + curve.length
    }

    private val channels = LinkedHashMap<Pair<String, KeyPath>, Channel>()
    private val byLayer = HashMap<Layer, MutableList<Channel>>()

    var stateName: String? = null
        private set

    fun resolve(scene: Scene, dark: Boolean): String? {
        val variant = scene.stateName + if (dark) " Dark" else " Light"
        return when {
            variant in document.states -> variant
            scene.stateName in document.states -> scene.stateName
            else -> null
        }
    }

    fun moveTo(scene: Scene, dark: Boolean, time: Double, animated: Boolean) {
        val next = resolve(scene, dark)
        if (next == stateName && animated) return
        val transition = if (animated) findTransition(stateName.orEmpty(), next.orEmpty()) else emptyList()
        val wanted = LinkedHashMap<Pair<String, KeyPath>, FloatArray>()
        document.states[next].orEmpty().forEach { wanted[it.targetId to it.key] = it.value }
        for (key in wanted.keys + channels.keys) {
            val layer = document.layersById[key.first] ?: continue
            val target = wanted[key] ?: layer.base.get(key.second) ?: continue
            val channel = channels.getOrPut(key) {
                Channel(layer, key.second).also { created ->
                    created.target = layer.base.get(key.second) ?: target
                    created.start = FloatArray(created.target.size)
                    created.startVelocity = FloatArray(created.target.size)
                    byLayer.getOrPut(layer) { ArrayList() }.add(created)
                    layer.steered = true
                }
            }
            retarget(channel, target, time, animated, transition)
        }
        stateName = next
    }

    private fun retarget(
        channel: Channel,
        target: FloatArray,
        time: Double,
        animated: Boolean,
        transition: List<TransitionElement>,
    ) {
        val sizesMatch = channel.target.size == target.size
        if (animated && sizesMatch) {
            val now = channel.value(time)
            val velocity = channel.velocity(time)
            channel.curve = transition.firstOrNull {
                it.key == channel.key && it.targetId == channel.layer.id
            }?.curve ?: SpringCurve.STANDARD
            channel.start = FloatArray(target.size) { now[it] - target[it] }
            channel.startVelocity = velocity
            channel.startTime = time
        } else {
            channel.start = FloatArray(target.size)
            channel.startVelocity = FloatArray(target.size)
            channel.startTime = time - 1000
            channel.curve = SpringCurve.STANDARD
        }
        channel.target = target
    }

    private fun findTransition(from: String, to: String): List<TransitionElement> {
        val matches = document.transitions.filter {
            (it.from == from || it.from == "*") && (it.to == to || it.to == "*")
        }.sortedByDescending { (if (it.to == to) 2 else 0) + (if (it.from == from) 1 else 0) }
        return matches.flatMap { it.elements }
    }

    fun apply(layer: Layer, props: Props, time: Double) {
        if (layer.steered) byLayer[layer]?.forEach { props.set(it.key, it.value(time)) }
    }

    fun isTransitioning(time: Double): Boolean = channels.values.any { time < it.settledAt() }
}

fun Layer.evaluate(controller: StateController?, stateTime: Double, layerTime: Double) {
    if (settled && !steered && animations.isEmpty()) return
    settled = true
    current.set(base)
    controller?.apply(this, current, stateTime)
    for (animation in animations) {
        if (animation.key == KeyPath.CONTENTS) {
            animation.imageAt(layerTime)?.let { current.contents = it }
            continue
        }
        val value = animation.valueAt(layerTime) ?: continue
        if (animation.additive) {
            val existing = current.get(animation.key) ?: continue
            if (existing.size == value.size) {
                current.set(animation.key, FloatArray(value.size) { existing[it] + value[it] })
            }
        } else {
            current.set(animation.key, value)
        }
    }
}
