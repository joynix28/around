// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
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
    val c = Ui.c; val t = Ui.t; val measure = rememberTextMeasurer(); val words = remember(j) { say(j) }
    Canvas(modifier.fillMaxWidth().height(stripHeight(art, t, labels)).clearAndSetSemantics { contentDescription = words }) { strip(j, c, t, measure, art, at, labels) }
}
fun stripHeight(art: Dp, t: Type, labels: Boolean = true): Dp = art + 11.dp + if (labels) (26 * (1 + (t.big - 1) * 0.6f)).dp else 0.dp

/** Le même ruban, à l'écran comme dans un widget. */
fun DrawScope.strip(j: Journey, c: Skin, t: Type, measure: TextMeasurer, art: Dp, at: Float = -1f, labels: Boolean = true) {
    val legs = j.legs.filterIndexed { i, l -> l.ride || l.minutes >= 2 || j.legs.size == 1 || (l.minutes >= 1 && (i == 0 || i == j.legs.lastIndex) && j.legs.size < 6) }; if (legs.isEmpty()) return
    val rides = legs.count { it.ride }; val gap = 5.dp.toPx(); val room = size.width - gap * (legs.size - 1)
    // Les véhicules rapetissent plutôt que de se marcher dessus.
    val walks = legs.size - rides; val slot = if (rides == 0) 0f else (room - walks * 30.dp.toPx()) / rides
    var k = art.toPx() / 40f; val widest = legs.filter { it.ride }.maxOfOrNull { Drawings.of(it.mode).width } ?: 0f; if (rides > 0) k = minOf(k, (slot - 6.dp.toPx()) / widest).coerceAtLeast(15.dp.toPx() / 40f)
    val bits = legs.map { l -> Bit(l, if (l.ride) Drawings.of(l.mode).width * k + 6.dp.toPx() else 26.dp.toPx(), (l.end - l.start).toFloat().coerceAtLeast(60_000f)) }
    val need = bits.sumOf { it.min.toDouble() }.toFloat(); val spare = (room - need).coerceAtLeast(0f); val total = bits.sumOf { it.weight.toDouble() }.toFloat(); val squeeze = if (need > room) room / need else 1f
    val y = art.toPx(); val h = 7.dp.toPx(); var x = 0f; val whole = (j.end - j.start).coerceAtLeast(1); var mark: Offset? = null
    for (b in bits) {
        val w = b.min * squeeze + spare * b.weight / total; val l = b.leg; val mid = x + w / 2
        if (l.ride) {
            val color = l.line!!.color; drawRoundRect(color.color(), Offset(x, y), Size(w, h), CornerRadius(h / 2))
            for (e in listOf(x + h / 2, x + w - h / 2)) drawCircle(Color.White, h * 0.27f, Offset(e, y + h / 2))
            val d = Drawings.of(l.mode); vehicle(d, color, c.dark, mid - d.width * k / 2, y - 39.6f * k, k, if (l.cancelled) 0.35f else 1f)
            if (labels) label(l.line, "${l.minutes} min", x, w, y + h + 7.dp.toPx(), measure, t, c)
        } else {
            val n = (w / 7.dp.toPx()).toInt().coerceIn(2, 40); for (i in 0 until n) drawCircle(c.walk, 1.7.dp.toPx(), Offset(x + w * (i + 0.5f) / n, y + h / 2))
            val s = 21.dp.toPx(); glyph(if (l.mode == Mode.BIKE) Ic.Bike else Ic.WalkFill, mid - s / 2, y - s - 1.dp.toPx(), s, c.ink2)
            if (labels) { val r = measure.measure("${l.minutes}", t.label.copy(color = c.ink)); val u = measure.measure(" min", t.small.copy(color = c.ink3)); val full = r.size.width + u.size.width; val both = full <= w + gap * 1.6f; val left = (mid - (if (both) full else r.size.width) / 2).coerceIn(0f, (size.width - if (both) full else r.size.width).coerceAtLeast(0f)); drawText(r, topLeft = Offset(left, y + h + 8.dp.toPx())); if (both) drawText(u, topLeft = Offset(left + r.size.width, y + h + 8.dp.toPx() + r.firstBaseline - u.firstBaseline)) }
        }
        if (at >= 0f) { val a = (l.start - j.start).toFloat() / whole; val z = (l.end - j.start).toFloat() / whole; if (at >= a && z > a) mark = Offset(x + w * ((at - a) / (z - a)).coerceAtMost(1f), y + h / 2) }
        x += w + gap
    }
    mark?.let { drawCircle(c.card, h * 1.05f, it); drawCircle(c.accent, h * 0.75f, it) }
}

/** La plaque d'une ligne, dessinée. Rend sa largeur. */
fun DrawScope.plate(l: Line, x: Float, y: Float, h: Float, t: Type, m: TextMeasurer, k: Float = 0.60f): Float {
    val round = l.mode == Mode.METRO; val f = when { round && l.name.length > 2 -> 0.40f; round && l.name.length == 2 -> 0.56f; l.mode.heavy && l.name.length > 2 -> 0.44f; l.name.length > 6 -> 0.48f; else -> k }
    val r = m.measure(l.name, t.badge.copy(fontSize = (h * f / density / fontScale).sp, color = l.ink.color()), maxLines = 1); val w = if (round) h else maxOf(r.size.width + h * 0.42f, if (l.mode.heavy) h else h * 1.28f)
    if (round) drawCircle(l.color.color(), h / 2, Offset(x + h / 2, y + h / 2)) else drawRoundRect(l.color.color(), Offset(x, y), Size(w, h), CornerRadius(h * if (l.mode.heavy) 0.26f else 0.22f))
    drawText(r, topLeft = Offset(x + (w - r.size.width) / 2, y + (h - r.size.height) / 2)); return w
}

private fun DrawScope.label(l: Line, minutes: String, x: Float, w: Float, y: Float, m: TextMeasurer, t: Type, c: Skin) {
    val h = 19.dp.toPx() * (1 + (t.big - 1) * 0.6f); val round = l.mode == Mode.METRO; val size = if (round && l.name.length > 2) 8.5f else if (round && l.name.length == 2) 11f else 12.5f
    val r = m.measure(l.name, t.badge.copy(fontSize = (size * (1 + (t.big - 1) * 0.6f)).sp / fontScale, color = l.ink.color()), maxLines = 1); val bw = if (round) h else maxOf(r.size.width + 10.dp.toPx(), if (l.mode.heavy) h else h * 1.3f)
    val u: TextLayoutResult = m.measure(minutes, t.small.copy(color = c.ink2), maxLines = 1); val both = bw + 5.dp.toPx() + u.size.width + 9.dp.toPx() <= w
    val left = x + (w - bw - if (both) 5.dp.toPx() + u.size.width else 0f) / 2
    if (round) drawCircle(l.color.color(), h / 2, Offset(left + h / 2, y + h / 2)) else drawRoundRect(l.color.color(), Offset(left, y), Size(bw, h), CornerRadius(h * if (l.mode.heavy) 0.27f else 0.22f))
    drawText(r, topLeft = Offset(left + (bw - r.size.width) / 2, y + (h - r.size.height) / 2))
    if (both) drawText(u, topLeft = Offset(left + bw + 5.dp.toPx(), y + (h - u.size.height) / 2))
}

/** Le trajet en une phrase, pour qui l'écoute. */
fun say(j: Journey): String = j.legs.filter { it.ride || it.minutes > 0 }.joinToString(", ") { l -> if (l.ride) "${l.line!!.words()} ${l.minutes} min" else (if (l.mode == Mode.BIKE) tr("vélo", "bike") else tr("marche", "walk")) + " ${l.minutes} min" }

/** La rame vue de côté, la bonne voiture en couleur. Le sens de la marche va vers la droite. */
@Composable
fun Cars(b: Board, line: Line, modifier: Modifier = Modifier, /** Sur la plaque bleue du guidage. */ sign: Boolean = false) {
    val c = Ui.c; val hotBody = if (sign) Color(0xFFFFD34D) else line.color.color(); val hotPane = if (sign) Color(0xFF0F3B8C) else line.ink.color().copy(alpha = 0.85f); val coldBody = if (sign) Color.White.copy(alpha = 0.26f) else c.card; val coldPane = if (sign) Color.White.copy(alpha = 0.5f) else c.ink3.copy(alpha = 0.45f); val floor = if (sign) Color.White.copy(alpha = 0.4f) else c.rule; val n = if (b.of in 2..12) b.of else 5; val hot = if (b.of in 2..12) setOf(b.car) else when (b.zone) { Board.Zone.FRONT -> setOf(1, 2); Board.Zone.MIDDLE -> setOf(3); Board.Zone.BACK -> setOf(4, 5) }
    Canvas(modifier.height(22.dp).fillMaxWidth().clearAndSetSemantics { }) {
        val gap = 3.dp.toPx(); val head = 14.dp.toPx(); val w = ((size.width - head) / n - gap).coerceAtMost(44.dp.toPx()); val h = 15.dp.toPx(); val y = 1.dp.toPx(); val r = CornerRadius(4.dp.toPx())
        // La voiture 1 est en tête, donc à droite.
        for (i in 1..n) { val x = (n - i) * (w + gap); val on = i in hot; val body = if (on) hotBody else coldBody
            drawRoundRect(body, Offset(x, y), Size(w, h), r); if (i == 1) drawRoundRect(body, Offset(x + w - 6.dp.toPx(), y + 3.dp.toPx()), Size(11.dp.toPx(), h - 3.dp.toPx()), CornerRadius(7.dp.toPx()))
            val pane = if (on) hotPane else coldPane; val m = (w / 11.dp.toPx()).toInt().coerceIn(1, 4); for (q in 0 until m) drawRoundRect(pane, Offset(x + w * (q + 0.5f) / m - 2.6.dp.toPx(), y + 4.dp.toPx()), Size(5.2.dp.toPx(), 4.6.dp.toPx()), CornerRadius(1.4.dp.toPx())) }
        drawRoundRect(floor, Offset(0f, y + h + 2.5.dp.toPx()), Size(n * (w + gap) + head, 2.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
}
