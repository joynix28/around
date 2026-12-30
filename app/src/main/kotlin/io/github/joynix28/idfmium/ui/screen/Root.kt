// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.Lang
import io.github.joynix28.idfmium.core.tr
import io.github.joynix28.idfmium.data.Colors
import io.github.joynix28.idfmium.data.Look
import io.github.joynix28.idfmium.guide.Guide
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.map.ChartView
import io.github.joynix28.idfmium.ui.map.night
import io.github.joynix28.idfmium.widget.Ink
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** @param map la carte passe sous l'heure du téléphone : c'est elle, claire ou sombre, qui en décide l'encre. */
@Composable
fun AppTheme(map: Boolean = false, content: @Composable () -> Unit) {
    val p by Graph.store.prefs.collectAsState(); val c = LocalContext.current; val dark = when (p.look) { Look.AUTO -> isSystemInDarkTheme(); Look.DAY -> false; else -> true }; Lang.forced = p.language
    var skin = if (dark) Night else Day
    if (p.colors == Colors.WALLPAPER && Build.VERSION.SDK_INT >= 31) { val m = if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c); skin = skin.copy(bg = if (dark) m.surface else m.surfaceContainer, card = if (dark) m.surfaceContainer else m.surfaceBright, sunk = if (dark) m.surfaceContainerHighest else m.surfaceContainerHighest, ink = m.onSurface, ink2 = m.onSurfaceVariant, rule = m.outlineVariant, accent = m.primary, onAccent = m.onPrimary, soft = m.primaryContainer, onSoft = m.onPrimaryContainer) }
    if (p.look == Look.BLACK) skin = skin.black(); if (p.strong) skin = skin.strong()
    val night = if (map && Nav.top.night) true else if (map && Nav.top.map) p.map.night(dark, Nav.chart.land) else dark; val v = LocalView.current; if (!v.isInEditMode) SideEffect { (v.context as? android.app.Activity)?.window?.let { w -> WindowCompat.getInsetsController(w, v).apply { isAppearanceLightStatusBars = !night; isAppearanceLightNavigationBars = !dark && !(map && Nav.top.night) } } }
    Theme(skin, Ink.fonts, p.big, Feel(p.calm, p.simple, p.glass), content)
}

@Composable
fun Root() = AppTheme(true) {
    val p by Graph.store.prefs.collectAsState(); val page = Nav.top; val insets = bars();  val chart = Nav.chart; val glass = p.glass && Build.VERSION.SDK_INT >= 31
    val layer = rememberGraphicsLayer(); val back = remember(glass) { if (glass) Backdrop(layer) else null }; val calm = p.calm; val sheer = rememberGraphicsLayer(); val front = remember(glass) { if (glass) Backdrop(sheer) else null }
    // La page qui défile sous la barre : le verre la suit.
    val follow = remember(front) { object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection { override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset { front?.let { it.frame++ }; return androidx.compose.ui.geometry.Offset.Zero } } }
    LaunchedEffect(page, front) { val f = front ?: return@LaunchedEffect; val end = System.currentTimeMillis() + 700; while (System.currentTimeMillis() < end) { androidx.compose.runtime.withFrameNanos { }; f.frame++ }; while (true) { delay(1_000); f.frame++ } }
    // Le geste retour : la page se détache et suit le doigt avant de partir, ou revient si l'on change d'avis.
    val pull = remember { androidx.compose.animation.core.Animatable(0f) }; var side by remember { mutableFloatStateOf(1f) }
    androidx.activity.compose.PredictiveBackHandler(Nav.stack.isNotEmpty() || Nav.sheet != null) { moves -> try { moves.collect { e -> if (!calm && Nav.sheet == null) { side = if (e.swipeEdge == androidx.activity.BackEventCompat.EDGE_LEFT) 1f else -1f; pull.snapTo(e.progress) } }; Nav.back(); pull.snapTo(0f) } catch (e: kotlinx.coroutines.CancellationException) { withContext(kotlinx.coroutines.NonCancellable) { pull.animateTo(0f, tween(220, easing = Motion.out)) }; throw e } }
    val room0 = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize; val wide = with(androidx.compose.ui.platform.LocalDensity.current) { room0.width.toDp() } >= 700.dp; val rail = if (wide && page.tab >= 0) 96.dp else 0.dp
    val bar = if (wide) 0.dp else if (p.simple) 72.dp else 80.dp; val tabs = page.tab >= 0; val pad = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + if (tabs) bar else 0.dp)
    // Une page de plus haut est posée sur la carte : ses boutons savent où finit la barre d'état.
    val high = with(androidx.compose.ui.platform.LocalDensity.current) { insets.calculateTopPadding().roundToPx() }; LaunchedEffect(high) { chart.bar = high }
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { 58.dp.roundToPx() }
    LaunchedEffect(page, high) { if (page !is LivePage && !io.github.joynix28.idfmium.guide.Small.on) chart.top = if (page is DetailPage || page is LineMapPage) high + room else high; if (!page.map) chart.moving = false }
    // Tablette, pliant ouvert, téléphone couché : les onglets passent à gauche, les panneaux aussi.
    val taken = with(androidx.compose.ui.platform.LocalDensity.current) { (rail + (SIDE + 24).dp).roundToPx() }; LaunchedEffect(wide, page.map, taken) { chart.left = if (wide && page.map) taken else 0 }
    CompositionLocalProvider(LocalBackdrop provides back, LocalWide provides wide) {
        Box(Modifier.fillMaxSize().background(Ui.c.bg)) {
            Box(Modifier.fillMaxSize().backdrop(back)) { ChartView(chart, Modifier.fillMaxSize()) }
            if (io.github.joynix28.idfmium.guide.Small.on) { SmallView(); return@Box }
            @OptIn(ExperimentalSharedTransitionApi::class) SharedTransitionLayout(Modifier.fillMaxSize()) { AnimatedContent(page, Modifier.fillMaxSize().nestedScroll(follow).backdrop(front).graphicsLayer { val p = pull.value; if (p > 0f) { val s = 1f - 0.09f * p; scaleX = s; scaleY = s; translationX = side * p * 26.dp.toPx(); shape = RoundedCornerShape((30 * p).dp); clip = true; shadowElevation = 18.dp.toPx() * p } }, {
                if (calm) EnterTransition.None togetherWith ExitTransition.None
                else if (targetState.tab >= 0 && initialState.tab >= 0) fadeIn(tween(160)) togetherWith fadeOut(tween(90))
                else if (Nav.forward) (fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 9 }) togetherWith fadeOut(tween(110))
                else fadeIn(tween(200)) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 9 })
            }, label = "page") { x -> CompositionLocalProvider(LocalShared provides Shared(this@SharedTransitionLayout, this)) { Box(Modifier.fillMaxSize().then(if (x.map) Modifier else Modifier.background(Ui.c.bg).stopTouches()).padding(start = if (wide && x.tab >= 0) 96.dp else 0.dp), Alignment.TopCenter) { Box(if (wide && !x.full) Modifier.widthIn(max = 760.dp).fillMaxSize() else Modifier.fillMaxSize()) { x.Show(pad) } } } } }
            AnimatedVisibility(tabs && wide, Modifier.align(Alignment.CenterStart), if (calm) EnterTransition.None else fadeIn(tween(160)), if (calm) ExitTransition.None else fadeOut(tween(100))) { Rail(page.tab, insets, listOfNotNull(back, front)) }
            AnimatedVisibility(tabs && !wide, Modifier.align(Alignment.BottomCenter), if (calm) EnterTransition.None else fadeIn(tween(160)) + slideInVertically { it / 3 }, if (calm) ExitTransition.None else fadeOut(tween(100))) { Tabs(page.tab, insets.calculateBottomPadding(), listOfNotNull(back, front)) }
            Toast(Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = pad.calculateBottomPadding() + 14.dp))
        }
        Nav.opening?.let { who -> if (calm) LaunchedEffect(Unit) { Nav.ready = true; Nav.opening = null } else io.github.joynix28.idfmium.ui.view.Opening(who, { Nav.ready = true }) { Nav.opening = null } }
        val sheet = Nav.sheet.takeIf { !io.github.joynix28.idfmium.guide.Small.on }
        if (sheet != null) ModalBottomSheet({ Nav.sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ui.c.card, contentColor = Ui.c.ink, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tonalElevation = 0.dp, dragHandle = { Box(Modifier.padding(vertical = 11.dp).size(38.dp, 4.5.dp).clip(RoundedCornerShape(3.dp)).background(Ui.c.rule)) }) { CompositionLocalProvider(LocalPaper provides true) { sheet() } }
    }
}

/**
 * La place des barres du téléphone et de l'encoche, sans celle du clavier : une page qui a un champ se
 * relève elle-même, une seule fois. Comptée ici aussi, elle le serait deux fois et le champ disparaîtrait.
 */
@Composable fun bars(): PaddingValues = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
/** Pose un élément au-dessus du clavier s'il est ouvert, sinon au-dessus de la barre du téléphone. */
@Composable fun Modifier.above(): Modifier = windowInsetsPadding(WindowInsets.ime.union(WindowInsets.systemBars).only(WindowInsetsSides.Bottom))

/** Une page pleine ne laisse pas passer le doigt jusqu'à la carte. */
private fun Modifier.stopTouches() = pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }

private fun tabs() = listOf(Triple(tr("Aller", "Go"), Ic.Route, Ic.RouteFill), Triple(tr("Horaires", "Departures"), Ic.Clock, Ic.ClockFill), Triple(tr("Trafic", "Traffic"), Ic.Pulse, Ic.PulseFill), Triple(tr("Plus", "More"), Ic.Menu, Ic.MenuFill))

/** Où en est la pastille, qui glisse d'un onglet à l'autre. */
@Composable
private fun sliding(now: Int) = androidx.compose.animation.core.animateFloatAsState(now.coerceAtLeast(0).toFloat(), if (Ui.feel.calm) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(0.78f, 380f), label = "onglet")

/** Les mêmes onglets, debout à gauche, quand l'écran est large. */
@Composable
private fun Rail(now: Int, insets: PaddingValues, over: List<Backdrop>) { val going by Guide.state.collectAsState(); val shape = RoundedCornerShape(30.dp); val all = tabs(); val calm = Ui.feel.calm; val slide by sliding(now); val soft = Ui.c.soft
    Column(Modifier.padding(start = 12.dp, top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding()).width(76.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        if (going != null && now != 0) Box(Modifier.size(56.dp).clip(RoundedCornerShape(20.dp)).background(Ui.c.accent).tap(tr("Reprendre le guidage", "Back to guidance")) { Nav.open(LivePage()) }, Alignment.Center) { Icon(Ic.Here, tr("Reprendre le guidage", "Back to guidance"), Modifier.size(24.dp), Ui.c.onAccent) }
        Box(Modifier.width(76.dp).height((all.size * 66 + 10).dp).shadow(14.dp, shape, clip = false, ambientColor = Color(0x26000000), spotColor = Color(0x3A000000)).glass(shape, Ui.c.card, 30.dp, over, 16.dp, if (Ui.c.dark) 0.70f else 0.74f)) {
            Canvas(Modifier.matchParentSize().padding(5.dp)) { val h = size.height / all.size; drawRoundRect(soft.copy(alpha = 0.92f), androidx.compose.ui.geometry.Offset(0f, h * slide), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(25.dp.toPx())) }
            Column(Modifier.matchParentSize().padding(vertical = 5.dp), Arrangement.SpaceEvenly) { all.forEachIndexed { i, (n, l, f) -> Tab(n, if (i == now) f else l, i == now, Modifier.weight(1f).fillMaxWidth(), false) { Nav.tab(i) } } }
        } } }

/**
 * Les quatre onglets, sur une barre de verre qui flotte : la page passe dessous. La pastille glisse d'un onglet
 * à l'autre. En mode simple, une barre pleine, plus haute, collée au bord.
 */
@Composable
private fun Tabs(now: Int, bottom: androidx.compose.ui.unit.Dp, over: List<Backdrop>) { val going by Guide.state.collectAsState(); val simple = Ui.feel.simple; val calm = Ui.feel.calm; val all = tabs()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (going != null && now != 0) Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).widthIn(max = 520.dp).fillMaxWidth().clip(Round).background(Ui.c.accent).tap { Nav.open(LivePage()) }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.Here, null, Modifier.size(20.dp), Ui.c.onAccent); Txt(going!!.cue.title, Modifier.weight(1f), Ui.t.strong, Ui.c.onAccent, 1); Icon(Ic.Next, null, Modifier.size(16.dp), Ui.c.onAccent) }
        @Composable fun Tabs(modifier: Modifier, lit: Boolean) = Row(modifier, Arrangement.SpaceEvenly, Alignment.CenterVertically) { all.forEachIndexed { i, (n, l, f) -> Tab(n, if (i == now) f else l, i == now, Modifier.weight(1f), lit && i == now) { Nav.tab(i) } } }
        if (simple) Tabs(Modifier.fillMaxWidth().background(Ui.c.card).padding(bottom = bottom).height(72.dp), true)
        else { val shape = RoundedCornerShape(32.dp); val slide by sliding(now); val soft = Ui.c.soft
            val ground = Ui.c.bg; Box(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.62f to ground.copy(alpha = 0.72f), 0.9f to ground)), Alignment.Center) { Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = bottom + 8.dp).widthIn(max = 520.dp).fillMaxWidth().height(64.dp).shadow(16.dp, shape, clip = false, ambientColor = Color(0x26000000), spotColor = Color(0x3A000000)).glass(shape, Ui.c.card, 32.dp, over, 16.dp, if (Ui.c.dark) 0.70f else 0.74f)) {
                Canvas(Modifier.matchParentSize().padding(5.dp)) { val w = size.width / all.size; drawRoundRect(soft.copy(alpha = 0.92f), androidx.compose.ui.geometry.Offset(w * slide, 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
                Tabs(Modifier.matchParentSize().padding(horizontal = 5.dp), false)
            } } }
    }
}
@Composable private fun Tab(name: String, icon: ImageVector, on: Boolean, modifier: Modifier, pill: Boolean, onClick: () -> Unit) { val c = Ui.c; val ink by androidx.compose.animation.animateColorAsState(if (on) c.onSoft else c.ink2, tween(180), label = "encre"); val up by androidx.compose.animation.core.animateFloatAsState(if (on && !Ui.feel.calm) 1.08f else 1f, androidx.compose.animation.core.spring(0.5f, 500f), label = "icône")
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(26.dp)).tap(name, role = Role.Tab, onClick = onClick).semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) { Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (pill) c.soft else Color.Transparent).padding(horizontal = 18.dp, vertical = 2.dp)) { Icon(icon, null, Modifier.size(23.dp).graphicsLayer { scaleX = up; scaleY = up }, ink) }; Txt(name, Modifier.padding(top = 2.dp), Ui.t.small.copy(fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium), ink, 1) } }

@Composable
private fun Toast(modifier: Modifier) { val n = Nav.note; var shown by remember { mutableStateOf<Nav.Note?>(null) }
    LaunchedEffect(n) { if (n != null) { shown = n; delay(if (n.action != null) 6_500 else 3_800); if (Nav.note === n) Nav.hush() } }
    AnimatedVisibility(n != null, modifier, fadeIn() + slideInVertically { it / 2 }, fadeOut()) { val x = shown ?: return@AnimatedVisibility; Row(Modifier.padding(horizontal = 14.dp).shadow(10.dp, Soft).clip(Soft).background(if (Ui.c.dark) Color(0xFFF0F4FA) else Color(0xFF0C1A2B)).tap { Nav.hush() }.padding(start = 16.dp, end = if (x.action != null) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 40.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { val ink = if (Ui.c.dark) Color(0xFF0C1A2B) else Color.White; if (x.bad) Icon(Ic.Warn, null, Modifier.size(18.dp), if (Ui.c.dark) Color(0xFFB45100) else Color(0xFFFFB45C)); Txt(x.text, Modifier.weight(1f, fill = false), Ui.t.strong, ink); if (x.action != null) Box(Modifier.clip(Tight).tap { Nav.hush(); x.run() }.padding(horizontal = 12.dp, vertical = 10.dp)) { Txt(x.action, style = Ui.t.item, color = if (Ui.c.dark) Color(0xFF12429B) else Color(0xFF8DB4FF)) } } } }
