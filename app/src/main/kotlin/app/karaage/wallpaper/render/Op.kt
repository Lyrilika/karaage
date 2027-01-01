package app.karaage.wallpaper.render

import app.karaage.wallpaper.animation.EmitterSimulation
import app.karaage.wallpaper.render.gl.Target
import app.karaage.wallpaper.render.texture.Texture
import app.karaage.wallpaper.scene.GradientType
import app.karaage.wallpaper.scene.LayerFilter
import app.karaage.wallpaper.scene.Props
import kotlin.math.abs

enum class OpKind { QUAD, PARTICLES, GROUP }

class Op {
    var kind = OpKind.QUAD
    val matrix = FloatArray(16)
    val corners = FloatArray(8)
    var perspective = false
    val clip = IntArray(4)
    val box = IntArray(4)
    val area = IntArray(4)
    val origin = IntArray(2)
    val bounds = FloatArray(4)
    var opacity = 1f
    var mode: String? = null
    var radius = 0f
    var mask = false
    var pad = 0f
    var background = Props.CLEAR
    var borderColor = Props.BLACK
    var borderWidth = 0f
    var texture: Texture? = null
    val rect = FloatArray(4)
    var flipped = false
    var mirrored = false
    var gradient: GradientType? = null
    var colors = Props.EMPTY
    var locations = Props.EMPTY
    val line = FloatArray(4)
    var filters: List<LayerFilter> = emptyList()
    var simulation: EmitterSimulation? = null
    val sprites = ArrayList<Texture?>()
    var additive = false
    var sigma = 0f
    var solid = false
    var target: Target? = null
    var nested: DisplayList? = null

    val children: DisplayList get() = nested ?: DisplayList().also { nested = it }

    fun reset(next: OpKind) {
        kind = next
        perspective = false
        opacity = 1f
        mode = null
        radius = 0f
        mask = false
        pad = 0f
        background = Props.CLEAR
        borderColor = Props.BLACK
        borderWidth = 0f
        texture = null
        flipped = false
        mirrored = false
        gradient = null
        colors = Props.EMPTY
        locations = Props.EMPTY
        filters = emptyList()
        simulation = null
        additive = false
        sigma = 0f
        solid = false
        nested?.clear()
    }

    fun matches(o: Op): Boolean {
        if (kind != o.kind || kind == OpKind.PARTICLES || mode != o.mode || mask != o.mask) return false
        if (abs(opacity - o.opacity) > OPACITY_STEP || !clip.contentEquals(o.clip)) return false
        if (filters !== o.filters && filters != o.filters) return false
        if (kind == OpKind.GROUP) {
            if (mask && !placedLike(o)) return false
            return box.contentEquals(o.box) && contentMatches(o)
        }
        return texture === o.texture && flipped == o.flipped && mirrored == o.mirrored && gradient == o.gradient &&
            borderWidth == o.borderWidth && placedLike(o) && same(rect, o.rect) &&
            same(background, o.background) && same(borderColor, o.borderColor) &&
            same(colors, o.colors) && same(locations, o.locations) && same(line, o.line)
    }

    fun contentMatches(o: Op): Boolean =
        sigma == o.sigma && area.contentEquals(o.area) && children.matches(o.children)

    fun adopt(o: Op) {
        val mine = nested
        nested = o.nested
        o.nested = mine
        target = o.target
        o.target = null
        origin[0] = o.origin[0]
        origin[1] = o.origin[1]
    }

    private fun placedLike(o: Op): Boolean {
        if (radius != o.radius || perspective != o.perspective || !same(bounds, o.bounds)) return false
        if (perspective) return same(matrix, o.matrix)
        for (i in corners.indices) if (!(abs(corners[i] - o.corners[i]) <= PIXEL_STEP)) return false
        return true
    }

    private fun same(a: FloatArray, b: FloatArray): Boolean = a === b || a.contentEquals(b)

    private companion object {
        const val PIXEL_STEP = 0.002f
        const val OPACITY_STEP = 0.0009f
    }
}
