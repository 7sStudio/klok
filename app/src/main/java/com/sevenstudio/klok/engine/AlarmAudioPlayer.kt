package com.sevenstudio.klok.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays alarm audio exclusively on [AudioAttributes.USAGE_ALARM] / `STREAM_ALARM` so it
 * bypasses Silent, Vibrate, and Do Not Disturb modes.
 *
 * Includes:
 * - Exclusive transient audio focus on `USAGE_ALARM`
 * - Multi-tier fallback chain: custom URI -> TYPE_ALARM -> TYPE_RINGTONE -> TYPE_NOTIFICATION ->
 *   programmatic synthesized [AudioTrack.MODE_STATIC] looping alarm tone (zero background thread race,
 *   never fails silently even on emulators with no system ringtones)
 * - Unified progressive volume ramp smoothly ramping player gain from `startPercent / maxPercent`
 *   up to `1.0f` over `crescendoSeconds` (zero OS volume-step clicking!)
 * - Clean gain ducking (`0.25f`) while offline TTS announces time & label
 */
class AlarmAudioPlayer(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)
    private val lock = Any()

    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var crescendoJob: Job? = null
    private var playbackWatchdogJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var isStopped: Boolean = true
    private var currentBaseGain: Float = 1f
    private var isDuckedForSpeech: Boolean = false

    private var alarmAudioAttributes: AudioAttributes = attributesFor(AlarmOutput.ALARM)

    private fun attributesFor(output: AlarmOutput): AudioAttributes = AudioAttributes.Builder()
        .setUsage(output.audioUsage)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * Starts alarm audio playback.
     *
     * @param soundUri `null` for system default alarm sound, `"silent"` (or empty string `""`) for silent/vibrate-only,
     *                 or a content URI string for a custom ringtone.
     * @param crescendoSeconds duration in seconds to smoothly ramp volume (0 = immediate full target volume).
     * @param progressiveVolumeEnabled when true, ramps smoothly from [progressiveStartPercent] / [progressiveMaxPercent]
     *                                 to 1.0f over [crescendoSeconds]; when false, starts immediately at 1.0f.
     * @param progressiveStartPercent starting percentage (5..100).
     * @param progressiveMaxPercent target peak percentage (start..100).
     * @param onVolumeFractionChanged callback invoked on crescendo progression (0f..1f).
     */
    fun start(
        soundUri: String?,
        crescendoSeconds: Int,
        progressiveVolumeEnabled: Boolean = true,
        progressiveStartPercent: Int = 20,
        progressiveMaxPercent: Int = 90,
        rampStepMs: Long = CRESCENDO_STEP_MS,
        output: AlarmOutput = AlarmOutput.ALARM,
        onVolumeFractionChanged: (Float) -> Unit = {},
    ) {
        stop()
        alarmAudioAttributes = attributesFor(output)

        // Explicit "silent" sentinel (or legacy empty string) skips audio playback cleanly.
        if (isSilentSoundUri(soundUri)) {
            onVolumeFractionChanged(0f)
            return
        }

        val shouldRamp = progressiveVolumeEnabled && crescendoSeconds > 0
        val startGain = if (shouldRamp) {
            computeProgressiveStartGain(
                progressiveVolumeEnabled = true,
                startPercent = progressiveStartPercent,
                maxPercent = progressiveMaxPercent,
            )
        } else {
            1f
        }

        synchronized(lock) {
            isStopped = false
            isDuckedForSpeech = false
            currentBaseGain = startGain
        }

        requestAlarmAudioFocus()

        val startedMediaPlayer = tryStartWithFallbackChain(soundUri, startGain)
        if (!startedMediaPlayer) {
            startSynthesizedFallbackTone(startGain)
        } else {
            startPlaybackWatchdog()
        }

        onVolumeFractionChanged(startGain)
        if (shouldRamp && startGain < 1f) {
            startCrescendoRamp(
                startGain = startGain,
                crescendoSeconds = crescendoSeconds,
                rampStepMs = rampStepMs,
                onVolumeFractionChanged = onVolumeFractionChanged,
            )
        }
    }

    /**
     * Temporarily ducks alarm tone playback to 25% of current gain while spoken-time TTS reads aloud.
     */
    fun setDucking(ducked: Boolean) {
        synchronized(lock) {
            if (isStopped) return
            isDuckedForSpeech = ducked
            applyEffectiveGainLocked()
        }
    }

    fun stop() {
        crescendoJob?.cancel()
        crescendoJob = null
        playbackWatchdogJob?.cancel()
        playbackWatchdogJob = null

        synchronized(lock) {
            isStopped = true
            isDuckedForSpeech = false
            releaseMediaPlayerLocked()
            releaseAudioTrackLocked()
        }

        abandonAlarmAudioFocus()
    }

    private fun releaseMediaPlayerLocked() {
        mediaPlayer?.let { player ->
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        mediaPlayer = null
    }

    private fun releaseAudioTrackLocked() {
        audioTrack?.let { track ->
            runCatching { track.pause() }
            runCatching { track.stop() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
        audioTrack = null
    }

    private fun tryStartWithFallbackChain(customSoundUri: String?, initialGain: Float): Boolean {
        val candidates = buildList<Uri> {
            if (!customSoundUri.isNullOrBlank()) {
                runCatching { Uri.parse(customSoundUri) }.getOrNull()?.let { add(it) }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(it) }
        }.distinct()

        for (uri in candidates) {
            if (tryStartMediaPlayer(uri, initialGain)) {
                return true
            }
        }
        return false
    }

    private fun tryStartMediaPlayer(uri: Uri, initialGain: Float): Boolean {
        var player: MediaPlayer? = null
        return try {
            player = MediaPlayer().apply {
                setAudioAttributes(alarmAudioAttributes)
                setDataSource(appContext, uri)
                isLooping = true
                setOnErrorListener { failedPlayer, what, extra ->
                    Log.w(TAG, "MediaPlayer error ($what, $extra); switching to synthesized fallback")
                    var shouldStartFallback = false
                    var fallbackGain = 1f
                    synchronized(lock) {
                        if (!isStopped && mediaPlayer === failedPlayer) {
                            releaseMediaPlayerLocked()
                            fallbackGain = effectiveGainLocked()
                            shouldStartFallback = true
                        }
                    }
                    if (shouldStartFallback) {
                        startSynthesizedFallbackTone(fallbackGain)
                    }
                    true
                }
                prepare()
                setVolume(initialGain, initialGain)
                start()
            }
            synchronized(lock) {
                if (isStopped) {
                    runCatching { player.stop() }
                    runCatching { player.release() }
                    return false
                }
                mediaPlayer = player
                applyEffectiveGainLocked()
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to play alarm URI $uri", t)
            runCatching { player?.release() }
            false
        }
    }

    /**
     * Synthesizes a clean pulsing dual-tone harmonic chime on [AudioTrack.MODE_STATIC] with
     * hardware looping (`setLoopPoints(..., -1)`) on `USAGE_ALARM`, eliminating any background
     * writer thread and ensuring zero race between `write()` and `stop()`/`release()`.
     */
    private fun startSynthesizedFallbackTone(initialGain: Float) {
        synchronized(lock) {
            if (isStopped) return
            releaseAudioTrackLocked()

            try {
                val sampleRate = 44_100
                val pcmCycle = buildSynthesizedAlarmCycle(sampleRate)
                val bufferSizeBytes = pcmCycle.size * Short.SIZE_BYTES

                val track = AudioTrack.Builder()
                    .setAudioAttributes(alarmAudioAttributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(bufferSizeBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                val written = track.write(pcmCycle, 0, pcmCycle.size)
                if (written <= 0) {
                    runCatching { track.release() }
                    return
                }
                track.setLoopPoints(0, pcmCycle.size, -1)
                track.setVolume(initialGain.coerceIn(0f, 1f))
                track.play()
                audioTrack = track
                applyEffectiveGainLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start synthesized fallback alarm tone", t)
            }
        }
    }

    private fun startPlaybackWatchdog() {
        playbackWatchdogJob?.cancel()
        playbackWatchdogJob = scope.launch(Dispatchers.Default) {
            delay(PLAYBACK_WATCHDOG_MS)
            var shouldStartFallback = false
            var fallbackGain = 1f
            synchronized(lock) {
                if (!isStopped && audioTrack == null) {
                    val player = mediaPlayer
                    val activelyPlaying = player != null && runCatching { player.isPlaying }.getOrDefault(false)
                    if (!activelyPlaying) {
                        Log.w(TAG, "Audio playback watchdog triggered; switching to synthesized alarm tone")
                        releaseMediaPlayerLocked()
                        fallbackGain = effectiveGainLocked()
                        shouldStartFallback = true
                    }
                }
            }
            if (shouldStartFallback) {
                startSynthesizedFallbackTone(fallbackGain)
            }
        }
    }

    private fun startCrescendoRamp(
        startGain: Float,
        crescendoSeconds: Int,
        rampStepMs: Long,
        onVolumeFractionChanged: (Float) -> Unit,
    ) {
        val totalDurationMs = crescendoSeconds * 1000L
        val safeStepMs = rampStepMs.coerceAtLeast(25L)
        crescendoJob = scope.launch(Dispatchers.Default) {
            val startTime = System.currentTimeMillis()
            while (isActive) {
                val elapsed = System.currentTimeMillis() - startTime
                val progress = (elapsed.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                // Smooth perceptual ramp from startGain to 1.0f
                val curved = startGain + (1f - startGain) * (progress * progress)
                applyPlaybackGain(curved)
                onVolumeFractionChanged(curved)
                if (progress >= 1f) break
                delay(safeStepMs)
            }
        }
    }

    private fun applyPlaybackGain(baseGain: Float) {
        val clamped = baseGain.coerceIn(0f, 1f)
        synchronized(lock) {
            if (isStopped) return
            currentBaseGain = clamped
            applyEffectiveGainLocked()
        }
    }

    private fun effectiveGainLocked(): Float {
        val factor = if (isDuckedForSpeech) TTS_DUCK_FACTOR else 1f
        return (currentBaseGain * factor).coerceIn(0f, 1f)
    }

    private fun applyEffectiveGainLocked() {
        val gain = effectiveGainLocked()
        runCatching { mediaPlayer?.setVolume(gain, gain) }
        runCatching { audioTrack?.setVolume(gain) }
    }

    private fun requestAlarmAudioFocus() {
        val manager = audioManager ?: return
        try {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(alarmAudioAttributes)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { /* Alarms never yield on transient focus changes */ }
                .build()
            focusRequest = request
            manager.requestAudioFocus(request)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to request alarm audio focus", t)
        }
    }

    private fun abandonAlarmAudioFocus() {
        val request = focusRequest ?: return
        focusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(request) }
    }

    /**
     * Generates a 1.5-second PCM buffer containing three crisp harmonic beeps followed by a pause.
     */
    private fun buildSynthesizedAlarmCycle(sampleRate: Int): ShortArray {
        val totalSamples = (sampleRate * 1.5).toInt()
        val buffer = ShortArray(totalSamples)
        val beepDuration = (sampleRate * 0.16).toInt()
        val beepSpacing = (sampleRate * 0.24).toInt()
        val beepStarts = intArrayOf(0, beepSpacing, beepSpacing * 2)
        val fadeSamples = (sampleRate * 0.015).toInt()

        for (start in beepStarts) {
            for (i in 0 until beepDuration) {
                val idx = start + i
                if (idx >= totalSamples) break
                val t = i.toDouble() / sampleRate
                val envelope = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > beepDuration - fadeSamples -> (beepDuration - i).toDouble() / fadeSamples
                    else -> 1.0
                }
                // Warm harmonic alarm chime (880 Hz A5 + 1318.5 Hz E6)
                val sample = 0.65 * sin(2.0 * PI * 880.0 * t) + 0.35 * sin(2.0 * PI * 1318.51 * t)
                buffer[idx] = (sample * envelope * Short.MAX_VALUE * 0.8).toInt().toShort()
            }
        }
        return buffer
    }

    companion object {
        private const val TAG = "AlarmAudioPlayer"
        private const val MIN_PROGRESSIVE_GAIN = 0.05f
        private const val TTS_DUCK_FACTOR = 0.25f
        private const val CRESCENDO_STEP_MS = 250L
        private const val PLAYBACK_WATCHDOG_MS = 2_000L
        const val SILENT_SOUND_URI = "silent"

        fun isSilentSoundUri(soundUri: String?): Boolean =
            soundUri != null && (soundUri.isBlank() || soundUri.equals(SILENT_SOUND_URI, ignoreCase = true))

        /**
         * Pure helper computing initial player gain relative to `STREAM_ALARM` set to [maxPercent].
         * Returns `1.0f` when progressive volume is disabled, or `(startPercent / maxPercent)`
         * clamped to `[0.05f, 1.0f]` when enabled.
         */
        fun computeProgressiveStartGain(
            progressiveVolumeEnabled: Boolean,
            startPercent: Int,
            maxPercent: Int,
        ): Float {
            if (!progressiveVolumeEnabled) return 1f
            val clampedStart = startPercent.coerceIn(5, 100)
            val clampedMax = maxPercent.coerceIn(clampedStart, 100)
            return (clampedStart.toFloat() / clampedMax.toFloat()).coerceIn(MIN_PROGRESSIVE_GAIN, 1f)
        }
    }
}
