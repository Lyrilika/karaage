package app.karaage.wallpaper.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

class TiltSensor(context: Context, private val onTilt: (Float, Float) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private var running = false
    private var restX = Float.NaN
    private var restY = Float.NaN
    private var sentX = Float.NaN
    private var sentY = Float.NaN
    private var x = 0f
    private var y = 0f

    fun start() {
        if (running || sensor == null) return
        running = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        running = false
        manager.unregisterListener(this)
        restX = Float.NaN
    }

    override fun onSensorChanged(event: SensorEvent) {
        val gx = event.values[0] / SensorManager.GRAVITY_EARTH
        val gy = event.values[1] / SensorManager.GRAVITY_EARTH
        if (restX.isNaN()) {
            restX = gx
            restY = gy
        }
        restX += (gx - restX) * RECENTRE
        restY += (gy - restY) * RECENTRE
        x += (((restX - gx) / RANGE).coerceIn(-1f, 1f) - x) * SMOOTHING
        y += (((restY - gy) / RANGE).coerceIn(-1f, 1f) - y) * SMOOTHING
        val nextX = quantise(x)
        val nextY = quantise(y)
        if (nextX == sentX && nextY == sentY) return
        sentX = nextX
        sentY = nextY
        onTilt(nextX, nextY)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun quantise(v: Float) = Math.round(v * 500) / 500f

    private companion object {
        const val RANGE = 0.35f
        const val RECENTRE = 0.004f
        const val SMOOTHING = 0.2f
    }
}
