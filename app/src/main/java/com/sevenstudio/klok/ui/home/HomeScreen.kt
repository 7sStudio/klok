package com.sevenstudio.klok.ui.home

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.EarlyMornings
import com.sevenstudio.klok.model.GroupPreset
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.RepeatSchedule
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.ui.common.GroupMark
import com.sevenstudio.klok.system.AddToPhone
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.editor.PresetCard
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.GlassCard
import com.sevenstudio.klok.ui.kit.IconPlate
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.Notice
import com.sevenstudio.klok.ui.kit.PlateShape
import com.sevenstudio.klok.ui.kit.KlokSwitch
import com.sevenstudio.klok.ui.kit.SideScrollRow
import com.sevenstudio.klok.ui.kit.SwipeToDelete
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.scene.InkText
import com.sevenstudio.klok.ui.scene.LocalSceneStage
import com.sevenstudio.klok.ui.scene.Place
import com.sevenstudio.klok.ui.scene.SkyMoment
import com.sevenstudio.klok.ui.scene.StatusBarVeil
import com.sevenstudio.klok.ui.scene.leavesWithScroll
import com.sevenstudio.klok.ui.scene.stageHeight
import com.sevenstudio.klok.ui.theme.Klok
import com.sevenstudio.klok.ui.theme.LocalKlokColors
import com.sevenstudio.klok.ui.theme.landscapeColors
import com.sevenstudio.klok.ui.theme.toAccentPalette
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** What the alarm editor is open for. */
internal data class EditorTarget(
    val groupId: Long,
    val existing: AlarmItem?,
    val isStandalone: Boolean,
)

/** The home screen wears the colours of the morning it shows, sheets and dialogs included. */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onCreateGroup: () -> Unit,
    onEditGroup: (Long) -> Unit,
    onOpenSequence: (Long?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    openQuickAlarmTrigger: Int = 0,
) {
    val stage = LocalSceneStage.current
    // Changing all colours composes the whole page anew. What can be seen of them follows the sky by itself,
    // while drawing (see Modifier.pageTint), so the rest can wait until everything has come to rest.
    var floor by remember { mutableStateOf(stage.lit?.floor ?: stage.floor) }
    LaunchedEffect(stage) {
        snapshotFlow { stage.lit?.floor.takeIf { stage.dressed >= 1f } }.filterNotNull().collect { floor = it }
    }
    val colors = remember(floor) { landscapeColors(floor) }
    CompositionLocalProvider(LocalKlokColors provides colors, LocalContentColor provides colors.ink) {
        HomeContent(
            viewModel, onCreateGroup, onEditGroup, onOpenSequence, onOpenSettings, onOpenRingingScreen, openQuickAlarmTrigger,
        )
    }
}

@Composable
private fun HomeContent(
    viewModel: HomeViewModel,
    onCreateGroup: () -> Unit,
    onEditGroup: (Long) -> Unit,
    onOpenSequence: (Long?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
    openQuickAlarmTrigger: Int = 0,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    val context = LocalContext.current
    val use24Hour = uiState.settings.use24HourFormat ?: DateFormat.is24HourFormat(context)

    // Kept here, so that closing the editor returns to the same place on the page.
    val list = rememberLazyListState()
    var editor by remember { mutableStateOf<EditorTarget?>(null) }
    var openAlarm by remember { mutableStateOf<AlarmItem?>(null) }
    var openGroupId by remember { mutableStateOf<Long?>(null) }
    var pausing by remember { mutableStateOf<GroupWithAlarms?>(null) }
    var deleting by remember { mutableStateOf<GroupWithAlarms?>(null) }
    var handledTrigger by remember { mutableIntStateOf(0) }

    fun newAlarm() {
        editor = EditorTarget(uiState.standaloneGroup?.group?.id ?: 0L, existing = null, isStandalone = true)
    }

    LaunchedEffect(openQuickAlarmTrigger) {
        if (openQuickAlarmTrigger > handledTrigger) {
            handledTrigger = openQuickAlarmTrigger
            newAlarm()
        }
    }

    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshClockAndReliability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        // The latest word replaces the one before: "Undo" must always mean what was done last.
        viewModel.snackbarEvents.collectLatest { event ->
            val result = messages.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && event.action != null) {
                viewModel.performSnackbarAction(event.action)
            }
        }
    }

    val flight = rememberHeaderFlight(list, isCurrent = editor == null)
    BoxWithConstraints(Modifier.fillMaxSize().testTag(TestTags.HOME_SCREEN)) {
        val window = stageHeight(maxHeight)
        Crossfade(targetState = editor, animationSpec = tween(220), label = "editor") { target ->
            if (target != null) {
                AlarmEditor(
                    target = target,
                    isCurrent = target == editor,
                    windowHeight = window,
                    groups = uiState.allRegularGroups,
                    settings = uiState.settings,
                    forecast = uiState.forecast,
                    zoneId = uiState.zoneId,
                    use24Hour = use24Hour,
                    now = viewModel.currentLocalTime(),
                    soundPreviewer = viewModel.soundPreviewer,
                    vibrationPreviewer = viewModel.vibrationPreviewer,
                    onClose = { editor = null },
                    onSave = { alarm ->
                        editor = null
                        if (alarm.groupId <= 0L) {
                            viewModel.addStandaloneAlarm(alarm)
                        } else {
                            viewModel.saveAlarm(alarm, previousGroupId = target.existing?.groupId)
                        }
                    },
                    onDelete = { alarm ->
                        editor = null
                        viewModel.deleteAlarm(alarm, TimeFormatting.formatTime(alarm.localTime, use24Hour), target.isStandalone)
                    },
                )
            } else {
                Overview(
                    uiState = uiState,
                    viewModel = viewModel,
                    list = list,
                    flight = flight,
                    isCurrent = editor == null,
                    windowHeight = window,
                    use24Hour = use24Hour,
                    messages = messages,
                    onNewAlarm = ::newAlarm,
                    onNewGroup = onCreateGroup,
                    onAddToGroup = { editor = EditorTarget(it, existing = null, isStandalone = false) },
                    onOpenAlarm = { openAlarm = it },
                    onOpenGroup = { openGroupId = it },
                    onOpenSettings = onOpenSettings,
                    onOpenRingingScreen = onOpenRingingScreen,
                )
            }
        }
    }

    // Under the header nothing passes, so there is nothing to veil.
    StatusBarVeil(LocalSceneStage.current) { if (editor == null && flight.isOut) 1f - flight.way.value.coerceIn(0f, 1f) else 1f }
    AnimatedVisibility(editor == null, enter = fadeIn(tween(220)), exit = fadeOut(tween(120))) {
        NextAlarmHeader(uiState, flight, isCurrent = editor == null) { scope.launch { list.animateScrollToItem(0) } }
    }

    openAlarm?.let { alarm ->
        val isStandalone = alarm.groupId == uiState.standaloneGroup?.group?.id
        val timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour)
        // The list is live: show the alarm as it is now, not as it was when opened.
        val live = (uiState.allRegularGroups.flatMap { it.alarms } + uiState.standaloneAlarms).find { it.id == alarm.id } ?: alarm
        AlarmSheet(
            alarm = live,
            groupName = uiState.allRegularGroups.find { it.group.id == alarm.groupId }?.group?.name,
            moveTargets = (uiState.allRegularGroups + listOfNotNull(uiState.standaloneGroup))
                .map { it.group }.filter { it.id != alarm.groupId },
            now = uiState.nowEpochMillis,
            timeLabel = timeLabel,
            use24Hour = use24Hour,
            onDismiss = { openAlarm = null },
            onTime = { viewModel.changeAlarmTime(live, it, use24Hour) },
            onToggle = { viewModel.setAlarmEnabled(alarm.id, it) },
            onChange = { editor = EditorTarget(it.groupId, it, isStandalone) },
            onSkipNext = { skip ->
                if (skip) viewModel.skipNextAlarm(alarm.id, timeLabel) else viewModel.clearAlarmSkip(alarm.id)
            },
            onMove = { group ->
                viewModel.moveAlarmToGroup(alarm.id, group.id, timeLabel, if (group.isStandalone) "single alarms" else group.name)
            },
            onDelete = { viewModel.deleteAlarm(it, timeLabel, isStandalone) },
        )
    }

    uiState.allRegularGroups.find { it.group.id == openGroupId }?.let { opened ->
        val id = opened.group.id
        val name = opened.group.name
        val order = uiState.allRegularGroups.map { it.group.id }
        GroupSheet(
            opened = opened,
            now = uiState.nowEpochMillis,
            canMoveUp = order.first() != id,
            canMoveDown = order.last() != id,
            onDismiss = { openGroupId = null },
            onEdit = { onEditGroup(id) },
            onAddSeveral = { onOpenSequence(id) },
            onShift = { viewModel.shiftGroupAlarms(id, name, it) },
            onSkipToday = { viewModel.skipRemainingInGroupToday(id, name) },
            onResume = { viewModel.clearGroupSkip(id, name) },
            onPause = { pausing = opened },
            onMoveUp = { viewModel.moveGroupUp(id) },
            onMoveDown = { viewModel.moveGroupDown(id) },
            onAddWidget = { scope.launch { AddToPhone.groupWidget(context, id) } },
            onDuplicate = { viewModel.duplicateGroup(id, name) },
            onDelete = { deleting = opened },
        )
    }

    pausing?.let { group ->
        PauseDialog(
            zoneId = uiState.zoneId,
            onDismiss = { pausing = null },
            onConfirm = { until ->
                pausing = null
                viewModel.pauseGroupUntil(group.group.id, group.group.name, until)
            },
        )
    }

    deleting?.let { group ->
        DeleteGroupDialog(
            name = group.group.name,
            alarmCount = group.totalAlarmCount,
            onDismiss = { deleting = null },
            onDelete = {
                deleting = null
                viewModel.deleteGroup(group)
            },
        )
    }
}

@Composable
private fun Overview(
    uiState: HomeUiState,
    viewModel: HomeViewModel,
    list: LazyListState,
    flight: HeaderFlight,
    isCurrent: Boolean,
    windowHeight: Dp,
    use24Hour: Boolean,
    messages: SnackbarHostState,
    onNewAlarm: () -> Unit,
    onNewGroup: () -> Unit,
    onAddToGroup: (Long) -> Unit,
    onOpenAlarm: (AlarmItem) -> Unit,
    onOpenGroup: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRingingScreen: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val stage = LocalSceneStage.current
    val next = uiState.nextAlarm
    val trigger = next?.nextTriggerEpochMillis
    val status = uiState.reliabilityStatus
    // Cards know the minute, not the millisecond: that would be news to every one of them each time.
    val minute = uiState.nowEpochMillis / 60_000L * 60_000L
    val singleSchedule = uiState.standaloneGroup?.group?.defaultSchedule

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refreshClockAndReliability()
    }

    if (isCurrent && uiState.isLoaded) {
        // Without an alarm the window shows the present, a few minutes at a time.
        val present = if (trigger == null) uiState.nowEpochMillis / 300_000L else 0L
        LaunchedEffect(trigger, present, uiState.forecast, uiState.settings, use24Hour) {
            val at = trigger ?: uiState.nowEpochMillis
            stage.time = trigger?.let {
                TimeFormatting.formatTimeParts(Instant.ofEpochMilli(it).atZone(uiState.zoneId).toLocalTime(), use24Hour)
            }
            stage.moment = SkyMoment(at, Place.of(uiState.settings, uiState.zoneId, at), uiState.forecast)
        }
        LaunchedEffect(list) {
            snapshotFlow { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 1e6f }
                .collect { stage.scroll = it }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fadesUnderHeader(flight).fillMaxSize().testTag(TestTags.HOME_LIST),
            contentPadding = PaddingValues(
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (dockIsStacked()) 178.dp else 110.dp,
            ),
        ) {
            item(key = "window") {
                Window(uiState, flight, windowHeight, use24Hour, onOpenSettings) { group ->
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    viewModel.skipRemainingInGroupToday(group.group.id, group.group.name)
                }
            }

            (uiState.ringingState as? RingingState.Ringing)?.let { ringing ->
                item(key = "ringing") {
                    OnGround {
                        Notice(
                            title = "Ringing now",
                            body = TimeFormatting.formatTime(ringing.payload.scheduledHour, ringing.payload.scheduledMinute, use24Hour) +
                                ringing.payload.groupName.let { if (it.isBlank()) "" else ", $it" },
                            urgent = true,
                            modifier = Modifier.testTag(TestTags.RINGING_BANNER),
                        ) { WordButton("Open", onOpenRingingScreen, color = Klok.colors.onAlert) }
                    }
                }
            }
            if (uiState.hasAnyArmedAlarms && status.hasCriticalIssues) {
                item(key = "critical") {
                    OnGround {
                        CriticalPermissionNotice(
                            status = status,
                            onFixNotifications = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            onOpenSettings = onOpenSettings,
                        )
                    }
                }
            }
            // Offered once there is something to wake up to, and never on top of a missing critical permission.
            if (uiState.hasAnyArmedAlarms &&
                (status.nextAlarmWillBeMuted || (status.shouldOfferTotalSilence && !status.hasCriticalIssues))
            ) {
                item(key = "total_silence") {
                    OnGround {
                        TotalSilenceCard(
                            nextAlarmMuted = status.nextAlarmWillBeMuted,
                            onAllow = {
                                runCatching { context.startActivity(viewModel.totalSilenceSettingsIntent()) }
                                    .onFailure { onOpenSettings() }
                            },
                            onNotNow = viewModel::dismissTotalSilenceOffer,
                            blockedByAndroid = status.needsRestrictedSettingsHelp,
                            onOpenAppInfo = { runCatching { context.startActivity(viewModel.appInfoIntent()) } },
                        )
                    }
                }
            }

            if (uiState.standaloneAlarms.isNotEmpty()) {
                item(key = "single") {
                    OnGround(top = 6.dp, bottom = 6.dp) {
                        GlassCard {
                            Text(
                                "Single alarms",
                                style = Klok.type.heading,
                                modifier = Modifier.testTag(TestTags.QUICK_ALARMS_SECTION),
                            )
                            for (alarm in uiState.standaloneAlarms) {
                                key(alarm.id) {
                                    SingleAlarmRow(
                                        alarm = alarm,
                                        use24Hour = use24Hour,
                                        now = minute,
                                        zoneId = uiState.zoneId,
                                        usual = singleSchedule,
                                        onOpen = { onOpenAlarm(alarm) },
                                        onToggle = { viewModel.setAlarmEnabled(alarm.id, it) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(uiState.allRegularGroups, key = { "group_${it.group.id}" }) { group ->
                OnGround(Modifier.animateItem(), top = 6.dp, bottom = 6.dp) {
                    SwipeToDelete("Delete ${group.group.name}", onDelete = { viewModel.deleteGroup(group) }) { GroupBoard(
                        opened = group,
                        nextAlarmId = next?.alarm?.id?.takeIf { next.group.id == group.group.id },
                        use24Hour = use24Hour,
                        now = minute,
                        zoneId = uiState.zoneId,
                        onOpenGroup = { onOpenGroup(group.group.id) },
                        onToggleGroup = { on ->
                            if (on && !status.notificationsEnabled) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            viewModel.setGroupEnabled(group.group.id, on, use24Hour)
                        },
                        onResume = { viewModel.clearGroupSkip(group.group.id, group.group.name) },
                        onOpenAlarm = onOpenAlarm,
                        onToggleAlarm = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.setAlarmEnabled(it.id, !it.isEnabled)
                        },
                        onAdd = { onAddToGroup(group.group.id) },
                    ) }
                }
            }
            if (uiState.isLoaded && !uiState.hasAnyContent) {
                item(key = "start") {
                    OnGround(top = 16.dp) {
                        Column(Modifier.testTag(TestTags.EMPTY_STATE)) {
                            Text("Quick start", style = Klok.type.heading)
                            Spacer(Modifier.height(12.dp))
                            SideScrollRow(margin = 16.dp) {
                                for (preset in GroupPreset.entries) PresetCard(preset) { viewModel.createGroupFromPreset(preset) }
                            }
                        }
                    }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            MessageHost(messages)
            Dock(onNewAlarm, onNewGroup)
        }
    }
}

/** The part of the page that floats over the landscape. */
@Composable
private fun Window(
    uiState: HomeUiState,
    flight: HeaderFlight,
    height: Dp,
    use24Hour: Boolean,
    onOpenSettings: () -> Unit,
    onSkipRest: (GroupWithAlarms) -> Unit,
) {
    val stage = LocalSceneStage.current
    val next = uiState.nextAlarm
    val trigger = next?.nextTriggerEpochMillis
    // The page may begin before the picture ends: by then they are the same colour.
    Box(Modifier.fillMaxWidth().height(height * 0.885f).testTag(TestTags.NEXT_ALARM_HERO_CARD)) {
        Column(
            Modifier
                .leavesWithScroll(stage)
                .makesWayFor(flight)
                .statusBarsPadding()
                .padding(start = 24.dp, end = 76.dp, top = 14.dp),
        ) {
            if (uiState.isLoaded) {
                val heading = if (trigger != null) {
                    "Rings " + TimeFormatting.dayName(trigger, uiState.nowEpochMillis, uiState.zoneId)
                        .let { if (it == "Today" || it == "Tomorrow") it.lowercase() else it }
                } else {
                    if (uiState.hasAnyContent) "All alarms off" else "No alarms yet"
                }
                val body = when {
                    trigger != null -> TimeFormatting.spellCountdown(trigger, uiState.nowEpochMillis)
                    uiState.hasAnyContent -> "Nothing will wake you"
                    else -> "Add one, or pick a start below"
                }
                Crossfade(targetState = heading to body, animationSpec = tween(180), label = "heading") { (title, note) ->
                    Column {
                        InkText(title, style = Klok.type.page, color = { stage.ink })
                        InkText(note, style = Klok.type.body, color = { stage.ink }, modifier = if (trigger != null) Modifier.testTag(TestTags.HERO_COUNTDOWN_TEXT) else Modifier)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd).leavesWithScroll(stage).makesWayFor(flight).statusBarsPadding().padding(top = 10.dp, end = 16.dp)) {
            IconPlate(
                icon = KlokIcons.Settings,
                description = if (uiState.reliabilityStatus.isFullyHealthy) "Settings" else "Settings, needs attention",
                onClick = onOpenSettings,
                glass = true,
                modifier = Modifier.testTag(TestTags.HOME_SETTINGS_BUTTON),
            )
            if (!uiState.reliabilityStatus.isFullyHealthy) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(Klok.colors.alert),
                )
            }
        }
        if (next != null && trigger != null) {
            val time = Instant.ofEpochMilli(trigger).atZone(uiState.zoneId).toLocalTime()
            val spoken = "Next alarm ${TimeFormatting.formatTime(time, use24Hour)}"
            // The figures themselves are part of the picture.
            Box(Modifier.fillMaxWidth().offset(y = height * 0.37f).height(height * 0.27f).semantics { contentDescription = spoken })

            // The moment follows a frame later; until then its weather would be that of another hour.
            val morning = remember(stage.moment, trigger) { stage.moment?.takeIf { it.epochMillis == trigger }?.morning() }
            val early = earlyNote(next, uiState)
            Column(
                modifier = Modifier.offset(y = height * if (early == null) 0.755f else 0.73f).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                // No need to name a group that is the very next thing on the page.
                val isRightBelow = uiState.standaloneAlarms.isEmpty() && uiState.allRegularGroups.firstOrNull()?.group?.id == next.group.id
                val name = when {
                    next.group.isStandalone -> next.alarm.label
                    isRightBelow -> ""
                    else -> next.group.name
                }
                if (name.isNotBlank()) {
                    Text(name, style = Klok.type.heading, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                morning?.weather?.let { Text(it, style = Klok.type.body, color = Color.White) }
                early?.let {
                    Text(it, style = Klok.type.body, color = Color.White, modifier = Modifier.testTag(TestTags.HERO_EARLY_NOTE))
                }
            }
            val rest = uiState.awakeCandidateGroup
            if (rest != null && rest.hasUpcomingToday) {
                KlokButton(
                    text = "Skip today",
                    icon = KlokIcons.Skip,
                    onClick = { onSkipRest(rest) },
                    kind = ButtonKind.GLASS,
                    height = 48.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = height * 0.765f)
                        .padding(end = 24.dp)
                        .testTag(TestTags.HERO_AWAKE_SKIP_BUTTON),
                )
            }
        } else if (uiState.isLoaded) {
            // The word itself is part of the picture, which shows the present.
            Box(Modifier.fillMaxWidth().offset(y = height * 0.37f).height(height * 0.27f).semantics { contentDescription = "No alarm is on" })
            val weather = remember(stage.moment) { stage.moment?.morning()?.weather }
            weather?.let {
                Text("Now: $it", style = Klok.type.body, color = Color.White, modifier = Modifier.offset(y = height * 0.755f).padding(horizontal = 24.dp))
            }
        }
    }
}

/** "15 min earlier: snow", when the time in the picture is not the one the alarm is set for. */
private fun earlyNote(next: AlarmWithGroup, uiState: HomeUiState): String? {
    val trigger = next.nextTriggerEpochMillis ?: return null
    if (trigger == next.alarm.snoozedUntilEpochMillis) return null
    val rings = Instant.ofEpochMilli(trigger).atZone(uiState.zoneId).toLocalTime()
    val minutes = Math.floorMod(next.alarm.totalMinutesOfDay - (rings.hour * 60 + rings.minute), 24 * 60)
    if (minutes == 0 || minutes != uiState.settings.weatherEarlyMinutes) return null
    val reason = EarlyMornings(days = EarlyMornings.badDays(uiState.forecast?.hourly.orEmpty(), uiState.zoneId)).reasonAt(trigger, uiState.zoneId)
    return if (reason.isBlank()) "$minutes min earlier" else "$minutes min earlier: $reason"
}

/** A stretch of the page below the landscape. */
@Composable
private fun OnGround(
    modifier: Modifier = Modifier,
    top: Dp = 8.dp,
    bottom: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top, bottom = bottom),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth()) { content() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupBoard(
    opened: GroupWithAlarms,
    nextAlarmId: Long?,
    use24Hour: Boolean,
    now: Long,
    zoneId: ZoneId,
    onOpenGroup: () -> Unit,
    onToggleGroup: (Boolean) -> Unit,
    onResume: () -> Unit,
    onOpenAlarm: (AlarmItem) -> Unit,
    onToggleAlarm: (AlarmItem) -> Unit,
    onAdd: () -> Unit,
) {
    val group = opened.group
    val paused = group.isEnabled && group.isSkippedAt(now)
    val rings = group.isEnabled && !paused
    GlassCard(Modifier.testTag(TestTags.groupCard(group.id))) {
        val trigger = opened.nextTriggerEpochMillis
        val status = if (paused) {
            TimeFormatting.formatResumeLabel(trigger, group.skippedUntilEpochMillis, now, zoneId)
        } else {
            group.defaultSchedule.shortLabel()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier
                    .weight(1f)
                    .offset(x = (-8).dp)
                    .clip(PlateShape)
                    .combinedClickable(
                        onClickLabel = "Options for ${group.name}",
                        role = Role.Button,
                        onLongClickLabel = "Options for ${group.name}",
                        onLongClick = onOpenGroup,
                        onClick = onOpenGroup,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag(TestTags.groupMenuButton(group.id)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GroupMark(group.icon, group.customEmoji, group.color, Modifier.padding(end = 10.dp), enabled = rings)
                Column(Modifier.weight(1f, fill = false)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = group.name,
                            style = Klok.type.heading,
                            color = if (group.isEnabled) Klok.colors.ink else Klok.colors.dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            KlokIcons.Next, null, tint = Klok.colors.dim,
                            modifier = Modifier.padding(start = 5.dp, top = 2.dp).size(18.dp),
                        )
                    }
                    Text(status, style = Klok.type.note, color = Klok.colors.dim)
                }
            }
            if (paused) WordButton("Resume", onResume, Modifier.testTag(TestTags.groupResumeButton(group.id)))
            AddTimeButton("Add a time to ${group.name}", onAdd, Modifier.testTag(TestTags.groupAddAlarmButton(group.id)))
            KlokSwitch(
                checked = group.isEnabled,
                onCheckedChange = onToggleGroup,
                description = group.name,
                muted = paused,
                modifier = Modifier.testTag(TestTags.groupMasterSwitch(group.id)),
            )
        }
        Spacer(Modifier.height(8.dp))
        Timetable(
            alarms = opened.alarms,
            hourColor = group.color.toAccentPalette(Klok.colors.isDark).accent,
            use24Hour = use24Hour,
            nowEpochMillis = now,
            zoneId = zoneId,
            groupRings = rings,
            nextAlarmId = nextAlarmId,
            onOpen = onOpenAlarm,
            onToggle = onToggleAlarm,
        )
    }
}

/** Stands with the group's name and switch, so that it cannot be taken for part of its last time. */
@Composable
private fun AddTimeButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(KlokIcons.Add, null, tint = Klok.colors.ink, modifier = Modifier.size(19.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SingleAlarmRow(
    alarm: AlarmItem,
    use24Hour: Boolean,
    now: Long,
    zoneId: ZoneId,
    /** When single alarms ring unless they say otherwise. */
    usual: RepeatSchedule?,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val parts = TimeFormatting.formatTimeParts(alarm.localTime, use24Hour)
    val skipped = alarm.isSkippedAt(now)
    val ink = if (alarm.isEnabled && !skipped) Klok.colors.ink else Klok.colors.dim
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PlateShape)
            .combinedClickable(onClick = onOpen, onLongClick = { onToggle(!alarm.isEnabled) })
            .padding(vertical = 6.dp)
            .testTag(TestTags.alarmRow(alarm.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(parts.clockText, style = Klok.type.time, color = ink, fontWeight = FontWeight(if (alarm.isEnabled) 600 else 400))
                parts.meridiem?.let {
                    Text(it, style = Klok.type.body, color = ink, modifier = Modifier.padding(start = 5.dp, bottom = 5.dp))
                }
            }
            val snoozed = alarm.snoozedUntilEpochMillis?.takeIf { alarm.isSnoozedAt(now) }
            val note = listOfNotNull(
                alarm.label.ifBlank { null },
                (alarm.scheduleOverride ?: usual)?.shortLabel(),
                if (skipped) "skipped once" else null,
                snoozed?.let {
                    "snoozed until ${TimeFormatting.formatTime(Instant.ofEpochMilli(it).atZone(zoneId).toLocalTime(), use24Hour)}"
                },
            ).joinToString(", ")
            Text(note, style = Klok.type.note, color = Klok.colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        KlokSwitch(
            checked = alarm.isEnabled,
            onCheckedChange = onToggle,
            description = "${parts.fullText} alarm",
            modifier = Modifier.testTag(TestTags.alarmSwitch(alarm.id)),
        )
    }
}

/** Side by side, enlarged lettering would cut both names short. */
@Composable
private fun dockIsStacked() = LocalDensity.current.fontScale > 1.15f

/** The two things one comes here to do. */
@Composable
private fun Dock(onNewAlarm: () -> Unit, onNewGroup: () -> Unit) {
    val stage = LocalSceneStage.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val floor = stage.floor
                drawRect(Brush.verticalGradient(0f to floor.copy(alpha = 0f), 0.35f to floor, 1f to floor))
            }
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val buttons = @Composable { each: Modifier ->
            KlokButton(
                text = "New alarm",
                icon = KlokIcons.NewAlarm,
                onClick = onNewAlarm,
                kind = ButtonKind.SUN,
                height = 58.dp,
                modifier = each.testTag(TestTags.FAB_NEW_ALARM),
            )
            KlokButton(
                text = "New group",
                icon = KlokIcons.NewGroup,
                onClick = onNewGroup,
                height = 58.dp,
                modifier = each.testTag(TestTags.FAB_NEW_GROUP),
            )
        }
        val gap = Arrangement.spacedBy(10.dp)
        if (dockIsStacked()) {
            Column(Modifier.widthIn(max = 560.dp), verticalArrangement = gap) { buttons(Modifier.fillMaxWidth()) }
        } else {
            Row(Modifier.widthIn(max = 560.dp), horizontalArrangement = gap) { buttons(Modifier.weight(1f)) }
        }
    }
}
