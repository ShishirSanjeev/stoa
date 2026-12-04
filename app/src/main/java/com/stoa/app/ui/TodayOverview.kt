package com.stoa.app.ui

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stoa.app.Apps
import com.stoa.app.vault.taskXP
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Which page a sub-page currently lives on (so "continue reading" etc. work wherever you moved it). */
fun pageOf(ui: UiState, sub: String): String = if (ui.layout.today.any { it.first == sub }) "today" else "notes"

/* ── the top of Today: the day, and how it's going ── */
@Composable
fun TodayHero() {
    val E = LocalEngine.current; val ink = LocalInk.current
    val today = E.today()
    val all = E.allTasks()
    val doneToday = all.count { it.status == "done" && it.completion == today }
    val open = all.count { it.status == "open" && it.due != null && it.due <= today }
    val d = E.day(); val habits = E.habitList()
    val hDone = habits.count { d.done.contains(it.lowercase()) }
    val r = E.routines(); val rTot = r.values.sumOf { it.size }; val rDone = (d.morning.size + d.evening.size).coerceAtMost(rTot)
    val total = (doneToday + open + habits.size + rTot).coerceAtLeast(1)
    val prog by animateFloatAsState((doneToday + hDone + rDone).toFloat() / total, spring(dampingRatio = .8f, stiffness = 80f), label = "day")
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE")), fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 36.sp, color = ink.ink, lineHeight = 38.sp)
            Text(LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM")).uppercase(), fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.8.sp, color = ink.mute)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Stat("$doneToday", "tasks done"); Stat("$hDone/${habits.size}", "habits"); Stat("$rDone/$rTot", "routines")
            }
        }
        val ringC = ink.ink; val trackC = ink.line2
        Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(86.dp)) {
                val sw = 5.dp.toPx()
                drawArc(trackC, -90f, 360f, false, style = Stroke(sw))
                drawArc(ringC, -90f, 360f * prog, false, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Text("${(prog * 100).toInt()}%", fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 22.sp, color = ink.ink)
        }
    }
}

@Composable
private fun Stat(v: String, l: String) {
    val ink = LocalInk.current
    Column { Text(v, fontFamily = Display, fontSize = 20.sp, color = ink.ink); Text(l.uppercase(), fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.2.sp, color = ink.mute) }
}

/* ── calendar: today's events from the phone's calendars ── */
data class Ev(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int, val where: String)

@Composable
fun ScheduleCard() {
    val ctx = LocalContext.current; val ink = LocalInk.current; val ui = LocalUi.current
    var granted by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } }
    val events by produceState(emptyList<Ev>(), granted, ui.resume, tick) {
        if (!granted) return@produceState
        value = withContext(Dispatchers.IO) {
            val z = ZoneId.systemDefault(); val s = LocalDate.now().atStartOfDay(z).toInstant().toEpochMilli(); val e = s + 86_400_000L
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, s); ContentUris.appendId(it, e) }.build()
            val out = ArrayList<Ev>()
            try {
                ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.EVENT_LOCATION),
                    null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                    while (c.moveToNext()) out.add(Ev(c.getString(0) ?: "(no title)", c.getLong(1), c.getLong(2), c.getInt(3) == 1, c.getInt(4), c.getString(5) ?: ""))
                }
            } catch (x: Exception) { }
            out
        }
    }
    StoaCard("Schedule", action = { Text("CALENDAR ›", Modifier.clip(RoundedCornerShape(6.dp)).clickable { Apps.openCalendar(ctx) }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute) }) {
        if (!granted) {
            Muted("See today's events from your calendars here.", size = 13)
            Pill("Allow calendar", { ask.launch(Manifest.permission.READ_CALENDAR) }, Modifier.padding(top = 10.dp), small = true, primary = true)
            return@StoaCard
        }
        if (events.isEmpty()) { Empty("Nothing on the calendar today. An open day."); return@StoaCard }
        val now = System.currentTimeMillis(); val tf = DateTimeFormatter.ofPattern("HH:mm")
        fun t(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().format(tf)
        events.forEachIndexed { i, e ->
            val past = !e.allDay && e.end < now; val live = !e.allDay && e.begin <= now && now < e.end
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(54.dp)) {
                    Text(if (e.allDay) "ALL DAY" else t(e.begin), fontFamily = Mono, fontSize = if (e.allDay) 9.sp else 13.sp, letterSpacing = 1.sp, color = if (past) ink.faint else ink.ink)
                    if (!e.allDay) Text(t(e.end), fontFamily = Mono, fontSize = 10.sp, color = ink.faint)
                }
                Box(Modifier.width(3.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(Color(e.color).copy(alpha = if (past) .35f else 1f)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.title, color = if (past) ink.mute else ink.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (e.where.isNotBlank()) Muted(e.where, size = 11, maxLines = 1)
                }
                if (live) Text("NOW", fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.4.sp, color = ink.inv, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(ink.ink).padding(horizontal = 6.dp, vertical = 3.dp))
            }
            if (i < events.size - 1) Divider()
        }
    }
}

/* ── tasks: what's due, and what you've already finished today ── */
@Composable
fun AgendaCard() {
    val E = LocalEngine.current; val ui = LocalUi.current; val ink = LocalInk.current
    val today = E.today()
    val all = E.allTasks()
    val due = all.filter { it.status == "open" && it.due != null && it.due <= today }.sortedWith(compareBy<com.stoa.app.vault.Task> { it.due }.thenByDescending { it.prio })
    val done = all.filter { it.status == "done" && it.completion == today }
    StoaCard("Tasks", action = { Text("ALL ›", Modifier.clip(RoundedCornerShape(6.dp)).clickable { ui.goSub(pageOf(ui, "tasks"), "tasks") }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute) }) {
        if (due.isEmpty() && done.isEmpty()) { Empty("Nothing due today."); return@StoaCard }
        due.take(8).forEachIndexed { i, t ->
            CheckRow(false, t.text, { E.setTask(t, it) }, trailing = {
                if (t.due != null && t.due < today) Text("OVERDUE", fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.sp, color = ink.warn)
                Spacer(Modifier.width(6.dp)); XpHint(taskXP(t))
            }, divider = i < due.size - 1 || done.isNotEmpty())
        }
        if (due.size > 8) Muted("+${due.size - 8} more", Modifier.padding(top = 6.dp), 12)
        if (done.isNotEmpty()) {
            Kicker("Done today · ${done.size}", Modifier.padding(top = 12.dp, bottom = 2.dp))
            done.take(10).forEachIndexed { i, t -> CheckRow(true, t.text, { E.setTask(t, it) }, divider = i < minOf(done.size, 10) - 1) }
        }
    }
}

/* ── what you're reading, and where you are in it ── */
@Composable
fun ReadingNowCard() {
    val E = LocalEngine.current; val ui = LocalUi.current; val ink = LocalInk.current; val p = ui.prefs
    val books = (E.stoa["books"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.get("path")?.toString() }?.filter { E.exists(it) } ?: emptyList()
    val cur = (E.stoa["currentBook"]?.toString()?.takeIf { books.contains(it) }) ?: books.firstOrNull()
    val todayMin = E.day().readMin
    val week = (0..6).sumOf { E.days[LocalDate.now().minusDays(it.toLong()).toString()]?.readMin ?: 0 }
    val running = p.bool("read_running", false)
    val lastThought by produceState<String?>(null, cur, E.mdPaths.size) {
        value = if (cur == null) null else withContext(Dispatchers.IO) {
            E.readText(cur)?.lines()?.lastOrNull { it.startsWith("- **p.") || (it.startsWith("- ") && it.contains("[[")) && it.contains(" — ") }
                ?.substringAfter(" — ", "")?.takeIf { it.isNotBlank() }
        }
    }
    StoaCard("Reading", action = { Text("OPEN ›", Modifier.clip(RoundedCornerShape(6.dp)).clickable { ui.goSub(pageOf(ui, "reading"), "reading") }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute) }) {
        if (cur == null) { Empty("Pick a book on the Reading page."); return@StoaCard }
        Row(Modifier.fillMaxWidth().clickable { ui.goSub(pageOf(ui, "reading"), "reading") }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(38.dp).height(56.dp).clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 7.dp, bottomEnd = 7.dp)).background(Color(0xFFB08D57))) {
                Box(Modifier.padding(start = 5.dp).width(2.dp).fillMaxHeight().background(Color(0x33000000)))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(cur.substringAfterLast('/').removeSuffix(".md"), fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 21.sp, color = ink.ink, lineHeight = 25.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val pg = p.str("thought_page", "")
                Text(listOfNotNull(if (pg.isNotBlank()) "PAGE $pg" else null, "${todayMin}M TODAY", "${week}M THIS WEEK", if (running) "● READING" else null).joinToString("  ·  "),
                    fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.1.sp, color = ink.mute)
            }
        }
        lastThought?.let { Text("“${it.take(140)}”", Modifier.padding(top = 10.dp), fontFamily = Display, fontSize = 14.sp, color = ink.mute, maxLines = 3, overflow = TextOverflow.Ellipsis) }
    }
}

/* ── writing: the draft you left, and the last piece you sent ── */
@Composable
fun WritingNowCard() {
    val E = LocalEngine.current; val ui = LocalUi.current; val ink = LocalInk.current; val p = ui.prefs
    val draft = p.str("draft_text", ""); val title = p.str("draft_title", "")
    val words = remember(draft) { Regex("\\S+").findAll(draft).count() }
    val pre = E.writingPrefix
    val last = remember(E.mdPaths) { E.mdPaths.filter { it.substringAfterLast('/').startsWith(pre) }.maxByOrNull { E.file(it).lastModified() } }
    StoaCard("Writing", action = { Text("CONTINUE ›", Modifier.clip(RoundedCornerShape(6.dp)).clickable { ui.goSub(pageOf(ui, "writing"), "writing") }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute) }) {
        Column(Modifier.fillMaxWidth().clickable { ui.goSub(pageOf(ui, "writing"), "writing") }) {
            if (draft.isBlank()) Muted("No draft in progress. Start one when it calls.", size = 13)
            else {
                Text(title.ifBlank { "Untitled draft" }, fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 21.sp, color = ink.ink)
                Text("$words WORDS", fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute)
                val tail = draft.trimEnd().takeLast(180).let { if (draft.trimEnd().length > 180) "…" + it.substringAfter(' ') else it }
                Text(tail, Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 20.sp, color = ink.mute, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            last?.let { Muted("Last piece · " + it.substringAfterLast('/').removeSuffix(".md").removePrefix(pre) + " · " + ago(E.file(it).lastModified()), Modifier.padding(top = 10.dp), 11) }
        }
    }
}
