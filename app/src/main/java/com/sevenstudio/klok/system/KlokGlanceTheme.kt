package com.sevenstudio.klok.system

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.glance.GlanceTheme
import androidx.glance.material3.ColorProviders
import com.sevenstudio.klok.ui.theme.KlokColors
import com.sevenstudio.klok.ui.theme.MorningColors
import com.sevenstudio.klok.ui.theme.NightColors

/** Widgets wear the same two moments of the day as the app, following the phone's theme. */
@Composable
internal fun KlokGlanceTheme(content: @Composable () -> Unit) = GlanceTheme(colors = WidgetColors, content = content)

private val WidgetColors = ColorProviders(light = MorningColors.forWidgets(), dark = NightColors.forWidgets())

private fun KlokColors.forWidgets(): ColorScheme {
    // The sun is only legible as a letter colour at night; by day it stays a surface.
    val accent = if (isDark) sun else ink
    val onAccent = if (isDark) onSun else ground
    return (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent, onPrimary = onAccent,
        primaryContainer = ground, onPrimaryContainer = ink,
        secondary = dim, onSecondary = ground,
        secondaryContainer = raised, onSecondaryContainer = ink,
        tertiary = accent, onTertiary = onAccent,
        tertiaryContainer = sun, onTertiaryContainer = onSun,
        error = alert, onError = onAlert, errorContainer = alert, onErrorContainer = onAlert,
        background = ground, onBackground = ink,
        surface = ground, onSurface = ink,
        surfaceVariant = raised, onSurfaceVariant = dim,
        outline = line,
    )
}
