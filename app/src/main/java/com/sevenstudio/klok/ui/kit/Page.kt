package com.sevenstudio.klok.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.ui.theme.Klok

/** A page away from the window: a way back, a title, and what it is about. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 34.dp,
    top: @Composable () -> Unit = {},
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(Klok.colors.ground)
            .windowInsetsPadding(WindowInsets.displayCutout),
    ) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 16.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconPlate(KlokIcons.Back, "Back", onBack)
            Spacer(Modifier.weight(1f))
            top()
        }
        val insets = WindowInsets.navigationBars.union(WindowInsets.ime)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .then(if (bottom == null) Modifier.windowInsetsPadding(insets) else Modifier)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Text(
                        title,
                        style = Klok.type.page,
                        modifier = Modifier.padding(top = 10.dp, bottom = 22.dp).semantics { heading() },
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(spacing), content = content)
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
        if (bottom != null) {
            Box(
                Modifier.fillMaxWidth().windowInsetsPadding(insets).padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.widthIn(max = 560.dp).fillMaxWidth()) { bottom() }
            }
        }
    }
}
