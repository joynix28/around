// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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

/** Ce que l'on regarde : un pays, ou une région de France. */
data class Zone(val land: String?, val region: String? = null) { companion object { val ALL = Zone(null) } }

class CoverState(val cover: Cover, val zone: Zone, val here: Pt?, val globe: Globe)
interface CoverActions { fun back(); fun zone(z: Zone); fun city(c: Cover.City); fun network(n: Cover.Network) }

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
    // Choisi dans la liste, un pays ramène à la mappemonde : on la voit s'y rendre.
    val list = rememberLazyListState(); LaunchedEffect(z) { if (list.firstVisibleItemIndex > 0) list.animateScrollToItem(0) }
    LazyColumn(Modifier.veiled(pad), list, contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 28.dp)) {
        item("haut") { TopRow(a::back)
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(4.dp)) { Txt(tr("Où ça marche", "Where it works"), style = Ui.t.hero)
                Txt(tr("${all.networks.count { it.served }} réseaux en France, ${all.cities.size} villes vérifiées dans ${lands.size} pays. Sans clé, sans compte.", "${all.networks.count { it.served }} networks in France, ${all.cities.size} towns checked in ${lands.size} countries. No key, no account."), style = Ui.t.body, color = c.ink2) } }
        item("carte") { World(s, a) }
        // Le pays choisi vient en tête : on le retrouve sans faire défiler.
        if (z.land == null) item("air") { Spacer(Modifier.height(12.dp)) } else item("pays") { key(z.land) { Sliding(PaddingValues(horizontal = 16.dp, vertical = 10.dp)) { for (l in listOfNotNull(z.land.takeIf { it in lands }) + lands.filter { it != z.land }) Land(l, z.land == l) { a.zone(if (z.land == l) Zone.ALL else Zone(l)) } } } }
        if (z.land == "FR") item("regions") { val l = remember { Lands.regions.sortedBy { Words.plain(it.name) } }; Picks(l, l.firstOrNull { it.code == z.region }, { it.name }, PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp)) { r -> a.zone(Zone("FR", if (z.region == r.code) null else r.code)) } }
        val title = title(z)
        if (title != null) item("titre") { Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Txt(title, style = Ui.t.title); val said = if (whole) all.networks else nets; val live = said.count { it.live == 2 }
            if (cities.isNotEmpty()) Txt(listOfNotNull(if (said.isNotEmpty() && z.land == "FR") count(said.count { it.served }, "réseau", "network", "réseaux") else null, count(cities.size, "ville vérifiée", "town checked", "villes vérifiées", "towns checked"), if (live > 0) tr("$live en temps réel", "$live with live times") else null).joinToString(" · "), style = Ui.t.label, color = c.ink3) } }
        // La France entière : région par région, puis ce qui la traverse.
        if (whole) item("toutes") { Card(Modifier.padding(horizontal = 12.dp)) { Lands.regions.sortedBy { Words.plain(it.name) }.forEachIndexed { i, r -> if (i > 0) Rule(16.dp); val n = all.networks.filter { r.code in it.regions }; val v = all.cities.count { it.region == r.code }
            Row(Modifier.fillMaxWidth().tap(give = 1f) { a.zone(Zone("FR", r.code)) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(r.name, style = Ui.t.item); Txt(count(n.count { it.served }, "réseau", "network", "réseaux") + " · " + count(v, "ville vérifiée", "town checked", "villes vérifiées", "towns checked"), style = Ui.t.small, color = c.ink3) }
                n.count { it.live == 2 }.takeIf { it > 0 }?.let { Live(size = 11.dp); Txt("$it", style = Ui.t.label, color = c.live) }; Icon(Ic.Next, null, Modifier.size(15.dp), c.ink3) } } } }
        for (k in ORDER) { val l = nets.filter { it.kind == k }; if (l.isEmpty()) continue
            item("g$k") { Txt(kind(k), Modifier.padding(start = 20.dp, top = 14.dp, bottom = 8.dp), Ui.t.item) }
            item("n$k") { Card(Modifier.padding(horizontal = 12.dp)) { l.take(60).forEachIndexed { i, n -> if (i > 0) Rule(16.dp); NetRow(n) { a.network(n) } } } } }
        if (z.land != null && !whole && cities.isEmpty()) item("rien") { Card(Modifier.padding(horizontal = 12.dp)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) { Txt(tr("Rien de vérifié ici pour l'instant", "Nothing checked here yet"), style = Ui.t.item); Txt(tr("La recherche et la carte y marchent, mais l'application n'y a vu passer aucun véhicule. Elle ne vous promet donc rien.", "Search and the map work there, but the app has seen no vehicle running. So it promises you nothing."), style = Ui.t.body, color = c.ink2) } } }
        else if (z.land != null && !whole) { item("v") { Txt(tr("Villes", "Towns"), Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp), Ui.t.item) }
            item("villes") { Card(Modifier.padding(horizontal = 12.dp)) { cities.take(80).forEachIndexed { i, x -> if (i > 0) Rule(16.dp); CityRow(x) { a.city(x) } } } } }
        else if (z == Zone.ALL) item("terre") { Card(Modifier.padding(horizontal = 12.dp)) { lands.forEachIndexed { i, l -> if (i > 0) Rule(16.dp); val v = all.cities.filter { it.land == l }
            Entry({ a.zone(Zone(l)) }) { Flag(l, height = 20.dp); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(Lands.name(l), style = Ui.t.item, lines = 1); Txt(v.take(3).joinToString(", ") { it.name }, style = Ui.t.small, color = c.ink3, lines = 1) }; Txt(count(v.size, "ville", "town"), style = Ui.t.label, color = c.ink2); if (v.any { it.live }) Live(size = 10.dp); Icon(Ic.Next, null, Modifier.size(15.dp), c.ink3) } } } }
        else item("suite") { Txt(tr("Touchez une région : ses villes, ses réseaux, et jusqu'à quand leurs horaires sont publiés.", "Tap a region: its towns, its networks, and until when their times are published."), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Ui.t.body, c.ink2) }
        item("source") { Txt(tr("Point d'accès national aux données de transport, Transitous, GeoNames, IGN. Vérifié chaque semaine : une ville où plus rien ne passe disparaît d'ici.", "French national access point for transport data, Transitous, GeoNames, IGN. Checked every week: a town where nothing runs any more disappears from here."), Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Ui.t.small, c.ink3) }
    }
}

@Composable
private fun Land(l: String, on: Boolean, onClick: () -> Unit) { val shape = RoundedCornerShape(14.dp); Row(Modifier.clip(shape).background(if (on) Ui.c.accent else Ui.c.card).border(HAIR, if (on) Ui.c.accent else Ui.c.rule, shape).tap(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 13.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Flag(l, height = 15.dp); Txt(Lands.name(l), style = Ui.t.label, color = if (on) Ui.c.onAccent else Ui.c.ink, lines = 1) } }

/** La mappemonde dans son cadre, avec de quoi s'approcher, s'éloigner et revoir la Terre entière. */
@Composable
private fun World(s: CoverState, a: CoverActions) { val c = Ui.c; val shape = RoundedCornerShape(28.dp); val scope = rememberCoroutineScope(); val calm = Ui.feel.calm; val g = s.globe; val earth = rememberEarth(s.cover); val z = s.zone
    fun home() = g.fly(scope, Pt(((s.here?.lat ?: 46.5) * 0.62).coerceIn(-35.0, 35.0), s.here?.lon ?: 6.0), Globe.WORLD, calm)
    // Choisir un pays y mène, d'où que vienne le choix : la carte, la liste ou le bouton retour.
    LaunchedEffect(z, earth) { if (earth != null) earth.frame(z)?.let { (p, wide) -> g.fly(scope, p, Globe.fit(wide), calm) } ?: home() }
    Box(Modifier.padding(horizontal = 12.dp).padding(top = 14.dp).fillMaxWidth().height(412.dp).clip(shape).border(HAIR, c.rule, shape)) {
        GlobeMap(g, earth, z, s.here, Modifier.fillMaxSize(), a::city, a::zone)
        Column(Modifier.align(Alignment.TopEnd).padding(10.dp), Arrangement.spacedBy(8.dp)) {
            Knob(Ic.Plus, tr("Zoomer", "Zoom in")) { g.step(scope, 2.0, calm) }; Knob(Ic.Minus, tr("Dézoomer", "Zoom out")) { g.step(scope, 0.5, calm) }
            Knob(Ic.Globe, tr("Voir la Terre entière", "See the whole Earth")) { if (z == Zone.ALL) home() else a.zone(Zone.ALL) } }
        Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(16.dp)).background(c.card.copy(alpha = 0.92f)).heightIn(min = 38.dp).padding(horizontal = 14.dp, vertical = 7.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            if (z.land == null) Txt(tr("Tournez la Terre, touchez un pays", "Turn the Earth, touch a country"), style = Ui.t.label, color = c.ink2)
            else { val n = s.cover.cities.count { it.land == z.land && (z.region == null || it.region == z.region) }; Flag(z.land, height = 14.dp); Txt(title(z).orEmpty(), Modifier.weight(1f, false), Ui.t.label, lines = 1); Txt(if (n > 0) count(n, "ville", "town") else tr("pas encore", "not yet"), style = Ui.t.label, color = c.ink3, lines = 1) } }
    } }
@Composable private fun Knob(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) = IconButton(icon, label, tint = Ui.c.ink, back = Ui.c.card.copy(alpha = 0.92f), size = 44.dp, glyph = 20.dp, onClick = onClick)
private fun title(z: Zone): String? = z.region?.let { r -> Lands.regions.firstOrNull { it.code == r }?.name } ?: z.land?.let(Lands::name)

/** Les pictogrammes de ce qui y roule. */
@Composable
private fun Kinds(modes: String) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { modes.mapNotNull { when (it) { 'M' -> Mode.METRO; 'T' -> Mode.TRAM; 'R' -> Mode.TRAIN; 'B' -> Mode.BUS; 'F' -> Mode.BOAT; 'G' -> Mode.CABLE; 'C' -> Mode.COACH; else -> null } }.distinctBy { it.icon() }.sortedBy { it.ordinal }.take(4).forEach { Icon(it.icon(), it.label(), Modifier.size(15.dp), Ui.c.ink3) } }

/** Un réseau ou une ville, dans la liste. */
@Composable
private fun Entry(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically, content)

@Composable
private fun NetRow(n: Cover.Network, onClick: () -> Unit) = Entry(onClick) { val c = Ui.c
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(n.name, style = Ui.t.item, lines = 2); Txt(listOfNotNull(n.area.takeIf { it.isNotEmpty() && Words.alike(it, n.name) < 0.7 }, if (n.lines > 0) count(n.lines, "ligne", "line") else null, if (n.stops > 0) count(n.stops, "arrêt", "stop") else null).joinToString(" · "), style = Ui.t.small, color = c.ink3, lines = 2)
        if (!n.served) Txt(tr("Publié, mais pas encore servi par Transitous", "Published, but not served by Transitous yet"), style = Ui.t.small, color = c.late) else n.until?.takeIf { it < java.time.LocalDate.now().plusDays(21) }?.let { Txt(tr("Horaires publiés jusqu'au ", "Times published until ") + it.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Lang.locale)), style = Ui.t.small, color = c.late) } }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) { Kinds(n.modes); if (n.live == 2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Live(size = 10.dp); Txt(tr("en direct", "live"), style = Ui.t.small.copy(fontWeight = FontWeight.Medium), color = c.live) } } }

@Composable
private fun CityRow(x: Cover.City, onClick: () -> Unit) = Entry(onClick) { val c = Ui.c
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(x.name, style = Ui.t.item, lines = 1); Txt(x.networks.joinToString(" · "), style = Ui.t.small, color = c.ink3, lines = 2) }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) { Kinds(x.modes); if (x.live) Live(size = 10.dp) }; Icon(Ic.Next, null, Modifier.size(15.dp), c.ink3) }
