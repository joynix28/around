// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Cover
import io.github.joynix28.idfmium.ui.kit.*
import kotlinx.coroutines.launch
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Une projection qui garde les surfaces : la France et l'Europe y ont leur vraie taille. L'unité est le rayon de la Terre, le nord en haut. */
class Flat(lat: Double, lon: Double) { private val a = Math.toRadians(lat); private val b = Math.toRadians(lon)
    fun of(p: Pt): Offset { val f = Math.toRadians(p.lat); val l = Math.toRadians(p.lon) - b; val k = sqrt(2 / (1 + sin(a) * sin(f) + cos(a) * cos(f) * cos(l))); return Offset((k * cos(f) * sin(l)).toFloat(), (-k * (cos(a) * sin(f) - sin(a) * cos(f) * cos(l))).toFloat()) }
    fun back(o: Offset): Pt { val x = o.x.toDouble(); val y = -o.y.toDouble(); val r = hypot(x, y); if (r < 1e-9) return Pt(Math.toDegrees(a), Math.toDegrees(b)); val c = 2 * asin((r / 2).coerceAtMost(1.0)); return Pt(Math.toDegrees(asin(cos(c) * sin(a) + y * sin(c) * cos(a) / r)), Math.toDegrees(b + atan2(x * sin(c), r * cos(a) * cos(c) - y * sin(a) * sin(c)))) }
}

/** Ce que l'on regarde : un pays, ou une région de France. */
data class Zone(val land: String?, val region: String? = null) { companion object { val ALL = Zone(null) } }

class CoverState(val cover: Cover, val zone: Zone, val here: Pt?)
interface CoverActions { fun back(); fun zone(z: Zone); fun city(c: Cover.City); fun network(n: Cover.Network) }

private class Ink2(val code: String, val region: Boolean, val path: Path, val shape: Outline)

/** La carte : les pays, les régions, et un point par ville où l'on a vu passer des véhicules. */
@Composable
fun CoverMap(s: CoverState, modifier: Modifier = Modifier, height: Dp = 330.dp, onPick: (Zone) -> Unit) { val c = Ui.c; val flat = remember { Flat(48.5, 7.0) }; val scope = rememberCoroutineScope(); val calm = Ui.feel.calm
    fun ink(code: String, region: Boolean, sh: Outline) = Ink2(code, region, Path().apply { sh.rings.forEach { r -> r.forEachIndexed { i, p -> val o = flat.of(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() } }, sh)
    val lands = remember { Lands.shapes.map { (k, v) -> ink(k, false, v) } }; val regions = remember { Lands.regions.filter { it.code.length == 2 && it.code[0] != '0' }.map { ink(it.code, true, it.shape) } }
    val served = remember(s.cover) { s.cover.cities.mapTo(HashSet()) { it.land } }; val dots = remember(s.cover) { s.cover.cities.filter { it.pt.lat in 27.0..71.5 && it.pt.lon in -25.0..40.0 }.map { Triple(flat.of(it.pt), it, 0.9f + sqrt(it.lines.toFloat()) * 0.28f) } }
    // Le cadre : centre et largeur. Choisir une région y mène d'un seul mouvement.
    val goal = remember(s.zone) { val sh = s.zone.region?.let { r -> regions.firstOrNull { it.code == r }?.shape } ?: s.zone.land?.let { l -> if (l == "FR") null else Lands.shapes[l] }
        if (s.zone.land == null) Triple(flat.of(Pt(49.5, 8.5)), 0.52f, 0) else if (s.zone.land == "FR" && s.zone.region == null) Triple(flat.of(Pt(46.55, 2.3)), 0.186f, 0) else if (sh == null) Triple(flat.of(Pt(49.5, 8.5)), 0.52f, 0)
        else { val r = sh.rings.first().map(flat::of); val w = r.maxOf { it.x } - r.minOf { it.x }; val h = r.maxOf { it.y } - r.minOf { it.y }; Triple(Offset((r.maxOf { it.x } + r.minOf { it.x }) / 2, (r.maxOf { it.y } + r.minOf { it.y }) / 2), maxOf(w, h * 1.12f, 0.012f) * 1.22f, 0) } }
    val cx = remember { Animatable(goal.first.x) }; val cy = remember { Animatable(goal.first.y) }; val wide = remember { Animatable(goal.second) }; val rise = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(goal) { val m = if (calm) tween<Float>(0) else spring(0.92f, 130f, 0.00001f); launch { cx.animateTo(goal.first.x, m) }; launch { cy.animateTo(goal.first.y, m) }; launch { wide.animateTo(goal.second, m) } }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(1_300, easing = Motion.out)) }
    val me = remember(s.here) { s.here?.let(flat::of) }; val words = tr("Carte des villes où Idfmium marche", "Map of the towns where Idfmium works")
    Canvas(modifier.fillMaxWidth().height(height).clipToBounds().semantics { contentDescription = words }.pointerInput(goal) { detectTapGestures { p -> val k = size.width / wide.value; val q = flat.back(Offset(cx.value + (p.x - size.width / 2) / k, cy.value + (p.y - size.height / 2) / k))
        val r = regions.firstOrNull { q in it.shape }; val l = lands.firstOrNull { q in it.shape }; onPick(if (r != null && (s.zone.land == "FR" || s.zone.region != null)) Zone("FR", if (s.zone.region == r.code) null else r.code) else if (l == null || l.code !in served) Zone.ALL else if (s.zone.land == l.code) Zone.ALL else Zone(l.code)) } }) {
        val k = size.width / wide.value; val line = 1f / k; val from = me ?: flat.of(Pt(48.86, 2.35))
        withTransform({ translate(size.width / 2 - cx.value * k, size.height / 2 - cy.value * k); scale(k, k, Offset.Zero) }) {
            for (l in lands) { val on = s.zone.land == l.code && s.zone.region == null; if (l.code != "FR" || !on) drawPath(l.path, if (l.code !in served) c.rule.copy(alpha = 0.6f) else if (on) c.accent else if (c.dark) c.accent.copy(alpha = 0.22f) else c.soft); drawPath(l.path, c.card, style = Stroke(1.3f * line * density, join = StrokeJoin.Round)) }
            if (s.zone.land == "FR" || s.zone.land == null) for (r in regions) { if (s.zone.land == "FR" && (s.zone.region == null || s.zone.region == r.code)) drawPath(r.path, c.accent); if (s.zone.land == "FR") drawPath(r.path, if (s.zone.land == "FR" && s.zone.region != null) c.card else c.onAccent.copy(alpha = 0.55f), style = Stroke(0.9f * line * density, join = StrokeJoin.Round)) }
            // Les villes s'allument de proche en proche, depuis l'endroit où l'on est.
            val far = rise.value * 0.75f; val grow = (0.27f / wide.value).coerceIn(1f, 2.3f)
            for ((o, x, size0) in dots) { val d = (o - from).getDistance(); val t = ((far - d) / 0.06f).coerceIn(0f, 1f); if (t <= 0f) continue; val hot = x.land == s.zone.land && (s.zone.region == null || x.region == s.zone.region)
                val ink = if (hot) c.onAccent else if (x.live) c.live else c.ink3; drawCircle(ink, size0 * density * line * t * (if (hot) grow else 1f), o) }
            if (me != null) { drawCircle(c.accent, 7f * density * line, me); drawCircle(androidx.compose.ui.graphics.Color.White, 7f * density * line, me, style = Stroke(2.2f * density * line)) }
        }
    }
}

private fun kind(k: Char) = when (k) { 'U' -> tr("En ville", "In town"); 'I' -> tr("Entre les villes", "Between towns"); 'T' -> tr("Trains", "Trains"); 'B' -> tr("Bateaux", "Boats"); 'C' -> tr("Câble et funiculaires", "Cable cars and funiculars"); 'S' -> tr("Navettes de saison", "Seasonal shuttles"); 'K' -> tr("Cars scolaires", "School buses"); 'D' -> tr("À la demande", "On demand"); 'N' -> tr("Aéroports", "Airports"); else -> tr("Toute la France", "All over France") }
private const val ORDER = "UITBCDNSKE"
/** Les pays où l'on va d'ici le plus souvent, d'abord. */
private val NEAR = listOf("FR", "BE", "CH", "LU", "IT", "ES", "PT", "DE", "MC", "AD", "NL", "GB")

/** Toute la couverture : la carte, puis ce qu'il y a dans la région ou le pays choisi. */
@Composable
fun CoverView(s: CoverState, a: CoverActions, pad: PaddingValues = PaddingValues()) { val c = Ui.c; val z = s.zone; val all = s.cover
    val lands = remember(all) { all.cities.groupingBy { it.land }.eachCount().entries.sortedWith(compareBy({ NEAR.indexOf(it.key).let { i -> if (i < 0) 99 else i } }, { -it.value })).map { it.key } }
    val cities = remember(all, z) { all.cities.filter { (z.land == null || it.land == z.land) && (z.region == null || it.region == z.region) } }
    val nets = remember(all, z) { if (z.land == "FR") all.networks.filter { z.region == null && it.regions.isEmpty() || z.region != null && z.region in it.regions } else emptyList() }; val whole = z.land == "FR" && z.region == null
    LazyColumn(Modifier.fillMaxSize().background(c.bg), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 28.dp)) {
        item("haut") { Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Back, tr("Retour", "Back"), onClick = a::back) }
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(4.dp)) { Txt(tr("Où ça marche", "Where it works"), style = Ui.t.hero)
                Txt(tr("${all.networks.count { it.served }} réseaux en France, ${all.cities.size} villes vérifiées dans ${lands.size} pays. Sans clé, sans compte.", "${all.networks.count { it.served }} networks in France, ${all.cities.size} towns checked in ${lands.size} countries. No key, no account."), style = Ui.t.body, color = c.ink2) } }
        item("carte") { CoverMap(s, Modifier.padding(horizontal = 12.dp).padding(top = 12.dp).clip(RoundedCornerShape(26.dp)).background(c.sunk.copy(alpha = if (c.dark) 0.45f else 0.7f)).border(HAIR, c.rule, RoundedCornerShape(26.dp)), 372.dp, a::zone) }
        item("pays") { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) { for (l in lands) Land(l, z.land == l) { a.zone(if (z.land == l) Zone.ALL else Zone(l)) } } }
        if (z.land == "FR") item("regions") { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) { for (r in Lands.regions.sortedBy { Words.plain(it.name) }) Chip(r.name, on = z.region == r.code) { a.zone(Zone("FR", if (z.region == r.code) null else r.code)) } } }
        val title = z.region?.let { r -> Lands.regions.firstOrNull { it.code == r }?.name } ?: z.land?.let(Lands::name)
        if (title != null) item("titre") { Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Txt(title, style = Ui.t.title); val said = if (whole) all.networks else nets; val live = said.count { it.live == 2 }
            Txt(listOfNotNull(if (said.isNotEmpty() && z.land == "FR") count(said.count { it.served }, "réseau", "network", "réseaux") else null, count(cities.size, "ville vérifiée", "town checked", "villes vérifiées", "towns checked"), if (live > 0) tr("$live en temps réel", "$live with live times") else null).joinToString(" · "), style = Ui.t.label, color = c.ink3) } }
        // La France entière : région par région, puis ce qui la traverse.
        if (whole) item("toutes") { Card(Modifier.padding(horizontal = 12.dp)) { Lands.regions.sortedBy { Words.plain(it.name) }.forEachIndexed { i, r -> if (i > 0) Rule(16.dp); val n = all.networks.filter { r.code in it.regions }; val v = all.cities.count { it.region == r.code }
            Row(Modifier.fillMaxWidth().tap(give = 1f) { a.zone(Zone("FR", r.code)) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(r.name, style = Ui.t.item); Txt(count(n.count { it.served }, "réseau", "network", "réseaux") + " · " + count(v, "ville vérifiée", "town checked", "villes vérifiées", "towns checked"), style = Ui.t.small, color = c.ink3) }
                n.count { it.live == 2 }.takeIf { it > 0 }?.let { Live(size = 11.dp); Txt("$it", style = Ui.t.label, color = c.live) }; Icon(Ic.Next, null, Modifier.size(15.dp), c.ink3) } } } }
        for (k in ORDER) { val l = nets.filter { it.kind == k }; if (l.isEmpty()) continue
            item("g$k") { Txt(kind(k), Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp), Ui.t.item) }
            item("n$k") { Card(Modifier.padding(horizontal = 12.dp)) { l.take(60).forEachIndexed { i, n -> if (i > 0) Rule(16.dp); NetRow(n) { a.network(n) } } } } }
        if (z.land != null && !whole) { item("v") { Txt(tr("Villes", "Towns"), Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp), Ui.t.item) }
            item("villes") { Card(Modifier.padding(horizontal = 12.dp)) { cities.take(80).forEachIndexed { i, x -> if (i > 0) Rule(16.dp); CityRow(x) { a.city(x) } } } } }
        else item("suite") { Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) { Txt(tr("Touchez un pays ou une région : ses villes, ses réseaux, et jusqu'à quand leurs horaires sont publiés.", "Tap a country or a region: its towns, its networks, and until when their times are published."), style = Ui.t.body, color = c.ink2) } }
        item("source") { Txt(tr("Point d'accès national aux données de transport, Transitous, GeoNames, IGN. Vérifié chaque semaine : une ville où plus rien ne passe disparaît d'ici.", "French national access point for transport data, Transitous, GeoNames, IGN. Checked every week: a town where nothing runs any more disappears from here."), Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Ui.t.small, c.ink3) }
    }
}

@Composable
private fun Land(l: String, on: Boolean, onClick: () -> Unit) { val shape = RoundedCornerShape(14.dp); Row(Modifier.clip(shape).background(if (on) Ui.c.accent else Ui.c.card).border(HAIR, if (on) Ui.c.accent else Ui.c.rule, shape).tap(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 13.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Flag(l, height = 15.dp); Txt(Lands.name(l), style = Ui.t.label, color = if (on) Ui.c.onAccent else Ui.c.ink, lines = 1) } }

/** Les pictogrammes de ce qui y roule. */
@Composable
private fun Kinds(modes: String) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { modes.mapNotNull { when (it) { 'M' -> Mode.METRO; 'T' -> Mode.TRAM; 'R' -> Mode.TRAIN; 'B' -> Mode.BUS; 'F' -> Mode.BOAT; 'G' -> Mode.CABLE; 'C' -> Mode.COACH; else -> null } }.distinctBy { it.icon() }.sortedBy { it.ordinal }.take(4).forEach { Icon(it.icon(), it.label(), Modifier.size(15.dp), Ui.c.ink3) } }

@Composable
private fun NetRow(n: Cover.Network, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val c = Ui.c
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(n.name, style = Ui.t.item, lines = 2); Txt(listOfNotNull(n.area.takeIf { it.isNotEmpty() && Words.alike(it, n.name) < 0.7 }, if (n.lines > 0) count(n.lines, "ligne", "line") else null, if (n.stops > 0) count(n.stops, "arrêt", "stop") else null).joinToString(" · "), style = Ui.t.small, color = c.ink3, lines = 2)
        if (!n.served) Txt(tr("Publié, mais pas encore servi par Transitous", "Published, but not served by Transitous yet"), style = Ui.t.small, color = c.late) else n.until?.takeIf { it < java.time.LocalDate.now().plusDays(21) }?.let { Txt(tr("Horaires publiés jusqu'au ", "Times published until ") + it.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Lang.locale)), style = Ui.t.small, color = c.late) } }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) { Kinds(n.modes); if (n.live == 2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Live(size = 10.dp); Txt(tr("en direct", "live"), style = Ui.t.small.copy(fontWeight = FontWeight.Medium), color = c.live) } } }

@Composable
private fun CityRow(x: Cover.City, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val c = Ui.c
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(x.name, style = Ui.t.item, lines = 1); Txt(x.networks.joinToString(" · "), style = Ui.t.small, color = c.ink3, lines = 2) }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) { Kinds(x.modes); if (x.live) Live(size = 10.dp) }; Icon(Ic.Next, null, Modifier.size(15.dp), c.ink3) }
