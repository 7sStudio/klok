package com.sevenstudio.klok.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.ReliabilityStatus
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.kit.Notice
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.theme.Klok

/** A permission is missing without which alarms may not ring. */
@Composable
internal fun CriticalPermissionNotice(
    status: ReliabilityStatus,
    onFixNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val needsNotifications = !status.notificationsEnabled
    Notice(
        title = if (needsNotifications) "Notifications are off" else "Alarms may not ring",
        body = if (needsNotifications) {
            "Klok needs them to ring on the lock screen."
        } else {
            "A permission is missing."
        },
        urgent = true,
        modifier = modifier.testTag(TestTags.HOME_CRITICAL_PERMISSION_BANNER),
    ) {
        WordButton(
            text = if (needsNotifications) "Allow" else "Fix",
            onClick = if (needsNotifications) onFixNotifications else onOpenSettings,
            color = Klok.colors.onAlert,
        )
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
    modifier: Modifier = Modifier,
    blockedByAndroid: Boolean = false,
    onOpenAppInfo: () -> Unit = {},
) {
    val content = if (nextAlarmMuted) Klok.colors.onAlert else Klok.colors.ink
    Notice(
        title = if (nextAlarmMuted) "Your next alarm will make no sound" else "Ring even in Total silence?",
        body = when {
            blockedByAndroid -> "Denied? App info \u203A \u22EE \u203A Allow restricted settings. Then tap Allow again."
            nextAlarmMuted -> "Do Not Disturb is muting it. Allow, then turn on Klok."
            else -> "Allow, then turn on Klok in the list."
        },
        urgent = nextAlarmMuted,
        modifier = modifier.testTag(TestTags.HOME_TOTAL_SILENCE_CARD),
    ) {
        if (!nextAlarmMuted) WordButton("Not now", onNotNow, color = content)
        if (blockedByAndroid) WordButton("App info", onOpenAppInfo, color = content)
        WordButton("Allow", onAllow, color = content)
    }
}

/** What just happened, and the chance to take it back. */
@Composable
internal fun MessageHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data ->
        val colors = Klok.colors
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.ink)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = data.visuals.message,
                    style = Klok.type.note,
                    color = colors.ground,
                    modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                )
                data.visuals.actionLabel?.let { WordButton(it, { data.performAction() }, color = colors.ground) }
            }
        }
    }
}
