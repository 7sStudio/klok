package com.sevenstudio.klok.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.contract.AlarmScheduler
import com.sevenstudio.klok.contract.TimeProvider
import com.sevenstudio.klok.data.AlarmGroupDao
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.data.toDomain
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Schedules exact, Doze-proof alarms via [AlarmManager.setAlarmClock], schedules optional
 * pre-alarm "Upcoming alarm" notifications via [AlarmManager.setExactAndAllowWhileIdle], and
 * maintains an atomic Device-Protected Storage mirror ([DirectBootAlarmStore]) so
 * `ACTION_LOCKED_BOOT_COMPLETED` restores every alarm immediately after reboot.
 */
class AlarmSchedulerImpl(
    context: Context,
    private val groupDao: AlarmGroupDao,
    private val timeProvider: TimeProvider,
    private val directBootStore: DirectBootAlarmStore,
) : AlarmScheduler {

    private val appContext = context.applicationContext
    private val alarmManager: AlarmManager? = appContext.getSystemService(AlarmManager::class.java)

    override suspend fun rescheduleAll() {
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val relations = groupDao.getAllGroupsWithAlarms()
        val activePayloads = mutableListOf<AlarmTriggerPayload>()

        for (relation in relations) {
            val group = relation.group.toDomain()
            val alarms = relation.alarms
                .map { it.toDomain() }
                .sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.id })
            val groupWithAlarms = GroupWithAlarms(group = group, alarms = alarms)

            for (alarm in alarms) {
                val payload = scheduleInternal(
                    alarm = alarm,
                    group = group,
                    groupWithAlarms = groupWithAlarms,
                    nowEpochMillis = now,
                    zoneId = zone,
                    persistDirectBootSnapshot = false,
                )
                if (payload != null) {
                    activePayloads.add(payload)
                }
            }
        }

        // Replace Direct Boot mirror atomically and cancel any orphan alarm IDs.
        val staleIds = directBootStore.replaceAllSnapshots(activePayloads)
        for (staleId in staleIds) {
            cancelAlarmPlatformOnly(staleId)
        }
        syncNextAlarmNotification(appContext, directBootStore, now, zone)
    }

    override suspend fun rescheduleGroup(groupId: Long) {
        val relation = groupDao.getGroupWithAlarms(groupId) ?: return
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val group = relation.group.toDomain()
        val alarms = relation.alarms
            .map { it.toDomain() }
            .sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        val groupWithAlarms = GroupWithAlarms(group = group, alarms = alarms)

        for (alarm in alarms) {
            scheduleInternal(
                alarm = alarm,
                group = group,
                groupWithAlarms = groupWithAlarms,
                nowEpochMillis = now,
                zoneId = zone,
                persistDirectBootSnapshot = true,
            )
        }
        syncNextAlarmNotification(appContext, directBootStore, now, zone)
    }

    override suspend fun scheduleAlarm(alarmWithGroup: AlarmWithGroup): Long? {
        val now = timeProvider.nowEpochMillis()
        val zone = timeProvider.zoneId()
        val relation = groupDao.getGroupWithAlarms(alarmWithGroup.group.id)
        val groupWithAlarms = if (relation != null) {
            GroupWithAlarms(
                group = alarmWithGroup.group,
                alarms = relation.alarms.map { it.toDomain() },
            )
        } else {
            GroupWithAlarms(group = alarmWithGroup.group, alarms = listOf(alarmWithGroup.alarm))
        }

        val scheduledAt = scheduleInternal(
            alarm = alarmWithGroup.alarm,
            group = alarmWithGroup.group,
            groupWithAlarms = groupWithAlarms,
            nowEpochMillis = now,
            zoneId = zone,
            persistDirectBootSnapshot = true,
        )?.triggerEpochMillis
        syncNextAlarmNotification(appContext, directBootStore, now, zone)
        return scheduledAt
    }

    override fun cancelAlarm(alarmId: Long) {
        cancelAlarmPlatformOnly(alarmId)
        AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)
        AlarmNotificationHelper.cancelSnoozedNotification(appContext, alarmId)
        AlarmNotificationHelper.cancelSunriseNotification(appContext)
        cancelWakeUpCheck(appContext, alarmManager, alarmId)
        directBootStore.removeSnapshot(alarmId)
        syncNextAlarmNotification(appContext, directBootStore, timeProvider.nowEpochMillis(), timeProvider.zoneId())
    }

    override fun computeNextTriggerEpochMillis(
        alarm: AlarmItem,
        group: AlarmGroup,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): Long? = AlarmTimeCalculator.computeNextTriggerEpochMillis(
        alarm = alarm,
        group = group,
        nowEpochMillis = nowEpochMillis,
        zoneId = zoneId,
        holidayCountryCode = directBootStore.getRingingSettings().holidayCountryCode,
        early = directBootStore.earlyMornings(zoneId),
    )

    override fun getRemainingTodayAlarms(
        groupWithAlarms: GroupWithAlarms,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): List<AlarmItem> = AlarmTimeCalculator.getRemainingTodayAlarms(
        groupWithAlarms = groupWithAlarms,
        nowEpochMillis = nowEpochMillis,
        zoneId = zoneId,
        holidayCountryCode = directBootStore.getRingingSettings().holidayCountryCode,
        early = directBootStore.earlyMornings(zoneId),
    )

    private fun scheduleInternal(
        alarm: AlarmItem,
        group: AlarmGroup,
        groupWithAlarms: GroupWithAlarms,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        persistDirectBootSnapshot: Boolean,
    ): AlarmTriggerPayload? {
        val mirroredSettings = directBootStore.getRingingSettings()
        val holidayCountryCode = mirroredSettings.holidayCountryCode
        val early = directBootStore.earlyMornings(zoneId)
        val ring = AlarmTimeCalculator.computeNextRing(
            alarm = alarm,
            group = group,
            nowEpochMillis = nowEpochMillis,
            zoneId = zoneId,
            holidayCountryCode = holidayCountryCode,
            early = early,
        )
        val triggerAtMillis = ring?.atEpochMillis

        if (triggerAtMillis == null) {
            cancelAlarmPlatformOnly(alarm.id)
            AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarm.id)
            if (persistDirectBootSnapshot) {
                directBootStore.removeSnapshot(alarm.id)
            }
            return null
        }

        val effective = AlarmWithGroup(
            alarm = alarm,
            group = group,
            nextTriggerEpochMillis = triggerAtMillis,
        )
        val isSnooze = alarm.snoozedUntilEpochMillis != null &&
            alarm.snoozedUntilEpochMillis == triggerAtMillis
        val remainingCountAtFireTime = AlarmTimeCalculator
            .getRemainingTodayAlarms(
                groupWithAlarms = groupWithAlarms,
                nowEpochMillis = triggerAtMillis,
                zoneId = zoneId,
                holidayCountryCode = holidayCountryCode,
                early = early,
            )
            .count { it.id != alarm.id }
        val earlyMinutes = ((ring.setForEpochMillis - triggerAtMillis) / 60_000L).toInt()
        val shownAt = alarm.localTime.minusMinutes(earlyMinutes.toLong())

        val effectiveSpokenTime = when {
            alarm.spokenTimeOverride != null -> alarm.spokenTimeOverride
            group.spokenTimeEnabled -> true
            else -> mirroredSettings.spokenTimeEnabled
        }

        val payload = AlarmTriggerPayload(
            alarmId = alarm.id,
            groupId = group.id,
            groupName = group.name,
            groupColor = group.color,
            groupIcon = group.icon,
            groupCustomEmoji = group.customEmoji,
            alarmLabel = alarm.label,
            scheduledHour = shownAt.hour,
            scheduledMinute = shownAt.minute,
            triggerEpochMillis = triggerAtMillis,
            isSnooze = isSnooze,
            snoozeCount = if (isSnooze) alarm.currentSnoozeCount else 0,
            snoozeMinutes = effective.effectiveSnoozeMinutes,
            maxSnoozeCount = effective.effectiveMaxSnoozeCount,
            crescendoSeconds = effective.effectiveCrescendoSeconds,
            vibrate = effective.effectiveVibrate,
            vibrationPattern = effective.effectiveVibrationPattern,
            soundUri = effective.effectiveSoundUri,
            minVolumePercent = effective.effectiveMinVolumePercent,
            remainingInGroupTodayCount = remainingCountAtFireTime,
            progressiveVolumeEnabled = effective.effectiveProgressiveVolumeEnabled,
            progressiveStartPercent = effective.effectiveProgressiveStartPercent,
            progressiveMaxPercent = effective.effectiveProgressiveMaxPercent,
            spokenTimeEnabled = effectiveSpokenTime,
            deleteAfterRing = alarm.deleteAfterRing,
            sunriseMinutes = effective.effectiveSunriseMinutes,
            wakeUpCheckMinutes = effective.effectiveWakeUpCheckMinutes(mirroredSettings.wakeUpCheckMinutes),
            decreasingSnoozeEnabled = effective.effectiveDecreasingSnooze,
            earlyMinutes = earlyMinutes,
            earlyReason = if (earlyMinutes > 0) early.reasonAt(triggerAtMillis, zoneId) else "",
        )

        val scheduled = registerAlarmClock(appContext, alarmManager, payload)
        if (scheduled) {
            scheduleOrCancelPreAlarm(
                context = appContext,
                alarmManager = alarmManager,
                payload = payload,
                preAlarmMinutes = mirroredSettings.preAlarmNotificationMinutes,
                nowEpochMillis = nowEpochMillis,
            )
            scheduleOrCancelSunrise(
                context = appContext,
                alarmManager = alarmManager,
                payload = payload,
                nowEpochMillis = nowEpochMillis,
            )
            if (persistDirectBootSnapshot) {
                directBootStore.saveSnapshot(payload)
            }
        }
        return if (scheduled) payload else null
    }

    private fun cancelAlarmPlatformOnly(alarmId: Long) {
        cancelAlarmPlatformOnly(appContext, alarmManager, alarmId)
    }

    companion object {
        private const val TAG = "AlarmSchedulerImpl"
        private const val SHOW_INTENT_REQUEST_CODE = 8001
        internal const val UPCOMING_REQUEST_CODE_OFFSET = 1_000_000
        internal const val SUNRISE_REQUEST_CODE_OFFSET = 2_000_000
        internal const val WAKE_UP_CHECK_PROMPT_OFFSET = 3_000_000
        internal const val WAKE_UP_CHECK_RE_RING_OFFSET = 4_000_000
        const val WAKE_UP_CHECK_TIMEOUT_SECONDS = 60

        // Tracks active pending wake-up check alarmId -> groupId so another firing alarm cancels cleanly.
        private val pendingWakeUpChecks = ConcurrentHashMap<Long, Long>()

        /**
         * Cancels any pending platform [AlarmManager] main, pre-alarm, and sunrise entries for
         * [alarmId] without touching Room. Safe to invoke during Direct Boot (`LOCKED_BOOT_COMPLETED`).
         */
        internal fun cancelAlarmPlatformOnly(
            context: Context,
            alarmManager: AlarmManager?,
            alarmId: Long,
        ) {
            val manager = alarmManager ?: return
            val appCtx = context.applicationContext

            val existingMainPi = buildTriggerPendingIntent(
                context = appCtx,
                alarmId = alarmId,
                payload = null,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existingMainPi != null) {
                runCatching { manager.cancel(existingMainPi) }
                runCatching { existingMainPi.cancel() }
            }

            cancelPreAlarmOnly(appCtx, manager, alarmId)
            cancelSunriseOnly(appCtx, manager, alarmId)
        }

        internal fun cancelPreAlarmOnly(
            context: Context,
            alarmManager: AlarmManager?,
            alarmId: Long,
        ) {
            val manager = alarmManager ?: return
            val existingPrePi = buildUpcomingPendingIntent(
                context = context.applicationContext,
                alarmId = alarmId,
                payload = null,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existingPrePi != null) {
                runCatching { manager.cancel(existingPrePi) }
                runCatching { existingPrePi.cancel() }
            }
        }

        internal fun cancelSunriseOnly(
            context: Context,
            alarmManager: AlarmManager?,
            alarmId: Long,
        ) {
            val manager = alarmManager ?: return
            val existingSunrisePi = buildSunrisePendingIntent(
                context = context.applicationContext,
                alarmId = alarmId,
                payload = null,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existingSunrisePi != null) {
                runCatching { manager.cancel(existingSunrisePi) }
                runCatching { existingSunrisePi.cancel() }
            }
        }

        /**
         * Restores exact alarms (and pre-alarm / sunrise reminders) directly from Device-Protected Storage
         * during `ACTION_LOCKED_BOOT_COMPLETED` (before the user unlocks Credential-Encrypted Room DB).
         */
        fun rescheduleFromDirectBootStore(
            context: Context,
            nowEpochMillis: Long = System.currentTimeMillis(),
        ): Int {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return 0
            val store = DirectBootAlarmStore(appContext)
            val settings = store.getRingingSettings()
            val snapshots = store.getAllSnapshots()
            var scheduledCount = 0
            for (snapshot in snapshots) {
                if (snapshot.triggerEpochMillis > nowEpochMillis) {
                    if (registerAlarmClock(appContext, alarmManager, snapshot)) {
                        scheduleOrCancelPreAlarm(
                            context = appContext,
                            alarmManager = alarmManager,
                            payload = snapshot,
                            preAlarmMinutes = settings.preAlarmNotificationMinutes,
                            nowEpochMillis = nowEpochMillis,
                        )
                        scheduleOrCancelSunrise(
                            context = appContext,
                            alarmManager = alarmManager,
                            payload = snapshot,
                            nowEpochMillis = nowEpochMillis,
                        )
                        scheduledCount++
                    }
                }
            }
            syncNextAlarmNotification(appContext, store, nowEpochMillis)
            return scheduledCount
        }

        /**
         * Posts or cancels the silent Next-Alarm shade notification based on currently armed alarms
         * and [com.sevenstudio.klok.data.DirectBootRingingSettings.showNextAlarmNotification].
         */
        internal fun syncNextAlarmNotification(
            context: Context,
            store: DirectBootAlarmStore,
            nowEpochMillis: Long = System.currentTimeMillis(),
            zoneId: ZoneId = ZoneId.systemDefault(),
        ) {
            // Everything that depends on when the next alarm rings passes through here.
            Evening.sync(context, store, nowEpochMillis, zoneId)
            val settings = store.getRingingSettings()
            if (!settings.showNextAlarmNotification) {
                AlarmNotificationHelper.cancelNextAlarmNotification(context)
                return
            }
            val futureSnapshots = store.getAllSnapshots()
                .filter { it.triggerEpochMillis > nowEpochMillis }
            val nextAlarm = futureSnapshots.firstOrNull { !it.isSnooze }
                ?: futureSnapshots.firstOrNull()
            if (nextAlarm == null) {
                AlarmNotificationHelper.cancelNextAlarmNotification(context)
            } else {
                AlarmNotificationHelper.showNextAlarmNotification(
                    context = context,
                    payload = nextAlarm,
                    use24HourFormat = settings.use24HourFormat,
                    zoneId = zoneId,
                )
            }
        }

        internal fun registerAlarmClock(
            context: Context,
            alarmManager: AlarmManager?,
            payload: AlarmTriggerPayload,
        ): Boolean {
            if (alarmManager == null) return false
            val triggerPi = buildTriggerPendingIntent(
                context = context,
                alarmId = payload.alarmId,
                payload = payload,
                flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return false

            val showIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val showPi = PendingIntent.getActivity(
                context,
                SHOW_INTENT_REQUEST_CODE,
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val clockInfo = AlarmManager.AlarmClockInfo(payload.triggerEpochMillis, showPi)
            return try {
                alarmManager.setAlarmClock(clockInfo, triggerPi)
                true
            } catch (se: SecurityException) {
                Log.w(TAG, "Exact alarm permission denied while scheduling alarmId=${payload.alarmId}", se)
                false
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected error scheduling alarmId=${payload.alarmId}", t)
                false
            }
        }

        internal fun scheduleOrCancelPreAlarm(
            context: Context,
            alarmManager: AlarmManager?,
            payload: AlarmTriggerPayload,
            preAlarmMinutes: Int,
            nowEpochMillis: Long,
        ) {
            if (alarmManager == null) return
            if (preAlarmMinutes <= 0 || payload.isSnooze) {
                cancelPreAlarmOnly(context, alarmManager, payload.alarmId)
                return
            }

            val preTriggerAt = payload.triggerEpochMillis - preAlarmMinutes * 60_000L
            if (preTriggerAt <= nowEpochMillis) {
                cancelPreAlarmOnly(context, alarmManager, payload.alarmId)
                return
            }

            val upcomingPi = buildUpcomingPendingIntent(
                context = context,
                alarmId = payload.alarmId,
                payload = payload,
                flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return

            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    preTriggerAt,
                    upcomingPi,
                )
            } catch (se: SecurityException) {
                Log.w(TAG, "Exact alarm permission denied for pre-alarm alarmId=${payload.alarmId}", se)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to schedule pre-alarm for alarmId=${payload.alarmId}", t)
            }
        }

        internal fun scheduleOrCancelSunrise(
            context: Context,
            alarmManager: AlarmManager?,
            payload: AlarmTriggerPayload,
            nowEpochMillis: Long,
        ) {
            if (alarmManager == null) return
            val sunriseMinutes = payload.sunriseMinutes.coerceIn(0, 60)
            if (sunriseMinutes <= 0 || payload.isSnooze) {
                cancelSunriseOnly(context, alarmManager, payload.alarmId)
                return
            }

            val sunriseTriggerAt = payload.triggerEpochMillis - sunriseMinutes * 60_000L
            if (sunriseTriggerAt <= nowEpochMillis) {
                cancelSunriseOnly(context, alarmManager, payload.alarmId)
                return
            }

            val sunrisePi = buildSunrisePendingIntent(
                context = context,
                alarmId = payload.alarmId,
                payload = payload,
                flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return

            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    sunriseTriggerAt,
                    sunrisePi,
                )
            } catch (se: SecurityException) {
                Log.w(TAG, "Exact alarm permission denied for sunrise alarmId=${payload.alarmId}", se)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to schedule sunrise for alarmId=${payload.alarmId}", t)
            }
        }

        internal fun scheduleWakeUpCheck(
            context: Context,
            alarmManager: AlarmManager?,
            payload: AlarmTriggerPayload,
            nowEpochMillis: Long,
            timeoutSeconds: Int = WAKE_UP_CHECK_TIMEOUT_SECONDS,
        ) {
            if (alarmManager == null) return
            if (payload.alarmId <= 0L ||
                payload.alarmId == DefaultAlarmRingingController.TEST_ALARM_ID ||
                payload.wakeUpCheckMinutes <= 0 ||
                payload.isWakeUpCheckReRing
            ) {
                return
            }

            val appCtx = context.applicationContext
            cancelWakeUpCheck(appCtx, alarmManager, payload.alarmId)

            val promptAt = nowEpochMillis + payload.wakeUpCheckMinutes * 60_000L
            val reRingAt = promptAt + timeoutSeconds.coerceAtLeast(15) * 1_000L

            val promptPi = buildWakeUpCheckPendingIntent(
                context = appCtx,
                alarmId = payload.alarmId,
                action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_PROMPT,
                uriSchemePath = "wakeup-prompt",
                requestCode = requestCodeForWakeUpCheckPrompt(payload.alarmId),
                payload = payload,
                flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return

            val reRingPi = buildWakeUpCheckPendingIntent(
                context = appCtx,
                alarmId = payload.alarmId,
                action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_RE_RING,
                uriSchemePath = "wakeup-rering",
                requestCode = requestCodeForWakeUpCheckReRing(payload.alarmId),
                payload = payload,
                flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return

            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, promptAt, promptPi)
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reRingAt, reRingPi)
                pendingWakeUpChecks[payload.alarmId] = payload.groupId
            } catch (se: SecurityException) {
                Log.w(TAG, "Exact alarm permission denied for wake-up check alarmId=${payload.alarmId}", se)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to schedule wake-up check for alarmId=${payload.alarmId}", t)
            }
        }

        internal fun cancelWakeUpCheck(
            context: Context,
            alarmManager: AlarmManager?,
            alarmId: Long,
        ) {
            pendingWakeUpChecks.remove(alarmId)
            val appCtx = context.applicationContext
            AlarmNotificationHelper.cancelWakeUpCheckNotification(appCtx, alarmId)
            val manager = alarmManager ?: return

            val existingPromptPi = buildWakeUpCheckPendingIntent(
                context = appCtx,
                alarmId = alarmId,
                action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_PROMPT,
                uriSchemePath = "wakeup-prompt",
                requestCode = requestCodeForWakeUpCheckPrompt(alarmId),
                payload = null,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existingPromptPi != null) {
                runCatching { manager.cancel(existingPromptPi) }
                runCatching { existingPromptPi.cancel() }
            }

            val existingReRingPi = buildWakeUpCheckPendingIntent(
                context = appCtx,
                alarmId = alarmId,
                action = WakeUpCheckReceiver.ACTION_WAKE_UP_CHECK_RE_RING,
                uriSchemePath = "wakeup-rering",
                requestCode = requestCodeForWakeUpCheckReRing(alarmId),
                payload = null,
                flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existingReRingPi != null) {
                runCatching { manager.cancel(existingReRingPi) }
                runCatching { existingReRingPi.cancel() }
            }
        }

        internal fun cancelWakeUpChecksForGroup(
            context: Context,
            alarmManager: AlarmManager?,
            groupId: Long,
        ) {
            if (groupId <= 0L) return
            val matchingAlarmIds = pendingWakeUpChecks.entries
                .filter { it.value == groupId }
                .map { it.key }
            for (alarmId in matchingAlarmIds) {
                cancelWakeUpCheck(context, alarmManager, alarmId)
            }
        }

        internal fun clearWakeUpCheckTracking(alarmId: Long) {
            pendingWakeUpChecks.remove(alarmId)
        }

        internal fun requestCodeForAlarm(alarmId: Long): Int {
            val positive = (alarmId and 0x0FFF_FFFFL).toInt()
            return if (positive == 0) 1 else positive
        }

        internal fun requestCodeForUpcoming(alarmId: Long): Int =
            UPCOMING_REQUEST_CODE_OFFSET + requestCodeForAlarm(alarmId)

        internal fun requestCodeForSunrise(alarmId: Long): Int =
            SUNRISE_REQUEST_CODE_OFFSET + requestCodeForAlarm(alarmId)

        internal fun requestCodeForWakeUpCheckPrompt(alarmId: Long): Int =
            WAKE_UP_CHECK_PROMPT_OFFSET + requestCodeForAlarm(alarmId)

        internal fun requestCodeForWakeUpCheckReRing(alarmId: Long): Int =
            WAKE_UP_CHECK_RE_RING_OFFSET + requestCodeForAlarm(alarmId)

        private fun buildTriggerPendingIntent(
            context: Context,
            alarmId: Long,
            payload: AlarmTriggerPayload?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, AlarmTriggerReceiver::class.java).apply {
                action = AlarmTriggerReceiver.ACTION_ALARM_TRIGGER
                data = Uri.parse("klok://alarm/$alarmId")
                payload?.writeToIntent(this)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCodeForAlarm(alarmId),
                intent,
                flags,
            )
        }

        private fun buildUpcomingPendingIntent(
            context: Context,
            alarmId: Long,
            payload: AlarmTriggerPayload?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
                action = UpcomingAlarmReceiver.ACTION_SHOW_UPCOMING
                data = Uri.parse("klok://upcoming/$alarmId")
                payload?.writeToIntent(this)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCodeForUpcoming(alarmId),
                intent,
                flags,
            )
        }

        private fun buildSunrisePendingIntent(
            context: Context,
            alarmId: Long,
            payload: AlarmTriggerPayload?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, SunriseAlarmReceiver::class.java).apply {
                action = SunriseAlarmReceiver.ACTION_SUNRISE_TRIGGER
                data = Uri.parse("klok://sunrise/$alarmId")
                payload?.writeToIntent(this)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCodeForSunrise(alarmId),
                intent,
                flags,
            )
        }

        private fun buildWakeUpCheckPendingIntent(
            context: Context,
            alarmId: Long,
            action: String,
            uriSchemePath: String,
            requestCode: Int,
            payload: AlarmTriggerPayload?,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, WakeUpCheckReceiver::class.java).apply {
                this.action = action
                data = Uri.parse("klok://$uriSchemePath/$alarmId")
                payload?.writeToIntent(this)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                flags,
            )
        }
    }
}
