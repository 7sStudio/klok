package com.sevenstudio.klok.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.R
import com.sevenstudio.klok.system.AddToPhone
import com.sevenstudio.klok.system.GroupWidgetConfigActivity
import com.sevenstudio.klok.system.KlokAllGroupsWidgetReceiver
import com.sevenstudio.klok.system.KlokClockWidgetReceiver
import com.sevenstudio.klok.system.KlokGroupWidgetReceiver
import com.sevenstudio.klok.system.KlokMorningWidgetReceiver
import com.sevenstudio.klok.system.KlokNapWidgetReceiver
import com.sevenstudio.klok.system.KlokTileService
import com.sevenstudio.klok.system.KlokWidgetReceiver
import com.sevenstudio.klok.system.NapTileService
import com.sevenstudio.klok.system.NewAlarmTileService
import com.sevenstudio.klok.system.SkipTileService
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.kit.ValueRow
import com.sevenstudio.klok.ui.theme.Klok

/** Everything Klok can put on the home screen and in Quick Settings, one tap each. */
@Composable
internal fun Widgets() {
    val context = LocalContext.current
    Text("Home screen", style = Klok.type.heading)
    Text("Tap to add. Resize them as you like.", style = Klok.type.note, color = Klok.colors.dim, modifier = Modifier.padding(bottom = 6.dp))
    for ((icon, name, receiver) in listOf(
        Triple(KlokIcons.Alarm, "Next alarm", KlokWidgetReceiver::class),
        Triple(KlokIcons.Sun, "Morning", KlokMorningWidgetReceiver::class),
        Triple(KlokIcons.Group, "Alarm group", KlokGroupWidgetReceiver::class),
        Triple(KlokIcons.Widget, "All alarms", KlokAllGroupsWidgetReceiver::class),
        Triple(KlokIcons.Contrast, "Clock", KlokClockWidgetReceiver::class),
        Triple(KlokIcons.Sleep, "Nap", KlokNapWidgetReceiver::class),
    )) {
        val add = {
            if (receiver == KlokGroupWidgetReceiver::class) {
                context.startActivity(Intent(context, GroupWidgetConfigActivity::class.java).setAction(GroupWidgetConfigActivity.ACTION_PIN))
            } else {
                AddToPhone.widget(context, receiver)
            }
        }
        ValueRow(icon, name, { add() }, leads = false)
    }
    Text("Quick Settings", style = Klok.type.heading, modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
    ValueRow(KlokIcons.Group, "Alarm group", { AddToPhone.tile(context, KlokTileService::class, "Alarm group", R.drawable.ic_klok_group) }, leads = false)
    ValueRow(KlokIcons.Skip, "Skip next alarm", { AddToPhone.tile(context, SkipTileService::class, "Skip next alarm", R.drawable.ic_klok_skip) }, leads = false)
    ValueRow(KlokIcons.Sleep, "Nap", { AddToPhone.tile(context, NapTileService::class, "Nap", R.drawable.ic_klok_nap) }, leads = false)
    ValueRow(KlokIcons.NewAlarm, "New alarm", { AddToPhone.tile(context, NewAlarmTileService::class, "New alarm", R.drawable.ic_klok_new) }, leads = false)
}
