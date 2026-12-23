package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.common.GroupMark
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.Page
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.theme.CadenceTheme
import com.sevenstudio.klok.ui.theme.Klok
import kotlinx.coroutines.launch

/**
 * Material 3 Expressive configuration screen for single-group Glance widgets
 * ([KlokGroupWidget] and [KlokGroupTransparentWidget]).
 */
class GroupWidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Default to CANCELED per AppWidget configuration contract so Back aborts placement.
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val container = (application as CadenceApplication).container

        setContent {
            val settings by container.repository.observeAppSettings()
                .collectAsState(initial = AppSettings())
            val allGroups by container.repository.observeGroupsWithAlarms()
                .collectAsState(initial = emptyList())
            val selectableGroups = allGroups.filterNot { it.group.isStandalone }
            val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(this)
            val zoneId = container.timeProvider.zoneId()

            CadenceTheme(themeMode = settings.themeMode) {
                GroupWidgetConfigScreen(
                    groups = selectableGroups,
                    use24Hour = use24Hour,
                    zoneId = zoneId,
                    onSelectGroup = { groupId -> selectGroupAndFinish(groupId) },
                    onOpenKlok = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            },
                        )
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }

    private fun selectGroupAndFinish(groupId: Long) {
        WidgetGroupPrefs.setGroupId(this, appWidgetId, groupId)
        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, resultIntent)

        lifecycleScope.launch {
            runCatching {
                val manager = GlanceAppWidgetManager(this@GroupWidgetConfigActivity)
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                val info = AppWidgetManager.getInstance(this@GroupWidgetConfigActivity)
                    ?.getAppWidgetInfo(appWidgetId)
                val providerClass = info?.provider?.className
                if (providerClass == KlokGroupTransparentWidgetReceiver::class.java.name) {
                    KlokGroupTransparentWidget().update(this@GroupWidgetConfigActivity, glanceId)
                } else {
                    KlokGroupWidget().update(this@GroupWidgetConfigActivity, glanceId)
                }
            }
            runCatching {
                (application as CadenceApplication).container.widgetAndTileUpdater.notifyStateChanged()
            }
            finish()
        }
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
            Text("This widget shows one alarm group. Make one in Klok first.", style = Klok.type.body)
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
                        else -> "Next at ${SystemSurfaceStateBuilder.formatTime(next, zoneId, use24Hour)}"
                    },
                    onClick = { onSelectGroup(item.group.id) },
                ) { GroupMark(item.group.icon, item.group.customEmoji, item.group.color, enabled = item.group.isEnabled) }
            }
        }
    }
}
