package com.sevenstudio.klok.engine

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Bounded partial WakeLock manager bridging [AlarmTriggerReceiver] and [AlarmRingingService]
 * so the CPU never sleeps during alarm trigger handoff or active ringing.
 */
object AlarmWakeLock {

    private const val TAG = "AlarmWakeLock"
    private const val WAKELOCK_TAG = "klok:AlarmWakeLock"
    private const val HANDOFF_TIMEOUT_MS = 60_000L
    private const val DEFAULT_RINGING_TIMEOUT_MS = 20 * 60_000L

    private val lock = Any()
    private var wakeLock: PowerManager.WakeLock? = null

    fun acquireHandoff(context: Context) {
        acquire(context, HANDOFF_TIMEOUT_MS)
    }

    fun acquire(context: Context, timeoutMs: Long = DEFAULT_RINGING_TIMEOUT_MS) {
        synchronized(lock) {
            try {
                val pm = context.applicationContext.getSystemService(PowerManager::class.java) ?: return
                val existing = wakeLock
                if (existing != null && existing.isHeld) {
                    existing.release()
                }
                val newLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
                    setReferenceCounted(false)
                    acquire(timeoutMs.coerceIn(10_000L, 60 * 60_000L))
                }
                wakeLock = newLock
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to acquire alarm WakeLock", t)
            }
        }
    }

    fun release() {
        synchronized(lock) {
            try {
                val existing = wakeLock
                if (existing != null && existing.isHeld) {
                    existing.release()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to release alarm WakeLock", t)
            } finally {
                wakeLock = null
            }
        }
    }
}
