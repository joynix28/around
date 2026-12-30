// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.joynix28.idfmium.core.*

/** Les couleurs d'un panneau : son fond, un ton plus sombre pour ce qui vient ensuite, son encre. */
class Tone(val back: Color, val deep: Color, val ink: Color)

/** Un morceau du trajet, tel que le ruban le dessine. */
private class Bit(val leg: Leg, val min: Float, val weight: Float)

/**
 * Le ruban : le trajet comme un plan de ligne posé à plat. La voie prend la couleur de chaque ligne, sa
 * longueur suit la durée, le véhicule roule dessus ; la marche est en pointillés, avec ses minutes.
 *
 * @param at de 0 à 1, où l'on en est ; négatif : pas en route.
 */
@Composable
fun Strip(j: Journey, modifier: Modifier = Modifier, art: Dp = 30.dp, at: Float = -1f, labels: Boolean = true) {
    val c = Ui.c; val t = Ui.t; val measure = rememberTextMeasurer(); val words = remember(j) { say(j) }; val calm = Ui.feel.calm
    // La première fois, le trajet se dessine de gauche à droite et les véhicules entrent en gare. Ensuite, le repère avance sans saut.
    val draw = remember(j.key) { androidx.compose.animation.core.Animatable(if (calm) 1f else 0f) }; androidx.compose.runtime.LaunchedEffect(j.key) { draw.animateTo(1f, androidx.compose.animation.core.tween(760, 60, Motion.out)) }
    val here = if (calm || at < 0f) at else androidx.compose.animation.core.animateFloatAsState(at, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing), label = "repère").value
    Canvas(modifier.fillMaxWidth().height(stripHeight(art, t, labels)).clearAndSetSemantics { contentDescription = words }) { strip(j, c, t, measure, art, here, labels, draw.value) }
}
fun stripHeight(art: Dp, t: Type, labels: Boolean = true): Dp = art + 11.dp + if (labels) (26 * (1 + (t.big - 1) * 0.6f)).dp else 0.dp

/** Le même ruban, à l'écran comme dans un widget. @param draw de 0 à 1, ce qui en est déjà dessiné. */
fun DrawScope.strip(j: Journey, c: Skin, t: Type, measure: TextMeasurer, art: Dp, at: Float = -1f, labels: Boolean = true, draw: Float = 1f) {
    val legs = j.legs.filterIndexed { i, l -> l.ride || l.minutes >= 2 || j.legs.size == 1 || (l.minutes >= 1 && (i == 0 || i == j.legs.lastIndex) && j.legs.size < 6) }; if (legs.isEmpty()) return
    val rides = legs.count { it.ride }; val walks = legs.size - rides; val widest = legs.filter { it.ride }.maxOfOrNull { Drawings.of(it.mode).width } ?: 0f
    // Le nom d'une ligne tient sous son véhicule. Quand il y en a beaucoup, tout se resserre : les marches d'abord, puis les véhicules, plutôt que de se marcher dessus.
    val names = if (!labels) emptyMap() else legs.filter { it.ride }.associateWith { name(it.line!!, measure, t).second + 3.dp.toPx() }
    val tight = legs.sumOf { l -> (if (l.ride) maxOf(widest * 15.dp.toPx() / 40f + 6.dp.toPx(), names[l] ?: 0f) else 26.dp.toPx()).toDouble() } + 5.dp.toPx() * (legs.size - 1) > size.width
    val gap = (if (tight) 3 else 5).dp.toPx(); val step = (if (tight) 15 else 26).dp.toPx(); val room = size.width - gap * (legs.size - 1); val slot = if (rides == 0) 0f else (room - walks * step - 4.dp.toPx() * walks) / rides
    var k = art.toPx() / 40f; if (rides > 0) k = minOf(k, (slot - 6.dp.toPx()) / widest).coerceAtLeast((if (tight) 11 else 15).dp.toPx() / 40f)
    val bits = legs.map { l -> Bit(l, if (l.ride) maxOf(Drawings.of(l.mode).width * k + 6.dp.toPx(), names[l] ?: 0f) else step, (l.end - l.start).toFloat().coerceAtLeast(60_000f)) }
    val need = bits.sumOf { it.min.toDouble() }.toFloat(); val spare = (room - need).coerceAtLeast(0f); val total = bits.sumOf { it.weight.toDouble() }.toFloat(); val squeeze = if (need > room) room / need else 1f
    val y = art.toPx(); val h = 7.dp.toPx(); var x = 0f; val whole = (j.end - j.start).coerceAtLeast(1); var mark: Offset? = null
    val seen = (size.width + 40.dp.toPx()) * draw; val late = (1 - draw) * 30.dp.toPx()
    // Les noms des lignes se placent d'abord ; les minutes de marche prennent ce qui reste entre eux.
    val wide = bits.map { it.min * squeeze + spare * it.weight / total }; val signs = HashMap<Int, Sign>(); if (labels) { var p = 0f; for ((i, b) in bits.withIndex()) { if (b.leg.ride) signs[i] = sign(b.leg.line!!, "${b.leg.minutes} min", p, wide[i], measure, t, c); p += wide[i] + gap } }
    for ((i, b) in bits.withIndex()) {
        if (x > seen) break
        val w = wide[i]; val l = b.leg; val mid = x + w / 2
        if (l.ride) {
            val color = c.line(l.line!!.color); val part = minOf(w, seen - x); val shown = (part / w).coerceIn(0f, 1f); drawRoundRect(color.color(), Offset(x, y), Size(part.coerceAtLeast(h), h), CornerRadius(h / 2))
            for (e in listOf(x + h / 2, x + part.coerceAtLeast(h) - h / 2)) drawCircle(Color.White, h * 0.27f, Offset(e, y + h / 2))
            val d = Drawings.of(l.mode); vehicle(d, color, c.dark, mid - d.width * k / 2 - late, y - 39.6f * k, k, (if (l.cancelled) 0.35f else 1f) * shown)
            signs[i]?.let { label(l.line, it, y + h + 7.dp.toPx(), t) }
        } else {
            val n = (w / 7.dp.toPx()).toInt().coerceIn(2, 40); for (i in 0 until n) drawCircle(c.walk, 1.7.dp.toPx(), Offset(x + w * (i + 0.5f) / n, y + h / 2))
            val s = (if (tight) 16 else 21).dp.toPx(); glyph(if (l.mode == Mode.BIKE) Ic.Bike else Ic.WalkFill, mid - s / 2, y - s - 1.dp.toPx(), s, c.ink2)
            if (labels) { val r = measure.measure("${l.minutes}", t.label.copy(color = c.ink)); val u = measure.measure(" min", t.small.copy(color = c.ink3)); val full = r.size.width + u.size.width; val from = signs[i - 1]?.let { it.left + it.width + 4.dp.toPx() } ?: 0f; val to = signs[i + 1]?.let { it.left - 4.dp.toPx() } ?: size.width; val both = !tight && full <= to - from; val mine = if (both) full else r.size.width; val left = (mid - mine / 2).coerceIn(from, (to - mine).coerceAtLeast(from)); drawText(r, topLeft = Offset(left, y + h + 8.dp.toPx())); if (both) drawText(u, topLeft = Offset(left + r.size.width, y + h + 8.dp.toPx() + r.firstBaseline - u.firstBaseline)) }
        }
        if (at >= 0f) { val a = (l.start - j.start).toFloat() / whole; val z = (l.end - j.start).toFloat() / whole; if (at >= a && z > a) mark = Offset(x + w * ((at - a) / (z - a)).coerceAtMost(1f), y + h / 2) }
        x += w + gap
    }
    mark?.let { drawCircle(c.card, h * 1.05f, it); drawCircle(c.accent, h * 0.75f, it) }
}

/** La plaque d'une ligne, dessinée. Rend sa largeur. */
fun DrawScope.plate(l: Line, x: Float, y: Float, h: Float, t: Type, m: TextMeasurer, k: Float = 0.60f): Float {
    val round = l.round; val f = when { round && l.name.length > 2 -> 0.40f; round && l.name.length == 2 -> 0.56f; l.mode.heavy && l.name.length > 2 -> 0.44f; l.name.length > 6 -> 0.48f; else -> k }
    val r = m.measure(l.name, t.badge.copy(fontSize = (h * f / density / fontScale).sp, color = l.ink.color()), maxLines = 1); val w = if (round) h else maxOf(r.size.width + h * if (l.mode == Mode.METRO) 0.7f else 0.42f, if (l.mode.heavy) h else h * 1.28f)
    if (round) drawCircle(l.color.color(), h / 2, Offset(x + h / 2, y + h / 2)) else drawRoundRect(l.color.color(), Offset(x, y), Size(w, h), CornerRadius(h * if (l.mode == Mode.METRO) 0.5f else if (l.mode.heavy) 0.26f else 0.22f))
    drawText(r, topLeft = Offset(x + (w - r.size.width) / 2, y + (h - r.size.height) / 2)); return w
}

/** Le nom d'une ligne et la largeur de sa plaque. @param most au-delà, il rapetisse un peu, puis il est coupé. */
private fun DrawScope.name(l: Line, m: TextMeasurer, t: Type, most: Float = Float.MAX_VALUE): Pair<TextLayoutResult, Float> { val h = 19.dp.toPx() * (1 + (t.big - 1) * 0.6f); val round = l.round; val size = if (round && l.name.length > 2) 8.5f else if (round && l.name.length == 2) 11f else 12.5f; val side = (if (l.mode == Mode.METRO) 14 else 10).dp.toPx()
    fun style(k: Float) = t.badge.copy(fontSize = (size * k * (1 + (t.big - 1) * 0.6f)).sp / fontScale, color = l.ink.color())
    val r = m.measure(l.name, style(1f), maxLines = 1); val k = ((most - side) / r.size.width).coerceIn(0.74f, 1f)
    val s = if (round || k == 1f) r else m.measure(l.name, style(k), androidx.compose.ui.text.style.TextOverflow.Ellipsis, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (most - side).toInt().coerceAtLeast(1)))
    return s to if (round) h else maxOf(s.size.width + side, if (l.mode.heavy) h else h * 1.3f) }

/** Ce qui s'écrit sous un véhicule : la plaque de sa ligne et, s'il reste de la place, sa durée. */
private class Sign(val name: TextLayoutResult, val plate: Float, val time: TextLayoutResult?, val left: Float, val width: Float)
private fun DrawScope.sign(l: Line, minutes: String, x: Float, w: Float, m: TextMeasurer, t: Type, c: Skin): Sign { val (r, bw) = name(l, m, t, w + 3.dp.toPx())
    val u = m.measure(minutes, t.small.copy(color = c.ink2), maxLines = 1); val both = bw + 5.dp.toPx() + u.size.width + 9.dp.toPx() <= w; val all = bw + if (both) 5.dp.toPx() + u.size.width else 0f
    return Sign(r, bw, u.takeIf { both }, x + (w - all) / 2, all) }
private fun DrawScope.label(l: Line, s: Sign, y: Float, t: Type) { val h = 19.dp.toPx() * (1 + (t.big - 1) * 0.6f)
    if (l.round) drawCircle(l.color.color(), h / 2, Offset(s.left + h / 2, y + h / 2)) else drawRoundRect(l.color.color(), Offset(s.left, y), Size(s.plate, h), CornerRadius(h * if (l.mode == Mode.METRO) 0.5f else if (l.mode.heavy) 0.27f else 0.22f))
    drawText(s.name, topLeft = Offset(s.left + (s.plate - s.name.size.width) / 2, y + (h - s.name.size.height) / 2))
    s.time?.let { drawText(it, topLeft = Offset(s.left + s.plate + 5.dp.toPx(), y + (h - it.size.height) / 2)) }
}

/** Le trajet en une phrase, pour qui l'écoute. */
fun say(j: Journey): String = j.legs.filter { it.ride || it.minutes > 0 }.joinToString(", ") { l -> if (l.ride) "${l.line!!.words()} ${l.minutes} min" else (if (l.mode == Mode.BIKE) tr("vélo", "bike") else tr("marche", "walk")) + " ${l.minutes} min" }

/** Les voitures d'une rame de [n] où monter. La voiture 1 est en tête. */
private fun hot(b: Board, n: Int): Set<Int> { if (b.of == n && b.car in 1..n) return setOf(b.car); val t = (n + 2) / 3; return when (b.zone) { Board.Zone.FRONT -> (1..t).toSet(); Board.Zone.BACK -> (n - t + 1..n).toSet(); Board.Zone.MIDDLE -> (t + 1..n - t).toSet().ifEmpty { setOf((n + 1) / 2) } } }

/**
 * La rame vue de côté, elle roule vers la droite. Les voitures où monter sont en couleur, une porte au-dessus :
 * la réponse se lit d'un coup d'œil, sans rien toucher.
 *
 * @param b null : personne ne sait où monter ici. Chaque tiers de la rame porte alors sa porte, et [onPick] retient celle que l'on touche.
 * @param sign sur le panneau du guidage, avec ses couleurs.
 */
@Composable
fun Cars(b: Board?, line: Line, modifier: Modifier = Modifier, sign: Tone? = null, onPick: ((Board.Zone) -> Unit)? = null) {
    val c = Ui.c; val color = c.line(line.color).color(); val hotBody = sign?.ink ?: color; val hotPane = sign?.back ?: line.ink.color().copy(alpha = 0.88f)
    val coldBody = sign?.ink?.copy(alpha = 0.27f) ?: c.ink3.copy(alpha = 0.26f); val coldPane = sign?.back?.copy(alpha = 0.7f) ?: c.card.copy(alpha = 0.85f); val floor = (sign?.ink ?: c.ink3).copy(alpha = 0.45f); val ink = sign?.ink ?: c.ink; val pale = sign?.ink?.copy(alpha = 0.74f) ?: c.ink3
    val calm = Ui.feel.calm; val n = if (b != null && b.of in 3..10) b.of else 6; val on = b?.let { hot(it, n) }.orEmpty()
    // La rame entre en gare, puis la porte appelle doucement.
    val enter = remember { androidx.compose.animation.core.Animatable(if (calm) 1f else 0f) }; androidx.compose.runtime.LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.tween(620, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val beat = if (calm) null else androidx.compose.animation.core.rememberInfiniteTransition(label = "porte").animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(820, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "appel")
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Box {
            Canvas(Modifier.height(48.dp).fillMaxWidth().clearAndSetSemantics { if (b != null) contentDescription = tr("Montez ", "Board ") + b.words() }) {
                val gap = 3.dp.toPx(); val nose = 13.dp.toPx(); val w = (size.width - nose) / n - gap; val h = 20.dp.toPx(); val y = 23.dp.toPx(); val r = CornerRadius(4.5.dp.toPx()); val slide = -size.width * 0.22f * (1 - enter.value); val door = 19.dp.toPx(); val up = 3.2.dp.toPx() * (beat?.value ?: 0f)
                for (i in 1..n) { val x = (n - i) * (w + gap) + slide; val lit = i in on; val body = (if (lit) hotBody else coldBody).let { it.copy(alpha = it.alpha * enter.value) }; val pane = (if (lit) hotPane else coldPane).let { it.copy(alpha = it.alpha * enter.value) }
                    if (i == 1) { val p = androidx.compose.ui.graphics.Path().apply { moveTo(x + w - 6.dp.toPx(), y); quadraticTo(x + w + nose * 0.75f, y + 1.dp.toPx(), x + w + nose, y + h * 0.78f); quadraticTo(x + w + nose, y + h, x + w + nose - 4.dp.toPx(), y + h); lineTo(x + w - 6.dp.toPx(), y + h); close() }; drawPath(p, body) }
                    drawRoundRect(body, Offset(x, y), Size(w, h), r)
                    // Une porte au milieu, des vitres de part et d'autre.
                    val dw = 7.dp.toPx(); drawRoundRect(pane, Offset(x + w / 2 - dw / 2, y + 4.dp.toPx()), Size(dw, h - 4.dp.toPx()), CornerRadius(1.6.dp.toPx())); drawRect(body, Offset(x + w / 2 - 0.5.dp.toPx(), y + 4.dp.toPx()), Size(1.dp.toPx(), h))
                    val side = (w - dw) / 2 - 7.dp.toPx(); if (side > 3.dp.toPx()) for (q in listOf(x + 3.5.dp.toPx(), x + w / 2 + dw / 2 + 3.5.dp.toPx())) drawRoundRect(pane, Offset(q, y + 5.dp.toPx()), Size(side, 6.5.dp.toPx()), CornerRadius(1.6.dp.toPx())) }
                drawRoundRect(floor, Offset(0f, y + h + 2.6.dp.toPx()), Size(size.width, 2.dp.toPx()), CornerRadius(2.dp.toPx()))
                val spots = if (b != null) listOf(on.map { (n - it) * (w + gap) + w / 2 }.average().toFloat() to 1f) else listOf(1f / 6, 0.5f, 5f / 6).map { (size.width - nose) * it to 0.75f }
                spots.forEach { (x, a) -> val top = if (b != null) 0.5.dp.toPx() + 3.2.dp.toPx() - up else 2.dp.toPx(); val tint = if (sign != null) sign.ink else if (b == null) c.accent else if (Tint.contrast(line.color, if (c.dark) 0xFF141B26.toInt() else -1) < 2.4) c.ink else color; glyph(if (b != null) Ic.Door else Ic.Door, x - door / 2 + slide, top, door, tint.copy(alpha = a * enter.value)) }
            }
            if (onPick != null) androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().height(48.dp)) { for ((z, t) in listOf(Board.Zone.BACK to tr("La sortie était à l'arrière", "The exit was at the back"), Board.Zone.MIDDLE to tr("La sortie était au milieu", "The exit was in the middle"), Board.Zone.FRONT to tr("La sortie était à l'avant", "The exit was at the front"))) androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxHeight().tap(t) { onPick(z) }) }
        }
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) { for ((z, t) in listOf(Board.Zone.BACK to tr("Arrière", "Rear"), Board.Zone.MIDDLE to tr("Milieu", "Middle"), Board.Zone.FRONT to tr("Avant", "Front"))) { val me = b?.zone == z; Txt(t, Modifier.weight(1f).then(if (onPick != null) Modifier.tap { onPick(z) } else Modifier), if (me) Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else Ui.t.small, if (me) ink else pale, 1, align = androidx.compose.ui.text.style.TextAlign.Center) } }
    }
}

/** La même réponse, en tout petit : six voitures, les bonnes en couleur. */
@Composable
fun MiniCars(b: Board, line: Line, modifier: Modifier = Modifier) { val c = Ui.c; val cold = c.ink3.copy(alpha = 0.32f); val color = c.line(line.color).color()
    Canvas(modifier.width(54.dp).height(11.dp).clearAndSetSemantics { }) { val n = 6; val on = hot(b.copy(car = 0, of = 0), n); val gap = 1.6.dp.toPx(); val w = (size.width - 3.dp.toPx()) / n - gap
        for (i in 1..n) { val x = (n - i) * (w + gap); val k = if (i in on) color else cold; drawRoundRect(k, Offset(x, 0f), Size(w + if (i == 1) 3.dp.toPx() else 0f, size.height), CornerRadius(2.4.dp.toPx())); if (i in on) drawRoundRect(line.ink.color().copy(alpha = 0.85f), Offset(x + w / 2 - 1.3.dp.toPx(), 2.6.dp.toPx()), Size(2.6.dp.toPx(), size.height - 2.6.dp.toPx()), CornerRadius(0.8.dp.toPx())) } } }
