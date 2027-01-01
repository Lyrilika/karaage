package app.karaage.wallpaper.scene

import app.karaage.wallpaper.animation.TransitionCurve

class StateValue(val targetId: String, val key: KeyPath, val value: FloatArray)

class TransitionElement(val targetId: String, val key: KeyPath, val curve: TransitionCurve)

class StateTransition(val from: String, val to: String, val elements: List<TransitionElement>)

class Parallax(val layerName: String, val key: KeyPath, val horizontal: Boolean, val min: Float, val max: Float)

class CamlDocument(
    val root: Layer,
    val states: Map<String, List<StateValue>>,
    val transitions: List<StateTransition>,
    val parallax: List<Parallax>,
    val warnings: Set<String>,
) {
    val layersById: Map<String, Layer> = buildMap { root.walk { putIfAbsent(it.id, it) } }

    fun imageSources(): Set<String> = buildSet {
        root.walk { layer ->
            layer.base.contents?.let(::add)
            layer.cells.forEach { cell -> cell.contents?.let(::add) }
            layer.animations.forEach { addAll(it.images) }
        }
    }
}
