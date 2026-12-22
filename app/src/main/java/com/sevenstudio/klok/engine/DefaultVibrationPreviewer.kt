package com.sevenstudio.klok.engine

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.model.VibrationPattern

/**
 * Plays a single-cycle tactile audition (`repeat = -1`) of a [VibrationPattern]
 * on [VibrationAttributes.USAGE_ALARM] so users can feel each pattern immediately in settings/editors.
 */
class DefaultVibrationPreviewer(context: Context) : VibrationPreviewer {

    private val vibrator: Vibrator? =
        context.applicationContext.getSystemService(VibratorManager::class.java)?.defaultVibrator

    override fun preview(pattern: VibrationPattern) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        cancel()
        try {
            val spec = AlarmVibrator.waveformFor(pattern)
            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(spec.timings, spec.amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(spec.timings, -1)
            }
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vib.vibrate(effect, attrs)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to preview vibration pattern=$pattern", t)
        }
    }

    override fun cancel() {
        runCatching { vibrator?.cancel() }
    }

    companion object {
        private const val TAG = "DefaultVibrationPreviewer"
    }
}
