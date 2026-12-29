// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.joynix28.idfmium.core.tr
import io.github.joynix28.idfmium.ui.kit.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Une étape de la recherche, telle qu'elle se passe vraiment. @param ok null tant qu'elle est en cours. */
class Stage(val id: String, val text: String, val icon: ImageVector, val ok: Boolean? = null)

/** @param by l'IA interrogée en ce moment. @param colors les couleurs des lignes, qui forment les anneaux. */
class WaitState(val question: String, val stages: List<Stage>, val by: String, val colors: List<Color>)

private val Sky = Color(0xFF8AD8FF); private val Blue = Color(0xFF2F7BFF); private val Deep = Color(0xFF040A14); private val Pale = Color(0xFFB9C9DE)

/**
 * L'attente de l'assistant. Tout l'écran : plus de champ de texte, un cœur qui bat, les lignes du réseau
 * qui le rejoignent, et chaque étape dite au moment où elle a lieu.
 *
 * @param time secondes depuis le début, fournies seulement pour dessiner une image fixe.
 */
@Composable
fun WaitView(s: WaitState, pad: PaddingValues, time: Float? = null, onCancel: () -> Unit) {
    val calm = Ui.feel.calm; val t = remember { mutableFloatStateOf(time ?: 0f) }; var middle by remember { mutableStateOf(Offset.Unspecified) }; val beats = remember { ArrayList<Float>() }; val done = s.stages.count { it.ok != null }
    LaunchedEffect(calm) { if (time != null) return@LaunchedEffect; val t0 = withFrameNanos { it }; while (true) withFrameNanos { t.floatValue = (it - t0) / 1e9f } }
    LaunchedEffect(done) { if (done > 0) beats += t.floatValue }
    val now = s.stages.lastOrNull { it.ok == null } ?: s.stages.lastOrNull(); val seconds by remember { derivedStateOf { (t.floatValue * 10).toInt() } }
    var corner by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { corner = it.positionInRoot() }.background(Brush.verticalGradient(listOf(Deep, Color(0xFF071830), Color(0xFF050D1B))))) {
        Canvas(Modifier.fillMaxSize()) { if (middle != Offset.Unspecified) network(if (calm) 1.4f else t.floatValue, middle - corner, 156.dp.toPx(), s.colors) }
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 24.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxWidth().heightIn(min = 92.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Txt(tr("Vous demandez", "You asked"), style = Ui.t.label, color = Sky); Txt(s.question, style = Ui.t.head.copy(lineBreak = LineBreak.Heading), color = Color.White, lines = 4, align = TextAlign.Center) }
            Spacer(Modifier.weight(0.7f))
            Canvas(Modifier.size(300.dp).onGloballyPositioned { middle = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }) { core(if (calm) 1.4f else t.floatValue, s.colors, now?.icon ?: Ic.Spark, if (calm) emptyList() else beats) }
            Spacer(Modifier.height(22.dp))
            Txt(tr("Chargement en cours", "Loading"), style = Ui.t.label.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold), color = Sky)
            AnimatedContent(now?.text.orEmpty(), Modifier.padding(top = 8.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, { (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 2 }) togetherWith (fadeOut(tween(140)) + slideOutVertically(tween(200)) { -it / 2 }) }, label = "étape") { x -> Txt(x, Modifier.fillMaxWidth(), Ui.t.title.copy(lineBreak = LineBreak.Heading), Color.White, 3, TextAlign.Center) }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.heightIn(min = 72.dp), Arrangement.spacedBy(7.dp)) { s.stages.filter { it.ok != null }.takeLast(3).forEach { x -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (x.ok == true) Ic.Ok else Ic.Warn, null, Modifier.size(15.dp), if (x.ok == true) Color(0xFF45D98C) else Color(0xFFFFB45C)); Txt(x.text, style = Ui.t.label, color = Pale, lines = 1) } } }
            Spacer(Modifier.weight(1f))
            Txt(listOf(s.by, "%.1f s".format(java.util.Locale.ROOT, seconds / 10f).replace('.', ',')).filter { it.isNotEmpty() }.joinToString("  ·  "), style = Ui.t.label, color = Pale.copy(alpha = 0.75f), lines = 1)
            Box(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(26.dp)).background(Color(0x24FFFFFF)).tap(onClick = onCancel).padding(horizontal = 30.dp, vertical = 14.dp)) { Txt(tr("Annuler", "Cancel"), style = Ui.t.item, color = Color.White) }
        }
    }
}

private fun at(c: Offset, r: Float, degrees: Float): Offset { val a = degrees * PI.toFloat() / 180; return Offset(c.x + r * cos(a), c.y + r * sin(a)) }
private fun ease(x: Float) = if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2

/** Le cœur : anneaux aux couleurs des lignes, un train qui va de station en station, une onde à chaque étape finie. */
private fun DrawScope.core(t: Float, colors: List<Color>, icon: ImageVector, beats: List<Float>) {
    val c = center; val r = size.minDimension / 2; fun arc(radius: Float, start: Float, sweep: Float, color: Color, w: Float, cap: StrokeCap = StrokeCap.Round) = drawArc(color, start, sweep, false, Offset(c.x - radius, c.y - radius), Size(radius * 2, radius * 2), style = Stroke(w, cap = cap))
    drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = 0.42f), Blue.copy(alpha = 0.12f), Color.Transparent), c, r), r, c)
    // Graduations, balayées par un faisceau.
    val head = t * 80 % 360
    for (i in 0 until 90) { val a = i * 4f; val late = ((head - a + 720) % 360) / 360; val glow = (1 - late).pow(4); val long = if (i % 5 == 0) 9.dp.toPx() else 5.dp.toPx(); drawLine(lerp(Sky.copy(alpha = 0.20f), Color.White, glow), at(c, r - 2.dp.toPx() - long, a), at(c, r - 2.dp.toPx(), a), 1.6.dp.toPx(), StrokeCap.Round) }
    // Les lignes : un segment chacune, une station à chaque bout.
    val n = colors.size.coerceIn(1, 5); val ring = r * 0.835f
    for (i in 0 until n) { val part = 360f / n; val sweep = part * 0.66f + part * 0.12f * sin(t * 1.4f + i * 1.7f); val start = t * 24 + i * part; arc(ring, start, sweep, colors[i], 6.5.dp.toPx()); for (e in listOf(start, start + sweep)) { drawCircle(Color.White, 2.1.dp.toPx(), at(c, ring, e)) } }
    // Un pointillé qui tourne dans l'autre sens.
    for (i in 0 until 48) arc(r * 0.715f, -t * 16 + i * 7.5f, 3.2f, Sky.copy(alpha = 0.34f), 1.4.dp.toPx())
    // Le train : il ralentit, s'arrête, repart.
    val track = r * 0.605f; arc(track, 0f, 360f, Sky.copy(alpha = 0.26f), 2.dp.toPx()); for (i in 0 until 12) drawCircle(Sky.copy(alpha = 0.75f), 2.dp.toPx(), at(c, track, i * 30f))
    val u = t / 0.72f; val nose = -90 + 30 * (floor(u) + ease(((u - floor(u)) * 1.25f).coerceAtMost(1f)))
    for (k in 0 until 12) arc(track, nose - 34 - k * 5, 5.4f, Sky.copy(alpha = 0.30f * (1 - k / 12f)), 4.dp.toPx(), StrokeCap.Butt)
    for (k in 0 until 3) arc(track, nose - 10 - k * 11.5f, 8.2f, if (k == 0) Color.White else Sky, 7.dp.toPx())
    // Une onde part du centre quand une étape se termine.
    for (b in beats) { val p = (t - b) / 1.1f; if (p in 0f..1f) { val q = 1 - (1 - p) * (1 - p); drawCircle(Color.White.copy(alpha = 0.55f * (1 - p)), r * (0.34f + 0.64f * q), c, style = Stroke((3.5f * (1 - p) + 0.5f).dp.toPx())) } }
    // Le cœur.
    val beat = 1 + 0.035f * sin(t * 2.7f); val inner = r * 0.335f * beat
    drawCircle(Brush.radialGradient(listOf(Sky.copy(alpha = 0.55f), Blue.copy(alpha = 0.18f), Color.Transparent), c, inner * 1.75f), inner * 1.75f, c)
    for ((k, a) in listOf(0.55f, 0.36f, 0.20f).withIndex()) { val p = Path(); val waves = 5 + k; for (i in 0..120) { val g = i / 120f * 2 * PI.toFloat(); val w = inner * (1.10f + 0.085f * k) + inner * 0.045f * sin(waves * g + t * (2.2f + k * 0.8f)) * (0.6f + 0.4f * sin(t * 1.7f + k)); val o = Offset(c.x + w * cos(g), c.y + w * sin(g)); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; p.close(); drawPath(p, Sky.copy(alpha = a), style = Stroke(1.5.dp.toPx())) }
    drawCircle(Brush.radialGradient(listOf(Color(0xFF5BA6FF), Color(0xFF1D5FD6), Color(0xFF0B2E7A)), Offset(c.x - inner * 0.25f, c.y - inner * 0.35f), inner * 1.35f), inner, c)
    val g = inner * 0.98f; glyph(icon, c.x - g / 2, c.y - g / 2, g, Color.White)
}

/** Le réseau : des lignes à angles nets, comme sur un plan, qui rejoignent le cœur. */
private fun DrawScope.network(t: Float, c: Offset, r: Float, colors: List<Color>) {
    fun side(left: Boolean, y: Float, angle: Float): List<Offset> { val e = at(c, r, angle); val x = e.x + (if (left) -1 else 1) * abs(e.y - y); return listOf(Offset(if (left) 0f else size.width, y), Offset(x.coerceIn(0f, size.width), y), e) }
    // Trois lignes de chaque côté, assez basses pour laisser la question tranquille.
    val rise = 34.dp.toPx(); fun line(left: Boolean, angle: Float, up: Float) = side(left, at(c, r, angle).y + up, angle)
    val all = listOf(line(true, 214f, -rise), line(false, 334f, -rise), line(true, 180f, 0f), line(false, 8f, rise * 0.5f), line(true, 148f, rise), line(false, 40f, rise * 1.1f))
    for ((i, l) in all.withIndex()) { val color = colors.getOrElse(i % colors.size.coerceAtLeast(1)) { Blue }; val path = Path().apply { moveTo(l[0].x, l[0].y); for (o in l.drop(1)) lineTo(o.x, o.y) }
        drawPath(path, Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.10f)), c, r * 2.1f), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val parts = l.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }; val total = parts.sum(); if (total < 1) continue
        fun spot(d: Float): Offset { var left = d.coerceIn(0f, total); for ((k, p) in parts.withIndex()) { if (left <= p) { val q = if (p == 0f) 0f else left / p; return Offset(l[k].x + (l[k + 1].x - l[k].x) * q, l[k].y + (l[k + 1].y - l[k].y) * q) }; left -= p }; return l.last() }
        val gap = 44.dp.toPx(); var d = gap / 2; while (d < total) { drawCircle(Color.White.copy(alpha = 0.22f), 1.8.dp.toPx(), spot(d)); d += gap }
        // Un train par ligne, à son rythme, qui disparaît en arrivant.
        val trip = 1.9f + i * 0.35f; val p = ((t + i * 0.8f) % trip) / trip; val here = total * ease(p); val fade = if (p < 0.12f) p / 0.12f else if (p > 0.88f) (1 - p) / 0.12f else 1f
        for (k in 0 until 9) { val b = here - k * 3.4.dp.toPx(); if (b > 0) drawCircle(lerp(Color.White, color, k / 5f.coerceAtLeast(1f)).copy(alpha = fade * (1 - k / 9f)), 2.7.dp.toPx(), spot(b)) }
    }
}
