package com.sevenstudio.klok.system

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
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
import androidx.glance.unit.ColorProvider
import com.sevenstudio.klok.CadenceApplication
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.ui.theme.MorningColors
import com.sevenstudio.klok.ui.theme.NightColors
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** M3 dark ink for transparent widget content sitting directly on a light wallpaper. */
internal val WALLPAPER_INK = Color(0xFF1C1B1F)

internal object KlokWidgetSizes {
    val COMPACT = DpSize(110.dp, 60.dp)
    val MEDIUM = DpSize(250.dp, 60.dp)
    val LARGE = DpSize(250.dp, 110.dp)
    val ALL = setOf(COMPACT, MEDIUM, LARGE)
}

/**
 * Material 3 Expressive dynamic-color Next-Alarm Home Screen Widget for Klok.
 * Displays the earliest upcoming alarm across all groups and quick alarms.
 */
class KlokGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(KlokWidgetSizes.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideKlokWidgetContent(context = context, transparent = false)
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideKlokWidgetPreview(context = context, transparent = false)
    }
}

internal suspend fun GlanceAppWidget.provideKlokWidgetContent(
    context: Context,
    transparent: Boolean,
) {
    val snapshot = loadKlokWidgetSnapshot(context)
    val wallpaperPrefersDarkText = if (transparent) readWallpaperDarkTextHint(context) else null
    provideContent {
        KlokGlanceTheme {
            KlokWidgetContent(
                snapshot = snapshot,
                transparent = transparent,
                wallpaperPrefersDarkText = wallpaperPrefersDarkText,
            )
        }
    }
}

internal suspend fun GlanceAppWidget.provideKlokWidgetPreview(
    context: Context,
    transparent: Boolean,
) {
    val wallpaperPrefersDarkText = if (transparent) readWallpaperDarkTextHint(context) else null
    provideContent {
        KlokGlanceTheme {
            KlokWidgetContent(
                snapshot = SystemSurfaceStateBuilder.previewWidgetSnapshot(),
                transparent = transparent,
                wallpaperPrefersDarkText = wallpaperPrefersDarkText,
            )
        }
    }
}

internal suspend fun loadKlokWidgetSnapshot(context: Context): WidgetSnapshot {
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
        val cachedWeather = if (settings.weatherBackdropEnabled) {
            runCatching { DirectBootAlarmStore(context).getWeatherSnapshot()?.at(container.timeProvider.nowEpochMillis()) }.getOrNull()
        } else {
            null
        }
        SystemSurfaceStateBuilder.buildWidgetSnapshot(
            groups = groups,
            nowEpochMillis = container.timeProvider.nowEpochMillis(),
            zoneId = container.timeProvider.zoneId(),
            use24Hour = use24Hour,
            isUnlocked = true,
            weatherSnapshot = cachedWeather,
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

internal data class ResolvedWidgetPalette(
    val primaryText: ColorProvider,
    val accentText: ColorProvider,
    val secondaryText: ColorProvider,
    val groupChipBg: ColorProvider?,
    val groupChipFg: ColorProvider,
    val toggleBg: ColorProvider?,
    val toggleFg: ColorProvider,
    val skipBg: ColorProvider?,
    val skipFg: ColorProvider,
)

@Composable
internal fun resolveWidgetPalette(
    isArmed: Boolean,
    isToggleEnabled: Boolean,
    transparent: Boolean,
    wallpaperPrefersDarkText: Boolean?,
): ResolvedWidgetPalette {
    val context = LocalContext.current
    if (transparent) {
        val primaryText = when (wallpaperPrefersDarkText) {
            true -> ColorProvider(WALLPAPER_INK)
            false -> ColorProvider(Color.White)
            null -> GlanceTheme.colors.onSurface
        }
        val accentText = when (wallpaperPrefersDarkText) {
            true -> ColorProvider(MorningColors.ink)
            false -> ColorProvider(NightColors.sun)
            null -> GlanceTheme.colors.primary
        }
        return ResolvedWidgetPalette(
            primaryText = primaryText,
            accentText = accentText,
            secondaryText = primaryText,
            groupChipBg = null,
            groupChipFg = primaryText,
            toggleBg = null,
            toggleFg = accentText,
            skipBg = null,
            skipFg = accentText,
        )
    }

    val primaryText = if (isArmed) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurface
    }
    val accentText = GlanceTheme.colors.primary
    val secondaryText = if (isArmed) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSurfaceVariant
    }
    val toggleBg = if (isToggleEnabled) {
        GlanceTheme.colors.secondaryContainer
    } else {
        GlanceTheme.colors.primary
    }
    val toggleFg = if (isToggleEnabled) {
        GlanceTheme.colors.onSecondaryContainer
    } else {
        GlanceTheme.colors.onPrimary
    }

    return ResolvedWidgetPalette(
        primaryText = primaryText,
        accentText = accentText,
        secondaryText = secondaryText,
        groupChipBg = GlanceTheme.colors.surfaceVariant,
        groupChipFg = GlanceTheme.colors.onSurfaceVariant,
        toggleBg = toggleBg,
        toggleFg = toggleFg,
        skipBg = GlanceTheme.colors.tertiaryContainer,
        skipFg = GlanceTheme.colors.onTertiaryContainer,
    )
}

@Composable
internal fun KlokWidgetContent(
    snapshot: WidgetSnapshot,
    transparent: Boolean = false,
    wallpaperPrefersDarkText: Boolean? = null,
) {
    val size = LocalSize.current
    val isCompact = size.width < 200.dp
    val isLarge = !isCompact && size.height >= 96.dp
    val palette = resolveWidgetPalette(
        isArmed = snapshot.isArmed,
        isToggleEnabled = snapshot.primaryGroup?.isEnabled == true,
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
        vertical = if (isLarge) 14.dp else 10.dp,
    )

    when {
        isCompact -> CompactWidgetLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
        )
        isLarge -> LargeWidgetLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
            transparent = transparent,
        )
        else -> MediumWidgetLayout(
            modifier = containerModifier,
            snapshot = snapshot,
            palette = palette,
            transparent = transparent,
        )
    }
}

@Composable
private fun CompactWidgetLayout(
    modifier: GlanceModifier,
    snapshot: WidgetSnapshot,
    palette: ResolvedWidgetPalette,
) {
    Column(
        modifier = modifier
            .clickable(actionStartActivity<MainActivity>())
            .semantics {
                contentDescription = "Open Klok. ${snapshot.nextAlarmLine}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = SystemSurfaceStateBuilder.TILE_LABEL,
            style = TextStyle(
                color = palette.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = snapshot.compactPrimaryText,
            style = TextStyle(
                color = palette.primaryText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        val countdown = snapshot.compactSecondaryText
        if (countdown != null) {
            Text(
                text = countdown,
                style = TextStyle(
                    color = palette.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MediumWidgetLayout(
    modifier: GlanceModifier,
    snapshot: WidgetSnapshot,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(actionStartActivity<MainActivity>())
                .semantics {
                    contentDescription = "Open Klok. ${snapshot.nextAlarmLine}"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = SystemSurfaceStateBuilder.TILE_LABEL,
                    style = TextStyle(
                        color = palette.accentText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                val weather = snapshot.weatherChip
                if (weather != null) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = weather,
                        style = TextStyle(
                            color = palette.secondaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = snapshot.nextAlarmLine,
                style = TextStyle(
                    color = palette.primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }

        val primaryGroup = snapshot.primaryGroup
        if (!snapshot.isLocked && primaryGroup != null) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            ToggleActionPill(
                primaryGroup = primaryGroup,
                palette = palette,
                transparent = transparent,
            )
        }
    }
}

@Composable
private fun LargeWidgetLayout(
    modifier: GlanceModifier,
    snapshot: WidgetSnapshot,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    Column(modifier = modifier) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity<MainActivity>())
                .semantics {
                    contentDescription = "Open Klok. ${snapshot.nextAlarmLine}"
                },
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = SystemSurfaceStateBuilder.TILE_LABEL,
                    style = TextStyle(
                        color = palette.accentText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                val weather = snapshot.weatherChip
                if (weather != null) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = weather,
                        style = TextStyle(
                            color = palette.secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = snapshot.nextAlarmLine,
                style = TextStyle(
                    color = palette.primaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }

        val primaryGroup = snapshot.primaryGroup
        if (!snapshot.isLocked && primaryGroup != null) {
            val badgeLabel = snapshot.nextAlarmSourceLabel ?: primaryGroup.name
            Spacer(modifier = GlanceModifier.defaultWeight())
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var chipModifier: GlanceModifier = GlanceModifier.defaultWeight()
                if (palette.groupChipBg != null) {
                    chipModifier = chipModifier
                        .background(palette.groupChipBg)
                        .cornerRadius(18.dp)
                }
                Box(
                    modifier = chipModifier
                        .padding(
                            horizontal = if (transparent) 2.dp else 10.dp,
                            vertical = 6.dp,
                        )
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = badgeLabel,
                        style = TextStyle(
                            color = palette.groupChipFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.width(8.dp))

                ToggleActionPill(
                    primaryGroup = primaryGroup,
                    palette = palette,
                    transparent = transparent,
                )

                val skipGroup = snapshot.skipGroup
                if (skipGroup != null) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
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
                                vertical = 6.dp,
                            )
                            .clickable(
                                actionRunCallback<SkipRemainingGroupAction>(
                                    actionParametersOf(
                                        WidgetActionKeys.GROUP_ID to skipGroup.groupId,
                                        WidgetActionKeys.IS_TRANSPARENT to transparent,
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
                                color = palette.skipFg,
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

@Composable
private fun ToggleActionPill(
    primaryGroup: WidgetGroupSummary,
    palette: ResolvedWidgetPalette,
    transparent: Boolean,
) {
    var pillModifier: GlanceModifier = GlanceModifier
    if (palette.toggleBg != null) {
        pillModifier = pillModifier
            .background(palette.toggleBg)
            .cornerRadius(18.dp)
    }
    Box(
        modifier = pillModifier
            .padding(
                horizontal = if (transparent) 6.dp else 12.dp,
                vertical = 6.dp,
            )
            .clickable(
                actionRunCallback<TogglePrimaryGroupAction>(
                    actionParametersOf(
                        WidgetActionKeys.GROUP_ID to primaryGroup.groupId,
                        WidgetActionKeys.TARGET_ENABLED to !primaryGroup.isEnabled,
                        WidgetActionKeys.IS_TRANSPARENT to transparent,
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
                color = palette.toggleFg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

object WidgetActionKeys {
    val GROUP_ID = ActionParameters.Key<Long>("group_id")
    val TARGET_ENABLED = ActionParameters.Key<Boolean>("target_enabled")
    val IS_TRANSPARENT = ActionParameters.Key<Boolean>("is_transparent")
}

/**
 * 1-tap toggle action for the Next-Alarm widget's primary alarm group.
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
            val isTransparent = parameters[WidgetActionKeys.IS_TRANSPARENT] == true

            if (requestedGroupId != null && requestedEnabled != null) {
                container.repository.setGroupEnabled(requestedGroupId, requestedEnabled)
            } else {
                val primary = SystemSurfaceStateBuilder.selectPrimaryGroup(
                    container.repository.getAllGroupsWithAlarms(),
                ) ?: return
                container.repository.setGroupEnabled(primary.group.id, !primary.group.isEnabled)
            }

            if (isTransparent) {
                KlokTransparentWidget().update(context, glanceId)
            } else {
                KlokGlanceWidget().update(context, glanceId)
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
            val isTransparent = parameters[WidgetActionKeys.IS_TRANSPARENT] == true
            val targetGroupId = parameters[WidgetActionKeys.GROUP_ID]
                ?: SystemSurfaceStateBuilder.selectSkippableGroup(
                    container.repository.getAllGroupsWithAlarms(),
                )?.group?.id
                ?: return

            container.repository.skipRemainingInGroupToday(targetGroupId)
            if (isTransparent) {
                KlokTransparentWidget().update(context, glanceId)
            } else {
                KlokGlanceWidget().update(context, glanceId)
            }
            container.widgetAndTileUpdater.notifyStateChanged()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Storage or binder temporarily unavailable; ignore cleanly.
        }
    }
}
