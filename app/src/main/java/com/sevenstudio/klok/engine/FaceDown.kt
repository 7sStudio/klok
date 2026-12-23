package com.sevenstudio.klok.engine

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.FaceDownMode
import java.time.ZoneId
import kotlin.math.abs

/**
 * Tells a phone laid on its face from one held above the face in bed: it lies flat, its screen is
 * covered, and it does not move at all for a while.
 */
internal class FaceDownDetector(private val holdMs: Long = 2_000L) {
    private var since: Long? = null
    private var rest = FloatArray(3)

    fun reset() {
        since = null
    }

    /** Feeds one accelerometer reading in m/s\u00B2. True once the phone has come to rest face down. */
    fun onReading(x: Float, y: Float, z: Float, covered: Boolean, nowMs: Long): Boolean {
        val still = since != null && abs(x - rest[0]) < STILL && abs(y - rest[1]) < STILL && abs(z - rest[2]) < STILL
        if (z > FLAT_Z || !covered) {
            since = null
            return false
        }
        if (!still) {
            since = nowMs
            rest = floatArrayOf(x, y, z)
            return false
        }
        return nowMs - (since ?: nowMs) >= holdMs
    }

    private companion object {
        const val FLAT_Z = -9.0f
        const val STILL = 0.3f
    }
}

/**
 * Waits through the evening for the phone to be laid face down, then turns on [NightQuiet].
 *
 * It costs next to nothing: the proximity sensor wakes the phone when something covers the screen,
 * and only then is its position measured, for a few seconds.
 */
class FaceDownWatchService : Service(), SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private val detector = FaceDownDetector()
    private lateinit var sensors: SensorManager
    private lateinit var store: DirectBootAlarmStore
    private var proximity: Sensor? = null
    private var covered = false
    private var measuring = false
    private var wakeLock: PowerManager.WakeLock? = null

    /** The screen going dark is the other moment at which phones are put away. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) = measure()
    }
    private val stopMeasuring = Runnable {
        if (measuring) sensors.unregisterListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
        measuring = false
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        sensors = getSystemService(SensorManager::class.java)
        store = DirectBootAlarmStore(this)
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "klok:face-down")?.apply { setReferenceCounted(false) }
        show()
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        proximity = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.takeIf {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        show()
        return START_STICKY
    }

    private fun show() {
        val now = System.currentTimeMillis()
        val check = if (store.getRingingSettings().goodnightCheckEnabled) {
            runCatching { Goodnight.look(this, store, now, ZoneId.systemDefault()) }.getOrNull()
        } else {
            null
        }
        runCatching {
            ServiceCompat.startForeground(
                this, Goodnight.NOTIFICATION_ID, Goodnight.notification(this, check, told = Goodnight.told(this)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
            )
            if (check != null) AlarmNotificationHelper.cancelNextAlarmNotification(this)
        }.onFailure {
            Log.w(TAG, "Unable to watch for the phone being laid face down", it)
            stopSelf()
        }
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(stopMeasuring)
        stopMeasuring.run()
        sensors.unregisterListener(this)
        runCatching { unregisterReceiver(screenOff) }
        super.onDestroy()
    }

    private fun measure() {
        if (NightQuiet.isOn(this)) return
        val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        wakeLock?.acquire(MEASURE_MS + 1_000L)
        handler.removeCallbacks(stopMeasuring)
        handler.postDelayed(stopMeasuring, MEASURE_MS)
        if (measuring) return
        detector.reset()
        measuring = sensors.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val near = event.values[0] < minOf(event.sensor.maximumRange, 5f)
                if (near && !covered) measure()
                covered = near
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val (x, y, z) = event.values
                if (detector.onReading(x, y, z, covered || proximity == null, SystemClock.elapsedRealtime())) {
                    handler.removeCallbacks(stopMeasuring)
                    stopMeasuring.run()
                    val mode = store.getRingingSettings().faceDownMode
                    if (NightQuiet.turnOn(this, mode)) {
                        Log.i(TAG, "Face down: $mode is on")
                        // The system reports the new state a moment later.
                        handler.postDelayed(::show, 600L)
                    } else {
                        Log.i(TAG, "Face down: another mode is already on")
                    }
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val TAG = "FaceDownWatch"
        private const val MEASURE_MS = 12_000L

        @Volatile
        internal var isRunning = false
            private set

        /** Starts or stops watching, whichever the settings and the hour ask for. */
        internal fun sync(context: Context, mode: FaceDownMode, isNight: Boolean) {
            val wanted = mode != FaceDownMode.OFF && NightQuiet.isAllowed(context)
            val intent = Intent(context, FaceDownWatchService::class.java)
            when {
                !wanted && isRunning -> stop(context)
                // From the background this works right after an exact alarm and after a restart, which is when it matters.
                wanted && isNight && !isRunning -> runCatching { ContextCompat.startForegroundService(context, intent) }
                    .onFailure { Log.w(TAG, "Not allowed to start now", it) }
            }
        }

        /** The night is over: back to normal. */
        internal fun stop(context: Context) {
            NightQuiet.turnOff(context)
            runCatching { context.stopService(Intent(context, FaceDownWatchService::class.java)) }
        }
    }
}
