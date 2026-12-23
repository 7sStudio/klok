package com.sevenstudio.klok.model

import android.content.Intent

/**
 * Self-contained payload handed from AlarmManager -> AlarmTriggerReceiver / UpcomingAlarmReceiver /
 * SunriseAlarmReceiver -> AlarmRingingService -> AlarmRingingActivity.
 */
data class AlarmTriggerPayload(
    val alarmId: Long,
    val groupId: Long,
    val groupName: String,
    val groupColor: GroupColor = GroupColor.INDIGO,
    val groupIcon: GroupIcon = GroupIcon.NONE,
    val groupCustomEmoji: String? = null,
    val alarmLabel: String = "",
    val scheduledHour: Int,
    val scheduledMinute: Int,
    val triggerEpochMillis: Long,
    val isSnooze: Boolean = false,
    val snoozeCount: Int = 0,
    val snoozeMinutes: Int = 9,
    val maxSnoozeCount: Int = 3,
    val crescendoSeconds: Int = 30,
    val vibrate: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    val soundUri: String? = null,
    val minVolumePercent: Int = 70,
    val remainingInGroupTodayCount: Int = 0,
    val progressiveVolumeEnabled: Boolean = true,
    val progressiveStartPercent: Int = 20,
    val progressiveMaxPercent: Int = 90,
    val spokenTimeEnabled: Boolean = false,
    val deleteAfterRing: Boolean = false,
    val sunriseMinutes: Int = 0,
    val wakeUpCheckMinutes: Int = 0,
    val isWakeUpCheckReRing: Boolean = false,
    val decreasingSnoozeEnabled: Boolean = false,
    /** How long before the time the user set this rings, and why. */
    val earlyMinutes: Int = 0,
    val earlyReason: String = "",
) {
    /** The time the user set, even when the alarm rings earlier. */
    val setForEpochMillis: Long get() = triggerEpochMillis + earlyMinutes * 60_000L

    /** "15 min earlier: snow" */
    val earlyNote: String
        get() = when {
            earlyMinutes <= 0 -> ""
            earlyReason.isBlank() -> "$earlyMinutes min earlier"
            else -> "$earlyMinutes min earlier: $earlyReason"
        }

    val canSnoozeAgain: Boolean
        get() = maxSnoozeCount <= 0 || snoozeCount < maxSnoozeCount

    fun writeToIntent(intent: Intent): Intent = intent.apply {
        putExtra(EXTRA_ALARM_ID, alarmId)
        putExtra(EXTRA_GROUP_ID, groupId)
        putExtra(EXTRA_GROUP_NAME, groupName)
        putExtra(EXTRA_GROUP_COLOR, groupColor.name)
        putExtra(EXTRA_GROUP_ICON, groupIcon.name)
        putExtra(EXTRA_GROUP_CUSTOM_EMOJI, groupCustomEmoji)
        putExtra(EXTRA_ALARM_LABEL, alarmLabel)
        putExtra(EXTRA_SCHEDULED_HOUR, scheduledHour)
        putExtra(EXTRA_SCHEDULED_MINUTE, scheduledMinute)
        putExtra(EXTRA_TRIGGER_EPOCH_MILLIS, triggerEpochMillis)
        putExtra(EXTRA_IS_SNOOZE, isSnooze)
        putExtra(EXTRA_SNOOZE_COUNT, snoozeCount)
        putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        putExtra(EXTRA_MAX_SNOOZE_COUNT, maxSnoozeCount)
        putExtra(EXTRA_CRESCENDO_SECONDS, crescendoSeconds)
        putExtra(EXTRA_VIBRATE, vibrate)
        putExtra(EXTRA_VIBRATION_PATTERN, vibrationPattern.name)
        putExtra(EXTRA_SOUND_URI, soundUri)
        putExtra(EXTRA_MIN_VOLUME_PERCENT, minVolumePercent)
        putExtra(EXTRA_REMAINING_TODAY_COUNT, remainingInGroupTodayCount)
        putExtra(EXTRA_PROGRESSIVE_VOLUME_ENABLED, progressiveVolumeEnabled)
        putExtra(EXTRA_PROGRESSIVE_START_PERCENT, progressiveStartPercent)
        putExtra(EXTRA_PROGRESSIVE_MAX_PERCENT, progressiveMaxPercent)
        putExtra(EXTRA_SPOKEN_TIME_ENABLED, spokenTimeEnabled)
        putExtra(EXTRA_DELETE_AFTER_RING, deleteAfterRing)
        putExtra(EXTRA_SUNRISE_MINUTES, sunriseMinutes)
        putExtra(EXTRA_WAKE_UP_CHECK_MINUTES, wakeUpCheckMinutes)
        putExtra(EXTRA_IS_WAKE_UP_CHECK_RE_RING, isWakeUpCheckReRing)
        putExtra(EXTRA_DECREASING_SNOOZE_ENABLED, decreasingSnoozeEnabled)
        putExtra(EXTRA_EARLY_MINUTES, earlyMinutes)
        putExtra(EXTRA_EARLY_REASON, earlyReason)
    }

    companion object {
        const val EXTRA_ALARM_ID = "com.sevenstudio.klok.extra.ALARM_ID"
        const val EXTRA_GROUP_ID = "com.sevenstudio.klok.extra.GROUP_ID"
        const val EXTRA_GROUP_NAME = "com.sevenstudio.klok.extra.GROUP_NAME"
        const val EXTRA_GROUP_COLOR = "com.sevenstudio.klok.extra.GROUP_COLOR"
        const val EXTRA_GROUP_ICON = "com.sevenstudio.klok.extra.GROUP_ICON"
        const val EXTRA_GROUP_CUSTOM_EMOJI = "com.sevenstudio.klok.extra.GROUP_CUSTOM_EMOJI"
        const val EXTRA_ALARM_LABEL = "com.sevenstudio.klok.extra.ALARM_LABEL"
        const val EXTRA_SCHEDULED_HOUR = "com.sevenstudio.klok.extra.SCHEDULED_HOUR"
        const val EXTRA_SCHEDULED_MINUTE = "com.sevenstudio.klok.extra.SCHEDULED_MINUTE"
        const val EXTRA_TRIGGER_EPOCH_MILLIS = "com.sevenstudio.klok.extra.TRIGGER_EPOCH_MILLIS"
        const val EXTRA_IS_SNOOZE = "com.sevenstudio.klok.extra.IS_SNOOZE"
        const val EXTRA_SNOOZE_COUNT = "com.sevenstudio.klok.extra.SNOOZE_COUNT"
        const val EXTRA_SNOOZE_MINUTES = "com.sevenstudio.klok.extra.SNOOZE_MINUTES"
        const val EXTRA_MAX_SNOOZE_COUNT = "com.sevenstudio.klok.extra.MAX_SNOOZE_COUNT"
        const val EXTRA_CRESCENDO_SECONDS = "com.sevenstudio.klok.extra.CRESCENDO_SECONDS"
        const val EXTRA_VIBRATE = "com.sevenstudio.klok.extra.VIBRATE"
        const val EXTRA_VIBRATION_PATTERN = "com.sevenstudio.klok.extra.VIBRATION_PATTERN"
        const val EXTRA_SOUND_URI = "com.sevenstudio.klok.extra.SOUND_URI"
        const val EXTRA_MIN_VOLUME_PERCENT = "com.sevenstudio.klok.extra.MIN_VOLUME_PERCENT"
        const val EXTRA_REMAINING_TODAY_COUNT = "com.sevenstudio.klok.extra.REMAINING_TODAY_COUNT"
        const val EXTRA_PROGRESSIVE_VOLUME_ENABLED = "com.sevenstudio.klok.extra.PROGRESSIVE_VOLUME_ENABLED"
        const val EXTRA_PROGRESSIVE_START_PERCENT = "com.sevenstudio.klok.extra.PROGRESSIVE_START_PERCENT"
        const val EXTRA_PROGRESSIVE_MAX_PERCENT = "com.sevenstudio.klok.extra.PROGRESSIVE_MAX_PERCENT"
        const val EXTRA_SPOKEN_TIME_ENABLED = "com.sevenstudio.klok.extra.SPOKEN_TIME_ENABLED"
        const val EXTRA_DELETE_AFTER_RING = "com.sevenstudio.klok.extra.DELETE_AFTER_RING"
        const val EXTRA_SUNRISE_MINUTES = "com.sevenstudio.klok.extra.SUNRISE_MINUTES"
        const val EXTRA_WAKE_UP_CHECK_MINUTES = "com.sevenstudio.klok.extra.WAKE_UP_CHECK_MINUTES"
        const val EXTRA_IS_WAKE_UP_CHECK_RE_RING = "com.sevenstudio.klok.extra.IS_WAKE_UP_CHECK_RE_RING"
        const val EXTRA_DECREASING_SNOOZE_ENABLED = "com.sevenstudio.klok.extra.DECREASING_SNOOZE_ENABLED"

        const val EXTRA_EARLY_MINUTES = "com.sevenstudio.klok.extra.EARLY_MINUTES"
        const val EXTRA_EARLY_REASON = "com.sevenstudio.klok.extra.EARLY_REASON"

        fun fromIntent(intent: Intent?): AlarmTriggerPayload? {
            if (intent == null || !intent.hasExtra(EXTRA_ALARM_ID)) return null
            val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
            if (alarmId <= 0L) return null
            val startPercent = intent.getIntExtra(EXTRA_PROGRESSIVE_START_PERCENT, 20).coerceIn(5, 100)
            val maxPercent = intent.getIntExtra(EXTRA_PROGRESSIVE_MAX_PERCENT, 90).coerceIn(startPercent, 100)
            return AlarmTriggerPayload(
                alarmId = alarmId,
                groupId = intent.getLongExtra(EXTRA_GROUP_ID, -1L),
                groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty(),
                groupColor = GroupColor.fromNameOrDefault(intent.getStringExtra(EXTRA_GROUP_COLOR)),
                groupIcon = GroupIcon.fromNameOrDefault(intent.getStringExtra(EXTRA_GROUP_ICON)),
                groupCustomEmoji = intent.getStringExtra(EXTRA_GROUP_CUSTOM_EMOJI)?.takeIf { it.isNotBlank() },
                alarmLabel = intent.getStringExtra(EXTRA_ALARM_LABEL).orEmpty(),
                scheduledHour = intent.getIntExtra(EXTRA_SCHEDULED_HOUR, 7).coerceIn(0, 23),
                scheduledMinute = intent.getIntExtra(EXTRA_SCHEDULED_MINUTE, 0).coerceIn(0, 59),
                triggerEpochMillis = intent.getLongExtra(EXTRA_TRIGGER_EPOCH_MILLIS, System.currentTimeMillis()),
                isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false),
                snoozeCount = intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0),
                snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, 9),
                maxSnoozeCount = intent.getIntExtra(EXTRA_MAX_SNOOZE_COUNT, 3),
                crescendoSeconds = intent.getIntExtra(EXTRA_CRESCENDO_SECONDS, 30),
                vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true),
                vibrationPattern = VibrationPattern.fromNameOrDefault(intent.getStringExtra(EXTRA_VIBRATION_PATTERN)),
                soundUri = intent.getStringExtra(EXTRA_SOUND_URI),
                minVolumePercent = intent.getIntExtra(EXTRA_MIN_VOLUME_PERCENT, 70),
                remainingInGroupTodayCount = intent.getIntExtra(EXTRA_REMAINING_TODAY_COUNT, 0),
                progressiveVolumeEnabled = intent.getBooleanExtra(EXTRA_PROGRESSIVE_VOLUME_ENABLED, true),
                progressiveStartPercent = startPercent,
                progressiveMaxPercent = maxPercent,
                spokenTimeEnabled = intent.getBooleanExtra(EXTRA_SPOKEN_TIME_ENABLED, false),
                deleteAfterRing = intent.getBooleanExtra(EXTRA_DELETE_AFTER_RING, false),
                sunriseMinutes = intent.getIntExtra(EXTRA_SUNRISE_MINUTES, 0).coerceIn(0, 60),
                wakeUpCheckMinutes = intent.getIntExtra(EXTRA_WAKE_UP_CHECK_MINUTES, 0).coerceAtLeast(0),
                isWakeUpCheckReRing = intent.getBooleanExtra(EXTRA_IS_WAKE_UP_CHECK_RE_RING, false),
                decreasingSnoozeEnabled = intent.getBooleanExtra(EXTRA_DECREASING_SNOOZE_ENABLED, false),
                earlyMinutes = intent.getIntExtra(EXTRA_EARLY_MINUTES, 0).coerceAtLeast(0),
                earlyReason = intent.getStringExtra(EXTRA_EARLY_REASON).orEmpty(),
            )
        }
    }
}
