package com.sevenstudio.klok.ui.ringing

import android.app.AlarmManager
import android.os.UserManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.engine.AlarmWakeLock
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.ui.theme.CadenceTheme
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Root Compose entrypoint for [com.sevenstudio.klok.AlarmRingingActivity].
 * Works before the first unlock, from mirrored settings alone.
 */
@Composable
fun AlarmRingingRoot(
    container: AppContainer,
    initialPayload: AlarmTriggerPayload?,
    onFinish: () -> Unit,
    isSunriseMode: Boolean = false,
    sunriseProgress: Float = 0f,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isUserUnlocked = remember(context) {
        context.getSystemService(UserManager::class.java)?.isUserUnlocked != false
    }
    val ringingState by container.ringingController.ringingState.collectAsStateWithLifecycle()
    // The mirrored settings are correct from the very first frame, and are all there is before first unlock.
    val mirroredSettings = remember(context) { DirectBootAlarmStore(context).getRingingSettings().toAppSettings() }
    val settingsFlow = remember(container, isUserUnlocked) {
        if (isUserUnlocked) container.repository.observeAppSettings() else flowOf(mirroredSettings)
    }
    val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = mirroredSettings)
    val latestWeather by container.weatherRepository.currentWeather.collectAsStateWithLifecycle()
    // Resolve the forecast for this moment: the last fetch may be from yesterday evening.
    val weatherSnapshot = remember(latestWeather) { latestWeather?.at(container.timeProvider.nowEpochMillis()) }
    LaunchedEffect(settings.weatherBackdropEnabled) {
        if (settings.weatherBackdropEnabled) runCatching { container.weatherRepository.refreshWeather() }
    }

    var sawRingingState by remember { mutableStateOf(ringingState is RingingState.Ringing) }

    LaunchedEffect(ringingState) {
        if (ringingState is RingingState.Ringing) {
            sawRingingState = true
        } else if (sawRingingState && ringingState is RingingState.Idle) {
            onFinish()
        }
    }

    val activeRinging = ringingState as? RingingState.Ringing
    val payload = activeRinging?.payload ?: initialPayload
    val remainingAlarms = activeRinging?.remainingInGroupToday.orEmpty()
    val remainingCount = activeRinging?.remainingCount ?: payload?.remainingInGroupTodayCount ?: 0
    val showSunrisePreWake = isSunriseMode && ringingState is RingingState.Idle

    CadenceTheme(
        themeMode = settings.themeMode,
        useDynamicColor = settings.useDynamicColor,
        forceDark = true,
    ) {
        AlarmRingingContent(
            payload = payload,
            remainingAlarms = remainingAlarms,
            remainingCount = remainingCount,
            settings = settings,
            weatherSnapshot = if (settings.weatherBackdropEnabled) weatherSnapshot else null,
            isSunriseMode = showSunrisePreWake,
            sunriseProgress = sunriseProgress,
            onDismiss = {
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.dismissCurrentAlarm()
                if (wasIdle) {
                    onFinish()
                }
            },
            onSnooze = { customMinutes ->
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.snoozeCurrentAlarm(customMinutes = customMinutes)
                if (wasIdle) {
                    onFinish()
                }
            },
            onAwakeSkipRemaining = {
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.awakeSkipRemainingInGroup()
                if (wasIdle) {
                    onFinish()
                }
            },
            onDismissEarly = {
                val appContext = context.applicationContext
                AlarmNotificationHelper.cancelSunriseNotification(appContext)
                if (ringingState !is RingingState.Ringing) {
                    AlarmWakeLock.release()
                }
                val alarmId = payload?.alarmId
                if (alarmId != null && alarmId > 0L) {
                    AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)
                    if (isUserUnlocked) {
                        scope.launch {
                            runCatching { container.repository.dismissUpcomingAlarmEarly(alarmId) }
                            onFinish()
                        }
                    } else {
                        runCatching {
                            val alarmManager = appContext.getSystemService(AlarmManager::class.java)
                            AlarmSchedulerImpl.cancelAlarmPlatformOnly(appContext, alarmManager, alarmId)
                            DirectBootAlarmStore(appContext).removeSnapshot(alarmId)
                        }
                        onFinish()
                    }
                } else {
                    onFinish()
                }
            },
            onStartNow = {
                AlarmNotificationHelper.cancelSunriseNotification(context.applicationContext)
                if (payload != null) {
                    container.ringingController.startRinging(payload)
                }
            },
        )
    }
}
