// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Où l'application marche : la carte, les régions, les réseaux, les villes. */
class CoverPage : Page(), CoverActions { override val full get() = true
    private var zone by mutableStateOf(Zone("FR"))
    @Composable
    override fun Show(pad: PaddingValues) = CoverView(CoverState(Graph.cover, zone, Graph.where.fresh(86_400_000)?.pt), this, pad)
    override fun step(): Boolean = when { zone.region != null -> { zone = Zone("FR"); true }; else -> false }
    override fun back() { Nav.back() }
    override fun zone(z: Zone) { zone = z }
    override fun city(c: Cover.City) = Nav.open(HerePage(Place(c.name, c.region.takeIf { it.isNotEmpty() }?.let { r -> Lands.regions.firstOrNull { it.code == r }?.name } ?: Lands.name(c.land), c.pt.lat, c.pt.lon, Kind.POI, land = c.land.takeIf { it != "FR" }), 2_000))
    override fun network(n: Cover.Network) = Nav.open(HerePage(Place(n.name, n.area, n.pt.lat, n.pt.lon, Kind.POI), if (n.kind == 'U') 3_000 else 5_000))
}

/** Un endroit et tout ce qui y passe : ses lignes, réseau par réseau, et ce qui part maintenant. */
class HerePage(private val p: Place, private val meters: Int = 900) : Page() {
    private var lines by mutableStateOf<List<Line>?>(null); private var spots by mutableStateOf<List<Repo.Spot>?>(null); private var error by mutableStateOf<String?>(null); private var turn by mutableIntStateOf(0)
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(5_000); val c = Ui.c
        Seen(turn) { launch { if (lines == null) attempt { Open.lines(p.pt, meters) }.onSuccess { l -> lines = l.filter { it.id != "?" }; error = null }.onFailure { error = it.say } }
            while (true) { attempt { Graph.repo.nearby(p.pt, 700.0, 8) }.onSuccess { spots = it }.onFailure { if (spots == null) error = it.say }; delay(45_000) } }
        LazyColumn(Modifier.fillMaxSize().background(c.bg), contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("haut") { Column(Modifier.fillMaxWidth().background(c.card).padding(top = pad.calculateTopPadding(), bottom = 14.dp)) { Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) { IconButton(Ic.Back, tr("Retour", "Back")) { Nav.back() } }
                Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(3.dp)) { Txt(p.name.ifEmpty { tr("Les lignes d'ici", "Lines around here") }, style = Ui.t.hero, lines = 2); if (p.detail.isNotEmpty()) Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { p.land?.let { Flag(it) }; Txt(p.detail, style = Ui.t.strong, color = c.ink3, lines = 2) } }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 14.dp), Arrangement.spacedBy(8.dp)) { Chip(tr("Sur la carte", "On the map"), icon = Ic.Map) { Nav.tab(0); Nav.chart.free = false; Nav.chart.go(p.pt, 14.6); Nav.home.look(p.pt) }; Chip(tr("Y aller", "Go there"), icon = Ic.Flag) { Nav.go(p) }; Chip(tr("Partir d'ici", "Leave from here"), icon = Ic.Route) { Nav.search { to -> Nav.back(); Nav.go(to, p) } } } } }
            val l = lines
            if (l == null && error != null) item { Empty(Ic.Offline, tr("Lignes indisponibles", "Lines unavailable"), error!!, action = tr("Réessayer", "Try again")) { error = null; turn++ } }
            else if (l == null) items(3) { Ghost(110.dp, Modifier.padding(horizontal = 12.dp)) }
            else {
                item("combien") { Txt(if (l.isEmpty()) tr("Aucune ligne connue ici.", "No line known here.") else count(l.size, "ligne", "line") + " · " + count(l.map { it.network }.distinct().size, "réseau", "network", "réseaux"), Modifier.padding(horizontal = 22.dp, vertical = 2.dp), Ui.t.label, c.ink3) }
                // Le réseau le plus présent d'abord ; les cars longue distance à la fin.
                l.groupBy { it.network }.entries.sortedWith(compareBy({ e -> e.value.all { it.mode == Mode.COACH } }, { e -> e.value.minOf { it.mode.ordinal }.coerceAtMost(Mode.TRAIN.ordinal) }, { -it.value.size })).forEach { (name, x) -> item("r$name") { NetworkCard(name, x) } }
            }
            val s = spots?.filter { it.table?.departures?.isNotEmpty() == true || it.place.zone != null }.orEmpty()
            if (s.isNotEmpty()) { item("t") { Title(tr("En ce moment", "Right now"), Modifier.padding(horizontal = 20.dp)) }; items(s, { "s" + it.place.key }) { x -> StopCard(x.place, x.meters, StopNow(x.table, false), now, Modifier.padding(horizontal = 12.dp)) { Nav.stop(x.place) } } }
        } }

    @Composable
    private fun NetworkCard(name: String, l: List<Line>) = Card(Modifier.padding(horizontal = 12.dp)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { val n = Graph.cover.of(l[0]); val c = Ui.c
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Txt(n?.name?.takeIf { it.length < 40 } ?: name.ifEmpty { tr("Autres lignes", "Other lines") }, Modifier.weight(1f), Ui.t.item, lines = 2); if (n?.live == 2) { Live(size = 11.dp); Txt(tr("en direct", "live"), style = Ui.t.small, color = c.live) } }
        var all by remember { mutableStateOf(false) }; val sorted = remember(l) { l.sortedWith(compareBy({ it.mode.ordinal }, { it.name.filter(Char::isDigit).toIntOrNull() ?: 9_999 }, { it.name.length }, { it.name })) }; val show = if (all) sorted else sorted.take(28)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(10.dp)) { show.forEach { x -> Box(Modifier.tap(x.words() + (if (x.route.isEmpty()) "" else ", " + x.route), give = 0.92f) { Nav.open(LinePage(Book[x.id] ?: x, 1, p)) }) { Badge(x, size = 34.dp) } }; if (show.size < sorted.size) Chip("+ ${sorted.size - show.size}") { all = true } } } }
}
