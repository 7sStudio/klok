package com.sevenstudio.klok.model

import java.time.DayOfWeek

enum class RepeatPreset(val displayName: String) {
    ONCE("Once"),
    DAILY("Every day"),
    WEEKDAYS("Weekdays"),
    WEEKENDS("Weekends"),
    CUSTOM("Custom"),
}

data class RepeatSchedule(
    val days: Set<DayOfWeek> = emptySet(),
) {
    val isOneShot: Boolean get() = days.isEmpty()
    val isDaily: Boolean get() = days.size == 7
    val isWeekdays: Boolean get() = days == WEEKDAYS_SET
    val isWeekends: Boolean get() = days == WEEKENDS_SET

    val preset: RepeatPreset
        get() = when {
            days.isEmpty() -> RepeatPreset.ONCE
            isDaily -> RepeatPreset.DAILY
            isWeekdays -> RepeatPreset.WEEKDAYS
            isWeekends -> RepeatPreset.WEEKENDS
            else -> RepeatPreset.CUSTOM
        }

    fun toBitmask(): Int {
        var mask = 0
        for (day in days) {
            mask = mask or (1 shl (day.value - 1))
        }
        return mask
    }

    fun shortLabel(): String = when (preset) {
        RepeatPreset.ONCE -> "Once"
        RepeatPreset.DAILY -> "Every day"
        RepeatPreset.WEEKDAYS -> "Mon\u2013Fri"
        RepeatPreset.WEEKENDS -> "Sat, Sun"
        RepeatPreset.CUSTOM -> DayOfWeek.entries
            .filter { it in days }
            .joinToString(", ") { dayShortName(it) }
    }

    fun toggleDay(day: DayOfWeek): RepeatSchedule {
        val next = days.toMutableSet()
        if (!next.add(day)) {
            next.remove(day)
        }
        return RepeatSchedule(next)
    }

    companion object {
        val WEEKDAYS_SET: Set<DayOfWeek> = setOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        )
        val WEEKENDS_SET: Set<DayOfWeek> = setOf(
            DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY,
        )

        val ONCE = RepeatSchedule(emptySet())
        val DAILY = RepeatSchedule(DayOfWeek.entries.toSet())
        val WEEKDAYS = RepeatSchedule(WEEKDAYS_SET)
        val WEEKENDS = RepeatSchedule(WEEKENDS_SET)

        fun fromBitmask(mask: Int): RepeatSchedule {
            val result = mutableSetOf<DayOfWeek>()
            for (day in DayOfWeek.entries) {
                if ((mask and (1 shl (day.value - 1))) != 0) {
                    result.add(day)
                }
            }
            return RepeatSchedule(result)
        }

        fun dayShortName(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "Mon"
            DayOfWeek.TUESDAY -> "Tue"
            DayOfWeek.WEDNESDAY -> "Wed"
            DayOfWeek.THURSDAY -> "Thu"
            DayOfWeek.FRIDAY -> "Fri"
            DayOfWeek.SATURDAY -> "Sat"
            DayOfWeek.SUNDAY -> "Sun"
        }

        fun daySingleLetter(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "M"
            DayOfWeek.TUESDAY -> "T"
            DayOfWeek.WEDNESDAY -> "W"
            DayOfWeek.THURSDAY -> "T"
            DayOfWeek.FRIDAY -> "F"
            DayOfWeek.SATURDAY -> "S"
            DayOfWeek.SUNDAY -> "S"
        }
    }
}
