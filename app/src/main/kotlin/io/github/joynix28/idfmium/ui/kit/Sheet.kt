// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un panneau posé sur la carte, à trois hauteurs. @param at 0 le plus bas, 2 le plus haut. */
@Stable
class SheetState(at: Int = 1) {
    var at by mutableIntStateOf(at); private set
    internal val y = Animatable(Float.NaN); internal var stops by mutableStateOf(floatArrayOf()); internal var scope: CoroutineScope? = null; internal var calm = false
    /** Hauteur visible, en pixels, une fois posé. */
    var visible by mutableIntStateOf(0); internal set
    val top get() = at == stops.lastIndex
    internal suspend fun drag(d: Float) { if (stops.isEmpty()) return; y.snapTo((y.value + d).coerceIn(stops.last(), stops.first()))
        // Tiré jusqu'en haut par la liste, il y est : les boutons de la carte doivent le savoir.
        if (y.value <= stops.last() + 0.5f) at = stops.lastIndex else if (at == stops.lastIndex && y.value > stops.last() + 24f && stops.size > 1) at = stops.lastIndex - 1 }
    internal suspend fun settle(v: Float) {
        if (stops.isEmpty()) return; val now = y.value; val go = when { v < -900 -> stops.indexOfFirst { it < now - 1 }.takeIf { it >= 0 } ?: stops.lastIndex; v > 900 -> stops.indexOfLast { it > now + 1 }.takeIf { it >= 0 } ?: 0; else -> stops.indices.minBy { abs(stops[it] - now) } }
        move(go, v)
    }
    internal suspend fun move(i: Int, v: Float = 0f) { if (stops.isEmpty()) { at = i; return }; at = i.coerceIn(0, stops.lastIndex); if (calm) y.snapTo(stops[at]) else y.animateTo(stops[at], spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), v) }
    fun to(i: Int) { val s = scope; if (s == null) at = i else s.launch { move(i) } }
}

/** @param heights ce qui reste visible à chaque hauteur, de la plus basse à la plus haute. */
@Composable
fun Sheet(s: SheetState, heights: (Dp) -> List<Dp>, modifier: Modifier = Modifier, onVisible: (Int) -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(modifier.fillMaxSize()) {
    val d = androidx.compose.ui.platform.LocalDensity.current; val whole = maxHeight; val scope = rememberCoroutineScope(); s.scope = scope; s.calm = Ui.feel.calm; val simple = Ui.feel.simple
    // Sur un écran large, le panneau est à gauche, toujours ouvert, et la carte reste entière à côté.
    val wide = Ui.wide; val stops = with(d) { (if (wide) listOf(whole - 12.dp) else heights(whole)).map { (whole - it.coerceAtMost(whole)).toPx() } }
    LaunchedEffect(stops) { val a = stops.toFloatArray(); if (!a.contentEquals(s.stops)) { s.stops = a; s.move(s.at.coerceIn(0, a.lastIndex)); if (s.y.value.isNaN()) s.y.snapTo(a[s.at.coerceIn(0, a.lastIndex)]) } }
    LaunchedEffect(s.at, stops) { val v = with(d) { whole.toPx() - stops[s.at.coerceIn(0, stops.lastIndex)] }.roundToInt(); s.visible = v; onVisible(if (wide) 0 else v) }
    val link = remember(s) { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y >= 0 || s.stops.isEmpty()) return Offset.Zero; val room = s.y.value - s.stops.last(); if (room <= 0.5f) return Offset.Zero; val use = available.y.coerceAtLeast(-room); scope.launch { s.drag(use) }; return Offset(0f, use) }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y <= 0) return Offset.Zero; scope.launch { s.drag(available.y) }; return Offset(0f, available.y) }
        override suspend fun onPreFling(available: Velocity): Velocity { if (s.stops.isEmpty() || s.y.value <= s.stops.last() + 0.5f) return Velocity.Zero; if (available.y < 0) { s.settle(available.y); return available }; return Velocity.Zero }
        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { if (s.stops.isNotEmpty() && s.stops.none { abs(it - s.y.value) < 1f }) s.settle(available.y); return available }
    } }
    val high = with(d) { (whole.toPx() - (stops.lastOrNull() ?: 0f)).toDp() }; val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    val first = stops[s.at.coerceIn(0, stops.lastIndex)]
    Column(Modifier.offset { IntOffset(0, (if (s.y.value.isNaN()) first else s.y.value).roundToInt()) }.then(if (wide) Modifier.padding(start = 12.dp).width(SIDE.dp) else Modifier.fillMaxWidth()).height(high).then(if (simple) Modifier else Modifier.shadow(18.dp, shape, clip = false, ambientColor = androidx.compose.ui.graphics.Color(0x33000000), spotColor = androidx.compose.ui.graphics.Color(0x40000000))).clip(shape).background(Ui.c.bg).nestedScroll(link)
        .draggable(rememberDraggableState { v -> scope.launch { s.drag(v) } }, Orientation.Vertical, onDragStopped = { s.settle(it) })) {
        Column(Modifier.fillMaxWidth().background(Ui.c.card)) { val words = tr("Agrandir ou réduire", "Expand or collapse"); Box(Modifier.fillMaxWidth().height(18.dp).tap(words, give = 1f) { s.to(if (s.top) 1.coerceAtMost(stops.lastIndex) else s.at + 1) }.semantics { contentDescription = words }, Alignment.Center) { Box(Modifier.size(38.dp, 4.5.dp).clip(RoundedCornerShape(3.dp)).background(Ui.c.rule)) } }
        content()
    }
}
