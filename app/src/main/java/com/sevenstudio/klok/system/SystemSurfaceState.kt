package com.sevenstudio.klok.system

import android.content.Context
import android.os.UserManager
import android.service.quicksettings.Tile
import com.sevenstudio.klok.model.GroupWithAlarms
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

/**
 * Direct Boot safety guard: returns false while credential-encrypted storage is locked
 * so system surfaces never open Room SQLite before first unlock.
 */
internal fun isUserUnlocked(context: Context): Boolean {
    val userManager = context.getSystemService(UserManager::class.java)
    return userManager?.isUserUnlocked != false
}

/**
 * Presentation snapshot for [KlokTileService].
 */
data class TileSnapshot(
    val state: Int,
    val label: String,
    val subtitle: String,
    val primaryGroupId: Long?,
    val primaryGroupEnabled: Boolean,
    val skippableGroupId: Long?,
    val remainingTodayCount: Int,
)

/**
 * Compact primary group summary displayed in [KlokGlanceWidget].
 */
data class WidgetGroupSummary(
    val groupId: Long,
    val name: String,
    val isEnabled: Boolean,
) {
    val toggleLabel: String
        get() = if (isEnabled) "Turn off" else "Turn on"
}

/**
 * Compact "Skip rest" target displayed in [KlokGlanceWidget] when a group still has
 * upcoming alarms remaining today.
 */
data class WidgetSkipSummary(
    val groupId: Long,
    val remainingCount: Int,
) {
    val buttonLabel: String
        get() = "Skip rest"
}

/**
 * Presentation snapshot for [KlokGlanceWidget].
 */
data class WidgetSnapshot(
    val isLocked: Boolean,
    val nextAlarmLine: String,
    val nextTriggerEpochMillis: Long?,
    val primaryGroup: WidgetGroupSummary?,
    val skipGroup: WidgetSkipSummary?,
)

/**
 * Pure, deterministic state and formatting builder shared by the Quick Settings Tile
 * and the Material 3 Glance Home Widget.
 */
object SystemSurfaceStateBuilder {

    const val TILE_LABEL = "Klok"
    const val SUBTITLE_LOCKED = "Locked"
    const val SUBTITLE_NO_ALARMS = "No alarms"
    const val SUBTITLE_ALL_OFF = "All off"
    const val WIDGET_LOCKED_TEXT = "Unlock to view alarms"
    const val WIDGET_NO_UPCOMING_TEXT = "No upcoming alarms"

    /**
     * Picks the primary group for 1-tap toggling:
     * 1. First enabled non-standalone group.
     * 2. First non-standalone group.
     * 3. Fallback to an enabled (then any) standalone group only if it has alarms.
     */
    fun selectPrimaryGroup(groups: List<GroupWithAlarms>): GroupWithAlarms? {
        val visibleGroups = filterVisibleGroups(groups)
        val nonStandalone = visibleGroups.filterNot { it.group.isStandalone }
        return nonStandalone.firstOrNull { it.group.isEnabled }
            ?: nonStandalone.firstOrNull()
            ?: visibleGroups.firstOrNull { it.group.isEnabled }
            ?: visibleGroups.firstOrNull()
    }

    /**
     * Picks the active group with upcoming alarms remaining today, preferring the earliest
     * upcoming trigger (breaking ties toward non-standalone groups).
     */
    fun selectSkippableGroup(groups: List<GroupWithAlarms>): GroupWithAlarms? {
        return groups
            .asSequence()
            .filter { it.hasUpcomingToday }
            .sortedWith(
                compareBy<GroupWithAlarms>(
                    { it.nextTriggerEpochMillis ?: Long.MAX_VALUE },
                    { it.group.isStandalone },
                    { it.group.sortOrder },
                    { it.group.id },
                ),
            )
            .firstOrNull()
    }

    /**
     * Returns the earliest scheduled trigger across all enabled groups, or null if none armed.
     */
    fun earliestNextTriggerEpochMillis(groups: List<GroupWithAlarms>): Long? {
        return groups
            .asSequence()
            .filter { it.group.isEnabled }
            .mapNotNull { it.nextTriggerEpochMillis }
            .minOrNull()
    }

    fun buildTileSnapshot(
        groups: List<GroupWithAlarms>,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        use24Hour: Boolean,
        isUnlocked: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): TileSnapshot {
        if (!isUnlocked) {
            return TileSnapshot(
                state = Tile.STATE_UNAVAILABLE,
                label = TILE_LABEL,
                subtitle = SUBTITLE_LOCKED,
                primaryGroupId = null,
                primaryGroupEnabled = false,
                skippableGroupId = null,
                remainingTodayCount = 0,
            )
        }

        val visibleGroups = filterVisibleGroups(groups)
        val primary = selectPrimaryGroup(groups)
        val skippable = selectSkippableGroup(groups)
        val nextTrigger = earliestNextTriggerEpochMillis(groups)

        val (state, subtitle) = when {
            visibleGroups.isEmpty() -> Tile.STATE_INACTIVE to SUBTITLE_NO_ALARMS
            nextTrigger == null -> Tile.STATE_INACTIVE to SUBTITLE_ALL_OFF
            skippable != null && skippable.remainingTodayCount > 0 -> {
                Tile.STATE_ACTIVE to "Skip ${skippable.remainingTodayCount} left"
            }
            else -> {
                val formattedTime = formatTime(
                    epochMillis = nextTrigger,
                    zoneId = zoneId,
                    use24Hour = use24Hour,
                    locale = locale,
                )
                Tile.STATE_ACTIVE to "Next $formattedTime"
            }
        }

        return TileSnapshot(
            state = state,
            label = TILE_LABEL,
            subtitle = subtitle,
            primaryGroupId = primary?.group?.id,
            primaryGroupEnabled = primary?.group?.isEnabled == true,
            skippableGroupId = skippable?.group?.id,
            remainingTodayCount = skippable?.remainingTodayCount ?: 0,
        )
    }

    fun buildWidgetSnapshot(
        groups: List<GroupWithAlarms>,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        use24Hour: Boolean,
        isUnlocked: Boolean = true,
        locale: Locale = Locale.getDefault(),
    ): WidgetSnapshot {
        if (!isUnlocked) {
            return WidgetSnapshot(
                isLocked = true,
                nextAlarmLine = WIDGET_LOCKED_TEXT,
                nextTriggerEpochMillis = null,
                primaryGroup = null,
                skipGroup = null,
            )
        }

        val primary = selectPrimaryGroup(groups)
        val skippable = selectSkippableGroup(groups)
        val nextTrigger = earliestNextTriggerEpochMillis(groups)

        val nextAlarmLine = if (nextTrigger != null) {
            val timeText = formatTime(
                epochMillis = nextTrigger,
                zoneId = zoneId,
                use24Hour = use24Hour,
                locale = locale,
            )
            val countdownText = formatCountdown(
                triggerEpochMillis = nextTrigger,
                nowEpochMillis = nowEpochMillis,
            )
            "$timeText \u00B7 $countdownText"
        } else {
            WIDGET_NO_UPCOMING_TEXT
        }

        return WidgetSnapshot(
            isLocked = false,
            nextAlarmLine = nextAlarmLine,
            nextTriggerEpochMillis = nextTrigger,
            primaryGroup = primary?.let {
                WidgetGroupSummary(
                    groupId = it.group.id,
                    name = it.group.name,
                    isEnabled = it.group.isEnabled,
                )
            },
            skipGroup = skippable?.let {
                WidgetSkipSummary(
                    groupId = it.group.id,
                    remainingCount = it.remainingTodayCount,
                )
            },
        )
    }

    fun formatTime(
        epochMillis: Long,
        zoneId: ZoneId,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val localTime = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalTime()
        return if (use24Hour) {
            localTime.format(DateTimeFormatter.ofPattern("HH:mm", locale))
        } else {
            val clock = localTime.format(DateTimeFormatter.ofPattern("h:mm", locale))
            val meridiem = localTime.format(DateTimeFormatter.ofPattern("a", locale)).uppercase(locale)
            "$clock $meridiem"
        }
    }

    fun formatCountdown(triggerEpochMillis: Long, nowEpochMillis: Long): String {
        val diffMillis = max(0L, triggerEpochMillis - nowEpochMillis)
        if (diffMillis < 60_000L) return "in < 1m"
        val totalMinutes = (diffMillis + 59_999L) / 60_000L
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        return when {
            days > 0 && hours > 0 -> "in ${days}d ${hours}h"
            days > 0 -> "in ${days}d"
            hours > 0 && minutes > 0 -> "in ${hours}h ${minutes}m"
            hours > 0 -> "in ${hours}h"
            else -> "in ${minutes}m"
        }
    }

    private fun filterVisibleGroups(groups: List<GroupWithAlarms>): List<GroupWithAlarms> =
        groups.filter { !it.group.isStandalone || it.alarms.isNotEmpty() }
}
