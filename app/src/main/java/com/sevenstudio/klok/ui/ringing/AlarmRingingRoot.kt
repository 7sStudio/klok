package com.sevenstudio.klok.ui.ringing

import android.app.AlarmManager
import android.os.UserManager
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.data.DirectBootAlarmStore
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.engine.AlarmSchedulerImpl
import com.sevenstudio.klok.engine.AlarmWakeLock
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.model.GroupIcon
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.VolumeButtonAction
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.toVectorIcon
import com.sevenstudio.klok.ui.theme.CadenceClockStyles
import com.sevenstudio.klok.ui.theme.CadenceTheme
import com.sevenstudio.klok.ui.theme.toAccentPalette
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Root Compose entrypoint for [com.sevenstudio.klok.AlarmRingingActivity].
 * Direct-Boot-safe full-screen Material 3 Expressive lockscreen experience for Klok.
 */
@Composable
fun AlarmRingingRoot(
    container: AppContainer,
    initialPayload: AlarmTriggerPayload?,
    onFinish: () -> Unit,
    isSunriseMode: Boolean = false,
    sunriseProgress: Float = 0f,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isUserUnlocked = remember(context) {
        context.getSystemService(UserManager::class.java)?.isUserUnlocked != false
    }
    val ringingState by container.ringingController.ringingState.collectAsStateWithLifecycle()
    // The mirrored settings are correct from the very first frame, and are all there is before first unlock.
    val mirroredSettings = remember(context) { DirectBootAlarmStore(context).getRingingSettings().toAppSettings() }
    val settingsFlow = remember(container, isUserUnlocked) {
        if (isUserUnlocked) container.repository.observeAppSettings() else flowOf(mirroredSettings)
    }
    val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = mirroredSettings)
    val latestWeather by container.weatherRepository.currentWeather.collectAsStateWithLifecycle()
    // Resolve the forecast for this moment: the last fetch may be from yesterday evening.
    val weatherSnapshot = remember(latestWeather) { latestWeather?.at(container.timeProvider.nowEpochMillis()) }
    LaunchedEffect(settings.weatherBackdropEnabled) {
        if (settings.weatherBackdropEnabled) runCatching { container.weatherRepository.refreshWeather() }
    }

    var sawRingingState by remember { mutableStateOf(ringingState is RingingState.Ringing) }

    LaunchedEffect(ringingState) {
        if (ringingState is RingingState.Ringing) {
            sawRingingState = true
        } else if (sawRingingState && ringingState is RingingState.Idle) {
            onFinish()
        }
    }

    val activeRinging = ringingState as? RingingState.Ringing
    val payload = activeRinging?.payload ?: initialPayload
    val remainingAlarms = activeRinging?.remainingInGroupToday.orEmpty()
    val remainingCount = activeRinging?.remainingCount ?: payload?.remainingInGroupTodayCount ?: 0
    val showSunrisePreWake = isSunriseMode && ringingState is RingingState.Idle

    CadenceTheme(
        themeMode = settings.themeMode,
        useDynamicColor = settings.useDynamicColor,
        forceDark = true,
    ) {
        AlarmRingingContent(
            payload = payload,
            remainingAlarms = remainingAlarms,
            remainingCount = remainingCount,
            settings = settings,
            weatherSnapshot = if (settings.weatherBackdropEnabled) weatherSnapshot else null,
            isSunriseMode = showSunrisePreWake,
            sunriseProgress = sunriseProgress,
            onDismiss = {
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.dismissCurrentAlarm()
                if (wasIdle) {
                    onFinish()
                }
            },
            onSnooze = { customMinutes ->
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.snoozeCurrentAlarm(customMinutes = customMinutes)
                if (wasIdle) {
                    onFinish()
                }
            },
            onAwakeSkipRemaining = {
                val wasIdle = ringingState is RingingState.Idle
                container.ringingController.awakeSkipRemainingInGroup()
                if (wasIdle) {
                    onFinish()
                }
            },
            onDismissEarly = {
                val appContext = context.applicationContext
                AlarmNotificationHelper.cancelSunriseNotification(appContext)
                if (ringingState !is RingingState.Ringing) {
                    AlarmWakeLock.release()
                }
                val alarmId = payload?.alarmId
                if (alarmId != null && alarmId > 0L) {
                    AlarmNotificationHelper.cancelUpcomingNotification(appContext, alarmId)
                    if (isUserUnlocked) {
                        scope.launch {
                            runCatching { container.repository.dismissUpcomingAlarmEarly(alarmId) }
                            onFinish()
                        }
                    } else {
                        runCatching {
                            val alarmManager = appContext.getSystemService(AlarmManager::class.java)
                            AlarmSchedulerImpl.cancelAlarmPlatformOnly(appContext, alarmManager, alarmId)
                            DirectBootAlarmStore(appContext).removeSnapshot(alarmId)
                        }
                        onFinish()
                    }
                } else {
                    onFinish()
                }
            },
            onStartNow = {
                AlarmNotificationHelper.cancelSunriseNotification(context.applicationContext)
                if (payload != null) {
                    container.ringingController.startRinging(payload)
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmRingingContent(
    payload: AlarmTriggerPayload?,
    remainingAlarms: List<AlarmItem>,
    remainingCount: Int,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSnooze: (Int?) -> Unit,
    onAwakeSkipRemaining: () -> Unit,
    weatherSnapshot: WeatherSnapshot? = null,
    isSunriseMode: Boolean = false,
    sunriseProgress: Float = 0f,
    onDismissEarly: () -> Unit = onDismiss,
    onStartNow: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val use24Hour = settings.use24HourFormat ?: DateFormat.is24HourFormat(context)
    val palette = (payload?.groupColor ?: GroupColor.INDIGO).toAccentPalette(darkTheme = true)

    val displayTime = payload?.let { LocalTime.of(it.scheduledHour, it.scheduledMinute) }
        ?: LocalTime.now()
    val timeParts = TimeFormatting.formatTimeParts(displayTime, use24Hour)
    // Only a group the user named is worth a pill; quick alarms and tests have nothing to say there.
    val groupName = payload?.takeIf { it.groupId > 0L && it.groupName != AlarmRepositoryImpl.STANDALONE_GROUP_NAME }
        ?.groupName?.trim().orEmpty()
    val groupIcon = payload?.groupIcon ?: GroupIcon.NONE
    val customEmoji = payload?.groupCustomEmoji?.trim().orEmpty().ifEmpty { null }
    val alarmLabel = payload?.alarmLabel.orEmpty()
    val baseSnoozeMinutes = (payload?.snoozeMinutes ?: 9).coerceIn(1, 30)
    val defaultSnoozeMinutes = if (payload?.decreasingSnoozeEnabled == true) {
        (baseSnoozeMinutes * (1.0 - 0.30 * (payload.snoozeCount))).roundToInt().coerceIn(1, 30)
    } else {
        baseSnoozeMinutes
    }
    val canSnooze = payload?.canSnoozeAgain ?: true

    if (isSunriseMode) {
        SunrisePreWakeContent(
            timeParts = timeParts,
            groupName = groupName,
            groupIcon = groupIcon,
            customEmoji = customEmoji,
            alarmLabel = alarmLabel,
            sunriseProgress = sunriseProgress.coerceIn(0f, 1f),
            onDismissEarly = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onDismissEarly()
            },
            onStartNow = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onStartNow()
            },
        )
        return
    }

    var showMathChallenge by remember(payload?.alarmId) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (weatherSnapshot != null) Color.Black else Color(0xFF0A0B0F))
            .testTag(TestTags.RINGING_SCREEN),
    ) {
        if (weatherSnapshot != null) {
            WeatherBackdrop(
                snapshot = weatherSnapshot,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(TestTags.RINGING_WEATHER_BACKDROP),
            )
        } else {
            PulsingRadialHalo(
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top ~45%: Giant Tabular Clock (94sp) + Compact Group / Label / Status (zero empty void)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.45f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                if (groupName.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.container.copy(alpha = 0.42f),
                        modifier = Modifier.testTag(TestTags.RINGING_GROUP_PILL),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val vectorIcon = groupIcon.toVectorIcon()
                            if (customEmoji != null) {
                                Text(text = customEmoji, fontSize = 17.sp)
                            } else if (vectorIcon != null) {
                                Icon(
                                    imageVector = vectorIcon,
                                    contentDescription = null,
                                    tint = palette.onContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = groupName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = palette.onContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.testTag(TestTags.RINGING_TIME_TEXT),
                ) {
                    Text(
                        text = timeParts.clockText,
                        style = CadenceClockStyles.ringingClock.copy(
                            fontSize = 94.sp,
                            lineHeight = 98.sp,
                            shadow = if (weatherSnapshot != null) WeatherTextShadow else null,
                        ),
                        color = Color(0xFFF6F7FF),
                    )
                    if (timeParts.meridiem != null) {
                        Text(
                            text = timeParts.meridiem,
                            style = CadenceClockStyles.ringingMeridiem,
                            color = if (weatherSnapshot != null) Color.White.copy(alpha = 0.9f) else palette.accent,
                            modifier = Modifier.padding(start = 8.dp, bottom = 14.dp),
                        )
                    }
                }

                if (alarmLabel.isNotBlank()) {
                    Text(
                        text = alarmLabel,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White.copy(alpha = 0.90f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (payload?.isWakeUpCheckReRing == true) {
                    Text(
                        text = "Wake-up check missed",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(TestTags.RINGING_WAKEUP_CHECK_BANNER),
                    )
                } else if (payload?.isSnooze == true) {
                    Text(
                        text = "Snoozed \u00B7 #${payload.snoozeCount}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }

                if (weatherSnapshot != null) {
                    Text(
                        text = weatherSnapshot.formatCompactLabel(),
                        style = MaterialTheme.typography.titleMedium.copy(shadow = WeatherTextShadow),
                        color = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.testTag(TestTags.RINGING_WEATHER_LABEL),
                    )
                }

                if (remainingCount > 0) {
                    val remainingLabel = if (remainingCount == 1) {
                        if (groupName.isEmpty()) "1 more alarm" else "1 more alarm in $groupName"
                    } else {
                        if (groupName.isEmpty()) "$remainingCount more alarms" else "$remainingCount more alarms in $groupName"
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag(TestTags.RINGING_REMAINING_BADGE),
                    ) {
                        Text(
                            text = remainingLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                            textAlign = TextAlign.Center,
                        )
                        if (remainingAlarms.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                remainingAlarms.take(4).forEach { nextAlarm ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.container.copy(alpha = 0.55f),
                                    ) {
                                        Text(
                                            text = TimeFormatting.formatTime(nextAlarm.localTime, use24Hour),
                                            style = CadenceClockStyles.chipTime,
                                            color = palette.onContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                if (remainingAlarms.size > 4) {
                                    Text(
                                        text = "+${remainingAlarms.size - 4}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom ~55%: Giant Half-Asleep Action Zone (Snooze block + Morphing Slide Dismiss)
            key(payload?.alarmId) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.55f)
                        .padding(top = 6.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Clean 64dp "Skip rest" ONLY when more alarms remain in this group today
                    if (remainingCount > 0) {
                        val subtitle = if (remainingCount == 1) {
                            "1 more today"
                        } else {
                            "$remainingCount more today"
                        }
                        if (settings.awakeSkipRequiresHold) {
                            HoldToConfirmButton(
                                title = "Hold to skip rest",
                                subtitle = subtitle,
                                icon = Icons.Rounded.WbSunny,
                                holdDurationMillis = 1_500L,
                                containerColor = palette.container.copy(alpha = 0.72f),
                                fillColor = palette.accent,
                                contentColor = palette.onContainer,
                                onConfirmed = onAwakeSkipRemaining,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .testTag(TestTags.RINGING_AWAKE_SKIP_BUTTON),
                            )
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onAwakeSkipRemaining()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .testTag(TestTags.RINGING_AWAKE_SKIP_BUTTON)
                                    .semantics {
                                        contentDescription = "Skip rest"
                                    },
                                shape = RoundedCornerShape(32.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = palette.container.copy(alpha = 0.72f),
                                    contentColor = palette.onContainer,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text(
                                        text = "Skip rest",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.onContainer.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }
                    }

                    // Over live weather the controls turn to smoked glass so the scene stays visible.
                    val overWeather = weatherSnapshot != null

                    // 1. HUGE 1-tap Snooze block filling upper half of bottom zone (weight 1f, >= 136dp tall)
                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSnooze(null)
                        },
                        enabled = canSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .heightIn(min = 136.dp)
                            .testTag(TestTags.RINGING_SNOOZE_BUTTON),
                        shape = RoundedCornerShape(36.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (overWeather) GlassFill else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (overWeather) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                            disabledContainerColor = Color.White.copy(alpha = 0.06f),
                            disabledContentColor = Color.White.copy(alpha = 0.4f),
                        ),
                        border = if (overWeather) GlassEdge else null,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Snooze,
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                )
                                Text(
                                    text = if (canSnooze) "Snooze" else "Max snoozes",
                                    fontSize = 28.sp,
                                    lineHeight = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = if (canSnooze) "$defaultSnoozeMinutes min" else "Reached limit",
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (canSnooze) {
                                    (if (overWeather) Color.White else MaterialTheme.colorScheme.onSecondaryContainer)
                                        .copy(alpha = 0.85f)
                                } else {
                                    Color.White.copy(alpha = 0.4f)
                                },
                            )
                        }
                    }

                    // 2. HUGE Material 3 Expressive Morphing Slide Dismiss control (124dp tall, 40dp radius)
                    when (settings.dismissMethod) {
                        DismissMethod.SLIDE -> {
                            SlideToDismissBar(
                                onDismiss = onDismiss,
                                glass = overWeather,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .testTag(TestTags.RINGING_DISMISS_BUTTON),
                            )
                        }
                        DismissMethod.TAP -> {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .testTag(TestTags.RINGING_DISMISS_BUTTON),
                                shape = RoundedCornerShape(40.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AlarmOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Dismiss",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        DismissMethod.HOLD -> {
                            HoldToConfirmButton(
                                title = "Hold 2s to dismiss",
                                subtitle = "Keep holding",
                                icon = Icons.Rounded.TouchApp,
                                holdDurationMillis = 2_000L,
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                fillColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onConfirmed = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .testTag(TestTags.RINGING_DISMISS_BUTTON),
                            )
                        }
                        DismissMethod.MATH_EASY -> {
                            Button(
                                onClick = { showMathChallenge = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .testTag(TestTags.RINGING_DISMISS_BUTTON),
                                shape = RoundedCornerShape(40.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            ) {
                                Icon(Icons.Rounded.Calculate, contentDescription = null, modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Solve math to dismiss",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // Minimal 1-line bottom hint
                    val hintText = when {
                        settings.volumeButtonAction == VolumeButtonAction.SNOOZE && settings.flipToSnoozeEnabled ->
                            "Volume key or flip to snooze"
                        settings.volumeButtonAction == VolumeButtonAction.SNOOZE ->
                            "Volume key to snooze"
                        settings.volumeButtonAction == VolumeButtonAction.DISMISS && settings.flipToSnoozeEnabled ->
                            "Volume key to dismiss \u00B7 Flip to snooze"
                        settings.volumeButtonAction == VolumeButtonAction.DISMISS ->
                            "Volume key to dismiss"
                        settings.flipToSnoozeEnabled ->
                            "Flip to snooze"
                        else -> ""
                    }
                    if (hintText.isNotEmpty()) {
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = if (weatherSnapshot != null) 0.85f else 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(TestTags.RINGING_VOLUME_HINT),
                        )
                    }
                }
            }
        }
    }

    if (showMathChallenge) {
        QuickMathDismissDialog(
            onDismissDialog = { showMathChallenge = false },
            onSolved = {
                showMathChallenge = false
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onDismiss()
            },
        )
    }
}

private val GlassFill = Color(0xFF0B111C).copy(alpha = 0.42f)
private val GlassEdge = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
private val WeatherTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.45f),
    offset = Offset(0f, 2f),
    blurRadius = 24f,
)

/**
 * Google Pixel Material 3 Expressive Morphing / Growing Slide Pill:
 * - Full-width 84dp expressive container (`surfaceContainerHigh`, 42dp radius)
 * - Tactile 72dp tall, 148dp wide `Dismiss` pill stretches & blooms across the full track as you slide
 * - Smoothly morphs corner radius (24dp -> 42dp), vertical scale (1.0f -> 1.04f spring),
 *   and color (`primaryContainer` -> vibrant `primary`) with haptic detents at 30%, 65%, and 82% threshold.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SlideToDismissBar(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val innerPadDp = 8.dp
    val basePillWidthDp = 168.dp
    val dismissThreshold = 0.82f

    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val trackColor = if (glass) GlassFill else MaterialTheme.colorScheme.surfaceContainerHigh
    val spatialReturnSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val spatialScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var triggered by remember { mutableStateOf(false) }
    var hitDetent30 by remember { mutableStateOf(false) }
    var hitDetent65 by remember { mutableStateOf(false) }
    var hitDetent82 by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(40.dp))
            .background(trackColor)
            .then(if (glass) Modifier.border(GlassEdge, RoundedCornerShape(40.dp)) else Modifier)
            .semantics {
                role = Role.Button
                contentDescription = "Slide to dismiss alarm"
                onClick(label = "Dismiss alarm") {
                    if (!triggered) {
                        triggered = true
                        onDismiss()
                    }
                    true
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val fullInnerWidthDp = (maxWidth - innerPadDp * 2).coerceAtLeast(basePillWidthDp)
        val effectiveBaseWidthDp = basePillWidthDp.coerceAtMost(fullInnerWidthDp * 0.58f)
        val maxDragPx = with(density) {
            (fullInnerWidthDp - effectiveBaseWidthDp).toPx().coerceAtLeast(1f)
        }
        val progress = (dragOffsetPx / maxDragPx).coerceIn(0f, 1f)

        val pillWidthDp = lerp(effectiveBaseWidthDp, fullInnerWidthDp, progress)
        val pillCornerDp = lerp(30.dp, 40.dp, progress)
        val pillScaleY by animateFloatAsState(
            targetValue = 1f + 0.04f * progress,
            animationSpec = spatialScaleSpec,
            label = "dismissPillScaleY",
        )
        val pillContainerColor = lerp(primaryContainer, primary, progress)
        val pillContentColor = lerp(onPrimaryContainer, onPrimary, progress)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        if (!triggered) {
                            val nextPx = (dragOffsetPx + delta).coerceIn(0f, maxDragPx)
                            val nextProgress = (nextPx / maxDragPx).coerceIn(0f, 1f)
                            if (nextProgress >= 0.30f && !hitDetent30) {
                                hitDetent30 = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (nextProgress < 0.25f) {
                                hitDetent30 = false
                            }
                            if (nextProgress >= 0.65f && !hitDetent65) {
                                hitDetent65 = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (nextProgress < 0.60f) {
                                hitDetent65 = false
                            }
                            if (nextProgress >= dismissThreshold && !hitDetent82) {
                                hitDetent82 = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (nextProgress < dismissThreshold - 0.05f) {
                                hitDetent82 = false
                            }
                            dragOffsetPx = nextPx
                        }
                    },
                    onDragStopped = {
                        if (!triggered && progress >= dismissThreshold) {
                            triggered = true
                            dragOffsetPx = maxDragPx
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDismiss()
                        } else if (!triggered) {
                            hitDetent30 = false
                            hitDetent65 = false
                            hitDetent82 = false
                            scope.launch {
                                val anim = Animatable(dragOffsetPx)
                                anim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spatialReturnSpec,
                                ) {
                                    dragOffsetPx = value
                                }
                            }
                        }
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Subtle right-aligned slide affordance that fades smoothly as the pill blooms
            val cueAlpha = (1f - progress * 2.4f).coerceIn(0f, 1f) * 0.45f
            if (cueAlpha > 0.01f) {
                Text(
                    text = "Slide to dismiss",
                    style = MaterialTheme.typography.labelLarge,
                    color = (if (glass) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                        .copy(alpha = if (glass) cueAlpha * 1.7f else cueAlpha),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 22.dp),
                )
            }

            // Morphing / Growing Dismiss Pill
            Surface(
                modifier = Modifier
                    .padding(innerPadDp)
                    .width(pillWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleY = pillScaleY
                    },
                shape = RoundedCornerShape(pillCornerDp),
                color = pillContainerColor,
                shadowElevation = if (progress > 0.02f) 6.dp else 2.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = if (progress >= dismissThreshold) "Release" else "Dismiss",
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = pillContentColor,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = pillContentColor,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HoldToConfirmButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    holdDurationMillis: Long,
    containerColor: Color,
    fillColor: Color,
    contentColor: Color,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var triggered by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(containerColor)
            .semantics {
                role = Role.Button
                contentDescription = title
                onClick(label = title) {
                    if (!triggered) {
                        triggered = true
                        onConfirmed()
                    }
                    true
                }
            }
            .pointerInput(holdDurationMillis) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (triggered) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val animJob = scope.launch {
                        progress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = holdDurationMillis.toInt(),
                                easing = LinearEasing,
                            ),
                        )
                        if (!triggered) {
                            triggered = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onConfirmed()
                        }
                    }
                    waitForUpOrCancellation()
                    if (!triggered) {
                        animJob.cancel()
                        scope.launch {
                            progress.animateTo(0f, tween(180))
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Animated hold progress fill
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction = progress.value.coerceIn(0f, 1f))
                .align(Alignment.CenterStart)
                .background(fillColor.copy(alpha = 0.85f)),
        )

        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val activeTextColor = if (progress.value > 0.55f) Color(0xFF121521) else contentColor
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = activeTextColor,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = activeTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = activeTextColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickMathDismissDialog(
    onDismissDialog: () -> Unit,
    onSolved: () -> Unit,
) {
    val a = remember { Random.nextInt(12, 48) }
    val b = remember { Random.nextInt(7, 39) }
    val expected = a + b
    var answer by remember { mutableStateOf("") }
    var wrongAttempt by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismissDialog,
        modifier = Modifier.testTag(TestTags.RINGING_MATH_DIALOG),
        title = {
            Text(
                text = "Solve to dismiss",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "$a + $b = ${answer.ifEmpty { "?" }}",
                    style = CadenceClockStyles.heroTime,
                    color = if (wrongAttempt) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )

                // Large thumb-friendly numeric keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { digit ->
                                FilledTonalButton(
                                    onClick = {
                                        if (answer.length < 3) {
                                            answer += digit
                                            wrongAttempt = false
                                        }
                                    },
                                    modifier = Modifier
                                        .width(72.dp)
                                        .height(52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text(digit, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                answer = ""
                                wrongAttempt = false
                            },
                            modifier = Modifier
                                .width(72.dp)
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("C", fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                if (answer.length < 3) {
                                    answer += "0"
                                    wrongAttempt = false
                                }
                            },
                            modifier = Modifier
                                .width(72.dp)
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("0", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = {
                                if (answer.isNotEmpty()) {
                                    answer = answer.dropLast(1)
                                    wrongAttempt = false
                                }
                            },
                            modifier = Modifier
                                .width(72.dp)
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (answer.toIntOrNull() == expected) {
                        onSolved()
                    } else {
                        wrongAttempt = true
                        answer = ""
                    }
                },
                enabled = answer.isNotEmpty(),
            ) {
                Text("Dismiss")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissDialog) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun PulsingRadialHalo(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ringingHalo")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height * 0.40f)
        val maxRadius = min(size.width, size.height) * 0.60f
        val peakAlpha = 0.08f + 0.04f * pulse

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = peakAlpha),
                    accentColor.copy(alpha = peakAlpha * 0.35f),
                    Color.Transparent,
                ),
                center = center,
                radius = maxRadius,
            ),
            radius = maxRadius,
            center = center,
        )
    }
}

@Composable
private fun SunrisePreWakeContent(
    timeParts: com.sevenstudio.klok.ui.common.FormattedTimeParts,
    groupName: String,
    groupIcon: GroupIcon,
    customEmoji: String?,
    alarmLabel: String,
    sunriseProgress: Float,
    onDismissEarly: () -> Unit,
    onStartNow: () -> Unit,
) {
    val p = sunriseProgress.coerceIn(0f, 1f)
    // Calm pastel dawn palette: deep midnight -> soft lavender -> warm soft champagne (zero harsh orange)
    val topColor = lerp(Color(0xFF0A0D18), Color(0xFF3E3B63), p)
    val midColor = lerp(Color(0xFF14182B), Color(0xFF9E8FB5), p)
    val bottomColor = lerp(Color(0xFF1C1F33), Color(0xFFF3E2C7), p)
    val sunGlowColor = lerp(Color(0xFF6B6596), Color(0xFFFFF1D6), p)
    val primaryTextColor = if (p > 0.78f) Color(0xFF1B1928) else Color(0xFFF7F5FA)
    val secondaryTextColor = if (p > 0.78f) Color(0xFF3B3650) else Color(0xFFE6DFF2)

    val dawnBrush = Brush.verticalGradient(
        colors = listOf(topColor, midColor, bottomColor),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(dawnBrush)
            .testTag(TestTags.SUNRISE_SCREEN),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val horizonCenter = Offset(size.width / 2f, size.height * (0.86f - 0.30f * p))
            val radius = min(size.width, size.height) * (0.55f + 0.45f * p)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        sunGlowColor.copy(alpha = 0.28f + 0.42f * p),
                        Color(0xFFDCC7E8).copy(alpha = 0.14f + 0.22f * p),
                        Color.Transparent,
                    ),
                    center = horizonCenter,
                    radius = radius,
                ),
                radius = radius,
                center = horizonCenter,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 10.dp),
            ) {
                if (groupName.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = if (p > 0.78f) 0.52f else 0.14f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                        modifier = Modifier.testTag(TestTags.RINGING_GROUP_PILL),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val vectorIcon = groupIcon.toVectorIcon()
                            if (customEmoji != null) {
                                Text(text = customEmoji, fontSize = 17.sp)
                            } else if (vectorIcon != null) {
                                Icon(
                                    imageVector = vectorIcon,
                                    contentDescription = null,
                                    tint = primaryTextColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = groupName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = primaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = secondaryTextColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Gentle sunrise \u00B7 ${(p * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryTextColor,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.testTag(TestTags.RINGING_TIME_TEXT),
                ) {
                    Text(
                        text = timeParts.clockText,
                        style = CadenceClockStyles.ringingClock,
                        color = primaryTextColor,
                    )
                    if (timeParts.meridiem != null) {
                        Text(
                            text = timeParts.meridiem,
                            style = CadenceClockStyles.ringingMeridiem,
                            color = secondaryTextColor,
                            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
                        )
                    }
                }

                if (alarmLabel.isNotBlank()) {
                    Text(
                        text = alarmLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onDismissEarly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .testTag(TestTags.SUNRISE_DISMISS_EARLY_BUTTON),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFAF6F0).copy(alpha = 0.92f),
                        contentColor = Color(0xFF1D1B29),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AlarmOff,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Dismiss early",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }

                FilledTonalButton(
                    onClick = onStartNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag(TestTags.SUNRISE_START_NOW_BUTTON),
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF232036).copy(alpha = if (p > 0.78f) 0.16f else 0.56f),
                        contentColor = primaryTextColor,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Start now",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
