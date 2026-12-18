package com.sevenstudio.klok.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock

/**
 * Pure state machine for flip-to-snooze detection.
 *
 * Requires a real physical state transition from non-face-down (`z > -3.0 m/s^2`) to sustained
 * face-down (`z < -8.0 m/s^2` for at least 400ms) so phones left face-down overnight on a
 * nightstand NEVER auto-snooze when an alarm starts ringing.
 */
class FlipToSnoozeStateMachine(
    private val nonFaceDownThresholdZ: Float = NON_FACE_DOWN_THRESHOLD_Z,
    private val faceDownThresholdZ: Float = FACE_DOWN_THRESHOLD_Z,
    private val holdDurationMs: Long = SUSTAINED_FACE_DOWN_MS,
) {
    private var armed: Boolean = false
    private var faceDownSinceMs: Long? = null
    private var triggered: Boolean = false

    fun reset() {
        armed = false
        faceDownSinceMs = null
        triggered = false
    }

    /**
     * Feeds a gravity Z-axis reading (`m/s^2`) at monotonic timestamp [nowMs].
     * Returns `true` exactly once when a deliberate flip-to-face-down gesture completes.
     */
    fun onGravityZ(z: Float, nowMs: Long): Boolean {
        if (triggered) return false

        if (!armed) {
            if (z > nonFaceDownThresholdZ) {
                armed = true
            }
            return false
        }

        if (z < faceDownThresholdZ) {
            val startedAt = faceDownSinceMs
            if (startedAt == null) {
                faceDownSinceMs = nowMs
                return false
            }
            if (nowMs - startedAt >= holdDurationMs) {
                triggered = true
                return true
            }
            return false
        } else {
            faceDownSinceMs = null
            return false
        }
    }

    companion object {
        const val NON_FACE_DOWN_THRESHOLD_Z = -3.0f
        const val FACE_DOWN_THRESHOLD_Z = -8.0f
        const val SUSTAINED_FACE_DOWN_MS = 400L
    }
}

/**
 * Registers `Sensor.TYPE_GRAVITY` (fallback `Sensor.TYPE_ACCELEROMETER`) ONLY while an alarm
 * is actively ringing, and invokes [onFlipDetected] when the user flips the phone face-down.
 */
class FlipToSnoozeDetector(
    context: Context,
    private val onFlipDetected: () -> Unit,
) : SensorEventListener {

    private val sensorManager: SensorManager? =
        context.applicationContext.getSystemService(SensorManager::class.java)
    private val stateMachine = FlipToSnoozeStateMachine()
    private var registered = false

    fun start() {
        stop()
        val manager = sensorManager ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return

        stateMachine.reset()
        registered = runCatching {
            manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
    }

    fun stop() {
        if (registered) {
            runCatching { sensorManager?.unregisterListener(this) }
            registered = false
        }
        stateMachine.reset()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val values = event?.values ?: return
        if (values.size < 3) return
        val z = values[2]
        if (stateMachine.onGravityZ(z, SystemClock.elapsedRealtime())) {
            stop()
            onFlipDetected()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
