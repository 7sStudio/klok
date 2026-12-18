package com.sevenstudio.klok.system

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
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
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.ZoneId

/**
 * Material 3 Glance Home Screen Widget for Klok.
 * Uses [GlanceTheme] dynamic pastel colors matching the device wallpaper on Android 12+.
 */
class KlokGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadWidgetSnapshot(context)
        provideContent {
            GlanceTheme {
                KlokWidgetContent(snapshot = snapshot)
            }
        }
    }

    private suspend fun loadWidgetSnapshot(context: Context): WidgetSnapshot {
        if (!isUserUnlocked(context)) {
            return SystemSurfaceStateBuilder.buildWidgetSnapshot(
                groups = emptyList(),
                nowEpochMillis = 0L,
                zoneId = ZoneId.systemDefault(),
                use24Hour = false,
                isUnlocked = false,
            )
        }

        return try {
            val container = (context.applicationContext as? CadenceApplication)?.container
                ?: return SystemSurfaceStateBuilder.buildWidgetSnapshot(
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
            SystemSurfaceStateBuilder.buildWidgetSnapshot(
                groups = groups,
                nowEpochMillis = container.timeProvider.nowEpochMillis(),
                zoneId = container.timeProvider.zoneId(),
                use24Hour = use24Hour,
                isUnlocked = true,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            SystemSurfaceStateBuilder.buildWidgetSnapshot(
                groups = emptyList(),
                nowEpochMillis = 0L,
                zoneId = ZoneId.systemDefault(),
                use24Hour = false,
                isUnlocked = false,
            )
        }
    }
}

@Composable
internal fun KlokWidgetContent(snapshot: WidgetSnapshot) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .padding(16.dp),
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>())
                .semantics {
                    contentDescription = "Open Klok. ${snapshot.nextAlarmLine}"
                },
        ) {
            Text(
                text = SystemSurfaceStateBuilder.TILE_LABEL,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = snapshot.nextAlarmLine,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }

        val primaryGroup = snapshot.primaryGroup
        if (!snapshot.isLocked && primaryGroup != null) {
            Spacer(modifier = GlanceModifier.defaultWeight())
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .background(GlanceTheme.colors.secondaryContainer)
                        .cornerRadius(16.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = primaryGroup.name,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSecondaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                val toggleBg = if (primaryGroup.isEnabled) {
                    GlanceTheme.colors.surfaceVariant
                } else {
                    GlanceTheme.colors.primaryContainer
                }
                val toggleFg = if (primaryGroup.isEnabled) {
                    GlanceTheme.colors.onSurfaceVariant
                } else {
                    GlanceTheme.colors.onPrimaryContainer
                }
                Box(
                    modifier = GlanceModifier
                        .background(toggleBg)
                        .cornerRadius(16.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clickable(
                            actionRunCallback<TogglePrimaryGroupAction>(
                                actionParametersOf(
                                    WidgetActionKeys.GROUP_ID to primaryGroup.groupId,
                                    WidgetActionKeys.TARGET_ENABLED to !primaryGroup.isEnabled,
                                ),
                            ),
                        )
                        .semantics {
                            contentDescription = "${primaryGroup.toggleLabel} ${primaryGroup.name}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = primaryGroup.toggleLabel,
                        style = TextStyle(
                            color = toggleFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }

                val skipGroup = snapshot.skipGroup
                if (skipGroup != null) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(GlanceTheme.colors.tertiaryContainer)
                            .cornerRadius(16.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .clickable(
                                actionRunCallback<SkipRemainingGroupAction>(
                                    actionParametersOf(
                                        WidgetActionKeys.GROUP_ID to skipGroup.groupId,
                                    ),
                                ),
                            )
                            .semantics {
                                contentDescription = "Skip ${skipGroup.remainingCount} remaining alarms today"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = skipGroup.buttonLabel,
                            style = TextStyle(
                                color = GlanceTheme.colors.onTertiaryContainer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

object WidgetActionKeys {
    val GROUP_ID = ActionParameters.Key<Long>("group_id")
    val TARGET_ENABLED = ActionParameters.Key<Boolean>("target_enabled")
}

/**
 * 1-tap toggle action for the widget's primary alarm group.
 */
class TogglePrimaryGroupAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        if (!isUserUnlocked(context)) return
        try {
            val container = (context.applicationContext as? CadenceApplication)?.container ?: return
            val requestedGroupId = parameters[WidgetActionKeys.GROUP_ID]
            val requestedEnabled = parameters[WidgetActionKeys.TARGET_ENABLED]

            if (requestedGroupId != null && requestedEnabled != null) {
                container.repository.setGroupEnabled(requestedGroupId, requestedEnabled)
            } else {
                val primary = SystemSurfaceStateBuilder.selectPrimaryGroup(
                    container.repository.getAllGroupsWithAlarms(),
                ) ?: return
                container.repository.setGroupEnabled(primary.group.id, !primary.group.isEnabled)
            }

            KlokGlanceWidget().update(context, glanceId)
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}

/**
 * 1-tap "Skip rest" action silencing remaining alarms for today in the active wake-window group.
 */
class SkipRemainingGroupAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        if (!isUserUnlocked(context)) return
        try {
            val container = (context.applicationContext as? CadenceApplication)?.container ?: return
            val targetGroupId = parameters[WidgetActionKeys.GROUP_ID]
                ?: SystemSurfaceStateBuilder.selectSkippableGroup(
                    container.repository.getAllGroupsWithAlarms(),
                )?.group?.id
                ?: return

            container.repository.skipRemainingInGroupToday(targetGroupId)
            KlokGlanceWidget().update(context, glanceId)
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}
