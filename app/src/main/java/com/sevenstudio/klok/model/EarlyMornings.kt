package com.sevenstudio.klok.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Mornings on which alarms ring earlier because of the weather.
 *
 * The time the user set stays what it is; only the moment of ringing moves. A whole morning moves as
 * one, so a row of alarms keeps its order and its gaps.
 */
data class EarlyMornings(
    val minutes: Int = 0,
    /** Days with bad weather, and what is wrong with it; null when that is no longer known. */
    val days: Map<LocalDate, WeatherCondition?> = emptyMap(),
    /** Alarms that already rang early, by id, and the set time that must therefore stay silent. */
    val rung: Map<Long, Long> = emptyMap(),
) {
    fun hasRung(alarmId: Long, setForEpochMillis: Long): Boolean = rung[alarmId] == setForEpochMillis

    /** When an alarm set for [setForEpochMillis] rings. Never in the past: too late to be early means on time. */
    fun ringAt(setForEpochMillis: Long, nowEpochMillis: Long, createdAtEpochMillis: Long, zoneId: ZoneId): Long {
        if (minutes <= 0) return setForEpochMillis
        val local = Instant.ofEpochMilli(setForEpochMillis).atZone(zoneId)
        if (local.hour !in MORNING_HOURS || local.toLocalDate() !in days) return setForEpochMillis
        // Naps and "+5 min" alarms are about minutes, not about the way to work.
        if (setForEpochMillis - createdAtEpochMillis < FRESH_ALARM_MS) return setForEpochMillis
        val early = setForEpochMillis - minutes * 60_000L
        return if (early > nowEpochMillis) early else setForEpochMillis
    }

    /** "snow", "heavy rain": why the morning of [epochMillis] starts earlier. */
    fun reasonAt(epochMillis: Long, zoneId: ZoneId): String =
        days[Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()]?.let(::word).orEmpty()

    companion object {
        val NONE = EarlyMornings()

        /** Alarms at these hours end a night. */
        val MORNING_HOURS = 4..11
        private const val FRESH_ALARM_MS = 3 * 3_600_000L

        /** Snow that fell during the night still lies there in the morning; rain only matters while it falls. */
        private val SNOW_HOURS = 0..9
        private val RAIN_HOURS = 5..9
        private const val HEAVY = 0.9f

        fun badDays(hours: List<WeatherHour>, zoneId: ZoneId): Map<LocalDate, WeatherCondition> {
            val days = mutableMapOf<LocalDate, WeatherCondition>()
            for (hour in hours) {
                val at = Instant.ofEpochMilli(hour.epochMillis).atZone(zoneId)
                val slows = when (hour.condition) {
                    WeatherCondition.SNOW, WeatherCondition.SLEET -> at.hour in SNOW_HOURS
                    WeatherCondition.STORM -> at.hour in RAIN_HOURS
                    WeatherCondition.RAIN -> at.hour in RAIN_HOURS && hour.intensity >= HEAVY
                    else -> false
                }
                if (!slows) continue
                val known = days[at.toLocalDate()]
                if (known == null || rank(hour.condition) > rank(known)) days[at.toLocalDate()] = hour.condition
            }
            return days
        }

        private fun rank(condition: WeatherCondition) = when (condition) {
            WeatherCondition.SNOW -> 3
            WeatherCondition.SLEET -> 2
            WeatherCondition.STORM -> 1
            else -> 0
        }

        fun word(condition: WeatherCondition): String = when (condition) {
            WeatherCondition.SNOW -> "snow"
            WeatherCondition.SLEET -> "sleet"
            WeatherCondition.STORM -> "storm"
            else -> "heavy rain"
        }
    }
}
