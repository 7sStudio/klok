package com.sevenstudio.klok.system

import android.service.quicksettings.Tile
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class SystemSurfaceStateTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val nowMillis: Long = ZonedDateTime.of(2026, 12, 18, 0, 41, 0, 0, zone)
        .toInstant()
        .toEpochMilli()
    private val nextMorningMillis: Long = ZonedDateTime.of(2026, 12, 18, 7, 23, 0, 0, zone)
        .toInstant()
        .toEpochMilli()
    private val tomorrowMorningMillis: Long = ZonedDateTime.of(2026, 12, 19, 7, 23, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun tileSnapshot_lockedDirectBoot_isUnavailable() {
        val snapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(workGroup(isEnabled = true, nextTrigger = tomorrowMorningMillis)),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            isUnlocked = false,
            locale = Locale.US,
        )

        assertEquals(Tile.STATE_UNAVAILABLE, snapshot.state)
        assertEquals("Klok", snapshot.label)
        assertEquals("Locked", snapshot.subtitle)
        assertNull(snapshot.primaryGroupId)
        assertNull(snapshot.skippableGroupId)
    }

    @Test
    fun tileSnapshot_emptyCatalog_isInactiveWithNoAlarmsSubtitle() {
        val emptySnapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = emptyList(),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )

        assertEquals(Tile.STATE_INACTIVE, emptySnapshot.state)
        assertEquals("Klok", emptySnapshot.label)
        assertEquals("No alarms", emptySnapshot.subtitle)
        assertNull(emptySnapshot.primaryGroupId)

        // An empty standalone container should also behave as empty catalog.
        val emptyStandalone = GroupWithAlarms(
            group = AlarmGroup(id = 99L, name = "Quick alarms", isEnabled = true, isStandalone = true),
            alarms = emptyList(),
        )
        val standaloneEmptySnapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(emptyStandalone),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals(Tile.STATE_INACTIVE, standaloneEmptySnapshot.state)
        assertEquals("No alarms", standaloneEmptySnapshot.subtitle)
        assertNull(standaloneEmptySnapshot.primaryGroupId)
    }

    @Test
    fun tileSnapshot_allGroupsOff_isInactiveWithAllOffSubtitleAndRetainsPrimaryGroup() {
        val disabledWork = workGroup(id = 10L, isEnabled = false, nextTrigger = null)
        val snapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(disabledWork),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )

        assertEquals(Tile.STATE_INACTIVE, snapshot.state)
        assertEquals("All off", snapshot.subtitle)
        assertEquals(10L, snapshot.primaryGroupId)
        assertFalse(snapshot.primaryGroupEnabled)
        assertNull(snapshot.skippableGroupId)
    }

    @Test
    fun tileSnapshot_armedFutureAlarm_formatsNextTime12hAnd24h() {
        val group = workGroup(
            id = 1L,
            isEnabled = true,
            nextTrigger = tomorrowMorningMillis,
            remainingTodayIds = emptySet(),
        )

        val snapshot12h = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(group),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals(Tile.STATE_ACTIVE, snapshot12h.state)
        assertEquals("Next 7:23 AM", snapshot12h.subtitle)
        assertEquals(1L, snapshot12h.primaryGroupId)
        assertTrue(snapshot12h.primaryGroupEnabled)
        assertNull(snapshot12h.skippableGroupId)

        val snapshot24h = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(group),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = true,
            locale = Locale.US,
        )
        assertEquals(Tile.STATE_ACTIVE, snapshot24h.state)
        assertEquals("Next 07:23", snapshot24h.subtitle)
    }

    @Test
    fun tileSnapshot_remainingAlarmsToday_showsSkipCountSubtitle() {
        val group = workGroup(
            id = 2L,
            isEnabled = true,
            nextTrigger = nextMorningMillis,
            remainingTodayIds = setOf(101L, 102L, 103L, 104L),
        )

        val snapshot = SystemSurfaceStateBuilder.buildTileSnapshot(
            groups = listOf(group),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )

        assertEquals(Tile.STATE_ACTIVE, snapshot.state)
        assertEquals("Skip 4 left", snapshot.subtitle)
        assertEquals(2L, snapshot.skippableGroupId)
        assertEquals(4, snapshot.remainingTodayCount)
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

    @Test
    fun widgetSnapshot_armedWithoutRemainingToday_formatsTimeCountdownAndHidesSkipButton() {
        val group = workGroup(
            id = 5L,
            name = "Work",
            isEnabled = true,
            nextTrigger = nextMorningMillis,
            remainingTodayIds = emptySet(),
        )

        val snapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(group),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )

        assertFalse(snapshot.isLocked)
        assertEquals("7:23 AM \u00B7 in 6h 42m", snapshot.nextAlarmLine)
        assertEquals(nextMorningMillis, snapshot.nextTriggerEpochMillis)
        assertNotNull(snapshot.primaryGroup)
        assertEquals("Work", snapshot.primaryGroup?.name)
        assertEquals("Turn off", snapshot.primaryGroup?.toggleLabel)
        assertNull(snapshot.skipGroup)
    }

    @Test
    fun widgetSnapshot_armedWithRemainingToday_showsSkipRestButtonForEarliestGroup() {
        val laterGroup = workGroup(
            id = 6L,
            name = "Evening",
            isEnabled = true,
            nextTrigger = nextMorningMillis + 3_600_000L,
            remainingTodayIds = setOf(201L, 202L),
        )
        val earlierGroup = workGroup(
            id = 7L,
            name = "Morning",
            isEnabled = true,
            nextTrigger = nextMorningMillis,
            remainingTodayIds = setOf(301L, 302L, 303L),
        )

        val snapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(laterGroup, earlierGroup),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = true,
            locale = Locale.US,
        )

        assertEquals("07:23 \u00B7 in 6h 42m", snapshot.nextAlarmLine)
        assertNotNull(snapshot.skipGroup)
        assertEquals(7L, snapshot.skipGroup?.groupId)
        assertEquals(3, snapshot.skipGroup?.remainingCount)
        assertEquals("Skip rest", snapshot.skipGroup?.buttonLabel)
    }

    @Test
    fun widgetSnapshot_allOffAndEmptyAndLockedStates() {
        val disabledGroup = workGroup(id = 8L, name = "Weekday", isEnabled = false, nextTrigger = null)
        val offSnapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(disabledGroup),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals("No upcoming alarms", offSnapshot.nextAlarmLine)
        assertEquals("Turn on", offSnapshot.primaryGroup?.toggleLabel)
        assertNull(offSnapshot.skipGroup)

        val emptySnapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = emptyList(),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals("No upcoming alarms", emptySnapshot.nextAlarmLine)
        assertNull(emptySnapshot.primaryGroup)
        assertNull(emptySnapshot.skipGroup)

        val lockedSnapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(disabledGroup),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            isUnlocked = false,
            locale = Locale.US,
        )
        assertTrue(lockedSnapshot.isLocked)
        assertEquals("Unlock to view alarms", lockedSnapshot.nextAlarmLine)
        assertNull(lockedSnapshot.primaryGroup)
        assertNull(lockedSnapshot.skipGroup)
    }

    @Test
    fun formatCountdown_coversSubMinuteMinutesHoursAndDays() {
        assertEquals("in < 1m", SystemSurfaceStateBuilder.formatCountdown(nowMillis + 30_000L, nowMillis))
        assertEquals("in 14m", SystemSurfaceStateBuilder.formatCountdown(nowMillis + 14 * 60_000L, nowMillis))
        assertEquals("in 6h", SystemSurfaceStateBuilder.formatCountdown(nowMillis + 6 * 3_600_000L, nowMillis))
        assertEquals(
            "in 6h 42m",
            SystemSurfaceStateBuilder.formatCountdown(nowMillis + (6 * 60 + 42) * 60_000L, nowMillis),
        )
        assertEquals("in 2d", SystemSurfaceStateBuilder.formatCountdown(nowMillis + 48 * 3_600_000L, nowMillis))
        assertEquals("in 2d 4h", SystemSurfaceStateBuilder.formatCountdown(nowMillis + 52 * 3_600_000L, nowMillis))
    }

    @Test
    fun widgetSnapshot_compactTextAndPreviewSampleArePopulated() {
        val armed = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(workGroup(id = 9L, isEnabled = true, nextTrigger = nextMorningMillis)),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertTrue(armed.isArmed)
        assertEquals("7:23 AM", armed.compactPrimaryText)
        assertEquals("in 6h 42m", armed.compactSecondaryText)

        val preview = SystemSurfaceStateBuilder.previewWidgetSnapshot()
        assertTrue(preview.isArmed)
        assertEquals("7:00 AM", preview.compactPrimaryText)
        assertEquals("in 6h 30m", preview.compactSecondaryText)
        assertNotNull(preview.primaryGroup)
        assertNotNull(preview.skipGroup)
    }

    @Test
    fun widgetSnapshot_quickAlarmEarliestAndWeatherChipAreFormatted() {
        val quickAlarmGroup = GroupWithAlarms(
            group = AlarmGroup(id = 20L, name = "Quick alarms", isEnabled = true, isStandalone = true),
            alarms = listOf(AlarmItem(id = 201L, groupId = 20L, hour = 7, minute = 23, isEnabled = true)),
            nextTriggerEpochMillis = nextMorningMillis,
        )
        val laterWork = workGroup(
            id = 21L,
            name = "Work",
            isEnabled = true,
            nextTrigger = tomorrowMorningMillis,
        )
        val weather = WeatherSnapshot(
            cityName = "Paris",
            temperatureCelsius = 9.4,
            condition = WeatherCondition.CLOUDY,
            isDay = true,
            fetchedAtEpochMillis = nowMillis,
        )

        val snapshot = SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = listOf(laterWork, quickAlarmGroup),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
            weatherSnapshot = weather,
        )

        assertEquals("Quick alarm", snapshot.nextAlarmSourceLabel)
        assertEquals("9\u00B0 \u00B7 Cloudy", snapshot.weatherChip)
        assertEquals("7:23 AM \u00B7 in 6h 42m", snapshot.nextAlarmLine)
    }

    @Test
    fun groupWidgetSnapshot_resolvesConfiguredGroupFallbackAndAlarms() {
        val morning = workGroup(
            id = 10L,
            name = "Morning",
            isEnabled = true,
            nextTrigger = nextMorningMillis,
            remainingTodayIds = setOf(1001L),
        )
        val gym = workGroup(
            id = 11L,
            name = "Gym",
            isEnabled = false,
            nextTrigger = null,
        )

        val configured = SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
            groups = listOf(morning, gym),
            configuredGroupId = 11L,
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals(11L, configured.groupId)
        assertEquals("Gym", configured.groupName)
        assertEquals("OFF", configured.toggleLabel)
        assertEquals("Off \u00B7 1 alarm", configured.nextAlarmLine)
        assertFalse(configured.hasSkipRest)
        assertEquals(1, configured.alarms.size)

        // Unknown ID falls back to primary non-standalone group.
        val fallback = SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
            groups = listOf(morning, gym),
            configuredGroupId = 999L,
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = false,
            locale = Locale.US,
        )
        assertEquals(10L, fallback.groupId)
        assertEquals("Morning", fallback.groupName)
        assertEquals("ON", fallback.toggleLabel)
        assertTrue(fallback.hasSkipRest)
        assertEquals("7:23 AM", fallback.alarms.first().timeText)
    }

    @Test
    fun allGroupsWidgetSnapshot_excludesStandaloneAndFormatsRows() {
        val standalone = GroupWithAlarms(
            group = AlarmGroup(id = 1L, name = "Quick alarms", isEnabled = true, isStandalone = true),
            alarms = listOf(AlarmItem(id = 11L, groupId = 1L, hour = 6, minute = 30)),
            nextTriggerEpochMillis = nextMorningMillis,
        )
        val work = workGroup(id = 2L, name = "Work", isEnabled = true, nextTrigger = nextMorningMillis)
        val weekend = workGroup(id = 3L, name = "Weekend", isEnabled = false, nextTrigger = null)

        val snapshot = SystemSurfaceStateBuilder.buildAllGroupsWidgetSnapshot(
            groups = listOf(standalone, work, weekend),
            nowEpochMillis = nowMillis,
            zoneId = zone,
            use24Hour = true,
            locale = Locale.US,
        )

        assertFalse(snapshot.isLocked)
        assertEquals(2, snapshot.groups.size)
        assertEquals(1, snapshot.activeGroupCount)
        assertEquals("1 active", snapshot.headerStatusText)
        assertEquals("Work", snapshot.groups[0].name)
        assertEquals("07:23 \u00B7 in 6h 42m", snapshot.groups[0].statusLine)
        assertEquals("ON", snapshot.groups[0].toggleLabel)
        assertEquals("Weekend", snapshot.groups[1].name)
        assertEquals("Off \u00B7 1 alarm", snapshot.groups[1].statusLine)
        assertEquals("OFF", snapshot.groups[1].toggleLabel)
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
