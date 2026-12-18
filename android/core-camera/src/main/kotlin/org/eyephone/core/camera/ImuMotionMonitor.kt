package org.eyephone.core.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import org.eyephone.core.telemetry.MotionState

/**
 * Monitors phone pitch and walking cadence via IMU sensors to drive horizon normalization
 * and adaptive FPS throttling. Degrades cleanly if hardware sensors are unavailable.
 */
class ImuMotionMonitor(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gravitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val linearAccelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

    @Volatile
    var pitchRad: Float = 0f
        private set

    @Volatile
    var motionState: MotionState = MotionState.WALKING
        private set

    @Volatile
    var isTurningRapidly: Boolean = false
        private set

    /** Ambient light in lux from hardware TYPE_LIGHT sensor, or null if unavailable. */
    @Volatile
    var ambientLux: Float? = null
        private set

    private var smoothedAccelMag = 0f
    private var smoothedAngularRate = 0f
    private var lastMovementMs = 0L

    fun start() {
        val mgr = sensorManager ?: return
        gravitySensor?.let { mgr.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        linearAccelSensor?.let { mgr.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyroSensor?.let { mgr.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        lightSensor?.let { mgr.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        if (linearAccelSensor == null) {
            // Safe conservative default when linear acceleration hardware is absent.
            motionState = MotionState.WALKING
        }
        isTurningRapidly = false
        ambientLux = null
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        isTurningRapidly = false
        smoothedAngularRate = 0f
        ambientLux = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val horiz = sqrt((x * x + y * y).toDouble()).toFloat().coerceAtLeast(1e-3f)
                // Upright portrait phone has z ~ 0, y ~ 9.8 -> pitch near 0.
                pitchRad = atan2(-z, horiz)
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
                smoothedAccelMag = smoothedAccelMag * 0.8f + mag * 0.2f

                val now = SystemClock.elapsedRealtime()
                if (smoothedAccelMag > 2.4f) {
                    motionState = MotionState.FAST_MOVING
                    lastMovementMs = now
                } else if (smoothedAccelMag > 0.45f) {
                    motionState = MotionState.WALKING
                    lastMovementMs = now
                } else if (now - lastMovementMs > 1_500L) {
                    motionState = MotionState.STATIONARY
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                val wx = event.values[0]
                val wy = event.values[1]
                val wz = event.values[2]
                // Focus on yaw/pan rotation in portrait or landscape orientations.
                val rate = maxOf(abs(wx), abs(wy), abs(wz))
                smoothedAngularRate = smoothedAngularRate * 0.65f + rate * 0.35f
                isTurningRapidly = smoothedAngularRate >= RAPID_TURN_RAD_PER_SEC
            }
            Sensor.TYPE_LIGHT -> {
                val lux = event.values[0]
                if (lux.isFinite() && lux >= 0f) {
                    ambientLux = lux
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val RAPID_TURN_RAD_PER_SEC = 1.15f
    }
}
