@file:OptIn(ExperimentalMaterial3Api::class)

package com.dayroutine.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

// ---------------------------------------------------------------- palette
data class Pal(
    val bg: Color, val sf: Color, val sf2: Color, val line: Color, val tx: Color, val mu: Color,
    val ac: Color, val acT: Color, val acTx: Color, val ok: Color, val warn: Color, val bad: Color, val dark: Boolean,
)

val LightPal = Pal(Color(0xFFF5F6FA), Color.White, Color(0xFFEEF0F6), Color(0xFFE3E6EE), Color(0xFF141826), Color(0xFF6B7385),
    Color(0xFF4F6BFF), Color(0x1F4F6BFF), Color.White, Color(0xFF16A34A), Color(0xFFD97706), Color(0xFFE5484D), false)
val DarkPal = Pal(Color(0xFF0C0E13), Color(0xFF161922), Color(0xFF1F232E), Color(0xFF2A2F3C), Color(0xFFECEEF4), Color(0xFF8E95A7),
    Color(0xFF8197FF), Color(0x268197FF), Color(0xFF0B1020), Color(0xFF4ADE80), Color(0xFFFBBF24), Color(0xFFFF6B6B), true)
val LocalPal = staticCompositionLocalOf { LightPal }

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DarkPal else LightPal
    val scheme = if (dark) darkColorScheme(
        primary = p.ac, onPrimary = p.acTx, secondaryContainer = p.acT, onSecondaryContainer = p.ac,
        background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx, surfaceVariant = p.sf2,
        onSurfaceVariant = p.mu, outline = p.line, outlineVariant = p.line, error = p.bad,
    ) else lightColorScheme(
        primary = p.ac, onPrimary = p.acTx, secondaryContainer = p.acT, onSecondaryContainer = p.ac,
        background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx, surfaceVariant = p.sf2,
        onSurfaceVariant = p.mu, outline = p.line, outlineVariant = p.line, error = p.bad,
    )
    MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalPal provides p) { content() } }
}

// ---------------------------------------------------------------- icons (stroke style, tinted by Icon)
private fun ico(name: String, vararg d: String, w: Float = 2f): ImageVector {
    val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    d.forEach {
        b.addPath(pathData = addPathNodes(it), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = w,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
    return b.build()
}

object Ico {
    val today = ico("today", "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0", "M12 7v5l3 2")
    val workout = ico("workout", "M6.5 6.5v11", "M17.5 6.5v11", "M3 9.5v5", "M21 9.5v5", "M6.5 12h11")
    val journal = ico("journal", "M5 4h11a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3V4z", "M9 9h6", "M9 13h4")
    val insights = ico("insights", "M3 3v18h18", "M7 16v-3", "M12 16V8", "M17 16v-6")
    val calendar = ico("calendar", "M4 6a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z", "M4 10h16", "M8 2v4", "M16 2v4", "M8 14h.01", "M12 14h.01", "M16 14h.01")
    val money = ico("money", "M3 7a2 2 0 0 1 2-2h12v4", "M3 7v10a2 2 0 0 0 2 2h14V9H5a2 2 0 0 1-2-2z", "M16 14h.01")
    val more = ico("more", "M5 12h.01", "M12 12h.01", "M19 12h.01", w = 3.2f)
    val back = ico("back", "M15 18l-6-6 6-6")
    val chev = ico("chev", "M9 18l6-6-6-6")
    val plus = ico("plus", "M12 5v14", "M5 12h14")
    val close = ico("close", "M6 6l12 12", "M18 6L6 18")
    val trash = ico("trash", "M4 7h16", "M10 11v6", "M14 11v6", "M6 7l1 13h10l1-13", "M9 7V4h6v3")
    val camera = ico("camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M9,13a3,3 0 1,0 6,0a3,3 0 1,0 -6,0")
    val image = ico("image", "M4 5h16v14H4z", "M8.5,9.5a1.5,1.5 0 1,0 0.01,0", "M20 15l-5-5L5 19")
    val lock = ico("lock", "M6 11h12v10H6z", "M8 11V7a4 4 0 0 1 8 0v4")
}

// ---------------------------------------------------------------- building blocks
@Composable
fun SectionLabel(t: String, modifier: Modifier = Modifier) {
    Text(t.uppercase(), color = LocalPal.current.mu, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
        modifier = modifier.padding(start = 6.dp, top = 22.dp, bottom = 6.dp))
}

@Composable
fun CardBox(modifier: Modifier = Modifier, pad: Int = 14, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(p.sf)
        .border(1.dp, p.line, RoundedCornerShape(18.dp)).padding(pad.dp), content = content)
}

@Composable
fun Pill(t: String, fg: Color = LocalPal.current.mu, bg: Color = LocalPal.current.sf2, onClick: (() -> Unit)? = null) {
    Text(t, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 10.dp, vertical = 5.dp))
}

/** Compact segmented choice. */
@Composable
fun Seg(options: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.sf2).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (k, label) ->
            val on = k == value
            Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) p.sf else Color.Transparent)
                .clickable { onPick(k) }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (on) p.tx else p.mu, fontSize = if (options.size >= 4) 12.sp else 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
fun Lab(t: String) {
    if (t.isEmpty()) return
    // one line only, so fields placed side by side stay aligned
    Text(t.uppercase(), color = LocalPal.current.mu, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp, bottom = 7.dp))
}

/** A group of buttons that wraps onto a second line instead of running off the screen. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BtnRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
fun SwitchRow(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = p.mu, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = p.ac, checkedThumbColor = p.acTx))
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Ico.back, "Back", tint = p.tx) }
        Text(title, color = p.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Tappable time box that opens the phone's own clock picker. */
@Composable
fun TimeField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    Column(modifier) {
        Lab(label)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg).border(1.dp, p.line, RoundedCornerShape(12.dp))
            .clickable {
                val m = tm(value)
                TimePickerDialog(ctx, { _, h, mi -> onChange(hhmm(h * 60 + mi)) }, m / 60, m % 60, true).show()
            }.padding(14.dp)) {
            Text(value, color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

fun pickDate(ctx: android.content.Context, d: LocalDate, onPick: (LocalDate) -> Unit) {
    DatePickerDialog(ctx, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
}

@Composable
fun Dot(c: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(50)).background(c))
}


/** Text that follows the system font size but stops growing at [max]× — for tab bars and labels that must fit one line. */
@Composable
fun capSp(base: Float, max: Float = 1.1f): androidx.compose.ui.unit.TextUnit {
    val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
    return (base * minOf(fs, max) / fs).sp
}
