package com.sevenstudio.klok.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.sevenstudio.klok.model.GroupIcon

/** Klok's icons: one round-ended line, cut to the same width as the lettering. */
object KlokIcons {
    private fun lines(name: String, vararg paths: String, width: Float = 24f): ImageVector =
        ImageVector.Builder(name, width.dp, 24.dp, width, 24f).apply {
            for (path in paths) {
                addPath(
                    pathData = addPathNodes(path),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2.1f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun solid(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    private fun ring(x: Double, y: Double, r: Double) =
        "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    val Settings = lines("Settings", "M10.31 5.21L10.53 2.72L13.47 2.72L13.69 5.21L15.61 6.00L17.53 4.40L19.60 6.47L18.00 8.39L18.79 10.31L21.28 10.53L21.28 13.47L18.79 13.69L18.00 15.61L19.60 17.53L17.53 19.60L15.61 18.00L13.69 18.79L13.47 21.28L10.53 21.28L10.31 18.79L8.39 18.00L6.47 19.60L4.40 17.53L6.00 15.61L5.21 13.69L2.72 13.47L2.72 10.53L5.21 10.31L6.00 8.39L4.40 6.47L6.47 4.40L8.39 6.00z", ring(12.0, 12.0, 2.7))
    val Back = lines("Back", "M14.5 5l-7 7 7 7")
    val Next = lines("Next", "M9.5 5l7 7-7 7")
    val Forward = lines("Forward", "M4.500 12h14", "M12.500 6l6 6-6 6")
    val Down = lines("Down", "M5 9l7 7 7-7")
    val Up = lines("Up", "M5 15l7-7 7 7")
    val Minus = lines("Minus", "M5 12h14")
    val Edit = lines("Edit", "M4.500 19.500l1-4.500L16 4.500l3.500 3.500L9 18.500z", "M13.500 7l3.500 3.500")
    val Skip = lines("Skip", "M6 5.500v13l9-6.500z", "M18.500 5.500v13")
    val Pause = lines("Pause", "M8.500 5.500v13", "M15.500 5.500v13")
    val Copy = lines("Copy", "M9 9h10.500v10.500H9z", "M5.500 15H4.500V4.500H15v1")
    val Trash = lines("Trash", "M4.500 7h15", "M9 7V4.500h6V7", "M6.500 7l1 12.500h9l1-12.500")
    /** Solid, for a place where it is the only thing to see. */
    val Bin = solid("Bin", "M7 21a2 2 0 0 1-2-2V6.500H4v-2h5v-1h6v1h5v2h-1V19a2 2 0 0 1-2 2zM9 9v9h2V9zM13 9v9h2V9z")
    val Shift = lines("Shift", "M4 9h15", "M15.500 5.500L19 9l-3.500 3.500", "M20 16H5", "M8.500 12.500L5 16l3.500 3.500")
    val Folder = lines("Folder", "M3.500 6.500h6l2 2.500h9v10h-17z")
    val Volume = lines("Volume", "M4 9.500v5h3.500L12 18.500v-13L7.500 9.500z", "M15.500 9a4 4 0 0 1 0 6", "M18 6.500a7.500 7.500 0 0 1 0 11")
    val Mute = lines("Mute", "M4 9.500v5h3.500L12 18.500v-13L7.500 9.500z", "M16 10l4 4", "M20 10l-4 4")
    val Vibrate = lines("Vibrate", "M8.500 5h7v14h-7z", "M5 9v6", "M19 9v6", "M2.500 10.500v3", "M21.500 10.500v3")
    val Snooze = lines("Snooze", "M5 8h6l-6 8h6", "M14 5h5l-5 6h5")
    val Cloud = lines("Cloud", "M7 18a4 4 0 0 1-.3-8 5.500 5.500 0 0 1 10.600-.8A4.400 4.400 0 0 1 17 18z")
    val Contrast = lines("Contrast", "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0", "M12 4v16", "M15 6.500v11", "M18 8.500v7")
    val Update = lines("Update", "M12 4v11", "M7.500 10.500L12 15l4.500-4.500", "M5 19.500h14")
    val Calendar = lines("Calendar", "M4 6.500h16v13H4z", "M4 10.500h16", "M8.500 4v4", "M15.500 4v4")
    val Voice = lines("Voice", "M4 5.500h16v10.500h-8l-4 3.500V16H4z")
    val Eye = lines("Eye", "M2.500 12c5-7.500 14-7.500 19 0-5 7.500-14 7.500-19 0z", "M9.500 12a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0-5 0")
    val Close = lines("Close", "M6 6l12 12", "M18 6L6 18")
    val Widget = lines("Widget", "M4.500 4.500h6v6h-6z", "M13.500 4.500h6v6h-6z", "M4.500 13.500h15v6h-15z")
    val Add = lines("Add", "M12 5v14", "M5 12h14")
    val More = solid(
        "More",
        "M3 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0M10 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0M17 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
    )
    val Check = lines("Check", "M5 12.5l4.5 4.5L19 7")
    val Search = lines("Search", ring(10.5, 10.5, 5.5), "M15 15l5 5")
    val Play = solid("Play", "M8 5.2v13.6a.8.8 0 0 0 1.2.7l10.4-6.8a.8.8 0 0 0 0-1.4L9.2 4.5A.8.8 0 0 0 8 5.2z")
    val Stop = solid("Stop", "M7.5 6h9A1.5 1.5 0 0 1 18 7.5v9a1.5 1.5 0 0 1-1.5 1.5h-9A1.5 1.5 0 0 1 6 16.500v-9A1.5 1.5 0 0 1 7.5 6z")
    val Backspace = lines("Backspace", "M9 6h11v12H9l-5.500-6z", "M12.500 10l3.500 4", "M16 10l-3.500 4")
    val Warning = lines("Warning", "M12 4.500L20.500 19h-17z", "M12 10v4", "M12 16.500v.1")
    val Pin = lines("Pin", "M12 20.500c4-4.500 6-7.500 6-10.500a6 6 0 0 0-12 0c0 3 2 6 6 10.500z", ring(12.0, 10.0, 1.8))
    val Bell = lines("Bell", "M5.500 17c1.300-1.500 2-3 2-6.500a4.500 4.500 0 0 1 9 0c0 3.500.7 5 2 6.500z", "M10.500 20h3")

    val Alarm = lines("Alarm", ring(12.0, 13.0, 7.0), "M12 9.500V13l2.500 1.500", "M4 6.500L7 4", "M20 6.500L17 4")

    /** One more alarm. */
    val NewAlarm = lines(
        "NewAlarm",
        "M10.20 20.20A7 7 0 1 1 16.49 16.27",
        "M10.20 9.80V13.20L12.60 14.70",
        "M2.20 6.80L5.80 3.80",
        "M18.20 6.80L14.60 3.80",
        "M20.80 16.50L20.80 21.90",
        "M18.10 19.20L23.50 19.20",
        width = 26f,
    )

    /** The same clock with a second one behind it: one more group. */
    val NewGroup = lines(
        "NewGroup",
        "M2.40 14.20a6.8 6.8 0 1 0 13.60 0a6.8 6.8 0 1 0 -13.60 0",
        "M9.20 10.90V14.20L11.53 15.66",
        "M1.43 7.98L4.93 5.07",
        "M12.30 4.97A6.8 6.8 0 0 1 21.91 13.78",
        "M23.57 4.58L20.07 1.67",
        "M22.40 17.30L22.40 22.50",
        "M19.80 19.90L25.00 19.90",
        width = 27f,
    )

    val Group = lines(
        "Group",
        "M2.40 14.20a6.8 6.8 0 1 0 13.60 0a6.8 6.8 0 1 0 -13.60 0",
        "M9.20 10.90V14.20L11.53 15.66",
        "M1.43 7.98L4.93 5.07",
        "M12.30 4.97A6.8 6.8 0 0 1 21.91 13.78",
        "M23.57 4.58L20.07 1.67",
        width = 25f,
    )

    private val Work = lines("Work", "M4 8.500h16V19H4z", "M9 8.500v-3h6v3", "M4 13h16")
    private val Fitness = lines("Fitness", "M3.500 10v4", "M7 7v10", "M17 7v10", "M20.500 10v4", "M7 12h10")
    val Sleep = lines("Sleep", "M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z")
    private val Travel = lines("Travel", "M20 4L3.500 10.500l7 3 3 7z", "M20 4l-9.500 9.500")
    private val Weekend = lines("Weekend", "M6 11V8.500A2.500 2.500 0 0 1 8.500 6h7A2.500 2.500 0 0 1 18 8.500V11", "M3.500 11v7h17v-7", "M3.500 14.500h17")
    private val Study = lines("Study", "M12 7c-2-1.500-4.500-2-8-2v12.500c3.500 0 6 .5 8 2 2-1.500 4.500-2 8-2V5c-3.500 0-6 .5-8 2z", "M12 7v12.500")
    val Sun = lines(
        "Sun", ring(12.0, 12.0, 3.8), "M12 3v2", "M12 19v2", "M3 12h2", "M19 12h2",
        "M5.600 5.600L7 7", "M17 17l1.400 1.400", "M18.400 5.600L17 7", "M7 17l-1.400 1.400",
    )

    fun forGroup(icon: GroupIcon): ImageVector? = when (icon) {
        GroupIcon.NONE -> null
        GroupIcon.ALARM -> Alarm
        GroupIcon.WORK -> Work
        GroupIcon.FITNESS -> Fitness
        GroupIcon.SLEEP -> Sleep
        GroupIcon.TRAVEL -> Travel
        GroupIcon.WEEKEND -> Weekend
        GroupIcon.STUDY -> Study
        GroupIcon.SUN -> Sun
    }
}
