package com.sevenstudio.klok.system

import android.app.Application
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class DefaultWidgetAndTileUpdaterTest {
    private var tile = 0
    private var widgets = 0

    private fun TestScope.updater(unlocked: Boolean = true, failing: Boolean = false) = DefaultWidgetAndTileUpdater(
        isUnlocked = { unlocked },
        requestTileRefresh = { tile++; if (failing) error("no tile") },
        refreshWidgets = { widgets++; if (failing) error("no launcher") },
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun aChange_refreshesTileAndWidgets() = runTest {
        updater().notifyStateChanged()
        advanceUntilIdle()
        assertEquals(1 to 1, tile to widgets)
    }

    @Test
    fun beforeFirstUnlock_nothingIsTouched() = runTest {
        updater(unlocked = false).notifyStateChanged()
        advanceUntilIdle()
        assertEquals(0 to 0, tile to widgets)
    }

    @Test
    fun aFailure_doesNotStopLaterRefreshes() = runTest {
        val updater = updater(failing = true)
        repeat(2) {
            updater.notifyStateChanged()
            advanceUntilIdle()
        }
        assertEquals(2 to 2, tile to widgets)
    }
}
