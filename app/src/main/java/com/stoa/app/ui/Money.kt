package com.stoa.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stoa.app.vault.Money
import com.stoa.app.vault.fmtMoney
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val SPEND = Color(0xFFE59866)
private val EARN = Color(0xFF82C99B)

/** Home: one quiet line — spent today and this week. */
@Composable
fun MoneyLine() {
    val E = LocalEngine.current; val ui = LocalUi.current; val ink = LocalInk.current
    val cur = E.currency; val d = E.day()
    val week = (0..6).sumOf { E.days[LocalDate.now().minusDays(it.toLong()).toString()]?.spent ?: 0.0 }
    StoaCard(modifier = Modifier.clickable { ui.goSub(ui.pageOf("today"), "today") }) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtMoney(cur, d.spent), fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 26.sp, color = ink.ink)
            Text("  SPENT TODAY", fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute, modifier = Modifier.padding(bottom = 5.dp).weight(1f))
            Text(fmtMoney(cur, week) + " · 7D", fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.sp, color = ink.mute, modifier = Modifier.padding(bottom = 5.dp))
        }
        d.money.lastOrNull()?.let { m -> Muted("Last: " + (if (m.income) "+" else "") + fmtMoney(cur, m.amount) + (if (m.desc.isNotBlank()) " · " + m.desc else "") + (if (m.time.isNotBlank()) " · " + m.time else ""), size = 12) }
            ?: Muted("Type /f 250 - lunch in Capture or search to log a spend.", size = 12)
    }
}

/** Today: every entry with time, amount and note; long-press one to remove it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MoneyCard() {
    val E = LocalEngine.current; val ink = LocalInk.current; val scope = rememberCoroutineScope()
    val cur = E.currency; val d = E.day()
    var add by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Money?>(null) }
    StoaCard("Finances", action = { Text((if (d.earned > 0) "+" + fmtMoney(cur, d.earned) + "  ·  " else "") + "−" + fmtMoney(cur, d.spent), fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.sp, color = ink.mute) }) {
        if (d.money.isEmpty()) Muted("Nothing logged today.", size = 13)
        d.money.forEachIndexed { i, m ->
            Row(Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { confirm = m }).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.time.ifBlank { "—" }, Modifier.width(46.dp), fontFamily = Mono, fontSize = 11.sp, color = ink.faint)
                Text(m.desc.ifBlank { if (m.income) "Income" else "Spent" }, Modifier.weight(1f), color = ink.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (m.income) "+" else "−") + fmtMoney(cur, m.amount), fontFamily = Mono, fontSize = 14.sp, color = if (m.income) EARN else ink.ink)
            }
            if (i < d.money.size - 1) Divider()
        }
        Field(add, { add = it }, "250 - coffee   (+ for income)", Modifier.padding(top = 10.dp), onDone = {
            val c = finCmd("/f " + add.trim()); add = ""
            if (c != null) scope.launch { E.addMoney(c.first, c.second, c.third) }
        })
        confirm?.let { m ->
            AskDialog("Remove " + (if (m.income) "+" else "") + fmtMoney(cur, m.amount) + (if (m.desc.isNotBlank()) " · " + m.desc else "") + "?", emptyList(), "Remove", { confirm = null }) { confirm = null; scope.launch { E.removeMoney(LocalDate.now(), m) } }
        }
    }
}

/** Almanac: the week's spending as a soft curve, one point a day. */
@Composable
fun MoneyWeek(keys: List<String>) {
    val E = LocalEngine.current; val ink = LocalInk.current
    val cur = E.currency; val today = LocalDate.now().toString()
    val spent = keys.map { k -> if (k > today) -1.0 else E.days[k]?.spent ?: 0.0 }
    val earned = keys.sumOf { E.days[it]?.earned ?: 0.0 }
    val total = spent.filter { it >= 0 }.sum(); val n = spent.count { it >= 0 }.coerceAtLeast(1)
    StoaCard("Finances", action = { Text(fmtMoney(cur, total / n) + " / day", fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.sp, color = ink.mute) }) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtMoney(cur, total), fontFamily = Display, fontWeight = FontWeight.Light, fontSize = 30.sp, color = ink.ink)
            Text("  SPENT", fontFamily = Mono, fontSize = 10.sp, letterSpacing = 1.2.sp, color = ink.mute, modifier = Modifier.padding(bottom = 6.dp).weight(1f))
            if (earned > 0) Text("+" + fmtMoney(cur, earned) + " IN", fontFamily = Mono, fontSize = 11.sp, color = EARN, modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(12.dp))
        val grow by animateFloatAsState(if (total > 0) 1f else 0f, spring(dampingRatio = .85f, stiffness = 90f), label = "mw")
        val line = ink.line2
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val mx = (spent.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
            val pad = 6.dp.toPx(); val w = size.width - pad * 2; val h = size.height - pad * 2
            val pts = spent.mapIndexedNotNull { i, v -> if (v < 0) null else Offset(pad + w * i / 6f, pad + h - (h * (v / mx).toFloat() * grow)) }
            drawLine(line, Offset(0f, size.height - pad), Offset(size.width, size.height - pad), 1.dp.toPx())
            if (pts.size >= 2) {
                val p = Path(); p.moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) { val a = pts[i - 1]; val b = pts[i]; val cx = (a.x + b.x) / 2; p.cubicTo(cx, a.y, cx, b.y, b.x, b.y) }
                val fill = Path().apply { addPath(p); lineTo(pts.last().x, size.height - pad); lineTo(pts.first().x, size.height - pad); close() }
                drawPath(fill, Brush.verticalGradient(listOf(SPEND.copy(alpha = .35f), SPEND.copy(alpha = 0f))))
                drawPath(p, SPEND, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            pts.forEachIndexed { i, o -> drawCircle(SPEND, if (keys.getOrNull(i) == today) 4.5.dp.toPx() else 3.dp.toPx(), o) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            keys.forEachIndexed { i, k ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(LocalDate.parse(k).format(DateTimeFormatter.ofPattern("EEEEE")), fontFamily = Mono, fontSize = 10.sp, color = if (k == today) ink.ink else ink.mute)
                    Text(if (spent[i] > 0) compact(spent[i]) else "–", fontFamily = Mono, fontSize = 9.sp, color = ink.faint, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private fun compact(v: Double) = if (v >= 100000) "%.1fL".format(v / 100000) else if (v >= 1000) "%.1fk".format(v / 1000) else v.toLong().toString()
