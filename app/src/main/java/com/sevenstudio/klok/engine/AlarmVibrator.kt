package com.sevenstudio.klok.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.sevenstudio.klok.model.VibrationPattern

/**
 * Drives alarm haptics using [VibrationAttributes.USAGE_ALARM] (API 33+) so vibration
 * reliably fires even when the device is in Silent or Do Not Disturb mode, supporting
 * distinct tactile waveforms for all 4 [VibrationPattern] options.
 */
class AlarmVibrator(context: Context) {

    data class WaveformSpec(
        val timings: LongArray,
        val amplitudes: IntArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is WaveformSpec) return false
            return timings.contentEquals(other.timings) && amplitudes.contentEquals(other.amplitudes)
        }

        override fun hashCode(): Int = 31 * timings.contentHashCode() + amplitudes.contentHashCode()
    }

    private val vibrator: Vibrator? =
        context.applicationContext.getSystemService(VibratorManager::class.java)?.defaultVibrator

    fun start(pattern: VibrationPattern = VibrationPattern.STANDARD) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            val spec = waveformFor(pattern)
            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(spec.timings, spec.amplitudes, 0)
            } else {
                VibrationEffect.createWaveform(spec.timings, 0)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to start alarm vibration", t)
        }
    }

    fun stop() {
        runCatching { vibrator?.cancel() }
    }

    companion object {
        private const val TAG = "AlarmVibrator"

        private val GENTLE_WAVEFORM = WaveformSpec(
            timings = longArrayOf(0L, 220L, 680L, 220L, 900L),
            amplitudes = intArrayOf(0, 90, 0, 110, 0),
        )

        private val STANDARD_WAVEFORM = WaveformSpec(
            timings = longArrayOf(0L, 500L, 500L),
            amplitudes = intArrayOf(0, 200, 0),
        )

        private val HEARTBEAT_WAVEFORM = WaveformSpec(
            timings = longArrayOf(0L, 140L, 110L, 200L, 750L),
            amplitudes = intArrayOf(0, 160, 0, 230, 0),
        )

        private val STRONG_WAVEFORM = WaveformSpec(
            timings = longArrayOf(0L, 350L, 180L, 350L, 180L, 500L, 300L),
            amplitudes = intArrayOf(0, 255, 0, 255, 0, 255, 0),
        )

        fun waveformFor(pattern: VibrationPattern): WaveformSpec = when (pattern) {
            VibrationPattern.GENTLE -> GENTLE_WAVEFORM
            VibrationPattern.STANDARD -> STANDARD_WAVEFORM
            VibrationPattern.HEARTBEAT -> HEARTBEAT_WAVEFORM
            VibrationPattern.STRONG -> STRONG_WAVEFORM
        }
    }
}
