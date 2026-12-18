package com.sevenstudio.klok.model

data class AlarmGroup(
    val id: Long = 0L,
    val name: String,
    val color: GroupColor = GroupColor.INDIGO,
    val icon: GroupIcon = GroupIcon.NONE,
    /** Optional user-entered emoji; null by default so zero emojis show unless chosen. */
    val customEmoji: String? = null,
    val isEnabled: Boolean = true,
    val defaultSchedule: RepeatSchedule = RepeatSchedule.WEEKDAYS,
    val defaultSnoozeMinutes: Int = 9,
    val defaultMaxSnoozeCount: Int = 3,
    val defaultCrescendoSeconds: Int = 30,
    val defaultVibrate: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    /** Null means use the system default alarm ringtone; "silent" or empty string means vibrate/silent. */
    val defaultSoundUri: String? = null,
    /** Safe minimum alarm stream volume percentage (0..100); superseded by [progressiveMaxPercent] when progressive volume is enabled. */
    val defaultMinVolumePercent: Int = 70,
    /** Progressive volume ramp from [progressiveStartPercent] to [progressiveMaxPercent] over [defaultCrescendoSeconds]. */
    val progressiveVolumeEnabled: Boolean = true,
    val progressiveStartPercent: Int = 20,
    val progressiveMaxPercent: Int = 90,
    /** Speak alarm time & label via offline TTS on USAGE_ALARM. */
    val spokenTimeEnabled: Boolean = false,
    /** Lead time in minutes for gradual sunrise screen pre-brightening (0 = off). */
    val sunriseMinutes: Int = 0,
    /** Skip firing alarms in this group on national public holidays (using AppSettings.holidayCountryCode). */
    val skipPublicHolidays: Boolean = false,
    /** Null inherits AppSettings.wakeUpCheckMinutes; 0 disables wake-up check for this group. */
    val wakeUpCheckMinutesOverride: Int? = null,
    /** Shorten each subsequent snooze interval progressively instead of repeating a flat duration. */
    val decreasingSnoozeEnabled: Boolean = false,
    /** True for the hidden/standalone single-alarm container group. */
    val isStandalone: Boolean = false,
    /** Non-null epoch millis when user tapped "Skip rest", "Skip next", or "Pause until [Date]". */
    val skippedUntilEpochMillis: Long? = null,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long = 0L,
) {
    fun isSkippedAt(nowEpochMillis: Long): Boolean =
        skippedUntilEpochMillis != null && skippedUntilEpochMillis > nowEpochMillis
}
