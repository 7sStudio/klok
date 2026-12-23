package com.sevenstudio.klok.model

enum class ReliabilityIssueType {
    EXACT_ALARM_DENIED,
    NOTIFICATIONS_DISABLED,
    FULL_SCREEN_INTENT_DENIED,
    BATTERY_OPTIMIZED,
    ALARM_VOLUME_LOW,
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
) {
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
        }

    val hasCriticalIssues: Boolean
        get() = issues.any { it.severity == ReliabilitySeverity.CRITICAL }

    val isFullyHealthy: Boolean
        get() = issues.isEmpty()
}
