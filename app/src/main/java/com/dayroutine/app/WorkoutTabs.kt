@file:OptIn(ExperimentalLayoutApi::class)

package com.dayroutine.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

@Composable
fun TabScroll(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 96.dp)) { content() }
}

@Composable
private fun NeedStats(ui: WUi) {
    val p = LocalPal.current
    CardBox {
        Text("Add your body stats to unlock plans", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Age, height and weight work out your calories, macros and training split.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
        PrimaryBtn("Add body stats") { ui.profileEdit = W.pid() }
    }
}

/** One planned exercise: small muscle map, sets × reps, hint, Log / Swap. */
@Composable
fun ExRow(x: WL.PlanEx, ui: WUi, logged: Boolean, showHint: Boolean, onSwap: (() -> Unit)?) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(p.sf2).clickable { ui.exSheet = x.ex.name }.padding(3.dp)) {
            MuscleMap(x.ex.pri, x.ex.sec, Modifier.fillMaxSize(), view = "auto", crop = true)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).clickable { ui.exSheet = x.ex.name }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(x.ex.name, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (x.focus) { Spacer(Modifier.width(6.dp)); Pill("focus", fg = Color(0xFF7C3AED), bg = Color(0x227C3AED)) }
            }
            Text("${x.sets} × ${x.reps} · rest ${x.rest}", color = p.mu, fontSize = 12.5.sp)
            if (x.note.isNotEmpty()) Text(x.note, color = Color(0xFF3B82F6), fontSize = 12.sp)
            if (showHint) WL.hint(x)?.let { (up, t) -> Text(t, color = if (up) p.ok else Color(0xFF3B82F6), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)) }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (logged) Pill("Logged ✓", fg = p.ok, bg = p.ok.copy(alpha = 0.14f))
            else Pill("Log", fg = p.acTx, bg = p.ac) { ui.log = Triple(x.ex.name, x.sets, x.reps) }
            if (onSwap != null) Text("Swap", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).clickable(onClick = onSwap))
        }
    }
}

// ================================================================ TODAY
@Composable
fun WToday(ui: WUi, nav: Nav) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    if (!WL.complete(prof)) { TabScroll { NeedStats(ui) }; return }
    val today = LocalDate.now(); val wd = weekdayIdx(today)
    val t = remember(v) { WL.targets(prof)!! }
    val plan = remember(v) { W.plan() }
    val day = remember(v) { WL.generateWeek(prof, plan)[wd] }
    val eaten = remember(v) { W.diary(today.k()).fold(Macro(0.0, 0.0, 0.0, 0.0)) { a, i -> a + Macro(i.optDouble("kcal", 0.0), i.optDouble("p", 0.0), i.optDouble("c", 0.0), i.optDouble("f", 0.0)) } }
    val dp = remember(v) { WL.planForDay(prof, t, plan, wd) }
    val loggedToday = remember(v) { W.entries().filter { it.str("date") == today.k() }.map { it.str("exercise").lowercase() }.toSet() }
    TabScroll {
        Text("${WDL[wd]} · ${day?.title ?: "Rest day"}", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        SectionLabel("Fuel today")
        CardBox {
            TargetTiles(t, eaten)
            Text("Water: about ${num(t.water)} L${if (day != null) " + 0.5 L on training days" else ""} · Fibre: ${t.fiber} g", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        SectionLabel(if (day != null) "Workout · ${day.title}" else "Recovery")
        CardBox {
            if (day != null) {
                Text("${day.exercises.count { it.ex.name.lowercase() in loggedToday }} of ${day.exercises.size} logged", color = p.mu, fontSize = 12.5.sp)
                day.exercises.forEach { x -> ExRow(x, ui, x.ex.name.lowercase() in loggedToday, showHint = false, onSwap = null); HorizontalDivider(color = p.line) }
                WL.finisher(prof).takeIf { it.isNotEmpty() }?.let { Text(it, color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp)) }
            } else Text(WL.restDayText(prof), color = p.mu, fontSize = 14.sp)
        }
        SectionLabel("Today's meals")
        CardBox(pad = 4) {
            dp.meals.forEach { m ->
                val label = "${m.slot}: ${m.title}"
                val tot = WL.mealTotals(m)
                val isEaten = W.diary(today.k()).any { it.str("src") == label }
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.slot.uppercase(), color = p.ac, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(m.title, color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("${Math.round(tot.kcal)} kcal · P ${Math.round(tot.p)} g", color = p.mu, fontSize = 12.sp)
                    }
                    Pill(if (isEaten) "Eaten ✓" else "Mark eaten", fg = if (isEaten) p.ok else p.tx, bg = if (isEaten) p.ok.copy(alpha = 0.14f) else p.sf2) {
                        toast(ctx, if (toggleEaten(today.k(), m)) "Added to your food diary" else "Removed from your food diary")
                    }
                }
            }
        }
        SectionLabel("Body weight")
        CardBox {
            val ws = remember(v) { W.body() }
            val last = ws.lastOrNull()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(last?.let { "${num(it.optDouble("kg"))} kg" } ?: "—", last?.let { "Last weigh-in, ${shortDate(it.str("date"))}" } ?: "No weigh-ins yet", Modifier.weight(1f), Color(0xFF7C3AED))
                val tw = prof.optDouble("targetWeight", Double.NaN)
                if (!tw.isNaN() && last != null) Stat("${num(Math.abs(Math.round((last.optDouble("kg") - tw) * 10) / 10.0))} kg", "to target ${num(tw)} kg", Modifier.weight(1f))
            }
            var kg by remember { mutableStateOf("") }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = kg, onValueChange = { kg = it }, singleLine = true, modifier = Modifier.weight(1f), placeholder = { Text("Today's weight (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Spacer(Modifier.width(8.dp))
                PrimaryBtn("Save") {
                    val k = kg.toDoubleOrNull()
                    if (k == null || k < 30 || k > 250) toast(ctx, "Enter a weight in kg") else { W.addWeight(today.k(), k, null); kg = ""; toast(ctx, "Weight saved") }
                }
            }
        }
    }
}

/** Adds/removes a planned meal in the food diary; returns true if added. */
fun toggleEaten(date: String, m: WL.PlanMeal): Boolean {
    val label = "${m.slot}: ${m.title}"
    val items = W.diary(date)
    if (items.any { it.str("src") == label }) { W.setDiary(date, items.filter { it.str("src") != label }); return false }
    val t = WL.mealTotals(m)
    items += JSONObject().put("n", m.title).put("kcal", Math.round(t.kcal)).put("p", Math.round(t.p)).put("c", Math.round(t.c)).put("f", Math.round(t.f)).put("src", label)
    W.setDiary(date, items); return true
}

// ================================================================ TRAIN
@Composable
fun WTrain(ui: WUi) {
    var sub by rememberSaveable { mutableStateOf("plan") }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { Seg(listOf("plan" to "Weekly plan", "manual" to "Exercise manual"), sub) { sub = it } }
        if (sub == "plan") TrainPlan(ui) else Manual(ui)
    }
}

@Composable
private fun TrainPlan(ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    if (!WL.complete(prof)) { TabScroll { NeedStats(ui) }; return }
    val plan = remember(v) { W.plan() }
    val week = remember(v) { WL.generateWeek(prof, plan) }
    val wd = weekdayIdx(LocalDate.now())
    val open = remember { mutableStateMapOf(wd to true) }
    var swap by remember { mutableStateOf<WL.PlanEx?>(null) }
    val n = week.count { it != null }
    val ai = plan.optJSONObject("aiTrain") != null && week.any { it?.ai == true }
    val split = if (ai) "Custom week from Claude" else mapOf(2 to "Full body ×2", 3 to (if (prof.str("exp") == "beg") "Full body ×3" else "Push / Pull / Legs"),
        4 to "Upper / Lower", 5 to "PPL + Upper / Lower", 6 to "Push / Pull / Legs ×2")[n] ?: ""
    TabScroll {
        CardBox {
            Text(split, color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("$n days · ${WD.equip[prof.str("equip", "gym")]} · ${(WD.goals[prof.str("goal")] ?: WD.goals.getValue("maintain")).label}", color = p.mu, fontSize = 12.5.sp)
            Text("Sets and reps follow your goal." + (WL.focusList(prof).takeIf { it.isNotEmpty() }?.let { " Extra work for: ${it.joinToString(", ")}." } ?: "") +
                " Tap an exercise for form steps and a muscle map.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            plan.optJSONObject("aiTrain")?.str("notes")?.takeIf { it.isNotEmpty() && ai }?.let {
                Text(it, color = p.tx, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x223B82F6)).padding(10.dp))
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai) GhostBtn("Back to generated plan") { plan.remove("aiTrain"); W.savePlan(plan) }
                else GhostBtn("Different exercise picks") {
                    plan.put("trainSeed", plan.optInt("trainSeed", 0) + 1).put("trainSwaps", JSONObject()); W.savePlan(plan)
                    toast(ctx, "Picked different exercises for the same split")
                }
                GhostBtn("Change days / goal") { ui.profileEdit = W.pid() }
            }
        }
        week.forEachIndexed { i, d ->
            val isToday = i == wd
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp)).background(p.sf)
                .border(if (isToday) 1.5.dp else 1.dp, if (isToday) p.ac else p.line, RoundedCornerShape(16.dp))) {
                Row(Modifier.fillMaxWidth().clickable(enabled = d != null) { open[i] = !(open[i] ?: false) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(WDS[i].uppercase(), color = if (isToday) p.ac else p.mu, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d?.title ?: "Rest", color = if (d == null) p.mu else p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        if (d != null) Text("${d.exercises.size} exercises · " + d.exercises.flatMap { it.ex.pri }.distinct().take(5).joinToString(", ") { WD.muscles[it] ?: it },
                            color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (isToday) Pill("Today", fg = p.ac, bg = p.acT)
                    if (d != null) Text(if (open[i] == true) " ▴" else " ▾", color = p.mu)
                }
                if (d != null && open[i] == true) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)) {
                    d.exercises.forEach { x ->
                        HorizontalDivider(color = p.line)
                        ExRow(x, ui, false, showHint = true, onSwap = if (x.slot != null) ({ swap = x }) else null)
                    }
                    if (!d.ai) WL.finisher(prof).takeIf { it.isNotEmpty() }?.let { Text(it, color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
        Text("Rest days: ${WL.restDayText(prof)}", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
    }
    swap?.let { x ->
        val alts = remember(x) {
            WL.exercisesFor(x.pat, prof).filter { it.name != x.ex.name }.ifEmpty {
                WD.ex.filter { it.name != x.ex.name && WL.exAllowed(it, prof, 1) && it.pri.any { m -> m in x.ex.pri } }
            }
        }
        androidx.compose.material3.AlertDialog(onDismissRequest = { swap = null }, containerColor = p.sf,
            title = { Text("Swap ${x.ex.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Alternatives for the same movement with your equipment.", color = p.mu, fontSize = 13.sp)
                    alts.forEach { e ->
                        Row(Modifier.fillMaxWidth().clickable {
                            (plan.optJSONObject("trainSwaps") ?: JSONObject().also { plan.put("trainSwaps", it) }).put(x.slot ?: "", e.name)
                            W.savePlan(plan); swap = null; toast(ctx, "Swapped to ${e.name}")
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(p.sf2).padding(3.dp)) { MuscleMap(e.pri, e.sec, Modifier.fillMaxSize(), view = "auto", crop = true) }
                            Spacer(Modifier.width(10.dp))
                            Column { Text(e.name, color = p.tx, fontWeight = FontWeight.SemiBold); Text("${e.equipment} · ${listOf("", "Beginner", "Intermediate", "Advanced")[e.lvl.coerceIn(0, 3)]}", color = p.mu, fontSize = 12.sp) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { swap = null }) { Text("Close") } })
    }
}

@Composable
private fun Manual(ui: WUi) {
    val p = LocalPal.current
    val prof = W.active()
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var muscle by rememberSaveable { mutableStateOf<String?>(null) }
    var mine by rememberSaveable { mutableStateOf(true) }
    var q by rememberSaveable { mutableStateOf("") }
    val groupMuscles = group?.let { WD.focusGroups[it] }
    var list = WD.ex.toList()
    if (muscle != null) list = list.filter { muscle in it.pri || muscle in it.sec }
    else if (groupMuscles != null) list = list.filter { e -> e.pri.any { it in groupMuscles } }
    val allowed = prof?.let { WD.equipAllowed[it.str("equip", "gym")] }
    if (mine && allowed != null) list = list.filter { it.equipment in allowed }
    if (q.isNotBlank()) list = list.filter { it.name.contains(q, true) }
    muscle?.let { m -> list = list.sortedWith(compareBy({ if (m in it.pri) 0 else 1 }, { it.lvl })) }
    TabScroll {
        CardBox {
            MuscleMap(emptyList(), emptyList(), Modifier.fillMaxWidth(), sel = muscle?.let { listOf(it) } ?: (groupMuscles ?: emptyList()), labels = true,
                onTap = { m -> muscle = if (muscle == m) null else m; group = null })
            Text("Tap a muscle to filter", color = p.mu, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(muscle?.let { WD.muscles[it] } ?: group ?: "All exercises", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            Text("${list.size} exercise${if (list.size == 1) "" else "s"}" + (if (muscle != null) " that work this muscle, primary movers first." else ". Each has step-by-step form, cues and common mistakes."), color = p.mu, fontSize = 12.5.sp)
            OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), placeholder = { Text("Search exercises…") })
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf("All") + WD.focusGroups.keys).forEach { g ->
                    ChipToggle(g, (g == "All" && group == null && muscle == null) || g == group) { group = if (g == "All") null else g; muscle = null }
                }
            }
            Box(Modifier.padding(top = 10.dp)) { Seg(listOf("mine" to "My equipment", "all" to "All equipment"), if (mine) "mine" else "all") { mine = it == "mine" } }
        }
        if (list.isEmpty()) Text("No exercises match. Clear the search or switch to all equipment.", color = p.mu, modifier = Modifier.padding(20.dp))
        list.forEach { e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(14.dp))
                .clickable { ui.exSheet = e.name }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(p.sf2).padding(3.dp)) { MuscleMap(e.pri, e.sec, Modifier.fillMaxSize(), view = "auto", crop = true) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.name, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${e.equipment} · ${listOf("", "Beginner", "Intermediate", "Advanced")[e.lvl.coerceIn(0, 3)]}", color = p.mu, fontSize = 12.sp)
                }
                androidx.compose.material3.Icon(Ico.chev, null, tint = p.mu)
            }
        }
    }
}

// ================================================================ DIET
@Composable
fun WDiet(ui: WUi) {
    var sub by rememberSaveable { mutableStateOf("plan") }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Seg(listOf("plan" to "Meal plan", "diary" to "Diary", "build" to "Build", "prep" to "Prep list"), sub) { sub = it }
        }
        when (sub) { "plan" -> MealPlan(ui); "diary" -> Diary(ui); "build" -> BuildMeal(); else -> Prep(ui) }
    }
}

@Composable
private fun MealPlan(ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    if (!WL.complete(prof)) { TabScroll { NeedStats(ui) }; return }
    val t = remember(v) { WL.targets(prof)!! }
    val plan = remember(v) { W.plan() }
    val todayIdx = weekdayIdx(LocalDate.now())
    var day by rememberSaveable { mutableIntStateOf(todayIdx) }
    var swapOpen by remember { mutableStateOf<String?>(null) }
    val dp = remember(v, day) { WL.planForDay(prof, t, plan, day) }
    val date = dateOfWeekday(day).k()
    val g = t.goal
    TabScroll {
        CardBox {
            Text("Your daily targets", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            TargetTiles(t, null)
            Text("Maintenance is about ${t.tdee} kcal (BMR ${t.bmr} × activity). “${g.label}” sets " +
                (if (g.adj != 0.0) "${if (g.adj > 0) "+" else ""}${Math.round(g.adj * 100)}%" else "no change") +
                ", roughly ${if (t.weekly > 0) "+" else ""}${num(t.weekly)} kg a week. Protein is ${num(g.prot)} g per kg" +
                (if (t.refW != Math.round(prof.optDouble("weight")).toInt()) " of a reference weight of ${t.refW} kg" else " of body weight") +
                ". BMI ${num(t.bmi)} (${WL.bmiLabel(t.bmi)}).", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            if (prof.optInt("age") < 18) Text("Under 18: treat these numbers as rough guidance and check with a doctor or coach before cutting calories.", color = p.warn, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WDS.forEachIndexed { i, d ->
                val on = i == day
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) p.ac else p.sf).border(1.dp, if (on) p.ac else p.line, RoundedCornerShape(12.dp))
                    .clickable { day = i; swapOpen = null }.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d, color = if (on) p.acTx else if (i == todayIdx) p.ac else p.mu, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Text("${dateOfWeekday(i).dayOfMonth}", color = if (on) p.acTx else p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (dp.ai) CardBox {
            Text("Claude's plan for this day. ${dp.notes}", color = p.tx, fontSize = 13.sp)
            GhostBtn("Back to generated plan", Modifier.padding(top = 8.dp)) { plan.optJSONObject("aiDays")?.remove(day.toString()); W.savePlan(plan) }
        }
        dp.meals.forEach { m ->
            CardBox {
                Text(m.slot.uppercase(), color = p.ac, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (m.aiItems == null && m.meal == null) {
                    Text("No meal in the library fits this diet and your avoid list. Build one in “Build”.", color = p.mu, fontSize = 13.sp); return@CardBox
                }
                Text(m.title, color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val rows: List<Pair<String, String>> = if (m.aiItems != null) m.aiItems.map { i -> (i.str("food") + i.str("qty").let { if (it.isNotEmpty()) " · $it" else "" }) to "${Math.round(i.optDouble("kcal", 0.0))} kcal" }
                else m.items.map { (fid, q) -> val f = WD.foods.getValue(fid); "${f.name} · ${qtyUnit(q, f.unit)}" to "${Math.round(f.kcal * q)} kcal" } +
                    (m.boost?.let { (fid, q) -> val f = WD.foods.getValue(fid); listOf("+ ${f.name} · ${qtyUnit(q, f.unit)} (protein top-up)" to "${Math.round(f.kcal * q)} kcal") } ?: emptyList())
                rows.forEach { (a, b) ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(a, color = if (a.startsWith("+ ")) Color(0xFF3B82F6) else p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(b, color = p.mu, fontSize = 12.5.sp)
                    }
                }
                val tot = WL.mealTotals(m)
                Text("${Math.round(tot.kcal)} kcal · P ${Math.round(tot.p)} g · C ${Math.round(tot.c)} g · F ${Math.round(tot.f)} g", color = p.mu, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                if (m.tip.isNotEmpty()) Text(m.tip, color = p.mu, fontSize = 12.sp)
                val label = "${m.slot}: ${m.title}"
                val isEaten = W.diary(date).any { it.str("src") == label }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (isEaten) "Eaten ✓" else "Mark eaten", fg = if (isEaten) p.ok else p.tx, bg = if (isEaten) p.ok.copy(alpha = 0.14f) else p.sf2) {
                        toast(ctx, if (toggleEaten(date, m)) "Added to your food diary" else "Removed from your food diary")
                    }
                    if (m.aiItems == null) Pill(if (swapOpen == m.key) "Close options" else "Swap meal") { swapOpen = if (swapOpen == m.key) null else m.key }
                }
                if (swapOpen == m.key && m.meal != null) {
                    WL.candidates(if (m.key.startsWith("s")) "s" else m.key, prof).filter { it.id != m.meal.id }.forEach { c ->
                        val mm = WL.macros(WL.scale(c.items, t.kcal * m.share))
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, p.line, RoundedCornerShape(10.dp)).clickable {
                            (plan.optJSONObject("swaps") ?: JSONObject().also { plan.put("swaps", it) }).put("$day:${m.key}", c.id)
                            W.savePlan(plan); swapOpen = null; toast(ctx, "Meal swapped. Portions re-scaled to your targets.")
                        }.padding(10.dp)) {
                            Text(c.name + if (c.custom) " (yours)" else "", color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text("${Math.round(mm.kcal)} kcal · P ${Math.round(mm.p)} g", color = p.mu, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        val tot = WL.dayTotals(dp.meals)
        val dk = Math.round(tot.kcal - t.kcal); val dpp = Math.round(tot.p - t.p)
        CardBox {
            Text("Day total", color = p.tx, fontWeight = FontWeight.Bold)
            Text("${Math.round(tot.kcal)} kcal (${if (dk >= 0) "+" else ""}$dk) · Protein ${Math.round(tot.p)} g (${if (dpp >= 0) "+" else ""}$dpp) · Carbs ${Math.round(tot.c)} g · Fat ${Math.round(tot.f)} g",
                color = if (Math.abs(dk) <= t.kcal * 0.06 && dpp >= -10) p.ok else p.warn, fontSize = 13.sp)
        }
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostBtn("New meal ideas for the week") {
                plan.put("seed", plan.optInt("seed", 1) + 1).put("swaps", JSONObject()); W.savePlan(plan); toast(ctx, "New meal ideas for the week")
            }
            GhostBtn("Change diet") { ui.profileEdit = W.pid() }
        }
        Text("Portions are scaled to your targets from typical home-cooked values, so treat them as close estimates. This is general guidance, not medical advice. If you are pregnant, under 18 or managing a medical condition, check with a doctor or registered dietitian.",
            color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(4.dp))
    }
}

@Composable
private fun Diary(ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    if (!WL.complete(prof)) { TabScroll { NeedStats(ui) }; return }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().k()) }
    var q by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    val t = remember(v) { WL.targets(prof)!! }
    val items = remember(v, date) { W.diary(date) }
    val tot = items.fold(Macro(0.0, 0.0, 0.0, 0.0)) { a, i -> a + Macro(i.optDouble("kcal", 0.0), i.optDouble("p", 0.0), i.optDouble("c", 0.0), i.optDouble("f", 0.0)) }
    TabScroll {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Food diary", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            GhostBtn(LocalDate.parse(date).let { if (it == LocalDate.now()) "Today" else it.nice() } + " ▾") { pickDate(ctx, LocalDate.parse(date)) { date = it.k() } }
        }
        CardBox { TargetTiles(t, tot) }
        SectionLabel("Eaten")
        CardBox(pad = 4) {
            if (items.isEmpty()) Text("Nothing logged for this day. Mark meals eaten from your plan, or add foods below.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            items.forEachIndexed { k, i ->
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(i.str("n"), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("${Math.round(i.optDouble("kcal", 0.0))} kcal · P ${Math.round(i.optDouble("p", 0.0))} · C ${Math.round(i.optDouble("c", 0.0))} · F ${Math.round(i.optDouble("f", 0.0))}" +
                            (i.str("src").takeIf { it.contains(":") }?.let { " · " + it.substringBefore(":") } ?: ""), color = p.mu, fontSize = 12.sp)
                    }
                    Text("Remove", color = p.bad, fontSize = 12.5.sp, modifier = Modifier.clickable { W.setDiary(date, items.filterIndexed { j, _ -> j != k }) })
                }
            }
        }
        SectionLabel("Add a food")
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.weight(1f), placeholder = { Text("Search (dal, paneer, egg…)") })
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(value = qty, onValueChange = { qty = it }, singleLine = true, modifier = Modifier.width(80.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            WD.foods.values.filter { WL.foodOK(it, prof) && (q.isBlank() || it.name.contains(q, true)) }.sortedBy { it.name }.take(30).forEach { f ->
                Row(Modifier.fillMaxWidth().clickable {
                    val n = qty.toDoubleOrNull() ?: 1.0
                    W.setDiary(date, items + JSONObject().put("n", "${f.name} · ${qtyUnit(n, f.unit)}").put("kcal", Math.round(f.kcal * n))
                        .put("p", Math.round(f.p * n * 10) / 10.0).put("c", Math.round(f.c * n * 10) / 10.0).put("f", Math.round(f.f * n * 10) / 10.0).put("src", "food"))
                    toast(ctx, "Added ${f.name}")
                }.padding(vertical = 9.dp)) {
                    Text(f.name, color = p.tx, fontSize = 13.5.sp, modifier = Modifier.weight(1f)); Text("${num(f.kcal)} kcal · ${f.unit}", color = p.mu, fontSize = 11.5.sp)
                }
            }
            var cn by remember { mutableStateOf("") }; var ck by remember { mutableStateOf("") }; var cp by remember { mutableStateOf("") }
            var cc by remember { mutableStateOf("") }; var cf by remember { mutableStateOf("") }
            Lab("Or something else (restaurant meal, packaged food)")
            OutlinedTextField(value = cn, onValueChange = { cn = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Name") })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf<Triple<String, String, (String) -> Unit>>(Triple("kcal", ck, { s -> ck = s }), Triple("P g", cp, { s -> cp = s }), Triple("C g", cc, { s -> cc = s }), Triple("F g", cf, { s -> cf = s }))
                    .forEach { (l, value, set) -> NumField(l, value, Modifier.weight(1f)) { set(it) } }
            }
            GhostBtn("Add", Modifier.padding(top = 8.dp)) {
                val k = ck.toDoubleOrNull()
                if (cn.isBlank() || k == null || k <= 0) toast(ctx, "Enter a name and calories")
                else {
                    W.setDiary(date, items + JSONObject().put("n", cn.trim()).put("kcal", Math.round(k)).put("p", cp.toDoubleOrNull() ?: 0.0)
                        .put("c", cc.toDoubleOrNull() ?: 0.0).put("f", cf.toDoubleOrNull() ?: 0.0).put("src", "custom"))
                    cn = ""; ck = ""; cp = ""; cc = ""; cf = ""; toast(ctx, "Added")
                }
            }
        }
    }
}

@Composable
private fun BuildMeal() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active()
    var name by remember { mutableStateOf("") }
    var slots by remember { mutableStateOf("ld") }
    val rows = remember { mutableStateListOf("roti" to 2.0, "jdal" to 1.0) }
    val foods = WD.foods.values.filter { prof == null || WL.foodOK(it, prof) }.sortedBy { it.name }
    TabScroll {
        CardBox {
            Text("Build your own meal", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Saved meals join your meal plan options and get scaled to your targets like any other meal.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("Meal name")
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Mom's dal-roti plate") })
            Lab("Use for")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("b" to "Breakfast", "l" to "Lunch", "d" to "Dinner", "s" to "Snack").forEach { (k, l) ->
                    ChipToggle(l, slots.contains(k)) { slots = if (slots.contains(k)) slots.replace(k, "") else slots + k }
                }
            }
            Lab("Foods")
            rows.forEachIndexed { i, (fid, q) ->
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                    SelectField("", foods.map { it.id to "${it.name} (${it.unit})" }, fid, Modifier.weight(1f)) { rows[i] = it to rows[i].second }
                    Spacer(Modifier.width(6.dp))
                    var qs by remember(i, fid) { mutableStateOf(num(q)) }
                    OutlinedTextField(value = qs, onValueChange = { qs = it; it.toDoubleOrNull()?.let { d -> if (d > 0) rows[i] = rows[i].first to d } }, singleLine = true,
                        modifier = Modifier.width(72.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    TextButton(onClick = { rows.removeAt(i) }) { Text("✕", color = p.mu) }
                }
            }
            TextButton(onClick = { rows.add((foods.firstOrNull()?.id ?: "roti") to 1.0) }) { Text("+ Add food", color = p.ac) }
            val m = WL.macros(rows.toList())
            Text("${Math.round(m.kcal)} kcal · P ${Math.round(m.p)} g · C ${Math.round(m.c)} g · F ${Math.round(m.f)} g", color = p.tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            PrimaryBtn("Save meal", Modifier.padding(top = 10.dp)) {
                when {
                    name.isBlank() -> toast(ctx, "Name the meal")
                    slots.isEmpty() -> toast(ctx, "Pick at least one meal slot")
                    rows.isEmpty() -> toast(ctx, "Add at least one food")
                    else -> {
                        W.customMeals().put(JSONObject().put("id", "c${System.currentTimeMillis()}").put("name", name.trim()).put("slots", slots).put("cuisine", "both")
                            .put("items", JSONArray(rows.map { JSONArray().put(it.first).put(it.second) })).put("custom", true))
                        W.persist(); name = ""; rows.clear(); rows.add("roti" to 2.0); toast(ctx, "Meal saved. It now shows up in Swap meal.")
                    }
                }
            }
        }
        SectionLabel("Your meals")
        CardBox(pad = 4) {
            val mine = remember(v) { W.customMeals().objs() }
            if (mine.isEmpty()) Text("No saved meals yet.", color = p.mu, modifier = Modifier.padding(12.dp))
            mine.forEach { cm ->
                val mm = WL.allMeals().firstOrNull { it.id == cm.str("id") }
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(cm.str("name"), color = p.tx, fontWeight = FontWeight.SemiBold)
                        Text(cm.str("slots").map { mapOf('b' to "Breakfast", 'l' to "Lunch", 'd' to "Dinner", 's' to "Snack")[it] ?: "" }.joinToString(", ") +
                            (mm?.let { " · ${Math.round(WL.macros(it.items).kcal)} kcal" } ?: ""), color = p.mu, fontSize = 12.sp)
                    }
                    Text("Delete", color = p.bad, fontSize = 12.5.sp, modifier = Modifier.clickable {
                        confirm(ctx, "Delete ${cm.str("name")}?", "Delete") {
                            W.core().put("customMeals", JSONArray(W.customMeals().objs().filter { it.str("id") != cm.str("id") })); W.persist()
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun Prep(ui: WUi) {
    val p = LocalPal.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    if (!WL.complete(prof)) { TabScroll { NeedStats(ui) }; return }
    val data = remember(v) {
        val t = WL.targets(prof)!!; val plan = W.plan(); val sum = LinkedHashMap<String, Double>(); var ai = 0
        for (d in 0 until 7) {
            val dp = WL.planForDay(prof, t, plan, d)
            if (dp.ai) { ai++; continue }
            dp.meals.forEach { m -> (m.items + listOfNotNull(m.boost)).forEach { (fid, q) -> sum[fid] = (sum[fid] ?: 0.0) + q } }
        }
        sum.entries.sortedByDescending { (WD.foods[it.key]?.kcal ?: 0.0) * it.value } to ai
    }
    TabScroll {
        CardBox {
            Text("This week's prep list", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Totals of everything in your 7-day plan, so you can batch-cook dal, soak rajma or buy paneer and eggs in one go." +
                (if (data.second > 0) " ${data.second} day(s) use Claude's plan and aren't counted." else ""), color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("FOOD", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("WEEK", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(120.dp))
                Text("PER DAY", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            data.first.forEach { (fid, q) ->
                val f = WD.foods.getValue(fid)
                HorizontalDivider(color = p.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Text(f.name, color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("${fmtQty(roundTo(q, 0.5))} × ${f.unit}", color = p.tx, fontSize = 12.5.sp, modifier = Modifier.width(120.dp))
                    Text(fmtQty(roundTo(q / 7, 0.25)), color = p.mu, fontSize = 12.5.sp)
                }
            }
        }
    }
}
