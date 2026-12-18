package com.sevenstudio.klok.system

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWidgetAndTileUpdaterTest {

    @Test
    fun notifyStateChanged_whenUnlocked_refreshesTileAndWidgets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        var widgetCalls = 0

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { tileCalls += 1 },
            updateWidgets = { widgetCalls += 1 },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(1, tileCalls)
        assertEquals(1, widgetCalls)
    }

    @Test
    fun notifyStateChanged_whenDirectBootLocked_skipsTileAndWidgetRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        var widgetCalls = 0

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { false },
            requestTileRefresh = { tileCalls += 1 },
            updateWidgets = { widgetCalls += 1 },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(0, tileCalls)
        assertEquals(0, widgetCalls)
    }

    @Test
    fun notifyStateChanged_catchesTileAndWidgetExceptionsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var widgetCalls = 0

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { error("Tile service unavailable") },
            updateWidgets = {
                widgetCalls += 1
                throw IllegalStateException("Direct Boot locked")
            },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(1, widgetCalls)
    }
}
