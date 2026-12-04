package com.stoa.app.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop

/** A page whose sections sit side by side; swipe on the top half of the screen (or tap the tabs) to move between them. */
@Composable
fun SubPaged(title: String, kicker: String?, key: String, subs: List<Pair<String, String>>, current: String, onCurrent: (String) -> Unit, content: @Composable (String) -> Unit) {
    val ui = LocalUi.current
    val start = subs.indexOfFirst { it.first == current }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = start) { subs.size }
    DisposableEffect(pager, key) { ui.subPagers[key] = pager; onDispose { if (ui.subPagers[key] === pager) ui.subPagers.remove(key) } }
    // only a swipe that settles on a new sub-page updates the choice (never the initial value, which would undo a jump)
    val subsNow by androidx.compose.runtime.rememberUpdatedState(subs); val curNow by androidx.compose.runtime.rememberUpdatedState(current); val onCur by androidx.compose.runtime.rememberUpdatedState(onCurrent)
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { i -> subsNow.getOrNull(i)?.first?.let { if (it != curNow) onCur(it) } } }
    LaunchedEffect(current) { val i = subs.indexOfFirst { it.first == current }; if (i >= 0 && i != pager.currentPage) pager.scrollToPage(i) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (subs.size > 1) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { SegPager(subs, pager) { i -> scope.launch { pager.animateScrollToPage(i) } } }
        if (kicker != null) Kicker(kicker, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = false, key = { subs[it].first }) { i ->
            if (subs[i].first == "home") Box(Modifier.fillMaxSize()) { content("home") }
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 28.dp)) { content(subs[i].first) }
        }
        // thumb-reach arrows at the middle of each edge: step to the previous / next sub-page
        if (subs.size > 1) {
            val cur = pager.currentPage
            EdgeTab(Modifier.align(Alignment.CenterStart), left = true, enabled = cur > 0) { scope.launch { pager.animateScrollToPage(cur - 1) } }
            EdgeTab(Modifier.align(Alignment.CenterEnd), left = false, enabled = cur < subs.size - 1) { scope.launch { pager.animateScrollToPage(cur + 1) } }
        }
        }

    }
}

/** Tabs whose underline follows the pager as you swipe. */
@Composable
fun SegPager(items: List<Pair<String, String>>, pager: PagerState, onPick: (Int) -> Unit) {
    val ink = LocalInk.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)) {
        val w = maxWidth / items.size.coerceAtLeast(1)
        val pos = pager.currentPage + pager.currentPageOffsetFraction
        Column {
            Row(Modifier.fillMaxWidth().height(40.dp)) {
                items.forEachIndexed { i, (_, label) ->
                    val near = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f)
                    Box(Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPick(i) }, contentAlignment = Alignment.Center) {
                        Text(label.uppercase(), color = lerp(ink.faint, ink.ink, near), fontSize = 10.5.sp, letterSpacing = 1.4.sp, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.line)) { Box(Modifier.offset(x = w * pos + w * .2f).width(w * .6f).height(1.dp).background(ink.ink)) }
        }
    }
}

/** Renders a sub-page's widgets in the order (and visibility) set in Settings → Layout. */
@Composable
fun Blocks(sub: String, blocks: Map<String, @Composable () -> Unit>) {
    val ui = LocalUi.current
    for ((k, on) in ui.widgetOrder(sub)) if (on) androidx.compose.runtime.key(k) { blocks[k]?.invoke() }
}

@Composable
fun EdgeTab(modifier: Modifier, left: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = LocalInk.current
    val a by androidx.compose.animation.core.animateFloatAsState(if (enabled) 1f else 0f, label = "edge")
    if (a <= 0.01f) return
    val shape = if (left) androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp) else androidx.compose.foundation.shape.RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
    Box(modifier.graphicsLayer { alpha = a }.width(20.dp).height(56.dp).clip(shape).background(ink.card.copy(alpha = .55f)).border(1.dp, ink.ink.copy(alpha = .08f), shape)
        .clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(if (left) "‹" else "›", color = ink.mute, fontSize = 18.sp)
    }
}
