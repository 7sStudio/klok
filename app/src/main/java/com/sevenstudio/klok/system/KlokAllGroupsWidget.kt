package com.sevenstudio.klok.system

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AppSettings
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal object KlokAllGroupsWidgetSizes {
    val COMPACT = DpSize(250.dp, 110.dp)
    val MEDIUM = DpSize(250.dp, 180.dp)
    val LARGE = DpSize(250.dp, 250.dp)
    val ALL = setOf(COMPACT, MEDIUM, LARGE)
}

/**
 * Resizable Material 3 Expressive All-Groups Dashboard Glance Home Screen Widget.
 * Displays a scrollable list of all alarm groups with individual 1-tap ON/OFF toggles.
 */
class KlokAllGroupsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(KlokAllGroupsWidgetSizes.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadAllGroupsWidgetSnapshot(context)
        provideContent {
            KlokGlanceTheme {
                KlokAllGroupsWidgetContent(snapshot = snapshot)
            }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent {
            KlokGlanceTheme {
                KlokAllGroupsWidgetContent(
                    snapshot = SystemSurfaceStateBuilder.previewAllGroupsWidgetSnapshot(),
                )
            }
        }
    }
}

internal suspend fun loadAllGroupsWidgetSnapshot(context: Context): AllGroupsWidgetSnapshot {
    if (!isUserUnlocked(context)) {
        return SystemSurfaceStateBuilder.buildAllGroupsWidgetSnapshot(
            groups = emptyList(),
            nowEpochMillis = 0L,
            zoneId = ZoneId.systemDefault(),
            use24Hour = false,
            isUnlocked = false,
        )
    }

    return try {
        val container = (context.applicationContext as? CadenceApplication)?.container
            ?: return SystemSurfaceStateBuilder.buildAllGroupsWidgetSnapshot(
                groups = emptyList(),
                nowEpochMillis = 0L,
                zoneId = ZoneId.systemDefault(),
                use24Hour = DateFormat.is24HourFormat(context),
                isUnlocked = true,
            )
        val groups = container.repository.getAllGroupsWithAlarms()
        val settings = runCatching { container.repository.observeAppSettings().first() }
            .getOrDefault(AppSettings())
        val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)
        SystemSurfaceStateBuilder.buildAllGroupsWidgetSnapshot(
            groups = groups,
            nowEpochMillis = container.timeProvider.nowEpochMillis(),
            zoneId = container.timeProvider.zoneId(),
            use24Hour = use24Hour,
            isUnlocked = true,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        SystemSurfaceStateBuilder.buildAllGroupsWidgetSnapshot(
            groups = emptyList(),
            nowEpochMillis = 0L,
            zoneId = ZoneId.systemDefault(),
            use24Hour = false,
            isUnlocked = false,
        )
    }
}

@Composable
internal fun KlokAllGroupsWidgetContent(snapshot: AllGroupsWidgetSnapshot) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(28.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>())
                .semantics {
                    contentDescription = "Open Klok. ${snapshot.headerStatusText}"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = SystemSurfaceStateBuilder.TILE_LABEL,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = snapshot.headerStatusText,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.height(10.dp))

        when {
            snapshot.isLocked -> {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = SystemSurfaceStateBuilder.WIDGET_LOCKED_TEXT,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
            snapshot.groups.isEmpty() -> {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>())
                        .semantics {
                            contentDescription = "No groups yet. Open Klok to create a group."
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = SystemSurfaceStateBuilder.SUBTITLE_NO_GROUPS,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                        Spacer(modifier = GlanceModifier.height(2.dp))
                        Text(
                            text = "Tap to open Klok",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            else -> {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.groups, itemId = { it.groupId }) { row ->
                        Column(modifier = GlanceModifier.fillMaxWidth()) {
                            val rowBg = if (row.isEnabled) {
                                GlanceTheme.colors.secondaryContainer
                            } else {
                                GlanceTheme.colors.surfaceVariant
                            }
                            val titleColor = if (row.isEnabled) {
                                GlanceTheme.colors.onSecondaryContainer
                            } else {
                                GlanceTheme.colors.onSurfaceVariant
                            }
                            val toggleBg = if (row.isEnabled) {
                                GlanceTheme.colors.primary
                            } else {
                                GlanceTheme.colors.widgetBackground
                            }
                            val toggleFg = if (row.isEnabled) {
                                GlanceTheme.colors.onPrimary
                            } else {
                                GlanceTheme.colors.onSurfaceVariant
                            }

                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .cornerRadius(18.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .clickable(actionStartActivity<MainActivity>()),
                                ) {
                                    Text(
                                        text = row.name,
                                        style = TextStyle(
                                            color = titleColor,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = row.statusLine,
                                        style = TextStyle(
                                            color = titleColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Normal,
                                        ),
                                        maxLines = 1,
                                    )
                                }

                                Spacer(modifier = GlanceModifier.width(8.dp))

                                Box(
                                    modifier = GlanceModifier
                                        .background(toggleBg)
                                        .cornerRadius(16.dp)
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                        .clickable(
                                            actionRunCallback<ToggleAllGroupsRowAction>(
                                                actionParametersOf(
                                                    WidgetActionKeys.GROUP_ID to row.groupId,
                                                    WidgetActionKeys.TARGET_ENABLED to !row.isEnabled,
                                                ),
                                            ),
                                        )
                                        .semantics {
                                            contentDescription = if (row.isEnabled) {
                                                "Turn off ${row.name}"
                                            } else {
                                                "Turn on ${row.name}"
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = row.toggleLabel,
                                        style = TextStyle(
                                            color = toggleFg,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                            Spacer(modifier = GlanceModifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1-tap toggle action for an individual group row inside [KlokAllGroupsWidget].
 */
class ToggleAllGroupsRowAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        if (!isUserUnlocked(context)) return
        try {
            val container = (context.applicationContext as? CadenceApplication)?.container ?: return
            val groupId = parameters[WidgetActionKeys.GROUP_ID] ?: return
            val targetEnabled = parameters[WidgetActionKeys.TARGET_ENABLED] ?: return

            container.repository.setGroupEnabled(groupId, targetEnabled)
            KlokAllGroupsWidget().update(context, glanceId)
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}
