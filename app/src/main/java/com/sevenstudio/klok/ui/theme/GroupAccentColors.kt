package com.sevenstudio.klok.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.sevenstudio.klok.model.GroupColor

/**
 * Line colours, like those of a transit map: each group's hours are printed in its [accent].
 * Accents reach at least 4.5:1 on the page in both themes.
 */
@Immutable
data class GroupAccentPalette(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
    val cardTint: Color,
    val badgeBackground: Color,
)

fun GroupColor.toAccentPalette(darkTheme: Boolean): GroupAccentPalette {
    return if (darkTheme) {
        when (this) {
            GroupColor.INDIGO -> GroupAccentPalette(
                accent = Color(0xFF9FB2FF),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF3C4971),
                onContainer = Color(0xFFD9E0FF),
                cardTint = Color(0xFF232F4E),
                badgeBackground = Color(0xFF475581),
            )
            GroupColor.OCEAN -> GroupAccentPalette(
                accent = Color(0xFF7CC9F5),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF324F6E),
                onContainer = Color(0xFFCBE9FB),
                cardTint = Color(0xFF1F314D),
                badgeBackground = Color(0xFF3A5D7D),
            )
            GroupColor.TEAL -> GroupAccentPalette(
                accent = Color(0xFF68D8C8),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF2C5462),
                onContainer = Color(0xFFC3EFE9),
                cardTint = Color(0xFF1D3248),
                badgeBackground = Color(0xFF33626D),
            )
            GroupColor.SAGE -> GroupAccentPalette(
                accent = Color(0xFF9BDA8C),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF3B5451),
                onContainer = Color(0xFFD7F0D1),
                cardTint = Color(0xFF223342),
                badgeBackground = Color(0xFF456358),
            )
            GroupColor.PLUM -> GroupAccentPalette(
                accent = Color(0xFFD5A9F6),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF4B466F),
                onContainer = Color(0xFFEEDDFB),
                cardTint = Color(0xFF282E4D),
                badgeBackground = Color(0xFF5A517E),
            )
            GroupColor.CORAL -> GroupAccentPalette(
                accent = Color(0xFFFFA0B4),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF57445C),
                onContainer = Color(0xFFFFD9E1),
                cardTint = Color(0xFF2C2D46),
                badgeBackground = Color(0xFF694E66),
            )
            GroupColor.AMBER -> GroupAccentPalette(
                accent = Color(0xFFF3D070),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF535149),
                onContainer = Color(0xFFFAECC6),
                cardTint = Color(0xFF2B323F),
                badgeBackground = Color(0xFF655F4D),
            )
            GroupColor.TERRACOTTA -> GroupAccentPalette(
                accent = Color(0xFFF3A97F),
                onAccent = Color(0xFF17213A),
                container = Color(0xFF53464D),
                onContainer = Color(0xFFFADDCC),
                cardTint = Color(0xFF2B2E41),
                badgeBackground = Color(0xFF655153),
            )
        }
    } else {
        when (this) {
            GroupColor.INDIGO -> GroupAccentPalette(
                accent = Color(0xFF34489F),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFBFCADF),
                onContainer = Color(0xFF222F67),
                cardTint = Color(0xFFCCD6E5),
                badgeBackground = Color(0xFFAEBAD7),
            )
            GroupColor.OCEAN -> GroupAccentPalette(
                accent = Color(0xFF13588A),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFB9CCDB),
                onContainer = Color(0xFF0C395A),
                cardTint = Color(0xFFC9D8E3),
                badgeBackground = Color(0xFFA4BED1),
            )
            GroupColor.TEAL -> GroupAccentPalette(
                accent = Color(0xFF075E55),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFB6CED2),
                onContainer = Color(0xFF053D37),
                cardTint = Color(0xFFC8D8DE),
                badgeBackground = Color(0xFFA1C0C2),
            )
            GroupColor.SAGE -> GroupAccentPalette(
                accent = Color(0xFF2B6126),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFBDCEC9),
                onContainer = Color(0xFF1C3F19),
                cardTint = Color(0xFFCBD9D9),
                badgeBackground = Color(0xFFABC1B5),
            )
            GroupColor.PLUM -> GroupAccentPalette(
                accent = Color(0xFF6D3399),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFC9C6DE),
                onContainer = Color(0xFF472163),
                cardTint = Color(0xFFD2D4E5),
                badgeBackground = Color(0xFFBEB4D5),
            )
            GroupColor.CORAL -> GroupAccentPalette(
                accent = Color(0xFFA12543),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFD2C3CE),
                onContainer = Color(0xFF69182C),
                cardTint = Color(0xFFD7D3DC),
                badgeBackground = Color(0xFFCCB0BD),
            )
            GroupColor.AMBER -> GroupAccentPalette(
                accent = Color(0xFF6F4D00),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFC9CAC2),
                onContainer = Color(0xFF483200),
                cardTint = Color(0xFFD2D7D5),
                badgeBackground = Color(0xFFBEBBAB),
            )
            GroupColor.TERRACOTTA -> GroupAccentPalette(
                accent = Color(0xFF8A3B12),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFCEC7C6),
                onContainer = Color(0xFF5A260C),
                cardTint = Color(0xFFD5D5D7),
                badgeBackground = Color(0xFFC6B6B0),
            )
        }
    }
}
