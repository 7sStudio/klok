package com.sevenstudio.klok.model

import java.time.LocalTime

data class AlarmItem(
    val id: Long = 0L,
    val groupId: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val isEnabled: Boolean = true,
    /** Null inherits parent [AlarmGroup.defaultSchedule]. */
    val scheduleOverride: RepeatSchedule? = null,
    /** Null inherits parent [AlarmGroup.defaultSoundUri]; "silent" or empty string means silent/vibrate-only. */
    val soundUriOverride: String? = null,
    /** Null inherits parent [AlarmGroup.defaultVibrate]. */
    val vibrateOverride: Boolean? = null,
    /** Null inherits parent [AlarmGroup.vibrationPattern]. */
    val vibrationPatternOverride: VibrationPattern? = null,
    /** Null inherits parent [AlarmGroup.defaultSnoozeMinutes]. */
    val snoozeMinutesOverride: Int? = null,
    /** Null inherits parent [AlarmGroup.defaultMaxSnoozeCount]. */
    val maxSnoozeCountOverride: Int? = null,
    /** Null inherits parent [AlarmGroup.defaultCrescendoSeconds]. */
    val crescendoSecondsOverride: Int? = null,
    /** Null inherits parent [AlarmGroup.progressiveVolumeEnabled]. */
    val progressiveVolumeEnabledOverride: Boolean? = null,
    /** Null inherits parent [AlarmGroup.progressiveStartPercent]. */
    val progressiveStartPercentOverride: Int? = null,
    /** Null inherits parent [AlarmGroup.progressiveMaxPercent]. */
    val progressiveMaxPercentOverride: Int? = null,
    /** Null inherits parent [AlarmGroup.spokenTimeEnabled]. */
    val spokenTimeOverride: Boolean? = null,
    /** Null inherits parent [AlarmGroup.decreasingSnoozeEnabled]. */
    val decreasingSnoozeOverride: Boolean? = null,
    /** When true on a one-shot alarm, deletes the row automatically after dismissal/completion. */
    val deleteAfterRing: Boolean = false,
    /** One-time skip deadline for this specific alarm. */
    val skippedUntilEpochMillis: Long? = null,
    /** Active snooze trigger timestamp if this alarm is currently snoozed. */
    val snoozedUntilEpochMillis: Long? = null,
    val currentSnoozeCount: Int = 0,
    val createdAtEpochMillis: Long = 0L,
) {
    init {
        require(hour in 0..23) { "hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "minute must be in 0..59, was $minute" }
    }

    val localTime: LocalTime get() = LocalTime.of(hour, minute)

    val totalMinutesOfDay: Int get() = hour * 60 + minute

    fun isSkippedAt(nowEpochMillis: Long): Boolean =
        skippedUntilEpochMillis != null && skippedUntilEpochMillis > nowEpochMillis

    fun isSnoozedAt(nowEpochMillis: Long): Boolean =
        snoozedUntilEpochMillis != null && snoozedUntilEpochMillis > nowEpochMillis

    /** The same alarm at another time of day. An old skip or snooze must not silence the new time. */
    fun movedTo(minutesOfDay: Int): AlarmItem = copy(
        hour = minutesOfDay / 60,
        minute = minutesOfDay % 60,
        skippedUntilEpochMillis = null,
        snoozedUntilEpochMillis = null,
        currentSnoozeCount = 0,
    )
}
