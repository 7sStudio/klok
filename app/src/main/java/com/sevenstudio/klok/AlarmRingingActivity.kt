package com.sevenstudio.klok

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.os.UserManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.engine.AlarmRingingService
import com.sevenstudio.klok.engine.AlarmWakeLock
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.ui.ringing.AlarmRingingRoot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AlarmRingingActivity : ComponentActivity() {

    private val triggerPayloadState = mutableStateOf<AlarmTriggerPayload?>(null)
    private val sunriseModeState = mutableStateOf(false)
    private val sunriseProgressState = mutableFloatStateOf(0f)
    private var sunriseJob: Job? = null

    @Volatile
    private var volumeButtonAction: VolumeButtonAction = VolumeButtonAction.SNOOZE

    private val container: AppContainer
        get() = (application as CadenceApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        volumeButtonAction = DirectBootAlarmStore(this).getRingingSettings().volumeButtonAction
        applyIntent(intent)

        // Cancel sunrise ramp cleanly as soon as real alarm ringing starts.
        lifecycleScope.launch {
            container.ringingController.ringingState.collect { state ->
                if (state is RingingState.Ringing && sunriseModeState.value) {
                    stopSunriseRamp(restoreDefaultBrightness = true)
                }
            }
        }

        // Block accidental edge Back-swipe / Back button while actively ringing.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (container.ringingController.ringingState.value !is RingingState.Ringing &&
                        !AlarmRingingService.isRingingActive
                    ) {
                        stopSunriseRamp(restoreDefaultBrightness = true)
                        AlarmNotificationHelper.cancelSunriseNotification(this@AlarmRingingActivity)
                        AlarmWakeLock.release()
                        finishAndRemoveTask()
                    }
                }
            },
        )

        // Safely observe VolumeButtonAction only when CE storage is unlocked (Direct Boot safe).
        val userManager = getSystemService(UserManager::class.java)
        if (userManager?.isUserUnlocked != false) {
            lifecycleScope.launch {
                container.repository.observeAppSettings().collect { settings ->
                    volumeButtonAction = settings.volumeButtonAction
                }
            }
        }

        val appContainer = container
        setContent {
            AlarmRingingRoot(
                container = appContainer,
                initialPayload = triggerPayloadState.value,
                onFinish = { finishAndRemoveTask() },
                isSunriseMode = sunriseModeState.value,
                sunriseProgress = sunriseProgressState.floatValue,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AlarmRingingService.ringingScreenInView.value = true
    }

    override fun onStop() {
        AlarmRingingService.ringingScreenInView.value = false
        super.onStop()
    }

    override fun onDestroy() {
        stopSunriseRamp(restoreDefaultBrightness = false)
        super.onDestroy()
    }

    private fun applyIntent(intent: Intent?) {
        val payload = AlarmTriggerPayload.fromIntent(intent)
        triggerPayloadState.value = payload

        val wantsSunrise = intent?.getBooleanExtra(EXTRA_SUNRISE_MODE, false) == true
        val isRinging = container.ringingController.ringingState.value is RingingState.Ringing
        if (wantsSunrise && !isRinging) {
            val rawDuration = intent.getIntExtra(EXTRA_SUNRISE_DURATION_SECONDS, 0)
            val fallbackDuration = (payload?.sunriseMinutes?.takeIf { it > 0 } ?: 3) * 60
            val durationSeconds = if (rawDuration > 0) rawDuration else fallbackDuration
            startSunriseRamp(durationSeconds)
        } else {
            stopSunriseRamp(restoreDefaultBrightness = true)
        }
    }

    private fun startSunriseRamp(durationSeconds: Int) {
        sunriseJob?.cancel()
        val totalDurationMs = durationSeconds.coerceAtLeast(1) * 1_000L
        sunriseModeState.value = true
        sunriseProgressState.floatValue = 0f
        setWindowBrightness(SUNRISE_MIN_BRIGHTNESS)

        sunriseJob = lifecycleScope.launch {
            val startMs = SystemClock.elapsedRealtime()
            while (true) {
                if (container.ringingController.ringingState.value is RingingState.Ringing) {
                    stopSunriseRamp(restoreDefaultBrightness = true)
                    return@launch
                }
                val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                val progress = (elapsedMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                sunriseProgressState.floatValue = progress
                val brightness = SUNRISE_MIN_BRIGHTNESS +
                    (SUNRISE_MAX_BRIGHTNESS - SUNRISE_MIN_BRIGHTNESS) * progress
                setWindowBrightness(brightness)
                if (progress >= 1f) break
                delay(SUNRISE_STEP_MS)
            }
        }
    }

    private fun stopSunriseRamp(restoreDefaultBrightness: Boolean) {
        sunriseJob?.cancel()
        sunriseJob = null
        sunriseModeState.value = false
        sunriseProgressState.floatValue = 0f
        if (restoreDefaultBrightness) {
            setWindowBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }

    private fun setWindowBrightness(brightness: Float) {
        val params = window.attributes
        if (params.screenBrightness != brightness) {
            params.screenBrightness = brightness
            window.attributes = params
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val isRinging = container.ringingController.ringingState.value is RingingState.Ringing
            if (isRinging) {
                return when (volumeButtonAction) {
                    VolumeButtonAction.ADJUST_VOLUME -> super.dispatchKeyEvent(event)
                    VolumeButtonAction.DO_NOTHING -> true
                    VolumeButtonAction.SNOOZE -> {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            container.ringingController.snoozeCurrentAlarm()
                        }
                        true
                    }
                    VolumeButtonAction.DISMISS -> {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            container.ringingController.dismissCurrentAlarm()
                        }
                        true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_SUNRISE_MODE = "com.sevenstudio.klok.extra.SUNRISE_MODE"
        const val EXTRA_SUNRISE_DURATION_SECONDS = "com.sevenstudio.klok.extra.SUNRISE_DURATION_SECONDS"

        private const val SUNRISE_MIN_BRIGHTNESS = 0.02f
        private const val SUNRISE_MAX_BRIGHTNESS = 0.85f
        private const val SUNRISE_STEP_MS = 250L
    }
}
