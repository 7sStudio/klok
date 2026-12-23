package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.data.DirectBootOutcome
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.system.Skip
import com.sevenstudio.klok.system.Skips
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Handles pre-alarm "Upcoming alarm" notifications and their 1-tap lockscreen actions
 * ("Dismiss early" and "Skip group").
 */
class UpcomingAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) {
            Log.w(TAG, "Ignoring unexpected UpcomingAlarmReceiver action: $action")
            return
        }

        val appContext = context.applicationContext
        val trigger = intent.getLongExtra(AlarmTriggerPayload.EXTRA_TRIGGER_EPOCH_MILLIS, 0L)
        when (action) {
            ACTION_UNDO_SKIP -> {
                AlarmNotificationHelper.cancelSkippedNotification(appContext)
                val repository = (appContext as? CadenceApplication)?.container?.repository ?: return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        Skips.undo(appContext, repository)
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to undo a skip", t)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
            ACTION_SHOW_UPCOMING -> {
                val payload = AlarmTriggerPayload.fromIntent(intent) ?: return
                val settings = DirectBootAlarmStore(appContext).getRingingSettings()
                AlarmNotificationHelper.showUpcomingNotification(
                    context = appContext,
                    payload = payload,
                    use24HourFormat = settings.use24HourFormat,
                )
                // Prefetch cached weather in background ahead of alarm ringing so ringing never blocks.
                if (settings.weatherBackdropEnabled && DirectBootAlarmStore.isUserUnlocked(appContext)) {
                    val app = appContext as? CadenceApplication
                    if (app != null) {
                        val pendingResult = goAsync()
                        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                        scope.launch {
                            try {
                                runCatching { app.container.weatherRepository.refreshWeather() }
                            } finally {
                                pendingResult?.finish()
                            }
                        }
                    }
                }
            }
            ACTION_DISMISS_SNOOZED -> {
                val alarmId = intent.getLongExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, -1L)
                if (alarmId <= 0L) return
                AlarmNotificationHelper.cancelSnoozedNotification(appContext, alarmId)
                AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)

                val pendingResult = goAsync()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                scope.launch {
                    try {
                        if (DirectBootAlarmStore.isUserUnlocked(appContext)) {
                            val app = appContext as? CadenceApplication
                            app?.container?.repository?.recordAlarmDismissed(alarmId)
                        } else {
                            val alarmManager = appContext.getSystemService(AlarmManager::class.java)
                            AlarmSchedulerImpl.cancelAlarmPlatformOnly(appContext, alarmManager, alarmId)
                            val store = DirectBootAlarmStore(appContext)
                            store.removeSnapshot(alarmId)
                            store.recordOutcome(
                                DirectBootOutcome(alarmId, groupId = -1L, action = DirectBootOutcome.Action.DISMISSED),
                            )
                            AlarmSchedulerImpl.syncNextAlarmNotification(appContext, store)
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to dismiss snoozed alarm (alarmId=$alarmId)", t)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
            ACTION_DISMISS_EARLY -> {
                val alarmId = intent.getLongExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, -1L)
                if (alarmId <= 0L) return
                AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)
                AlarmNotificationHelper.cancelSnoozedNotification(appContext, alarmId)
                AlarmNotificationHelper.cancelSunriseNotification(appContext)

                val pendingResult = goAsync()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                scope.launch {
                    try {
                        if (DirectBootAlarmStore.isUserUnlocked(appContext)) {
                            val app = appContext as? CadenceApplication
                            val repository = app?.container?.repository
                            val skip = if (repository != null && trigger > 0L) Skips.skipAlarm(appContext, repository, alarmId, trigger) else null
                            if (skip != null) confirm(appContext, skip) else repository?.dismissUpcomingAlarmEarly(alarmId)
                        } else {
                            val alarmManager = appContext.getSystemService(AlarmManager::class.java)
                            AlarmSchedulerImpl.cancelAlarmPlatformOnly(appContext, alarmManager, alarmId)
                            val store = DirectBootAlarmStore(appContext)
                            val skipped = store.getAllSnapshots().firstOrNull { it.alarmId == alarmId }
                            store.removeSnapshot(alarmId)
                            // Skipping an early alarm skips the time it is set for as well.
                            if (skipped != null && skipped.earlyMinutes > 0) store.markRungEarly(alarmId, skipped.setForEpochMillis)
                            store.recordOutcome(
                                DirectBootOutcome(
                                    alarmId = alarmId,
                                    groupId = -1L,
                                    action = DirectBootOutcome.Action.SKIPPED_NEXT,
                                    untilEpochMillis = skipped?.triggerEpochMillis ?: 0L,
                                ),
                            )
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to dismiss upcoming alarm early (alarmId=$alarmId)", t)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
            ACTION_AWAKE_SKIP_GROUP -> {
                val alarmId = intent.getLongExtra(AlarmTriggerPayload.EXTRA_ALARM_ID, -1L)
                val groupId = intent.getLongExtra(AlarmTriggerPayload.EXTRA_GROUP_ID, -1L)
                if (alarmId > 0L) {
                    AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)
                    AlarmNotificationHelper.cancelSnoozedNotification(appContext, alarmId)
                }
                AlarmNotificationHelper.cancelSunriseNotification(appContext)
                if (groupId <= 0L) return

                val pendingResult = goAsync()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                scope.launch {
                    try {
                        if (DirectBootAlarmStore.isUserUnlocked(appContext)) {
                            val app = appContext as? CadenceApplication
                            val container = app?.container
                            val group = if (trigger > 0L) container?.repository?.getGroupWithAlarms(groupId) else null
                            if (container != null && group != null) {
                                // The day of that alarm, which in the evening is tomorrow.
                                val skip = Skips.skipDay(
                                    appContext, container.repository, group, trigger,
                                    container.timeProvider.nowEpochMillis(), container.timeProvider.zoneId(),
                                )
                                confirm(appContext, skip)
                            } else {
                                container?.repository?.skipRemainingInGroupToday(groupId)
                            }
                        } else {
                            val store = DirectBootAlarmStore(appContext)
                            val alarmManager = appContext.getSystemService(AlarmManager::class.java)
                            val endOfToday = AlarmTimeCalculator.endOfTodayEpochMillis(
                                nowEpochMillis = System.currentTimeMillis(),
                                zoneId = ZoneId.systemDefault(),
                            )
                            store.recordOutcome(
                                DirectBootOutcome(
                                    alarmId = alarmId,
                                    groupId = groupId,
                                    action = DirectBootOutcome.Action.SKIPPED_GROUP,
                                    untilEpochMillis = endOfToday,
                                ),
                            )
                            for (snapshot in store.getAllSnapshots()) {
                                if (snapshot.groupId == groupId && snapshot.triggerEpochMillis < endOfToday) {
                                    AlarmSchedulerImpl.cancelAlarmPlatformOnly(
                                        context = appContext,
                                        alarmManager = alarmManager,
                                        alarmId = snapshot.alarmId,
                                    )
                                    AlarmNotificationHelper.cancelUpcomingNotification(appContext, snapshot.alarmId)
                                    store.removeSnapshot(snapshot.alarmId)
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to skip remaining alarms in group=$groupId from upcoming notification", t)
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
        }
    }

    private fun confirm(context: Context, skip: Skip) =
        AlarmNotificationHelper.showSkippedNotification(context, skip, DirectBootAlarmStore(context).getRingingSettings().use24HourFormat)

    companion object {
        private const val TAG = "UpcomingAlarmReceiver"

        const val ACTION_SHOW_UPCOMING = "com.sevenstudio.klok.action.SHOW_UPCOMING_ALARM"
        const val ACTION_DISMISS_EARLY = "com.sevenstudio.klok.action.DISMISS_UPCOMING_EARLY"
        const val ACTION_DISMISS_SNOOZED = "com.sevenstudio.klok.action.DISMISS_SNOOZED_ALARM"
        const val ACTION_AWAKE_SKIP_GROUP = "com.sevenstudio.klok.action.AWAKE_SKIP_GROUP_EARLY"

        const val ACTION_UNDO_SKIP = "com.sevenstudio.klok.action.UNDO_SKIP"

        val ALLOWED_ACTIONS: Set<String> = setOf(
            ACTION_UNDO_SKIP,
            ACTION_SHOW_UPCOMING,
            ACTION_DISMISS_EARLY,
            ACTION_DISMISS_SNOOZED,
            ACTION_AWAKE_SKIP_GROUP,
        )
    }
}
