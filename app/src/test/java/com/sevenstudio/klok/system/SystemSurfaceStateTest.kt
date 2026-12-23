package com.sevenstudio.klok.system

import android.service.quicksettings.Tile
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The Quick Settings tile switches one group, and has to say which. */
class SystemSurfaceStateTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val nowMillis = at(18, 0, 41)
    private val nextMorningMillis = at(18, 7, 23)
    private val tomorrowMorningMillis = at(19, 7, 23)

    private fun at(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun tile(vararg groups: GroupWithAlarms, use24Hour: Boolean = false, isUnlocked: Boolean = true) =
        SystemSurfaceStateBuilder.buildTileSnapshot(groups.toList(), nowMillis, zone, use24Hour, isUnlocked)

    @Test
    fun tile_beforeFirstUnlock_isUnavailable() {
        assertEquals(
            TileSnapshot(Tile.STATE_UNAVAILABLE, "Klok", "Locked"),
            tile(workGroup(isEnabled = true, nextTrigger = tomorrowMorningMillis), isUnlocked = false),
        )
    }

    @Test
    fun tile_withoutAlarms_saysSo() {
        val emptyStandalone = GroupWithAlarms(AlarmGroup(id = 99L, name = "Quick alarms", isStandalone = true), alarms = emptyList())
        for (snapshot in listOf(tile(), tile(emptyStandalone))) {
            assertEquals(Tile.STATE_INACTIVE, snapshot.state)
            assertEquals("No alarms", snapshot.subtitle)
            assertNull(snapshot.groupId)
        }
    }

    @Test
    fun tile_namesTheGroupItSwitches() {
        assertEquals(
            TileSnapshot(Tile.STATE_INACTIVE, "Work", "Off", groupId = 10L),
            tile(workGroup(id = 10L, isEnabled = false, nextTrigger = null)),
        )
        assertEquals(
            TileSnapshot(Tile.STATE_ACTIVE, "Work", "Tomorrow 7:23 am", groupId = 1L),
            tile(workGroup(isEnabled = true, nextTrigger = tomorrowMorningMillis)),
        )
        assertEquals("07:23", tile(workGroup(isEnabled = true, nextTrigger = nextMorningMillis), use24Hour = true).subtitle)
    }

    @Test
    fun tile_switchesTheChosenGroup_untilThatIsDeleted() {
        val work = workGroup(id = 1L, isEnabled = true, nextTrigger = tomorrowMorningMillis)
        val gym = workGroup(id = 2L, name = "Gym", isEnabled = false, nextTrigger = null)
        assertEquals(2L, SystemSurfaceStateBuilder.selectPrimaryGroup(listOf(work, gym), chosenId = 2L)?.group?.id)
        assertEquals(1L, SystemSurfaceStateBuilder.selectPrimaryGroup(listOf(work), chosenId = 2L)?.group?.id)
    }

    @Test
    fun primaryGroupSelection_prefersEnabledNonStandaloneOverDisabledAndStandalone() {
        val standalone = GroupWithAlarms(
            group = AlarmGroup(id = 1L, name = "Quick alarms", isEnabled = true, isStandalone = true),
            alarms = listOf(AlarmItem(id = 11L, groupId = 1L, hour = 6, minute = 30)),
            nextTriggerEpochMillis = nextMorningMillis,
        )
        val disabledGroup = workGroup(id = 2L, name = "Weekend", isEnabled = false, nextTrigger = null)
        val enabledGroup = workGroup(id = 3L, name = "Work", isEnabled = true, nextTrigger = tomorrowMorningMillis)

        val primary = SystemSurfaceStateBuilder.selectPrimaryGroup(
            listOf(standalone, disabledGroup, enabledGroup),
        )
        assertEquals(3L, primary?.group?.id)

        // When no non-standalone group is enabled, falls back to first non-standalone group.
        val allRegularOff = SystemSurfaceStateBuilder.selectPrimaryGroup(
            listOf(standalone, disabledGroup),
        )
        assertEquals(2L, allRegularOff?.group?.id)

        // When only a non-empty standalone group exists, falls back to it.
        val onlyStandalone = SystemSurfaceStateBuilder.selectPrimaryGroup(listOf(standalone))
        assertEquals(1L, onlyStandalone?.group?.id)
    }

    private fun workGroup(
        id: Long = 1L,
        name: String = "Work",
        isEnabled: Boolean,
        nextTrigger: Long?,
        remainingTodayIds: Set<Long> = emptySet(),
    ): GroupWithAlarms {
        return GroupWithAlarms(
            group = AlarmGroup(
                id = id,
                name = name,
                isEnabled = isEnabled,
                isStandalone = false,
            ),
            alarms = listOf(
                AlarmItem(id = id * 100 + 1, groupId = id, hour = 7, minute = 23, isEnabled = true),
            ),
            nextTriggerEpochMillis = nextTrigger,
            remainingTodayAlarmIds = remainingTodayIds,
        )
    }
}
