package app.karaage.wallpaper.render.gl

import android.opengl.GLES30

class Pipeline {
    private var program = UNKNOWN
    private var array = UNKNOWN
    private var unit = UNKNOWN
    private val textures = intArrayOf(UNKNOWN, UNKNOWN)
    private var source = UNKNOWN
    private var destination = UNKNOWN
    private val scissor = IntArray(4)

    fun reset() {
        program = UNKNOWN
        array = UNKNOWN
        source = UNKNOWN
        destination = UNKNOWN
        scissor.fill(UNKNOWN)
        forgetTextures()
    }

    fun forgetTextures() {
        unit = UNKNOWN
        textures.fill(UNKNOWN)
    }

    fun use(next: Program) {
        if (program == next.id) return
        program = next.id
        GLES30.glUseProgram(program)
    }

    fun array(next: Int) {
        if (array == next) return
        array = next
        GLES30.glBindVertexArray(next)
    }

    fun activate(at: Int) {
        if (unit == at) return
        unit = at
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + at)
    }

    fun texture(at: Int, id: Int) {
        if (textures[at] == id) return
        activate(at)
        textures[at] = id
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
    }

    fun replace() {
        if (source == OFF) return
        source = OFF
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    fun mix(from: Int, onto: Int) {
        if (source == from && destination == onto) return
        if (source == OFF || source == UNKNOWN) GLES30.glEnable(GLES30.GL_BLEND)
        source = from
        destination = onto
        GLES30.glBlendFunc(from, onto)
    }

    fun scissor(x: Int, y: Int, width: Int, height: Int) {
        if (scissor[0] == x && scissor[1] == y && scissor[2] == width && scissor[3] == height) return
        scissor[0] = x
        scissor[1] = y
        scissor[2] = width
        scissor[3] = height
        GLES30.glScissor(x, y, width, height)
    }

    private companion object {
        const val UNKNOWN = Int.MIN_VALUE
        const val OFF = -1
    }
}
