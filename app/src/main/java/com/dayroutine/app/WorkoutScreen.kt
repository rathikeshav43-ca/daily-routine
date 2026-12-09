@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.annotation.SuppressLint
import androidx.compose.material3.TabRow
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Shared state for the workout area: which sheet is open. */
class WUi {
    var tab by mutableIntStateOf(0)
    var exSheet by mutableStateOf<String?>(null)
    var log by mutableStateOf<Triple<String?, Int, String>?>(null)
    var profileEdit by mutableStateOf<String?>(null) // "" = new profile, id = edit
}

@Composable
fun WorkoutScreen(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val v = W.version.intValue
    val ui = remember { WUi() }
    if (!W.migrated) { MigrateFromWeb(); return }
    val prof = remember(v) { W.active() }
    if (prof == null) { ProfileForm(null, onboarding = true) { }; return }
    val req = nav.workoutLog
    LaunchedEffect(req) {
        if (req != null) {
            val x = if (req.isEmpty() || !WL.complete(prof)) null else WL.generateWeek(prof, W.plan())[weekdayIdx(LocalDate.now())]?.exercises?.firstOrNull { it.ex.name == req }
            ui.log = Triple(req.ifEmpty { null }, x?.sets ?: 3, x?.reps ?: ""); nav.workoutLog = null
        }
    }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            WHeader(ui)
            val tabs = listOf("Today", "Train", "Diet", "Progress", "History")
            // five fixed tabs fit any phone; a scrolling row cut "History"/"Today" off at the edges
            TabRow(selectedTabIndex = ui.tab, containerColor = p.bg, contentColor = p.ac, divider = {}) {
                tabs.forEachIndexed { i, t ->
                    Tab(selected = ui.tab == i, onClick = { ui.tab = i },
                        text = { Text(t, fontWeight = FontWeight.SemiBold, fontSize = capSp(13f, 1.0f), maxLines = 1, softWrap = false, color = if (ui.tab == i) p.ac else p.mu) })
                }
            }
            Box(Modifier.weight(1f)) {
                when (ui.tab) {
                    0 -> WToday(ui, nav)
                    1 -> WTrain(ui)
                    2 -> WDiet(ui)
                    3 -> WProgress(ui)
                    else -> WHistory(act, ui)
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { ui.log = Triple(null, 3, "") }, containerColor = p.ac, contentColor = p.acTx,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), icon = { Icon(Ico.plus, "Log set") }, text = { Text("Log set") })
    }
    ui.exSheet?.let { ExerciseSheet(it, ui) { ui.exSheet = null } }
    ui.log?.let { (name, sets, reps) -> LogSetSheet(name, sets, reps) { ui.log = null } }
    ui.profileEdit?.let { id -> ProfileForm(if (id.isEmpty()) null else W.profiles().firstOrNull { it.str("id") == id }, onboarding = false) { ui.profileEdit = null } }
}

/** One-time move of any Rep Ledger data saved by the Release-5 web version on this phone. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MigrateFromWeb() {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Setting up your workout space…", color = p.mu)
        AndroidView(modifier = Modifier.size(1.dp), factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                addJavascriptInterface(object {
                    @JavascriptInterface fun migrate(json: String) {
                        post {
                            val docs = if (json.isBlank()) null else try { JSONObject(json) } catch (e: Exception) { null }
                            if (docs != null && docs.optJSONObject("core") != null && W.profiles().isEmpty()) W.replaceAll(docs)
                            W.migrated = true; W.version.intValue++
                        }
                    }
                }, "Android")
                loadUrl("file:///android_asset/migrate.html")
            }
        })
    }
}

@Composable
private fun WHeader(ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val prof = W.active() ?: return
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Train · eat · log · repeat", color = p.mu, fontSize = 13.sp)
            Text("Workout", color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Box {
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(20.dp)).clickable { open = true }
                .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(prof.str("name"))
                Text(" ${prof.str("name")} ▾", color = p.tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Edit body stats & goals") }, onClick = { open = false; ui.profileEdit = prof.str("id") })
                HorizontalDivider()
                W.profiles().forEach { pr ->
                    DropdownMenuItem(text = { Text((if (pr.str("id") == prof.str("id")) "✓ " else "    ") + pr.str("name")) },
                        onClick = { open = false; W.setActive(pr.str("id")); toast(ctx, "Switched to ${pr.str("name")}") })
                }
                DropdownMenuItem(text = { Text("+ Add profile") }, onClick = { open = false; ui.profileEdit = "" })
                if (W.profiles().size > 1) DropdownMenuItem(text = { Text("Delete ${prof.str("name")}…", color = p.bad) }, onClick = {
                    open = false
                    confirm(ctx, "Delete ${prof.str("name")} and all their logs, diary and plans? This can't be undone.", "Delete") {
                        W.deleteProfile(prof.str("id")); toast(ctx, "Profile deleted")
                    }
                })
            }
        }
    }
}

@Composable
fun Avatar(name: String, size: Int = 22) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0xFF7C3AED)), contentAlignment = Alignment.Center) {
        Text(initials(name), color = Color.White, fontSize = (size * 0.45f).sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- small shared widgets
@Composable
fun SelectField(label: String, options: List<Pair<String, String>>, value: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Lab(label)
        Box {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg).border(1.dp, p.line, RoundedCornerShape(12.dp))
                .clickable { open = true }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(options.firstOrNull { it.first == value }?.second ?: "Choose…", color = p.tx, fontSize = 15.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("▾", color = p.mu)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (k, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { open = false; onPick(k) }) }
            }
        }
    }
}

@Composable
fun NumField(label: String, value: String, modifier: Modifier = Modifier, hint: String = "", onChange: (String) -> Unit) {
    Column(modifier) {
        Lab(label)
        OutlinedTextField(value = value, onValueChange = onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(hint) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
}

@Composable
fun ChipToggle(t: String, on: Boolean, color: Color = LocalPal.current.ac, onClick: () -> Unit) {
    val p = LocalPal.current
    Text(t, color = if (on) p.tx else p.mu, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) color.copy(alpha = 0.18f) else p.sf)
            .border(1.dp, if (on) color else p.line, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

@Composable
fun PrimaryBtn(t: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Button(onClick = onClick, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text(t) }
}

@Composable
fun GhostBtn(t: String, modifier: Modifier = Modifier, color: Color = LocalPal.current.tx, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text(t, color = color, fontSize = 13.sp) }
}

@Composable
fun Stat(v: String, l: String, modifier: Modifier = Modifier, color: Color = LocalPal.current.tx) {
    val p = LocalPal.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(p.sf2).padding(12.dp)) {
        Text(v, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(l, color = p.mu, fontSize = 11.5.sp, maxLines = 2, lineHeight = 14.sp)
    }
}

/** Calories / protein / carbs / fat tiles, optionally against what was eaten. */
@Composable
fun TargetTiles(t: Targets, eaten: Macro?) {
    val p = LocalPal.current
    val rows = listOf(
        listOf(Triple("Calories", t.kcal to (eaten?.kcal ?: 0.0), "kcal" to p.ac), Triple("Protein", t.p to (eaten?.p ?: 0.0), "g" to Color(0xFF3B82F6))),
        listOf(Triple("Carbs", t.c to (eaten?.c ?: 0.0), "g" to Color(0xFFF59E0B)), Triple("Fat", t.f to (eaten?.f ?: 0.0), "g" to Color(0xFF7C3AED))))
    rows.forEach { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            r.forEach { (k, vals, uc) ->
                val (tgt, got) = vals; val (unit, col) = uc
                val over = eaten != null && got > tgt * 1.08
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(p.sf2).padding(12.dp)) {
                    Text(k.uppercase(), color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${Math.round(if (eaten != null) got else tgt.toDouble())}", color = p.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(" $unit", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    Text(if (eaten != null) "of $tgt $unit · ${if (got > tgt) "${Math.round(got - tgt)} over" else "${Math.round(tgt - got)} left"}" else "per day",
                        color = p.mu, fontSize = 11.5.sp)
                    val frac = if (eaten != null) minOf(1f, (got / maxOf(1, tgt)).toFloat()) else 1f
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)).background(p.line)) {
                        Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(4.dp)).background(if (over) p.bad else col))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- muscle map (drawn from Rep Ledger's shapes)
private val BACK_SET = setOf("traps", "delt_r", "upper_back", "lats", "lower_back", "triceps", "glutes", "hamstrings")
private val FRONT_SET = setOf("delt_f", "delt_s", "chest", "biceps", "abs", "obliques", "quads", "adductors")
private val LOWER = setOf("glutes", "quads", "hamstrings", "adductors", "calves")

private fun inPoly(x: Float, y: Float, pts: List<Pair<Float, Float>>): Boolean {
    var inside = false; var j = pts.size - 1
    for (i in pts.indices) {
        val (xi, yi) = pts[i]; val (xj, yj) = pts[j]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}
private fun inEll(x: Float, y: Float, cx: Float, cy: Float, rx: Float, ry: Float, rotDeg: Float): Boolean {
    val r = Math.toRadians(-rotDeg.toDouble()); val dx = x - cx; val dy = y - cy
    val ux = dx * Math.cos(r) - dy * Math.sin(r); val uy = dx * Math.sin(r) + dy * Math.cos(r)
    return (ux / rx) * (ux / rx) + (uy / ry) * (uy / ry) <= 1.0
}

/** view: "front", "back", "both" or "auto" (picks the side with more primary muscles). */
@Composable
fun MuscleMap(pri: List<String>, sec: List<String>, modifier: Modifier = Modifier, sel: List<String> = emptyList(), view: String = "both",
              crop: Boolean = false, labels: Boolean = false, onTap: ((String) -> Unit)? = null) {
    val p = LocalPal.current
    val muscleCol = if (p.dark) Color(0xFF2F3442) else Color(0xFFDFE2EA)
    val bodyCol = if (p.dark) Color(0xFF232835) else Color(0xFFECEEF4)
    val selCol = Color(0xFF3B82F6)
    var vw = view
    if (vw == "auto") vw = if (pri.count { it in BACK_SET } > pri.count { it in FRONT_SET }) "back" else "front"
    val h = if (labels) 196f else 180f
    var vb = floatArrayOf(12f, 0f, 76f, h)
    if (crop) {
        val lo = pri.count { it in LOWER }; val up = pri.size - lo
        if (lo > 0 && up == 0) vb = floatArrayOf(14f, 80f, 72f, 100f) else if (up > 0 && lo == 0) vb = floatArrayOf(14f, 18f, 72f, 76f)
    }
    if (vw == "both") vb = floatArrayOf(8f, 0f, 194f, h)
    val sides: List<Pair<Float, Boolean>> = when (vw) { "front" -> listOf(0f to true); "back" -> listOf(0f to false); else -> listOf(0f to true, 102f to false) }
    fun colorOf(m: String) = when { m in sel -> selCol; m in pri -> p.ac; m in sec -> p.ac.copy(alpha = 0.42f); else -> muscleCol }
    val box = vb
    val tapMod = if (onTap != null) Modifier.pointerInput(sides, box) {
        detectTapGestures { o ->
            val s = minOf(size.width / box[2], size.height / box[3])
            val ox = (size.width - box[2] * s) / 2; val oy = (size.height - box[3] * s) / 2
            val x = (o.x - ox) / s + box[0]; val y = (o.y - oy) / s + box[1]
            for ((dx, front) in sides) {
                for (sh in if (front) WD.mapFront else WD.mapBack) {
                    for (mir in if (sh.centre) listOf(false) else listOf(false, true)) {
                        val px = x - dx
                        val hit = if (sh.pts != null) inPoly(px, y, sh.pts.map { (a, b) -> (if (mir) 100 - a else a) to b })
                        else sh.ell?.let { e -> inEll(px, y, if (mir) 100 - e[0] else e[0], e[1], e[2], e[3], if (mir) -e.getOrElse(4) { 0f } else e.getOrElse(4) { 0f }) } == true
                        if (hit) { onTap(sh.m); return@detectTapGestures }
                    }
                }
            }
        }
    } else Modifier
    Canvas(modifier.aspectRatio(box[2] / box[3]).then(tapMod)) {
        val s = minOf(size.width / box[2], size.height / box[3])
        val ox = (size.width - box[2] * s) / 2; val oy = (size.height - box[3] * s) / 2
        withTransform({ translate(ox, oy); scale(s, s, Offset.Zero); translate(-box[0], -box[1]) }) {
            for ((dx, front) in sides) translate(dx, 0f) {
                for (b in if (front) WD.mapFrontBody else WD.mapBackBody) drawBody(b, bodyCol)
                for (sh in if (front) WD.mapFront else WD.mapBack) {
                    val col = colorOf(sh.m)
                    for (mir in if (sh.centre) listOf(false) else listOf(false, true)) {
                        if (sh.pts != null) {
                            val path = Path()
                            sh.pts.forEachIndexed { i, (a, b) -> val xx = if (mir) 100 - a else a; if (i == 0) path.moveTo(xx, b) else path.lineTo(xx, b) }
                            path.close()
                            drawPath(path, col); drawPath(path, p.bg, style = Stroke(0.6f))
                        } else sh.ell?.let { e ->
                            val cx = if (mir) 100 - e[0] else e[0]; val rot = e.getOrElse(4) { 0f }.let { if (mir) -it else it }
                            rotate(rot, Offset(cx, e[1])) {
                                drawOval(col, Offset(cx - e[2], e[1] - e[3]), Size(e[2] * 2, e[3] * 2))
                                drawOval(p.bg, Offset(cx - e[2], e[1] - e[3]), Size(e[2] * 2, e[3] * 2), style = Stroke(0.6f))
                            }
                        }
                    }
                }
                if (labels) drawLabel(if (front) "FRONT" else "BACK", 50f, 190f, p.mu, 7f)
            }
        }
    }
}

private fun DrawScope.drawBody(b: BShape, col: Color) {
    val v = b.v
    when (b.t) {
        "c" -> drawCircle(col, v[2], Offset(v[0], v[1]))
        "r" -> drawRoundRect(col, Offset(v[0], v[1]), Size(v[2], v[3]), androidx.compose.ui.geometry.CornerRadius(v[4], v[4]))
        else -> drawOval(col, Offset(v[0] - v[2], v[1] - v[3]), Size(v[2] * 2, v[3] * 2))
    }
}

fun DrawScope.drawLabel(t: String, x: Float, y: Float, col: Color, sizePx: Float, align: Paint.Align = Paint.Align.CENTER) {
    drawContext.canvas.nativeCanvas.drawText(t, x, y, Paint().apply { color = col.toArgb(); textSize = sizePx; textAlign = align; isAntiAlias = true; isFakeBoldText = true })
}

// ---------------------------------------------------------------- charts
@Composable
fun DualTrend(labels: List<String>, a: List<Double>, b: List<Double>, ca: Color, cb: Color) {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val pl = 34.dp.toPx(); val pr = 34.dp.toPx(); val pt = 10.dp.toPx(); val pb = 22.dp.toPx()
        val w = size.width - pl - pr; val h = size.height - pt - pb; val n = labels.size
        val ma = (a.maxOrNull() ?: 1.0) * 1.15; val mb = (b.maxOrNull() ?: 1.0) * 1.15
        val ls = 9.sp.toPx()
        for (t in 0..4) {
            val gy = pt + h - h * t / 4
            drawLine(p.line, Offset(pl, gy), Offset(size.width - pr, gy), 1f)
            drawLabel("${Math.round(ma * t / 4)}", pl - 4, gy + ls / 3, p.mu, ls, Paint.Align.RIGHT)
            drawLabel("${Math.round(mb * t / 4)}", size.width - pr + 4, gy + ls / 3, p.mu, ls, Paint.Align.LEFT)
        }
        fun x(i: Int) = if (n == 1) pl + w / 2 else pl + w * i / (n - 1)
        val step = if (n > 6) Math.ceil(n / 6.0).toInt() else 1
        labels.forEachIndexed { i, l -> if (i % step == 0 || i == n - 1) drawLabel(shortDate(l), x(i), size.height - 4, p.mu, ls) }
        listOf(a to (ca to ma), b to (cb to mb)).forEach { (s, cm) ->
            val (col, mx) = cm
            val path = Path()
            s.forEachIndexed { i, v -> val y = (pt + h - v / mx * h).toFloat(); if (i == 0) path.moveTo(x(i), y) else path.lineTo(x(i), y); drawCircle(col, 3.dp.toPx(), Offset(x(i), y)) }
            drawPath(path, col, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
fun Bars(labels: List<String>, values: List<Double>, color: Color, height: Int = 170) {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        val pt = 16.dp.toPx(); val pb = 20.dp.toPx(); val h = size.height - pt - pb; val n = values.size
        val max = (values.maxOrNull() ?: 1.0).let { if (it <= 0) 1.0 else it * 1.2 }
        val gap = (if (n > 7) 4 else 14).dp.toPx(); val bw = (size.width - gap * (n - 1)) / n
        val ls = (if (n > 7) 8 else 10).sp.toPx()
        values.forEachIndexed { i, v ->
            val bx = i * (bw + gap); val bh = (v / max * h).toFloat(); val by = pt + h - bh
            drawRoundRect(color, Offset(bx, by), Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(4f, 4f))
            if (v > 0) drawLabel("${Math.round(v)}", bx + bw / 2, by - 4, p.tx, ls)
            drawLabel(labels[i], bx + bw / 2, size.height - 4, p.mu, ls)
        }
        drawLine(p.line, Offset(0f, pt + h), Offset(size.width, pt + h), 1f)
    }
}

@Composable
fun WeightTrend(pts: List<Pair<String, Double>>, target: Double?) {
    val p = LocalPal.current
    val col = Color(0xFF7C3AED)
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val pl = 34.dp.toPx(); val pr = 10.dp.toPx(); val pt = 10.dp.toPx(); val pb = 22.dp.toPx()
        val w = size.width - pl - pr; val h = size.height - pt - pb; val n = pts.size
        val vals = pts.map { it.second } + listOfNotNull(target)
        val lo = Math.floor((vals.minOrNull() ?: 0.0) - 1); val hi = Math.ceil((vals.maxOrNull() ?: 1.0) + 1)
        fun x(i: Int) = if (n == 1) pl + w / 2 else pl + w * i / (n - 1)
        fun y(v: Double) = (pt + h - (v - lo) / (hi - lo) * h).toFloat()
        val ls = 9.sp.toPx()
        for (t in 0..4) { val v = lo + (hi - lo) * t / 4; drawLine(p.line, Offset(pl, y(v)), Offset(size.width - pr, y(v)), 1f); drawLabel(num(Math.round(v * 10) / 10.0), pl - 4, y(v) + ls / 3, p.mu, ls, Paint.Align.RIGHT) }
        if (target != null) drawLine(p.ok, Offset(pl, y(target)), Offset(size.width - pr, y(target)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        val step = if (n > 6) Math.ceil(n / 6.0).toInt() else 1
        val path = Path()
        pts.forEachIndexed { i, (d, kg) ->
            if (i == 0) path.moveTo(x(i), y(kg)) else path.lineTo(x(i), y(kg))
            drawCircle(col, (if (i == n - 1) 4.5f else 3f).dp.toPx(), Offset(x(i), y(kg)))
            if (i % step == 0 || i == n - 1) drawLabel(shortDate(d), x(i), size.height - 4, p.mu, ls)
        }
        drawPath(path, col, style = Stroke(2.dp.toPx()))
    }
}

// ---------------------------------------------------------------- exercise guide
@Composable
fun ExerciseSheet(name: String, ui: WUi, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val e = WD.exBy[name.lowercase()]
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp)) {
            Text(name, color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (e == null) {
                Text("This is a custom exercise, so there's no guide for it yet.", color = p.mu, modifier = Modifier.padding(top = 8.dp))
                PrimaryBtn("Log this exercise", Modifier.padding(top = 16.dp)) { onClose(); ui.log = Triple(name, 3, "") }
                return@Column
            }
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(e.category, e.equipment, listOf("", "Beginner", "Intermediate", "Advanced")[e.lvl.coerceIn(0, 3)],
                    mapOf("c" to "Compound", "i" to "Isolation", "t" to "Timed / conditioning")[e.kind] ?: "").forEach { Pill(it) }
            }
            MuscleMap(e.pri, e.sec, Modifier.fillMaxWidth().padding(vertical = 12.dp), labels = true)
            Text("● Primary: " + e.pri.joinToString(", ") { WD.muscles[it] ?: it }, color = p.ac, fontSize = 12.5.sp)
            if (e.sec.isNotEmpty()) Text("● Secondary: " + e.sec.joinToString(", ") { WD.muscles[it] ?: it }, color = p.ac.copy(alpha = 0.6f), fontSize = 12.5.sp)
            Lab("How to do it")
            e.steps.forEachIndexed { i, s -> Text("${i + 1}.  $s", color = p.tx, fontSize = 14.5.sp, modifier = Modifier.padding(bottom = 6.dp)) }
            Lab("Form cues")
            e.cues.forEach { Text("✓  $it", color = p.tx, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp)) }
            Lab("Common mistakes")
            e.avoid.forEach { Text("✗  $it", color = p.tx, fontSize = 14.sp, modifier = Modifier.padding(bottom = 5.dp)) }
            if (e.note.isNotEmpty()) Text(e.note, color = p.tx, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22F59E0B)).padding(10.dp))
            WL.lastEntryFor(e.name)?.let { last ->
                Text("Your last log (${shortDate(last.str("date"))}): " + WL.sets(last).joinToString(", ") { "${it.first}×${num(it.second)} kg" },
                    color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            }
            BtnRow(Modifier.padding(top = 16.dp)) {
                GhostBtn("Watch form demos ↗") {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(e.name + " exercise proper form")))) } catch (x: Exception) { }
                }
                PrimaryBtn("Log this") { onClose(); ui.log = Triple(e.name, 3, "") }
            }
        }
    }
}

// ---------------------------------------------------------------- log a set
@Composable
fun LogSetSheet(name0: String?, setCount: Int, reps: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val last = remember { name0?.let { WL.lastEntryFor(it) } }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var name by remember { mutableStateOf(name0 ?: "") }
    val lastW = last?.let { WL.maxW(it) }
    val rows = remember { mutableStateListOf<Pair<String, String>>().apply { repeat(maxOf(1, setCount)) { add("" to (lastW?.let { num(it) } ?: "")) } } }
    var duration by remember { mutableStateOf("") }
    var diff by remember { mutableStateOf("Moderate") }
    var remarks by remember { mutableStateOf("") }
    var browse by remember { mutableStateOf(false) }
    var cat by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text("Log a set", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (name0 != null) Text("Plan: $setCount × ${reps.ifEmpty { "—" }}" + (last?.let { " · last time " + WL.sets(it).joinToString(", ") { s -> "${s.first}×${num(s.second)}" } + " kg" } ?: ""),
                color = p.ac, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(p.acT).padding(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Lab("Exercise")
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Back Squat") })
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Lab("Date")
                    GhostBtn(if (date == LocalDate.now()) "Today" else date.nice()) { pickDate(ctx, date) { date = it } }
                }
            }
            val sugg = remember(name) { if (name.length < 2) emptyList() else WL.allExerciseNames().filter { it.contains(name, true) && !it.equals(name, true) }.take(5) }
            if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sugg.forEach { s -> ChipToggle(s, false) { name = s } }
            }
            Text(if (browse) "Hide exercise library ▴" else "Browse exercise library ▾", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 10.dp).clickable { browse = !browse })
            if (browse) {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search exercises…") })
                FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf("All") + WD.libCats).forEach { c -> ChipToggle(c, (c == "All" && cat == null) || c == cat) { cat = if (c == "All") null else c } }
                }
                val custom = W.customExercises().objs().map { Triple(it.str("name"), it.str("category"), it.str("equipment")) }
                val all = (WD.ex.map { Triple(it.name, it.category, it.equipment) } + custom).filter { (n, c, _) -> (cat == null || c == cat) && (q.isBlank() || n.contains(q, true)) }.sortedBy { it.first }
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    all.forEach { (n, _, eq) ->
                        Row(Modifier.fillMaxWidth().clickable { name = n; browse = false }.padding(vertical = 9.dp, horizontal = 4.dp)) {
                            Text(n, color = p.tx, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text(eq, color = p.mu, fontSize = 12.sp)
                        }
                    }
                }
                if (name.isNotBlank() && WL.allExerciseNames().none { it.equals(name, true) }) {
                    var cc by remember { mutableStateOf(WD.libCats.first()) }
                    var ce by remember { mutableStateOf(WD.eqTypes.first()) }
                    Lab("Add “$name” as a custom exercise")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectField("Category", WD.libCats.map { it to it }, cc, Modifier.weight(1f)) { cc = it }
                        SelectField("Equipment", WD.eqTypes.map { it to it }, ce, Modifier.weight(1f)) { ce = it }
                    }
                    GhostBtn("Add custom exercise", Modifier.padding(top = 8.dp)) {
                        W.customExercises().put(JSONObject().put("name", name.trim()).put("category", cc).put("equipment", ce).put("custom", true)); W.persist()
                        browse = false; toast(ctx, "Custom exercise added")
                    }
                }
            }
            Lab("Sets (reps × kg, 0 kg for bodyweight)")
            rows.forEachIndexed { i, (r, kg) ->
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = p.mu, modifier = Modifier.width(22.dp))
                    OutlinedTextField(value = r, onValueChange = { rows[i] = it to rows[i].second }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text("Reps") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(value = kg, onValueChange = { rows[i] = rows[i].first to it }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text("kg") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    TextButton(onClick = { if (rows.size > 1) rows.removeAt(i) }) { Text("✕", color = p.mu) }
                }
            }
            TextButton(onClick = { rows.add("" to (rows.lastOrNull()?.second ?: "")) }) { Text("+ Add set", color = p.ac) }
            NumField("Duration (min)", duration, hint = "e.g. 45") { duration = it }
            Lab("Difficulty")
            Seg(listOf("Easy" to "Easy", "Moderate" to "Moderate", "Hard" to "Hard", "Max" to "Max"), diff) { diff = it }
            Lab("Remarks (optional)")
            OutlinedTextField(value = remarks, onValueChange = { remarks = it }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Form notes, pain, PR attempt…") })
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                GhostBtn("Cancel") { onClose() }
                Spacer(Modifier.width(8.dp))
                PrimaryBtn("Save entry") {
                    val sets = rows.mapNotNull { (r, kg) -> r.trim().toIntOrNull()?.let { JSONObject().put("reps", it).put("weight", kg.trim().toDoubleOrNull() ?: 0.0) } }
                    when {
                        name.isBlank() -> toast(ctx, "Name the exercise")
                        sets.isEmpty() -> toast(ctx, "Add at least one set with reps")
                        else -> {
                            W.addEntry(JSONObject().put("id", "e${System.currentTimeMillis()}${uid().take(5)}").put("profileId", W.pid()).put("date", date.k())
                                .put("exercise", name.trim()).put("sets", JSONArray(sets)).put("duration", duration.toIntOrNull() ?: JSONObject.NULL)
                                .put("difficulty", diff).put("remarks", remarks.trim()))
                            val ticked = Track.markWorkoutDone(date)
                            toast(ctx, if (ticked) "Entry saved · Gym block marked done ✓" else "Entry saved")
                            onClose()
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- profile form (onboarding + edit)
@Composable
fun ProfileForm(existing: JSONObject?, onboarding: Boolean, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val e = existing ?: JSONObject()
    var name by remember { mutableStateOf(e.str("name")) }
    var sex by remember { mutableStateOf(e.str("sex", "m")) }
    var age by remember { mutableStateOf(e.optDouble("age").let { if (it.isNaN()) "" else num(it) }) }
    var height by remember { mutableStateOf(e.optDouble("height").let { if (it.isNaN()) "" else num(it) }) }
    var weight by remember { mutableStateOf(e.optDouble("weight").let { if (it.isNaN()) "" else num(it) }) }
    var target by remember { mutableStateOf(e.optDouble("targetWeight").let { if (it.isNaN()) "" else num(it) }) }
    var goal by remember { mutableStateOf(e.str("goal", "recomp")) }
    var activity by remember { mutableStateOf(e.str("activity", "mod")) }
    var diet by remember { mutableStateOf(e.str("diet", "veg")) }
    var cuisine by remember { mutableStateOf(e.str("cuisine", "in")) }
    var meals by remember { mutableStateOf(e.str("meals", "4")) }
    var supp by remember { mutableStateOf(e.str("supplements", "yes")) }
    var exclude by remember { mutableStateOf(e.str("exclude")) }
    var days by remember { mutableStateOf(e.str("days", "4")) }
    var expv by remember { mutableStateOf(e.str("exp", "int")) }
    var equip by remember { mutableStateOf(e.str("equip", "gym")) }
    val focus = remember { mutableStateListOf<String>().apply { addAll(WL.focusList(e)) } }

    fun save() {
        val a = age.toDoubleOrNull(); val h = height.toDoubleOrNull(); val w = weight.toDoubleOrNull()
        when {
            name.isBlank() -> { toast(ctx, "Enter a name first"); return }
            a == null || a < 14 || a > 90 -> { toast(ctx, "Enter an age between 14 and 90"); return }
            h == null || h < 120 || h > 230 -> { toast(ctx, "Enter height in cm (120–230)"); return }
            w == null || w < 30 || w > 250 -> { toast(ctx, "Enter weight in kg (30–250)"); return }
        }
        val o = if (existing != null) JSONObject(existing.toString()) else JSONObject().put("id", "p${System.currentTimeMillis()}").put("createdAt", LocalDate.now().k())
        val weightChanged = existing == null || existing.optDouble("weight") != w
        o.put("name", name.trim()).put("sex", sex).put("age", a!!.toInt()).put("height", h!!).put("weight", w!!)
            .put("targetWeight", target.toDoubleOrNull() ?: JSONObject.NULL).put("goal", goal).put("activity", activity).put("diet", diet)
            .put("cuisine", cuisine).put("meals", meals.toInt()).put("supplements", supp).put("exclude", exclude.trim()).put("days", days.toInt())
            .put("exp", expv).put("equip", equip).put("focus", JSONArray(focus.toList()))
        W.saveProfile(o)
        if (existing == null) W.setActive(o.str("id"))
        if (weightChanged) W.addWeight(LocalDate.now().k(), w, null)
        toast(ctx, if (existing == null) "Profile ready. Your plan is in Today and Train." else "Profile updated")
        onClose()
    }

    val form: @Composable () -> Unit = {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (existing == null) "Set up your profile" else "Body stats & goals", color = p.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text("Your stats and goal drive your calories, macros, meal plan and weekly training split. You can change any of this later.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            SectionLabel("You")
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Keshav") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectField("Sex (for calories)", listOf("m" to "Male", "f" to "Female"), sex, Modifier.weight(1f)) { sex = it }
                NumField("Age", age, Modifier.weight(1f), "years") { age = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Height (cm)", height, Modifier.weight(1f), "172") { height = it }
                NumField("Weight (kg)", weight, Modifier.weight(1f), "78") { weight = it }
                NumField("Target (kg)", target, Modifier.weight(1f), "opt.") { target = it }
            }
            SectionLabel("Goal and lifestyle")
            SelectField("Main goal", WD.goals.values.map { it.key to it.label }, goal) { goal = it }
            SelectField("Activity level (including workouts)", WD.activity.map { (k, v) -> k to v.second }, activity) { activity = it }
            SectionLabel("Food")
            SelectField("Diet", WD.diets.map { (k, d) -> k to d.label }, diet) { diet = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectField("Meal style", WD.cuisines.map { it.key to it.value }, cuisine, Modifier.weight(1f)) { cuisine = it }
                SelectField("Meals per day", listOf("3" to "3 meals", "4" to "3 + 1 snack", "5" to "3 + 2 snacks"), meals, Modifier.weight(1f)) { meals = it }
            }
            SelectField("Protein powder", listOf("yes" to "Yes, fine to include", "no" to "No, whole foods only"), supp) { supp = it }
            Lab("Foods to avoid (comma separated)")
            OutlinedTextField(value = exclude, onValueChange = { exclude = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. peanut, mushroom, fish") })
            SectionLabel("Training")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectField("Days / week", (2..6).map { "$it" to "$it days" }, days, Modifier.weight(1f)) { days = it }
                SelectField("Experience", WD.exp.map { it.key to it.value }, expv, Modifier.weight(1f)) { expv = it }
            }
            SelectField("Equipment", WD.equip.map { it.key to it.value }, equip) { equip = it }
            Lab("Muscles to prioritise (adds extra sets and exercises)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WD.focusGroups.keys.forEach { g -> ChipToggle(g, g in focus, Color(0xFF7C3AED)) { if (g in focus) focus.remove(g) else focus.add(g) } }
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.End) {
                if (!onboarding) { GhostBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp)) }
                PrimaryBtn(if (existing == null) "Create profile" else "Save") { save() }
            }
        }
    }
    if (onboarding) Box(Modifier.fillMaxSize().background(p.bg)) { form() }
    else ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) { form() }
}
