package com.sevenstudio.klok.ui.home

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sevenstudio.klok.R
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.AlarmItem
import com.sevenstudio.klok.model.AlarmWithGroup
import com.sevenstudio.klok.model.GroupWithAlarms
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.VibrationPattern
import com.sevenstudio.klok.model.WeatherSnapshot
import com.sevenstudio.klok.ui.common.GroupIconBadge
import com.sevenstudio.klok.ui.common.RingtoneUtils
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting
import com.sevenstudio.klok.ui.common.hasGroupVisualIcon
import com.sevenstudio.klok.ui.common.rememberSoundDisplayName
import com.sevenstudio.klok.ui.common.toVectorIcon
import com.sevenstudio.klok.ui.editor.AlarmOptionsBottomSheet
import com.sevenstudio.klok.ui.ringing.formatCompactLabel
import com.sevenstudio.klok.ui.theme.CadenceClockStyles
import com.sevenstudio.klok.ui.theme.LocalCadenceDarkTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

private data class AlarmSheetTarget(
    val groupId: Long,
    val existingAlarm: AlarmItem?,
    val isStandalone: Boolean = false,
    val initialExpandTimePicker: Boolean = false,
)

private data class MoveAlarmTarget(
    val alarm: AlarmItem,
    val isStandalone: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val use24Hour = uiState.settings.use24HourFormat ?: DateFormat.is24HourFormat(context)

    var alarmSheetTarget by remember { mutableStateOf<AlarmSheetTarget?>(null) }
    var moveAlarmTarget by remember { mutableStateOf<MoveAlarmTarget?>(null) }
    var shiftDialogGroup by remember { mutableStateOf<GroupWithAlarms?>(null) }
    var pauseDialogGroup by remember { mutableStateOf<GroupWithAlarms?>(null) }
    var deleteConfirmGroup by remember { mutableStateOf<GroupWithAlarms?>(null) }
    var fabMenuExpanded by remember { mutableStateOf(false) }
    var handledQuickAlarmTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(openQuickAlarmTrigger) {
        if (openQuickAlarmTrigger > handledQuickAlarmTrigger) {
            handledQuickAlarmTrigger = openQuickAlarmTrigger
            fabMenuExpanded = false
            alarmSheetTarget = AlarmSheetTarget(
                groupId = uiState.standaloneGroup?.group?.id ?: 0L,
                existingAlarm = null,
                isStandalone = true,
            )
        }
    }

    // Offered once the user has something to wake up to, and never on top of a missing critical permission.
    val showTotalSilenceCard = uiState.hasAnyArmedAlarms && uiState.reliabilityStatus.run {
        nextAlarmWillBeMuted || (shouldOfferTotalSilence && !hasCriticalIssues)
    }

    val lazyListState = rememberLazyListState()
    val localGroups = remember { mutableStateListOf<GroupWithAlarms>() }
    var draggingGroupId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragOrderChanged by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.groups, draggingGroupId) {
        if (draggingGroupId == null) {
            localGroups.clear()
            localGroups.addAll(uiState.groups)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshClockAndReliability()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshClockAndReliability()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                withDismissAction = true,
                duration = if (event.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && event.action != null) {
                viewModel.performSnackbarAction(event.action)
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.HOME_SCREEN),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Klok",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                },
                actions = {
                    if (uiState.hasAnyContent) {
                        IconButton(
                            onClick = { viewModel.toggleSearch() },
                            modifier = Modifier.testTag(TestTags.HOME_SEARCH_BUTTON),
                        ) {
                            Icon(
                                imageVector = if (uiState.isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (uiState.isSearchVisible) "Close search" else "Search groups",
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag(TestTags.HOME_SETTINGS_BUTTON),
                    ) {
                        BadgedBox(
                            badge = {
                                if (!uiState.reliabilityStatus.isFullyHealthy) {
                                    Badge(
                                        containerColor = if (uiState.reliabilityStatus.hasCriticalIssues) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                    )
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Reliability and settings",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(28.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                    dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        },
        floatingActionButton = {
            HomeSingleExpressiveFab(
                expanded = fabMenuExpanded,
                onToggleExpanded = { fabMenuExpanded = !fabMenuExpanded },
                onQuickAlarm = {
                    fabMenuExpanded = false
                    alarmSheetTarget = AlarmSheetTarget(
                        groupId = uiState.standaloneGroup?.group?.id ?: 0L,
                        existingAlarm = null,
                        isStandalone = true,
                    )
                },
                onNewGroup = {
                    fabMenuExpanded = false
                    onCreateGroup()
                },
                onQuickSequence = {
                    fabMenuExpanded = false
                    onOpenSequence(uiState.allRegularGroups.firstOrNull()?.group?.id)
                },
            )
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val listContentPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            top = innerPadding.calculateTopPadding() + 6.dp,
            bottom = innerPadding.calculateBottomPadding() + 104.dp,
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
        ) {
            val isWideScreen = maxWidth >= 600.dp

            val openQuickAlarmSheet = {
                alarmSheetTarget = AlarmSheetTarget(
                    groupId = uiState.standaloneGroup?.group?.id ?: 0L,
                    existingAlarm = null,
                    isStandalone = true,
                )
            }

            if (isWideScreen) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 340.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(TestTags.HOME_LIST),
                    contentPadding = listContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (uiState.isSearchVisible) {
                        item(key = "search_bar", span = { GridItemSpan(maxLineSpan) }) {
                            OutlinedTextField(
                                value = uiState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestTags.HOME_SEARCH_FIELD),
                                placeholder = { Text("Search groups or labels") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                            )
                        }
                    }

                    if (uiState.ringingState is RingingState.Ringing) {
                        val ringing = uiState.ringingState as RingingState.Ringing
                        item(key = "active_ringing_banner", span = { GridItemSpan(maxLineSpan) }) {
                            ActiveRingingBanner(
                                ringing = ringing,
                                use24Hour = use24Hour,
                                onOpen = onOpenRingingScreen,
                            )
                        }
                    }

                    if (uiState.hasAnyArmedAlarms && uiState.reliabilityStatus.hasCriticalIssues) {
                        item(key = "critical_permission_warning", span = { GridItemSpan(maxLineSpan) }) {
                            CriticalPermissionWarningBanner(
                                status = uiState.reliabilityStatus,
                                onFixNotifications = {
                                    if (!uiState.reliabilityStatus.notificationsEnabled) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onOpenSettings()
                                    }
                                },
                                onOpenSettings = onOpenSettings,
                            )
                        }
                    }

                    if (showTotalSilenceCard) {
                        item(key = "total_silence_card", span = { GridItemSpan(maxLineSpan) }) {
                            TotalSilenceCard(
                                nextAlarmMuted = uiState.reliabilityStatus.nextAlarmWillBeMuted,
                                onAllow = {
                                    runCatching { context.startActivity(viewModel.totalSilenceSettingsIntent()) }
                                        .onFailure { onOpenSettings() }
                                },
                                blockedByAndroid = uiState.reliabilityStatus.needsRestrictedSettingsHelp,
                                onOpenAppInfo = {
                                    runCatching { context.startActivity(viewModel.appInfoIntent()) }
                                },
                                onNotNow = viewModel::dismissTotalSilenceOffer,
                            )
                        }
                    }

                    val activeNextAlarm = uiState.nextAlarm
                    if (activeNextAlarm != null && activeNextAlarm.nextTriggerEpochMillis != null) {
                        item(key = "next_alarm_hero", span = { GridItemSpan(maxLineSpan) }) {
                            NextAlarmHeroHeader(
                                nextAlarm = activeNextAlarm,
                                triggerEpochMillis = activeNextAlarm.nextTriggerEpochMillis,
                                awakeCandidateGroup = uiState.awakeCandidateGroup,
                                weatherSnapshot = uiState.weatherSnapshot,
                                nowEpochMillis = uiState.nowEpochMillis,
                                zoneId = uiState.zoneId,
                                use24Hour = use24Hour,
                                onSkipRemainingToday = { group ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.skipRemainingInGroupToday(group.group.id, group.group.name)
                                },
                            )
                        }
                    }

                    if (uiState.isLoaded && !uiState.hasAnyContent) {
                        item(key = "empty_state", span = { GridItemSpan(maxLineSpan) }) {
                            EmptyGroupsSection(
                                onCreateAlarm = openQuickAlarmSheet,
                                modifier = Modifier.height(420.dp),
                            )
                        }
                    } else if (uiState.groups.isEmpty() && uiState.standaloneAlarms.isEmpty() && uiState.searchQuery.isNotBlank()) {
                        item(key = "search_empty", span = { GridItemSpan(maxLineSpan) }) {
                            SearchEmptyCard()
                        }
                    } else {
                        val standaloneGroup = uiState.standaloneGroup
                        if (standaloneGroup != null && uiState.standaloneAlarms.isNotEmpty()) {
                            item(key = "quick_alarms_lane", span = { GridItemSpan(maxLineSpan) }) {
                                QuickAlarmsCardSection(
                                    standaloneGroup = standaloneGroup,
                                    alarms = uiState.standaloneAlarms,
                                    nowEpochMillis = uiState.nowEpochMillis,
                                    zoneId = uiState.zoneId,
                                    use24Hour = use24Hour,
                                    onAddQuickAlarm = openQuickAlarmSheet,
                                    onToggleAlarm = { alarm, enabled ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setAlarmEnabled(alarm.id, enabled)
                                    },
                                    onEditAlarm = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(
                                            groupId = standaloneGroup.group.id,
                                            existingAlarm = alarm,
                                            isStandalone = true,
                                        )
                                    },
                                    onTapAlarmTime = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(
                                            groupId = standaloneGroup.group.id,
                                            existingAlarm = alarm,
                                            isStandalone = true,
                                            initialExpandTimePicker = true,
                                        )
                                    },
                                    onLongPressAlarm = { alarm ->
                                        moveAlarmTarget = MoveAlarmTarget(alarm = alarm, isStandalone = true)
                                    },
                                    onDeleteAlarm = { alarm ->
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.deleteAlarm(
                                            alarm = alarm,
                                            timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour),
                                            isStandalone = true,
                                        )
                                    },
                                )
                            }
                        }

                        if (localGroups.isNotEmpty()) {
                            item(key = "groups_section_header", span = { GridItemSpan(maxLineSpan) }) {
                                GroupsSectionHeader(
                                    armedCount = uiState.activeArmedGroupsCount,
                                    totalCount = localGroups.size,
                                )
                            }
                            val canReorder = !uiState.isSearchVisible && localGroups.size >= 2
                            gridItemsIndexed(
                                items = localGroups,
                                key = { _, gwa -> gwa.group.id },
                            ) { index, groupWithAlarms ->
                                val groupId = groupWithAlarms.group.id
                                AlarmGroupCard(
                                    groupWithAlarms = groupWithAlarms,
                                    isExpanded = groupId in uiState.expandedGroupIds,
                                    nowEpochMillis = uiState.nowEpochMillis,
                                    zoneId = uiState.zoneId,
                                    use24Hour = use24Hour,
                                    canMoveUp = canReorder && index > 0,
                                    canMoveDown = canReorder && index < localGroups.lastIndex,
                                    onMoveUp = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.moveGroupUp(groupId)
                                    },
                                    onMoveDown = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.moveGroupDown(groupId)
                                    },
                                    onToggleExpand = { viewModel.toggleGroupExpanded(groupId) },
                                    onMasterToggle = { enabled ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (enabled && !uiState.reliabilityStatus.notificationsEnabled) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                        viewModel.setGroupEnabled(groupId, enabled, use24Hour)
                                    },
                                    onAwakeSkipRemaining = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.skipRemainingInGroupToday(groupId, groupWithAlarms.group.name)
                                    },
                                    onResumeToday = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.clearGroupSkip(groupId, groupWithAlarms.group.name)
                                    },
                                    onEditGroup = { onEditGroup(groupId) },
                                    onShiftGroup = { shiftDialogGroup = groupWithAlarms },
                                    onPauseUntilDate = { pauseDialogGroup = groupWithAlarms },
                                    onDuplicateGroup = {
                                        viewModel.duplicateGroup(groupId, groupWithAlarms.group.name)
                                    },
                                    onRequestDeleteGroup = { deleteConfirmGroup = groupWithAlarms },
                                    onAddAlarm = {
                                        alarmSheetTarget = AlarmSheetTarget(groupId = groupId, existingAlarm = null)
                                    },
                                    onOpenSequence = { onOpenSequence(groupId) },
                                    onQuickBackup = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.addQuickBackupAlarm(groupId, groupWithAlarms.group.name)
                                    },
                                    onToggleAlarm = { alarm, enabled ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setAlarmEnabled(alarm.id, enabled)
                                    },
                                    onEditAlarm = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(groupId = groupId, existingAlarm = alarm)
                                    },
                                    onTapAlarmTime = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(
                                            groupId = groupId,
                                            existingAlarm = alarm,
                                            initialExpandTimePicker = true,
                                        )
                                    },
                                    onLongPressAlarm = { alarm ->
                                        moveAlarmTarget = MoveAlarmTarget(alarm = alarm, isStandalone = false)
                                    },
                                    onDeleteAlarm = { alarm ->
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.deleteAlarm(
                                            alarm = alarm,
                                            timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour),
                                            isStandalone = false,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(TestTags.HOME_LIST),
                    contentPadding = listContentPadding,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (uiState.isSearchVisible) {
                        item(key = "search_bar") {
                            OutlinedTextField(
                                value = uiState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TestTags.HOME_SEARCH_FIELD),
                                placeholder = { Text("Search groups or labels") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                            )
                        }
                    }

                    if (uiState.ringingState is RingingState.Ringing) {
                        val ringing = uiState.ringingState as RingingState.Ringing
                        item(key = "active_ringing_banner") {
                            ActiveRingingBanner(
                                ringing = ringing,
                                use24Hour = use24Hour,
                                onOpen = onOpenRingingScreen,
                            )
                        }
                    }

                    // Prominent inline warning card if user has armed alarms while a CRITICAL permission is missing
                    if (uiState.hasAnyArmedAlarms && uiState.reliabilityStatus.hasCriticalIssues) {
                        item(key = "critical_permission_warning") {
                            CriticalPermissionWarningBanner(
                                status = uiState.reliabilityStatus,
                                onFixNotifications = {
                                    if (!uiState.reliabilityStatus.notificationsEnabled) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onOpenSettings()
                                    }
                                },
                                onOpenSettings = onOpenSettings,
                            )
                        }
                    }

                    if (showTotalSilenceCard) {
                        item(key = "total_silence_card") {
                            TotalSilenceCard(
                                nextAlarmMuted = uiState.reliabilityStatus.nextAlarmWillBeMuted,
                                onAllow = {
                                    runCatching { context.startActivity(viewModel.totalSilenceSettingsIntent()) }
                                        .onFailure { onOpenSettings() }
                                },
                                blockedByAndroid = uiState.reliabilityStatus.needsRestrictedSettingsHelp,
                                onOpenAppInfo = {
                                    runCatching { context.startActivity(viewModel.appInfoIntent()) }
                                },
                                onNotNow = viewModel::dismissTotalSilenceOffer,
                            )
                        }
                    }

                    val activeNextAlarm = uiState.nextAlarm
                    if (activeNextAlarm != null && activeNextAlarm.nextTriggerEpochMillis != null) {
                        item(key = "next_alarm_hero") {
                            NextAlarmHeroHeader(
                                nextAlarm = activeNextAlarm,
                                triggerEpochMillis = activeNextAlarm.nextTriggerEpochMillis,
                                awakeCandidateGroup = uiState.awakeCandidateGroup,
                                weatherSnapshot = uiState.weatherSnapshot,
                                nowEpochMillis = uiState.nowEpochMillis,
                                zoneId = uiState.zoneId,
                                use24Hour = use24Hour,
                                onSkipRemainingToday = { group ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.skipRemainingInGroupToday(group.group.id, group.group.name)
                                },
                            )
                        }
                    }

                    if (uiState.isLoaded && !uiState.hasAnyContent) {
                        item(key = "empty_state") {
                            EmptyGroupsSection(
                                onCreateAlarm = openQuickAlarmSheet,
                                modifier = Modifier.fillParentMaxHeight(0.74f),
                            )
                        }
                    } else if (uiState.groups.isEmpty() && uiState.standaloneAlarms.isEmpty() && uiState.searchQuery.isNotBlank()) {
                        item(key = "search_empty") {
                            SearchEmptyCard()
                        }
                    } else {
                        // Dedicated Standalone Quick Alarms Lane (one borderless grouped container)
                        val standaloneGroup = uiState.standaloneGroup
                        if (standaloneGroup != null && uiState.standaloneAlarms.isNotEmpty()) {
                            item(key = "quick_alarms_lane") {
                                QuickAlarmsCardSection(
                                    standaloneGroup = standaloneGroup,
                                    alarms = uiState.standaloneAlarms,
                                    nowEpochMillis = uiState.nowEpochMillis,
                                    zoneId = uiState.zoneId,
                                    use24Hour = use24Hour,
                                    onAddQuickAlarm = openQuickAlarmSheet,
                                    onToggleAlarm = { alarm, enabled ->
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setAlarmEnabled(alarm.id, enabled)
                                    },
                                    onEditAlarm = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(
                                            groupId = standaloneGroup.group.id,
                                            existingAlarm = alarm,
                                            isStandalone = true,
                                        )
                                    },
                                    onTapAlarmTime = { alarm ->
                                        alarmSheetTarget = AlarmSheetTarget(
                                            groupId = standaloneGroup.group.id,
                                            existingAlarm = alarm,
                                            isStandalone = true,
                                            initialExpandTimePicker = true,
                                        )
                                    },
                                    onLongPressAlarm = { alarm ->
                                        moveAlarmTarget = MoveAlarmTarget(alarm = alarm, isStandalone = true)
                                    },
                                    onDeleteAlarm = { alarm ->
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.deleteAlarm(
                                            alarm = alarm,
                                            timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour),
                                            isStandalone = true,
                                        )
                                    },
                                )
                            }
                        }

                        if (localGroups.isNotEmpty()) {
                            item(key = "groups_section_header") {
                                GroupsSectionHeader(
                                    armedCount = uiState.activeArmedGroupsCount,
                                    totalCount = localGroups.size,
                                )
                            }

                            val canDragReorder = !uiState.isSearchVisible && localGroups.size >= 2
                            itemsIndexed(
                                items = localGroups,
                                key = { _, gwa -> gwa.group.id },
                            ) { index, groupWithAlarms ->
                                val groupId = groupWithAlarms.group.id
                                val isExpanded = groupId in uiState.expandedGroupIds
                                val isDragging = draggingGroupId == groupId
                                val dragScale by animateFloatAsState(
                                    targetValue = if (isDragging) 1.02f else 1f,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "groupDragScale",
                                )
                                val dragElevation by animateDpAsState(
                                    targetValue = if (isDragging) 10.dp else 0.dp,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "groupDragElevation",
                                )

                                val dragHandleModifier = if (canDragReorder) {
                                    Modifier.pointerInput(groupId, canDragReorder) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingGroupId = groupId
                                                dragOffsetY = 0f
                                                dragOrderChanged = false
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = {
                                                val finalIds = localGroups.map { it.group.id }
                                                val changed = dragOrderChanged
                                                draggingGroupId = null
                                                dragOffsetY = 0f
                                                dragOrderChanged = false
                                                if (changed) {
                                                    viewModel.reorderGroups(finalIds)
                                                }
                                            },
                                            onDragCancel = {
                                                val finalIds = localGroups.map { it.group.id }
                                                val changed = dragOrderChanged
                                                draggingGroupId = null
                                                dragOffsetY = 0f
                                                dragOrderChanged = false
                                                if (changed) {
                                                    viewModel.reorderGroups(finalIds)
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount.y
                                                val currentIdx = localGroups.indexOfFirst { it.group.id == groupId }
                                                if (currentIdx < 0) return@detectDragGestures
                                                val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
                                                val currentInfo = visibleItems.firstOrNull { it.key == groupId }
                                                    ?: return@detectDragGestures
                                                val currentCenter = currentInfo.offset + currentInfo.size / 2f + dragOffsetY

                                                if (dragOffsetY > 0f && currentIdx < localGroups.lastIndex) {
                                                    val nextId = localGroups[currentIdx + 1].group.id
                                                    val nextInfo = visibleItems.firstOrNull { it.key == nextId }
                                                    if (nextInfo != null && currentCenter > nextInfo.offset + nextInfo.size / 2f) {
                                                        val moved = localGroups.removeAt(currentIdx)
                                                        localGroups.add(currentIdx + 1, moved)
                                                        dragOffsetY -= (nextInfo.offset - currentInfo.offset)
                                                        dragOrderChanged = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                } else if (dragOffsetY < 0f && currentIdx > 0) {
                                                    val prevId = localGroups[currentIdx - 1].group.id
                                                    val prevInfo = visibleItems.firstOrNull { it.key == prevId }
                                                    if (prevInfo != null && currentCenter < prevInfo.offset + prevInfo.size / 2f) {
                                                        val moved = localGroups.removeAt(currentIdx)
                                                        localGroups.add(currentIdx - 1, moved)
                                                        dragOffsetY -= (prevInfo.offset - currentInfo.offset)
                                                        dragOrderChanged = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            },
                                        )
                                    }
                                } else {
                                    Modifier
                                }

                                Box(
                                    modifier = Modifier
                                        .then(if (isDragging) Modifier else Modifier.animateItem())
                                        .zIndex(if (isDragging) 1f else 0f)
                                        .graphicsLayer {
                                            translationY = if (isDragging) dragOffsetY else 0f
                                            scaleX = dragScale
                                            scaleY = dragScale
                                        },
                                ) {
                                    AlarmGroupCard(
                                        groupWithAlarms = groupWithAlarms,
                                        isExpanded = isExpanded,
                                        nowEpochMillis = uiState.nowEpochMillis,
                                        zoneId = uiState.zoneId,
                                        use24Hour = use24Hour,
                                        showDragHandle = canDragReorder,
                                        dragHandleModifier = dragHandleModifier,
                                        shadowElevation = dragElevation,
                                        canMoveUp = canDragReorder && index > 0,
                                        canMoveDown = canDragReorder && index < localGroups.lastIndex,
                                        onMoveUp = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.moveGroupUp(groupId)
                                        },
                                        onMoveDown = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.moveGroupDown(groupId)
                                        },
                                        onToggleExpand = { viewModel.toggleGroupExpanded(groupId) },
                                        onMasterToggle = { enabled ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (enabled && !uiState.reliabilityStatus.notificationsEnabled) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            viewModel.setGroupEnabled(groupId, enabled, use24Hour)
                                        },
                                        onAwakeSkipRemaining = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.skipRemainingInGroupToday(
                                                groupId,
                                                groupWithAlarms.group.name,
                                            )
                                        },
                                        onResumeToday = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.clearGroupSkip(
                                                groupId,
                                                groupWithAlarms.group.name,
                                            )
                                        },
                                        onEditGroup = { onEditGroup(groupId) },
                                        onShiftGroup = { shiftDialogGroup = groupWithAlarms },
                                        onPauseUntilDate = { pauseDialogGroup = groupWithAlarms },
                                        onDuplicateGroup = {
                                            viewModel.duplicateGroup(
                                                groupId,
                                                groupWithAlarms.group.name,
                                            )
                                        },
                                        onRequestDeleteGroup = { deleteConfirmGroup = groupWithAlarms },
                                        onAddAlarm = {
                                            alarmSheetTarget = AlarmSheetTarget(
                                                groupId = groupId,
                                                existingAlarm = null,
                                            )
                                        },
                                        onOpenSequence = { onOpenSequence(groupId) },
                                        onQuickBackup = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.addQuickBackupAlarm(
                                                groupId,
                                                groupWithAlarms.group.name,
                                            )
                                        },
                                        onToggleAlarm = { alarm, enabled ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.setAlarmEnabled(alarm.id, enabled)
                                        },
                                        onEditAlarm = { alarm ->
                                            alarmSheetTarget = AlarmSheetTarget(
                                                groupId = groupId,
                                                existingAlarm = alarm,
                                            )
                                        },
                                        onTapAlarmTime = { alarm ->
                                            alarmSheetTarget = AlarmSheetTarget(
                                                groupId = groupId,
                                                existingAlarm = alarm,
                                                initialExpandTimePicker = true,
                                            )
                                        },
                                        onLongPressAlarm = { alarm ->
                                            moveAlarmTarget = MoveAlarmTarget(alarm = alarm, isStandalone = false)
                                        },
                                        onDeleteAlarm = { alarm ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.deleteAlarm(
                                                alarm = alarm,
                                                timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour),
                                                isStandalone = false,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Ergonomic M3 ModalBottomSheet Alarm Editor
    val activeSheet = alarmSheetTarget
    if (activeSheet != null) {
        val allPickerGroups = remember(uiState.allRegularGroups, uiState.standaloneGroup) {
            buildList {
                uiState.standaloneGroup?.let { add(it) }
                addAll(uiState.allRegularGroups)
            }
        }
        val defaultTime = remember(activeSheet) { viewModel.currentLocalTime() }
        AlarmOptionsBottomSheet(
            initialGroupId = activeSheet.groupId,
            existingAlarm = activeSheet.existingAlarm,
            availableGroups = allPickerGroups,
            settings = uiState.settings,
            isStandalone = activeSheet.isStandalone,
            soundPreviewer = viewModel.soundPreviewer,
            vibrationPreviewer = viewModel.vibrationPreviewer,
            defaultHour = defaultTime.hour,
            defaultMinute = defaultTime.minute,
            initialExpandTimePicker = activeSheet.initialExpandTimePicker,
            onDismiss = { alarmSheetTarget = null },
            onSave = { updatedAlarm ->
                viewModel.saveAlarm(
                    alarm = updatedAlarm,
                    previousGroupId = activeSheet.existingAlarm?.groupId,
                )
            },
            onSaveStandalone = { standaloneAlarm ->
                viewModel.addStandaloneAlarm(standaloneAlarm)
            },
            onDelete = { alarmToDelete ->
                viewModel.deleteAlarm(
                    alarm = alarmToDelete,
                    timeLabel = TimeFormatting.formatTime(alarmToDelete.localTime, use24Hour),
                    isStandalone = activeSheet.isStandalone,
                )
            },
        )
    }

    // Quick "Move to group" + Alarm Actions Sheet on long-press
    val moveTarget = moveAlarmTarget
    if (moveTarget != null) {
        MoveAlarmToGroupSheet(
            alarm = moveTarget.alarm,
            isStandalone = moveTarget.isStandalone,
            regularGroups = uiState.allRegularGroups,
            standaloneGroup = uiState.standaloneGroup,
            nowEpochMillis = uiState.nowEpochMillis,
            use24Hour = use24Hour,
            onDismiss = { moveAlarmTarget = null },
            onMoveToGroup = { targetGroup ->
                moveAlarmTarget = null
                val timeLabel = TimeFormatting.formatTime(moveTarget.alarm.localTime, use24Hour)
                val targetName = if (targetGroup.isStandalone) "Quick alarms" else targetGroup.name
                viewModel.moveAlarmToGroup(
                    alarmId = moveTarget.alarm.id,
                    targetGroupId = targetGroup.id,
                    timeLabel = timeLabel,
                    targetGroupName = targetName,
                )
            },
            onSkipNext = {
                moveAlarmTarget = null
                val timeLabel = TimeFormatting.formatTime(moveTarget.alarm.localTime, use24Hour)
                if (moveTarget.alarm.isSkippedAt(uiState.nowEpochMillis)) {
                    viewModel.clearAlarmSkip(moveTarget.alarm.id)
                } else {
                    viewModel.skipNextAlarm(moveTarget.alarm.id, timeLabel)
                }
            },
            onEdit = {
                moveAlarmTarget = null
                alarmSheetTarget = AlarmSheetTarget(
                    groupId = moveTarget.alarm.groupId,
                    existingAlarm = moveTarget.alarm,
                    isStandalone = moveTarget.isStandalone,
                )
            },
            onDelete = {
                moveAlarmTarget = null
                viewModel.deleteAlarm(
                    alarm = moveTarget.alarm,
                    timeLabel = TimeFormatting.formatTime(moveTarget.alarm.localTime, use24Hour),
                    isStandalone = moveTarget.isStandalone,
                )
            },
        )
    }

    // Shift Whole Group Dialog (±15m / ±30m / ±1h)
    val shiftTarget = shiftDialogGroup
    if (shiftTarget != null) {
        ShiftGroupTimeDialog(
            groupName = shiftTarget.group.name,
            alarmCount = shiftTarget.totalAlarmCount,
            onDismiss = { shiftDialogGroup = null },
            onShift = { delta ->
                shiftDialogGroup = null
                viewModel.shiftGroupAlarms(shiftTarget.group.id, shiftTarget.group.name, delta)
            },
        )
    }

    // Multi-Day / Vacation Pause DatePickerDialog
    val pauseTarget = pauseDialogGroup
    if (pauseTarget != null) {
        PauseGroupUntilDateDialog(
            groupName = pauseTarget.group.name,
            zoneId = uiState.zoneId,
            onDismiss = { pauseDialogGroup = null },
            onConfirmDate = { resumeEpochMillis ->
                pauseDialogGroup = null
                viewModel.pauseGroupUntil(pauseTarget.group.id, pauseTarget.group.name, resumeEpochMillis)
            },
        )
    }

    // Group Deletion Confirmation Dialog
    val deleteTarget = deleteConfirmGroup
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmGroup = null },
            modifier = Modifier.testTag(TestTags.DELETE_GROUP_CONFIRM_DIALOG),
            title = { Text("Delete \"${deleteTarget.group.name}\"?", fontWeight = FontWeight.SemiBold) },
            text = {
                val count = deleteTarget.totalAlarmCount
                val alarmsText = if (count == 1) "1 alarm" else "$count alarms"
                Text("Removes this group and its $alarmsText.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmGroup = null
                        viewModel.deleteGroup(deleteTarget)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmGroup = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeSingleExpressiveFab(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onQuickAlarm: () -> Unit,
    onNewGroup: () -> Unit,
    onQuickSequence: () -> Unit,
) {
    val fabContainerColor = ToggleFloatingActionButtonDefaults.containerColor(
        initialColor = MaterialTheme.colorScheme.primary,
        finalColor = MaterialTheme.colorScheme.primaryContainer,
    )
    val fabIconColor = ToggleFloatingActionButtonDefaults.iconColor(
        initialColor = MaterialTheme.colorScheme.onPrimary,
        finalColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    FloatingActionButtonMenu(
        expanded = expanded,
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = { onToggleExpanded() },
                containerColor = fabContainerColor,
                containerSize = ToggleFloatingActionButtonDefaults.containerSizeMedium(),
                containerCornerRadius = ToggleFloatingActionButtonDefaults.containerCornerRadiusMedium(),
                modifier = Modifier.testTag(if (expanded) "fab_close_menu" else TestTags.FAB_NEW_GROUP),
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = if (expanded) "Close actions" else "Add alarm or group",
                    tint = fabIconColor(checkedProgress),
                    modifier = Modifier.size(28.dp),
                )
            }
        },
    ) {
        FloatingActionButtonMenuItem(
            onClick = onQuickSequence,
            icon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
            text = { Text("Sequence", fontWeight = FontWeight.Medium) },
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.testTag(TestTags.FAB_QUICK_SEQUENCE),
        )
        FloatingActionButtonMenuItem(
            onClick = onNewGroup,
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("New group", fontWeight = FontWeight.Medium) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.testTag(TestTags.FAB_NEW_GROUP),
        )
        FloatingActionButtonMenuItem(
            onClick = onQuickAlarm,
            icon = { Icon(Icons.Rounded.Alarm, contentDescription = null) },
            text = { Text("Quick alarm", fontWeight = FontWeight.Medium) },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.testTag(TestTags.FAB_NEW_ALARM),
        )
    }
}

@Composable
private fun CriticalPermissionWarningBanner(
    status: ReliabilityStatus,
    onFixNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val needsNotif = !status.notificationsEnabled
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestTags.HOME_CRITICAL_PERMISSION_BANNER),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (needsNotif) "Allow notifications" else "Check reliability",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = if (needsNotif) {
                        "Needed for lock screen alerts"
                    } else {
                        "Keep alarms active in Doze"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                )
            }
            Button(
                onClick = if (needsNotif) onFixNotifications else onOpenSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(if (needsNotif) "Allow" else "Fix", fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Asks for the permission that lets alarms sound in Total silence. While such a mode is on, it
 * becomes a warning that cannot be waved away, because the next alarm would be missed.
 */
@Composable
internal fun TotalSilenceCard(
    nextAlarmMuted: Boolean,
    onAllow: () -> Unit,
    onNotNow: () -> Unit,
    blockedByAndroid: Boolean = false,
    onOpenAppInfo: () -> Unit = {},
) {
    val container = if (nextAlarmMuted) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (nextAlarmMuted) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestTags.HOME_TOTAL_SILENCE_CARD),
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (nextAlarmMuted) Icons.Rounded.WarningAmber else Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (nextAlarmMuted) {
                            "Your next alarm will make no sound"
                        } else {
                            "Ring even in Total silence?"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (blockedByAndroid) {
                            "Did Android deny access? Open App info, tap the three dots at the top, " +
                                "then Allow restricted settings. After that, tap Allow here again."
                        } else if (nextAlarmMuted) {
                            "Do Not Disturb is muting alarms. Tap Allow, pick Klok, then turn it on."
                        } else {
                            "Android mutes alarms in that mode. Tap Allow, pick Klok, then turn it on."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (!nextAlarmMuted) {
                    TextButton(
                        onClick = onNotNow,
                        colors = ButtonDefaults.textButtonColors(contentColor = content),
                    ) { Text("Not now") }
                }
                if (blockedByAndroid) {
                    TextButton(
                        onClick = onOpenAppInfo,
                        colors = ButtonDefaults.textButtonColors(contentColor = content),
                    ) { Text("App info") }
                }
                TextButton(
                    onClick = onAllow,
                    colors = ButtonDefaults.textButtonColors(contentColor = content),
                ) { Text("Allow", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun ActiveRingingBanner(
    ringing: RingingState.Ringing,
    use24Hour: Boolean,
    onOpen: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onOpen)
            .testTag(TestTags.RINGING_BANNER),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        tonalElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alarm ringing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                val timeStr = TimeFormatting.formatTime(
                    ringing.payload.scheduledHour,
                    ringing.payload.scheduledMinute,
                    use24Hour,
                )
                Text(
                    text = "$timeStr \u00B7 ${ringing.payload.groupName.ifBlank { "Klok" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun NextAlarmHeroHeader(
    nextAlarm: AlarmWithGroup,
    triggerEpochMillis: Long,
    awakeCandidateGroup: GroupWithAlarms?,
    weatherSnapshot: WeatherSnapshot?,
    nowEpochMillis: Long,
    zoneId: ZoneId,
    use24Hour: Boolean,
    onSkipRemainingToday: (GroupWithAlarms) -> Unit,
) {
    val countdown = TimeFormatting.formatCountdown(triggerEpochMillis, nowEpochMillis)
    val relTime = TimeFormatting.formatRelativeDayAndTime(triggerEpochMillis, nowEpochMillis, zoneId, use24Hour)
    val groupLabel = if (nextAlarm.group.isStandalone) "Quick alarm" else nextAlarm.group.name
    val triggerLocalTime = Instant.ofEpochMilli(triggerEpochMillis).atZone(zoneId).toLocalTime()
    val timeParts = TimeFormatting.formatTimeParts(triggerLocalTime, use24Hour)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestTags.NEXT_ALARM_HERO_CARD),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Next alarm $countdown",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(TestTags.HERO_COUNTDOWN_TEXT),
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = timeParts.clockText,
                            style = MaterialTheme.typography.displaySmallEmphasized.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (timeParts.meridiem != null) {
                            Text(
                                text = timeParts.meridiem,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                        }
                    }
                    Text(
                        text = relTime,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = groupLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                if (weatherSnapshot != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Text(
                            text = weatherSnapshot.formatCompactLabel(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            if (awakeCandidateGroup != null && awakeCandidateGroup.hasUpcomingToday) {
                val remainingCount = awakeCandidateGroup.remainingTodayCount
                val label = if (remainingCount == 1) {
                    "Skip 1 remaining"
                } else {
                    "Skip $remainingCount remaining"
                }
                Button(
                    onClick = { onSkipRemainingToday(awakeCandidateGroup) },
                    modifier = Modifier
                        .height(40.dp)
                        .testTag(TestTags.HERO_AWAKE_SKIP_BUTTON),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupsSectionHeader(
    armedCount: Int,
    totalCount: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Alarm Groups",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "$armedCount of $totalCount armed",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchEmptyCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "No matches",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Try another group or label.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuickAlarmsCardSection(
    standaloneGroup: GroupWithAlarms,
    alarms: List<AlarmItem>,
    nowEpochMillis: Long,
    zoneId: ZoneId,
    use24Hour: Boolean,
    onAddQuickAlarm: () -> Unit,
    onToggleAlarm: (AlarmItem, Boolean) -> Unit,
    onEditAlarm: (AlarmItem) -> Unit,
    onTapAlarmTime: (AlarmItem) -> Unit,
    onLongPressAlarm: (AlarmItem) -> Unit,
    onDeleteAlarm: (AlarmItem) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag(TestTags.QUICK_ALARMS_SECTION),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Quick alarms",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val activeCount = alarms.count { it.isEnabled }
                Text(
                    text = "$activeCount of ${alarms.size} on",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = onAddQuickAlarm,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add quick alarm",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                alarms.forEachIndexed { idx, alarm ->
                    key(alarm.id) {
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )
                        }
                        SwipeableAlarmRow(
                            alarm = alarm,
                            groupEnabled = standaloneGroup.group.isEnabled,
                            groupSkippedToday = standaloneGroup.group.isSkippedAt(nowEpochMillis),
                            groupScheduleLabel = alarm.scheduleOverride?.shortLabel() ?: "Once",
                            groupSoundUri = standaloneGroup.group.defaultSoundUri,
                            groupVibrate = standaloneGroup.group.defaultVibrate,
                            groupProgressiveEnabled = standaloneGroup.group.progressiveVolumeEnabled,
                            groupSpokenEnabled = standaloneGroup.group.spokenTimeEnabled,
                            nowEpochMillis = nowEpochMillis,
                            zoneId = zoneId,
                            use24Hour = use24Hour,
                            onToggle = { enabled -> onToggleAlarm(alarm, enabled) },
                            onEdit = { onEditAlarm(alarm) },
                            onTapTime = { onTapAlarmTime(alarm) },
                            onDelete = { onDeleteAlarm(alarm) },
                            onLongPress = { onLongPressAlarm(alarm) },
                            isStandalone = true,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AlarmGroupCard(
    groupWithAlarms: GroupWithAlarms,
    isExpanded: Boolean,
    nowEpochMillis: Long,
    zoneId: ZoneId,
    use24Hour: Boolean,
    onToggleExpand: () -> Unit,
    onMasterToggle: (Boolean) -> Unit,
    onAwakeSkipRemaining: () -> Unit,
    onResumeToday: () -> Unit,
    onEditGroup: () -> Unit,
    onShiftGroup: () -> Unit,
    onPauseUntilDate: () -> Unit,
    onDuplicateGroup: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
    onAddAlarm: () -> Unit,
    onOpenSequence: () -> Unit,
    onQuickBackup: () -> Unit,
    onToggleAlarm: (AlarmItem, Boolean) -> Unit,
    onEditAlarm: (AlarmItem) -> Unit,
    onTapAlarmTime: (AlarmItem) -> Unit,
    onDeleteAlarm: (AlarmItem) -> Unit,
    modifier: Modifier = Modifier,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    shadowElevation: androidx.compose.ui.unit.Dp = 0.dp,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    onLongPressAlarm: (AlarmItem) -> Unit = {},
) {
    val group = groupWithAlarms.group
    val isSkippedToday = group.isSkippedAt(nowEpochMillis)
    val isArmedEmpty = group.isEnabled && groupWithAlarms.enabledAlarmCount == 0
    var menuExpanded by remember { mutableStateOf(false) }

    val cardBgColor by animateColorAsState(
        targetValue = if (group.isEnabled) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "groupCardBg",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "chevronRotation",
    )
    val hasVisualIcon = hasGroupVisualIcon(group.icon, group.customEmoji)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TestTags.groupCard(group.id)),
        shape = RoundedCornerShape(24.dp),
        color = cardBgColor,
        tonalElevation = if (shadowElevation > 0.dp) 3.dp else 0.dp,
        shadowElevation = shadowElevation,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Decluttered Header: flush-left title when GroupIcon.NONE; subtle vector badge only if set
            val metadataStartPad = (if (showDragHandle) 28.dp else 0.dp) + (if (hasVisualIcon) 46.dp else 0.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(start = if (showDragHandle) 10.dp else 20.dp, end = 8.dp, top = 16.dp, bottom = 14.dp)
                    .testTag(TestTags.groupHeader(group.id)),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showDragHandle) {
                        Box(
                            modifier = dragHandleModifier
                                .size(width = 24.dp, height = 36.dp)
                                .testTag(TestTags.groupDragHandle(group.id))
                                .semantics {
                                    contentDescription = "Reorder ${group.name}"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    if (hasVisualIcon) {
                        GroupIconBadge(
                            icon = group.icon,
                            customEmoji = group.customEmoji,
                            accentColor = group.color,
                            enabled = group.isEnabled,
                            size = 36.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (group.isEnabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Switch(
                        checked = group.isEnabled,
                        onCheckedChange = onMasterToggle,
                        modifier = Modifier
                            .testTag(TestTags.groupMasterSwitch(group.id))
                            .semantics {
                                contentDescription = "Master toggle for ${group.name}"
                            },
                    )

                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse ${group.name}" else "Expand ${group.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(22.dp)
                            .rotate(chevronRotation),
                    )

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag(TestTags.groupMenuButton(group.id)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options for ${group.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Edit group") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEditGroup()
                                },
                            )
                            if (canMoveUp) {
                                DropdownMenuItem(
                                    text = { Text("Move up") },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveUp()
                                    },
                                    modifier = Modifier.testTag(TestTags.groupMoveUp(group.id)),
                                )
                            }
                            if (canMoveDown) {
                                DropdownMenuItem(
                                    text = { Text("Move down") },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveDown()
                                    },
                                    modifier = Modifier.testTag(TestTags.groupMoveDown(group.id)),
                                )
                            }
                            if (groupWithAlarms.alarms.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Shift times") },
                                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onShiftGroup()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Pause until date") },
                                leadingIcon = { Icon(Icons.Rounded.EventBusy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onPauseUntilDate()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate group") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onDuplicateGroup()
                                },
                            )
                            if (isSkippedToday) {
                                DropdownMenuItem(
                                    text = { Text("Resume alarms") },
                                    leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onResumeToday()
                                    },
                                )
                            } else if (group.isEnabled && groupWithAlarms.hasUpcomingToday) {
                                DropdownMenuItem(
                                    text = { Text("Skip rest today") },
                                    leadingIcon = { Icon(Icons.Rounded.SkipNext, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onAwakeSkipRemaining()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Add +5m backup") },
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onQuickBackup()
                                },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Delete group",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRequestDeleteGroup()
                                },
                            )
                        }
                    }
                }

                // Clean full-width metadata line aligned with title
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = metadataStartPad, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = TimeFormatting.formatGroupCountSubtitle(groupWithAlarms),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    when {
                        isArmedEmpty -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = "No active alarms",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        group.isEnabled && !isSkippedToday && groupWithAlarms.nextTriggerEpochMillis != null -> {
                            val nextLabel = TimeFormatting.formatCountdown(
                                groupWithAlarms.nextTriggerEpochMillis,
                                nowEpochMillis,
                            )
                            Text(
                                text = "Next $nextLabel",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        !group.isEnabled -> {
                            Text(
                                text = "Off",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }

                // Ultra-compact tonal override chips ONLY when group overrides defaults
                GroupOverrideSummaryRow(
                    group = group,
                    modifier = Modifier.padding(start = metadataStartPad, end = 10.dp),
                )

                // Skipped / Paused status banner with >= 48dp touch target Resume pill
                if (isSkippedToday) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = metadataStartPad, end = 10.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val resumeText = TimeFormatting.formatResumeLabel(
                            nextTriggerEpochMillis = groupWithAlarms.nextTriggerEpochMillis,
                            skippedUntilEpochMillis = group.skippedUntilEpochMillis,
                            nowEpochMillis = nowEpochMillis,
                            zoneId = zoneId,
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "Paused \u00B7 $resumeText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        FilledTonalButton(
                            onClick = onResumeToday,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag(TestTags.groupResumeButton(group.id)),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text("Resume", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Collapsed quick preview chips
            if (!isExpanded && groupWithAlarms.alarms.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpand)
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val visibleAlarms = groupWithAlarms.alarms.take(6)
                    visibleAlarms.forEach { alarm ->
                        val active = group.isEnabled && alarm.isEnabled && !isSkippedToday && !alarm.isSkippedAt(nowEpochMillis)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ) {
                            Text(
                                text = TimeFormatting.formatTime(alarm.localTime, use24Hour),
                                style = CadenceClockStyles.chipTime,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    val overflowCount = groupWithAlarms.alarms.size - visibleAlarms.size
                    if (overflowCount > 0) {
                        Text(
                            text = "+$overflowCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Expanded Body with Flat Borderless Alarm Rows + Compact 40dp TextButton Footer
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ) + fadeIn(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(
                    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                ) + fadeOut(animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )

                    if (groupWithAlarms.hasUpcomingToday && !isSkippedToday) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onAwakeSkipRemaining,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .testTag(TestTags.groupAwakeSkipButton(group.id)),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Skip ${groupWithAlarms.remainingTodayCount} remaining",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    if (groupWithAlarms.alarms.isEmpty()) {
                        Text(
                            text = "No alarms yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    } else {
                        groupWithAlarms.alarms.forEachIndexed { idx, alarm ->
                            key(alarm.id) {
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    )
                                }
                                SwipeableAlarmRow(
                                    alarm = alarm,
                                    groupEnabled = group.isEnabled,
                                    groupSkippedToday = isSkippedToday,
                                    groupScheduleLabel = group.defaultSchedule.shortLabel(),
                                    groupSoundUri = group.defaultSoundUri,
                                    groupVibrate = group.defaultVibrate,
                                    groupProgressiveEnabled = group.progressiveVolumeEnabled,
                                    groupSpokenEnabled = group.spokenTimeEnabled,
                                    nowEpochMillis = nowEpochMillis,
                                    zoneId = zoneId,
                                    use24Hour = use24Hour,
                                    onToggle = { enabled -> onToggleAlarm(alarm, enabled) },
                                    onEdit = { onEditAlarm(alarm) },
                                    onTapTime = { onTapAlarmTime(alarm) },
                                    onLongPress = { onLongPressAlarm(alarm) },
                                    onDelete = { onDeleteAlarm(alarm) },
                                    isStandalone = false,
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )

                    // Compact 40dp low-emphasis TextButton group footer: + Alarm | Sequence | +5m
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onAddAlarm,
                            modifier = Modifier.testTag(TestTags.groupAddAlarmButton(group.id)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("+ Alarm", style = MaterialTheme.typography.labelLarge)
                        }
                        TextButton(
                            onClick = onOpenSequence,
                            modifier = Modifier.testTag(TestTags.groupSequenceButton(group.id)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("Sequence", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onQuickBackup,
                            modifier = Modifier.testTag(TestTags.groupBackupButton(group.id)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("+5m", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean alarm row with Google Pixel Clock swipe gestures:
 * - Swipe Right-to-Left: alarm row slides in its own rounded container while a separate
 *   expanding soft-red rounded pill (8dp gap, filled Delete icon) grows from the right edge.
 * - Swipe Left-to-Right: mirrors the separate expanding rounded toggle pill (8dp gap) on the left.
 * - Always-interactive Switch on the right (never locked when parent group is OFF!).
 * - Tapping time digits opens the time picker directly; tapping elsewhere opens the full drawer.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SwipeableAlarmRow(
    alarm: AlarmItem,
    groupEnabled: Boolean,
    groupSkippedToday: Boolean,
    groupScheduleLabel: String,
    groupSoundUri: String?,
    groupVibrate: Boolean,
    groupProgressiveEnabled: Boolean,
    groupSpokenEnabled: Boolean,
    nowEpochMillis: Long,
    zoneId: ZoneId,
    use24Hour: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onTapTime: () -> Unit = onEdit,
    onLongPress: () -> Unit = {},
    isStandalone: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val darkTheme = LocalCadenceDarkTheme.current
    val scope = rememberCoroutineScope()
    val springSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    val offsetX = remember(alarm.id) { Animatable(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(1f) }
    var crossedDetent by remember { mutableStateOf(false) }

    val isAlarmSkipped = alarm.isSkippedAt(nowEpochMillis)
    val isSnoozed = alarm.isSnoozedAt(nowEpochMillis)
    val isEffectivelyActive = groupEnabled && alarm.isEnabled && !groupSkippedToday && !isAlarmSkipped
    val parts = TimeFormatting.formatTimeParts(alarm.localTime, use24Hour)
    val effectiveSoundUri = alarm.soundUriOverride ?: groupSoundUri
    val effectiveVibrate = alarm.vibrateOverride ?: groupVibrate
    val isSilent = RingtoneUtils.isSilent(effectiveSoundUri)
    val effectiveProgressive = alarm.progressiveVolumeEnabledOverride ?: groupProgressiveEnabled
    val effectiveSpoken = alarm.spokenTimeOverride ?: groupSpokenEnabled

    val gapPx = with(density) { 8.dp.toPx() }
    val currentOffset = offsetX.value
    val isSwiping = abs(currentOffset) > 1f

    val deleteBoxColor = if (darkTheme) Color(0xFFF47870) else MaterialTheme.colorScheme.errorContainer
    val deleteIconTint = if (darkTheme) Color(0xFF3E0A0A) else MaterialTheme.colorScheme.onErrorContainer

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .onSizeChanged { rowWidthPx = it.width.toFloat().coerceAtLeast(1f) },
    ) {
        // Separate expanding soft-red vertical pill (8dp gap from sliding row, centered Delete icon)
        if (currentOffset < -1f) {
            val pillWidthDp = with(density) { (-currentOffset - gapPx).coerceAtLeast(0f).toDp() }
            if (pillWidthDp > 0.dp) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(top = 3.dp, bottom = 3.dp, end = 4.dp)
                        .width(pillWidthDp)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(36.dp),
                    color = deleteBoxColor,
                ) {
                    if (pillWidthDp >= 40.dp) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete alarm",
                                tint = deleteIconTint,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        // Mirrored separate expanding vertical toggle pill on left-to-right swipe
        if (currentOffset > 1f) {
            val pillWidthDp = with(density) { (currentOffset - gapPx).coerceAtLeast(0f).toDp() }
            if (pillWidthDp > 0.dp) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 3.dp, bottom = 3.dp, start = 4.dp)
                        .width(pillWidthDp)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(36.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    if (pillWidthDp >= 40.dp) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (alarm.isEnabled) Icons.Rounded.AlarmOff else Icons.Rounded.AlarmOn,
                                contentDescription = if (alarm.isEnabled) "Turn off alarm" else "Turn on alarm",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }

        val rowShape = if (isSwiping) RoundedCornerShape(24.dp) else RoundedCornerShape(0.dp)
        val rowBg = if (isSwiping) {
            if (groupEnabled) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        } else {
            Color.Transparent
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(currentOffset.roundToInt(), 0) }
                .clip(rowShape)
                .background(rowBg)
                .pointerInput(alarm.id, alarm.isEnabled) {
                    detectHorizontalDragGestures(
                        onDragStart = { crossedDetent = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val maxLeft = -rowWidthPx
                            val maxRight = rowWidthPx * 0.55f
                            val next = (offsetX.value + dragAmount).coerceIn(maxLeft, maxRight)
                            val pastThreshold = next < -rowWidthPx * 0.35f || next > rowWidthPx * 0.28f
                            if (pastThreshold && !crossedDetent) {
                                crossedDetent = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (!pastThreshold) {
                                crossedDetent = false
                            }
                            scope.launch { offsetX.snapTo(next) }
                        },
                        onDragEnd = {
                            val finalOffset = offsetX.value
                            val deleteThreshold = -rowWidthPx * 0.35f
                            val toggleThreshold = rowWidthPx * 0.28f
                            when {
                                finalOffset < deleteThreshold -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        offsetX.animateTo(-rowWidthPx, animationSpec = springSpec)
                                        onDelete()
                                    }
                                }
                                finalOffset > toggleThreshold -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val targetEnabled = !alarm.isEnabled
                                    scope.launch {
                                        offsetX.animateTo(0f, animationSpec = springSpec)
                                        onToggle(targetEnabled)
                                    }
                                }
                                else -> {
                                    scope.launch { offsetX.animateTo(0f, animationSpec = springSpec) }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offsetX.animateTo(0f, animationSpec = springSpec) }
                        },
                    )
                }
                .combinedClickable(
                    onClick = onEdit,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    },
                )
                .testTag(TestTags.alarmRow(alarm.id)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val hasAudioOverride = alarm.soundUriOverride != null ||
                    alarm.vibrateOverride != null ||
                    alarm.progressiveVolumeEnabledOverride != null ||
                    alarm.spokenTimeOverride != null
                val metaParts = buildList {
                    if (alarm.label.isNotBlank()) add(alarm.label)
                    if (isStandalone) {
                        add(alarm.scheduleOverride?.shortLabel() ?: groupScheduleLabel)
                    } else if (alarm.scheduleOverride != null) {
                        add(alarm.scheduleOverride.shortLabel())
                    }
                    if (isAlarmSkipped) add("Skipped next")
                }
                val showAudioIcons = isStandalone || hasAudioOverride || isSilent

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onTapTime)
                                .testTag(TestTags.alarmTimeDigits(alarm.id)),
                        ) {
                            Text(
                                text = parts.clockText,
                                style = CadenceClockStyles.alarmRowTime,
                                textDecoration = if (isAlarmSkipped || groupSkippedToday) {
                                    TextDecoration.LineThrough
                                } else {
                                    TextDecoration.None
                                },
                                color = if (isEffectivelyActive) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                },
                            )
                            if (parts.meridiem != null) {
                                Text(
                                    text = parts.meridiem,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                        }
                        if (isSnoozed) {
                            val snoozeUntilLabel = alarm.snoozedUntilEpochMillis?.let { untilMillis ->
                                val snoozedTime = Instant.ofEpochMilli(untilMillis).atZone(zoneId).toLocalTime()
                                "Snoozed \u00B7 ${TimeFormatting.formatTime(snoozedTime, use24Hour)}"
                            } ?: "Snoozed"
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = snoozeUntilLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    if (metaParts.isNotEmpty() || showAudioIcons) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" \u00B7 "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isAlarmSkipped) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            if (showAudioIcons) {
                                val (audioIconRes, audioDesc) = when {
                                    isSilent && !effectiveVibrate -> R.drawable.ic_alarm_silent to "Silent"
                                    isSilent && effectiveVibrate -> R.drawable.ic_alarm_vibrate_only to "Vibrate only"
                                    effectiveProgressive -> R.drawable.ic_alarm_progressive to "Gradual volume"
                                    else -> R.drawable.ic_alarm_sound to "Sound on"
                                }
                                Icon(
                                    painter = painterResource(id = audioIconRes),
                                    contentDescription = audioDesc,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(15.dp),
                                )
                                if (effectiveSpoken && !isSilent) {
                                    Icon(
                                        imageVector = Icons.Rounded.RecordVoiceOver,
                                        contentDescription = "Read time aloud",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Always interactive so users can toggle alarms even while the group is off.
                Switch(
                    checked = alarm.isEnabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier
                        .testTag(TestTags.alarmSwitch(alarm.id))
                        .semantics {
                            contentDescription = "Toggle ${parts.fullText} alarm"
                        },
                    colors = if (groupEnabled) {
                        SwitchDefaults.colors()
                    } else {
                        SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            checkedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShiftGroupTimeDialog(
    groupName: String,
    alarmCount: Int,
    onDismiss: () -> Unit,
    onShift: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(TestTags.SHIFT_GROUP_DIALOG),
        title = { Text("Shift \"$groupName\"", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Move all $alarmCount alarms",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        -60 to "-1h",
                        -30 to "-30m",
                        -15 to "-15m",
                        15 to "+15m",
                        30 to "+30m",
                        60 to "+1h",
                    ).forEach { (delta, label) ->
                        FilledTonalButton(
                            onClick = { onShift(delta) },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(label, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PauseGroupUntilDateDialog(
    groupName: String,
    zoneId: ZoneId,
    onDismiss: () -> Unit,
    onConfirmDate: (Long) -> Unit,
) {
    val tomorrowUtcMillis = remember {
        Instant.now().atZone(zoneId).toLocalDate().plusDays(1)
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = tomorrowUtcMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    val selectedUtc = pickerState.selectedDateMillis ?: return@Button
                    val selectedLocalDate = Instant.ofEpochMilli(selectedUtc)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                    val resumeStartOfDayMillis = selectedLocalDate
                        .atStartOfDay(zoneId)
                        .toInstant()
                        .toEpochMilli()
                    onConfirmDate(resumeStartOfDayMillis)
                },
                enabled = pickerState.selectedDateMillis != null,
            ) {
                Text("Pause")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    ) {
        DatePicker(
            state = pickerState,
            title = {
                Text(
                    text = "Pause \"$groupName\" until",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                )
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupOverrideSummaryRow(
    group: AlarmGroup,
    modifier: Modifier = Modifier,
) {
    val hasCustomNonSilentSound = group.defaultSoundUri != null && !RingtoneUtils.isSilent(group.defaultSoundUri)
    val customSoundName = if (hasCustomNonSilentSound) {
        rememberSoundDisplayName(group.defaultSoundUri)
    } else {
        null
    }

    val chips = buildList {
        if (group.defaultSnoozeMinutes != 9) {
            add("${group.defaultSnoozeMinutes}m snooze")
        }
        if (!group.defaultVibrate) {
            add("No vibrate")
        } else if (group.vibrationPattern != VibrationPattern.STANDARD) {
            add(group.vibrationPattern.displayName)
        }
        if (group.sunriseMinutes > 0) {
            add("Sunrise ${group.sunriseMinutes}m")
        }
        if (group.skipPublicHolidays) {
            add("Holidays off")
        }
        if (group.defaultSoundUri != null) {
            if (RingtoneUtils.isSilent(group.defaultSoundUri)) {
                add("Silent")
            } else if (!customSoundName.isNullOrBlank()) {
                add(customSoundName)
            }
        }
        if (group.spokenTimeEnabled) {
            add("Voice")
        }
    }

    if (chips.isEmpty()) return

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
            .testTag(TestTags.groupOverrideChips(group.id)),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        chips.forEach { label ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveAlarmToGroupSheet(
    alarm: AlarmItem,
    isStandalone: Boolean,
    regularGroups: List<GroupWithAlarms>,
    standaloneGroup: GroupWithAlarms?,
    nowEpochMillis: Long,
    use24Hour: Boolean,
    onDismiss: () -> Unit,
    onMoveToGroup: (AlarmGroup) -> Unit,
    onSkipNext: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = LocalHapticFeedback.current
    val timeLabel = TimeFormatting.formatTime(alarm.localTime, use24Hour)
    val isSkipped = alarm.isSkippedAt(nowEpochMillis)
    val targetGroups = remember(alarm.groupId, regularGroups, standaloneGroup) {
        buildList {
            regularGroups.forEach { gwa ->
                if (gwa.group.id != alarm.groupId) {
                    add(gwa.group)
                }
            }
            if (standaloneGroup != null && standaloneGroup.group.id != alarm.groupId) {
                add(standaloneGroup.group)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag(TestTags.MOVE_ALARM_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (alarm.label.isNotBlank()) "$timeLabel \u00B7 ${alarm.label}" else timeLabel,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isStandalone) "Quick alarm" else "Alarm actions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (targetGroups.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Move to group",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    targetGroups.forEach { group ->
                        val displayName = if (group.isStandalone) "Quick alarms" else group.name
                        val customEmoji = group.customEmoji?.trim().orEmpty()
                        val vectorIcon = if (group.isStandalone) Icons.Rounded.Alarm else group.icon.toVectorIcon()
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onMoveToGroup(group)
                                }
                                .testTag(TestTags.moveTargetGroup(group.id)),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (customEmoji.isNotEmpty()) {
                                    Text(text = customEmoji, fontSize = 18.sp)
                                } else if (vectorIcon != null) {
                                    Icon(
                                        imageVector = vectorIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onSkipNext,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = if (isSkipped) "Unskip" else "Skip next",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                FilledTonalButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text("Edit", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Delete",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGroupsSection(
    onCreateAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TestTags.EMPTY_STATE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Surface(
                modifier = Modifier.size(68.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "No alarms yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Create a group or alarm with +",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(
                onClick = onCreateAlarm,
                shape = CircleShape,
                modifier = Modifier.testTag(TestTags.HOME_EMPTY_CREATE_BUTTON),
            ) {
                Text("Create alarm", fontWeight = FontWeight.Medium)
            }
        }
    }
}
