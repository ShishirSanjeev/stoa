package com.stoa.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stoa.app.Apps
import com.stoa.app.vault.Task
import com.stoa.app.vault.taskXP
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val PRIO_EMOJI = mapOf(5 to "🔺", 4 to "⏫", 3 to "🔼", 2 to "", 1 to "🔽")

fun whenText(t: Task): String {
    val d = t.due ?: return ""
    val n = try { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(d)) } catch (e: Exception) { return d }
    return when { n < -1 -> "${-n}d overdue"; n == -1L -> "yesterday"; n == 0L -> "today"; n == 1L -> "tomorrow"; n < 7 -> "in ${n}d"; else -> d }
}

/** All open tasks across the vault, filtered and sorted like the dashboard's task widget. */
@Composable
fun TasksPipeline() {
    val E = LocalEngine.current; val ui = LocalUi.current; val p = ui.prefs; val ctx = LocalContext.current; val ink = LocalInk.current; val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(p.str("tk_status", "open")) }
    var due by remember { mutableStateOf(p.str("tk_due", "any")) }
    var prio by remember { mutableStateOf(p.str("tk_prio", "any")) }
    var sort by remember { mutableStateOf(p.str("tk_sort", "due")) }
    var tag by remember { mutableStateOf(p.str("tk_tag", "")) }
    var note by remember { mutableStateOf(p.str("tk_note", "")) }
    var q by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    var limit by remember { mutableStateOf(40) }
    fun save(k: String, v: String) { p.put(k, v); limit = 40 }

    val all = E.allTasks()
    val today = LocalDate.now().toString(); val soon = LocalDate.now().plusDays(7).toString()
    val tags = remember(all.size) { all.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(24).map { it.key } }
    val notes = remember(all.size) { all.filter { it.status == "open" }.groupingBy { it.path }.eachCount().entries.sortedByDescending { it.value }.take(24).map { it.key } }
    val shown = all.asSequence()
        .filter { when (status) { "open" -> it.status == "open"; "done" -> it.status == "done"; else -> true } }
        .filter { t ->
            val d = t.due
            when (due) {
                "attention" -> d != null && d <= soon || t.prio >= 4
                "overdue" -> d != null && d < today
                "today" -> d == today
                "soon" -> d != null && d > today && d <= soon
                "later" -> d != null && d > soon
                "none" -> d == null
                else -> true
            }
        }
        .filter { t -> when (prio) { "any" -> true; "1" -> t.prio <= 1; else -> t.prio == prio.toIntOrNull() } }
        .filter { tag.isEmpty() || it.tags.contains(tag) }
        .filter { note.isEmpty() || it.path == note }
        .filter { q.isBlank() || it.text.contains(q, true) || it.file.contains(q, true) }
        .toList()
        .let { l ->
            when (sort) {
                "due" -> l.sortedWith(compareBy<Task> { it.due == null }.thenBy { it.due ?: "" }.thenByDescending { it.prio })
                "due-desc" -> l.sortedWith(compareBy<Task> { it.due == null }.thenByDescending { it.due ?: "" })
                "prio" -> l.sortedWith(compareByDescending<Task> { it.prio }.thenBy { it.due ?: "9999" })
                "bounty" -> l.sortedByDescending { taskXP(it) }
                "title" -> l.sortedBy { it.text.lowercase() }
                "note" -> l.sortedWith(compareBy<Task> { it.file.lowercase() }.thenBy { it.line })
                "done" -> l.sortedByDescending { it.completion ?: "" }
                else -> l
            }
        }

    val overdue = all.count { it.status == "open" && it.due != null && it.due < today }
    val dueToday = all.count { it.status == "open" && it.due == today }
    val open = all.count { it.status == "open" }
    val doneToday = all.count { it.status == "done" && it.completion == today }
    fun preset(st: String, d: String, pr: String = "any", s0: String = sort) {
        status = st; due = d; prio = pr; sort = s0; tag = ""; note = ""
        listOf("tk_status" to st, "tk_due" to d, "tk_prio" to pr, "tk_sort" to s0, "tk_tag" to "", "tk_note" to "").forEach { (k, v) -> save(k, v) }
    }
    Blocks("tasks", linkedMapOf<String, @Composable () -> Unit>(
        "add" to {
    // add
    var add by remember { mutableStateOf("") }; var addPrio by remember { mutableStateOf(2) }; var addDue by remember { mutableStateOf("") }
    StoaCard("New task", action = { Muted("→ " + E.inbox.substringAfterLast('/').removeSuffix(".md"), size = 12) }) {
        Field(add, { add = it }, "What needs doing?", onDone = {
            val t = add.trim(); if (t.isEmpty()) return@Field
            val dd = when (addDue) { "today" -> LocalDate.now().toString(); "tomorrow" -> LocalDate.now().plusDays(1).toString(); "week" -> LocalDate.now().plusDays(7).toString(); else -> "" }
            val line = listOf(t, PRIO_EMOJI[addPrio] ?: "").filter { it.isNotEmpty() }.joinToString(" ") + (if (dd.isNotEmpty()) " 📅 $dd" else "")
            add = ""; scope.launch {
                if (!E.exists(E.inbox)) E.create(E.inbox, "# Inbox\n\n")
                E.addTask(E.inbox, null, line); E.toast("Task added", E.inbox.substringAfterLast('/').removeSuffix(".md"), "ach")
            }
        })
        Chips(listOf(5, 4, 3, 2), addPrio, { if (it == 2) "Normal" else (PRIO_EMOJI[it] ?: "") + when (it) { 5 -> " Highest"; 4 -> " High"; else -> " Medium" } }) { addPrio = it }
        Chips(listOf("", "today", "tomorrow", "week"), addDue, { when (it) { "" -> "No date"; "week" -> "In a week"; else -> it.replaceFirstChar { c -> c.uppercase() } } }) { addDue = it }
    }
        },
        "stats" to {
    // tap a number to jump straight to that list
    StoaCard {
        Row(Modifier.fillMaxWidth()) {
            listOf(Triple("$open", "open", { preset("open", "any") }), Triple("$dueToday", "due today", { preset("open", "today") }),
                Triple("$overdue", "overdue", { preset("open", "overdue") }), Triple("$doneToday", "done today", { preset("done", "any", s0 = "done") })).forEach { (n, l, go) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { go() }.padding(vertical = 4.dp)) {
                    Text(n, fontFamily = Display, fontWeight = androidx.compose.ui.text.font.FontWeight.Light, fontSize = 26.sp, color = if (l == "overdue" && overdue > 0) ink.warn else ink.ink)
                    Text(l.uppercase(), fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.1.sp, color = ink.mute)
                }
            }
        }
    }
        },
        "list" to {
    var group by remember { mutableStateOf(p.str("tk_group", "none")) }
    var panel by remember { mutableStateOf(false) }
    val active = listOf(due != "any", prio != "any", tag.isNotEmpty(), note.isNotEmpty(), status != "open").count { it }
    StoaCard("Tasks", action = { Muted("${shown.size} shown", size = 12) }) {
        Field(q, { q = it }, "Search tasks or notes…")
        // one-tap views
        val presets = listOf(
            "Everything" to { preset("open", "any") }, "Needs attention" to { preset("open", "attention", s0 = "prio") }, "Today" to { preset("open", "today") },
            "Overdue" to { preset("open", "overdue") }, "This week" to { preset("open", "soon") }, "Important" to { preset("open", "any", "4", "due") },
            "No date" to { preset("open", "none", s0 = "prio") }, "Recently done" to { preset("done", "any", s0 = "done") })
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (l, go) -> Text(l, Modifier.clip(RoundedCornerShape(50)).border(1.dp, ink.line2, RoundedCornerShape(50)).clickable { go() }.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 13.sp, color = ink.ink) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text((if (panel) "− " else "+ ") + "FILTER & SORT" + (if (active > 0) " · $active ON" else ""), Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { panel = !panel }.padding(vertical = 8.dp),
                fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.3.sp, color = if (active > 0) ink.ink else ink.mute)
            Text("SORT: " + when (sort) { "due" -> "DUE ↑"; "due-desc" -> "DUE ↓"; "prio" -> "PRIORITY"; "bounty" -> "XP"; "title" -> "A–Z"; "note" -> "NOTE"; else -> "DONE" }, Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                val order = listOf("due", "due-desc", "prio", "bounty", "title", "note", "done"); sort = order[(order.indexOf(sort) + 1) % order.size]; save("tk_sort", sort)
            }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute)
            if (active > 0) Text("RESET", Modifier.clip(RoundedCornerShape(6.dp)).clickable { preset("open", "any") }.padding(6.dp), fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute)
        }
        AnimatedVisibility(panel) {
            Column {
                Seg(listOf("open" to "Open", "done" to "Done", "all" to "All"), status, { status = it; save("tk_status", it) })
                Kicker("Due", Modifier.padding(top = 8.dp))
                Chips(listOf("any", "attention", "overdue", "today", "soon", "later", "none"), due, { when (it) { "any" -> "Any"; "attention" -> "Needs attention"; "soon" -> "Next 7 days"; "none" -> "No date"; else -> it.replaceFirstChar { c -> c.uppercase() } } }) { due = it; save("tk_due", it) }
                Kicker("Priority", Modifier.padding(top = 6.dp))
                Chips(listOf("any", "5", "4", "3", "2", "1"), prio, { when (it) { "any" -> "Any"; "5" -> "🔺 Highest"; "4" -> "⏫ High"; "3" -> "🔼 Medium"; "2" -> "Normal"; else -> "🔽 Low" } }) { prio = it; save("tk_prio", it) }
                Kicker("Sort", Modifier.padding(top = 6.dp))
                Chips(listOf("due", "due-desc", "prio", "bounty", "title", "note", "done"), sort, { when (it) { "due" -> "Due ↑"; "due-desc" -> "Due ↓"; "prio" -> "Priority"; "bounty" -> "XP bounty"; "title" -> "A–Z"; "note" -> "Note"; else -> "Completed" } }) { sort = it; save("tk_sort", it) }
                Kicker("Group by", Modifier.padding(top = 6.dp))
                Chips(listOf("none", "due", "note", "prio", "tag"), group, { when (it) { "none" -> "Nothing"; "due" -> "When"; "note" -> "Note"; "prio" -> "Priority"; else -> "Tag" } }) { group = it; p.put("tk_group", it) }
                Kicker("Tag", Modifier.padding(top = 6.dp))
                Chips(listOf("") + tags, tag, { if (it.isEmpty()) "Any" else it }) { tag = it; save("tk_tag", it) }
                Kicker("Note", Modifier.padding(top = 6.dp))
                Chips(listOf("") + notes, note, { if (it.isEmpty()) "Any" else it.substringAfterLast('/').removeSuffix(".md") }) { note = it; save("tk_note", it) }
            }
        }
        Spacer(Modifier.height(6.dp)); Divider()
        if (shown.isEmpty()) Empty(if (status == "open") "Nothing matches. Clear skies." else "Nothing here.")
        val list = shown.take(limit)
        fun bucket(t: Task): String = when (group) {
            "due" -> { val d = t.due; when { d == null -> "No date"; d < today -> "Overdue"; d == today -> "Today"; d <= soon -> "This week"; else -> "Later" } }
            "note" -> t.file.removeSuffix(".md")
            "prio" -> when (t.prio) { 5 -> "🔺 Highest"; 4 -> "⏫ High"; 3 -> "🔼 Medium"; 2 -> "Normal"; else -> "🔽 Low" }
            "tag" -> t.tags.firstOrNull() ?: "No tag"
            else -> ""
        }
        val groups: List<Pair<String, List<Task>>> = if (group == "none") listOf("" to list) else {
            val order = when (group) { "due" -> listOf("Overdue", "Today", "This week", "Later", "No date"); "prio" -> listOf("🔺 Highest", "⏫ High", "🔼 Medium", "Normal", "🔽 Low"); else -> emptyList() }
            list.groupBy { bucket(it) }.toList().sortedBy { (k, _) -> order.indexOf(k).let { i -> if (i < 0) 99 else i }.toString().padStart(3, '0') + k.lowercase() }
        }
        groups.forEach { (g, ts) ->
            if (g.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Kicker(g, Modifier.weight(1f), color = if (g == "Overdue") ink.warn else ink.mute); Text("${ts.size}", fontFamily = Mono, fontSize = 10.sp, color = ink.faint)
            }
            ts.forEachIndexed { i, t ->
                CheckRow(t.status == "done", (PRIO_EMOJI[t.prio]?.takeIf { it.isNotEmpty() }?.let { "$it " } ?: "") + t.text, { E.setTask(t, it) },
                    onOpen = { Apps.openInObsidian(ctx, E.vaultName, t.path) },
                    trailing = {
                        Column(horizontalAlignment = Alignment.End) {
                            val w = whenText(t)
                            if (w.isNotEmpty() && group != "due") Text(w.uppercase(), fontFamily = Mono, fontSize = 9.sp, letterSpacing = 1.sp, color = if (t.due != null && t.due < today && t.status == "open") ink.warn else ink.mute)
                            if (group != "note") Text(t.file.removeSuffix(".md"), Modifier.width(110.dp), fontSize = 10.sp, color = ink.faint, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                        Spacer(Modifier.width(6.dp)); XpHint(taskXP(t))
                    }, divider = i < ts.size - 1)
            }
        }
        if (shown.size > limit) Pill("Show ${minOf(40, shown.size - limit)} more", { limit += 40 }, Modifier.fillMaxWidth().padding(top = 10.dp), small = true)
        Muted("Tap ↗ on a task to open its note in Obsidian.", Modifier.padding(top = 10.dp), 11)
    }
        }
    ))

}
