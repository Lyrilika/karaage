package app.karaage.wallpaper.scene

import app.karaage.wallpaper.math.Mat4
import app.karaage.wallpaper.math.Transform

class Props {
    var x = 0f
    var y = 0f
    var z = 0f
    var anchorX = 0.5f
    var anchorY = 0.5f
    var boundsX = 0f
    var boundsY = 0f
    var width = 0f
    var height = 0f
    var opacity = 1f
    var hidden = false
    val transform = Transform()
    var background = CLEAR
    var borderColor = BLACK
    var borderWidth = 0f
    var cornerRadius = 0f
    var contents: String? = null
    var colors: FloatArray = EMPTY
    var locations: FloatArray = EMPTY
    var startX = 0.5f
    var startY = 0f
    var endX = 0.5f
    var endY = 1f
    var emitterX = 0f
    var emitterY = 0f
    var emitterWidth = 0f
    var emitterHeight = 0f
    var birthRate = 1f

    fun set(o: Props) {
        x = o.x; y = o.y; z = o.z
        anchorX = o.anchorX; anchorY = o.anchorY
        boundsX = o.boundsX; boundsY = o.boundsY
        width = o.width; height = o.height
        opacity = o.opacity; hidden = o.hidden
        transform.set(o.transform)
        background = o.background
        borderColor = o.borderColor; borderWidth = o.borderWidth
        cornerRadius = o.cornerRadius
        contents = o.contents
        colors = o.colors; locations = o.locations
        startX = o.startX; startY = o.startY; endX = o.endX; endY = o.endY
        emitterX = o.emitterX; emitterY = o.emitterY
        emitterWidth = o.emitterWidth; emitterHeight = o.emitterHeight
        birthRate = o.birthRate
    }

    fun get(key: KeyPath): FloatArray? = when (key) {
        KeyPath.POSITION -> floatArrayOf(x, y)
        KeyPath.POSITION_X -> floatArrayOf(x)
        KeyPath.POSITION_Y -> floatArrayOf(y)
        KeyPath.Z_POSITION -> floatArrayOf(z)
        KeyPath.ANCHOR -> floatArrayOf(anchorX, anchorY)
        KeyPath.ANCHOR_X -> floatArrayOf(anchorX)
        KeyPath.ANCHOR_Y -> floatArrayOf(anchorY)
        KeyPath.BOUNDS -> floatArrayOf(boundsX, boundsY, width, height)
        KeyPath.BOUNDS_ORIGIN -> floatArrayOf(boundsX, boundsY)
        KeyPath.BOUNDS_X -> floatArrayOf(boundsX)
        KeyPath.BOUNDS_Y -> floatArrayOf(boundsY)
        KeyPath.BOUNDS_SIZE -> floatArrayOf(width, height)
        KeyPath.BOUNDS_WIDTH -> floatArrayOf(width)
        KeyPath.BOUNDS_HEIGHT -> floatArrayOf(height)
        KeyPath.OPACITY -> floatArrayOf(opacity)
        KeyPath.HIDDEN -> floatArrayOf(if (hidden) 1f else 0f)
        KeyPath.TRANSLATION -> floatArrayOf(transform.tx, transform.ty)
        KeyPath.TRANSLATION_X -> floatArrayOf(transform.tx)
        KeyPath.TRANSLATION_Y -> floatArrayOf(transform.ty)
        KeyPath.TRANSLATION_Z -> floatArrayOf(transform.tz)
        KeyPath.SCALE, KeyPath.SCALE_X -> floatArrayOf(transform.sx)
        KeyPath.SCALE_Y -> floatArrayOf(transform.sy)
        KeyPath.ROTATION_X -> floatArrayOf(transform.rx)
        KeyPath.ROTATION_Y -> floatArrayOf(transform.ry)
        KeyPath.ROTATION_Z -> floatArrayOf(transform.rz)
        KeyPath.BACKGROUND_COLOR -> background.copyOf()
        KeyPath.BORDER_COLOR -> borderColor.copyOf()
        KeyPath.BORDER_WIDTH -> floatArrayOf(borderWidth)
        KeyPath.CORNER_RADIUS -> floatArrayOf(cornerRadius)
        KeyPath.COLORS -> colors.copyOf()
        KeyPath.LOCATIONS -> locations.copyOf()
        KeyPath.START_POINT -> floatArrayOf(startX, startY)
        KeyPath.END_POINT -> floatArrayOf(endX, endY)
        KeyPath.EMITTER_POSITION -> floatArrayOf(emitterX, emitterY)
        KeyPath.EMITTER_SIZE -> floatArrayOf(emitterWidth, emitterHeight)
        KeyPath.BIRTH_RATE -> floatArrayOf(birthRate)
        KeyPath.TRANSFORM, KeyPath.CONTENTS -> null
    }

    fun set(key: KeyPath, v: FloatArray) {
        if (v.size < key.components || v.isEmpty()) return
        when (key) {
            KeyPath.POSITION -> { x = v[0]; y = v[1] }
            KeyPath.POSITION_X -> x = v[0]
            KeyPath.POSITION_Y -> y = v[0]
            KeyPath.Z_POSITION -> z = v[0]
            KeyPath.ANCHOR -> { anchorX = v[0]; anchorY = v[1] }
            KeyPath.ANCHOR_X -> anchorX = v[0]
            KeyPath.ANCHOR_Y -> anchorY = v[0]
            KeyPath.BOUNDS -> { boundsX = v[0]; boundsY = v[1]; width = v[2]; height = v[3] }
            KeyPath.BOUNDS_ORIGIN -> { boundsX = v[0]; boundsY = v[1] }
            KeyPath.BOUNDS_X -> boundsX = v[0]
            KeyPath.BOUNDS_Y -> boundsY = v[0]
            KeyPath.BOUNDS_SIZE -> { width = v[0]; height = v[1] }
            KeyPath.BOUNDS_WIDTH -> width = v[0]
            KeyPath.BOUNDS_HEIGHT -> height = v[0]
            KeyPath.OPACITY -> opacity = v[0].coerceIn(0f, 1f)
            KeyPath.HIDDEN -> hidden = v[0] != 0f
            KeyPath.TRANSFORM -> transform.set(Transform.fromMatrix(Mat4(v.copyOf(16))))
            KeyPath.TRANSLATION -> { transform.tx = v[0]; transform.ty = v[1] }
            KeyPath.TRANSLATION_X -> transform.tx = v[0]
            KeyPath.TRANSLATION_Y -> transform.ty = v[0]
            KeyPath.TRANSLATION_Z -> transform.tz = v[0]
            KeyPath.SCALE -> { transform.sx = v[0]; transform.sy = v[0] }
            KeyPath.SCALE_X -> transform.sx = v[0]
            KeyPath.SCALE_Y -> transform.sy = v[0]
            KeyPath.ROTATION_X -> transform.rx = v[0]
            KeyPath.ROTATION_Y -> transform.ry = v[0]
            KeyPath.ROTATION_Z -> transform.rz = v[0]
            KeyPath.BACKGROUND_COLOR -> background = v
            KeyPath.BORDER_COLOR -> borderColor = v
            KeyPath.BORDER_WIDTH -> borderWidth = v[0]
            KeyPath.CORNER_RADIUS -> cornerRadius = v[0]
            KeyPath.COLORS -> colors = v
            KeyPath.LOCATIONS -> locations = v
            KeyPath.START_POINT -> { startX = v[0]; startY = v[1] }
            KeyPath.END_POINT -> { endX = v[0]; endY = v[1] }
            KeyPath.EMITTER_POSITION -> { emitterX = v[0]; emitterY = v[1] }
            KeyPath.EMITTER_SIZE -> { emitterWidth = v[0]; emitterHeight = v[1] }
            KeyPath.BIRTH_RATE -> birthRate = v[0]
            KeyPath.CONTENTS -> Unit
        }
    }

    companion object {
        val CLEAR = floatArrayOf(0f, 0f, 0f, 0f)
        val BLACK = floatArrayOf(0f, 0f, 0f, 1f)
        val EMPTY = FloatArray(0)
    }
}
