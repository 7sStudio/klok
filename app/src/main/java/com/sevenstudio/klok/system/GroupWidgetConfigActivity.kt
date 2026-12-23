package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.common.GroupMark
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.Page
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.theme.CadenceTheme
import com.sevenstudio.klok.ui.theme.Klok
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Asks which group a [GroupWidget] shows, before or after it is placed, or which one the tile switches. */
class GroupWidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private val isForTile: Boolean get() = intent?.action == TileService.ACTION_QS_TILE_PREFERENCES
    private val isToPin: Boolean get() = intent?.action == ACTION_PIN

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Until a group is chosen, going back takes the widget away again.
        setResult(RESULT_CANCELED)
        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId) ?: appWidgetId
        if (isForTile) {
            val tile = intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java)
            if (tile?.className != KlokTileService::class.java.name) return openKlok()
        } else if (!isToPin && appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return finish()
        }

        val container = (application as CadenceApplication).container
        lifecycleScope.launch {
            val groups = container.repository.getAllGroupsWithAlarms().filterNot { it.group.isStandalone }
            val isNew = !isForTile && WidgetGroupPrefs.getGroupId(this@GroupWidgetConfigActivity, appWidgetId) == null
            // Nothing to choose from: no need to ask.
            if (isNew && groups.size == 1) return@launch choose(groups.single().group.id)
            val settings = container.repository.observeAppSettings().first()
            setContent {
                CadenceTheme(themeMode = settings.themeMode) {
                    GroupWidgetConfigScreen(
                        groups = groups,
                        use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(this@GroupWidgetConfigActivity),
                        zoneId = container.timeProvider.zoneId(),
                        onSelectGroup = ::choose,
                        onOpenKlok = ::openKlok,
                        onCancel = ::finish,
                    )
                }
            }
        }
    }

    private fun openKlok() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        finish()
    }

    private fun choose(groupId: Long) {
        if (isToPin) {
            lifecycleScope.launch {
                AddToPhone.groupWidget(this@GroupWidgetConfigActivity, groupId)
                finish()
            }
            return
        }
        if (isForTile) {
            KlokTileService.choose(this, groupId)
        } else {
            WidgetGroupPrefs.setGroupId(this, appWidgetId, groupId)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        }
        (application as CadenceApplication).container.widgetAndTileUpdater.notifyStateChanged()
        finish()
    }

    companion object {
        /** Choose first, then place the widget. */
        const val ACTION_PIN = "com.sevenstudio.klok.action.PIN_GROUP_WIDGET"
    }
}

@Composable
private fun GroupWidgetConfigScreen(
    groups: List<GroupWithAlarms>,
    use24Hour: Boolean,
    zoneId: java.time.ZoneId,
    onSelectGroup: (Long) -> Unit,
    onOpenKlok: () -> Unit,
    onCancel: () -> Unit,
) {
    Page(title = if (groups.isEmpty()) "No groups yet" else "Which group?", onBack = onCancel) {
        if (groups.isEmpty()) {
            Text("Make a group in Klok first.", style = Klok.type.body)
            KlokButton("Open Klok", onOpenKlok, kind = ButtonKind.SUN)
        }
        Column {
            for (item in groups) {
                val next = item.nextTriggerEpochMillis?.takeIf { item.group.isEnabled }
                SettingRow(
                    title = item.group.name,
                    detail = when {
                        !item.group.isEnabled -> "Off"
                        next == null -> "No alarm ahead"
                        else -> "Next at ${TimeFormatting.formatTime(java.time.Instant.ofEpochMilli(next).atZone(zoneId).toLocalTime(), use24Hour)}"
                    },
                    onClick = { onSelectGroup(item.group.id) },
                ) { GroupMark(item.group.icon, item.group.customEmoji, item.group.color, enabled = item.group.isEnabled) }
            }
        }
    }
}
