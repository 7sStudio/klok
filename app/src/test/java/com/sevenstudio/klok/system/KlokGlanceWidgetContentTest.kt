package com.sevenstudio.klok.system

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KlokGlanceWidgetContentTest {

    @Test
    fun widgetContent_armedWithSkipGroup_showsNextAlarmToggleAndSkipRest() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        provideComposable {
            GlanceTheme {
                KlokWidgetContent(
                    snapshot = WidgetSnapshot(
                        isLocked = false,
                        nextAlarmLine = "7:23 AM \u00B7 in 6h 42m",
                        nextTriggerEpochMillis = 123_456L,
                        primaryGroup = WidgetGroupSummary(
                            groupId = 1L,
                            name = "Work",
                            isEnabled = true,
                        ),
                        skipGroup = WidgetSkipSummary(
                            groupId = 1L,
                            remainingCount = 3,
                        ),
                    ),
                )
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("7:23 AM \u00B7 in 6h 42m")).assertExists()
        onNode(hasText("Work")).assertExists()
        onNode(hasText("Turn off")).assertExists()
        onNode(hasText("Skip rest")).assertExists()
    }

    @Test
    fun widgetContent_allOff_showsTurnOnAndHidesSkipRest() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        provideComposable {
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

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("No upcoming alarms")).assertExists()
        onNode(hasText("Weekday")).assertExists()
        onNode(hasText("Turn on")).assertExists()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }

    @Test
    fun widgetContent_emptyOrLocked_hidesActionButtons() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(250.dp, 110.dp))
        provideComposable {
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

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("Unlock to view alarms")).assertExists()
        onNode(hasText("Turn off")).assertDoesNotExist()
        onNode(hasText("Turn on")).assertDoesNotExist()
        onNode(hasText("Skip rest")).assertDoesNotExist()
    }
}
