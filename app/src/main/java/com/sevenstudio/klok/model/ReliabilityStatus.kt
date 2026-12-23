package com.sevenstudio.klok.model

enum class ReliabilityIssueType {
    EXACT_ALARM_DENIED,
    NOTIFICATIONS_DISABLED,
    FULL_SCREEN_INTENT_DENIED,
    BATTERY_OPTIMIZED,
    ALARM_VOLUME_LOW,
    TOTAL_SILENCE_BLOCKED,
}

enum class ReliabilitySeverity {
    CRITICAL,
    WARNING,
}

data class ReliabilityIssue(
    val type: ReliabilityIssueType,
    val severity: ReliabilitySeverity,
    val title: String,
    val description: String,
    val actionLabel: String,
)

data class ReliabilityStatus(
    val canScheduleExactAlarms: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val canUseFullScreenIntent: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = true,
    val alarmStreamVolume: Int = 5,
    val alarmStreamMaxVolume: Int = 7,
    val isDndActive: Boolean = false,
    val isDeviceMutedOrVibrate: Boolean = false,
    val alarmVolumeFloorEnabled: Boolean = true,
    val alarmVolumeFloorPercent: Int = 70,
    /** Optional: alarms also sound in the Do Not Disturb modes that mute alarms. */
    val canRingInTotalSilence: Boolean = true,
    /** The Do Not Disturb mode active right now mutes alarms. */
    val alarmsSilencedByDnd: Boolean = false,
    val totalSilenceOfferDismissed: Boolean = false,
    /** The user opened the permission page but the permission is still off. */
    val totalSilenceAttempted: Boolean = false,
) {
    /** As things stand, the next alarm would make no sound. */
    val nextAlarmWillBeMuted: Boolean
        get() = alarmsSilencedByDnd && !canRingInTotalSilence

    /** Android refuses this permission to apps installed from an APK until the user unlocks it. */
    val needsRestrictedSettingsHelp: Boolean
        get() = totalSilenceAttempted && !canRingInTotalSilence

    val shouldOfferTotalSilence: Boolean
        get() = !canRingInTotalSilence && !totalSilenceOfferDismissed

    val alarmVolumePercent: Int
        get() = if (alarmStreamMaxVolume <= 0) 0 else ((alarmStreamVolume * 100f) / alarmStreamMaxVolume).toInt()

    val isAlarmVolumeLow: Boolean
        get() = alarmVolumePercent < 25

    val issues: List<ReliabilityIssue>
        get() = buildList {
            if (!canScheduleExactAlarms) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.EXACT_ALARM_DENIED,
                        severity = ReliabilitySeverity.CRITICAL,
                        title = "Exact alarms restricted",
                        description = "Allow exact alarms so Klok fires at the exact minute even in Doze.",
                        actionLabel = "Allow",
                    )
                )
            }
            if (!notificationsEnabled) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.NOTIFICATIONS_DISABLED,
                        severity = ReliabilitySeverity.CRITICAL,
                        title = "Notifications disabled",
                        description = "Alarm notifications are required for lockscreen wake-up and quick dismiss.",
                        actionLabel = "Enable",
                    )
                )
            }
            if (!canUseFullScreenIntent) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.FULL_SCREEN_INTENT_DENIED,
                        severity = ReliabilitySeverity.CRITICAL,
                        title = "Full-screen alarm screen blocked",
                        description = "Grant Full-Screen Intent so Klok wakes over your lockscreen.",
                        actionLabel = "Grant",
                    )
                )
            }
            if (!ignoringBatteryOptimizations) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.BATTERY_OPTIMIZED,
                        severity = ReliabilitySeverity.WARNING,
                        title = "Battery optimization active",
                        description = "Set Battery to Unrestricted for maximum morning reliability.",
                        actionLabel = "Unrestrict",
                    )
                )
            }
            if (isAlarmVolumeLow && !alarmVolumeFloorEnabled) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.ALARM_VOLUME_LOW,
                        severity = ReliabilitySeverity.WARNING,
                        title = "Alarm volume is very low ($alarmVolumePercent%)",
                        description = "Raise your alarm volume or enable Volume Protection so you don't sleep through.",
                        actionLabel = "Sound settings",
                    )
                )
            }
            if (!canRingInTotalSilence) {
                add(
                    ReliabilityIssue(
                        type = ReliabilityIssueType.TOTAL_SILENCE_BLOCKED,
                        severity = ReliabilitySeverity.WARNING,
                        title = "Muted in Total silence",
                        description = "Allow display over other apps so alarms sound in every Do Not Disturb mode.",
                        actionLabel = "Allow",
                    )
                )
            }
        }

    val criticalIssueCount: Int
        get() = issues.count { it.severity == ReliabilitySeverity.CRITICAL }

    val hasCriticalIssues: Boolean
        get() = criticalIssueCount > 0

    val isFullyHealthy: Boolean
        get() = issues.isEmpty()
}
