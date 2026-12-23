package com.sevenstudio.klok.ui.home

import android.app.Activity
import android.media.RingtoneManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.contract.AlarmSoundPreviewer
import com.sevenstudio.klok.contract.VibrationPreviewer
import com.sevenstudio.klok.engine.AlarmTimeCalculator
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.ProgressiveVolumeSection
import com.sevenstudio.klok.ui.common.RepeatSchedulePicker
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.Choice
import com.sevenstudio.klok.ui.kit.ChoiceRow
import com.sevenstudio.klok.ui.kit.GlassCard
import com.sevenstudio.klok.ui.kit.GlassRim
import com.sevenstudio.klok.ui.kit.GlassTint
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokField
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.kit.Section
import com.sevenstudio.klok.ui.kit.SettingRow
import com.sevenstudio.klok.ui.kit.SwitchRow
import com.sevenstudio.klok.ui.kit.ValueRow
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.kit.repeatWhileHeld
import com.sevenstudio.klok.ui.scene.LocalSceneStage
import com.sevenstudio.klok.ui.scene.Place
import com.sevenstudio.klok.ui.scene.SkyMoment
import com.sevenstudio.klok.ui.scene.leavesWithScroll
import com.sevenstudio.klok.ui.scene.sunriseMillis
import com.sevenstudio.klok.ui.theme.Klok
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

private const val NEW_SINGLE = -1L

/**
 * Sets one alarm. The time is changed where it stands: drag the hour or the minutes up and down and
 * the sky moves with them, so you choose a morning rather than a number.
 */
@Composable
internal fun AlarmEditor(
    target: EditorTarget,
    isCurrent: Boolean,
    windowHeight: Dp,
    groups: List<GroupWithAlarms>,
    settings: AppSettings,
    forecast: WeatherSnapshot?,
    zoneId: ZoneId,
    use24Hour: Boolean,
    now: LocalTime,
    soundPreviewer: AlarmSoundPreviewer?,
    vibrationPreviewer: VibrationPreviewer?,
    onClose: () -> Unit,
    onSave: (AlarmItem) -> Unit,
    onDelete: (AlarmItem) -> Unit,
) {
    val existing = target.existing
    val stage = LocalSceneStage.current
    val haptics = LocalHapticFeedback.current
    BackHandler(enabled = isCurrent, onBack = onClose)

    var minutes by remember(target) {
        mutableIntStateOf(existing?.totalMinutesOfDay ?: suggestedStart(target, groups, now))
    }
    var label by remember(target) { mutableStateOf(existing?.label.orEmpty()) }
    // A new single alarm has no group row yet; an existing one keeps the hidden group it lives in.
    val singleId = if (target.isStandalone && existing != null) existing.groupId else NEW_SINGLE
    var groupId by remember(target) { mutableLongStateOf(if (target.isStandalone) singleId else target.groupId) }
    var schedule by remember(target) {
        mutableStateOf(existing?.scheduleOverride ?: RepeatSchedule.ONCE.takeIf { target.isStandalone && existing == null })
    }
    var sound by remember(target) { mutableStateOf(existing?.soundUriOverride) }
    var vibrate by remember(target) { mutableStateOf(existing?.vibrateOverride) }
    var pattern by remember(target) { mutableStateOf(existing?.vibrationPatternOverride) }
    var snooze by remember(target) { mutableStateOf(existing?.snoozeMinutesOverride) }
    var ramp by remember(target) { mutableStateOf(existing?.crescendoSecondsOverride) }
    var grows by remember(target) { mutableStateOf(existing?.progressiveVolumeEnabledOverride) }
    var volumeStart by remember(target) { mutableStateOf(existing?.progressiveStartPercentOverride) }
    var volumePeak by remember(target) { mutableStateOf(existing?.progressiveMaxPercentOverride) }
    var speaks by remember(target) { mutableStateOf(existing?.spokenTimeOverride) }
    var deleteAfter by remember(target) { mutableStateOf(existing?.deleteAfterRing ?: false) }
    var unfolded by remember(target) { mutableStateOf<String?>(null) }

    val time = LocalTime.of(minutes / 60, minutes % 60)
    val group = groups.find { it.group.id == groupId }?.group
    val isSingle = group == null
    val groupSchedule = group?.defaultSchedule ?: RepeatSchedule.ONCE
    val effectiveSchedule = schedule ?: groupSchedule

    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000L)
            clock = System.currentTimeMillis()
        }
    }
    val rings = remember(minutes, effectiveSchedule, group, settings.holidayCountryCode, clock) {
        val previewGroup = (group ?: AlarmGroup(name = "", defaultSchedule = effectiveSchedule))
            .copy(isEnabled = true, skippedUntilEpochMillis = null)
        AlarmTimeCalculator.computeNextTriggerEpochMillis(
            alarm = AlarmItem(
                groupId = previewGroup.id, hour = time.hour, minute = time.minute, scheduleOverride = effectiveSchedule,
            ),
            group = previewGroup,
            nowEpochMillis = clock,
            zoneId = zoneId,
            holidayCountryCode = settings.holidayCountryCode,
        )
    }

    val scroll = rememberScrollState()
    if (isCurrent) {
        LaunchedEffect(minutes, rings, forecast, use24Hour) {
            val at = rings ?: clock
            stage.time = TimeFormatting.formatTimeParts(time, use24Hour)
            stage.moment = SkyMoment(at, Place.of(settings, zoneId, at), forecast)
        }
        LaunchedEffect(scroll) { snapshotFlow { scroll.value.toFloat() }.collect { stage.scroll = it } }
    }

    DisposableEffect(soundPreviewer, vibrationPreviewer) {
        onDispose {
            soundPreviewer?.stopPreview()
            vibrationPreviewer?.cancel()
        }
    }

    fun shift(by: Int) {
        minutes = (minutes + by).mod(1440)
    }

    fun save() {
        soundPreviewer?.stopPreview()
        val timeChanged = existing != null && existing.totalMinutesOfDay != minutes
        val updated = AlarmItem(
            id = existing?.id ?: 0L,
            groupId = if (groupId == NEW_SINGLE) 0L else groupId,
            hour = time.hour,
            minute = time.minute,
            label = label.trim(),
            isEnabled = existing?.isEnabled ?: true,
            scheduleOverride = schedule ?: RepeatSchedule.ONCE.takeIf { groupId == NEW_SINGLE },
            soundUriOverride = sound,
            vibrateOverride = vibrate,
            vibrationPatternOverride = pattern,
            snoozeMinutesOverride = snooze,
            maxSnoozeCountOverride = existing?.maxSnoozeCountOverride,
            decreasingSnoozeOverride = existing?.decreasingSnoozeOverride,
            crescendoSecondsOverride = ramp,
            progressiveVolumeEnabledOverride = grows,
            progressiveStartPercentOverride = volumeStart,
            progressiveMaxPercentOverride = volumePeak,
            spokenTimeOverride = speaks,
            deleteAfterRing = deleteAfter,
            // A different time is a different alarm: an old skip or snooze must not silence it.
            skippedUntilEpochMillis = existing?.skippedUntilEpochMillis.takeUnless { timeChanged },
            snoozedUntilEpochMillis = existing?.snoozedUntilEpochMillis.takeUnless { timeChanged },
            currentSnoozeCount = if (timeChanged) 0 else existing?.currentSnoozeCount ?: 0,
            createdAtEpochMillis = existing?.createdAtEpochMillis ?: 0L,
        )
        onSave(updated)
    }

    val insets = WindowInsets.navigationBars.union(WindowInsets.ime)
    Box(
        Modifier
            .fillMaxSize()
            .testTag(TestTags.ALARM_OPTIONS_SHEET),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            TimeWindow(
                height = windowHeight,
                minutes = minutes,
                use24Hour = use24Hour,
                rings = rings,
                clock = clock,
                settings = settings,
                zoneId = zoneId,
                title = when {
                    existing != null -> "Edit alarm"
                    group != null -> group.name
                    else -> "New alarm"
                },
                onClose = onClose,
                onShift = ::shift,
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)
                    .windowInsetsPadding(insets),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlassCard {
                        RepeatSchedulePicker(
                            schedule = effectiveSchedule,
                            onScheduleChange = { schedule = if (!isSingle && it == groupSchedule) null else it },
                        )
                        if (!isSingle && schedule != null) {
                            WordButton("Same as ${group.name}", { schedule = null })
                        }
                        if (effectiveSchedule.isOneShot) {
                            SwitchRow("Delete after ringing", deleteAfter, { deleteAfter = it }, icon = KlokIcons.Trash)
                        }
                    }

                    KlokField(
                        value = label,
                        onValueChange = { label = it },
                        placeholder = "Label",
                        modifier = Modifier.testTag(TestTags.ALARM_EDITOR_LABEL_FIELD),
                    )

                    if (groups.isNotEmpty() && (groups.size > 1 || target.isStandalone)) {
                        Section("Group") {
                            Choice(
                                options = buildList {
                                    if (target.isStandalone) add(singleId to "None")
                                    groups.forEach { add(it.group.id to it.group.name) }
                                },
                                selected = groupId,
                                onSelect = { chosen ->
                                    groupId = chosen
                                    // Joining a group means ringing on its days, until told otherwise.
                                    if (existing == null) schedule = RepeatSchedule.ONCE.takeIf { chosen == singleId }
                                },
                            )
                        }
                    }

                    GlassCard { SoundAndSnooze(
                        unfolded = unfolded,
                        onUnfold = { unfolded = if (unfolded == it) null else it },
                        group = group,
                        settings = settings,
                        soundPreviewer = soundPreviewer,
                        vibrationPreviewer = vibrationPreviewer,
                        sound = sound, onSound = { sound = it },
                        vibrate = vibrate, onVibrate = { vibrate = it },
                        pattern = pattern, onPattern = { pattern = it },
                        snooze = snooze, onSnooze = { snooze = it },
                        ramp = ramp, onRamp = { ramp = it },
                        grows = grows, onGrows = { grows = it },
                        volumeStart = volumeStart, onVolumeStart = { volumeStart = it },
                        volumePeak = volumePeak, onVolumePeak = { volumePeak = it },
                        speaks = speaks, onSpeaks = { speaks = it },
                    ) }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .drawBehind {
                    val floor = stage.floor
                    drawRect(Brush.verticalGradient(0f to floor.copy(alpha = 0f), 0.30f to floor.copy(alpha = 0.85f), 1f to floor))
                }
                .windowInsetsPadding(insets)
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(Modifier.widthIn(max = 560.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KlokButton(
                    text = "Save",
                    onClick = ::save,
                    kind = ButtonKind.SUN,
                    height = 58.dp,
                    modifier = Modifier.weight(1f).testTag(TestTags.ALARM_SHEET_SAVE_BUTTON),
                )
                if (existing != null) {
                    KlokButton(
                        text = "Delete",
                        icon = KlokIcons.Trash,
                        onClick = { onDelete(existing) },
                        height = 58.dp,
                        modifier = Modifier.testTag(TestTags.ALARM_SHEET_DELETE_BUTTON),
                    )
                }
            }
        }
    }
}

/** Something close to what is wanted: after the group's last alarm, or the next whole five minutes. */
private fun suggestedStart(target: EditorTarget, groups: List<GroupWithAlarms>, now: LocalTime): Int {
    val last = groups.find { it.group.id == target.groupId }?.alarms?.maxOfOrNull { it.totalMinutesOfDay }
    if (!target.isStandalone && last != null) return (last + 5).mod(1440)
    return ((now.hour * 60 + now.minute) / 5 * 5 + 5).mod(1440)
}

@Composable
private fun TimeWindow(
    height: Dp,
    minutes: Int,
    use24Hour: Boolean,
    rings: Long?,
    clock: Long,
    settings: AppSettings,
    zoneId: ZoneId,
    title: String,
    onClose: () -> Unit,
    onShift: (Int) -> Unit,
) {
    val stage = LocalSceneStage.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        Row(
            Modifier.leavesWithScroll(stage).statusBarsPadding().padding(start = 24.dp, end = 16.dp, top = 10.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = Klok.type.page, color = stage.ink, maxLines = 1, modifier = Modifier.weight(1f))
            IconPlate(KlokIcons.Close, "Close without saving", onClose, glass = true)
        }

        stage.art?.let { art ->
            with(density) {
                val top = art.hour.top.toDp()
                val tall = art.hour.height().toDp()
                val middle = ((art.hour.right + art.minute.left) / 2f).toDp()
                TimePart("Hour", minutes / 60, 0..23, 30.dp, { onShift(it * 60) }, Modifier.absoluteOffset(0.dp, top).size(middle, tall))
                TimePart(
                    "Minutes", minutes % 60, 0..59, 13.dp, onShift,
                    Modifier.absoluteOffset(middle, top).size((art.meridiem?.left?.toDp() ?: maxWidth) - middle, tall),
                )
                art.meridiem?.let {
                    Box(
                        Modifier
                            .absoluteOffset(it.left.toDp() - 4.dp, top - 14.dp)
                            .size(maxWidth - it.left.toDp(), 56.dp)
                            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); onShift(720) } }
                            .semantics {
                                contentDescription = if (minutes < 720) "am, change to pm" else "pm, change to am"
                                onClick { onShift(720); true }
                            },
                    )
                }
                for ((part, step) in listOf(art.hour to 60, art.minute to 1)) {
                    val name = if (step == 60) "hour" else "minute"
                    val x = part.centerX().toDp() - 28.dp
                    TimeArrow(KlokIcons.Up, "One $name later", { onShift(step) }, Modifier.absoluteOffset(x, top - 62.dp))
                    TimeArrow(KlokIcons.Down, "One $name earlier", { onShift(-step) }, Modifier.absoluteOffset(x, art.hour.bottom.toDp() + 10.dp))
                }
            }
        }

        Column(Modifier.offset(y = height * 0.835f).padding(horizontal = 24.dp)) {
            if (rings != null) {
                Text(
                    text = "Rings ${dayPhrase(rings, clock, zoneId)}${TimeFormatting.spellCountdown(rings, clock)}",
                    style = Klok.type.heading,
                    color = Color.White,
                    modifier = Modifier.testTag(TestTags.ALARM_SHEET_RINGS_IN_TEXT),
                )
                val place = Place.of(settings, zoneId, rings)
                val morning = remember(stage.moment) { stage.moment?.morning() }
                val sunrise = remember(place, rings / 86_400_000L) { if (place.isKnown) sunriseMillis(rings, place, zoneId) else null }
                val sky = listOfNotNull(
                    morning?.weather,
                    // Only news to someone who will be up before it.
                    sunrise?.takeIf { it > rings }?.let {
                        "Sunrise ${TimeFormatting.formatTime(Instant.ofEpochMilli(it).atZone(zoneId).toLocalTime(), use24Hour)}"
                    },
                ).joinToString("   ")
                if (sky.isNotEmpty()) Text(sky, style = Klok.type.body, color = Color.White)
            }
        }
    }
}

private fun dayPhrase(rings: Long, now: Long, zone: ZoneId): String = when (val day = TimeFormatting.dayName(rings, now, zone)) {
    "Today", "Tomorrow" -> ""
    else -> "$day, "
}

/** Touch to step, hold to run. */
@Composable
private fun TimeArrow(icon: ImageVector, description: String, onStep: () -> Unit, modifier: Modifier) {
    Box(modifier.size(56.dp, 52.dp).repeatWhileHeld(description, onStep), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(44.dp, 40.dp).clip(PlateShape).background(GlassTint).border(1.dp, GlassRim, PlateShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
    }
}

@Composable
private fun TimePart(
    name: String,
    value: Int,
    range: IntRange,
    travel: Dp,
    onStep: (Int) -> Unit,
    modifier: Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val step by rememberUpdatedState(onStep)
    val current by rememberUpdatedState(value)
    Box(
        modifier
            .pointerInput(travel) {
                val unit = travel.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var moved = 0f
                    val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        moved = over
                    }
                    if (start == null) return@awaitEachGesture
                    var steps = 0
                    verticalDrag(start.id) { change ->
                        moved += change.position.y - change.previousPosition.y
                        change.consume()
                        val now = (-moved / unit).roundToInt()
                        if (now != steps) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            step(now - steps)
                            steps = now
                        }
                    }
                }
            }
            .semantics {
                contentDescription = name
                stateDescription = "$value"
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), range.last - 1)
                setProgress { goal ->
                    step(goal.roundToInt().coerceIn(range) - current)
                    true
                }
            },
    )
}

@Composable
private fun SoundAndSnooze(
    unfolded: String?,
    onUnfold: (String) -> Unit,
    group: AlarmGroup?,
    settings: AppSettings,
    soundPreviewer: AlarmSoundPreviewer?,
    vibrationPreviewer: VibrationPreviewer?,
    sound: String?, onSound: (String?) -> Unit,
    vibrate: Boolean?, onVibrate: (Boolean?) -> Unit,
    pattern: VibrationPattern?, onPattern: (VibrationPattern?) -> Unit,
    snooze: Int?, onSnooze: (Int?) -> Unit,
    ramp: Int?, onRamp: (Int?) -> Unit,
    grows: Boolean?, onGrows: (Boolean?) -> Unit,
    volumeStart: Int?, onVolumeStart: (Int?) -> Unit,
    volumePeak: Int?, onVolumePeak: (Int?) -> Unit,
    speaks: Boolean?, onSpeaks: (Boolean?) -> Unit,
) {
    val idle = remember { MutableStateFlow(false) }
    val previewing by (soundPreviewer?.isPreviewing ?: idle).collectAsStateWithLifecycle()
    val effectiveSound = sound ?: group?.defaultSoundUri
    val silent = RingtoneUtils.isSilent(effectiveSound)
    val soundName = rememberSoundDisplayName(effectiveSound)
    val vibrates = vibrate ?: group?.defaultVibrate ?: true
    val growing = grows ?: group?.progressiveVolumeEnabled ?: true
    val start = (volumeStart ?: group?.progressiveStartPercent ?: 20).coerceIn(5, 95)
    val peak = (volumePeak ?: group?.progressiveMaxPercent ?: 90).coerceIn(maxOf(10, start), 100)
    val seconds = ramp ?: group?.defaultCrescendoSeconds ?: 30
    val speaking = speaks ?: group?.spokenTimeEnabled ?: settings.spokenTimeEnabled
    val groupSnooze = group?.defaultSnoozeMinutes ?: 9

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onSound(RingtoneUtils.parseRingtonePickerResult(result.data))
    }

    Column {
        ValueRow(
            if (silent) KlokIcons.Mute else KlokIcons.Volume, "Sound", { onUnfold("sound") },
            value = if (silent) "Silent" else soundName, unfolded = unfolded == "sound",
        )
        AnimatedVisibility(unfolded == "sound") {
            Column(Modifier.padding(start = 38.dp, bottom = 12.dp)) {
                SettingRow(
                    title = "Choose sound",
                    onClick = {
                        runCatching { picker.launch(RingtoneUtils.buildAlarmRingtonePickerIntent(effectiveSound, "Alarm sound")) }
                    },
                    modifier = Modifier.testTag(TestTags.ALARM_EDITOR_SOUND_BUTTON),
                )
                SwitchRow("Silent", silent, { makeSilent ->
                    onSound(
                        when {
                            makeSilent -> RingtoneUtils.SILENT_URI
                            // The group itself is silent, so this alarm needs a sound of its own.
                            RingtoneUtils.isSilent(group?.defaultSoundUri) ->
                                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString()
                            else -> null
                        },
                    )
                })
                if (!silent) {
                    ProgressiveVolumeSection(
                        enabled = growing,
                        startPercent = start,
                        maxPercent = peak,
                        rampSeconds = seconds,
                        onEnabledChange = {
                            onGrows(it)
                            if (it && seconds <= 0) onRamp(30)
                        },
                        onStartPercentChange = onVolumeStart,
                        onMaxPercentChange = onVolumePeak,
                        onRampSecondsChange = onRamp,
                        isPreviewing = previewing,
                        onTogglePreview = soundPreviewer?.let { previewer ->
                            {
                                if (previewing) previewer.stopPreview() else previewer.startPreview(effectiveSound, growing, start, peak)
                            }
                        },
                    )
                    SwitchRow("Say the time", speaking, {
                        onSpeaks(it.takeIf { value -> value != (group?.spokenTimeEnabled ?: false) })
                    })
                }
            }
        }
        val patternShown = pattern ?: group?.vibrationPattern ?: settings.defaultVibrationPattern
        ValueRow(
            KlokIcons.Vibrate, "Vibration", { onUnfold("vibration") },
            value = if (vibrates) patternShown.displayName else "Off", unfolded = unfolded == "vibration",
        )
        AnimatedVisibility(unfolded == "vibration") {
            Choice(
                options = listOf<Pair<VibrationPattern?, String>>(null to "Off") + VibrationPattern.entries.map { it to it.displayName },
                selected = patternShown.takeIf { vibrates },
                onSelect = { chosen ->
                    onVibrate((chosen != null).takeIf { it != (group?.defaultVibrate ?: true) })
                    if (chosen != null) {
                        onPattern(chosen.takeIf { it != (group?.vibrationPattern ?: settings.defaultVibrationPattern) })
                        vibrationPreviewer?.preview(chosen)
                    }
                },
                itemTestTag = { TestTags.vibrationPatternChip(it?.name ?: "OFF") },
                modifier = Modifier.padding(start = 38.dp, bottom = 16.dp),
            )
        }
        ValueRow(
            KlokIcons.Snooze, "Snooze", { onUnfold("snooze") },
            value = "${snooze ?: groupSnooze} min", unfolded = unfolded == "snooze",
        )
        AnimatedVisibility(unfolded == "snooze") {
            Choice(
                options = listOf(5, 9, 10, 15).map { it to "$it min" },
                selected = snooze ?: groupSnooze,
                onSelect = { onSnooze(it.takeIf { value -> value != groupSnooze }) },
                modifier = Modifier.padding(start = 38.dp, bottom = 16.dp),
            )
        }
    }
}
