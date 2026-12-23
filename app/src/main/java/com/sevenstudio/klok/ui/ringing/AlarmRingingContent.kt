package com.sevenstudio.klok.ui.ringing

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import com.sevenstudio.klok.data.AlarmRepositoryImpl
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmTriggerPayload
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.DismissMethod
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.FormattedTimeParts
import com.sevenstudio.klok.ui.common.GroupMark
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.GlassRim
import com.sevenstudio.klok.ui.kit.GlassTint
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokDialog
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.ringing.weather.weatherYieldsToTouch
import com.sevenstudio.klok.ui.scene.LiveSky
import com.sevenstudio.klok.ui.scene.Morning
import com.sevenstudio.klok.ui.scene.Place
import com.sevenstudio.klok.ui.scene.SilhouetteInk
import com.sevenstudio.klok.ui.scene.SnowInk
import com.sevenstudio.klok.ui.theme.Klok
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch

private val SlabShape = RoundedCornerShape(40.dp)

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
    val time = TimeFormatting.formatTimeParts(
        payload?.let { LocalTime.of(it.scheduledHour, it.scheduledMinute) } ?: LocalTime.now(), use24Hour,
    )
    // Only a group the user named is worth naming; single alarms and tests have nothing to say there.
    val group = payload?.takeIf { it.groupId > 0L && it.groupName != AlarmRepositoryImpl.STANDALONE_GROUP_NAME }
    val groupName = group?.groupName?.trim().orEmpty()

    if (isSunriseMode) {
        SunriseBeforeAlarm(time, group, groupName, payload?.alarmLabel.orEmpty(), sunriseProgress.coerceIn(0f, 1f), onDismissEarly, onStartNow)
        return
    }

    val snoozeMinutes = (payload?.snoozeMinutes ?: 9).coerceIn(1, 30).let { base ->
        if (payload?.decreasingSnoozeEnabled == true) {
            (base * (1.0 - 0.30 * payload.snoozeCount)).roundToInt().coerceIn(1, 30)
        } else {
            base
        }
    }
    val canSnooze = payload?.canSnoozeAgain ?: true
    var solving by remember(payload?.alarmId) { mutableStateOf(false) }
    val morning = remember(payload?.alarmId, settings.weatherLatitude) {
        val now = System.currentTimeMillis()
        Morning.at(now, Place.of(settings, ZoneId.systemDefault(), now), forecast = null)
    }
    val ink = SnowInk

    Box(Modifier.fillMaxSize().background(Color.Black).weatherYieldsToTouch().testTag(TestTags.RINGING_SCREEN)) {
        if (weatherSnapshot != null) {
            WeatherBackdrop(weatherSnapshot, Modifier.fillMaxSize().testTag(TestTags.RINGING_WEATHER_BACKDROP))
        } else {
            // Without a forecast the sky is clear, but the sun still stands where it stands.
            WeatherBackdrop(scene = morning.scene, modifier = Modifier.fillMaxSize())
        }

        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.fillMaxWidth().weight(0.47f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                if (group != null && groupName.isNotEmpty()) GroupTitle(group, groupName, ink)
                RingingClock(time, ink)
                if (!payload?.alarmLabel.isNullOrBlank()) {
                    Text(payload.alarmLabel, style = Klok.type.heading.copy(shadow = SkyShadow), color = ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (payload?.isWakeUpCheckReRing == true) {
                    Text("Wake-up check", style = Klok.type.body, color = ink, modifier = Modifier.testTag(TestTags.RINGING_WAKEUP_CHECK_BANNER))
                } else if (payload?.isSnooze == true) {
                    Text(
                        "Snoozed \u00D7${payload.snoozeCount}",
                        style = Klok.type.body, color = ink,
                    )
                }
                if (payload != null && payload.earlyMinutes > 0) {
                    Text(payload.earlyNote, style = Klok.type.body.copy(shadow = SkyShadow), color = ink)
                }
                if (weatherSnapshot != null) {
                    Text(
                        weatherSnapshot.formatCompactLabel(),
                        style = Klok.type.body.copy(shadow = SkyShadow), color = ink,
                        modifier = Modifier.testTag(TestTags.RINGING_WEATHER_LABEL),
                    )
                }
            }

            key(payload?.alarmId) {
                Column(
                    Modifier.fillMaxWidth().weight(0.53f).widthIn(max = 560.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                ) {
                    if (remainingCount > 0) {
                        SkipRest(remainingAlarms, remainingCount, use24Hour, settings.awakeSkipRequiresHold, onAwakeSkipRemaining)
                    }
                    SnoozeSlab(
                        minutes = snoozeMinutes,
                        enabled = canSnooze,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onSnooze(null)
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 132.dp).testTag(TestTags.RINGING_SNOOZE_BUTTON),
                    )
                    val slab = Modifier.fillMaxWidth().height(104.dp).testTag(TestTags.RINGING_DISMISS_BUTTON)
                    when (settings.dismissMethod) {
                        DismissMethod.SLIDE -> SlideToDismiss(onDismiss, slab)
                        DismissMethod.HOLD -> HoldSlab("Hold to dismiss", 2_000, onDismiss, slab, large = true)
                        DismissMethod.TAP -> SunSlab("Dismiss", slab) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onDismiss()
                        }
                        DismissMethod.MATH_EASY -> SunSlab("Dismiss", slab) { solving = true }
                    }
                }
            }
        }
    }

    if (solving) {
        SumDialog(
            onCancel = { solving = false },
            onSolved = {
                solving = false
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onDismiss()
            },
        )
    }
}

private val SkyShadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 24f)

@Composable
private fun GroupTitle(group: AlarmTriggerPayload, name: String, ink: Color) {
    Row(
        Modifier.testTag(TestTags.RINGING_GROUP_PILL),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        GroupMark(group.groupIcon, group.groupCustomEmoji, group.groupColor)
        Text(name, style = Klok.type.heading.copy(shadow = SkyShadow.takeIf { ink == SnowInk }), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** As large as the screen allows, whatever font size the phone uses. */
@Composable
private fun RingingClock(time: FormattedTimeParts, ink: Color) {
    val shadow = ink == SnowInk
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = with(LocalDensity.current) { (maxWidth * if (time.meridiem == null) 0.335f else 0.29f).coerceAtMost(190.dp).toSp() }
        Row(Modifier.testTag(TestTags.RINGING_TIME_TEXT)) {
            Text(
                time.clockText,
                style = Klok.type.clock.copy(fontSize = size, lineHeight = size, shadow = SkyShadow.takeIf { shadow }),
                color = ink, maxLines = 1, softWrap = false,
            )
            time.meridiem?.let {
                Text(it.lowercase(), style = Klok.type.heading.copy(shadow = SkyShadow.takeIf { shadow }), color = ink, modifier = Modifier.padding(start = 6.dp, top = 12.dp))
            }
        }
    }
}

@Composable
private fun SnoozeSlab(minutes: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .clip(SlabShape)
            .background(GlassTint)
            .border(1.dp, GlassRim, SlabShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val ink = SnowInk.copy(alpha = if (enabled) 1f else 0.6f)
        Text(if (enabled) "Snooze" else "No snoozes left", style = Klok.type.page, color = ink)
        if (enabled) Text("$minutes min", style = Klok.type.heading, color = ink.copy(alpha = 0.85f))
    }
}

@Composable
private fun SunSlab(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(Klok.colors.sun).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Klok.type.page.copy(fontSize = Klok.type.heading.fontSize * 1.15f), color = Klok.colors.onSun) }
}

@Composable
private fun SkipRest(
    alarms: List<AlarmItem>,
    count: Int,
    use24Hour: Boolean,
    requiresHold: Boolean,
    onSkip: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (alarms.isNotEmpty()) {
            Text(
                alarms.take(5).joinToString("   ") { TimeFormatting.formatTimeParts(it.localTime, use24Hour).clockText } +
                    if (alarms.size > 5) "   +${alarms.size - 5}" else "",
                style = Klok.type.body.copy(shadow = SkyShadow, fontFeatureSettings = "tnum"), color = SnowInk,
                modifier = Modifier.testTag(TestTags.RINGING_REMAINING_BADGE),
            )
        }
        val slab = Modifier.fillMaxWidth().height(60.dp).testTag(TestTags.RINGING_AWAKE_SKIP_BUTTON)
        if (requiresHold) {
            HoldSlab("Hold to skip $count more", 1_500, onSkip, slab)
        } else {
            KlokButton("Skip $count more", {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onSkip()
            }, slab, kind = ButtonKind.GLASS)
        }
    }
}

/**
 * The app's switch, grown to the width of the screen. It has to be carried most of the way and let
 * go there, so a sleeping hand cannot dismiss the alarm by brushing against it.
 */
@Composable
private fun SlideToDismiss(onDismiss: () -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var progress by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var slideTravel by remember { mutableFloatStateOf(1f) }
    val armed = progress >= THRESHOLD
    // One slow pulse carries both hints: light runs through the words, and the knob leans that way.
    val pulse by rememberInfiniteTransition(label = "hint").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing)),
        label = "pulse",
    )
    val grip by animateFloatAsState(if (held) 1f else 0f, spring(0.7f, 500f), label = "grip")

    BoxWithConstraints(
        modifier
            .clip(CircleShape)
            .background(GlassTint)
            .border(1.dp, GlassRim, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "Slide to dismiss alarm"
                onClick(label = "Dismiss alarm") {
                    if (!done) {
                        done = true
                        dismiss()
                    }
                    true
                }
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    if (!done) {
                        // The track is as long as the control is wide, less one knob.
                        val next = (progress + delta / slideTravel).coerceIn(0f, 1f)
                        for (mark in DETENTS) {
                            if (progress < mark && next >= mark) {
                                haptics.performHapticFeedback(
                                    if (mark == THRESHOLD) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick,
                                )
                            }
                        }
                        progress = next
                    }
                },
                onDragStarted = { held = true },
                onDragStopped = {
                    held = false
                    if (done) return@draggable
                    if (progress >= THRESHOLD) {
                        done = true
                        progress = 1f
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        dismiss()
                    } else {
                        scope.launch {
                            Animatable(progress).animateTo(0f, spring(0.72f, 320f)) { progress = value }
                        }
                    }
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        val gap = 8.dp
        val knob = maxHeight - gap * 2
        val travel = maxWidth - knob - gap * 2
        val lean = if (held || progress > 0f) 0.dp else 7.dp * hop(pulse)
        val x = gap + travel * progress + lean
        slideTravel = with(LocalDensity.current) { travel.toPx() }

        // Warm light fills the track behind the knob.
        val sun = Klok.colors.sun
        Canvas(Modifier.fillMaxSize()) {
            if (progress > 0f) {
                val end = (x + knob + gap).toPx()
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(sun.copy(alpha = 0.30f + 0.55f * progress), sun.copy(alpha = 0.65f + 0.33f * progress)), endX = end,
                    ),
                    size = Size(end, size.height), cornerRadius = CornerRadius(size.height / 2),
                )
            }
        }

        Text(
            text = "Slide to dismiss",
            style = Klok.type.heading.copy(
                brush = Brush.linearGradient(
                    0f to SnowInk.copy(alpha = 0.62f), 0.5f to Color.White, 1f to SnowInk.copy(alpha = 0.62f),
                    start = Offset(1_100f * pulse - 420f, 0f), end = Offset(1_100f * pulse - 60f, 0f),
                ),
            ),
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = knob + gap * 2, end = 24.dp)
                .graphicsLayer { alpha = (1f - progress * 2.2f).coerceIn(0f, 1f) },
        )

        Box(
            Modifier
                .offset { IntOffset(x.roundToPx(), 0) }
                .size(knob)
                .graphicsLayer {
                    val scale = 1f + 0.05f * grip
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(if (armed) Color.White else sun),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (armed) KlokIcons.Check else KlokIcons.Forward, null,
                tint = Klok.colors.onSun, modifier = Modifier.size(knob * 0.42f),
            )
        }
    }
}

/** A quick lean out and a softer return, then stillness for the rest of the pulse. */
private fun hop(t: Float): Float = if (t > 0.34f) 0f else sin(t / 0.34f * PI.toFloat())

private const val THRESHOLD = 0.82f
private val DETENTS = listOf(0.3f, 0.6f, THRESHOLD)

/** Must be held down until it fills. */
@Composable
private fun HoldSlab(text: String, holdMillis: Int, onConfirmed: () -> Unit, modifier: Modifier, large: Boolean = false) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    val confirm by rememberUpdatedState(onConfirmed)
    Box(
        modifier
            .clip(CircleShape)
            .background(GlassTint)
            .border(1.dp, GlassRim, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = text
                onClick(label = text) {
                    if (!done) {
                        done = true
                        confirm()
                    }
                    true
                }
            }
            .pointerInput(holdMillis) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (done) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    val filling = scope.launch {
                        progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                        if (!done) {
                            done = true
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            confirm()
                        }
                    }
                    waitForUpOrCancellation()
                    if (!done) {
                        filling.cancel()
                        scope.launch { progress.animateTo(0f, tween(180)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.value.coerceIn(0f, 1f)).background(Klok.colors.sun))
        Text(
            text = text,
            style = if (large) Klok.type.heading else Klok.type.label,
            color = if (progress.value > 0.5f) SilhouetteInk else SnowInk,
            maxLines = 1,
        )
    }
}

@Composable
private fun SumDialog(onCancel: () -> Unit, onSolved: () -> Unit) {
    val a = remember { Random.nextInt(12, 48) }
    val b = remember { Random.nextInt(7, 39) }
    var answer by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    KlokDialog(
        title = "$a + $b = ${answer.ifEmpty { "?" }}",
        onDismiss = onCancel,
        modifier = Modifier.testTag(TestTags.RINGING_MATH_DIALOG),
        actions = {
            WordButton("Cancel", onCancel)
            KlokButton("Dismiss", {
                if (answer.toIntOrNull() == a + b) {
                    onSolved()
                } else {
                    wrong = true
                    answer = ""
                }
            }, kind = ButtonKind.SUN, enabled = answer.isNotEmpty())
        },
    ) {
        Text(
            if (wrong) "Try again" else "Solve to dismiss",
            style = Klok.type.body, color = if (wrong) Klok.colors.alert else Klok.colors.dim,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(null, 0, -1))) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (key in row) {
                        when (key) {
                            null -> Box(Modifier.weight(1f))
                            -1 -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                IconPlate(KlokIcons.Backspace, "Erase", { answer = answer.dropLast(1) })
                            }
                            else -> KlokButton("$key", {
                                if (answer.length < 3) answer += key
                                wrong = false
                            }, Modifier.weight(1f), style = Klok.type.heading)
                        }
                    }
                }
            }
        }
    }
}

/** The minutes before the alarm: the screen brightens from night to sunrise without a sound. */
@Composable
private fun SunriseBeforeAlarm(
    time: FormattedTimeParts,
    group: AlarmTriggerPayload?,
    groupName: String,
    label: String,
    progress: Float,
    onDismissEarly: () -> Unit,
    onStartNow: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val elevation = -15f + 21f * progress
    val morning = remember((elevation * 5).roundToInt()) { Morning.dawn(elevation) }
    val ink = if (elevation > 2f) SilhouetteInk else SnowInk
    Box(Modifier.fillMaxSize().testTag(TestTags.SUNRISE_SCREEN)) {
        LiveSky(morning, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(0.6f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                if (group != null && groupName.isNotEmpty()) GroupTitle(group, groupName, ink)
                RingingClock(time, ink)
                if (label.isNotBlank()) Text(label, style = Klok.type.heading, color = ink, textAlign = TextAlign.Center)
            }
            Column(
                Modifier.weight(0.4f).widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            ) {
                KlokButton(
                    "Start now",
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStartNow()
                    },
                    Modifier.fillMaxWidth().testTag(TestTags.SUNRISE_START_NOW_BUTTON),
                    kind = ButtonKind.GLASS, height = 64.dp,
                )
                KlokButton(
                    "Dismiss early",
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDismissEarly()
                    },
                    Modifier.fillMaxWidth().testTag(TestTags.SUNRISE_DISMISS_EARLY_BUTTON),
                    kind = ButtonKind.SUN, height = 64.dp,
                )
            }
        }
    }
}
