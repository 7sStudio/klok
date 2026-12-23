package com.sevenstudio.klok.system

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sevenstudio.klok.MainActivity
import com.sevenstudio.klok.model.AlarmGroup
import com.sevenstudio.klok.model.GroupColor
import com.sevenstudio.klok.ui.kit.KlokIcons
import com.sevenstudio.klok.ui.theme.KlokColors
import com.sevenstudio.klok.ui.theme.MorningColors
import com.sevenstudio.klok.ui.theme.NightColors
import com.sevenstudio.klok.ui.theme.landscapeColors
import com.sevenstudio.klok.ui.theme.toAccentPalette

/** The app's two palettes; the phone's theme picks one. */
internal object Hue {
    private fun of(pick: (KlokColors) -> Color): ColorProvider = ColorProvider(day = pick(MorningColors), night = pick(NightColors))

    val ground = of { it.ground }
    val raised = of { it.raised }
    val ink = of { it.ink }
    val dim = of { it.dim }
    val sun = of { it.sun }
    val onSun = of { it.onSun }
    val switchOff = of { lerp(it.ground, it.ink, 0.30f) }
    val switchPaused = of { lerp(lerp(it.ground, it.ink, 0.30f), it.sun, 0.35f) }

    fun group(color: GroupColor): ColorProvider =
        ColorProvider(day = color.toAccentPalette(false).accent, night = color.toAccentPalette(true).accent)

    fun always(color: Color): ColorProvider = ColorProvider(day = color, night = color)
}

/** Colours of what lies on a board, or on the land of a landscape. */
internal class Tones(val ink: ColorProvider, val dim: ColorProvider, val switchOff: ColorProvider, val switchPaused: ColorProvider, val onLand: Boolean) {
    fun group(color: GroupColor): ColorProvider = if (onLand) Hue.always(color.toAccentPalette(true).accent) else Hue.group(color)

    companion object {
        val board = Tones(Hue.ink, Hue.dim, Hue.switchOff, Hue.switchPaused, onLand = false)

        fun land(floor: Color): Tones = landscapeColors(floor).let {
            val off = lerp(it.ground, it.ink, 0.30f)
            Tones(Hue.always(it.ink), Hue.always(it.dim), Hue.always(off), Hue.always(lerp(off, it.sun, 0.35f)), onLand = true)
        }
    }
}

/** The phone's own cut of the typeface the app uses; other phones fall back to theirs. */
private val PhoneSans = FontFamily("google-sans")

@Composable
internal fun Words(
    text: String,
    size: TextUnit = 15.sp,
    color: ColorProvider = Hue.ink,
    bold: Boolean = false,
    modifier: GlanceModifier = GlanceModifier,
    struck: Boolean = false,
    lines: Int = 1,
) = Text(
    text = text,
    modifier = modifier,
    maxLines = lines,
    style = TextStyle(
        color = color,
        fontSize = size,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        fontFamily = PhoneSans,
        textDecoration = if (struck) TextDecoration.LineThrough else null,
    ),
)

/** A widget's own surface, with the corners the phone gives its widgets. */
@Composable
internal fun Board(onClick: Action = openKlok(), ground: ColorProvider = Hue.ground, content: @Composable () -> Unit) = Box(
    modifier = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(ground)
        .cornerRadius(android.R.dimen.system_app_widget_background_radius)
        .clickable(onClick),
    content = content,
)

@Composable
internal fun openKlok(shortcut: String? = null): Action {
    val intent = Intent(LocalContext.current, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (shortcut != null) intent.setAction(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_SHORTCUT_ACTION, shortcut)
    return actionStartActivity(intent)
}

@Composable
internal fun Glyph(icon: ImageVector, color: ColorProvider, size: Dp = 22.dp, modifier: GlanceModifier = GlanceModifier) = Image(
    provider = ImageProvider(icon.toBitmap(LocalContext.current, size)),
    contentDescription = null,
    colorFilter = ColorFilter.tint(color),
    modifier = modifier.size(size * (icon.defaultWidth / icon.defaultHeight), size),
)

@Composable
internal fun Landscape(order: PictureOrder, pictures: WidgetPictures) = Image(
    provider = ImageProvider(pictures.now(order)),
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = GlanceModifier.fillMaxSize(),
)

/** Values with their meaning below, side by side. */
@Composable
internal fun Facts(facts: List<Pair<String, String>>, tones: Tones) = Row(GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)) {
    for ((value, meaning) in facts) {
        Column(GlanceModifier.defaultWeight()) {
            Words(value, 16.sp, tones.ink, bold = true)
            Words(meaning, 13.sp, tones.dim)
        }
    }
}

internal val Glass = Hue.always(Color.White.copy(alpha = 0.20f))

/** Something to press: at least 48 dp tall to the finger, a little less to the eye. */
@Composable
internal fun Pill(
    text: String,
    description: String,
    onClick: Action,
    fill: ColorProvider = Hue.raised,
    color: ColorProvider = Hue.ink,
    icon: ImageVector? = null,
    modifier: GlanceModifier = GlanceModifier,
) = Box(
    modifier = modifier.height(48.dp).clickable(onClick).semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) {
    Row(
        modifier = GlanceModifier.height(40.dp).background(fill).cornerRadius(20.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, color, 18.dp)
            Spacer(GlanceModifier.width(6.dp))
        }
        Words(text, 14.sp, color, bold = true)
    }
}

/** The app's switch: grey and left is off, yellow and right is on. */
@Composable
internal fun WidgetSwitch(on: Boolean, name: String, onClick: Action, paused: Boolean = false, tones: Tones = Tones.board) = Box(
    modifier = GlanceModifier.size(56.dp, 48.dp).clickable(onClick).semantics {
        contentDescription = "$name, ${if (!on) "off" else if (paused) "paused" else "on"}. Turn ${if (on) "off" else "on"}"
    },
    contentAlignment = Alignment.Center,
) {
    Box(
        modifier = GlanceModifier
            .size(50.dp, 30.dp)
            .background(if (!on) tones.switchOff else if (paused) tones.switchPaused else Hue.sun)
            .cornerRadius(15.dp)
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(GlanceModifier.width(24.dp).fillMaxHeight().background(Hue.always(Color.White)).cornerRadius(12.dp)) {}
    }
}

@Composable
internal fun GroupGlyph(group: AlarmGroup, lit: Boolean, size: Dp = 22.dp, tones: Tones = Tones.board) {
    val emoji = group.customEmoji?.trim().orEmpty()
    val icon = KlokIcons.forGroup(group.icon)
    if (emoji.isNotEmpty()) {
        Words(emoji, (size.value * 0.8f).sp)
    } else if (icon != null) {
        Glyph(icon, if (lit) tones.group(group.color) else tones.dim, size)
    } else {
        return
    }
    Spacer(GlanceModifier.width(8.dp))
}

/** One cell of the home screen. */
internal val DpSize.isCell: Boolean get() = width < 110.dp

/** One row of the home screen. */
internal val DpSize.isRow: Boolean get() = height < 120.dp

/** Most of the home screen: room for a landscape and everything else. */
internal val DpSize.isPage: Boolean get() = height >= 330.dp && width >= 220.dp

/** The part of a page that the landscape takes. */
internal val DpSize.landscape: DpSize get() = DpSize(width, (height * 0.46f).coerceIn(170.dp, 250.dp))

/** Said instead of the alarms while they cannot be read. They still ring. */
@Composable
internal fun LockedBoard() = Board {
    Box(GlanceModifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
        if (LocalSize.current.isCell) Glyph(KlokIcons.Alarm, Hue.dim) else Words("Unlock to see alarms", 15.sp, Hue.dim, lines = 2)
    }
}

/** Widgets cannot draw the app's icons themselves. White, to be tinted. */
private fun ImageVector.toBitmap(context: Context, size: Dp): Bitmap {
    val pixels = size.value * context.resources.displayMetrics.density
    val scale = pixels / viewportHeight
    val bitmap = Bitmap.createBitmap((viewportWidth * scale).toInt().coerceAtLeast(1), pixels.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap).apply { scale(scale, scale) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (node in root) {
        if (node !is VectorPath) continue
        paint.style = if (node.stroke != null) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = node.strokeLineWidth
        canvas.drawPath(node.pathData.toPath().asAndroidPath(), paint)
    }
    return bitmap
}
