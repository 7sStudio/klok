package com.sevenstudio.klok.ui.common

/**
 * A time being typed, digit by digit: "7" is seven o'clock, "730" half past, "1830" half past six in
 * the evening. Nobody has to type a colon or a leading zero, and a digit that cannot lead to a time
 * is not accepted.
 */
data class TimeEntry(val digits: String = "", val use24Hour: Boolean) {

    /** Hour and minute as typed, or null while they are not a time (yet). */
    private val parts: Pair<Int, Int>? get() = partsOf(digits)

    val isEmpty: Boolean get() = digits.isEmpty()

    /** What to show, with dashes where minutes are still missing. */
    val clockText: String
        get() = when (digits.length) {
            0 -> "\u2013\u2013:\u2013\u2013"
            1 -> "$digits:\u2013\u2013"
            2 -> if (partsOf(digits) != null || digits == "00") "$digits:\u2013\u2013" else "${digits[0]}:${digits[1]}\u2013"
            else -> digits.dropLast(2) + ":" + digits.takeLast(2)
        }

    fun accepts(more: String): Boolean = (digits + more).let { it.length <= 4 && canBecomeTime(it) }

    fun plus(more: String): TimeEntry = if (accepts(more)) copy(digits = digits + more) else this

    fun erased(): TimeEntry = copy(digits = digits.dropLast(1))

    /** Minutes since midnight, or null if this is not a time yet. [pm] only matters with 12 hours. */
    fun minutesOfDay(pm: Boolean): Int? = parts?.let { (hour, minute) ->
        val full = if (use24Hour) hour else hour % 12 + if (pm) 12 else 0
        full * 60 + minute
    }

    private fun partsOf(text: String): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        val hour = if (text.length <= 2) text.toInt() else text.dropLast(2).toInt()
        val minute = if (text.length <= 2) 0 else text.takeLast(2).toInt()
        return (hour to minute).takeIf { hour in (if (use24Hour) 0..23 else 1..12) && minute < 60 }
    }

    private fun canBecomeTime(text: String): Boolean =
        partsOf(text) != null || (text.length < 4 && ('0'..'9').any { canBecomeTime(text + it) })
}
