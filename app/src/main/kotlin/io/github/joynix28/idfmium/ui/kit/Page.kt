// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*

// Ce que partagent les pages : leur haut, leurs listes, leurs rangées qui défilent, et ce qu'elles montrent en attendant.

/** La première rangée d'une page : revenir à gauche, ce qu'on peut y faire à droite. @param title en petit, quand la suite ne dit pas déjà où l'on est. */
@Composable
fun TopRow(onBack: () -> Unit, title: String? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(Ic.Back, tr("Retour", "Back"), onClick = onBack); if (title == null) Spacer(Modifier.weight(1f)) else Txt(title, Modifier.weight(1f).padding(start = 4.dp), Ui.t.item, Ui.c.ink3); actions() }

/** Le haut d'une page, d'une seule pièce jusque sous l'heure du téléphone. */
@Composable
fun PageTop(pad: PaddingValues, onBack: () -> Unit, title: String? = null, bottom: Dp = 0.dp, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding(), bottom = bottom)) { TopRow(onBack, title, actions); content() }

/** Une page qui défile, entre l'heure du téléphone et ses onglets. */
@Composable
fun PageList(pad: PaddingValues, content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize().background(Ui.c.bg), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = pad.calculateTopPadding() + 12.dp, bottom = pad.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** Ce qui défile sous le haut d'une page. */
@Composable
fun UnderList(pad: PaddingValues, state: LazyListState = rememberLazyListState(), space: Dp = 10.dp, content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(space), content = content)

/** Ce que contient une feuille qui monte du bas. @param keyboard on y écrit : elle passe au-dessus du clavier. */
@Composable
fun SheetColumn(space: Dp = 14.dp, bottom: Dp = 20.dp, keyboard: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().then(if (keyboard) Modifier.imePadding() else Modifier).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = bottom), Arrangement.spacedBy(space), content = content)

/** Une rangée qui défile du doigt quand elle dépasse. */
@Composable
fun Sliding(pad: PaddingValues, modifier: Modifier = Modifier, space: Dp = 8.dp, align: Alignment.Vertical = Alignment.Top, content: @Composable RowScope.() -> Unit) = Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(pad), Arrangement.spacedBy(space), align, content)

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
