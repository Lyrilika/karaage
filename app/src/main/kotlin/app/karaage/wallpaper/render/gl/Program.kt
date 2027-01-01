package app.karaage.wallpaper.render.gl

import android.opengl.GLES30

class Uniform(private val location: Int) {
    private val last = FloatArray(16) { Float.NaN }

    private fun keeps(index: Int, value: Float): Boolean {
        if (last[index] == value) return true
        last[index] = value
        return false
    }

    fun set(x: Int) {
        if (location >= 0 && !keeps(0, x.toFloat())) GLES30.glUniform1i(location, x)
    }

    fun set(x: Int, y: Int) {
        if (location >= 0 && !(keeps(0, x.toFloat()) and keeps(1, y.toFloat()))) GLES30.glUniform2i(location, x, y)
    }

    fun set(x: Float) {
        if (location >= 0 && !keeps(0, x)) GLES30.glUniform1f(location, x)
    }

    fun set(x: Float, y: Float) {
        if (location >= 0 && !(keeps(0, x) and keeps(1, y))) GLES30.glUniform2f(location, x, y)
    }

    fun set(x: Float, y: Float, z: Float, w: Float) {
        if (location < 0) return
        if (!(keeps(0, x) and keeps(1, y) and keeps(2, z) and keeps(3, w))) GLES30.glUniform4f(location, x, y, z, w)
    }

    fun matrix(m: FloatArray) {
        if (location < 0) return
        var same = true
        for (i in 0 until 16) same = keeps(i, m[i]) and same
        if (!same) GLES30.glUniformMatrix4fv(location, 1, false, m, 0)
    }

    fun vectors(values: FloatArray, count: Int) {
        if (location >= 0) GLES30.glUniform4fv(location, count, values, 0)
    }

    fun floats(values: FloatArray, count: Int) {
        if (location >= 0) GLES30.glUniform1fv(location, count, values, 0)
    }
}

class Program(vertex: String, fragment: String) {
    val id: Int = GLES30.glCreateProgram()

    init {
        val parts = listOf(
            compile(GLES30.GL_VERTEX_SHADER, vertex),
            compile(GLES30.GL_FRAGMENT_SHADER, fragment),
        )
        parts.forEach { GLES30.glAttachShader(id, it) }
        GLES30.glLinkProgram(id)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { GLES30.glGetProgramInfoLog(id) }
        parts.forEach { GLES30.glDeleteShader(it) }
        GLES30.glUseProgram(id)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "uTexture"), 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "uBackdrop"), 1)
    }

    val matrix = find("uMatrix")
    val area = find("uArea")
    val pad = find("uPad")
    val bounds = find("uBounds")
    val viewport = find("uViewport")
    val shift = find("uShift")
    val background = find("uBackground")
    val borderColor = find("uBorderColor")
    val borderWidth = find("uBorderWidth")
    val radius = find("uRadius")
    val opacity = find("uOpacity")
    val mask = find("uMask")
    val hasTexture = find("uHasTexture")
    val textureRect = find("uTextureRect")
    val flip = find("uFlip")
    val mirror = find("uMirror")
    val hasColorMatrix = find("uHasColorMatrix")
    val colorMatrix = find("uColorMatrix")
    val colorBias = find("uColorBias")
    val gradientType = find("uGradientType")
    val stopCount = find("uStopCount")
    val stops = find("uStops")
    val locations = find("uLocations")
    val gradientLine = find("uGradientLine")
    val step = find("uStep")
    val sigma = find("uSigma")

    private fun find(name: String): Uniform = Uniform(GLES30.glGetUniformLocation(id, name))

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { GLES30.glGetShaderInfoLog(shader) }
        return shader
    }
}

object Blend {
    private val codes = mapOf(
        "multiply" to 1, "screen" to 2, "overlay" to 3, "darken" to 4, "lighten" to 5, "colorDodge" to 6,
        "colorBurn" to 7, "softLight" to 8, "hardLight" to 9, "difference" to 10, "exclusion" to 11,
        "hue" to 12, "saturation" to 13, "color" to 14, "luminosity" to 15, "linearBurn" to 16, "plusD" to 16,
    )

    const val COUNT = 16

    fun code(mode: String?): Int = codes[mode] ?: 0
    fun isAdditive(mode: String?): Boolean = mode == "plusL" || mode == "linearDodge"
}
