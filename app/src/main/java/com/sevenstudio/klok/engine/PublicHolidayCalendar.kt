package com.sevenstudio.klok.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/**
 * Pure, deterministic, 100% offline public holiday calculator for major countries.
 * Supports fixed holidays, Gregorian Computus Easter-derived holidays, floating weekday
 * holidays (US/CA/GB/JP), and weekend substitute observance rules.
 */
object PublicHolidayCalendar {

    data class SupportedCountry(
        val code: String,
        val displayName: String,
    )

    val SUPPORTED_COUNTRIES: List<SupportedCountry> = listOf(
        SupportedCountry("US", "United States"),
        SupportedCountry("FR", "France"),
        SupportedCountry("GB", "United Kingdom"),
        SupportedCountry("DE", "Germany"),
        SupportedCountry("CA", "Canada"),
        SupportedCountry("ES", "Spain"),
        SupportedCountry("IT", "Italy"),
        SupportedCountry("NL", "Netherlands"),
        SupportedCountry("BE", "Belgium"),
        SupportedCountry("CH", "Switzerland"),
        SupportedCountry("AU", "Australia"),
        SupportedCountry("JP", "Japan"),
    )

    val SUPPORTED_COUNTRY_CODES: Set<String> = SUPPORTED_COUNTRIES.map { it.code }.toSet()

    private val cache = ConcurrentHashMap<Pair<Int, String>, Set<LocalDate>>()

    fun isPublicHoliday(date: LocalDate, countryCode: String): Boolean {
        val normalized = normalizeCode(countryCode)
        if (normalized.isEmpty()) return false
        return date in holidaysForYear(date.year, normalized)
    }

    fun holidaysForYear(year: Int, countryCode: String): Set<LocalDate> {
        val normalized = normalizeCode(countryCode)
        if (normalized.isEmpty() || normalized !in SUPPORTED_COUNTRY_CODES) return emptySet()
        return cache.computeIfAbsent(year to normalized) { (y, code) ->
            computeHolidays(y, code)
        }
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

    private fun usHolidays(year: Int): Set<LocalDate> {
        val set = LinkedHashSet<LocalDate>()
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JANUARY, 1))
        // If next New Year's Day falls on Saturday, federal observance is Dec 31 of this year.
        if (LocalDate.of(year + 1, Month.JANUARY, 1).dayOfWeek == DayOfWeek.SATURDAY) {
            set.add(LocalDate.of(year, Month.DECEMBER, 31))
        }
        set.add(nthDayOfWeekInMonth(year, Month.JANUARY, DayOfWeek.MONDAY, 3)) // MLK Day
        set.add(nthDayOfWeekInMonth(year, Month.FEBRUARY, DayOfWeek.MONDAY, 3)) // Presidents' Day
        set.add(lastDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY)) // Memorial Day
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JUNE, 19)) // Juneteenth
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.JULY, 4)) // Independence Day
        set.add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1)) // Labor Day
        set.add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2)) // Columbus / Indigenous Peoples' Day
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.NOVEMBER, 11)) // Veterans Day
        set.add(nthDayOfWeekInMonth(year, Month.NOVEMBER, DayOfWeek.THURSDAY, 4)) // Thanksgiving
        addUsFixedWithObserved(set, year, LocalDate.of(year, Month.DECEMBER, 25)) // Christmas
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
            LocalDate.of(year, Month.JANUARY, 1), // Jour de l'An
            easter.plusDays(1), // Lundi de Paques
            LocalDate.of(year, Month.MAY, 1), // Fete du Travail
            LocalDate.of(year, Month.MAY, 8), // Victoire 1945
            easter.plusDays(39), // Ascension
            easter.plusDays(50), // Lundi de Pentecote
            LocalDate.of(year, Month.JULY, 14), // Fete Nationale
            LocalDate.of(year, Month.AUGUST, 15), // Assomption
            LocalDate.of(year, Month.NOVEMBER, 1), // Toussaint
            LocalDate.of(year, Month.NOVEMBER, 11), // Armistice 1918
            LocalDate.of(year, Month.DECEMBER, 25), // Noel
        )
    }

    private fun gbHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val set = LinkedHashSet<LocalDate>()
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 1)) // New Year's Day
        set.add(easter.minusDays(2)) // Good Friday
        set.add(easter.plusDays(1)) // Easter Monday
        set.add(nthDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY, 1)) // Early May Bank Holiday
        set.add(lastDayOfWeekInMonth(year, Month.MAY, DayOfWeek.MONDAY)) // Spring Bank Holiday
        set.add(lastDayOfWeekInMonth(year, Month.AUGUST, DayOfWeek.MONDAY)) // Summer Bank Holiday
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun deHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1), // Neujahr
            easter.minusDays(2), // Karfreitag
            easter.plusDays(1), // Ostermontag
            LocalDate.of(year, Month.MAY, 1), // Tag der Arbeit
            easter.plusDays(39), // Christi Himmelfahrt
            easter.plusDays(50), // Pfingstmontag
            LocalDate.of(year, Month.OCTOBER, 3), // Tag der Deutschen Einheit
            LocalDate.of(year, Month.DECEMBER, 25), // 1. Weihnachtstag
            LocalDate.of(year, Month.DECEMBER, 26), // 2. Weihnachtstag
        )
    }

    private fun caHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        val set = LinkedHashSet<LocalDate>()
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 1)) // New Year's Day
        set.add(easter.minusDays(2)) // Good Friday
        // Victoria Day: last Monday strictly preceding May 25
        val may24 = LocalDate.of(year, Month.MAY, 24)
        set.add(may24.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JULY, 1)) // Canada Day
        set.add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 1)) // Labour Day
        set.add(LocalDate.of(year, Month.SEPTEMBER, 30)) // Truth and Reconciliation Day
        set.add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2)) // Thanksgiving
        set.add(LocalDate.of(year, Month.NOVEMBER, 11)) // Remembrance Day
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun esHolidays(year: Int): Set<LocalDate> {
        val easter = easterSunday(year)
        return setOf(
            LocalDate.of(year, Month.JANUARY, 1),
            LocalDate.of(year, Month.JANUARY, 6),
            easter.minusDays(2), // Viernes Santo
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
            easter.plusDays(1), // Lunedi dell'Angelo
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
            easter.minusDays(2), // Good Friday
            easter,
            easter.plusDays(1), // Easter Monday
            kingsDay,
            LocalDate.of(year, Month.MAY, 5), // Liberation Day
            easter.plusDays(39), // Ascension Day
            easter.plusDays(49), // Whit Sunday
            easter.plusDays(50), // Whit Monday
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
        addMondaySubstituteIfWeekend(set, LocalDate.of(year, Month.JANUARY, 26)) // Australia Day
        set.add(easter.minusDays(2))
        set.add(easter.plusDays(1))
        set.add(LocalDate.of(year, Month.APRIL, 25)) // Anzac Day
        addChristmasAndBoxingWithSubstitutes(set, year)
        return set
    }

    private fun jpHolidays(year: Int): Set<LocalDate> {
        val base = LinkedHashSet<LocalDate>().apply {
            add(LocalDate.of(year, Month.JANUARY, 1)) // New Year's Day
            add(nthDayOfWeekInMonth(year, Month.JANUARY, DayOfWeek.MONDAY, 2)) // Coming of Age Day
            add(LocalDate.of(year, Month.FEBRUARY, 11)) // National Foundation Day
            add(LocalDate.of(year, Month.FEBRUARY, 23)) // Emperor's Birthday
            add(LocalDate.of(year, Month.MARCH, japanVernalEquinoxDay(year))) // Vernal Equinox Day
            add(LocalDate.of(year, Month.APRIL, 29)) // Showa Day
            add(LocalDate.of(year, Month.MAY, 3)) // Constitution Memorial Day
            add(LocalDate.of(year, Month.MAY, 4)) // Greenery Day
            add(LocalDate.of(year, Month.MAY, 5)) // Children's Day
            add(nthDayOfWeekInMonth(year, Month.JULY, DayOfWeek.MONDAY, 3)) // Marine Day
            add(LocalDate.of(year, Month.AUGUST, 11)) // Mountain Day
            add(nthDayOfWeekInMonth(year, Month.SEPTEMBER, DayOfWeek.MONDAY, 3)) // Respect for the Aged Day
            add(LocalDate.of(year, Month.SEPTEMBER, japanAutumnalEquinoxDay(year))) // Autumnal Equinox Day
            add(nthDayOfWeekInMonth(year, Month.OCTOBER, DayOfWeek.MONDAY, 2)) // Sports Day
            add(LocalDate.of(year, Month.NOVEMBER, 3)) // Culture Day
            add(LocalDate.of(year, Month.NOVEMBER, 23)) // Labor Thanksgiving Day
        }

        // Furikae Kyujitsu: if a national holiday falls on Sunday, the next non-holiday weekday is observed.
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
            DayOfWeek.FRIDAY -> target.add(LocalDate.of(year, Month.DECEMBER, 28)) // Boxing Day on Sat -> Mon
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
