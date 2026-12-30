// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.joynix28.idfmium.core.Level
import io.github.joynix28.idfmium.core.Line
import io.github.joynix28.idfmium.core.Mode
import io.github.joynix28.idfmium.core.Words
import io.github.joynix28.idfmium.core.quay
import io.github.joynix28.idfmium.core.round
import io.github.joynix28.idfmium.core.tr

val Round = RoundedCornerShape(20.dp)
val Soft = RoundedCornerShape(14.dp)
val Tight = RoundedCornerShape(10.dp)
fun Int.color() = Color(this)

/** Un appui : la surface cède un peu, puis revient. Rien de plus. */
fun Modifier.tap(label: String? = null, enabled: Boolean = true, role: Role = Role.Button, give: Float = 0.985f, onLong: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }; val down by source.collectIsPressedAsState(); val calm = Ui.feel.calm
    val s by animateFloatAsState(if (down && !calm) give else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "appui")
    val base = this.graphicsLayer { scaleX = s; scaleY = s }
    if (onLong != null) base.combinedClickable(source, ripple(), enabled, onClickLabel = label, role = role, onLongClick = onLong, onClick = onClick) else base.clickable(source, ripple(), enabled, label, role, onClick)
}

@Composable
fun Card(modifier: Modifier = Modifier, color: Color = Ui.c.card, shape: Shape = Round, onClick: (() -> Unit)? = null, onLong: (() -> Unit)? = null, label: String? = null, content: @Composable ColumnScope.() -> Unit) =
    Column((if (onClick != null) modifier.tapShape(shape, color, label, onLong, onClick) else modifier.clip(shape).background(color)).border(HAIR, Ui.c.rule, shape).fillMaxWidth(), content = content)

/** Un trait plus fin qu'un point : il détache une surface sans la cerner. */
val HAIR = 0.6.dp

private fun Modifier.tapShape(shape: Shape, color: Color, label: String?, onLong: (() -> Unit)?, onClick: () -> Unit) = composed {
    val source = remember { MutableInteractionSource() }; val down by source.collectIsPressedAsState(); val calm = Ui.feel.calm
    val s by animateFloatAsState(if (down && !calm) 0.985f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "appui")
    graphicsLayer { scaleX = s; scaleY = s }.clip(shape).background(color).combinedClickable(source, ripple(), onClickLabel = label, role = Role.Button, onLongClick = onLong, onClick = onClick)
}

@Composable
fun Txt(text: String, modifier: Modifier = Modifier, style: TextStyle = Ui.t.body, color: Color = Ui.c.ink, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) = Text(if (lines == 1) text else Words.soft(text), modifier, color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
fun Txt(text: androidx.compose.ui.text.AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = Ui.t.body, color: Color = Ui.c.ink, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) = Text(text, modifier, color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

/** Une largeur qui suit la taille du texte : [n] fois celle de ses lettres. Une colonne d'heures de largeur fixe les coupe en deux en grand texte. */
@Composable
fun TextStyle.ems(n: Float): Dp = with(androidx.compose.ui.platform.LocalDensity.current) { (fontSize * n).toDp() }

@Composable
fun Title(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Txt(text, Modifier.weight(1f).semantics { heading() }, Ui.t.head)
    if (action != null) Txt(action, Modifier.clip(Tight).tap(onClick = onAction).padding(horizontal = 8.dp, vertical = 8.dp), Ui.t.label, Ui.c.accent)
}

// --- Boutons

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = Ui.c.accent, ink: Color = Ui.c.onAccent, onClick: () -> Unit) = Row(
    modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }.clip(RoundedCornerShape(16.dp)).background(color).tap(enabled = enabled, onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 12.dp),
    Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) { if (icon != null) Icon(icon, null, Modifier.size(22.dp), ink); Txt(text, style = Ui.t.item, color = ink, align = TextAlign.Center) }

@Composable fun QuietButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) = MainButton(text, modifier, icon, enabled, Ui.c.sunk, Ui.c.ink, onClick)

@Composable
fun IconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = Ui.c.ink, back: Color = Color.Transparent, size: Dp = 48.dp, glyph: Dp = 22.dp, enabled: Boolean = true, onClick: () -> Unit) = Box(modifier.size(size).clip(CircleShape).background(back).tap(label, enabled, give = 0.92f, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(icon, null, Modifier.size(glyph), if (enabled) tint else tint.copy(alpha = 0.35f)) }

@Composable
fun Chip(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, on: Boolean = false, drop: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Ui.c; val back by animateColorAsState(if (on) c.accent else c.card, tween(160), label = "fond"); val ink by animateColorAsState(if (on) c.onAccent else c.ink, tween(160), label = "encre")
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(back).tap(onLong = onLong, onClick = onClick).heightIn(min = 40.dp).padding(start = if (icon != null) 11.dp else 14.dp, end = if (drop) 8.dp else 14.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(17.dp), ink); Txt(text, style = Ui.t.label, color = ink, lines = 1); if (drop) Icon(Ic.Down, null, Modifier.size(14.dp), ink.copy(alpha = 0.7f))
    }
}

/** Un seul choix parmi quelques-uns. */
@Composable
fun <T> Choices(all: List<T>, now: T, name: (T) -> String, modifier: Modifier = Modifier, icon: ((T) -> ImageVector?)? = null, onPick: (T) -> Unit) = Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ui.c.sunk).padding(4.dp), Arrangement.spacedBy(4.dp)) {
    all.forEach { x ->
        val on = x == now; val back by animateColorAsState(if (on) Ui.c.card else Color.Transparent, tween(160), label = "choix")
        Column(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(back).tap(role = Role.RadioButton) { onPick(x) }.heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            icon?.invoke(x)?.let { Icon(it, null, Modifier.size(20.dp), if (on) Ui.c.accent else Ui.c.ink2) }
            Txt(name(x), style = Ui.t.label, color = if (on) Ui.c.ink else Ui.c.ink2, lines = 2, align = TextAlign.Center)
        }
    }
}

@Composable
fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val c = Ui.c; val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium), label = "bascule")
    val back = androidx.compose.ui.graphics.lerp(if (c.dark) c.sunk else Color(0xFFC9D2DE), c.accent, t); val knob = if (on) c.onAccent else if (c.dark) c.ink2 else Color.White
    Canvas(modifier.size(48.dp, 28.dp)) { drawRoundRect(back, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)); val r = size.height / 2 - 3.dp.toPx(); drawCircle(knob, r, Offset(size.height / 2 + (size.width - size.height) * t, size.height / 2)) }
}

/** L'icône d'un réglage sur sa tuile de couleur : on retrouve sa ligne à la couleur, sans lire. */
@Composable
fun Tile(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 34.dp) = Box(modifier.size(size).clip(RoundedCornerShape(size * 0.29f)).background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(color, Color.White, 0.16f), androidx.compose.ui.graphics.lerp(color, Color.Black, 0.08f)))), Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.57f), Color.White) }

/** Une ligne de réglage ou de menu. @param tile l'icône posée sur une tuile de cette couleur. */
@Composable
fun Item(icon: ImageVector?, title: String, modifier: Modifier = Modifier, note: String? = null, value: String? = null, on: Boolean? = null, tint: Color = Ui.c.ink2, arrow: Boolean = on == null, enabled: Boolean = true, tile: Color? = null, onClick: (() -> Unit)? = null) = Row(
    (if (onClick != null) modifier.tap(enabled = enabled, role = if (on != null) Role.Switch else Role.Button, onClick = onClick) else modifier).fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 11.dp).semantics(true) {}, verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null && tile != null) { Tile(icon, tile); Spacer(Modifier.width(14.dp)) } else if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint); Spacer(Modifier.width(16.dp)) }
    Column(Modifier.weight(1f)) { Txt(title, style = Ui.t.strong, color = if (enabled) Ui.c.ink else Ui.c.ink3); if (note != null) Txt(note, style = Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Ui.c.ink3) }
    if (value != null) Txt(value, Modifier.padding(start = 10.dp).widthIn(max = 150.dp), Ui.t.label, Ui.c.ink2, 2, TextAlign.End)
    if (on != null) { Spacer(Modifier.width(12.dp)); Toggle(on) } else if (arrow && onClick != null) Icon(Ic.Next, null, Modifier.padding(start = 8.dp).size(16.dp), Ui.c.ink3)
}

@Composable fun Rule(start: Dp = 54.dp) = Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Ui.c.rule))

// --- Lignes et modes

fun Mode.icon(): ImageVector = when (this) { Mode.METRO -> Ic.Subway; Mode.RER, Mode.TRAIN, Mode.TGV -> Ic.Train; Mode.TRAM -> Ic.Tram; Mode.BUS, Mode.NIGHT, Mode.COACH, Mode.OTHER -> Ic.Bus; Mode.CABLE, Mode.FUNI -> Ic.Cable; Mode.BOAT -> Ic.Boat; Mode.BIKE -> Ic.Bike; Mode.WALK -> Ic.Walk }
fun Level.icon(): ImageVector = when (this) { Level.BLOCKED -> Ic.Stop; Level.DISTURBED -> Ic.Warn; Level.WORKS -> Ic.Works; Level.INFO -> Ic.Info; Level.LIFT -> Ic.Lift }
@Composable fun Level.tint(): Color = when (this) { Level.BLOCKED -> Ui.c.bad; Level.DISTURBED -> Ui.c.late; Level.WORKS -> Ui.c.late; Level.INFO -> Ui.c.accent; Level.LIFT -> Ui.c.ink2 }
@Composable fun Level.back(): Color = when (this) { Level.BLOCKED -> Ui.c.badSoft; Level.DISTURBED, Level.WORKS -> Ui.c.lateSoft; Level.INFO -> Ui.c.soft; Level.LIFT -> Ui.c.sunk }

/** L'indice d'une ligne, avec la forme de son mode : rond pour le métro, carré doux pour les trains, cartouche pour les bus. */
@Composable
fun Badge(l: Line, modifier: Modifier = Modifier, size: Dp = 26.dp) {
    val big = Ui.t.big; val h = size * (1f + (big - 1f) * 0.6f); val round = l.round; val square = l.mode.heavy
    val text = l.name; val k = when { round && text.length > 2 -> 0.40f; round && text.length == 2 -> 0.56f; square && text.length > 2 -> 0.44f; text.length > 6 -> 0.48f; else -> 0.60f }
    val style = Ui.t.badge.copy(fontSize = (h.value * k).sp / androidx.compose.ui.platform.LocalDensity.current.fontScale, lineHeight = TextUnit.Unspecified)
    Box(modifier.then(if (round) Modifier.size(h) else Modifier.height(h).defaultMinSize(minWidth = if (square) h else h * 1.28f)).clip(if (l.mode == Mode.METRO) CircleShape else RoundedCornerShape(if (square) h * 0.26f else h * 0.22f)).background(l.color.color()).semantics(true) { contentDescription = l.words() }, Alignment.Center) {
        Txt(text, Modifier.padding(horizontal = if (round) 0.dp else if (l.mode == Mode.METRO) h * 0.36f else h * 0.20f), style, l.ink.color(), 1)
    }
}

/** Le signe du temps réel : deux ondes. Elles battent doucement ; jamais là quand l'horaire n'est que théorique. */
@Composable
fun Live(modifier: Modifier = Modifier, size: Dp = 13.dp, color: Color = Ui.c.live) {
    val calm = Ui.feel.calm; val t = if (calm) 1f else rememberInfiniteTransition(label = "direct").animateFloat(0f, 1f, infiniteRepeatable(tween(1500), RepeatMode.Restart), label = "onde").value; val words = tr("en direct", "live")
    Canvas(modifier.size(size).semantics { contentDescription = words }) {
        val s = this.size.minDimension; val w = s * 0.15f; val o = Offset(s * 0.12f, s * 0.88f); drawCircle(color, s * 0.12f, o)
        for (i in 1..2) { val r = s * (0.10f + 0.32f * i); val a = if (calm) 1f else (1f - kotlin.math.abs(t * 3f - i)).coerceIn(0.32f, 1f); drawArc(color.copy(alpha = color.alpha * a), -90f, 90f, false, Offset(o.x - r, o.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round)) }
    }
}

/** La voie, comme sur un panneau de quai. */
@Composable
fun Platform(name: String, modifier: Modifier = Modifier, words: Boolean = true, line: Line? = null) = Row(modifier.clip(RoundedCornerShape(7.dp)).border(1.5.dp, Ui.c.ink, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp, vertical = 2.dp).semantics(true) { contentDescription = quay(line, name) }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (words) Txt(if (line?.mode?.heavy != false) tr("Voie", "Plat.") else tr("Quai", "Bay"), style = Ui.t.small); Txt(name, style = Ui.t.strong.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) }

@Composable
fun Tagged(text: String, color: Color = Ui.c.onSoft, back: Color = Ui.c.soft, icon: ImageVector? = null, modifier: Modifier = Modifier) = Row(modifier.clip(RoundedCornerShape(8.dp)).background(back).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (icon != null) Icon(icon, null, Modifier.size(14.dp), color); Txt(text, style = Ui.t.label, color = color, lines = 1) }

/** Un message, au ton qu'il mérite. */
@Composable
fun Notice(level: Level, title: String, text: String? = null, modifier: Modifier = Modifier, lines: Int = 2, onClick: (() -> Unit)? = null) = Row((if (onClick != null) modifier.clip(Soft).background(level.back()).tap(onClick = onClick) else modifier.clip(Soft).background(level.back())).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
    Icon(level.icon(), level.label(), Modifier.padding(top = 1.dp).size(18.dp), level.tint())
    Column(Modifier.weight(1f)) { Txt(title, style = Ui.t.label, lines = lines); if (!text.isNullOrEmpty()) Txt(text, style = Ui.t.small, color = Ui.c.ink2, lines = lines) }
}

/** Rien à montrer, ou une panne : ce qui se passe, et quoi faire. */
@Composable
fun Empty(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Column(modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(Ui.c.sunk), Alignment.Center) { Icon(icon, null, Modifier.size(28.dp), Ui.c.ink2) }
    Spacer(Modifier.height(4.dp)); Txt(title, style = Ui.t.head, align = TextAlign.Center); Txt(text, color = Ui.c.ink2, align = TextAlign.Center)
    if (action != null) { Spacer(Modifier.height(8.dp)); QuietButton(action, onClick = onAction) }
}

/** La place de ce qui arrive. */
@Composable
fun Ghost(height: Dp, modifier: Modifier = Modifier, shape: Shape = Round) { val a = if (Ui.feel.calm) 0.7f else rememberInfiniteTransition(label = "attente").animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "souffle").value; Box(modifier.fillMaxWidth().height(height).graphicsLayer { alpha = a }.clip(shape).background(Ui.c.card)) }

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 18.dp, color: Color = Ui.c.accent) { val a by rememberInfiniteTransition(label = "tour").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "angle"); Canvas(modifier.size(size)) { val w = this.size.minDimension * 0.14f; drawArc(color, a, 270f, false, Offset(w, w), Size(this.size.width - 2 * w, this.size.height - 2 * w), style = Stroke(w, cap = StrokeCap.Round)) } }
