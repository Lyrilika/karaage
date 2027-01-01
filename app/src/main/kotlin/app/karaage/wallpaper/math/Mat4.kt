package app.karaage.wallpaper.math

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class Mat4(val m: FloatArray) {
    constructor() : this(FloatArray(16)) {
        setIdentity()
    }

    fun setIdentity(): Mat4 {
        m.fill(0f)
        m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f
        return this
    }

    fun set(other: Mat4): Mat4 {
        other.m.copyInto(m)
        return this
    }

    fun multiply(b: Mat4): Mat4 = multiply(b.m)

    fun multiply(n: FloatArray): Mat4 {
        val r = scratch.get()!!
        for (c in 0..3) for (row in 0..3) {
            r[c * 4 + row] = m[row] * n[c * 4] + m[4 + row] * n[c * 4 + 1] +
                m[8 + row] * n[c * 4 + 2] + m[12 + row] * n[c * 4 + 3]
        }
        r.copyInto(m)
        return this
    }

    fun translate(x: Float, y: Float, z: Float = 0f): Mat4 {
        for (i in 0..3) m[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z
        return this
    }

    fun scale(x: Float, y: Float, z: Float = 1f): Mat4 {
        for (i in 0..3) {
            m[i] *= x
            m[4 + i] *= y
            m[8 + i] *= z
        }
        return this
    }

    fun rotate(radians: Float, x: Float, y: Float, z: Float): Mat4 {
        val length = sqrt(x * x + y * y + z * z)
        if (radians == 0f || length == 0f) return this
        val ux = x / length
        val uy = y / length
        val uz = z / length
        val c = cos(radians)
        val s = sin(radians)
        if (uz == 1f) return turn(0, 4, c, s)
        if (uy == 1f) return turn(8, 0, c, s)
        if (ux == 1f) return turn(4, 8, c, s)
        val t = 1 - c
        return multiply(
            Mat4(
                floatArrayOf(
                    t * ux * ux + c, t * ux * uy + s * uz, t * ux * uz - s * uy, 0f,
                    t * ux * uy - s * uz, t * uy * uy + c, t * uy * uz + s * ux, 0f,
                    t * ux * uz + s * uy, t * uy * uz - s * ux, t * uz * uz + c, 0f,
                    0f, 0f, 0f, 1f,
                ),
            ),
        )
    }

    private fun turn(a: Int, b: Int, c: Float, s: Float): Mat4 {
        for (i in 0..3) {
            val p = m[a + i]
            val q = m[b + i]
            m[a + i] = p * c + q * s
            m[b + i] = q * c - p * s
        }
        return this
    }

    fun perspective(distance: Float): Mat4 {
        if (distance == 0f) return this
        return multiply(Mat4().also { it.m[11] = -1f / distance })
    }

    fun mapX(x: Float, y: Float): Float = (m[0] * x + m[4] * y + m[12]) / w(x, y)
    fun mapY(x: Float, y: Float): Float = (m[1] * x + m[5] * y + m[13]) / w(x, y)
    fun w(x: Float, y: Float): Float = m[3] * x + m[7] * y + m[15]

    private companion object {
        val scratch: ThreadLocal<FloatArray> = ThreadLocal.withInitial { FloatArray(16) }
    }
}
