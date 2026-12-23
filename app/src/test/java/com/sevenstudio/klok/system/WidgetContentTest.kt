package com.sevenstudio.klok.system

import android.app.Application
import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.GroupWithAlarms
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class WidgetContentTest {
    private lateinit var context: Context
    private lateinit var week: WidgetState

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        week = sampleWidgetState(context).copy(use24Hour = true)
    }

    private fun show(widget: KlokWidget, state: WidgetState, width: Int, height: Int, check: GlanceAppWidgetUnitTest.() -> Unit) =
        runGlanceAppWidgetUnitTest {
            setContext(context)
            setAppWidgetSize(DpSize(width.dp, height.dp))
            provideComposable { widget.Content(state, appWidgetId = 1) }
            awaitIdle()
            check()
        }

    private fun GlanceAppWidgetUnitTest.sees(vararg texts: String) = texts.forEach { onNode(hasTextEqualTo(it)).assertExists() }

    @Test
    fun nextAlarm_saysWhenAndWhat_atEverySize() {
        for ((width, height) in listOf(150 to 70, 360 to 70, 170 to 200, 360 to 190)) {
            show(NextAlarmWidget(), week, width, height) {
                sees("Rings tomorrow")
                onNode(hasContentDescription("Rings tomorrow at 07:05, Workday")).assertExists()
            }
        }
        show(NextAlarmWidget(), week, 360, 190) { sees("Workday", "Skip tomorrow") }
        show(NextAlarmWidget(), week, 170, 200) { sees("Skip") }
    }

    @Test
    fun nextAlarm_offersUndo_whileSomethingIsSkipped() {
        val until = week.next!!.at + 3_600_000L
        val groups = week.groups.map { if (it.group.id == 1L) it.copy(group = it.group.copy(skippedUntilEpochMillis = until)) else it }
        val skipped = week.copy(groups = groups, lastSkip = Skip("Workday", week.next!!.at, until, groupId = 1L))
        show(NextAlarmWidget(), skipped, 360, 190) {
            sees("Skipped tomorrow", "Undo")
            onNode(hasTextEqualTo("Skip tomorrow")).assertDoesNotExist()
        }
    }

    @Test
    fun nextAlarm_withoutAlarms_helpsToMakeOne() {
        show(NextAlarmWidget(), week.copy(groups = emptyList()), 360, 190) { sees("No alarms", "New alarm") }
        val off = week.copy(groups = week.groups.map { it.copy(group = it.group.copy(isEnabled = false)) })
        show(NextAlarmWidget(), off, 360, 190) { sees("All alarms off") }
    }

    @Test
    fun beforeFirstUnlock_noWidgetPretendsThereAreNoAlarms() {
        for (create in WidgetRefresh.kinds.map { it.second }) {
            show(create(), WidgetState(isLocked = true), 360, 190) {
                onNode(hasText("No alarm")).assertDoesNotExist()
            }
        }
    }

    @Test
    fun group_isATimetable_withItsSwitch() {
        show(GroupWidget(), week, 360, 190) {
            sees("Workday", "Rings tomorrow", "7", "05", "15", "30", "8", "00")
            onNode(hasContentDescription("Workday, on. Turn off")).assertExists()
            onNode(hasContentDescription("07:05, rings next. Turn off")).assertExists()
        }
    }

    @Test
    fun group_breaksACrowdedHourIntoLines() {
        val alarms = listOf(0, 5, 10, 15, 20).map { AlarmItem(id = it + 1L, groupId = 1L, hour = 7, minute = it) } +
            AlarmItem(id = 99L, groupId = 1L, hour = 8, minute = 0)
        val lines = GroupWidget.lines(alarms.shuffled(), room = 3)
        assertEquals(listOf(3, 2, 1), lines.map { it.alarms.size })
        assertEquals(listOf(true, false, true), lines.map { it.first })
    }

    @Test
    fun allAlarms_showsGroupsAndSingleAlarms_eachWithASwitch() {
        val single = GroupWithAlarms(
            week.groups.first().group.copy(id = 9L, name = "Quick alarms", isStandalone = true),
            listOf(AlarmItem(id = 900L, groupId = 9L, hour = 13, minute = 0, label = "Lunch")),
        )
        show(AllAlarmsWidget(), week.copy(groups = week.groups + single), 360, 400) {
            sees("Rings tomorrow, 07:05", "Workday", "Early gym", "Easy weekend", "13:00", "Lunch, tomorrow")
            onNode(hasContentDescription("Easy weekend, off. Turn on")).assertExists()
            onNode(hasContentDescription("13:00, on. Turn off")).assertExists()
            onNode(hasTextEqualTo("Quick alarms")).assertDoesNotExist()
        }
    }

    @Test
    fun nap_offersMinutes_thenCancel() {
        show(NapWidget(), week, 360, 90) { sees("20", "45", "90") }
        val nap = GroupWithAlarms(
            week.groups.first().group.copy(id = 9L, isStandalone = true),
            listOf(AlarmItem(id = 900L, groupId = 9L, hour = 22, minute = 55, label = Naps.LABEL)),
        )
        show(NapWidget(), week.copy(groups = week.groups + nap, napId = 900L), 360, 180) { sees("Rings at 22:55", "Cancel") }
    }
}
