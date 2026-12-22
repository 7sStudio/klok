package com.sevenstudio.klok.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.chrono.HijrahChronology
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/**
 * Pure, deterministic, 100% offline public holiday calculator for major countries,
 * including Algeria, Morocco, and Tunisia via Android's built-in Umm al-Qura [HijrahChronology].
 * Supports fixed holidays, Gregorian Computus Easter-derived holidays, floating weekday
 * holidays, weekend substitute observance rules, and optional cached ICS overrides.
 */
object PublicHolidayCalendar {

    data class CountryHolidayOption(
        val code: String,
        val name: String,
    ) {
        val displayName: String get() = name
    }

    val SUPPORTED_COUNTRIES: List<CountryHolidayOption> = listOf(
        CountryHolidayOption("DZ", "Algeria"),
        CountryHolidayOption("AU", "Australia"),
        CountryHolidayOption("BE", "Belgium"),
        CountryHolidayOption("CA", "Canada"),
        CountryHolidayOption("FR", "France"),
        CountryHolidayOption("DE", "Germany"),
        CountryHolidayOption("IT", "Italy"),
        CountryHolidayOption("JP", "Japan"),
        CountryHolidayOption("MA", "Morocco"),
        CountryHolidayOption("NL", "Netherlands"),
        CountryHolidayOption("ES", "Spain"),
        CountryHolidayOption("CH", "Switzerland"),
        CountryHolidayOption("TN", "Tunisia"),
        CountryHolidayOption("GB", "United Kingdom"),
        CountryHolidayOption("US", "United States"),
    )

    val SUPPORTED_COUNTRY_CODES: Set<String> = SUPPORTED_COUNTRIES.map { it.code }.toSet()

    private val cache = ConcurrentHashMap<Pair<Int, String>, Set<LocalDate>>()
    private val remoteOverrides = ConcurrentHashMap<Pair<Int, String>, Set<LocalDate>>()

    fun displayNameForCode(countryCode: String): String {
        val normalized = normalizeCode(countryCode)
        return SUPPORTED_COUNTRIES.firstOrNull { it.code == normalized }?.name ?: ""
    }

    fun isPublicHoliday(date: LocalDate, countryCode: String): Boolean {
        val normalized = normalizeCode(countryCode)
        if (normalized.isEmpty()) return false
        return date in holidaysForYear(date.year, normalized)
    }

    fun holidaysForYear(year: Int, countryCode: String): Set<LocalDate> {
        val normalized = normalizeCode(countryCode)
        if (normalized.isEmpty() || normalized !in SUPPORTED_COUNTRY_CODES) return emptySet()
        val key = year to normalized
        val override = remoteOverrides[key]
        if (override != null && override.isNotEmpty()) {
            return override
        }
        return cache.computeIfAbsent(key) { (y, code) ->
            computeHolidays(y, code)
        }
    }

    /**
     * Registers optional fetched official ICS dates for [countryCode]/[year] (falls back to offline if empty).
     */
    fun registerRemoteHolidayDates(countryCode: String, year: Int, dates: Set<LocalDate>) {
        val normalized = normalizeCode(countryCode)
        if (normalized.isEmpty() || normalized !in SUPPORTED_COUNTRY_CODES) return
        val filtered = dates.filter { it.year == year }.toSet()
        if (filtered.isNotEmpty()) {
            remoteOverrides[year to normalized] = filtered
        }
    }

    fun clearRemoteHolidayOverrides() {
        remoteOverrides.clear()
    }

    /**
     * Lightweight offline parser for Google Calendar public holiday ICS feeds (`DTSTART;VALUE=DATE:YYYYMMDD`).
     */
    fun parseIcsHolidayDates(icsContent: String): Set<LocalDate> {
        val result = LinkedHashSet<LocalDate>()
        for (rawLine in icsContent.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("DTSTART;VALUE=DATE:")) continue
            val digits = line.substringAfter("DTSTART;VALUE=DATE:").take(8)
            if (digits.length != 8 || !digits.all { it.isDigit() }) continue
            runCatching {
                LocalDate.of(
                    digits.substring(0, 4).toInt(),
                    digits.substring(4, 6).toInt(),
                    digits.substring(6, 8).toInt(),
                )
            }.getOrNull()?.let { result.add(it) }
        }
        return result
    }

    /**
     * Anonymous Gregorian algorithm (Meeus/Jones/Butcher Computus) for Easter Sunday.
     */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(year, month, day)
    }

    private fun normalizeCode(countryCode: String): String =
        countryCode.trim().uppercase(Locale.ROOT)

    private fun computeHolidays(year: Int, code: String): Set<LocalDate> = when (code) {
        "DZ" -> dzHolidays(year)
        "MA" -> maHolidays(year)
        "TN" -> tnHolidays(year)
        "US" -> usHolidays(year)
        "FR" -> frHolidays(year)
        "GB" -> gbHolidays(year)
        "DE" -> deHolidays(year)
        "CA" -> caHolidays(year)
        "ES" -> esHolidays(year)
        "IT" -> itHolidays(year)
        "NL" -> nlHolidays(year)
        "BE" -> beHolidays(year)
        "CH" -> chHolidays(year)
        "AU" -> auHolidays(year)
        "JP" -> jpHolidays(year)
        else -> emptySet()
    }

    private fun dzHolidays(year: Int): Set<LocalDate> {
        val fixed = setOf(
            LocalDate.of(year, Month.JANUARY, 1), // New Year's Day
            LocalDate.of(year, Month.JANUARY, 12), // Yennayer (Amazigh New Year)
            LocalDate.of(year, Month.MAY, 1), // Labour Day
            LocalDate.of(year, Month.JULY, 5), // Independence Day
            LocalDate.of(year, Month.NOVEMBER, 1), // Revolution Day
        )
        val islamic = islamicHolidaysInGregorianYear(
            year = year,
            hijriMonthDayPairs = listOf(
                1 to 1, // Islamic New Year (1 Muharram)
                1 to 10, // Ashura (10 Muharram)
                3 to 12, // Mawlid (12 Rabi' al-Awwal)
                10 to 1, 10 to 2, 10 to 3, // Eid al-Fitr (3 days)
                12 to 10, 12 to 11, 12 to 12, // Eid al-Adha (3 days)
            ),
        )
        return fixed + islamic
    }

    private fun maHolidays(year: Int): Set<LocalDate> {
        val fixed = setOf(
            LocalDate.of(year, Month.JANUARY, 1), // New Year's Day
            LocalDate.of(year, Month.JANUARY, 11), // Proclamation of Independence
            LocalDate.of(year, Month.JANUARY, 14), // Amazigh New Year (Yennayer)
            LocalDate.of(year, Month.MAY, 1), // Labour Day
            LocalDate.of(year, Month.JULY, 30), // Throne Day
            LocalDate.of(year, Month.AUGUST, 14), // Oued Ed-Dahab Day
            LocalDate.of(year, Month.AUGUST, 20), // Revolution of the King and the People
            LocalDate.of(year, Month.AUGUST, 21), // Youth Day
            LocalDate.of(year, Month.NOVEMBER, 6), // Green March
            LocalDate.of(year, Month.NOVEMBER, 18), // Independence Day
        )
        val islamic = islamicHolidaysInGregorianYear(
            year = year,
            hijriMonthDayPairs = listOf(
                1 to 1, // Islamic New Year
                3 to 12, 3 to 13, // Mawlid (2 days)
                10 to 1, 10 to 2, // Eid al-Fitr (2 days)
                12 to 10, 12 to 11, // Eid al-Adha (2 days)
            ),
        )
        return fixed + islamic
    }

    private fun tnHolidays(year: Int): Set<LocalDate> {
        val fixed = setOf(
            LocalDate.of(year, Month.JANUARY, 1), // New Year's Day
            LocalDate.of(year, Month.MARCH, 20), // Independence Day
            LocalDate.of(year, Month.APRIL, 9), // Martyrs' Day
            LocalDate.of(year, Month.MAY, 1), // Labour Day
            LocalDate.of(year, Month.JULY, 25), // Republic Day
            LocalDate.of(year, Month.AUGUST, 13), // Women's Day
            LocalDate.of(year, Month.OCTOBER, 15), // Evacuation Day
            LocalDate.of(year, Month.DECEMBER, 17), // Revolution Day
        )
        val islamic = islamicHolidaysInGregorianYear(
            year = year,
            hijriMonthDayPairs = listOf(
                1 to 1, // Islamic New Year
                3 to 12, // Mawlid
                10 to 1, 10 to 2, 10 to 3, // Eid al-Fitr (3 days)
                12 to 10, 12 to 11, // Eid al-Adha (2 days)
            ),
        )
        return fixed + islamic
    }

    private fun islamicHolidaysInGregorianYear(
        year: Int,
        hijriMonthDayPairs: List<Pair<Int, Int>>,
    ): Set<LocalDate> {
        val result = LinkedHashSet<LocalDate>()
        val chronology = HijrahChronology.INSTANCE
        val startHijriYear = runCatching {
            chronology.date(LocalDate.of(year, Month.JANUARY, 1)).get(ChronoField.YEAR_OF_ERA)
        }.getOrNull() ?: return emptySet()
        val endHijriYear = runCatching {
            chronology.date(LocalDate.of(year, Month.DECEMBER, 31)).get(ChronoField.YEAR_OF_ERA)
        }.getOrNull() ?: startHijriYear

        for (hYear in startHijriYear..endHijriYear) {
            for ((hMonth, hDay) in hijriMonthDayPairs) {
                runCatching {
                    val hijriDate = chronology.date(hYear, hMonth, hDay)
                    val gregorianDate = LocalDate.from(hijriDate)
                    if (gregorianDate.year == year) {
                        result.add(gregorianDate)
                    }
                }
            }
        }
        return result
    }

    private fun usHolidays(year: Int): Set<LocalDate> {
        val set = LinkedHashSet<LocalDate>()
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JANUARY, 1))
        if (LocalDate.of(year + 1, Month.JANUARY, 1).dayOfWeek == DayOfWeek.SATURDAY) {
            set.add(LocalDate.of(year, Month.DECEMBER, 31))
        }
        set.add(nthDayOfWeekInMonth(year, Month.JANUARY, DayOfWeek.MONDAY, 3))
        set.add(nthDayOfWeekInMonth(year, Month.FEBRUARY, DayOfWeek.MONDAY, 3))
        set.add(lastDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY))
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JUNE, 19))
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JULY, 4))
        set.add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1))
        set.add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2))
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.NOVEMBER, 11))
        set.add(nthDayOfWeekInMonth(year, Month.NOVEMBER, DayOfWeek.THURSDAY, 4))
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.DECEMBER, 25))
        return set
    }

    private fun addUsFixedWithObserved(target: MutableSet<LocalDate>, year: Int, date: LocalDate) {
        target.add(date)
        val observed = when (date.dayOfWeek) {
            DayOfWeek.SATURDAY -> date.minusDays(1)
            DayOfWeek.SUNDAY -> date.plusDays(1)
            else -> null
        }
        if (observed != null && observed.year == year) {
            target.add(observed)
        }
    }

    private fun frHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            easter.plusDays(1),
            LocalDate.of(year, Month.MAY, 1),
            LocalDate.of(year, Month.MAY, 8),
            easter.plusDays(39),
            easter.plusDays(50),
            LocalDate.of(year, Month.JULY, 14),
            LocalDate.of(year, Month.AUGUST, 15),
            LocalDate.of(year, Month.NOVEMBER, 1),
            LocalDate.of(year, Month.NOVEMBER, 11),
            LocalDate.of(year, Month.DECEMBER, 25),
        )
    }

    private fun gbHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val set = LinkedHashSet<LocalDate>()
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 1))
        set.add(easter.minusDays(2))
        set.add(easter.plusDays(1))
        set.add(nthDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY, 1))
        set.add(lastDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY))
        set.add(lastDayOfWeekInMonth(year, Month.AUGUST, DayOfWeek.MONDAY))
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun deHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            easter.minusDays(2),
            easter.plusDays(1),
            LocalDate.of(year, Month.MAY, 1),
            easter.plusDays(39),
            easter.plusDays(50),
            LocalDate.of(year, Month.OCTOBER, 3),
            LocalDate.of(year, Month.DECEMBER, 25),
            LocalDate.of(year, Month.DECEMBER, 26),
        )
    }

    private fun caHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val set = LinkedHashSet<LocalDate>()
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 1))
        set.add(easter.minusDays(2))
        val may24 = LocalDate.of(year, Month.MAY, 24)
        set.add(may24.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JULY, 1))
        set.add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1))
        set.add(LocalDate.of(year, Month.SEPTEMBER, 30))
        set.add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2))
        set.add(LocalDate.of(year, Month.NOVEMBER, 11))
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun esHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            LocalDate.of(year, Month.JANUARY, 6),
            easter.minusDays(2),
            LocalDate.of(year, Month.MAY, 1),
            LocalDate.of(year, Month.AUGUST, 15),
            LocalDate.of(year, Month.OCTOBER, 12),
            LocalDate.of(year, Month.NOVEMBER, 1),
            LocalDate.of(year, Month.DECEMBER, 6),
            LocalDate.of(year, Month.DECEMBER, 8),
            LocalDate.of(year, Month.DECEMBER, 25),
        )
    }

    private fun itHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            LocalDate.of(year, Month.JANUARY, 6),
            easter.plusDays(1),
            LocalDate.of(year, Month.APRIL, 25),
            LocalDate.of(year, Month.MAY, 1),
            LocalDate.of(year, Month.JUNE, 2),
            LocalDate.of(year, Month.AUGUST, 15),
            LocalDate.of(year, Month.NOVEMBER, 1),
            LocalDate.of(year, Month.DECEMBER, 8),
            LocalDate.of(year, Month.DECEMBER, 25),
            LocalDate.of(year, Month.DECEMBER, 26),
        )
    }

    private fun nlHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val kingsDay = LocalDate.of(year, Month.APRIL, 27).let {
            if (it.dayOfWeek == DayOfWeek.SUNDAY) it.minusDays(1) else it
        }
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            easter.minusDays(2),
            easter,
            easter.plusDays(1),
            kingsDay,
            LocalDate.of(year, Month.MAY, 5),
            easter.plusDays(39),
            easter.plusDays(49),
            easter.plusDays(50),
            LocalDate.of(year, Month.DECEMBER, 25),
            LocalDate.of(year, Month.DECEMBER, 26),
        )
    }

    private fun beHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            easter.plusDays(1),
            LocalDate.of(year, Month.MAY, 1),
            easter.plusDays(39),
            easter.plusDays(50),
            LocalDate.of(year, Month.JULY, 21),
            LocalDate.of(year, Month.AUGUST, 15),
            LocalDate.of(year, Month.NOVEMBER, 1),
            LocalDate.of(year, Month.NOVEMBER, 11),
            LocalDate.of(year, Month.DECEMBER, 25),
        )
    }

    private fun chHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            easter.minusDays(2),
            easter.plusDays(1),
            easter.plusDays(39),
            easter.plusDays(50),
            LocalDate.of(year, Month.AUGUST, 1),
            LocalDate.of(year, Month.DECEMBER, 25),
            LocalDate.of(year, Month.DECEMBER, 26),
        )
    }

    private fun auHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val set = LinkedHashSet<LocalDate>()
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 1))
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 26))
        set.add(easter.minusDays(2))
        set.add(easter.plusDays(1))
        set.add(LocalDate.of(year, Month.APRIL, 25))
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun jpHolidays(year: Int): Set<LocalDate> {
        val base = LinkedHashSet<LocalDate>().apply {
            add(LocalDate.of(year, Month.JANUARY, 1))
            add(nthDayOfWeekInMonth(year, Month.JANUARY, DayOfWeek.MONDAY, 2))
            add(LocalDate.of(year, Month.FEBRUARY, 11))
            add(LocalDate.of(year, Month.FEBRUARY, 23))
            add(LocalDate.of(year, Month.MARCH, japanVernalEquinoxDay(year)))
            add(LocalDate.of(year, Month.APRIL, 29))
            add(LocalDate.of(year, Month.MAY, 3))
            add(LocalDate.of(year, Month.MAY, 4))
            add(LocalDate.of(year, Month.MAY, 5))
            add(nthDayOfWeekInMonth(year, Month.JULY, DayOfWeek.MONDAY, 3))
            add(LocalDate.of(year, Month.AUGUST, 11))
            add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 3))
            add(LocalDate.of(year, Month.SEPTEMBER, japanAutumnalEquinoxDay(year)))
            add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2))
            add(LocalDate.of(year, Month.NOVEMBER, 3))
            add(LocalDate.of(year, Month.NOVEMBER, 23))
        }

        val result = LinkedHashSet(base)
        for (holiday in base) {
            if (holiday.dayOfWeek == DayOfWeek.SUNDAY) {
                var sub = holiday.plusDays(1)
                while (sub in result) {
                    sub = sub.plusDays(1)
                }
                if (sub.year == year) {
                    result.add(sub)
                }
            }
        }
        return result
    }

    private fun japanVernalEquinoxDay(year: Int): Int {
        val delta = year - 1980
        return (floor(20.8431 + 0.242194 * delta) - floor(delta / 4.0)).toInt().coerceIn(19, 22)
    }

    private fun japanAutumnalEquinoxDay(year: Int): Int {
        val delta = year - 1980
        return (floor(23.2488 + 0.242194 * delta) - floor(delta / 4.0)).toInt().coerceIn(21, 24)
    }

    private fun addMondaySubstituteIfWeekend(target: MutableSet<LocalDate>, date: LocalDate) {
        target.add(date)
        when (date.dayOfWeek) {
            DayOfWeek.SATURDAY -> target.add(date.plusDays(2))
            DayOfWeek.SUNDAY -> target.add(date.plusDays(1))
            else -> Unit
        }
    }

    private fun addChristmasAndBoxingWithSubstitutes(target: MutableSet<LocalDate>, year: Int) {
        val christmas = LocalDate.of(year, Month.DECEMBER, 25)
        val boxing = LocalDate.of(year, Month.DECEMBER, 26)
        target.add(christmas)
        target.add(boxing)
        when (christmas.dayOfWeek) {
            DayOfWeek.FRIDAY -> target.add(LocalDate.of(year, Month.DECEMBER, 28))
            DayOfWeek.SATURDAY -> {
                target.add(LocalDate.of(year, Month.DECEMBER, 27))
                target.add(LocalDate.of(year, Month.DECEMBER, 28))
            }
            DayOfWeek.SUNDAY -> {
                target.add(LocalDate.of(year, Month.DECEMBER, 27))
            }
            else -> Unit
        }
    }

    private fun nthDayOfWeekInMonth(
        year: Int,
        month: Month,
        dayOfWeek: DayOfWeek,
        ordinal: Int,
    ): LocalDate = LocalDate.of(year, month, 1)
        .with(TemporalAdjusters.dayOfWeekInMonth(ordinal, dayOfWeek))

    private fun lastDayOfWeekInMonth(
        year: Int,
        month: Month,
        dayOfWeek: DayOfWeek,
    ): LocalDate = LocalDate.of(year, month, 1)
        .with(TemporalAdjusters.lastInMonth(dayOfWeek))
}
