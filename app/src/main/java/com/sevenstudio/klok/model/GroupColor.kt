package com.sevenstudio.klok.model

enum class GroupColor(
    val displayName: String,
    val seedColorArgb: Long,
) {
    INDIGO("Soft Periwinkle", 0xFF5B6CA8),
    OCEAN("Mist Sky", 0xFF5588A8),
    TEAL("Seafoam Mist", 0xFF4F8F89),
    SAGE("Eucalyptus Sage", 0xFF5D8F6B),
    PLUM("Soft Lavender", 0xFF8A6B9E),
    CORAL("Dusty Rose", 0xFFAD7485),
    AMBER("Warm Sand", 0xFF9E8759),
    TERRACOTTA("Mauve Clay", 0xFF9C7B72),
    ;

    companion object {
        fun fromNameOrDefault(name: String?): GroupColor =
            entries.firstOrNull { it.name == name } ?: INDIGO
    }
}
