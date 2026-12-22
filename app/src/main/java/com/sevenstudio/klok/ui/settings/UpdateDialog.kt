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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateState
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.common.TimeFormatting

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val spans: List<InlineMarkdownSpan>) : MarkdownBlock
    data class Bullet(val spans: List<InlineMarkdownSpan>) : MarkdownBlock
    data class Paragraph(val spans: List<InlineMarkdownSpan>) : MarkdownBlock
}

internal sealed interface InlineMarkdownSpan {
    val text: String
    data class Plain(override val text: String) : InlineMarkdownSpan
    data class Bold(override val text: String) : InlineMarkdownSpan
    data class Italic(override val text: String) : InlineMarkdownSpan
    data class Code(override val text: String) : InlineMarkdownSpan
    data class Link(val label: String, val url: String) : InlineMarkdownSpan {
        override val text: String get() = label
    }
}

internal fun parseReleaseNotesMarkdown(raw: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
    for (line in normalized.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue

        val headingMatch = Regex("^(#{1,6})\\s+(.+)$").matchEntire(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val content = headingMatch.groupValues[2].trim().trimEnd('#').trim()
            if (content.isNotEmpty()) {
                blocks += MarkdownBlock.Heading(level = level, spans = parseInlineMarkdown(content))
            }
            continue
        }

        val bulletMatch = Regex("^[-*\u2022]\\s+(.+)$").matchEntire(trimmed)
        if (bulletMatch != null) {
            val content = bulletMatch.groupValues[1].trim()
            if (content.isNotEmpty()) {
                blocks += MarkdownBlock.Bullet(spans = parseInlineMarkdown(content))
            }
            continue
        }

        blocks += MarkdownBlock.Paragraph(spans = parseInlineMarkdown(trimmed))
    }
    return blocks
}

internal fun parseInlineMarkdown(text: String): List<InlineMarkdownSpan> {
    if (text.isEmpty()) return emptyList()
    val spans = mutableListOf<InlineMarkdownSpan>()
    val pattern = Regex(
        "\\[([^\\]]+)\\]\\(([^)]+)\\)" + // [label](url)
            "|\\*\\*([^*]+?)\\*\\*" + // **bold**
            "|__([^_]+?)__" + // __bold__
            "|`([^`]+)`" + // `code`
            "|(?<!\\*)\\*([^*]+?)\\*(?!\\*)", // *italic*
    )
    var cursor = 0
    for (match in pattern.findAll(text)) {
        if (match.range.first > cursor) {
            spans += InlineMarkdownSpan.Plain(text.substring(cursor, match.range.first))
        }
        val linkLabel = match.groups[1]?.value
        val linkUrl = match.groups[2]?.value
        val boldStars = match.groups[3]?.value
        val boldUnderscores = match.groups[4]?.value
        val codeGroup = match.groups[5]?.value
        val italicGroup = match.groups[6]?.value
        when {
            linkLabel != null && linkUrl != null -> spans += InlineMarkdownSpan.Link(linkLabel, linkUrl)
            boldStars != null -> spans += InlineMarkdownSpan.Bold(boldStars)
            boldUnderscores != null -> spans += InlineMarkdownSpan.Bold(boldUnderscores)
            codeGroup != null -> spans += InlineMarkdownSpan.Code(codeGroup)
            italicGroup != null -> spans += InlineMarkdownSpan.Italic(italicGroup)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        spans += InlineMarkdownSpan.Plain(text.substring(cursor))
    }
    return spans
}

@Composable
private fun List<InlineMarkdownSpan>.toStyledAnnotatedString(
    codeBgColor: Color,
    codeTextColor: Color,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    for (span in this@toStyledAnnotatedString) {
        when (span) {
            is InlineMarkdownSpan.Plain -> append(span.text)
            is InlineMarkdownSpan.Bold -> {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(span.text)
                }
            }
            is InlineMarkdownSpan.Italic -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(span.text)
                }
            }
            is InlineMarkdownSpan.Code -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        background = codeBgColor,
                        color = codeTextColor,
                    ),
                ) {
                    append(" ${span.text} ")
                }
            }
            is InlineMarkdownSpan.Link -> {
                withStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                    ),
                ) {
                    append(span.label)
                }
            }
        }
    }
}

@Composable
fun MarkdownReleaseNotes(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseReleaseNotesMarkdown(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val codeFg = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier.testTag(TestTags.UPDATE_MARKDOWN_NOTES),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    if (index > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    val style = if (block.level <= 2) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.labelLarge
                    }
                    Text(
                        text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                        style = style,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                is MarkdownBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "\u2022",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Text(
                            text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive GitHub Releases update dialog:
 * handles Available, NeedsInstallPermission, Downloading (determinate/indeterminate),
 * ReadyToInstall, and Failed states cleanly with styled Compose Markdown release notes.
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
                            .heightIn(max = 240.dp),
                    ) {
                        MarkdownReleaseNotes(
                            markdown = release.notes,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp),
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
