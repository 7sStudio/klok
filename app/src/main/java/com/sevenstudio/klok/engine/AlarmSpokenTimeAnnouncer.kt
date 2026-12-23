package com.sevenstudio.klok.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Announces the ringing alarm's time and label via Android's built-in offline [TextToSpeech],
 * routed exclusively to [AudioAttributes.USAGE_ALARM] so it bypasses Silent / Vibrate / DND.
 * Smoothly ducks [AlarmAudioPlayer] while speaking and repeats every 15 seconds until stopped.
 */
class AlarmSpokenTimeAnnouncer(
    context: Context,
    private val scope: CoroutineScope,
    private val onDuckingChanged: (Boolean) -> Unit,
) {
    private val appContext = context.applicationContext
    private val lock = Any()

    private var tts: TextToSpeech? = null
    private var repeatJob: Job? = null
    private var isStopped: Boolean = true
    private var isReady: Boolean = false
    private var pendingInit: Boolean = false
    private var activeAnnouncement: String = ""

    @Volatile
    private var output: AlarmOutput = AlarmOutput.ALARM

    fun start(
        hour: Int,
        minute: Int,
        label: String,
        groupName: String,
        use24HourFormat: Boolean?,
        output: AlarmOutput = AlarmOutput.ALARM,
    ) {
        stop()
        this.output = output

        val timeText = AlarmNotificationHelper.formatAlarmTime(
            context = appContext,
            hour = hour,
            minute = minute,
            use24HourFormat = use24HourFormat,
        )
        val announcement = buildString {
            append(timeText)
            val detail = label.trim().ifBlank { groupName.trim() }
            if (detail.isNotBlank()) {
                append(". ")
                append(detail)
            }
        }

        synchronized(lock) {
            isStopped = false
            isReady = false
            pendingInit = false
            activeAnnouncement = announcement
        }

        runCatching {
            val engine = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val runImmediately = synchronized(lock) {
                        if (isStopped) {
                            false
                        } else if (tts == null) {
                            pendingInit = true
                            false
                        } else {
                            true
                        }
                    }
                    if (runImmediately) {
                        onTtsInitialized()
                    }
                } else {
                    Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                }
            }
            val runDeferredInit = synchronized(lock) {
                if (isStopped) {
                    runCatching { engine.shutdown() }
                    false
                } else {
                    tts = engine
                    val shouldRun = pendingInit
                    pendingInit = false
                    shouldRun
                }
            }
            if (runDeferredInit) {
                onTtsInitialized()
            }
        }.onFailure { t ->
            Log.w(TAG, "Unable to instantiate TextToSpeech", t)
        }
    }

    fun stop() {
        repeatJob?.cancel()
        repeatJob = null

        val engineToShutdown: TextToSpeech?
        synchronized(lock) {
            isStopped = true
            isReady = false
            pendingInit = false
            engineToShutdown = tts
            tts = null
        }

        onDuckingChanged(false)
        engineToShutdown?.let { engine ->
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
    }

    private fun onTtsInitialized() {
        val engine: TextToSpeech
        synchronized(lock) {
            if (isStopped) return
            engine = tts ?: return
            isReady = true
        }

        runCatching {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(output.audioUsage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            val localeResult = engine.setLanguage(Locale.getDefault())
            if (localeResult == TextToSpeech.LANG_MISSING_DATA ||
                localeResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                engine.setLanguage(Locale.US)
            }
            engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onDuckingChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        onDuckingChanged(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onDuckingChanged(false)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        onDuckingChanged(false)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        onDuckingChanged(false)
                    }
                },
            )
        }

        repeatJob?.cancel()
        repeatJob = scope.launch(Dispatchers.Default) {
            delay(INITIAL_SPEAK_DELAY_MS)
            var counter = 0
            while (isActive) {
                val (activeEngine, text) = synchronized(lock) {
                    if (isStopped || !isReady) return@launch
                    (tts ?: return@launch) to activeAnnouncement
                }
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                }
                runCatching {
                    activeEngine.speak(
                        text,
                        TextToSpeech.QUEUE_FLUSH,
                        params,
                        "klok_spoken_${counter++}",
                    )
                }.onFailure {
                    onDuckingChanged(false)
                }
                delay(REPEAT_INTERVAL_MS)
            }
        }
    }

    companion object {
        private const val TAG = "AlarmSpokenTimeAnnouncer"
        private const val INITIAL_SPEAK_DELAY_MS = 1_500L
        private const val REPEAT_INTERVAL_MS = 15_000L
    }
}
