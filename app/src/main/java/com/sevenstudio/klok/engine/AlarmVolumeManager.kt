package com.sevenstudio.klok.engine

import android.content.Context
import android.media.AudioManager
import android.util.Log
import kotlin.math.roundToInt

/**
 * Controls `STREAM_ALARM` target volume during active ringing (supporting unified progressive
 * `startPercent -> maxPercent` volume and muted-stream floor protection), and ALWAYS restores
 * the user's original `STREAM_ALARM` level when ringing stops.
 */
class AlarmVolumeManager(context: Context) {

    private val audioManager: AudioManager? = context.applicationContext.getSystemService(AudioManager::class.java)
    private val lock = Any()
    private var savedOriginalVolume: Int? = null

    /** Stream being driven; change only between ringing sessions, after [restoreVolumeIfOverridden]. */
    var stream: Int = AudioManager.STREAM_ALARM
        set(value) {
            if (value == field) return
            restoreVolumeIfOverridden()
            field = value
        }

    /**
     * Sets `STREAM_ALARM` to [targetVolumePercent] of max stream volume (saving the user's
     * original volume once per ringing session so it can be cleanly restored on stop/destroy).
     * When [allowLowerThanCurrent] is false, acts as a floor (only raises muted/low volume).
     */
    fun applyTargetVolume(
        targetVolumePercent: Int,
        allowLowerThanCurrent: Boolean = true,
    ) {
        synchronized(lock) {
            val manager = audioManager ?: return
            try {
                val maxVolume = manager.getStreamMaxVolume(stream)
                if (maxVolume <= 0) return

                val currentVolume = manager.getStreamVolume(stream)
                val targetLevel = ((targetVolumePercent.coerceIn(1, 100) / 100f) * maxVolume)
                    .roundToInt()
                    .coerceIn(1, maxVolume)

                if (allowLowerThanCurrent || currentVolume < targetLevel) {
                    if (savedOriginalVolume == null) {
                        savedOriginalVolume = currentVolume
                    }
                    if (currentVolume != targetLevel) {
                        manager.setStreamVolume(stream, targetLevel, 0)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to adjust STREAM_ALARM volume", t)
            }
        }
    }

    /**
     * Floor-only convenience helper preserved for callers/tests expecting minimum-floor behavior.
     */
    fun applyVolumeFloorIfNeeded(enabled: Boolean, minVolumePercent: Int) {
        if (!enabled) return
        applyTargetVolume(targetVolumePercent = minVolumePercent, allowLowerThanCurrent = false)
    }

    /**
     * Zero-volume safety guard: whenever alarm sound is enabled, guarantees `STREAM_ALARM`
     * is never left at index 0 (raises muted stream to at least index 1 while saving original 0
     * for automatic restoration on stop).
     */
    fun ensureMinimumAudibleVolume() {
        synchronized(lock) {
            val manager = audioManager ?: return
            try {
                val maxVolume = manager.getStreamMaxVolume(stream)
                if (maxVolume <= 0) return
                val currentVolume = manager.getStreamVolume(stream)
                if (currentVolume <= 0) {
                    if (savedOriginalVolume == null) {
                        savedOriginalVolume = currentVolume
                    }
                    manager.setStreamVolume(stream, 1.coerceAtMost(maxVolume), 0)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to enforce minimum audible STREAM_ALARM volume", t)
            }
        }
    }

    fun restoreVolumeIfOverridden() {
        synchronized(lock) {
            val original = savedOriginalVolume ?: return
            savedOriginalVolume = null
            val manager = audioManager ?: return
            try {
                val maxVolume = manager.getStreamMaxVolume(stream)
                manager.setStreamVolume(
                    stream,
                    original.coerceIn(0, maxVolume),
                    0,
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to restore STREAM_ALARM volume", t)
            }
        }
    }

    companion object {
        private const val TAG = "AlarmVolumeManager"
    }
}
