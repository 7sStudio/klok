package com.sevenstudio.klok.model

/**
 * Pairs a single [AlarmItem] with its owning [AlarmGroup] and exposes effective resolved settings.
 */
data class AlarmWithGroup(
    val alarm: AlarmItem,
    val group: AlarmGroup,
    val nextTriggerEpochMillis: Long? = null,
) {
    val isEffectivelyEnabled: Boolean get() = group.isEnabled && alarm.isEnabled
    val effectiveSchedule: RepeatSchedule get() = alarm.scheduleOverride ?: group.defaultSchedule
    val effectiveSoundUri: String? get() = alarm.soundUriOverride ?: group.defaultSoundUri
    val effectiveVibrate: Boolean get() = alarm.vibrateOverride ?: group.defaultVibrate
    val effectiveVibrationPattern: VibrationPattern
        get() = alarm.vibrationPatternOverride ?: group.vibrationPattern
    val effectiveSnoozeMinutes: Int get() = alarm.snoozeMinutesOverride ?: group.defaultSnoozeMinutes
    val effectiveMaxSnoozeCount: Int get() = alarm.maxSnoozeCountOverride ?: group.defaultMaxSnoozeCount
    val effectiveCrescendoSeconds: Int get() = alarm.crescendoSecondsOverride ?: group.defaultCrescendoSeconds
    val effectiveMinVolumePercent: Int get() = group.defaultMinVolumePercent
    val effectiveProgressiveVolumeEnabled: Boolean
        get() = alarm.progressiveVolumeEnabledOverride ?: group.progressiveVolumeEnabled
    val effectiveProgressiveStartPercent: Int
        get() = (alarm.progressiveStartPercentOverride ?: group.progressiveStartPercent).coerceIn(5, 100)
    val effectiveProgressiveMaxPercent: Int
        get() = (alarm.progressiveMaxPercentOverride ?: group.progressiveMaxPercent)
            .coerceIn(effectiveProgressiveStartPercent, 100)
    val effectiveSpokenTimeEnabled: Boolean
        get() = alarm.spokenTimeOverride ?: group.spokenTimeEnabled
    val effectiveSunriseMinutes: Int
        get() = group.sunriseMinutes.coerceIn(0, 60)
    val effectiveDecreasingSnooze: Boolean
        get() = alarm.decreasingSnoozeOverride ?: group.decreasingSnoozeEnabled

    fun effectiveWakeUpCheckMinutes(defaultMinutes: Int): Int =
        (group.wakeUpCheckMinutesOverride ?: defaultMinutes).coerceAtLeast(0)

    val effectiveSkippedUntilEpochMillis: Long?
        get() = listOfNotNull(group.skippedUntilEpochMillis, alarm.skippedUntilEpochMillis).maxOrNull()

    fun isSkippedAt(nowEpochMillis: Long): Boolean {
        val until = effectiveSkippedUntilEpochMillis ?: return false
        return until > nowEpochMillis
    }
}

/**
 * Pairs an [AlarmGroup] with its time-sorted [alarms] and summary scheduling metadata.
 */
data class GroupWithAlarms(
    val group: AlarmGroup,
    val alarms: List<AlarmItem>,
    val nextTriggerEpochMillis: Long? = null,
    val remainingTodayAlarmIds: Set<Long> = emptySet(),
) {
    val totalAlarmCount: Int get() = alarms.size
    val enabledAlarmCount: Int get() = alarms.count { it.isEnabled }
    val activeAlarmCount: Int get() = if (group.isEnabled) enabledAlarmCount else 0
    val remainingTodayCount: Int get() = remainingTodayAlarmIds.size
    val hasUpcomingToday: Boolean get() = group.isEnabled && remainingTodayAlarmIds.isNotEmpty()
}
