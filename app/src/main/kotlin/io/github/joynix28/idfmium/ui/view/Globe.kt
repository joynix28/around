// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Cover
import io.github.joynix28.idfmium.ui.kit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*

/** D'où l'on regarde la Terre : le point au centre, et le rayon de la Terre à l'écran, en pixels. Le nord reste en haut. */
class Eye(val lat: Double, val lon: Double, val r: Double) { private val a = Math.toRadians(lat); private val b = Math.toRadians(lon)
    /** Vers celui qui regarde, vers la droite de l'écran, vers le haut. */
    val fx = (cos(a) * cos(b)).toFloat(); val fy = (cos(a) * sin(b)).toFloat(); val fz = sin(a).toFloat(); val ex = (-sin(b)).toFloat(); val ey = cos(b).toFloat(); val nx = (-sin(a) * cos(b)).toFloat(); val ny = (-sin(a) * sin(b)).toFloat(); val nz = cos(a).toFloat()
    /** Où se voit ce point, depuis le milieu de l'écran ; null de l'autre côté de la Terre. */
    fun of(p: Pt): Offset? { val v = unit(p); return if (v[0] * fx + v[1] * fy + v[2] * fz <= 0f) null else Offset(((v[0] * ex + v[1] * ey) * r).toFloat(), (-(v[0] * nx + v[1] * ny + v[2] * nz) * r).toFloat()) }
    /** L'endroit de la Terre sous ce point de l'écran ; null à côté, dans le ciel. */
    fun back(o: Offset): Pt? { val x = o.x / r; val y = -o.y / r; val q = x * x + y * y; if (q > 1) return null; val z = sqrt(1 - q)
        return Pt(Math.toDegrees(asin((y * cos(a) + z * sin(a)).coerceIn(-1.0, 1.0))), Math.toDegrees(atan2(x * ey + y * ny + z * fy, x * ex + y * nx + z * fx))) }
    companion object { fun unit(p: Pt): FloatArray { val f = Math.toRadians(p.lat); val l = Math.toRadians(p.lon); return floatArrayOf((cos(f) * cos(l)).toFloat(), (cos(f) * sin(l)).toFloat(), sin(f).toFloat()) } }
}

/** Un pays ou une région, posé sur la sphère. @param served l'application y marche. */
class Land(val code: String, val region: String?, val shape: Outline, val served: Boolean) {
    val rings = shape.rings.map { r -> FloatArray(r.size * 3).also { x -> r.forEachIndexed { i, p -> Eye.unit(p).copyInto(x, i * 3) } } }
    /** Le milieu de ce que l'on montre quand on le choisit, et son rayon en degrés : ses grandes terres, sans les îles du bout du monde. */
    val frame: Pair<Pt, Double> by lazy { val area = shape.rings.map { r -> abs(r.indices.sumOf { i -> val a = r[i]; val b = r[(i + 1) % r.size]; a.lat * b.lon - b.lat * a.lon }) / 2 * cos(Math.toRadians(r[0].lat)) }; val top = area.indices.maxBy { area[it] }
        fun mid(l: List<List<Pt>>): Pt { val v = l.flatten().map(Eye::unit); val x = v.sumOf { it[0].toDouble() }; val y = v.sumOf { it[1].toDouble() }; val z = v.sumOf { it[2].toDouble() }; return Pt(Math.toDegrees(atan2(z, hypot(x, y))), Math.toDegrees(atan2(y, x))) }
        val home = mid(listOf(shape.rings[top])); val l = shape.rings.indices.filter { it == top || area[it] > area[top] * 0.05 && Geo.meters(home, mid(listOf(shape.rings[it]))) < 1_900_000 }.map { shape.rings[it] }
        // Le milieu du cadre, et non celui des points : une côte découpée en a bien plus qu'une frontière droite.
        var c = mid(l); repeat(24) { k -> val far = l.maxOf { r -> r.maxOf { Geo.meters(c, it) } }; val p = l.firstNotNullOf { r -> r.firstOrNull { Geo.meters(c, it) >= far - 1 } }; val s = 0.5 / (k + 2); c = Pt(c.lat + (p.lat - c.lat) * s, c.lon + (p.lon - c.lon) * s) }
        c to l.maxOf { r -> r.maxOf { Geo.meters(c, it) } } / 111_195 }
}

/** La position de la Terre devant soi. @param size son rayon, en demi-largeurs du cadre : 0,88 et elle y tient tout entière. */
@Stable
class Globe(lat: Double, lon: Double, size: Double) {
    var lat by mutableDoubleStateOf(lat); private set; var lon by mutableDoubleStateOf(lon); private set; var size by mutableDoubleStateOf(size); private set
    private var job: Job? = null; val whole get() = size < 1.02
    fun eye(half: Double) = Eye(lat, lon, size * half)
    fun stop() { job?.cancel(); job = null }
    fun turn(dx: Double, dy: Double, half: Double) { val r = size * half; lat = (lat + Math.toDegrees(dy / r)).coerceIn(-84.0, 84.0); lon = wrap(lon - Math.toDegrees(dx / r) / max(cos(Math.toRadians(lat)), 0.3)) }
    /** Grossit autour de ce point de l'écran, compté depuis le milieu : ce que l'on pince reste sous les doigts. */
    fun zoom(k: Double, at: Offset, half: Double) { val s = (size * k).coerceIn(MIN, MAX); val q = s / size; size = s; if (!whole) turn(at.x * (1 - q), at.y * (1 - q), half) }

    /** S'y rend d'un seul mouvement, en prenant de la hauteur si c'est loin. */
    fun fly(scope: CoroutineScope, to: Pt, size: Double, calm: Boolean, time: Int = 0) { stop(); val s = size.coerceIn(MIN, MAX); if (calm) { lat = to.lat; lon = to.lon; this.size = s; return }
        val a = lat; val b = lon; val c = ln(this.size); val e = ln(s); val turn = wrap(to.lon - lon); val far = Geo.meters(Pt(a, b), to) / 111_195; val up = max(0.0, (c + e) / 2 - ln((60 / max(far, 1.0)).coerceIn(0.8, 200.0)))
        job = scope.launch { Animatable(0f).animateTo(1f, tween(if (time > 0) time else (520 + far * 9 + abs(e - c) * 130).toInt().coerceAtMost(1_700), easing = FastOutSlowInEasing)) { val t = value.toDouble(); lat = a + (to.lat - a) * t; lon = wrap(b + turn * t); this@Globe.size = exp(c + (e - c) * t - up * sin(PI * t)).coerceIn(MIN, MAX) } } }
    fun step(scope: CoroutineScope, k: Double, calm: Boolean) = fly(scope, Pt(lat, lon), size * k, calm, 260)

    /** Lâchée, elle continue de tourner et ralentit. */
    fun roll(scope: CoroutineScope, vx: Float, vy: Float, half: Double) { stop(); job = scope.launch { var x = vx.toDouble(); var y = vy.toDouble(); var last = withFrameNanos { it }; while (isActive && hypot(x, y) > 18) { val now = withFrameNanos { it }; val dt = (now - last) / 1e9; last = now; turn(x * dt, y * dt, half); val k = exp(-dt * 3.4); x *= k; y *= k } } }
    companion object { const val WORLD = 0.88; const val MIN = 0.5; const val MAX = 230.0; fun wrap(l: Double) = ((l + 180) % 360 + 360) % 360 - 180
        /** De quoi faire tenir un pays de ce rayon, en degrés. */ fun fit(degrees: Double) = 0.84 / sin(Math.toRadians(degrees.coerceIn(0.35, 74.0))) }
}

/** Tout ce que la mappemonde dessine, préparé une fois, loin de l'écran. */
class Earth(cover: Cover) { val served = cover.cities.mapTo(HashSet()) { it.land } + "FR"
    val lands = (Lands.shapes.map { (k, v) -> Land(k, null, v, k in served) } + Lands.far.map { (k, v) -> Land(k, null, v, k in served) })
    val regions = Lands.regions.map { Land("FR", it.code, it.shape, true) }
    class Dot(val city: Cover.City, val v: FloatArray, val size: Float, val lonely: Boolean)
    val dots = cover.cities.sortedByDescending { it.people }.map { Dot(it, Eye.unit(it.pt), 0.9f + sqrt(it.lines.toFloat()) * 0.28f, it.land !in Lands.shapes) }

    /** Ce que l'on montre d'un pays ou d'une région. */
    fun frame(z: Zone): Pair<Pt, Double>? = when { z.region != null -> regions.firstOrNull { it.region == z.region }?.frame; z.land == "FR" -> Pt(46.5, 2.4) to 5.6; z.land != null -> lands.firstOrNull { it.code == z.land }?.frame; else -> null }
    /** Le pays de cet endroit. Le doigt est large : une petite île se touche d'à côté. @param near ce que couvre un doigt, en mètres. */
    fun at(p: Pt, near: Double): Land? = here(p) ?: listOf(0.5, 1.0).firstNotNullOfOrNull { k -> (0..7).firstNotNullOfOrNull { here(Geo.move(p, it * 45.0, near * k)) } }
    private fun here(p: Pt) = regions.firstOrNull { p in it.shape } ?: lands.firstOrNull { p in it.shape }
}

/** Les couleurs de la Terre : celles de l'icône, de jour comme de nuit. */
private class Paint(dark: Boolean) { val sky = if (dark) listOf(Color(0xFF101B38), Color(0xFF070B16)) else listOf(Color(0xFFEAF2FF), Color(0xFFC6D9FA)); val sea = if (dark) listOf(Color(0xFF3F78D6), Color(0xFF1C479F), Color(0xFF0C2560)) else listOf(Color(0xFFB4E1FF), Color(0xFF5FA8FA), Color(0xFF2E70E4)); val halo = if (dark) Color(0xFF5C93FF) else Color(0xFF6FA6FF)
    val on = if (dark) Color(0xFF4DB17C) else Color(0xFF8CDE9F); val off = if (dark) Color(0xFF47639B) else Color(0xFFD7E6F8); val edge = if (dark) Color(0xFF0E2A5E) else Color.White; val gold = Color(0xFFFFCB45); val navy = Color(0xFF0B2C80); val dot = if (dark) Color(0xFFFFE9A8) else navy; val pale = Color(0xFF7F92C4); val shade = Color(0xFF04103A) }

/** La mappemonde : on la tourne, on la pince, on touche un pays. */
@Composable
fun GlobeMap(g: Globe, earth: Earth?, zone: Zone, here: Pt?, modifier: Modifier = Modifier, onCity: (Cover.City) -> Unit, onPick: (Zone) -> Unit) { val c = Ui.c; val calm = Ui.feel.calm; val scope = rememberCoroutineScope(); val paint = remember(c.dark) { Paint(c.dark) }
    val pick by rememberUpdatedState(onPick); val open by rememberUpdatedState(onCity); val all by rememberUpdatedState(earth); val chosen by rememberUpdatedState(zone)
    val text = rememberTextMeasurer(cacheSize = 96); val say = Ui.t.small.copy(fontWeight = FontWeight.SemiBold, color = if (c.dark) Color.White else Color(0xFF071A4A)); val low = say.copy(color = Color(0xFF071A4A)); val rise = remember { Animatable(if (calm) 1f else 0f) }; LaunchedEffect(earth != null) { if (earth != null) rise.animateTo(1f, tween(1_500, easing = Motion.out)) }
    val off = remember { Path() }; val on = remember { Path() }; val hot = remember { Path() }; val cut = remember { Path() }; val net = remember { Path() }; val pen = remember { Pen() }; val from = remember(here) { Eye.unit(here ?: Pt(48.86, 2.35)) }
    val words = tr("Mappemonde des villes où Around marche", "Globe of the towns where Around works")
    Canvas(modifier.clipToBounds().semantics { contentDescription = words }.pointerInput(g) { val slop = viewConfiguration.touchSlop; var tapped = 0L; var spot = Offset.Zero
        awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false); g.stop(); val half = min(size.width, size.height) / 2.0; val mid = Offset(size.width / 2f, size.height / 2f); val v = VelocityTracker(); v.addPosition(d.uptimeMillis, d.position); var way = Offset.Zero; var moved = false; var many = false; var t = d.uptimeMillis
            while (true) { val e = awaitPointerEvent(); t = e.changes[0].uptimeMillis; val down = e.changes.count { it.pressed }; if (down == 0) break; if (down > 1) many = true; val pan = e.calculatePan(); val k = e.calculateZoom(); way += pan
                if (!moved && (way.getDistance() > slop || many)) moved = true
                if (moved) { if (k != 1f) g.zoom(k.toDouble(), e.calculateCentroid(useCurrent = true) - mid, half); if (pan != Offset.Zero) g.turn(pan.x.toDouble(), pan.y.toDouble(), half); e.changes.forEach { it.consume() } }; if (down == 1) e.changes.firstOrNull { it.pressed }?.let { v.addPosition(it.uptimeMillis, it.position) } }
            if (moved) { if (!many && !calm) { val q = v.calculateVelocity(); if (hypot(q.x, q.y) > 140) g.roll(scope, q.x.coerceIn(-9_000f, 9_000f), q.y.coerceIn(-9_000f, 9_000f), half) } }
            else if (t - d.uptimeMillis < 450) { val at = d.position - mid; val eye = g.eye(half); val again = d.uptimeMillis - tapped < 330 && (d.position - spot).getDistance() < 40.dp.toPx(); tapped = d.uptimeMillis; spot = d.position
                val p = eye.back(at); val x = all
                if (p != null && again) { tapped = 0; val s = min(g.size * 2.4, Globe.MAX); g.fly(scope, Pt(g.lat + (p.lat - g.lat) * 0.6, g.lon + Globe.wrap(p.lon - g.lon) * 0.6), s, calm, 380) }
                else if (p != null && x != null) { val finger = 20.dp.toPx()
                    // De près, un point de ville s'ouvre ; de loin, on touche un pays.
                    val city = if (g.size < 3.2) null else x.dots.mapNotNull { q -> eye.of(q.city.pt)?.let { o -> q to (o - at).getDistance() } }.filter { it.second < finger }.minByOrNull { it.second }?.first
                    if (city != null) open(city.city) else x.at(p, finger / eye.r * 6_371_000)?.let { l -> pick(if (l.region != null && (chosen.land == "FR" || l.region[0] == '0')) Zone("FR", l.region) else Zone(l.code)) } } } } }) {
        val half = min(size.width, size.height) / 2.0; val eye = g.eye(half); val r = eye.r.toFloat(); val mid = center; val full = r > hypot(size.width, size.height) / 2; val s = g.size.toFloat(); val near = ((s - 1.2f) / 2.4f).coerceIn(0f, 1f)
        drawRect(Brush.radialGradient(paint.sky, mid, size.maxDimension * 0.75f)); if (c.dark && !full) stars(g, mid, r)
        if (!full) drawCircle(Brush.radialGradient(0.80f to paint.halo.copy(alpha = if (c.dark) 0.55f else 0.60f), 1f to paint.halo.copy(alpha = 0f), center = mid, radius = r * 1.17f), r * 1.17f, mid)
        val sea = Brush.radialGradient(0f to paint.sea[0], 0.42f to paint.sea[1], 1f to paint.sea[2], center = mid + Offset(-0.38f, -0.44f) * r, radius = r * 1.46f); if (full) drawRect(sea) else drawCircle(sea, r, mid)
        if (near < 1f) { net.rewind(); mesh(net, eye, mid); drawPath(net, Color.White.copy(alpha = 0.20f * (1 - near)), style = Stroke(0.9f.dp.toPx())) }
        if (earth != null) { val box = Rect(0f, 0f, size.width, size.height).inflate(24f); off.rewind(); on.rewind(); hot.rewind(); cut.rewind(); val whole = zone.land == "FR" && zone.region == null
            for (l in earth.lands) pen.add(if (l.code == zone.land && zone.region == null) hot else if (l.served) on else off, l, eye, mid, box)
            val inside = (zone.land == "FR" || s > 4f) && s > 1.5f; if (inside || zone.region != null) for (l in earth.regions) { if (l.region == zone.region) pen.add(hot, l, eye, mid, box); if (inside) pen.add(cut, l, eye, mid, box) }
            val line = Stroke((0.55f + 0.55f * near).dp.toPx(), join = StrokeJoin.Round)
            drawPath(off, paint.off); drawPath(off, paint.edge.copy(alpha = if (c.dark) 0.5f else 0.75f), style = Stroke(0.6f.dp.toPx(), join = StrokeJoin.Round)); drawPath(on, paint.on); drawPath(on, paint.edge.copy(alpha = 0.85f), style = line)
            drawPath(hot, paint.gold); if (inside) drawPath(cut, (if (whole) Color.White else paint.edge).copy(alpha = 0.75f), style = Stroke(0.8f.dp.toPx(), join = StrokeJoin.Round)); drawPath(hot, Color.White, style = Stroke((0.9f + 0.7f * near).dp.toPx(), join = StrokeJoin.Round))
        }
        // L'ombre de la nuit au bord, qui s'efface en s'approchant.
        if (near < 1f) { val dim = Brush.radialGradient(0.58f to paint.shade.copy(alpha = 0f), 1f to paint.shade.copy(alpha = (if (c.dark) 0.62f else 0.34f) * (1 - near)), center = mid + Offset(-0.30f, -0.34f) * r, radius = r * 1.42f); if (full) drawRect(dim) else { drawCircle(dim, r, mid); drawCircle(Color.White.copy(alpha = 0.42f * (1 - near)), r, mid, style = Stroke(1.6f.dp.toPx())) } }
        if (earth != null) { val grow = sqrt(s / 4f).coerceIn(0.46f, 1.9f); val wave = rise.value * 3.3f; val shown = ArrayList<Spot>()
            for (q in earth.dots) { val v = q.v; if (v[0] * eye.fx + v[1] * eye.fy + v[2] * eye.fz <= 0.02f) continue; val o = Offset(mid.x + (v[0] * eye.ex + v[1] * eye.ey) * r, mid.y - (v[0] * eye.nx + v[1] * eye.ny + v[2] * eye.nz) * r); if (o.x < -20 || o.y < -20 || o.x > size.width + 20 || o.y > size.height + 20) continue
                // Les villes s'allument de proche en proche, depuis l'endroit où l'on est.
                val t = if (rise.value >= 1f) 1f else ((wave - acos((v[0] * from[0] + v[1] * from[1] + v[2] * from[2]).coerceIn(-1f, 1f))) / 0.14f).coerceIn(0f, 1f); if (t <= 0f) continue
                val sun = q.city.land == zone.land && (zone.region == null || zone.region == q.city.region); val close = s > 3.2f || q.lonely && s > 1.5f
                shown += Spot(q, o, max(q.size * grow, if (!q.lonely) 0f else if (close) 3.4f else 2f).dp.toPx() * t, sun, close) }
            val me = here?.let(eye::of)?.let { mid + it }; val held = 68.dp.toPx(); val foot = 60.dp.toPx(); val busy = arrayListOf(Rect(size.width - held, 0f, size.width, 176.dp.toPx()), Rect(mid.x - 120.dp.toPx(), size.height - foot, mid.x + 120.dp.toPx(), size.height)); if (me != null) busy += Rect(me.x - 11.dp.toPx(), me.y - 26.dp.toPx(), me.x + 11.dp.toPx(), me.y + 3.dp.toPx())
            // Les noms prennent leur place d'abord ; un point qui tomberait dessous s'efface.
            val tags = if (rise.value < 0.6f) emptyList() else names(shown.filter { it.close && (zone.land == null || it.sun || s > 9f) }, busy) { text.measure(it.dot.city.name, if (it.sun) low else say, maxLines = 1) }
            for (q in shown) { if (tags.any { q !== it.spot && it.box.contains(q.at) }) continue; val live = q.dot.city.live; if (q.close) drawCircle(Color.White, q.r + 1.1f.dp.toPx(), q.at); drawCircle(if (q.sun || q.close) (if (live) paint.navy else paint.pale) else paint.dot.copy(alpha = if (live) 1f else 0.6f), q.r, q.at) }
            if (me != null) pin(me, 1f + near * 0.25f)
            for (t in tags) { val halo = if (t.spot.sun) Color(0xFFFFF3CF) else if (c.dark) Color(0xFF0A1A3C) else Color.White; for (w in listOf(5f, 2f)) drawText(t.text, topLeft = t.box.topLeft, shadow = Shadow(halo, Offset.Zero, w.dp.toPx())) } }
    }
}

/** Remplit un chemin avec ce qui se voit d'un pays. Passé l'horizon, le contour suit le bord de la Terre ; et l'on ne garde que les points qui se distinguent. */
private class Pen { private var b = FloatArray(4_096)
    fun add(to: Path, l: Land, e: Eye, mid: Offset, box: Rect) { val r = e.r.toFloat(); for (v in l.rings) { if (b.size < v.size) b = FloatArray(v.size); var n = 0; var seen = false; var px = 0f; var py = 0f; var x0 = 1e9f; var x1 = -1e9f; var y0 = 1e9f; var y1 = -1e9f; var i = 0
        while (i < v.size) { val x = v[i]; val y = v[i + 1]; val z = v[i + 2]; var u = x * e.ex + y * e.ey; var w = x * e.nx + y * e.ny + z * e.nz; if (x * e.fx + y * e.fy + z * e.fz > 0f) seen = true else { val h = sqrt(u * u + w * w).coerceAtLeast(1e-6f); u /= h; w /= h }
            val sx = mid.x + u * r; val sy = mid.y - w * r; if (n == 0 || abs(sx - px) + abs(sy - py) > 1.7f) { b[n++] = sx; b[n++] = sy; px = sx; py = sy; if (sx < x0) x0 = sx; if (sx > x1) x1 = sx; if (sy < y0) y0 = sy; if (sy > y1) y1 = sy }; i += 3 }
        if (!seen || n < 6 || x1 < box.left || x0 > box.right || y1 < box.top || y0 > box.bottom) continue
        to.moveTo(b[0], b[1]); var k = 2; while (k < n) { to.lineTo(b[k], b[k + 1]); k += 2 }; to.close() } }
}

/** Les méridiens et les parallèles, tous les trente degrés. */
private fun mesh(to: Path, e: Eye, mid: Offset) { val r = e.r.toFloat()
    fun line(p: (Int) -> Pt, n: Int) { var on = false; for (i in 0..n) { val o = e.of(p(i)); if (o == null) on = false else { if (on) to.lineTo(mid.x + o.x, mid.y + o.y) else to.moveTo(mid.x + o.x, mid.y + o.y); on = true } } }
    if (r > 0) { for (m in 0 until 12) line({ Pt(-80.0 + it * 5, m * 30.0) }, 32); for (q in -2..2) line({ Pt(q * 30.0, it * 6.0) }, 60) } }

/** Les étoiles glissent un peu quand la Terre tourne. */
private fun DrawScope.stars(g: Globe, mid: Offset, r: Float) { var s = 7L; fun next(): Float { s = (s * 1_103_515_245 + 12_345) and 0x7fffffff; return (s shr 8 and 0xffff) / 65_536f }
    repeat(70) { val x = ((next() - g.lon.toFloat() / 360f * 0.6f) % 1f + 1f) % 1f * size.width; val y = ((next() + g.lat.toFloat() / 180f * 0.3f) % 1f + 1f) % 1f * size.height; val k = next(); if (hypot(x - mid.x, y - mid.y) > r) drawCircle(Color.White.copy(alpha = 0.25f + k * 0.55f), (0.5f + k * 0.8f).dp.toPx(), Offset(x, y)) } }

/** L'endroit où l'on est : l'épingle de l'icône. */
private fun DrawScope.pin(at: Offset, k: Float) { val h = 21.dp.toPx() * k; val r = h * 0.37f; val o = at - Offset(0f, h - r); val p = Path().apply { moveTo(at.x, at.y); cubicTo(at.x - r * 0.32f, at.y - h * 0.24f, o.x - r, o.y + r * 0.62f, o.x - r, o.y); arcTo(Rect(o, r), 180f, 180f, false); cubicTo(o.x + r, o.y + r * 0.62f, at.x + r * 0.32f, at.y - h * 0.24f, at.x, at.y); close() }
    drawOval(Color(0x40000000), at - Offset(r * 0.6f, r * 0.22f), Size(r * 1.2f, r * 0.44f)); drawPath(p, Color.White, style = Stroke(3.dp.toPx() * k, join = StrokeJoin.Round)); drawPath(p, Color(0xFFEB3B52)); drawCircle(Color.White, r * 0.42f, o) }

/** Une ville à l'écran. @param sun elle est dans le pays choisi. @param close assez près pour porter son nom. */
private class Spot(val dot: Earth.Dot, val at: Offset, val r: Float, val sun: Boolean, val close: Boolean)
private class Tag(val spot: Spot, val text: TextLayoutResult, val box: Rect)

/** Les noms des villes, les plus grandes d'abord ; aucun n'en couvre un autre. */
private fun DrawScope.names(l: List<Spot>, taken: MutableList<Rect>, measure: (Spot) -> TextLayoutResult): List<Tag> { val out = ArrayList<Tag>(); val air = 2.dp.toPx()
    for (q in l) { if (out.size >= 15) break; if (taken.any { it.contains(q.at) }) continue; val t = measure(q); val w = t.size.width.toFloat(); val h = t.size.height.toFloat(); val gap = q.r + 4.dp.toPx(); val o = q.at
        val at = listOf(Offset(o.x + gap, o.y - h / 2), Offset(o.x - gap - w, o.y - h / 2), Offset(o.x - w / 2, o.y + gap - air), Offset(o.x - w / 2, o.y - gap - h + air)).firstOrNull { p -> val b = Rect(p, Size(w, h)).inflate(air); b.left > 4 && b.top > 4 && b.right < size.width - 4 && b.bottom < size.height - 4 && taken.none { it.overlaps(b) } } ?: continue
        val b = Rect(at, Size(w, h)); taken += b; taken += Rect(o, gap); out += Tag(q, t, b) }
    return out }

/** La Terre se prépare hors de l'écran : trente-cinq mille points. */
@Composable
fun rememberEarth(cover: Cover): Earth? { var e by remember(cover) { mutableStateOf<Earth?>(null) }; LaunchedEffect(cover) { e = withContext(Dispatchers.Default) { Earth(cover) } }; return e }
