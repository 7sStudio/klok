package com.sevenstudio.klok.ui.theme

import android.app.Activity
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import com.sevenstudio.klok.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether the active Klok theme is dark (for [GroupAccentPalette]). */
val LocalCadenceDarkTheme = staticCompositionLocalOf { false }

/** Text and system widgets still read Material's locals, so they are given Klok's values. */
private fun KlokColors.asColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = sun, onPrimary = onSun, primaryContainer = sun, onPrimaryContainer = onSun,
        secondary = dim, onSecondary = ground, secondaryContainer = raised, onSecondaryContainer = ink,
        tertiary = sun, onTertiary = onSun, tertiaryContainer = raised, onTertiaryContainer = ink,
        error = alert, onError = onAlert, errorContainer = alert, onErrorContainer = onAlert,
        background = ground, onBackground = ink, surface = ground, onSurface = ink,
        surfaceVariant = raised, onSurfaceVariant = dim,
        surfaceContainerLowest = ground, surfaceContainerLow = raised, surfaceContainer = raised,
        surfaceContainerHigh = raised, surfaceContainerHighest = raised,
        outline = dim, outlineVariant = line,
    )
}

private val KlokTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = FigureFamily),
        displayMedium = displayMedium.copy(fontFamily = FigureFamily),
        displaySmall = displaySmall.copy(fontFamily = FigureFamily),
        headlineLarge = headlineLarge.copy(fontFamily = FigureFamily),
        headlineMedium = headlineMedium.copy(fontFamily = FigureFamily),
        headlineSmall = headlineSmall.copy(fontFamily = FigureFamily),
        titleLarge = titleLarge.copy(fontFamily = FigureFamily),
        titleMedium = titleMedium.copy(fontFamily = FigureFamily),
        titleSmall = titleSmall.copy(fontFamily = FigureFamily),
        bodyLarge = KlokType.body,
        bodyMedium = KlokType.note,
        bodySmall = KlokType.note,
        labelLarge = KlokType.label,
        labelMedium = KlokType.note,
        labelSmall = KlokType.note,
    )
}

/**
 * @param useDynamicColor kept for stored settings; Klok no longer borrows its colours from the
 * wallpaper.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CadenceTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    useDynamicColor: Boolean = false,
    forceDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when {
        forceDark -> true
        themeMode == ThemeMode.DARK -> true
        themeMode == ThemeMode.LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (dark) NightColors else MorningColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, colors) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.setBackgroundDrawable(colors.ground.toArgb().toDrawable())
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            onDispose {}
        }
    }

    val fonts = LocalFontFamilyResolver.current
    LaunchedEffect(fonts) {
        // The first word in each weight of the variable font takes up to forty milliseconds. Better it is
        // written here, where nobody waits for it, than on the page when something turns bold.
        withContext(Dispatchers.Default) {
            for (family in listOf(FigureFamily, TextFamily)) for (weight in 400..700 step 100) runCatching {
                val pen = Paint().apply { typeface = fonts.resolve(family, FontWeight(weight)).value as Typeface }
                val word = "All alarms off 0123456789"
                pen.getRunCharacterAdvance(word.toCharArray(), 0, word.length, 0, word.length, false, word.length, null, 0)
            }
        }
    }

    MaterialTheme(colorScheme = colors.asColorScheme(), typography = KlokTypography) {
        CompositionLocalProvider(
            LocalKlokColors provides colors,
            LocalCadenceDarkTheme provides dark,
            LocalContentColor provides colors.ink,
            LocalTextStyle provides KlokType.body,
            content = content,
        )
    }
}
