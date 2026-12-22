package com.sevenstudio.klok.system

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class KlokAllGroupsWidgetTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun allGroupsWidget_rendersRowsWithStatusAndIndividualToggles() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokAllGroupsWidgetSizes.LARGE)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokAllGroupsWidgetContent(
                        snapshot = AllGroupsWidgetSnapshot(
                            isLocked = false,
                            groups = listOf(
                                AllGroupsWidgetRow(
                                    groupId = 1L,
                                    name = "Morning",
                                    isEnabled = true,
                                    alarmCount = 4,
                                    statusLine = "7:00 AM \u00B7 in 6h 30m",
                                ),
                                AllGroupsWidgetRow(
                                    groupId = 2L,
                                    name = "Weekend",
                                    isEnabled = false,
                                    alarmCount = 2,
                                    statusLine = "Off \u00B7 2 alarms",
                                ),
                            ),
                            activeGroupCount = 1,
                        ),
                    )
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("1 active")).assertExists()
        onNode(hasText("Morning")).assertExists()
        onNode(hasText("7:00 AM \u00B7 in 6h 30m")).assertExists()
        onNode(hasText("ON")).assertExists()
        onNode(hasText("Weekend")).assertExists()
        onNode(hasText("Off \u00B7 2 alarms")).assertExists()
        onNode(hasText("OFF")).assertExists()
    }

    @Test
    fun allGroupsWidget_emptyState_showsNoGroupsYetPrompt() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokAllGroupsWidgetSizes.MEDIUM)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokAllGroupsWidgetContent(
                        snapshot = AllGroupsWidgetSnapshot(
                            isLocked = false,
                            groups = emptyList(),
                            activeGroupCount = 0,
                        ),
                    )
                }
            }
        }

        onNode(hasTextEqualTo("Klok")).assertExists()
        onAllNodes(hasTextEqualTo("No groups yet")).assertCountEquals(2)
        onNode(hasTextEqualTo("Tap to open Klok")).assertExists()
    }

    @Test
    fun allGroupsWidget_lockedState_showsUnlockPrompt() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(KlokAllGroupsWidgetSizes.COMPACT)
        provideComposable {
            CompositionLocalProvider(LocalContext provides context) {
                GlanceTheme {
                    KlokAllGroupsWidgetContent(
                        snapshot = AllGroupsWidgetSnapshot(
                            isLocked = true,
                            groups = emptyList(),
                            activeGroupCount = 0,
                        ),
                    )
                }
            }
        }

        onNode(hasText("Klok")).assertExists()
        onNode(hasText("Locked")).assertExists()
        onNode(hasText("Unlock to view alarms")).assertExists()
    }

    @Test
    fun allGroupsReceiver_exposesKlokAllGroupsWidget() {
        assertTrue(KlokAllGroupsWidgetReceiver().glanceAppWidget is KlokAllGroupsWidget)
    }
}
