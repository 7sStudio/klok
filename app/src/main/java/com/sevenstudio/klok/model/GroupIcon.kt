package com.sevenstudio.klok.model

/**
 * Semantic icon identifiers rendered as Material vector icons in the UI.
 * [NONE] renders no icon (clean group name only).
 */
enum class GroupIcon(
    val displayName: String,
) {
    NONE("None"),
    ALARM("Alarm"),
    WORK("Work"),
    FITNESS("Fitness"),
    SLEEP("Sleep"),
    TRAVEL("Travel"),
    WEEKEND("Weekend"),
    STUDY("Study"),
    SUN("Sunrise"),
    ;

    @Deprecated("Render Material vector icons from GroupIcon or optional customEmoji instead.")
    val emoji: String
        get() = ""

    companion object {
        fun fromNameOrDefault(name: String?): GroupIcon = when (name) {
            null, "", "NONE" -> NONE
            "SUNRISE", "SUN" -> SUN
            "GYM", "FITNESS" -> FITNESS
            "BELL", "ALARM" -> ALARM
            "NAP", "SLEEP" -> SLEEP
            "COFFEE", "MEDICATION" -> NONE
            else -> entries.firstOrNull { it.name == name } ?: NONE
        }
    }
}
