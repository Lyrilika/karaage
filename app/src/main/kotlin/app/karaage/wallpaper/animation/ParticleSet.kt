package app.karaage.wallpaper.animation

import app.karaage.wallpaper.scene.EmitterCell

class ParticleSet(val cell: EmitterCell, capacity: Int) {
    val data = FloatArray(capacity * STRIDE)
    var count = 0
    internal var debt = 0f

    companion object {
        const val STRIDE = 14
        const val X = 0
        const val Y = 1
        const val VX = 2
        const val VY = 3
        const val AGE = 4
        const val LIFE = 5
        const val SCALE = 6
        const val ANGLE = 7
        const val SPIN = 8
        const val RED = 9
        const val GREEN = 10
        const val BLUE = 11
        const val ALPHA = 12
    }
}
