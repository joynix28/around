// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.*

/** La fiche horaire d'une ligne à un arrêt, jour par jour, dans n'importe quelle ville. */
class SheetPage(private val p: Place, private val l: Line, private val toward: String? = null) : Page(), TableActions {
    private var quays by mutableStateOf<List<Repo.Quay>?>(null); private var way by mutableIntStateOf(0); private var day by mutableIntStateOf(0); private var table by mutableStateOf<Timetable?>(null); private var error by mutableStateOf<String?>(null); private var turn by mutableIntStateOf(0)
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(10_000)
        LaunchedEffect(way, day, turn) { table = null; error = null
            attempt { val q = quays ?: Graph.repo.quays(p, l).also { all -> quays = all; toward?.let { t -> all.indices.maxByOrNull { i -> all[i].toward.maxOfOrNull { Words.alike(it, t) } ?: 0.0 }?.let { way = it } } }
                val k = q.getOrNull(way); val d = if (k == null) emptyList() else Graph.repo.sheet(p, l, k, Times.day(System.currentTimeMillis(), p.clock).plusDays(day.toLong())); withContext(Dispatchers.Default) { Timetable(d, p.clock) } }
                .onSuccess { table = it }.onFailure { error = it.say } }
        TableView(TableState(l, p, quays.orEmpty().map { it.words }, way, day, table, error, Graph.cover.until(l), io.github.joynix28.idfmium.net.Open.carried(l, Times.day(now, p.clock).plusDays(day.toLong()).atTime(12, 0).atZone(Times.zone(p.clock)).toInstant().toEpochMilli())), now, this, pad)
    }
    override fun back() { Nav.back() }
    override fun way(i: Int) { way = i }
    override fun day(i: Int) { day = i }
    override fun open(d: Departure) { Nav.sheet = { DepartureSheet(p, d) } }
    override fun retry() { turn++ }
}

/** Choisir la ligne dont on veut la fiche, quand plusieurs passent ici. */
@Composable
fun PickLine(p: Place, l: List<Line>) = Page0(tr("La fiche horaire de quelle ligne ?", "Timetable of which line?"), p.name) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) { l.forEach { x -> Box(Modifier.tap(x.words(), give = 0.92f) { Nav.sheet = null; Nav.open(SheetPage(p, x)) }.padding(4.dp), Alignment.Center) { Badge(x, size = 40.dp) } } }
}
