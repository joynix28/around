// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
import io.github.joynix28.idfmium.widget.Ink
import kotlinx.coroutines.delay

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val p by Graph.store.prefs.collectAsState(); val c = LocalContext.current; val dark = when (p.look) { Look.AUTO -> isSystemInDarkTheme(); Look.DAY -> false; else -> true }; Lang.forced = p.language
    var skin = if (dark) Night else Day
    if (p.colors == Colors.WALLPAPER && Build.VERSION.SDK_INT >= 31) { val m = if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c); skin = skin.copy(bg = if (dark) m.surface else m.surfaceContainer, card = if (dark) m.surfaceContainer else m.surfaceBright, sunk = if (dark) m.surfaceContainerHighest else m.surfaceContainerHighest, ink = m.onSurface, ink2 = m.onSurfaceVariant, rule = m.outlineVariant, accent = m.primary, onAccent = m.onPrimary, soft = m.primaryContainer, onSoft = m.onPrimaryContainer) }
    if (p.look == Look.BLACK) skin = skin.black(); if (p.strong) skin = skin.strong()
    val v = LocalView.current; if (!v.isInEditMode) SideEffect { (v.context as? android.app.Activity)?.window?.let { w -> WindowCompat.getInsetsController(w, v).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } } }
    Theme(skin, Ink.fonts, p.big, Feel(p.calm, p.simple, p.glass), content)
}

@Composable
fun Root() = AppTheme {
    val p by Graph.store.prefs.collectAsState(); val page = Nav.top; val insets = bars();  val chart = Nav.chart; val glass = p.glass && Build.VERSION.SDK_INT >= 33
    val layer = rememberGraphicsLayer(); val back = remember(glass) { if (glass) Backdrop(layer) else null }; val calm = p.calm
    BackHandler(Nav.stack.isNotEmpty() || Nav.sheet != null) { Nav.back() }
    val bar = 64.dp; val tabs = page.tab >= 0; val pad = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + if (tabs) bar else 0.dp)
    // Une page de plus haut est posée sur la carte : ses boutons savent où finit la barre d'état.
    val high = with(androidx.compose.ui.platform.LocalDensity.current) { insets.calculateTopPadding().roundToPx() }; LaunchedEffect(high) { chart.bar = high }
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { 58.dp.roundToPx() }
    LaunchedEffect(page, high) { if (page !is LivePage) chart.top = if (page is DetailPage || page is LineMapPage) high + room else high; if (!page.map) chart.moving = false }
    CompositionLocalProvider(LocalBackdrop provides back) {
        Box(Modifier.fillMaxSize().background(Ui.c.bg)) {
            Box(Modifier.fillMaxSize().backdrop(back)) { ChartView(chart, Modifier.fillMaxSize()) }
            AnimatedContent(page, Modifier.fillMaxSize(), {
                if (calm) EnterTransition.None togetherWith ExitTransition.None
                else if (targetState.tab >= 0 && initialState.tab >= 0) fadeIn(tween(160)) togetherWith fadeOut(tween(90))
                else if (Nav.forward) (fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 9 }) togetherWith fadeOut(tween(110))
                else fadeIn(tween(200)) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 9 })
            }, label = "page") { x -> Box(Modifier.fillMaxSize().then(if (x.map) Modifier else Modifier.background(Ui.c.bg).stopTouches())) { x.Show(pad) } }
            AnimatedVisibility(tabs, Modifier.align(Alignment.BottomCenter), if (calm) EnterTransition.None else fadeIn(tween(160)) + slideInVertically { it / 3 }, if (calm) ExitTransition.None else fadeOut(tween(100))) { Tabs(page.tab, insets.calculateBottomPadding()) }
            Toast(Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = pad.calculateBottomPadding() + 14.dp))
        }
        val sheet = Nav.sheet
        if (sheet != null) ModalBottomSheet({ Nav.sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ui.c.card, contentColor = Ui.c.ink, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), tonalElevation = 0.dp, dragHandle = { Box(Modifier.padding(vertical = 11.dp).size(38.dp, 4.5.dp).clip(RoundedCornerShape(3.dp)).background(Ui.c.rule)) }) { sheet() }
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

@Composable
private fun Tabs(now: Int, bottom: androidx.compose.ui.unit.Dp) { val going by Guide.state.collectAsState()
    Column(Modifier.fillMaxWidth()) {
        if (going != null && now != 0) Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(Round).background(Ui.c.accent).tap { Nav.open(LivePage()) }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.Here, null, Modifier.size(20.dp), Ui.c.onAccent); Txt(going!!.cue.title, Modifier.weight(1f), Ui.t.strong, Ui.c.onAccent, 1); Icon(Ic.Next, null, Modifier.size(16.dp), Ui.c.onAccent) }
        Row(Modifier.fillMaxWidth().shadow(if (Ui.feel.simple) 0.dp else 14.dp, ambientColor = Color(0x22000000), spotColor = Color(0x33000000)).background(Ui.c.card).padding(bottom = bottom).height(64.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            listOf(Triple(tr("Aller", "Go"), Ic.Route, Ic.RouteFill), Triple(tr("Horaires", "Departures"), Ic.Clock, Ic.ClockFill), Triple(tr("Trafic", "Traffic"), Ic.Pulse, Ic.PulseFill), Triple(tr("Plus", "More"), Ic.Menu, Ic.MenuFill)).forEachIndexed { i, (name, line, full) -> Tab(name, if (i == now) full else line, i == now, Modifier.weight(1f)) { Nav.tab(i) } }
        }
    }
}
@Composable private fun Tab(name: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(modifier.fillMaxHeight().tap(name, role = Role.Tab, onClick = onClick).semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) { Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Ui.c.soft else Color.Transparent).padding(horizontal = 18.dp, vertical = 4.dp)) { Icon(icon, null, Modifier.size(22.dp), if (on) Ui.c.onSoft else Ui.c.ink2) }; Txt(name, Modifier.padding(top = 3.dp), Ui.t.small.copy(fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium), if (on) Ui.c.ink else Ui.c.ink2, 1) }

@Composable
private fun Toast(modifier: Modifier) { val n = Nav.note; var shown by remember { mutableStateOf<Nav.Note?>(null) }
    LaunchedEffect(n) { if (n != null) { shown = n; delay(if (n.action != null) 6_500 else 3_800); if (Nav.note === n) Nav.hush() } }
    AnimatedVisibility(n != null, modifier, fadeIn() + slideInVertically { it / 2 }, fadeOut()) { val x = shown ?: return@AnimatedVisibility; Row(Modifier.padding(horizontal = 14.dp).shadow(10.dp, Soft).clip(Soft).background(if (Ui.c.dark) Color(0xFFF0F4FA) else Color(0xFF0C1A2B)).tap { Nav.hush() }.padding(start = 16.dp, end = if (x.action != null) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 40.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { val ink = if (Ui.c.dark) Color(0xFF0C1A2B) else Color.White; if (x.bad) Icon(Ic.Warn, null, Modifier.size(18.dp), if (Ui.c.dark) Color(0xFFB45100) else Color(0xFFFFB45C)); Txt(x.text, Modifier.weight(1f, fill = false), Ui.t.strong, ink); if (x.action != null) Box(Modifier.clip(Tight).tap { Nav.hush(); x.run() }.padding(horizontal = 12.dp, vertical = 10.dp)) { Txt(x.action, style = Ui.t.item, color = if (Ui.c.dark) Color(0xFF12429B) else Color(0xFF8DB4FF)) } } } }
