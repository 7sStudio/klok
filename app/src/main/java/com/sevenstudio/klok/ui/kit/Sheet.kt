package com.sevenstudio.klok.ui.kit

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.sevenstudio.klok.ui.common.TestTags
import com.sevenstudio.klok.ui.theme.Klok
import kotlinx.coroutines.launch

/** Runs its argument after the sheet has slid away. */
typealias CloseSheet = (then: () -> Unit) -> Unit

/** A drawer from the bottom edge, in thumb's reach. Drag its title down or tap above it to close. */
@Composable
fun KlokSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    /** Makes the title something to touch, with a pencil to say so. */
    onTitleClick: (() -> Unit)? = null,
    titleClickLabel: String? = null,
    content: @Composable ColumnScope.(close: CloseSheet) -> Unit,
) {
    val shown = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(1f) }
    val close: CloseSheet = { then ->
        scope.launch {
            shown.animateTo(0f, tween(170))
            onDismiss()
            then()
        }
    }
    Dialog(
        onDismissRequest = { close {} },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BareWindow()
        LaunchedEffect(Unit) { shown.animateTo(1f, spring(0.9f, Spring.StiffnessMediumLow)) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Scrim({ shown.value }) { close {} }
            Column(
                modifier = modifier
                    .statusBarsPadding()
                    .padding(top = 24.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .onSizeChanged { height = it.height.toFloat() }
                    .graphicsLayer { translationY = height * (1f - shown.value).coerceAtLeast(0f) }
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(Klok.colors.ground)
                    .pointerInput(Unit) { detectTapGestures {} }
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(horizontal = 24.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (shown.value < 0.75f) close {} else scope.launch { shown.animateTo(1f) }
                                },
                                onDragCancel = { scope.launch { shown.animateTo(1f) } },
                            ) { change, dy ->
                                change.consume()
                                scope.launch { shown.snapTo((shown.value - dy / height).coerceIn(0f, 1f)) }
                            }
                        }
                        .padding(top = 24.dp, bottom = 14.dp),
                ) {
                    if (onTitleClick == null) {
                        Text(title, style = Klok.type.heading, modifier = Modifier.semantics { heading() })
                    } else {
                        Row(
                            Modifier
                                .offset(x = (-10).dp)
                                .clip(PlateShape)
                                .clickable(onClickLabel = titleClickLabel, role = Role.Button, onClick = onTitleClick)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag(TestTags.SHEET_TITLE)
                                .semantics { heading() },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, style = Klok.type.time)
                            Icon(KlokIcons.Edit, null, tint = Klok.colors.dim, modifier = Modifier.padding(start = 10.dp).size(20.dp))
                        }
                    }
                    if (note != null) Text(note, style = Klok.type.note, color = Klok.colors.dim)
                }
                content(close)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** A question in the middle of the screen. */
@Composable
fun KlokDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shown = remember { Animatable(0f) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BareWindow()
        LaunchedEffect(Unit) { shown.animateTo(1f, tween(160)) }
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime),
            contentAlignment = Alignment.Center,
        ) {
            Scrim({ shown.value }, onDismiss)
            Column(
                modifier = modifier
                    .padding(24.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = shown.value
                        translationY = (1f - shown.value) * 24.dp.toPx()
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .background(Klok.colors.ground)
                    // Taps on the card must not reach the dimmed page, nor merge the card into one button.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
            ) {
                Text(title, style = Klok.type.heading, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(10.dp))
                content()
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) { actions() }
            }
        }
    }
}

@Composable
private fun Scrim(amount: () -> Float, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = amount().coerceIn(0f, 1f) }
            .background(Color(0xFF070C18).copy(alpha = 0.62f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .clearAndSetSemantics {},
    )
}

/** The dialog draws its own dimming and movement. */
@Composable
private fun BareWindow() {
    val view = LocalView.current
    val lightBars = !Klok.colors.isDark
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setWindowAnimations(0)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = lightBars
    }
}
