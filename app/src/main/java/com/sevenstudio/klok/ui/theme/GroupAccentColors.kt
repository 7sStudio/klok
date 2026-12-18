package com.sevenstudio.klok.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.sevenstudio.klok.model.GroupColor

/**
 * Serene Material 3 tonal pastel color tokens derived from each [GroupColor] for light and dark themes.
 * All pairs satisfy WCAG AA+ contrast without warning-orange or error-red tones.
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
                accent = Color(0xFFB8C4FF),
                onAccent = Color(0xFF17255B),
                container = Color(0xFF2D3A6D),
                onContainer = Color(0xFFE2E7FF),
                cardTint = Color(0xFF191D2B),
                badgeBackground = Color(0xFF36457E),
            )
            GroupColor.OCEAN -> GroupAccentPalette(
                accent = Color(0xFFA6D4F2),
                onAccent = Color(0xFF092C40),
                container = Color(0xFF21455C),
                onContainer = Color(0xFFD9EEFC),
                cardTint = Color(0xFF162028),
                badgeBackground = Color(0xFF2B536E),
            )
            GroupColor.TEAL -> GroupAccentPalette(
                accent = Color(0xFF9DD9D2),
                onAccent = Color(0xFF062E2A),
                container = Color(0xFF1F4B47),
                onContainer = Color(0xFFD5F0ED),
                cardTint = Color(0xFF152221),
                badgeBackground = Color(0xFF285B56),
            )
            GroupColor.SAGE -> GroupAccentPalette(
                accent = Color(0xFFAAD8B7),
                onAccent = Color(0xFF0F311A),
                container = Color(0xFF264A32),
                onContainer = Color(0xFFDCF2E1),
                cardTint = Color(0xFF16211A),
                badgeBackground = Color(0xFF305B3E),
            )
            GroupColor.PLUM -> GroupAccentPalette(
                accent = Color(0xFFD7BDE8),
                onAccent = Color(0xFF321B42),
                container = Color(0xFF473357),
                onContainer = Color(0xFFF0E1FA),
                cardTint = Color(0xFF1F1A26),
                badgeBackground = Color(0xFF57406B),
            )
            GroupColor.CORAL -> GroupAccentPalette(
                accent = Color(0xFFEAB7C6),
                onAccent = Color(0xFF401926),
                container = Color(0xFF59313F),
                onContainer = Color(0xFFFCE2EA),
                cardTint = Color(0xFF241A1E),
                badgeBackground = Color(0xFF6B3D4D),
            )
            GroupColor.AMBER -> GroupAccentPalette(
                accent = Color(0xFFDFCC9F),
                onAccent = Color(0xFF33270C),
                container = Color(0xFF4F4122),
                onContainer = Color(0xFFF5EAD2),
                cardTint = Color(0xFF211E17),
                badgeBackground = Color(0xFF61502B),
            )
            GroupColor.TERRACOTTA -> GroupAccentPalette(
                accent = Color(0xFFDEC1B8),
                onAccent = Color(0xFF39231D),
                container = Color(0xFF533B34),
                onContainer = Color(0xFFF3E4DF),
                cardTint = Color(0xFF211B19),
                badgeBackground = Color(0xFF644941),
            )
        }
    } else {
        when (this) {
            GroupColor.INDIGO -> GroupAccentPalette(
                accent = Color(0xFF4E5E99),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFE1E6FF),
                onContainer = Color(0xFF142152),
                cardTint = Color(0xFFF4F6FF),
                badgeBackground = Color(0xFFD4DCFF),
            )
            GroupColor.OCEAN -> GroupAccentPalette(
                accent = Color(0xFF3E6F8E),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFD9EEFC),
                onContainer = Color(0xFF0C2D42),
                cardTint = Color(0xFFF2F9FE),
                badgeBackground = Color(0xFFC5E4FA),
            )
            GroupColor.TEAL -> GroupAccentPalette(
                accent = Color(0xFF35746E),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFD5F0ED),
                onContainer = Color(0xFF08312D),
                cardTint = Color(0xFFF1FAF9),
                badgeBackground = Color(0xFFC0E6E2),
            )
            GroupColor.SAGE -> GroupAccentPalette(
                accent = Color(0xFF437452),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFDCF2E1),
                onContainer = Color(0xFF0F321B),
                cardTint = Color(0xFFF3FAF5),
                badgeBackground = Color(0xFFC9E8D1),
            )
            GroupColor.PLUM -> GroupAccentPalette(
                accent = Color(0xFF6E5384),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFF0E1FA),
                onContainer = Color(0xFF2B173B),
                cardTint = Color(0xFFFAF5FD),
                badgeBackground = Color(0xFFE4CEF5),
            )
            GroupColor.CORAL -> GroupAccentPalette(
                accent = Color(0xFF8A5465),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFFCE2EA),
                onContainer = Color(0xFF3B1522),
                cardTint = Color(0xFFFEF6F8),
                badgeBackground = Color(0xFFF5CEDB),
            )
            GroupColor.AMBER -> GroupAccentPalette(
                accent = Color(0xFF7B673D),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFF5EAD2),
                onContainer = Color(0xFF2E230B),
                cardTint = Color(0xFFFDFBF4),
                badgeBackground = Color(0xFFEBDCBC),
            )
            GroupColor.TERRACOTTA -> GroupAccentPalette(
                accent = Color(0xFF7D5F56),
                onAccent = Color(0xFFFFFFFF),
                container = Color(0xFFF3E4DF),
                onContainer = Color(0xFF321E18),
                cardTint = Color(0xFFFCF7F5),
                badgeBackground = Color(0xFFE8D3CC),
            )
        }
    }
}
