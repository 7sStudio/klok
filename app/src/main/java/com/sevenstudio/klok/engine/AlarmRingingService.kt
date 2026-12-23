package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.ServiceCompat
import com.sevenstudio.klok.AlarmRingingActivity
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.data.DirectBootOutcome
import com.sevenstudio.klok.data.DirectBootRingingSettings
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Foreground service (`foregroundServiceType="systemExempted"`) that guarantees Klok alarm audio,
 * progressive volume (`startPercent -> maxPercent`), offline TTS spoken-time readout,
 * flip-to-snooze sensor detection, vibration, WakeLock, and lockscreen wake-up across Silent,
 * Vibrate, DND, Doze, Direct Boot, and overlapping/back-to-back alarm clusters.
 */
class AlarmRingingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var audioPlayer: AlarmAudioPlayer
    private lateinit var volumeManager: AlarmVolumeManager
    private lateinit var vibrator: AlarmVibrator
    private lateinit var flipToSnoozeDetector: FlipToSnoozeDetector
    private lateinit var spokenTimeAnnouncer: AlarmSpokenTimeAnnouncer
    private lateinit var directBootStore: DirectBootAlarmStore

    // Strictly mutated/read on the Main thread.
    private var autoSilenceJob: Job? = null
    private var isForegroundStarted: Boolean = false
    private var latestStartId: Int = -1

    /** The notification now posted is the one that does not pop up. */
    private var popupHeldBack: Boolean = false
    private var popupFallbackJob: Job? = null

    private val appContainer: AppContainer?
        get() = (application as? CadenceApplication)?.container

    private val sessionManager: RingingSessionManager?
        get() = (appContainer?.ringingController as? DefaultAlarmRingingController)?.sessionManager

    override fun onCreate() {
        super.onCreate()
        audioPlayer = AlarmAudioPlayer(this, serviceScope)
        volumeManager = AlarmVolumeManager(this)
        vibrator = AlarmVibrator(this)
        flipToSnoozeDetector = FlipToSnoozeDetector(this) {
            handleSnooze(customMinutes = null, expectedStartId = latestStartId)
        }
        spokenTimeAnnouncer = AlarmSpokenTimeAnnouncer(this, serviceScope) { ducked ->
            audioPlayer.setDucking(ducked)
        }
        directBootStore = DirectBootAlarmStore(this)
        AlarmNotificationHelper.ensureNotificationChannel(this)
        serviceScope.launch(Dispatchers.Main.immediate) {
            ringingScreenInView.collect(::onRingingScreenInViewChanged)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId

        return when (intent?.action) {
            ACTION_START_RINGING -> {
                val payload = AlarmTriggerPayload.fromIntent(intent)
                if (payload == null) {
                    Log.w(TAG, "ACTION_START_RINGING received without valid AlarmTriggerPayload")
                    ensureForegroundBeforeStoppingIfNeeded()
                    stopRingingAndSelf(startId)
                    START_NOT_STICKY
                } else {
                    handleStartRinging(payload)
                    START_REDELIVER_INTENT
                }
            }
            ACTION_DISMISS -> {
                handleDismiss(expectedStartId = startId)
                START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                val customMinutes = intent.getIntExtra(EXTRA_CUSTOM_SNOOZE_MINUTES, -1)
                    .takeIf { it > 0 }
                handleSnooze(customMinutes = customMinutes, expectedStartId = startId)
                START_NOT_STICKY
            }
            ACTION_AWAKE_SKIP_GROUP -> {
                handleAwakeSkipGroup(expectedStartId = startId)
                START_NOT_STICKY
            }
            else -> {
                if (!isForegroundStarted) {
                    ensureForegroundBeforeStoppingIfNeeded()
                    stopRingingAndSelf(startId)
                }
                START_NOT_STICKY
            }
        }
    }

    private fun handleStartRinging(payload: AlarmTriggerPayload) {
        isRingingActive = true
        val alarmManager = getSystemService(AlarmManager::class.java)
        if (payload.earlyMinutes > 0 && !payload.isSnooze && !payload.isWakeUpCheckReRing) {
            directBootStore.markRungEarly(payload.alarmId, payload.setForEpochMillis)
        }
        // Cancel any pre-alarm "Upcoming alarm", snoozed Live Update, sunrise wake, or pending wake-up check.
        AlarmNotificationHelper.cancelUpcomingNotification(this, payload.alarmId)
        AlarmNotificationHelper.cancelSnoozedNotification(this, payload.alarmId)
        AlarmNotificationHelper.cancelSunriseNotification(this)
        AlarmSchedulerImpl.cancelSunriseOnly(this, alarmManager, payload.alarmId)
        AlarmSchedulerImpl.cancelWakeUpCheck(this, alarmManager, payload.alarmId)
        AlarmSchedulerImpl.cancelWakeUpChecksForGroup(this, alarmManager, payload.groupId)

        val settings = directBootStore.getRingingSettings()

        // 1. Synchronously promote to Foreground Service before any async work so Android 12–17
        //    never throws ForegroundServiceDidNotStartInTimeException.
        postRingingNotification(payload, payload.remainingInGroupTodayCount, settings.use24HourFormat)

        val wakeTimeoutMs = if (settings.autoSilenceMinutes > 0) {
            (settings.autoSilenceMinutes + 2) * 60_000L
        } else {
            30 * 60_000L
        }
        AlarmWakeLock.acquire(this, wakeTimeoutMs)

        // 2. Atomically transition ringing state (handles overlapping/back-to-back clusters cleanly).
        val now = appContainer?.timeProvider?.nowEpochMillis() ?: System.currentTimeMillis()
        val triggerResult = sessionManager?.onAlarmTriggered(
            payload = payload,
            nowEpochMillis = now,
        )

        // 3. Apply unified progressive volume, start USAGE_ALARM audio, vibration, flip-to-snooze, and TTS.
        startPlaybackAndSensors(payload, settings)

        // 4. Launch/update the singleInstance lockscreen AlarmRingingActivity directly in addition
        //    to the notification's fullScreenIntent (covers unlocked screen and overlapping alarms).
        launchOrUpdateRingingActivity(payload)

        // 5. Schedule auto-silence safety timeout so an unattended alarm never rings forever.
        scheduleAutoSilenceTimeout(settings.autoSilenceMinutes)

        // Notify system widget & tile surfaces that ringing started.
        runCatching { appContainer?.widgetAndTileUpdater?.notifyStateChanged() }

        // 6. Asynchronously resolve superseded same-group alarms & refresh exact remaining-today list.
        serviceScope.launch {
            val container = appContainer ?: return@launch
            if (!DirectBootAlarmStore.isUserUnlocked(this@AlarmRingingService)) return@launch

            val supersededIds = triggerResult?.supersededAlarmIds.orEmpty()
            for (supersededId in supersededIds) {
                if (supersededId != DefaultAlarmRingingController.TEST_ALARM_ID) {
                    runCatching { container.repository.recordAlarmDismissed(supersededId) }
                }
            }

            refreshRemainingTodayMetadata(payload, settings.use24HourFormat)
        }
    }

    private fun startPlaybackAndSensors(
        payload: AlarmTriggerPayload,
        settings: DirectBootRingingSettings,
    ) {
        // Unified progressive volume control:
        // Set STREAM_ALARM to progressiveMaxPercent (saving original volume for restore on stop),
        // then smoothly ramp player gain from (startPercent / maxPercent) up to 1.0f over crescendoSeconds.
        val output = AlarmOutput.current(this)
        if (output != AlarmOutput.ALARM) Log.i(TAG, "Do Not Disturb silences alarms; ringing through $output")
        volumeManager.stream = output.stream
        val isSilent = AlarmAudioPlayer.isSilentSoundUri(payload.soundUri)
        val targetPercent = payload.progressiveMaxPercent.coerceIn(5, 100)
        if (!isSilent) {
            if (payload.progressiveVolumeEnabled || settings.alarmVolumeFloorEnabled) {
                volumeManager.applyTargetVolume(
                    targetVolumePercent = targetPercent,
                    allowLowerThanCurrent = payload.progressiveVolumeEnabled,
                )
            }
            // Zero-volume safety guard: never allow an audible alarm to ring on a muted STREAM_ALARM.
            volumeManager.ensureMinimumAudibleVolume()
        }

        audioPlayer.start(
            soundUri = payload.soundUri,
            crescendoSeconds = payload.crescendoSeconds,
            progressiveVolumeEnabled = payload.progressiveVolumeEnabled,
            progressiveStartPercent = payload.progressiveStartPercent,
            progressiveMaxPercent = payload.progressiveMaxPercent,
            output = output,
            onVolumeFractionChanged = { fraction ->
                sessionManager?.updateVolumeFraction(fraction)
            },
        )

        if (payload.vibrate) {
            vibrator.start(payload.vibrationPattern, output)
        } else {
            vibrator.stop()
        }

        if (settings.flipToSnoozeEnabled && payload.canSnoozeAgain) {
            flipToSnoozeDetector.start()
        } else {
            flipToSnoozeDetector.stop()
        }

        // payload.spokenTimeEnabled already resolves the 3-level hierarchy
        // (alarm spokenTimeOverride -> group spokenTimeEnabled -> global AppSettings.spokenTimeEnabled).
        if (payload.spokenTimeEnabled && !isSilent) {
            spokenTimeAnnouncer.start(
                hour = payload.scheduledHour,
                minute = payload.scheduledMinute,
                label = payload.alarmLabel,
                groupName = payload.groupName,
                use24HourFormat = settings.use24HourFormat,
                output = output,
            )
        } else {
            spokenTimeAnnouncer.stop()
        }
    }

    private fun handleDismiss(expectedStartId: Int) {
        val now = appContainer?.timeProvider?.nowEpochMillis() ?: System.currentTimeMillis()
        val resolution = sessionManager?.resolveCurrentAlarm(now)
        val dismissedPayload = resolution?.resolvedPayload
        val nextState = resolution?.nextActiveState ?: RingingState.Idle

        advanceOrSilenceImmediately(nextState)
        if (dismissedPayload != null && nextState is RingingState.Idle) Evening.onAlarmDismissed(this, dismissedPayload)

        if (dismissedPayload != null &&
            nextState is RingingState.Idle &&
            dismissedPayload.wakeUpCheckMinutes > 0 &&
            !dismissedPayload.isWakeUpCheckReRing
        ) {
            AlarmSchedulerImpl.scheduleWakeUpCheck(
                context = this,
                alarmManager = getSystemService(AlarmManager::class.java),
                payload = dismissedPayload,
                nowEpochMillis = now,
            )
        }

        serviceScope.launch {
            withContext(NonCancellable) {
                if (dismissedPayload != null &&
                    dismissedPayload.alarmId != DefaultAlarmRingingController.TEST_ALARM_ID
                ) {
                    if (DirectBootAlarmStore.isUserUnlocked(this@AlarmRingingService)) {
                        runCatching {
                            appContainer?.repository?.recordAlarmDismissed(dismissedPayload.alarmId)
                        }
                    } else {
                        directBootStore.removeSnapshot(dismissedPayload.alarmId)
                        directBootStore.recordOutcome(
                            DirectBootOutcome(
                                alarmId = dismissedPayload.alarmId,
                                groupId = dismissedPayload.groupId,
                                action = DirectBootOutcome.Action.DISMISSED,
                            ),
                        )
                    }
                }
            }
            finalizeStopIfIdle(expectedStartId)
        }
    }

    private fun handleSnooze(customMinutes: Int?, expectedStartId: Int) {
        val activePayload = (sessionManager?.state?.value as? RingingState.Ringing)?.payload
        if (activePayload != null && !activePayload.canSnoozeAgain) {
            Log.i(TAG, "Ignoring snooze request: maxSnoozeCount=${activePayload.maxSnoozeCount} reached")
            return
        }

        val now = appContainer?.timeProvider?.nowEpochMillis() ?: System.currentTimeMillis()
        val resolution = sessionManager?.resolveCurrentAlarm(now)
        val snoozedPayload = resolution?.resolvedPayload
        val nextState = resolution?.nextActiveState ?: RingingState.Idle

        advanceOrSilenceImmediately(nextState)

        serviceScope.launch {
            withContext(NonCancellable) {
                if (snoozedPayload != null &&
                    snoozedPayload.alarmId != DefaultAlarmRingingController.TEST_ALARM_ID
                ) {
                    val minutes = (
                        customMinutes ?: AlarmTimeCalculator.computeNextSnoozeMinutes(
                            baseMinutes = snoozedPayload.snoozeMinutes,
                            currentSnoozeCount = snoozedPayload.snoozeCount,
                            decreasing = snoozedPayload.decreasingSnoozeEnabled,
                        )
                    ).coerceAtLeast(1)
                    val snoozedUntil = now + minutes * 60_000L
                    val nextCount = snoozedPayload.snoozeCount + 1
                    val mirroredSettings = directBootStore.getRingingSettings()
                    val zone = appContainer?.timeProvider?.zoneId() ?: ZoneId.systemDefault()

                    AlarmNotificationHelper.showSnoozedNotification(
                        context = this@AlarmRingingService,
                        payload = snoozedPayload,
                        snoozeEndMillis = snoozedUntil,
                        snoozeMinutes = minutes,
                        use24HourFormat = mirroredSettings.use24HourFormat,
                        zoneId = zone,
                    )

                    if (DirectBootAlarmStore.isUserUnlocked(this@AlarmRingingService)) {
                        runCatching {
                            appContainer?.repository?.recordAlarmSnoozed(
                                alarmId = snoozedPayload.alarmId,
                                snoozedUntilEpochMillis = snoozedUntil,
                                newSnoozeCount = nextCount,
                            )
                        }
                    } else {
                        val directBootSnooze = snoozedPayload.copy(
                            triggerEpochMillis = snoozedUntil,
                            isSnooze = true,
                            snoozeCount = nextCount,
                            earlyMinutes = 0,
                        )
                        val alarmManager = getSystemService(AlarmManager::class.java)
                        if (AlarmSchedulerImpl.registerAlarmClock(
                                context = this@AlarmRingingService,
                                alarmManager = alarmManager,
                                payload = directBootSnooze,
                            )
                        ) {
                            directBootStore.saveSnapshot(directBootSnooze)
                            directBootStore.recordOutcome(
                                DirectBootOutcome(
                                    alarmId = snoozedPayload.alarmId,
                                    groupId = snoozedPayload.groupId,
                                    action = DirectBootOutcome.Action.SNOOZED,
                                    untilEpochMillis = snoozedUntil,
                                    snoozeCount = nextCount,
                                ),
                            )
                        }
                    }
                }
            }
            finalizeStopIfIdle(expectedStartId)
        }
    }

    private fun handleAwakeSkipGroup(expectedStartId: Int) {
        val now = appContainer?.timeProvider?.nowEpochMillis() ?: System.currentTimeMillis()
        val resolution = sessionManager?.resolveAndSkipGroup(now)
        val payload = resolution?.resolvedPayload
        val nextState = resolution?.nextActiveState ?: RingingState.Idle

        advanceOrSilenceImmediately(nextState)
        if (payload != null && nextState is RingingState.Idle) Evening.onAlarmDismissed(this, payload)

        if (payload != null &&
            nextState is RingingState.Idle &&
            payload.wakeUpCheckMinutes > 0 &&
            !payload.isWakeUpCheckReRing
        ) {
            AlarmSchedulerImpl.scheduleWakeUpCheck(
                context = this,
                alarmManager = getSystemService(AlarmManager::class.java),
                payload = payload,
                nowEpochMillis = now,
            )
        }

        serviceScope.launch {
            withContext(NonCancellable) {
                if (payload != null) {
                    if (DirectBootAlarmStore.isUserUnlocked(this@AlarmRingingService)) {
                        val repository = appContainer?.repository
                        if (repository != null) {
                            if (payload.alarmId != DefaultAlarmRingingController.TEST_ALARM_ID) {
                                AlarmNotificationHelper.cancelSnoozedNotification(
                                    this@AlarmRingingService,
                                    payload.alarmId,
                                )
                                runCatching { repository.recordAlarmDismissed(payload.alarmId) }
                            }
                            for (purgedId in resolution.purgedSameGroupAlarmIds) {
                                if (purgedId != DefaultAlarmRingingController.TEST_ALARM_ID) {
                                    AlarmNotificationHelper.cancelSnoozedNotification(
                                        this@AlarmRingingService,
                                        purgedId,
                                    )
                                    runCatching { repository.recordAlarmDismissed(purgedId) }
                                }
                            }
                            if (payload.groupId > 0L) {
                                runCatching { repository.skipRemainingInGroupToday(payload.groupId) }
                            }
                        }
                    } else {
                        val zone = appContainer?.timeProvider?.zoneId() ?: ZoneId.systemDefault()
                        val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(now, zone)
                        val alarmManager = getSystemService(AlarmManager::class.java)

                        directBootStore.removeSnapshot(payload.alarmId)
                        directBootStore.recordOutcome(
                            DirectBootOutcome(
                                alarmId = payload.alarmId,
                                groupId = payload.groupId,
                                action = DirectBootOutcome.Action.SKIPPED_GROUP,
                                untilEpochMillis = endOfToday,
                            ),
                        )
                        if (payload.groupId > 0L) {
                            for (snapshot in directBootStore.getAllSnapshots()) {
                                if (snapshot.groupId == payload.groupId &&
                                    snapshot.triggerEpochMillis < endOfToday
                                ) {
                                    AlarmSchedulerImpl.cancelAlarmPlatformOnly(
                                        context = this@AlarmRingingService,
                                        alarmManager = alarmManager,
                                        alarmId = snapshot.alarmId,
                                    )
                                    AlarmNotificationHelper.cancelUpcomingNotification(
                                        this@AlarmRingingService,
                                        snapshot.alarmId,
                                    )
                                    directBootStore.removeSnapshot(snapshot.alarmId)
                                }
                            }
                        }
                    }
                }
            }
            finalizeStopIfIdle(expectedStartId)
        }
    }

    private fun advanceOrSilenceImmediately(nextState: RingingState) {
        when (nextState) {
            is RingingState.Ringing -> {
                isRingingActive = true
                val settings = directBootStore.getRingingSettings()
                postRingingNotification(nextState.payload, nextState.remainingCount, settings.use24HourFormat)
                startPlaybackAndSensors(nextState.payload, settings)
                launchOrUpdateRingingActivity(nextState.payload)
                scheduleAutoSilenceTimeout(settings.autoSilenceMinutes)
                serviceScope.launch {
                    if (DirectBootAlarmStore.isUserUnlocked(this@AlarmRingingService)) {
                        refreshRemainingTodayMetadata(nextState.payload, settings.use24HourFormat)
                    }
                }
            }
            RingingState.Idle -> {
                isRingingActive = false
                autoSilenceJob?.cancel()
                autoSilenceJob = null
                runCatching { spokenTimeAnnouncer.stop() }
                runCatching { flipToSnoozeDetector.stop() }
                runCatching { audioPlayer.stop() }
                runCatching { vibrator.stop() }
                runCatching { volumeManager.restoreVolumeIfOverridden() }
                isForegroundStarted = false
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                runCatching { appContainer?.widgetAndTileUpdater?.notifyStateChanged() }
            }
        }
    }

    private suspend fun finalizeStopIfIdle(expectedStartId: Int) {
        withContext(Dispatchers.Main.immediate) {
            val currentState = sessionManager?.state?.value ?: RingingState.Idle
            if (currentState is RingingState.Idle && expectedStartId == latestStartId) {
                AlarmWakeLock.release()
                stopSelf(expectedStartId)
            }
        }
    }

    private suspend fun refreshRemainingTodayMetadata(
        payload: AlarmTriggerPayload,
        use24HourFormat: Boolean?,
    ) {
        if (payload.groupId <= 0L) return
        val container = appContainer ?: return
        val groupWithAlarms = runCatching {
            container.repository.getGroupWithAlarms(payload.groupId)
        }.getOrNull() ?: return

        val now = container.timeProvider.nowEpochMillis()
        val zone = container.timeProvider.zoneId()
        val holidayCode = directBootStore.getRingingSettings().holidayCountryCode
        val remaining = AlarmTimeCalculator
            .getRemainingTodayAlarms(groupWithAlarms, now, zone, holidayCode, directBootStore.earlyMornings(zone))
            .filter { it.id != payload.alarmId }

        val updated = sessionManager?.updateRemainingInGroup(payload.alarmId, remaining)
        if (updated != null && updated.payload.alarmId == payload.alarmId) {
            withContext(Dispatchers.Main.immediate) {
                if (isForegroundStarted) {
                    val refreshedNotification = AlarmNotificationHelper.buildRingingNotification(
                        context = this@AlarmRingingService,
                        payload = updated.payload,
                        remainingInGroupCount = updated.remainingCount,
                        use24HourFormat = use24HourFormat,
                        onScreen = popupHeldBack,
                    )
                    runCatching {
                        getSystemService(NotificationManager::class.java)
                            ?.notify(AlarmNotificationHelper.NOTIFICATION_ID, refreshedNotification)
                    }
                }
            }
        }
    }

    private fun scheduleAutoSilenceTimeout(autoSilenceMinutes: Int) {
        autoSilenceJob?.cancel()
        if (autoSilenceMinutes <= 0) return
        autoSilenceJob = serviceScope.launch {
            delay(autoSilenceMinutes * 60_000L)
            withContext(Dispatchers.Main) {
                // Nobody reacted: say so, instead of letting the alarm vanish without a trace.
                val missed = (sessionManager?.state?.value as? RingingState.Ringing)?.payload
                if (missed != null && missed.alarmId != DefaultAlarmRingingController.TEST_ALARM_ID) {
                    AlarmNotificationHelper.showMissedNotification(
                        context = this@AlarmRingingService,
                        payload = missed,
                        use24HourFormat = directBootStore.getRingingSettings().use24HourFormat,
                    )
                }
                handleDismiss(expectedStartId = latestStartId)
            }
        }
    }

    /**
     * Announces the alarm, without a popup when the ringing screen is already saying the same thing.
     * The popup is only ever held back, never given up: if the screen fails to appear, it is shown.
     */
    private fun postRingingNotification(payload: AlarmTriggerPayload, remainingCount: Int, use24HourFormat: Boolean?) {
        popupFallbackJob?.cancel()
        popupHeldBack = ringingScreenInView.value || canOpenRingingScreenDirectly()
        startOrUpdateForeground(
            AlarmNotificationHelper.buildRingingNotification(
                context = this,
                payload = payload,
                remainingInGroupCount = remainingCount,
                use24HourFormat = use24HourFormat,
                onScreen = popupHeldBack,
            ),
        )
        if (popupHeldBack && !ringingScreenInView.value) {
            popupFallbackJob = serviceScope.launch(Dispatchers.Main) {
                delay(SCREEN_APPEARS_WITHIN_MS)
                if (!ringingScreenInView.value) {
                    Log.w(TAG, "Ringing screen did not appear; showing the popup")
                    repostRingingNotification(holdBackPopup = false)
                }
            }
        }
    }

    private fun onRingingScreenInViewChanged(inView: Boolean) {
        if (inView) {
            popupFallbackJob?.cancel()
            repostRingingNotification(holdBackPopup = true)
        } else if (getSystemService(PowerManager::class.java)?.isInteractive != false) {
            // The user went elsewhere while it rings. With the screen off there is nothing to pop up
            // over, and posting again would switch it back on.
            repostRingingNotification(holdBackPopup = false)
        }
    }

    private fun repostRingingNotification(holdBackPopup: Boolean) {
        val ringing = sessionManager?.state?.value as? RingingState.Ringing ?: return
        if (!isForegroundStarted || holdBackPopup == popupHeldBack) return
        popupHeldBack = holdBackPopup
        startOrUpdateForeground(
            AlarmNotificationHelper.buildRingingNotification(
                context = this,
                payload = ringing.payload,
                remainingInGroupCount = ringing.remainingCount,
                use24HourFormat = directBootStore.getRingingSettings().use24HourFormat,
                onScreen = holdBackPopup,
            ),
        )
    }

    /** Unlocked and in use, with the permission that lets an app open its own screen at any time. */
    private fun canOpenRingingScreenDirectly(): Boolean = runCatching {
        Settings.canDrawOverlays(this) &&
            getSystemService(PowerManager::class.java)?.isInteractive == true &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
    }.getOrDefault(false)

    private fun ensureForegroundBeforeStoppingIfNeeded() {
        if (!isForegroundStarted) {
            startOrUpdateForeground(AlarmNotificationHelper.buildMinimalFallbackNotification(this))
        }
    }

    private fun startOrUpdateForeground(notification: android.app.Notification) {
        try {
            ServiceCompat.startForeground(
                this,
                AlarmNotificationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
            )
            isForegroundStarted = true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start foreground alarm service", t)
        }
    }

    private fun launchOrUpdateRingingActivity(payload: AlarmTriggerPayload) {
        val activityIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            payload.writeToIntent(this)
        }
        runCatching { startActivity(activityIntent) }
            .onFailure { Log.d(TAG, "Direct activity launch deferred to full-screen notification intent", it) }
    }

    private fun stopRingingAndSelf(startId: Int) {
        isRingingActive = false
        autoSilenceJob?.cancel()
        autoSilenceJob = null
        releaseMediaAndHardwareResources()
        isForegroundStarted = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    private fun releaseMediaAndHardwareResources() {
        runCatching { spokenTimeAnnouncer.stop() }
        runCatching { flipToSnoozeDetector.stop() }
        runCatching { audioPlayer.stop() }
        runCatching { vibrator.stop() }
        runCatching { volumeManager.restoreVolumeIfOverridden() }
        AlarmWakeLock.release()
    }

    override fun onDestroy() {
        isRingingActive = false
        autoSilenceJob?.cancel()
        releaseMediaAndHardwareResources()
        sessionManager?.resetToIdle()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmRingingService"

        @Volatile
        var isRingingActive: Boolean = false

        /** Set by [com.sevenstudio.klok.AlarmRingingActivity] while it can be seen. */
        val ringingScreenInView = MutableStateFlow(false)

        /** Longer than the screen takes to open on a slow phone, short enough not to be missed. */
        private const val SCREEN_APPEARS_WITHIN_MS = 1_500L

        const val ACTION_START_RINGING = "com.sevenstudio.klok.action.START_RINGING"
        const val ACTION_DISMISS = "com.sevenstudio.klok.action.DISMISS"
        const val ACTION_SNOOZE = "com.sevenstudio.klok.action.SNOOZE"
        const val ACTION_AWAKE_SKIP_GROUP = "com.sevenstudio.klok.action.AWAKE_SKIP_GROUP"
        const val EXTRA_CUSTOM_SNOOZE_MINUTES = "com.sevenstudio.klok.extra.CUSTOM_SNOOZE_MINUTES"

        fun createStartIntent(context: Context, payload: AlarmTriggerPayload): Intent =
            Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START_RINGING
                payload.writeToIntent(this)
            }
    }
}
