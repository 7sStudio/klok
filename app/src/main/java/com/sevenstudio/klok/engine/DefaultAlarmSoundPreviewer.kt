package com.sevenstudio.klok.engine

import android.content.Context
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Plays a bounded 3-second inline sound preview on `USAGE_ALARM` so users can audition
 * alarm tones and progressive volume ramps safely without permanently altering `STREAM_ALARM`.
 */
class DefaultAlarmSoundPreviewer(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val previewDurationMs: Long = PREVIEW_DURATION_MS,
) : AlarmSoundPreviewer {

    private val lock = Any()
    private val volumeManager = AlarmVolumeManager(context)
    private val audioPlayer = AlarmAudioPlayer(context, scope)
    private val previewingState = MutableStateFlow(false)
    private var autoStopJob: Job? = null

    override val isPreviewing: StateFlow<Boolean> = previewingState.asStateFlow()

    override fun startPreview(
        soundUri: String?,
        progressiveEnabled: Boolean,
        startPercent: Int,
        maxPercent: Int,
    ) {
        stopPreview()

        if (AlarmAudioPlayer.isSilentSoundUri(soundUri)) {
            return
        }

        val clampedStart = startPercent.coerceIn(5, 100)
        val clampedMax = maxPercent.coerceIn(clampedStart, 100)
        val rampSeconds = if (progressiveEnabled) {
            (previewDurationMs / 1_000L).toInt().coerceAtLeast(1)
        } else {
            0
        }

        synchronized(lock) {
            previewingState.value = true
            volumeManager.applyTargetVolume(
                targetVolumePercent = clampedMax,
                allowLowerThanCurrent = true,
            )
            audioPlayer.start(
                soundUri = soundUri,
                crescendoSeconds = rampSeconds,
                progressiveVolumeEnabled = progressiveEnabled,
                progressiveStartPercent = clampedStart,
                progressiveMaxPercent = clampedMax,
                rampStepMs = PREVIEW_RAMP_STEP_MS,
            )
            autoStopJob = scope.launch {
                delay(previewDurationMs)
                stopPreview()
            }
        }
    }

    override fun stopPreview() {
        synchronized(lock) {
            autoStopJob?.cancel()
            autoStopJob = null
            runCatching { audioPlayer.stop() }
            runCatching { volumeManager.restoreVolumeIfOverridden() }
            previewingState.value = false
        }
    }

    companion object {
        const val PREVIEW_DURATION_MS = 3_000L
        private const val PREVIEW_RAMP_STEP_MS = 60L
    }
}
