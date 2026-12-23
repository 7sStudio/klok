package com.sevenstudio.klok.system

import android.app.WallpaperColors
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
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.glance.text.EmittableText
import androidx.glance.unit.ColorProvider
import androidx.glance.unit.FixedColorProvider
import com.sevenstudio.klok.ui.theme.MorningColors
import com.sevenstudio.klok.ui.theme.NightColors
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], shadows = [ShadowWallpaperColorsManager::class])
class KlokGroupWidgetTest {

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

    private fun sampleGroupSnapshot(
        enabled: Boolean = true,
        remainingToday: Int = 3,
    ): GroupWidgetSnapshot = GroupWidgetSnapshot(
        isLocked = false,
        groupId = 5L,
        groupName = "Morning",
        isEnabled = enabled,
        alarmCount = 3,
        nextAlarmTimeText = if (enabled) "7:00 AM" else null,
        countdownText = if (enabled) "in 6h 30m" else null,
        nextAlarmLine = if (enabled) "7:00 AM \u00B7 in 6h 30m" else "Off \u00B7 3 alarms",
        remainingTodayCount = if (enabled) remainingToday else 0,
        alarms = listOf(
            GroupWidgetAlarmRow(1L, "6:45 AM", "Wake", isEnabled = enabled, isSkippedToday = false),
            GroupWidgetAlarmRow(2L, "7:00 AM", "Coffee", isEnabled = enabled, isSkippedToday = false),
            GroupWidgetAlarmRow(3L, "7:30 AM", "", isEnabled = false, isSkippedToday = false),
        ),
    )

    private class CapturedTheme {
        var onSurface: ColorProvider? = null
        var primary: ColorProvider? = null
    }

    private fun GlanceAppWidgetUnitTest.provideGroupWidget(
        size: DpSize,
        snapshot: GroupWidgetSnapshot = sampleGroupSnapshot(),
        transparent: Boolean = false,
    ): CapturedTheme {
        val captured = CapturedTheme()
        val hint = if (transparent) readWallpaperDarkTextHint(context) else null
        setAppWidgetSize(size)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    captured.onSurface = GlanceTheme.colors.onSurface
                    captured.primary = GlanceTheme.colors.primary
                    KlokGroupWidgetContent(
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

    @Test
    fun compactGroupCard_showsNameNextTimeAndBigToggleOnly() = runGlanceAppWidgetUnitTest {
        provideGroupWidget(size = KlokGroupWidgetSizes.COMPACT, transparent = false)

        onNode(hasText("Morning")).assertExists()
        onNode(hasText("7:00 AM")).assertExists()
        onNode(hasText("ON")).assertExists()
        onNode(hasText("Skip rest")).assertDoesNotExist()
        onNode(hasText("6:45 AM")).assertDoesNotExist()
    }

    @Test
    fun wideGroupCard_showsCountNextAlarmToggleAndSkipRest() = runGlanceAppWidgetUnitTest {
        provideGroupWidget(size = KlokGroupWidgetSizes.WIDE, transparent = false)

        onNode(hasText("Morning")).assertExists()
        onNode(hasText("3 alarms")).assertExists()
        onNode(hasText("7:00 AM \u00B7 in 6h 30m")).assertExists()
        onNode(hasText("ON")).assertExists()
        onNode(hasText("Skip rest")).assertExists()
        onNode(hasText("6:45 AM")).assertDoesNotExist()
    }

    @Test
    fun tallGroupCard_showsUpcomingAlarmListAndActions() = runGlanceAppWidgetUnitTest {
        provideGroupWidget(size = KlokGroupWidgetSizes.TALL, transparent = false)

        onNode(hasTextEqualTo("Morning")).assertExists()
        onNode(hasTextEqualTo("ON")).assertExists()
        onNode(hasTextEqualTo("Skip rest")).assertExists()
        onNode(hasTextEqualTo("6:45 AM")).assertExists()
        onNode(hasTextEqualTo("Wake")).assertExists()
        onNode(hasTextEqualTo("7:00 AM")).assertExists()
        onNode(hasTextEqualTo("7:30 AM")).assertExists()
    }

    @Test
    fun disabledGroupCard_showsOffToggleAndHidesSkipRest() = runGlanceAppWidgetUnitTest {
        provideGroupWidget(
            size = KlokGroupWidgetSizes.WIDE,
            snapshot = sampleGroupSnapshot(enabled = false),
            transparent = false,
        )

        onNode(hasText("Morning")).assertExists()
        onNode(hasText("Off \u00B7 3 alarms")).assertExists()
        onNode(hasText("OFF")).assertExists()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun transparentGroupWidget_paintsNoBackgroundAndAdaptsToLightWallpaper() =
        runGlanceAppWidgetUnitTest {
            setWallpaper(lightEnoughForDarkText = true)
            provideGroupWidget(size = KlokGroupWidgetSizes.TALL, transparent = true)

            onNode(hasBackground()).assertDoesNotExist()
            onNode(hasTextWithColor("Morning") { FixedColorProvider(WALLPAPER_INK) }).assertExists()
            val expectedAccent = MorningColors.ink
            onNode(hasTextWithColor("ON") { FixedColorProvider(expectedAccent) }).assertExists()
            onNode(hasTextWithColor("Skip rest") { FixedColorProvider(expectedAccent) }).assertExists()
        }

    @Test
    fun transparentGroupWidget_adaptsToDarkWallpaperAndNullFallback() = runGlanceAppWidgetUnitTest {
        setWallpaper(lightEnoughForDarkText = false)
        provideGroupWidget(size = KlokGroupWidgetSizes.WIDE, transparent = true)

        onNode(hasBackground()).assertDoesNotExist()
        onNode(hasTextWithColor("Morning") { FixedColorProvider(Color.White) }).assertExists()
        val expectedAccent = NightColors.sun
        onNode(hasTextWithColor("ON") { FixedColorProvider(expectedAccent) }).assertExists()
    }

    @Test
    fun transparentGroupWidget_nullWallpaperFallsBackToGlanceTheme() = runGlanceAppWidgetUnitTest {
        val theme = provideGroupWidget(size = KlokGroupWidgetSizes.COMPACT, transparent = true)

        onNode(hasBackground()).assertDoesNotExist()
        onNode(hasTextWithColor("7:00 AM") { theme.onSurface }).assertExists()
        onNode(hasTextWithColor("ON") { theme.primary }).assertExists()
    }

    @Test
    fun groupReceiversExposeExpectedWidgetClasses() {
        assertTrue(KlokGroupWidgetReceiver().glanceAppWidget is KlokGroupWidget)
        assertTrue(KlokGroupTransparentWidgetReceiver().glanceAppWidget is KlokGroupTransparentWidget)
    }
}
