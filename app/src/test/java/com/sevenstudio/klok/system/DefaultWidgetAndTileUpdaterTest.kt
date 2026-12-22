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
    fun notifyStateChanged_whenUnlocked_refreshesTileAndOnlyPlacedAmongAll5Receivers() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        val placed = booleanArrayOf(true, false, true, false, true)
        val calls = IntArray(5)

        val targets = (0 until 5).map { index ->
            WidgetRefreshTarget(
                hasPlaced = { placed[index] },
                updateAll = { calls[index] += 1 },
            )
        }

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { tileCalls += 1 },
            widgetTargets = targets,
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(1, tileCalls)
        assertEquals(listOf(1, 0, 1, 0, 1), calls.toList())

        placed[0] = false
        placed[1] = true
        placed[2] = false
        placed[3] = true
        placed[4] = false

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(2, tileCalls)
        assertEquals(listOf(1, 1, 1, 1, 1), calls.toList())
    }

    @Test
    fun notifyStateChanged_whenDirectBootLocked_skipsTileAndAll5Widgets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var tileCalls = 0
        val calls = IntArray(5)

        val targets = (0 until 5).map { index ->
            WidgetRefreshTarget(
                hasPlaced = { true },
                updateAll = { calls[index] += 1 },
            )
        }

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { false },
            requestTileRefresh = { tileCalls += 1 },
            widgetTargets = targets,
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(0, tileCalls)
        assertEquals(listOf(0, 0, 0, 0, 0), calls.toList())
    }

    @Test
    fun notifyStateChanged_isolatesExceptionsAcrossTileAndAll5WidgetTargets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val calls = IntArray(5)

        val targets = (0 until 5).map { index ->
            WidgetRefreshTarget(
                hasPlaced = { true },
                updateAll = {
                    calls[index] += 1
                    if (index == 0 || index == 2) {
                        throw IllegalStateException("Simulated binder error for widget $index")
                    }
                },
            )
        }

        val updater = DefaultWidgetAndTileUpdater(
            isUnlocked = { true },
            requestTileRefresh = { error("Tile service unavailable") },
            widgetTargets = targets,
            dispatcher = dispatcher,
        )

        updater.notifyStateChanged()
        advanceUntilIdle()

        assertEquals(listOf(1, 1, 1, 1, 1), calls.toList())
    }
}
