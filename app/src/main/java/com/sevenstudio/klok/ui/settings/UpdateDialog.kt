package com.sevenstudio.klok.ui.settings

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import com.sevenstudio.klok.ui.kit.ButtonKind
import com.sevenstudio.klok.ui.kit.KlokButton
import com.sevenstudio.klok.ui.kit.KlokDialog
import com.sevenstudio.klok.ui.kit.WordButton
import com.sevenstudio.klok.ui.theme.Klok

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
    val codeBg = Klok.colors.raised
    val codeFg = Klok.colors.ink
    val linkColor = Klok.colors.ink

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
                        Klok.type.label
                    } else {
                        Klok.type.label
                    }
                    Text(
                        text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                        style = style,
                        fontWeight = FontWeight.SemiBold,
                        color = Klok.colors.ink,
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
                            style = Klok.type.note,
                            fontWeight = FontWeight.Bold,
                            color = Klok.colors.ink,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Text(
                            text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                            style = Klok.type.note,
                            color = Klok.colors.dim,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = block.spans.toStyledAnnotatedString(codeBg, codeFg, linkColor),
                        style = Klok.type.note,
                        color = Klok.colors.dim,
                    )
                }
            }
        }
    }
}

/** Offers a new version and sees it through to the installer. */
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

    KlokDialog(
        title = "Klok ${release.versionName}",
        onDismiss = { if (state !is UpdateState.Downloading) onDismiss() },
        modifier = Modifier.testTag(TestTags.UPDATE_DIALOG),
        actions = {
            if (state is UpdateState.Available) WordButton("Skip", { onSkipVersion(release.versionName) }, color = Klok.colors.dim)
            if (state !is UpdateState.Downloading) WordButton("Later", onDismiss)
            when (state) {
                is UpdateState.Available -> KlokButton("Download", { onDownload(release) }, kind = ButtonKind.SUN, height = 48.dp)
                is UpdateState.Failed -> KlokButton("Try again", { onDownload(release) }, kind = ButtonKind.SUN, height = 48.dp)
                is UpdateState.NeedsInstallPermission ->
                    KlokButton("Open settings", onRequestInstallPermission, kind = ButtonKind.SUN, height = 48.dp)
                is UpdateState.ReadyToInstall ->
                    KlokButton("Install", { onInstallApk(state.apkPath) }, kind = ButtonKind.SUN, height = 48.dp)
                else -> Unit
            }
        },
    ) {
        if (release.notes.isNotBlank()) {
            MarkdownReleaseNotes(
                markdown = release.notes,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Spacer(Modifier.height(14.dp))
        }
        when (state) {
            is UpdateState.Available -> {
                val size = TimeFormatting.formatFileSize(release.apkSizeBytes)
                if (size.isNotBlank()) Text(size, style = Klok.type.note, color = Klok.colors.dim)
            }
            is UpdateState.NeedsInstallPermission ->
                Text("Allow Klok to install updates.", style = Klok.type.body)
            is UpdateState.Downloading -> {
                val percent = state.progressPercent
                Text(if (percent != null) "Downloading, $percent%" else "Downloading\u2026", style = Klok.type.body)
                Spacer(Modifier.height(8.dp))
                val line = Klok.colors.line
                val sun = Klok.colors.sun
                Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                    val x = 10.dp.toPx() + (size.width - 20.dp.toPx()) * (percent ?: 0) / 100f
                    drawLine(line, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(sun, Offset(0f, center.y), Offset(x, center.y), 4.dp.toPx(), StrokeCap.Round)
                    drawCircle(sun, 9.dp.toPx(), Offset(x, center.y))
                }
            }
            is UpdateState.ReadyToInstall -> Text("Ready to install", style = Klok.type.body)
            is UpdateState.Failed ->
                Text(state.message.ifBlank { "Download failed" }, style = Klok.type.body, color = Klok.colors.alert)
            else -> Unit
        }
    }
}
