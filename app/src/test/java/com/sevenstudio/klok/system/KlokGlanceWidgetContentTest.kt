package com.sevenstudio.klok.system

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class KlokGlanceWidgetContentTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private fun armedSnapshot(withSkip: Boolean = true): WidgetSnapshot = WidgetSnapshot(
        isLocked = false,
        nextAlarmLine = "7:23 AM \u00B7 in 6h 42m",
        nextTriggerEpochMillis = 123_456L,
        primaryGroup = WidgetGroupSummary(
            groupId = 1L,
            name = "Work",
            isEnabled = true,
        ),
        skipGroup = if (withSkip) {
            WidgetSkipSummary(groupId = 1L, remainingCount = 3)
        } else {
            null
        },
        nextTimeText = "7:23 AM",
        countdownText = "in 6h 42m",
    )

    @Test
    fun compactLayout_armed_showsTimeAndCountdownOnly() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.COMPACT)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(snapshot = armedSnapshot())
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("7:23 AM")).assertExists()
        onNode(hasText("in 6h 42m")).assertExists()
        onNode(hasText("Work")).assertDoesNotExist()
        onNode(hasText("Turn off")).assertDoesNotExist()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun compactLayout_allOff_showsAllOffLabel() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.COMPACT)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(
                        snapshot = WidgetSnapshot(
                            isLocked = false,
                            nextAlarmLine = "No upcoming alarms",
                            nextTriggerEpochMillis = null,
                            primaryGroup = WidgetGroupSummary(2L, "Weekday", isEnabled = false),
                            skipGroup = null,
                        ),
                    )
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("All off")).assertExists()
        onNode(hasText("Turn on")).assertDoesNotExist()
    }

    @Test
    fun mediumLayout_showsNextAlarmAndToggleWithoutSkipRest() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.MEDIUM)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(snapshot = armedSnapshot(withSkip = true))
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("7:23 AM \u00B7 in 6h 42m")).assertExists()
        onNode(hasText("Turn off")).assertExists()
        onNode(hasText("Work")).assertDoesNotExist()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun largeLayout_armedWithSkipGroup_showsNextAlarmGroupToggleAndSkipRest() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.LARGE)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(snapshot = armedSnapshot(withSkip = true))
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("7:23 AM \u00B7 in 6h 42m")).assertExists()
        onNode(hasText("Work")).assertExists()
        onNode(hasText("Turn off")).assertExists()
        onNode(hasText("Skip rest")).assertExists()
    }

    @Test
    fun largeLayout_allOff_showsTurnOnAndHidesSkipRest() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.LARGE)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(
                        snapshot = WidgetSnapshot(
                            isLocked = false,
                            nextAlarmLine = "No upcoming alarms",
                            nextTriggerEpochMillis = null,
                            primaryGroup = WidgetGroupSummary(
                                groupId = 2L,
                                name = "Weekday",
                                isEnabled = false,
                            ),
                            skipGroup = null,
                        ),
                    )
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("No upcoming alarms")).assertExists()
        onNode(hasText("Weekday")).assertExists()
        onNode(hasText("Turn on")).assertExists()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun largeLayout_locked_hidesActionButtons() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokWidgetSizes.LARGE)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokWidgetContent(
                        snapshot = WidgetSnapshot(
                            isLocked = true,
                            nextAlarmLine = "Unlock to view alarms",
                            nextTriggerEpochMillis = null,
                            primaryGroup = null,
                            skipGroup = null,
                        ),
                    )
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("Unlock to view alarms")).assertExists()
        onNode(hasText("Turn off")).assertDoesNotExist()
        onNode(hasText("Turn on")).assertDoesNotExist()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun widgetReceiver_exposesKlokGlanceWidget() {
        assertTrue(KlokWidgetReceiver().glanceAppWidget is KlokGlanceWidget)
    }
}
