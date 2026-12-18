package com.sevenstudio.klok.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting

/**
 * Material 3 Expressive GitHub Releases update dialog modeled on shhh-app:
 * handles Available, NeedsInstallPermission, Downloading (determinate/indeterminate),
 * ReadyToInstall, and Failed states cleanly.
 */
@Composable
fun UpdateDialog(
    state: UpdateState,
    onDownload: (ReleaseInfo) -> Unit,
    onRequestInstallPermission: () -> Unit,
    onInstallApk: (String) -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.NeedsInstallPermission -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.ReadyToInstall -> state.release
        is UpdateState.Failed -> state.release
        else -> null
    } ?: return

    AlertDialog(
        onDismissRequest = {
            if (state !is UpdateState.Downloading) onDismiss()
        },
        modifier = Modifier.testTag(TestTags.UPDATE_DIALOG),
        icon = {
            Icon(
                imageVector = when (state) {
                    is UpdateState.NeedsInstallPermission -> Icons.Rounded.Security
                    is UpdateState.ReadyToInstall -> Icons.Rounded.InstallMobile
                    else -> Icons.Rounded.NewReleases
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Klok v${release.versionName}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val sizeLabel = TimeFormatting.formatFileSize(release.apkSizeBytes)
                if (sizeLabel.isNotBlank()) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (release.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                    ) {
                        Text(
                            text = release.notes.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        )
                    }
                }

                when (state) {
                    is UpdateState.NeedsInstallPermission -> {
                        Text(
                            text = "Allow installs in Settings to continue.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    is UpdateState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Downloading\u2026",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                if (state.progressPercent != null) {
                                    Text(
                                        text = "${state.progressPercent}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (state.progressPercent != null) {
                                LinearProgressIndicator(
                                    progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp),
                                    strokeCap = StrokeCap.Round,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp),
                                    strokeCap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text(
                            text = "Ready to install.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    is UpdateState.Failed -> {
                        Text(
                            text = state.message.ifBlank { "Download failed." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available, is UpdateState.Failed -> {
                    Button(onClick = { onDownload(release) }) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download")
                    }
                }
                is UpdateState.NeedsInstallPermission -> {
                    Button(onClick = onRequestInstallPermission) {
                        Text("Allow Installs")
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstallApk(state.apkPath) }) {
                        Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Install")
                    }
                }
                is UpdateState.Downloading -> Unit
                else -> Unit
            }
        },
        dismissButton = {
            if (state !is UpdateState.Downloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state is UpdateState.Available) {
                        TextButton(onClick = { onSkipVersion(release.versionName) }) {
                            Text("Skip")
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Later")
                    }
                }
            }
        },
    )
}
