package com.sevenstudio.klok.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.sevenstudio.klok.contract.AlarmRepository
import com.sevenstudio.klok.contract.AlarmRingingController
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.RingingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Production [AlarmRingingController] coordinating [RingingSessionManager],
 * [AlarmRingingService], and the UI layer (`AlarmRingingActivity` + home banner).
 */
class DefaultAlarmRingingController(
    context: Context,
    private val repositoryProvider: () -> AlarmRepository,
    private val timeProvider: TimeProvider,
    internal val sessionManager: RingingSessionManager = RingingSessionManager(),
) : AlarmRingingController {

    private val appContext = context.applicationContext
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val ringingState: StateFlow<RingingState> = sessionManager.state

    override fun startRinging(payload: AlarmTriggerPayload) {
        val intent = AlarmRingingService.createStartIntent(appContext, payload)
        ContextCompat.startForegroundService(appContext, intent)
    }

    override fun dismissCurrentAlarm() {
        sendServiceActionOrFallback(AlarmRingingService.ACTION_DISMISS)
    }

    override fun snoozeCurrentAlarm(customMinutes: Int?) {
        val intent = Intent(appContext, AlarmRingingService::class.java).apply {
            action = AlarmRingingService.ACTION_SNOOZE
            if (customMinutes != null) {
                putExtra(AlarmRingingService.EXTRA_CUSTOM_SNOOZE_MINUTES, customMinutes)
            }
        }
        dispatchAction(intent)
    }

    override fun awakeSkipRemainingInGroup() {
        sendServiceActionOrFallback(AlarmRingingService.ACTION_AWAKE_SKIP_GROUP)
    }

    override fun triggerTestAlarm(groupId: Long?) {
        controllerScope.launch {
            val nowZoned = timeProvider.nowZonedDateTime()
            val groupWithAlarms = groupId?.let {
                runCatching { repositoryProvider().getGroupWithAlarms(it) }.getOrNull()
            }
            val payload = if (groupWithAlarms != null) {
                AlarmTriggerPayload(
                    alarmId = TEST_ALARM_ID,
                    groupId = groupWithAlarms.group.id,
                    groupName = groupWithAlarms.group.name,
                    groupColor = groupWithAlarms.group.color,
                    groupIcon = groupWithAlarms.group.icon,
                    groupCustomEmoji = groupWithAlarms.group.customEmoji,
                    alarmLabel = "Test Alarm",
                    scheduledHour = nowZoned.hour,
                    scheduledMinute = nowZoned.minute,
                    triggerEpochMillis = timeProvider.nowEpochMillis(),
                    isSnooze = false,
                    snoozeCount = 0,
                    snoozeMinutes = groupWithAlarms.group.defaultSnoozeMinutes,
                    maxSnoozeCount = groupWithAlarms.group.defaultMaxSnoozeCount,
                    crescendoSeconds = groupWithAlarms.group.defaultCrescendoSeconds.coerceAtMost(10),
                    vibrate = groupWithAlarms.group.defaultVibrate,
                    vibrationPattern = groupWithAlarms.group.vibrationPattern,
                    soundUri = groupWithAlarms.group.defaultSoundUri,
                    minVolumePercent = groupWithAlarms.group.defaultMinVolumePercent,
                    remainingInGroupTodayCount = groupWithAlarms.remainingTodayCount,
                    progressiveVolumeEnabled = groupWithAlarms.group.progressiveVolumeEnabled,
                    progressiveStartPercent = groupWithAlarms.group.progressiveStartPercent,
                    progressiveMaxPercent = groupWithAlarms.group.progressiveMaxPercent,
                    spokenTimeEnabled = groupWithAlarms.group.spokenTimeEnabled,
                    sunriseMinutes = groupWithAlarms.group.sunriseMinutes,
                )
            } else {
                AlarmTriggerPayload(
                    alarmId = TEST_ALARM_ID,
                    groupId = -1L,
                    groupName = "Klok Check",
                    groupColor = GroupColor.INDIGO,
                    groupIcon = GroupIcon.ALARM,
                    alarmLabel = "Reliability Test Alarm",
                    scheduledHour = nowZoned.hour,
                    scheduledMinute = nowZoned.minute,
                    triggerEpochMillis = timeProvider.nowEpochMillis(),
                    isSnooze = false,
                    snoozeCount = 0,
                    snoozeMinutes = 5,
                    maxSnoozeCount = 3,
                    crescendoSeconds = 5,
                    vibrate = true,
                    soundUri = null,
                    minVolumePercent = 70,
                    remainingInGroupTodayCount = 0,
                    progressiveVolumeEnabled = true,
                    progressiveStartPercent = 25,
                    progressiveMaxPercent = 85,
                )
            }
            startRinging(payload)
        }
    }

    private fun sendServiceActionOrFallback(action: String) {
        val intent = Intent(appContext, AlarmRingingService::class.java).apply {
            this.action = action
        }
        dispatchAction(intent)
    }

    private fun dispatchAction(intent: Intent) {
        val started = runCatching {
            appContext.startService(intent)
            true
        }.getOrDefault(false)

        if (!started) {
            // If service is already stopped, guarantee UI never remains stuck in Ringing state.
            sessionManager.resetToIdle()
        }
    }

    companion object {
        /** Positive synthetic ID accepted by [AlarmTriggerPayload.fromIntent] that skips DB writes. */
        const val TEST_ALARM_ID = 9_999_999_999L
    }
}
