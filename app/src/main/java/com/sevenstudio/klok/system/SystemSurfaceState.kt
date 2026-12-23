package com.sevenstudio.klok.system

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.UserManager
import android.service.quicksettings.Tile
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.common.TimeFormatting
import java.time.Instant
import java.time.ZoneId

/**
 * Direct Boot safety guard: returns false while credential-encrypted storage is locked
 * so system surfaces never open Room SQLite before first unlock.
 */
internal fun isUserUnlocked(context: Context): Boolean {
    val userManager = context.getSystemService(UserManager::class.java)
    return userManager?.isUserUnlocked != false
}

/**
 * Reads SystemUI's dark-text legibility signal for the home screen wallpaper.
 * Returns null if the wallpaper engine publishes no colors (some live wallpapers) or errors.
 */
internal fun readWallpaperDarkTextHint(context: Context): Boolean? = try {
    val colors = WallpaperManager.getInstance(context)
        .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    if (colors == null) {
        null
    } else {
        (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
    }
} catch (_: Throwable) {
    null
}

/** What the Quick Settings tile says. Pressing it switches [groupId], so that is what it names. */
data class TileSnapshot(
    val state: Int,
    val label: String,
    val subtitle: String,
    val groupId: Long? = null,
)

object SystemSurfaceStateBuilder {
    const val TILE_LABEL = "Klok"

    /**
     * The group to switch: the chosen one, or else
     * 1. First enabled non-standalone group.
     * 2. First non-standalone group.
     * 3. Fallback to an enabled (then any) standalone group only if it has alarms.
     */
    fun selectPrimaryGroup(groups: List<GroupWithAlarms>, chosenId: Long? = null): GroupWithAlarms? {
        groups.firstOrNull { it.group.id == chosenId }?.let { return it }
        val visibleGroups = filterVisibleGroups(groups)
        val nonStandalone = visibleGroups.filterNot { it.group.isStandalone }
        return nonStandalone.firstOrNull { it.group.isEnabled }
            ?: nonStandalone.firstOrNull()
            ?: visibleGroups.firstOrNull { it.group.isEnabled }
            ?: visibleGroups.firstOrNull()
    }

    fun buildTileSnapshot(
        groups: List<GroupWithAlarms>,
        nowEpochMillis: Long,
        zoneId: ZoneId,
        use24Hour: Boolean,
        isUnlocked: Boolean = true,
        chosenId: Long? = null,
    ): TileSnapshot {
        if (!isUnlocked) return TileSnapshot(Tile.STATE_UNAVAILABLE, TILE_LABEL, "Locked")
        val primary = selectPrimaryGroup(groups, chosenId) ?: return TileSnapshot(Tile.STATE_INACTIVE, TILE_LABEL, "No alarms")
        val group = primary.group
        val next = primary.nextTriggerEpochMillis?.takeIf { group.isEnabled }
        return TileSnapshot(
            state = if (group.isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
            label = if (group.isStandalone) "Single alarms" else group.name,
            subtitle = when {
                !group.isEnabled -> "Off"
                next == null -> "No alarm ahead"
                else -> {
                    val time = TimeFormatting.formatTime(Instant.ofEpochMilli(next).atZone(zoneId).toLocalTime(), use24Hour)
                    val day = dayInSentence(next, nowEpochMillis, zoneId)
                    if (day == "today") time else "${day.replaceFirstChar { it.uppercase() }} $time"
                }
            },
            groupId = group.id,
        )
    }

    private fun filterVisibleGroups(groups: List<GroupWithAlarms>): List<GroupWithAlarms> =
        groups.filter { !it.group.isStandalone || it.alarms.isNotEmpty() }
}
