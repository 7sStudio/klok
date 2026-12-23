package com.sevenstudio.klok.system

import android.appwidget.AppWidgetManager
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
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

internal object KlokGroupWidgetSizes {
    val COMPACT = DpSize(110.dp, 110.dp)
    val WIDE = DpSize(250.dp, 110.dp)
    val TALL = DpSize(250.dp, 180.dp)
    val LARGE = DpSize(250.dp, 240.dp)
    val ALL = setOf(COMPACT, WIDE, TALL, LARGE)
}

/**
 * Material 3 Expressive Single-Group Configurable Glance Home Screen Widget (Card).
 * Bound to a specific alarm group via [GroupWidgetConfigActivity] and [WidgetGroupPrefs].
 */
class KlokGroupWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(KlokGroupWidgetSizes.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideKlokGroupWidgetContent(context = context, id = id, transparent = false)
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideKlokGroupWidgetPreview(context = context, transparent = false)
    }
}

internal suspend fun GlanceAppWidget.provideKlokGroupWidgetContent(
    context: Context,
    id: GlanceId,
    transparent: Boolean,
) {
    val appWidgetId = runCatching {
        GlanceAppWidgetManager(context).getAppWidgetId(id)
    }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
    val configuredGroupId = WidgetGroupPrefs.getGroupId(context, appWidgetId)
    val snapshot = loadGroupWidgetSnapshot(context = context, configuredGroupId = configuredGroupId)
    val wallpaperPrefersDarkText = if (transparent) readWallpaperDarkTextHint(context) else null
    provideContent {
        KlokGlanceTheme {
            KlokGroupWidgetContent(
                snapshot = snapshot,
                transparent = transparent,
                wallpaperPrefersDarkText = wallpaperPrefersDarkText,
            )
        }
    }
}

internal suspend fun GlanceAppWidget.provideKlokGroupWidgetPreview(
    context: Context,
    transparent: Boolean,
) {
    val wallpaperPrefersDarkText = if (transparent) readWallpaperDarkTextHint(context) else null
    provideContent {
        KlokGlanceTheme {
            KlokGroupWidgetContent(
                snapshot = SystemSurfaceStateBuilder.previewGroupWidgetSnapshot(),
                transparent = transparent,
                wallpaperPrefersDarkText = wallpaperPrefersDarkText,
            )
        }
    }
}

internal suspend fun loadGroupWidgetSnapshot(
    context: Context,
    configuredGroupId: Long?,
): GroupWidgetSnapshot {
    if (!isUserUnlocked(context)) {
        return SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
            groups = emptyList(),
            configuredGroupId = configuredGroupId,
            nowEpochMillis = 0L,
            zoneId = ZoneId.systemDefault(),
            use24Hour = false,
            isUnlocked = false,
        )
    }

    return try {
        val container = (context.applicationContext as? CadenceApplication)?.container
            ?: return SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
                groups = emptyList(),
                configuredGroupId = configuredGroupId,
                nowEpochMillis = 0L,
                zoneId = ZoneId.systemDefault(),
                use24Hour = DateFormat.is24HourFormat(context),
                isUnlocked = true,
            )
        val groups = container.repository.getAllGroupsWithAlarms()
        val settings = runCatching { container.repository.observeAppSettings().first() }
            .getOrDefault(AppSettings())
        val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)
        SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
            groups = groups,
            configuredGroupId = configuredGroupId,
            nowEpochMillis = container.timeProvider.nowEpochMillis(),
            zoneId = container.timeProvider.zoneId(),
            use24Hour = use24Hour,
            isUnlocked = true,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        SystemSurfaceStateBuilder.buildGroupWidgetSnapshot(
            groups = emptyList(),
            configuredGroupId = configuredGroupId,
            nowEpochMillis = 0L,
            zoneId = ZoneId.systemDefault(),
            use24Hour = false,
            isUnlocked = false,
        )
    }
}

@Composable
internal fun KlokGroupWidgetContent(
    snapshot: GroupWidgetSnapshot,
    transparent: Boolean = false,
    wallpaperPrefersDarkText: Boolean? = null,
) {
    val size = LocalSize.current
    val isCompact = size.width < 200.dp
    val isTall = !isCompact && size.height >= 150.dp
    val palette = resolveWidgetPalette(
        isArmed = snapshot.isArmed,
        isToggleEnabled = snapshot.isEnabled,
        transparent = transparent,
        wallpaperPrefersDarkText = wallpaperPrefersDarkText,
    )

    val cardBackground = if (snapshot.isArmed) {
        GlanceTheme.colors.primaryContainer
    } else {
        GlanceTheme.colors.widgetBackground
    }
    var containerModifier: GlanceModifier = GlanceModifier.fillMaxSize()
    if (!transparent) {
        containerModifier = containerModifier
            .appWidgetBackground()
            .background(cardBackground)
            .cornerRadius(28.dp)
    }
    containerModifier = containerModifier.padding(
        horizontal = if (isCompact) 12.dp else 16.dp,
        vertical = 12.dp,
    )

    when {
        isCompact -> CompactGroupLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
            transparent = transparent,
        )
        isTall -> TallGroupLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
            transparent = transparent,
        )
        else -> WideGroupLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
            transparent = transparent,
        )
    }
}

@Composable
private fun CompactGroupLayout(
    modifier: GlanceModifier,
    snapshot: GroupWidgetSnapshot,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    Column(modifier = modifier) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>())
                .semantics {
                    contentDescription = "Open ${snapshot.groupName}. ${snapshot.nextAlarmLine}"
                },
        ) {
            Text(
                text = snapshot.groupName,
                style = TextStyle(
                    color = palette.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = snapshot.nextAlarmTimeText ?: snapshot.nextAlarmLine,
                style = TextStyle(
                    color = palette.primaryText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }

        if (!snapshot.isLocked && snapshot.groupId != null) {
            Spacer(modifier = GlanceModifier.defaultWeight())
            BigGroupTogglePill(
                groupId = snapshot.groupId,
                groupName = snapshot.groupName,
                isEnabled = snapshot.isEnabled,
                label = snapshot.toggleLabel,
                palette = palette,
                transparent = transparent,
                fillWidth = true,
            )
        }
    }
}

@Composable
private fun WideGroupLayout(
    modifier: GlanceModifier,
    snapshot: GroupWidgetSnapshot,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    Column(modifier = modifier) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>())
                    .semantics {
                        contentDescription = "Open ${snapshot.groupName}. ${snapshot.nextAlarmLine}"
                    },
            ) {
                Text(
                    text = snapshot.groupName,
                    style = TextStyle(
                        color = palette.primaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = snapshot.countLabel,
                    style = TextStyle(
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }

            if (!snapshot.isLocked && snapshot.groupId != null) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                BigGroupTogglePill(
                    groupId = snapshot.groupId,
                    groupName = snapshot.groupName,
                    isEnabled = snapshot.isEnabled,
                    label = snapshot.toggleLabel,
                    palette = palette,
                    transparent = transparent,
                    fillWidth = false,
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = snapshot.nextAlarmLine,
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>()),
                style = TextStyle(
                    color = palette.primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )

            if (snapshot.hasSkipRest && snapshot.groupId != null) {
                Spacer(modifier = GlanceModifier.width(8.dp))
                SkipGroupActionPill(
                    groupId = snapshot.groupId,
                    remainingCount = snapshot.remainingTodayCount,
                    palette = palette,
                    transparent = transparent,
                )
            }
        }
    }
}

@Composable
private fun TallGroupLayout(
    modifier: GlanceModifier,
    snapshot: GroupWidgetSnapshot,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    Column(modifier = modifier) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>())
                    .semantics {
                        contentDescription = "Open ${snapshot.groupName}. ${snapshot.nextAlarmLine}"
                    },
            ) {
                Text(
                    text = snapshot.groupName,
                    style = TextStyle(
                        color = palette.primaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = snapshot.nextAlarmLine,
                    style = TextStyle(
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }

            if (snapshot.hasSkipRest && snapshot.groupId != null) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                SkipGroupActionPill(
                    groupId = snapshot.groupId,
                    remainingCount = snapshot.remainingTodayCount,
                    palette = palette,
                    transparent = transparent,
                )
            }

            if (!snapshot.isLocked && snapshot.groupId != null) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                BigGroupTogglePill(
                    groupId = snapshot.groupId,
                    groupName = snapshot.groupName,
                    isEnabled = snapshot.isEnabled,
                    label = snapshot.toggleLabel,
                    palette = palette,
                    transparent = transparent,
                    fillWidth = false,
                )
            }
        }

        if (!snapshot.isLocked && snapshot.alarms.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.height(10.dp))
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(snapshot.alarms, itemId = { it.alarmId }) { alarm ->
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        var rowModifier: GlanceModifier = GlanceModifier.fillMaxWidth()
                        if (!transparent && palette.groupChipBg != null) {
                            rowModifier = rowModifier
                                .background(palette.groupChipBg)
                                .cornerRadius(14.dp)
                        }
                        Row(
                            modifier = rowModifier
                                .padding(
                                    horizontal = if (transparent) 2.dp else 10.dp,
                                    vertical = 6.dp,
                                )
                                .clickable(actionStartActivity<MainActivity>()),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = alarm.timeText,
                                style = TextStyle(
                                    color = if (alarm.isEnabled) palette.primaryText else palette.secondaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                            if (alarm.label.isNotEmpty()) {
                                Spacer(modifier = GlanceModifier.width(8.dp))
                                Text(
                                    text = alarm.label,
                                    modifier = GlanceModifier.defaultWeight(),
                                    style = TextStyle(
                                        color = palette.secondaryText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    maxLines = 1,
                                )
                            } else {
                                Spacer(modifier = GlanceModifier.defaultWeight())
                            }
                            Text(
                                text = alarm.statusBadge,
                                style = TextStyle(
                                    color = if (alarm.isEnabled && !alarm.isSkippedToday) {
                                        palette.accentText
                                    } else {
                                        palette.secondaryText
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                        Spacer(modifier = GlanceModifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BigGroupTogglePill(
    groupId: Long,
    groupName: String,
    isEnabled: Boolean,
    label: String,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
    fillWidth: Boolean,
) {
    val activeBg = if (transparent) {
        null
    } else if (isEnabled) {
        GlanceTheme.colors.primary
    } else {
        GlanceTheme.colors.surfaceVariant
    }
    val activeFg = if (transparent) {
        palette.accentText
    } else if (isEnabled) {
        GlanceTheme.colors.onPrimary
    } else {
        GlanceTheme.colors.onSurfaceVariant
    }
    var pillModifier: GlanceModifier = if (fillWidth) GlanceModifier.fillMaxWidth() else GlanceModifier
    if (activeBg != null) {
        pillModifier = pillModifier
            .background(activeBg)
            .cornerRadius(20.dp)
    }
    Box(
        modifier = pillModifier
            .padding(
                horizontal = if (transparent) 8.dp else 18.dp,
                vertical = 10.dp,
            )
            .clickable(
                actionRunCallback<ToggleSpecificGroupAction>(
                    actionParametersOf(
                        WidgetActionKeys.GROUP_ID to groupId,
                        WidgetActionKeys.TARGET_ENABLED to !isEnabled,
                        WidgetActionKeys.IS_TRANSPARENT to transparent,
                    ),
                ),
            )
            .semantics {
                contentDescription = if (isEnabled) "Turn off $groupName" else "Turn on $groupName"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = activeFg,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SkipGroupActionPill(
    groupId: Long,
    remainingCount: Int,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    var skipModifier: GlanceModifier = GlanceModifier
    if (palette.skipBg != null) {
        skipModifier = skipModifier
            .background(palette.skipBg)
            .cornerRadius(18.dp)
    }
    Box(
        modifier = skipModifier
            .padding(
                horizontal = if (transparent) 6.dp else 10.dp,
                vertical = 8.dp,
            )
            .clickable(
                actionRunCallback<SkipSpecificGroupAction>(
                    actionParametersOf(
                        WidgetActionKeys.GROUP_ID to groupId,
                        WidgetActionKeys.IS_TRANSPARENT to transparent,
                    ),
                ),
            )
            .semantics {
                contentDescription = "Skip $remainingCount remaining alarms today"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Skip rest",
            style = TextStyle(
                color = palette.skipFg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

/**
 * 1-tap toggle action for a configured single-group widget.
 */
class ToggleSpecificGroupAction : ActionCallback {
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
            val isTransparent = parameters[WidgetActionKeys.IS_TRANSPARENT] == true

            container.repository.setGroupEnabled(groupId, targetEnabled)
            if (isTransparent) {
                KlokGroupTransparentWidget().update(context, glanceId)
            } else {
                KlokGroupWidget().update(context, glanceId)
            }
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}

/**
 * 1-tap "Skip rest" action for a configured single-group widget.
 */
class SkipSpecificGroupAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        if (!isUserUnlocked(context)) return
        try {
            val container = (context.applicationContext as? CadenceApplication)?.container ?: return
            val groupId = parameters[WidgetActionKeys.GROUP_ID] ?: return
            val isTransparent = parameters[WidgetActionKeys.IS_TRANSPARENT] == true

            container.repository.skipRemainingInGroupToday(groupId)
            if (isTransparent) {
                KlokGroupTransparentWidget().update(context, glanceId)
            } else {
                KlokGroupWidget().update(context, glanceId)
            }
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}
