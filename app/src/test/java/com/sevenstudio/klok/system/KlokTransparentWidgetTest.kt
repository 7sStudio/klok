package com.sevenstudio.klok.system

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.GlanceNodeMatcher
import androidx.glance.testing.unit.MappedNode
import androidx.glance.testing.unit.hasText
import androidx.glance.text.EmittableText
import androidx.glance.unit.ColorProvider
import androidx.glance.unit.FixedColorProvider
import com.sevenstudio.klok.ui.theme.MorningColors
import com.sevenstudio.klok.ui.theme.NightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWallpaperManager

/**
 * Robolectric's ShadowWallpaperManager lacks getWallpaperColors/addOnColorsChangedListener.
 * This shadow makes published wallpaper hints and service failures deterministic in JVM tests.
 */
@Implements(WallpaperManager::class)
class ShadowWallpaperColorsManager : ShadowWallpaperManager() {
    companion object {
        var colors: WallpaperColors? = null
        var failure: RuntimeException? = null

        fun reset() {
            colors = null
            failure = null
        }
    }

    @Implementation
    protected fun getWallpaperColors(which: Int): WallpaperColors? {
        failure?.let { throw it }
        return colors
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], shadows = [ShadowWallpaperColorsManager::class])
class KlokTransparentWidgetTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        ShadowWallpaperColorsManager.reset()
    }

    private fun setWallpaper(lightEnoughForDarkText: Boolean) {
        ShadowWallpaperColorsManager.colors = WallpaperColors(
            AndroidColor.valueOf(
                if (lightEnoughForDarkText) AndroidColor.WHITE else AndroidColor.BLACK,
            ),
            null,
            null,
            if (lightEnoughForDarkText) WallpaperColors.HINT_SUPPORTS_DARK_TEXT else 0,
        )
    }

    private fun sampleSnapshot(armed: Boolean = true): WidgetSnapshot = if (armed) {
        WidgetSnapshot(
            isLocked = false,
            nextAlarmLine = "7:23 AM \u00B7 in 6h 42m",
            nextTriggerEpochMillis = 123_456L,
            primaryGroup = WidgetGroupSummary(1L, "Work", isEnabled = true),
            skipGroup = WidgetSkipSummary(1L, remainingCount = 2),
            nextTimeText = "7:23 AM",
            countdownText = "in 6h 42m",
        )
    } else {
        WidgetSnapshot(
            isLocked = false,
            nextAlarmLine = "No upcoming alarms",
            nextTriggerEpochMillis = null,
            primaryGroup = WidgetGroupSummary(1L, "Work", isEnabled = false),
            skipGroup = null,
        )
    }

    private class CapturedThemeColors {
        var onSurface: ColorProvider? = null
        var primary: ColorProvider? = null
        var onPrimaryContainer: ColorProvider? = null
    }

    private fun GlanceAppWidgetUnitTest.provideWidget(
        size: DpSize = KlokWidgetSizes.LARGE,
        snapshot: WidgetSnapshot = sampleSnapshot(),
        transparent: Boolean = true,
    ): CapturedThemeColors {
        val captured = CapturedThemeColors()
        val hint = if (transparent) readWallpaperDarkTextHint(context) else null
        setAppWidgetSize(size)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    captured.onSurface = GlanceTheme.colors.onSurface
                    captured.primary = GlanceTheme.colors.primary
                    captured.onPrimaryContainer = GlanceTheme.colors.onPrimaryContainer
                    KlokWidgetContent(
                        snapshot = snapshot,
                        transparent = transparent,
                        wallpaperPrefersDarkText = hint,
                    )
                }
            }
        }
        return captured
    }

    private fun hasBackground() =
        GlanceNodeMatcher<MappedNode>("node with a background modifier") { node ->
            node.value.emittable.modifier.foldIn(false) { found, element ->
                found || element.toString().contains("BackgroundModifier")
            }
        }

    private fun hasTextWithColor(text: String, expected: () -> ColorProvider?) =
        GlanceNodeMatcher<MappedNode>("text '$text' colored by expected provider") { node ->
            val emittable = node.value.emittable
            emittable is EmittableText &&
                emittable.text == text &&
                emittable.style?.color == expected()
        }

    private fun hasTextColor(expected: () -> ColorProvider?) =
        GlanceNodeMatcher<MappedNode>("text colored by expected provider") { node ->
            val emittable = node.value.emittable
            emittable is EmittableText && emittable.style?.color == expected()
        }

    @Test
    fun transparentWidget_paintsNoBackgroundAcrossAllResponsiveSizes() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = true)
        provideWidget(size = KlokWidgetSizes.COMPACT, transparent = true)
        onNode(hasBackground()).assertDoesNotExist()
        onNode(hasText("7:23 AM")).assertExists()
    }

    @Test
    fun transparentWidget_largeAndMedium_paintNoBackgroundWhileCardKeepsBackground() =
        runGlanceAppWidgetUnitTest {
            setWallpaper(lightEnoughForDarkText = false)
            provideWidget(size = KlokWidgetSizes.LARGE, transparent = true)
            onNode(hasBackground()).assertDoesNotExist()
            onNode(hasText("Skip rest")).assertExists()
        }

    @Test
    fun standardCardWidget_keepsCardBackground() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = true)
        provideWidget(size = KlokWidgetSizes.LARGE, transparent = false)
        onAllNodes(hasBackground()).assertCountEquals(4)
    }

    @Test
    fun lightWallpaper_usesDarkInkAndInkAccent() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = true)
        assertEquals(true, readWallpaperDarkTextHint(context))

        provideWidget(size = KlokWidgetSizes.LARGE, transparent = true)

        onNode(hasTextWithColor("7:23 AM \u00B7 in 6h 42m") { FixedColorProvider(WALLPAPER_INK) })
            .assertExists()
        val expectedAccent = MorningColors.ink
        onNode(hasTextWithColor("Klok") { FixedColorProvider(expectedAccent) }).assertExists()
        onNode(hasTextWithColor("Turn off") { FixedColorProvider(expectedAccent) }).assertExists()
        onNode(hasTextWithColor("Skip rest") { FixedColorProvider(expectedAccent) }).assertExists()
    }

    @Test
    fun darkWallpaper_usesWhiteInkAndSunAccent() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = false)
        assertEquals(false, readWallpaperDarkTextHint(context))

        provideWidget(size = KlokWidgetSizes.LARGE, transparent = true)

        onNode(hasTextWithColor("7:23 AM \u00B7 in 6h 42m") { FixedColorProvider(Color.White) })
            .assertExists()
        val expectedAccent = NightColors.sun
        onNode(hasTextWithColor("Klok") { FixedColorProvider(expectedAccent) }).assertExists()
        onNode(hasTextWithColor("Turn off") { FixedColorProvider(expectedAccent) }).assertExists()
        onNode(hasTextWithColor("Skip rest") { FixedColorProvider(expectedAccent) }).assertExists()
    }

    @Test
    fun nullWallpaperColors_fallsBackToGlanceThemeColors() = runGlanceAppWidgetUnitTest {
        assertNull(readWallpaperDarkTextHint(context))

        val theme = provideWidget(size = KlokWidgetSizes.LARGE, transparent = true)

        onNode(hasTextWithColor("7:23 AM \u00B7 in 6h 42m") { theme.onSurface }).assertExists()
        onNode(hasTextWithColor("Klok") { theme.primary }).assertExists()
    }

    @Test
    fun brokenWallpaperService_fallsBackCleanlyWithoutCrashing() = runGlanceAppWidgetUnitTest {
        ShadowWallpaperColorsManager.failure = RuntimeException("wallpaper service unavailable")
        assertNull(readWallpaperDarkTextHint(context))

        val theme = provideWidget(size = KlokWidgetSizes.MEDIUM, transparent = true)

        onNode(hasTextWithColor("7:23 AM \u00B7 in 6h 42m") { theme.onSurface }).assertExists()
        onNode(hasTextWithColor("Klok") { theme.primary }).assertExists()
    }

    @Test
    fun standardCardWidget_ignoresWallpaperDarkTextHint() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = true)

        val theme = provideWidget(
            size = KlokWidgetSizes.LARGE,
            snapshot = sampleSnapshot(armed = true),
            transparent = false,
        )

        onNode(hasTextColor { theme.onPrimaryContainer }).assertExists()
        onNode(hasTextColor { FixedColorProvider(WALLPAPER_INK) }).assertDoesNotExist()
    }

    @Test
    fun transparentReceiver_exposesKlokTransparentWidget() {
        assertTrue(KlokTransparentWidgetReceiver().glanceAppWidget is KlokTransparentWidget)
    }
}
