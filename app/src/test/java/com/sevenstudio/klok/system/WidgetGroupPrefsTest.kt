package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class WidgetGroupPrefsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        WidgetGroupPrefs.clearAll(context)
    }

    @Test
    fun setGetAndRemoveWidgetGroupId() {
        assertNull(WidgetGroupPrefs.getGroupId(context, 42))

        WidgetGroupPrefs.setGroupId(context, 42, 7L)
        WidgetGroupPrefs.setGroupId(context, 43, 9L)

        assertEquals(7L, WidgetGroupPrefs.getGroupId(context, 42))
        assertEquals(9L, WidgetGroupPrefs.getGroupId(context, 43))
        assertEquals(mapOf(42 to 7L, 43 to 9L), WidgetGroupPrefs.getAllMappings(context))

        WidgetGroupPrefs.setGroupId(context, 42, 11L)
        assertEquals(11L, WidgetGroupPrefs.getGroupId(context, 42))

        WidgetGroupPrefs.removeWidget(context, 42)
        assertNull(WidgetGroupPrefs.getGroupId(context, 42))
        assertEquals(9L, WidgetGroupPrefs.getGroupId(context, 43))
    }

    @Test
    fun invalidWidgetIdOrGroupIdAreIgnored() {
        WidgetGroupPrefs.setGroupId(context, AppWidgetManager.INVALID_APPWIDGET_ID, 5L)
        WidgetGroupPrefs.setGroupId(context, 100, 0L)
        WidgetGroupPrefs.setGroupId(context, 101, -3L)

        assertNull(WidgetGroupPrefs.getGroupId(context, AppWidgetManager.INVALID_APPWIDGET_ID))
        assertNull(WidgetGroupPrefs.getGroupId(context, 100))
        assertNull(WidgetGroupPrefs.getGroupId(context, 101))
    }

    @Test
    fun removeWidgets_cleansUpBatchOfDeletedWidgetIds() {
        WidgetGroupPrefs.setGroupId(context, 201, 10L)
        WidgetGroupPrefs.setGroupId(context, 202, 20L)
        WidgetGroupPrefs.setGroupId(context, 203, 30L)

        WidgetGroupPrefs.removeWidgets(context, intArrayOf(201, 203))
        assertNull(WidgetGroupPrefs.getGroupId(context, 201))
        assertEquals(20L, WidgetGroupPrefs.getGroupId(context, 202))
        assertNull(WidgetGroupPrefs.getGroupId(context, 203))
    }
}
