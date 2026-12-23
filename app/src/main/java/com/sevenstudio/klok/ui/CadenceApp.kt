package com.sevenstudio.klok.ui

import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sevenstudio.klok.AlarmRingingActivity
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.BuildConfig
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.engine.GitHubUpdateManager
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.RingingState
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.ui.editor.GroupEditorScreen
import com.sevenstudio.klok.ui.editor.GroupEditorViewModel
import com.sevenstudio.klok.ui.home.HomeScreen
import com.sevenstudio.klok.ui.home.HomeViewModel
import com.sevenstudio.klok.ui.kit.LocalBackdrop
import com.sevenstudio.klok.ui.kit.asBackdrop
import com.sevenstudio.klok.ui.scene.LocalSceneStage
import com.sevenstudio.klok.ui.scene.SceneStage
import com.sevenstudio.klok.ui.scene.SceneStageState
import com.sevenstudio.klok.ui.sequence.SequenceGeneratorScreen
import com.sevenstudio.klok.ui.sequence.SequenceGeneratorViewModel
import com.sevenstudio.klok.ui.settings.SettingsScreen
import com.sevenstudio.klok.ui.settings.SettingsViewModel
import com.sevenstudio.klok.ui.settings.UpdateDialog
import com.sevenstudio.klok.ui.theme.CadenceTheme
import com.sevenstudio.klok.ui.theme.Klok
import java.io.File
import kotlinx.coroutines.launch

private object KlokRoutes {
    const val HOME = "home"
    const val SEQUENCE = "sequence?groupId={groupId}"
    const val GROUP_EDITOR = "group_editor?groupId={groupId}"
    const val SETTINGS = "settings"

    fun sequence(groupId: Long?): String =
        if (groupId != null) "sequence?groupId=$groupId" else "sequence"

    fun groupEditor(groupId: Long?): String =
        if (groupId != null) "group_editor?groupId=$groupId" else "group_editor"
}

/**
 * Root Compose entrypoint for [com.sevenstudio.klok.MainActivity] (Klok).
 */
@Composable
fun CadenceApp(
    container: AppContainer,
    openUpdateCheckTrigger: Int = 0,
) {
    val loadedSettings by container.repository.observeAppSettings()
        .collectAsStateWithLifecycle(initialValue = null)
    val settings = loadedSettings ?: AppSettings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var startupUpdateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var startupCheckDone by remember { mutableStateOf(false) }
    var handledUpdateTrigger by remember { mutableIntStateOf(0) }
    var openQuickAlarmTrigger by remember { mutableIntStateOf(0) }
    val pendingShortcutAction by MainActivity.pendingShortcutAction.collectAsStateWithLifecycle()
    val pendingPreviewUpdateNotes by MainActivity.pendingPreviewUpdateNotes.collectAsStateWithLifecycle()

    LaunchedEffect(pendingPreviewUpdateNotes) {
        val preview = pendingPreviewUpdateNotes ?: return@LaunchedEffect
        startupUpdateState = UpdateState.Available(
            ReleaseInfo(
                versionName = preview.first,
                notes = preview.second,
                apkUrl = "https://github.com/7sStudio/klok/releases/download/v${preview.first}/Klok-v${preview.first}.apk",
                apkSizeBytes = 5_388_669L,
            ),
        )
        MainActivity.consumePreviewUpdateNotes()
    }

    fun startStartupUpdateDownload(release: com.sevenstudio.klok.model.ReleaseInfo) {
        if (!container.updateManager.canInstall()) {
            startupUpdateState = UpdateState.NeedsInstallPermission(release)
            return
        }
        scope.launch {
            startupUpdateState = UpdateState.Downloading(release, progressPercent = 0)
            try {
                val file = container.updateManager.downloadUpdate(release) { pct ->
                    startupUpdateState = UpdateState.Downloading(release, progressPercent = pct)
                }
                startupUpdateState = UpdateState.ReadyToInstall(release, file.absolutePath)
                container.updateManager.launchInstall(file)
            } catch (e: Exception) {
                startupUpdateState = UpdateState.Failed(release, e.message ?: "Download failed")
            }
        }
    }

    // Automatically advance startup UpdateDialog when user returns from Unknown App Sources settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, container) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val current = startupUpdateState
                if (current is UpdateState.NeedsInstallPermission && container.updateManager.canInstall()) {
                    startStartupUpdateDownload(current.release)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(container) {
        container.repository.seedDefaultDataIfEmpty()
    }

    // Hourly background update check on launch (modeled on shhh-app, defaults to 7sStudio/klok)
    // Wait for Room's first persisted AppSettings emission before checking so we never bypass
    // autoUpdateCheckEnabled=false, the 1h throttle, dismissedUpdateVersion, or custom githubRepo.
    LaunchedEffect(loadedSettings) {
        val currentSettings = loadedSettings ?: return@LaunchedEffect
        if (startupCheckDone || !currentSettings.autoUpdateCheckEnabled) return@LaunchedEffect
        val repoSlug = GitHubUpdateManager.resolveEffectiveRepo(currentSettings.githubRepo)
        if (repoSlug.isBlank()) return@LaunchedEffect
        val now = container.timeProvider.nowEpochMillis()
        if (!container.updateManager.isCheckDue(currentSettings.lastUpdateCheckEpochMillis, now)) {
            startupCheckDone = true
            return@LaunchedEffect
        }
        startupCheckDone = true
        val result = container.updateManager.checkForUpdate(repoSlug, BuildConfig.VERSION_NAME)
        container.repository.updateLastUpdateCheck(now)
        if (result is UpdateCheckResult.UpdateAvailable &&
            result.release.versionName != currentSettings.dismissedUpdateVersion
        ) {
            AlarmNotificationHelper.showUpdateAvailableNotification(context, result.release)
            startupUpdateState = UpdateState.Available(result.release)
        }
    }

    // Handle tap on the klok_updates_v1 notification (onCreate or onNewIntent)
    LaunchedEffect(openUpdateCheckTrigger, loadedSettings) {
        if (openUpdateCheckTrigger <= handledUpdateTrigger) return@LaunchedEffect
        val currentSettings = loadedSettings ?: return@LaunchedEffect
        handledUpdateTrigger = openUpdateCheckTrigger
        AlarmNotificationHelper.cancelUpdateNotification(context)
        val current = startupUpdateState
        val alreadyShowingRelease = current is UpdateState.Available ||
            current is UpdateState.NeedsInstallPermission ||
            current is UpdateState.Downloading ||
            current is UpdateState.ReadyToInstall
        if (alreadyShowingRelease) return@LaunchedEffect

        val repoSlug = GitHubUpdateManager.resolveEffectiveRepo(currentSettings.githubRepo)
        val result = container.updateManager.checkForUpdate(repoSlug, BuildConfig.VERSION_NAME)
        container.repository.updateLastUpdateCheck(container.timeProvider.nowEpochMillis())
        if (result is UpdateCheckResult.UpdateAvailable) {
            startupUpdateState = UpdateState.Available(result.release)
        }
    }

    CadenceTheme(
        themeMode = settings.themeMode,
        useDynamicColor = settings.useDynamicColor,
    ) {
        val navController = rememberNavController()

        LaunchedEffect(pendingShortcutAction) {
            if (pendingShortcutAction == MainActivity.SHORTCUT_QUICK_ALARM) {
                navController.popBackStack(route = KlokRoutes.HOME, inclusive = false)
                openQuickAlarmTrigger += 1
                MainActivity.consumeShortcutAction()
            }
        }

        val stage = remember { SceneStageState() }
        val backdrop = rememberGraphicsLayer()
        CompositionLocalProvider(LocalSceneStage provides stage, LocalBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize().background(Klok.colors.ground)) {
            // The window belongs to the home screen but lives here, so it is still there on return.
            SceneStage(stage, Modifier.asBackdrop(backdrop))
            NavHost(
                navController = navController,
                startDestination = KlokRoutes.HOME,
                enterTransition = { fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 10 } },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { it / 10 } },
                // The back gesture defaults to shrinking the page; make it match the back button.
                predictivePopEnterTransition = { fadeIn(tween(180)) },
                predictivePopExitTransition = { fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { it / 10 } },
            ) {
            composable(route = KlokRoutes.HOME) {
                LifecycleResumeEffect(stage) {
                    stage.inFront = true
                    onPauseOrDispose { stage.inFront = false }
                }
                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(container),
                )
                HomeScreen(
                    viewModel = homeViewModel,
                    openQuickAlarmTrigger = openQuickAlarmTrigger,
                    onCreateGroup = {
                        navController.navigate(KlokRoutes.groupEditor(groupId = null))
                    },
                    onEditGroup = { groupId ->
                        navController.navigate(KlokRoutes.groupEditor(groupId = groupId))
                    },
                    onOpenSequence = { groupId ->
                        navController.navigate(KlokRoutes.sequence(groupId = groupId))
                    },
                    onOpenSettings = {
                        navController.navigate(KlokRoutes.SETTINGS)
                    },
                    onOpenRingingScreen = {
                        val intent = Intent(context, AlarmRingingActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            val ringing = container.ringingController.ringingState.value as? RingingState.Ringing
                            ringing?.payload?.writeToIntent(this)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                )
            }

            composable(
                route = KlokRoutes.SEQUENCE,
                arguments = listOf(
                    navArgument("groupId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { backStackEntry ->
                val rawGroupId = backStackEntry.arguments?.getLong("groupId") ?: -1L
                val initialGroupId = rawGroupId.takeIf { it > 0L }
                val sequenceViewModel: SequenceGeneratorViewModel = viewModel(
                    factory = SequenceGeneratorViewModel.factory(container, initialGroupId),
                )
                SequenceGeneratorScreen(
                    viewModel = sequenceViewModel,
                    settings = settings,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(
                route = KlokRoutes.GROUP_EDITOR,
                arguments = listOf(
                    navArgument("groupId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { backStackEntry ->
                val rawGroupId = backStackEntry.arguments?.getLong("groupId") ?: -1L
                val groupId = rawGroupId.takeIf { it > 0L }
                val groupEditorViewModel: GroupEditorViewModel = viewModel(
                    factory = GroupEditorViewModel.factory(container, groupId),
                )
                GroupEditorScreen(
                    viewModel = groupEditorViewModel,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(route = KlokRoutes.SETTINGS) {
                val settingsViewModel: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.factory(container),
                )
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onNavigateBack = { navController.popBackStack() },
                )
            }
        }
        }
        }

        // Startup / notification-triggered auto-update dialog
        UpdateDialog(
            state = startupUpdateState,
            onDownload = { release ->
                AlarmNotificationHelper.cancelUpdateNotification(context)
                startStartupUpdateDownload(release)
            },
            onRequestInstallPermission = {
                runCatching {
                    val intent = container.updateManager.requestInstallPermissionIntent()
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            },
            onInstallApk = { apkPath ->
                container.updateManager.launchInstall(File(apkPath))
            },
            onSkipVersion = { versionName ->
                scope.launch {
                    AlarmNotificationHelper.cancelUpdateNotification(context)
                    container.repository.updateLastUpdateCheck(
                        epochMillis = container.timeProvider.nowEpochMillis(),
                        dismissedVersion = versionName,
                    )
                    startupUpdateState = UpdateState.Idle
                }
            },
            onDismiss = { startupUpdateState = UpdateState.Idle },
        )
    }
}
