// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import kotlinx.coroutines.flow.first

// Ce que partagent les pages : leur haut, leurs listes, leurs rangées qui défilent, et ce qu'elles montrent en attendant.

/** La première rangée d'une page : revenir à gauche, ce qu'on peut y faire à droite. @param title en petit, quand la suite ne dit pas déjà où l'on est. */
@Composable
fun TopRow(onBack: () -> Unit, title: String? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(Ic.Back, tr("Retour", "Back"), onClick = onBack); if (title == null) Spacer(Modifier.weight(1f)) else Txt(title, Modifier.weight(1f).padding(start = 4.dp), Ui.t.item, Ui.c.ink3); actions() }

/** Le haut d'une page, d'une seule pièce jusque sous l'heure du téléphone. */
@Composable
fun PageTop(pad: PaddingValues, onBack: () -> Unit, title: String? = null, bottom: Dp = 0.dp, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding(), bottom = bottom)) { CompositionLocalProvider(LocalPaper provides true) { TopRow(onBack, title, actions); content() } }

/** Ce qui défile s'efface sous l'heure du téléphone, qui reste lisible. */
@Composable
fun Modifier.veiled(pad: PaddingValues): Modifier { val bg = Ui.c.bg; return fillMaxSize().background(bg).drawWithContent { drawContent(); val h = pad.calculateTopPadding().toPx() * 1.2f; if (h > 0) drawRect(Brush.verticalGradient(0f to bg, 0.72f to bg.copy(alpha = 0.94f), 1f to bg.copy(alpha = 0f), endY = h), size = Size(size.width, h)) } }

/** Une page qui défile, entre l'heure du téléphone et ses onglets. */
@Composable
fun PageList(pad: PaddingValues, content: LazyListScope.() -> Unit) = LazyColumn(Modifier.veiled(pad), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = pad.calculateTopPadding() + 12.dp, bottom = pad.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Ce qui défile sous le haut d'une page. */
@Composable
fun UnderList(pad: PaddingValues, state: LazyListState = rememberLazyListState(), space: Dp = 10.dp, content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(space), content = content)

/** Ce que contient une feuille qui monte du bas. @param keyboard on y écrit : elle passe au-dessus du clavier. @param foot ses boutons : ils restent en bas, même quand le reste défile. */
@Composable
fun SheetColumn(space: Dp = 14.dp, bottom: Dp = 20.dp, keyboard: Boolean = false, foot: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().then(if (keyboard) Modifier.imePadding() else Modifier)) { val roll = rememberScrollState()
    Column(Modifier.weight(1f, false).fading(Ui.c.card, roll.canScrollBackward, foot != null && roll.canScrollForward).verticalScroll(roll).padding(horizontal = 20.dp).padding(bottom = if (foot == null) bottom else 16.dp), Arrangement.spacedBy(space), content = content)
    if (foot != null) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = bottom), Arrangement.spacedBy(10.dp), content = foot) }

/** Ce qui défile s'efface aux bords au lieu d'y être coupé net. @param color celle de la surface. */
fun Modifier.fading(color: Color, top: Boolean, bottom: Boolean, height: Dp = 18.dp): Modifier = if (!top && !bottom) this else drawWithContent { drawContent(); val h = height.toPx()
    if (top) drawRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), endY = h), size = Size(size.width, h)); if (bottom) drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color), startY = size.height - h, endY = size.height), Offset(0f, size.height - h), Size(size.width, h)) }

/** Un choix parmi plusieurs, sur une rangée qui montre toujours celui qui est pris. */
@Composable
fun <T> Picks(all: List<T>, now: T?, name: (T) -> String, pad: PaddingValues, modifier: Modifier = Modifier, icon: (T) -> ImageVector? = { null }, onPick: (T) -> Unit) { val at = all.indexOf(now); val s = rememberLazyListState(); val calm = Ui.feel.calm; val lead = with(LocalDensity.current) { 44.dp.roundToPx() }
    // Elle ne bouge que si ce qui est pris ne se voit pas : on garde sous les yeux ce qui le précède.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(at) { snapshotFlow { s.layoutInfo.totalItemsCount }.first { it > 0 }; val v = s.layoutInfo; val i = v.visibleItemsInfo.firstOrNull { it.index == at }; if (at >= 0 && (i == null || i.offset < v.viewportStartOffset || i.offset + i.size > v.viewportEndOffset)) if (calm || !shown) s.scrollToItem(at, if (at > 0) -lead else 0) else s.animateScrollToItem(at, if (at > 0) -lead else 0); shown = true }
    LazyRow(modifier.fillMaxWidth(), s, pad, horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(all.size) { i -> val x = all[i]; Chip(name(x), icon = icon(x), on = i == at) { onPick(x) } } } }

/** Une rangée qui défile du doigt quand elle dépasse. @param start où elle s'ouvre, pour montrer d'emblée ce qui est choisi. */
@Composable
fun Sliding(pad: PaddingValues, modifier: Modifier = Modifier, space: Dp = 8.dp, align: Alignment.Vertical = Alignment.Top, start: Dp = 0.dp, content: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState(with(LocalDensity.current) { start.coerceAtLeast(0.dp).roundToPx() })).padding(pad), Arrangement.spacedBy(space), align, content)

/** Une heure, et sous elle celle qui était prévue, barrée. Un départ supprimé se barre lui-même. @param late d'une minute ou plus, sinon en avance. */
@Composable
fun Hour(hm: String, was: String?, late: Boolean, modifier: Modifier = Modifier, style: TextStyle = Ui.t.item, small: TextStyle = Ui.t.small, off: Boolean = false, ink: Color = Ui.c.ink, pale: Color = Ui.c.ink3, lateInk: Color = Ui.c.late, badInk: Color = Ui.c.bad, align: Alignment.Horizontal = Alignment.Start) = Column(modifier, horizontalAlignment = align) {
    Txt(hm, style = if (off) style.copy(textDecoration = TextDecoration.LineThrough) else style, color = if (off) badInk else if (was == null) ink else if (late) lateInk else Ui.c.live)
    if (was != null) Txt(was, Modifier.clearAndSetSemantics { contentDescription = tr("au lieu de ", "instead of ") + was }, small.copy(textDecoration = TextDecoration.LineThrough), pale) }

/** Garder, ou ne plus garder. */
@Composable
fun StarButton(on: Boolean, add: String, remove: String, onClick: () -> Unit) = IconButton(if (on) Ic.StarFill else Ic.Star, if (on) remove else add, tint = if (on) Color(0xFFE8A100) else Ui.c.ink, onClick = onClick)

/** Une ligne et ce qu'on en dit : sa plaque, un titre, une précision. */
@Composable
fun LineTitle(l: Line, title: String, note: String, modifier: Modifier = Modifier, size: Dp = 44.dp, style: TextStyle = Ui.t.head, lines: Int = Int.MAX_VALUE, noteLines: Int = 2, end: @Composable RowScope.() -> Unit = {}) = Row(modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Badge(l, size = size); Column(Modifier.weight(1f)) { Txt(title, style = style, lines = lines); if (note.isNotEmpty()) Txt(note, style = Ui.t.label, color = Ui.c.ink3, lines = noteLines) }; end() }

/** Ce qui touche une ligne ou plusieurs, d'un trait : leurs plaques, de quoi il s'agit, et à quel point. */
@Composable
fun AlertRow(l: List<Line>, a: Alert, modifier: Modifier = Modifier, glyph: Dp = 17.dp, onClick: () -> Unit) = Row(modifier.fillMaxWidth().clip(Soft).background(a.level.back()).tap(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    FlowRow(Modifier.widthIn(max = 92.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { l.forEach { Badge(it, size = 24.dp) } }; Txt(a.title, Modifier.weight(1f), Ui.t.label, lines = 2); Icon(a.level.icon(), a.level.label(), Modifier.size(glyph), a.level.tint()) }

/** Ce qui manque, pourquoi, et de quoi réessayer. */
@Composable
fun Failed(icon: ImageVector, title: String, why: String, onRetry: () -> Unit) = Empty(icon, title, why, action = tr("Réessayer", "Try again"), onAction = onRetry)

/** Tant que rien n'est là : la raison quand on la connaît, sinon la place de ce qui vient. */
fun LazyListScope.pending(why: String?, icon: ImageVector, title: String, ghosts: Int, height: Dp, onRetry: () -> Unit) { if (why != null) item { Failed(icon, title, why, onRetry) } else items(ghosts) { Ghost(height) } }
