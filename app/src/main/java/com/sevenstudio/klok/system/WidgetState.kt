package com.sevenstudio.klok.system

import android.content.Context
import android.text.format.DateFormat
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.WeatherCondition
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.scene.Morning
import com.sevenstudio.klok.ui.scene.Place
import com.sevenstudio.klok.ui.scene.sunriseMillis
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** What the widgets know. One picture of the alarms, shared by all of them. */
data class WidgetState(
    /** Before the first unlock after a restart the alarms cannot be read, though they still ring. */
    val isLocked: Boolean = false,
    val groups: List<GroupWithAlarms> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val now: Long = 0L,
    val zone: ZoneId = ZoneId.systemDefault(),
    val use24Hour: Boolean = true,
    val forecast: WeatherSnapshot? = null,
    val lastSkip: Skip? = null,
    val napId: Long? = null,
    val early: EarlyMornings = EarlyMornings.NONE,
) {
    val next: NextRing? by lazy {
        groups.asSequence()
            .filter { it.group.isEnabled }
            .flatMap { owner -> owner.alarms.asSequence().map { owner to it } }
            .mapNotNull { (owner, alarm) -> trigger(owner, alarm)?.let { NextRing(owner, alarm, it) } }
            .minWithOrNull(compareBy({ it.at }, { it.alarm.id }))
    }

    /** Groups and single alarms, in the order of the app. */
    val boards: List<GroupWithAlarms>
        get() = groups.filterNot { it.group.isStandalone }.sortedWith(compareBy({ it.group.sortOrder }, { it.group.id }))

    val singles: List<Pair<GroupWithAlarms, AlarmItem>>
        get() = groups.filter { it.group.isStandalone }
            .flatMap { owner -> owner.alarms.map { owner to it } }
            .sortedBy { it.second.totalMinutesOfDay }

    /** The skip that can still be taken back. */
    val undoable: Skip? get() = lastSkip?.takeIf { it.isStanding(groups, now) }

    val nap: NextRing?
        get() = singles.firstOrNull { it.second.id == napId }
            ?.let { (owner, alarm) -> trigger(owner, alarm)?.let { NextRing(owner, alarm, it) } }

    fun trigger(owner: GroupWithAlarms, alarm: AlarmItem): Long? =
        AlarmTimeCalculator.computeNextTriggerEpochMillis(alarm, owner.group, now, zone, settings.holidayCountryCode, early)

    fun nextRingOf(owner: GroupWithAlarms): NextRing? =
        owner.alarms.mapNotNull { alarm -> trigger(owner, alarm)?.let { NextRing(owner, alarm, it) } }.minByOrNull { it.at }

    fun nextOf(owner: GroupWithAlarms): Long? = nextRingOf(owner)?.at

    fun parts(at: Long): FormattedTimeParts =
        TimeFormatting.formatTimeParts(Instant.ofEpochMilli(at).atZone(zone).toLocalTime(), use24Hour)

    fun time(at: Long): String = parts(at).fullText

    /** "today", "tomorrow", "Friday". */
    fun day(at: Long): String = dayInSentence(at, now, zone)

    /** For landscapes without an alarm: a quiet evening, the same one all day long. */
    val evening: Long
        get() = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atTime(21, 0).atZone(zone).toInstant().toEpochMilli()

    /** "Today" or "Thu", where there is no room for more. */
    fun shortDay(at: Long): String =
        if (day(at) == "today") "Today" else Instant.ofEpochMilli(at).atZone(zone).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())

    fun dayAndTime(at: Long, narrow: Boolean): String =
        if (narrow) "${shortDay(at)} ${time(at)}" else "${day(at).replaceFirstChar { it.uppercase() }}, ${time(at)}"

    fun morning(at: Long): Morning = Morning.at(at, Place.of(settings, zone, at), forecast)
}

/** What is worth knowing about a morning, as value and meaning; only what is actually known. */
internal fun WidgetState.facts(at: Long): List<Pair<String, String>> = buildList {
    val place = Place.of(settings, zone, at)
    forecast?.at(at)?.let { add("${it.temperatureCelsius.roundToInt()}°" to it.condition.label(it.isDay)) }
    if (place.isKnown) sunriseMillis(at, place, zone)?.let { add(time(it) to "Sunrise") }
    // Only for alarms that end a night.
    if (Instant.ofEpochMilli(at).atZone(zone).hour in 3..11) {
        val asleepBy = at - SLEEP_HOURS * 3_600_000L
        if (asleepBy > now) add(time(asleepBy) to "For $SLEEP_HOURS h of sleep")
    }
}

private const val SLEEP_HOURS = 8

/** An alarm, and when it rings. */
data class NextRing(val owner: GroupWithAlarms, val alarm: AlarmItem, val at: Long) {
    /** What to call it: its own label for a single alarm, the group's name for the others. */
    val name: String get() = if (owner.group.isStandalone) alarm.label else owner.group.name
}

internal fun dayInSentence(at: Long, now: Long, zone: ZoneId): String =
    TimeFormatting.dayName(at, now, zone).let { if (it == "Today" || it == "Tomorrow") it.lowercase() else it }

internal suspend fun loadWidgetState(context: Context): WidgetState {
    if (!isUserUnlocked(context)) return WidgetState(isLocked = true)
    val container = (context.applicationContext as CadenceApplication).container
    val settings = container.repository.observeAppSettings().first()
    return WidgetState(
        groups = container.repository.getAllGroupsWithAlarms(),
        settings = settings,
        now = container.timeProvider.nowEpochMillis(),
        zone = container.timeProvider.zoneId(),
        use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context),
        forecast = if (settings.weatherBackdropEnabled) {
            runCatching { DirectBootAlarmStore(context).getWeatherSnapshot() }.getOrNull()
        } else {
            null
        },
        lastSkip = Skips.last(context),
        napId = Naps.runningId(context),
        early = DirectBootAlarmStore(context).earlyMornings(container.timeProvider.zoneId()),
    )
}

/** What the widget picker shows: a believable week, tomorrow being a workday. */
internal fun sampleWidgetState(context: Context): WidgetState {
    val zone = ZoneId.systemDefault()
    val now = LocalDate.now(zone).atTime(LocalTime.of(22, 10)).atZone(zone).toInstant().toEpochMilli()
    fun group(id: Long, name: String, icon: GroupIcon, color: GroupColor, on: Boolean, vararg times: Pair<Int, Int>): GroupWithAlarms {
        val group = AlarmGroup(
            id = id, name = name, isEnabled = on, defaultSchedule = RepeatSchedule.DAILY, icon = icon, color = color, sortOrder = id.toInt(),
        )
        return GroupWithAlarms(group, times.mapIndexed { i, (h, m) -> AlarmItem(id = id * 100 + i, groupId = id, hour = h, minute = m) })
    }
    return WidgetState(
        groups = listOf(
            group(1, "Workday", GroupIcon.WORK, GroupColor.AMBER, true, 7 to 5, 7 to 15, 7 to 30, 8 to 0),
            group(2, "Early gym", GroupIcon.FITNESS, GroupColor.TEAL, true, 18 to 0, 18 to 20),
            group(3, "Easy weekend", GroupIcon.WEEKEND, GroupColor.PLUM, false, 9 to 30, 9 to 45),
        ),
        settings = AppSettings(weatherLatitude = 46.0, weatherLongitude = zone.rules.getStandardOffset(Instant.now()).totalSeconds / 240.0),
        now = now,
        zone = zone,
        use24Hour = DateFormat.is24HourFormat(context),
        // Fetched at the moment it is asked about, so it holds.
        forecast = WeatherSnapshot("", 9.0, WeatherCondition.PARTLY_CLOUDY, isDay = true, fetchedAtEpochMillis = now + 9 * 3_600_000L, cloudCover = 0.35f),
    )
}
