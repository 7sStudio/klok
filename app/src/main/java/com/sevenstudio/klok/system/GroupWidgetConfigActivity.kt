package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.ui.theme.CadenceTheme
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupWidgetConfigScreen(
    groups: List<GroupWithAlarms>,
    use24Hour: Boolean,
    zoneId: java.time.ZoneId,
    onSelectGroup: (Long) -> Unit,
    onOpenKlok: () -> Unit,
    onCancel: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Choose alarm group",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "No alarm groups yet",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Create an alarm group in Klok first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(onClick = onOpenKlok) {
                        Text(text = "Open Klok")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(groups, key = { it.group.id }) { item ->
                    val nextTimeLabel = item.nextTriggerEpochMillis?.takeIf { item.group.isEnabled }
                        ?.let { SystemSurfaceStateBuilder.formatTime(it, zoneId, use24Hour) }
                        ?: if (item.group.isEnabled) "No upcoming alarms" else "Off"
                    val countLabel = SystemSurfaceStateBuilder.formatAlarmCount(item.totalAlarmCount)
                    val iconVector = groupIconVector(item.group.icon)

                    Surface(
                        onClick = { onSelectGroup(item.group.id) },
                        shape = RoundedCornerShape(24.dp),
                        color = if (item.group.isEnabled) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (iconVector != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = iconVector,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.group.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "$countLabel \u00B7 $nextTimeLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Select ${item.group.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun groupIconVector(icon: GroupIcon): ImageVector? = when (icon) {
    GroupIcon.NONE -> null
    GroupIcon.ALARM -> Icons.Rounded.Alarm
    GroupIcon.WORK -> Icons.Rounded.Work
    GroupIcon.FITNESS -> Icons.Rounded.FitnessCenter
    GroupIcon.SLEEP -> Icons.Rounded.Bedtime
    GroupIcon.TRAVEL -> Icons.Rounded.Flight
    GroupIcon.WEEKEND -> Icons.Rounded.Weekend
    GroupIcon.STUDY -> Icons.Rounded.MenuBook
    GroupIcon.SUN -> Icons.Rounded.WbSunny
}
