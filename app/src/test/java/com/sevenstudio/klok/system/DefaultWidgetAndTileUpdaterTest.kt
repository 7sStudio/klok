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
    fun notifyStateChanged_whenUnlocked_refreshesTileAndOnlyPlacedWidgets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        var standardCalls = 0
        var transparentCalls = 0
        var standardPlaced = true
        var transparentPlaced = false

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { tileCalls += 1 },
            hasPlacedStandardWidgets = { standardPlaced },
            updateStandardWidgets = { standardCalls += 1 },
            hasPlacedTransparentWidgets = { transparentPlaced },
            updateTransparentWidgets = { transparentCalls += 1 },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(1, tileCalls)
        assertEquals(1, standardCalls)
        assertEquals(0, transparentCalls)

        standardPlaced = false
        transparentPlaced = true
        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(2, tileCalls)
        assertEquals(1, standardCalls)
        assertEquals(1, transparentCalls)

        transparentPlaced = false
        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(3, tileCalls)
        assertEquals(1, standardCalls)
        assertEquals(1, transparentCalls)
    }

    @Test
    fun notifyStateChanged_whenDirectBootLocked_skipsTileAndWidgetRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        var standardCalls = 0
        var transparentCalls = 0

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { false },
            requestTileRefresh = { tileCalls += 1 },
            hasPlacedStandardWidgets = { true },
            updateStandardWidgets = { standardCalls += 1 },
            hasPlacedTransparentWidgets = { true },
            updateTransparentWidgets = { transparentCalls += 1 },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(0, tileCalls)
        assertEquals(0, standardCalls)
        assertEquals(0, transparentCalls)
    }

    @Test
    fun notifyStateChanged_catchesTileAndStandardFailureWithoutBlockingTransparent() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var standardCalls = 0
        var transparentCalls = 0

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { error("Tile service unavailable") },
            hasPlacedStandardWidgets = { true },
            updateStandardWidgets = {
                standardCalls += 1
                throw IllegalStateException("Standard widget binder error")
            },
            hasPlacedTransparentWidgets = { true },
            updateTransparentWidgets = { transparentCalls += 1 },
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(1, standardCalls)
        assertEquals(1, transparentCalls)
    }
}
