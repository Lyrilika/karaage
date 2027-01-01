package app.karaage.wallpaper.scene

import app.karaage.wallpaper.animation.PropertyAnimation
import app.karaage.wallpaper.math.Mat4

enum class LayerKind { PLAIN, TRANSFORM, GRADIENT, EMITTER, TEXT, REPLICATOR, BACKDROP, UNSUPPORTED }

enum class GradientType { AXIAL, RADIAL, CONIC }

class LayerFilter(val type: String, val amount: Float)

class EmitterCell(
    val contents: String?,
    val contentsScale: Float,
    val birthRate: Float,
    val lifetime: Float,
    val lifetimeRange: Float,
    val velocity: Float,
    val velocityRange: Float,
    val emissionLongitude: Float,
    val emissionRange: Float,
    val xAcceleration: Float,
    val yAcceleration: Float,
    val scale: Float,
    val scaleRange: Float,
    val scaleSpeed: Float,
    val spin: Float,
    val spinRange: Float,
    val color: FloatArray,
    val colorRange: FloatArray,
    val colorSpeed: FloatArray,
)

class TextSpec(
    val text: String,
    val font: String,
    val size: Float,
    val color: FloatArray,
    val alignment: String,
    val wrapped: Boolean,
)

class Layer(val id: String, val name: String, val kind: LayerKind) {
    val base = Props()
    val current = Props()
    val sublayers = ArrayList<Layer>()
    val animations = ArrayList<PropertyAnimation>()
    val filters = ArrayList<LayerFilter>()
    var blendMode: String? = null
    var filtersBackdrop = false
    var steered = false
    internal var settled = false
    var masksToBounds = false
    var geometryFlipped = false
    var mirrored = false
    var speed = 1f
    var beginTime = 0.0
    var timeOffset = 0.0
    var contentsGravity = "resize"
    var sublayerTransform: Mat4? = null
    var gradientType = GradientType.AXIAL
    var cells: List<EmitterCell> = emptyList()
    var emitterShape = "point"
    var emitterMode = "volume"
    var additive = false
    var instanceCount = 1
    var instanceDelay = 0.0
    var instanceTransform: Mat4? = null
    var text: TextSpec? = null

    val cuts: Boolean get() = blendMode == "destOut" || blendMode == "destIn"
    val isolates: Boolean by lazy(LazyThreadSafetyMode.NONE) { sublayers.any { it.cuts } }
    val blurs: Boolean by lazy(LazyThreadSafetyMode.NONE) { filters.any { it.type == "gaussianBlur" } }
    val sequence: PropertyAnimation? by lazy(LazyThreadSafetyMode.NONE) { animations.lastOrNull { it.key == KeyPath.CONTENTS } }

    fun walk(block: (Layer) -> Unit) {
        block(this)
        sublayers.forEach { it.walk(block) }
    }

    fun localTime(parentTime: Double): Double = (parentTime - beginTime) * speed + timeOffset
}
