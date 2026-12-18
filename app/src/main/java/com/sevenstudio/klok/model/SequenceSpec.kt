package com.sevenstudio.klok.model

import java.time.LocalTime

/**
 * Specification for generating a cluster of alarms in seconds.
 */
sealed interface SequenceSpec {
    val labelPrefix: String

    /**
     * Generates [count] evenly spaced alarms starting at [startHour]:[startMinute]
     * separated by [intervalMinutes] (e.g. 7:23, 7:25, 7:27, 7:29).
     */
    data class IntervalBurst(
        val startHour: Int,
        val startMinute: Int,
        val intervalMinutes: Int,
        val count: Int,
        override val labelPrefix: String = "",
    ) : SequenceSpec {
        init {
            require(startHour in 0..23) { "startHour must be in 0..23" }
            require(startMinute in 0..59) { "startMinute must be in 0..59" }
            require(intervalMinutes in 1..240) { "intervalMinutes must be in 1..240" }
            require(count in 1..30) { "count must be in 1..30" }
        }
    }

    /**
     * Generates alarms from an arbitrary rapid-entry list of times
     * (e.g. 7:23, 7:25, 7:27, 7:30, 8:00, 8:50).
     */
    data class CustomTimes(
        val times: List<LocalTime>,
        override val labelPrefix: String = "",
    ) : SequenceSpec {
        init {
            require(times.isNotEmpty()) { "times must not be empty" }
        }
    }

    fun expandTimes(): List<LocalTime> = when (this) {
        is IntervalBurst -> {
            val base = LocalTime.of(startHour, startMinute)
            (0 until count).map { index ->
                base.plusMinutes((index * intervalMinutes).toLong())
            }.distinct().sorted()
        }
        is CustomTimes -> times.distinct().sorted()
    }

    companion object {
        private val TIME_TOKEN_REGEX = Regex("""\b(\d{1,2})[:.](\d{2})\s*(am|pm)?\b""", RegexOption.IGNORE_CASE)

        /**
         * Parses quick free-form text like "7:23, 7:25, 7:27, 7:30, 8:00, 8:50" or "6:30am 6:45am".
         */
        fun parseQuickTimes(rawInput: String): List<LocalTime> {
            return TIME_TOKEN_REGEX.findAll(rawInput).mapNotNull { match ->
                val rawHour = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val minute = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                val meridiem = match.groupValues[3].lowercase()
                if (minute !in 0..59) return@mapNotNull null
                val hour = when (meridiem) {
                    "am" -> when {
                        rawHour !in 1..12 -> return@mapNotNull null
                        rawHour == 12 -> 0
                        else -> rawHour
                    }
                    "pm" -> when {
                        rawHour !in 1..12 -> return@mapNotNull null
                        rawHour == 12 -> 12
                        else -> rawHour + 12
                    }
                    else -> if (rawHour in 0..23) rawHour else return@mapNotNull null
                }
                LocalTime.of(hour, minute)
            }.distinct().sorted().toList()
        }
    }
}

/**
 * Curated one-tap group templates (P2).
 */
enum class GroupPreset(
    val displayName: String,
    val subtitle: String,
    val color: GroupColor,
    val icon: GroupIcon,
    val schedule: RepeatSchedule,
    val times: List<LocalTime>,
) {
    HEAVY_SLEEPER(
        displayName = "Heavy Sleeper Cluster",
        subtitle = "6 staggered alarms from 7:23 to 8:50",
        color = GroupColor.INDIGO,
        icon = GroupIcon.NONE,
        schedule = RepeatSchedule.WEEKDAYS,
        times = listOf(
            LocalTime.of(7, 23),
            LocalTime.of(7, 25),
            LocalTime.of(7, 27),
            LocalTime.of(7, 30),
            LocalTime.of(8, 0),
            LocalTime.of(8, 50),
        ),
    ),
    WORKDAY_ROUTINE(
        displayName = "Workday Routine",
        subtitle = "Wake, stretch, leave-by cluster (6:45\u20137:45)",
        color = GroupColor.OCEAN,
        icon = GroupIcon.NONE,
        schedule = RepeatSchedule.WEEKDAYS,
        times = listOf(
            LocalTime.of(6, 45),
            LocalTime.of(7, 0),
            LocalTime.of(7, 15),
            LocalTime.of(7, 45),
        ),
    ),
    WEEKEND_EASE(
        displayName = "Weekend Ease",
        subtitle = "Gentle Saturday & Sunday wake-up (9:00\u20139:30)",
        color = GroupColor.SAGE,
        icon = GroupIcon.NONE,
        schedule = RepeatSchedule.WEEKENDS,
        times = listOf(
            LocalTime.of(9, 0),
            LocalTime.of(9, 15),
            LocalTime.of(9, 30),
        ),
    ),
    GYM_MORNING(
        displayName = "Early Gym",
        subtitle = "Pre-dawn burst (5:45, 5:50, 5:55)",
        color = GroupColor.TEAL,
        icon = GroupIcon.NONE,
        schedule = RepeatSchedule(
            setOf(
                java.time.DayOfWeek.MONDAY,
                java.time.DayOfWeek.WEDNESDAY,
                java.time.DayOfWeek.FRIDAY,
            )
        ),
        times = listOf(
            LocalTime.of(5, 45),
            LocalTime.of(5, 50),
            LocalTime.of(5, 55),
        ),
    ),
}
