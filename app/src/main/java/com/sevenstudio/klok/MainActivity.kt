package com.sevenstudio.klok

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.system.WidgetRefresh
import com.sevenstudio.klok.ui.CadenceApp
import com.sevenstudio.klok.ui.scene.TitleArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val openUpdateCheckTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch(Dispatchers.Default) { TitleArt.prepare(applicationContext) }
        val container = (application as CadenceApplication).container
        consumeIntent(intent, container)
        lifecycleScope.launch(Dispatchers.Default) {
            // Out of the way of the opening scene.
            delay(8_000L)
            WidgetRefresh.publishPreviews(applicationContext)
        }
        setContent {
            CadenceApp(
                container = container,
                openUpdateCheckTrigger = openUpdateCheckTrigger.intValue,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as CadenceApplication).container
        consumeIntent(intent, container)
    }

    private fun consumeIntent(intent: Intent?, container: AppContainer) {
        if (intent == null) return
        if (intent.getBooleanExtra(AlarmNotificationHelper.EXTRA_OPEN_UPDATE_CHECK, false)) {
            intent.removeExtra(AlarmNotificationHelper.EXTRA_OPEN_UPDATE_CHECK)
            openUpdateCheckTrigger.intValue += 1
        }

        val shortcutAction = intent.getStringExtra(EXTRA_SHORTCUT_ACTION)
        if (!shortcutAction.isNullOrBlank()) {
            intent.removeExtra(EXTRA_SHORTCUT_ACTION)
            handleShortcutAction(shortcutAction, container)
        }

        if (BuildConfig.DEBUG) {
            val previewNotes = intent.getStringExtra(EXTRA_PREVIEW_UPDATE_NOTES)
            if (!previewNotes.isNullOrBlank()) {
                val previewVersion = intent.getStringExtra(EXTRA_PREVIEW_UPDATE_VERSION)
                    ?.takeIf { it.isNotBlank() }
                    ?: BuildConfig.VERSION_NAME
                intent.removeExtra(EXTRA_PREVIEW_UPDATE_NOTES)
                intent.removeExtra(EXTRA_PREVIEW_UPDATE_VERSION)
                _pendingPreviewUpdateNotes.value = previewVersion to previewNotes
            }
        }
    }

    private fun handleShortcutAction(action: String, container: AppContainer) {
        when (action) {
            SHORTCUT_QUICK_ALARM -> {
                _pendingShortcutAction.value = SHORTCUT_QUICK_ALARM
            }
            SHORTCUT_SKIP_REST -> {
                lifecycleScope.launch(Dispatchers.IO) {
                    val groups = container.repository.getAllGroupsWithAlarms()
                    val target = groups.firstOrNull { !it.group.isStandalone && it.remainingTodayCount > 0 }
                        ?: groups.firstOrNull { it.remainingTodayCount > 0 }
                    if (target != null) {
                        container.repository.skipRemainingInGroupToday(target.group.id)
                    }
                }
            }
            SHORTCUT_TOGGLE_MORNING -> {
                lifecycleScope.launch(Dispatchers.IO) {
                    val groups = container.repository.getAllGroupsWithAlarms()
                    val nonStandalone = groups.filterNot { it.group.isStandalone }
                    val primary = nonStandalone.firstOrNull { it.group.isEnabled }
                        ?: nonStandalone.firstOrNull()
                    if (primary != null) {
                        container.repository.setGroupEnabled(primary.group.id, !primary.group.isEnabled)
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_SHORTCUT_ACTION = "com.sevenstudio.klok.extra.SHORTCUT_ACTION"
        const val SHORTCUT_QUICK_ALARM = "quick_alarm"
        const val SHORTCUT_SKIP_REST = "skip_rest"
        const val SHORTCUT_TOGGLE_MORNING = "toggle_morning"

        const val EXTRA_PREVIEW_UPDATE_NOTES = "com.sevenstudio.klok.extra.PREVIEW_UPDATE_NOTES"
        const val EXTRA_PREVIEW_UPDATE_VERSION = "com.sevenstudio.klok.extra.PREVIEW_UPDATE_VERSION"

        private val _pendingShortcutAction = MutableStateFlow<String?>(null)
        val pendingShortcutAction: StateFlow<String?> = _pendingShortcutAction.asStateFlow()

        private val _pendingPreviewUpdateNotes = MutableStateFlow<Pair<String, String>?>(null)
        val pendingPreviewUpdateNotes: StateFlow<Pair<String, String>?> =
            _pendingPreviewUpdateNotes.asStateFlow()

        fun consumeShortcutAction() {
            _pendingShortcutAction.value = null
        }

        fun consumePreviewUpdateNotes() {
            _pendingPreviewUpdateNotes.value = null
        }
    }
}
