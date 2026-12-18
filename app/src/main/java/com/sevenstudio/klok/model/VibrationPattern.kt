package com.sevenstudio.klok.model

enum class VibrationPattern(
    val displayName: String,
    val subtitle: String,
) {
    GENTLE("Gentle", "Soft slow pulses"),
    STANDARD("Standard", "Balanced wake rhythm"),
    HEARTBEAT("Heartbeat", "Double-tap pulse"),
    STRONG("Strong", "Heavy rapid pulses"),
    ;

    companion object {
        fun fromNameOrDefault(name: String?): VibrationPattern =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}
