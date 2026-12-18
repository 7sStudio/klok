package com.sevenstudio.klok.contract

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Abstraction over wall clock & timezone so scheduling, countdowns, and "I'm Awake" logic
 * are 100% deterministic in unit tests.
 */
interface TimeProvider {
    fun nowEpochMillis(): Long
    fun zoneId(): ZoneId

    fun nowZonedDateTime(): ZonedDateTime =
        Instant.ofEpochMilli(nowEpochMillis()).atZone(zoneId())
}
