// SPDX-License-Identifier: MIT
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.runBlocking
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.*

private val R = object : ResultsActions { override fun back() {}; override fun from() {}; override fun to() {}; override fun swap() {}; override fun time() {}; override fun wishes() {}; override fun set(w: Wishes) {}; override fun open(o: Option, j: Journey) {}; override fun later() {}; override fun earlier() {}; override fun retry() {}; override fun save() {}; override fun keys() {} }
private val D = object : DetailActions { override fun start() {}; override fun save() {}; override fun share() {}; override fun watch() {}; override fun take(leg: Int, d: Departure) {}; override fun stop(c: Call) {}; override fun line(l: Line) {}; override fun show(i: Int) {}; override fun alert(a: Alert, l: Line?) {} }
private val V = object : LiveActions { override fun quit() {}; override fun voice() {}; override fun next() {}; override fun back() {}; override fun steps() {}; override fun take(d: Departure) {}; override fun replan() {} }
private val H = object : HomeActions { override fun search() {}; override fun mic() {}; override fun ask() {}; override fun go(p: Place) {}; override fun setHome() {}; override fun setWork() {}; override fun addPlace() {}; override fun edit(p: Place) {}; override fun trip(t: Trip, j: Journey?) {}; override fun tripMenu(t: Trip) {}; override fun stop(p: Place) {}; override fun locate() {}; override fun resume() {}; override fun keys() {}; override fun update() {}; override fun line(l: Line) {}; override fun plans() {} }
private val S = object : SearchActions { override fun back() {}; override fun type(t: TextFieldValue) {}; override fun pick(p: Place) {}; override fun line(l: Line) {}; override fun here() {}; override fun map() {}; override fun mic() {}; override fun ask() {}; override fun chat() {}; override fun forget() {} }
private val A = object : StopActions { override fun back() {}; override fun save() {}; override fun from() {}; override fun to() {}; override fun screen() {}; override fun only(id: String?) {}; override fun line(l: Line) {}; override fun open(d: Departure) {}; override fun retry() {}; override fun widget() {}; override fun alert(a: Alert, l: Line?) {} }
private val B = object : ScreenActions { override fun back() {}; override fun only(id: String?) {}; override fun kind(k: Show) {}; override fun platform(v: String?) {}; override fun toward(t: String?) {}; override fun widget() {} }
private val T = object : TrafficActions { override fun line(l: Line) {}; override fun retry() {}; override fun keys() {}; override fun find() {} }
private val L = object : LineActions { override fun back() {}; override fun mine() {}; override fun stop(c: Call) {}; override fun vehicle(v: Vehicle) {}; override fun sheet(s: io.github.joynix28.idfmium.net.Places.Sheet) {}; override fun map() {}; override fun retry() {}; override fun keys() {} }
/** Deux fois la même page, de jour et de nuit. */
private fun both(n: String, h: Int = 915, f: @androidx.compose.runtime.Composable () -> Unit) { picture(n, h = h, skin = Day, content = f); picture("$n-nuit", h = h, skin = Night, content = f) }
private val mine by lazy { Mine(home = Real.houilles.copy(name = "Maison", detail = "Houilles", kind = Kind.ADDRESS), work = Real.nation.copy(name = "Travail", detail = "Nation", kind = Kind.POI), places = listOf(Real.republique), trips = listOf(Trip("a", "Nation", Real.houilles, Real.nation)), watches = listOf(Watch("w", Real.houilles, "C01742")), recents = listOf(Real.nation, Real.stop("71370"), Place("12 Rue de la Paix", "75002 Paris", 48.869, 2.331, Kind.ADDRESS)), lines = listOf("C01739", "C01742")) }
private val bars = PaddingValues(top = 34.dp, bottom = 20.dp)

val pages: List<Pair<String, (String) -> Unit>> = listOf(
    "ruban" to { n ->
        val t = Real.then
        fun call(m: Int) = Call("", 48.9, 2.2, arrPlan = t + m * 60_000L, depPlan = t + m * 60_000L)
        fun leg(m: Mode, from: Int, to: Int, l: Line? = null) = Leg(m, call(from), call(to), t + from * 60_000L, t + to * 60_000L, line = l, calls = if (l == null) emptyList() else listOf(call(from), call(to)))
        picture(n, 292, 64) { Box(Modifier.fillMaxSize().background(Ui.c.card)) { Strip(Journey(listOf(leg(Mode.WALK, 0, 4), leg(Mode.RER, 6, 30, Book["C01742"]!!), leg(Mode.WALK, 30, 33)), Source.PRIM, t), art = 26.dp) } } },
    "attente" to { n -> val colors = listOf("C01739", "C01742", "C01384", "C01743", "C01371").map { Color(Book[it]!!.color) }; val q = "Je dois être à Nation demain à 9 h, sans bus"
        fun s(k: Int) = WaitState(q, listOf(Stage("a", "Je comprends votre demande", Ic.Spark, if (k > 0) true else null), Stage("x", "Google Gemini : saturé, je passe au suivant", Ic.Warn, false), Stage("b", "Je cherche les trajets vers Nation", Ic.Route, if (k > 1) true else null), Stage("c", "Je prépare la réponse", Ic.Spark)).take(if (k == 0) 1 else k + 2), "Groq", colors)
        picture("$n-1") { WaitView(s(0), bars, 0.7f) {} }; picture("$n-2") { WaitView(s(1), bars, 2.35f) {} }; picture("$n-3") { WaitView(s(2), bars, 4.1f) {} } },
    "detail" to { n -> val j = Real.door.options.first().first; val t = Real.table(Real.houilles); val i = j.legs.indexOfFirst { it.ride }; val s = DetailState(j, mapOf(i to Real.repo.others(j.legs[i], t.departures)), true)
        both(n, 1750) { LazyColumn(Modifier.fillMaxSize().background(Ui.c.card), contentPadding = PaddingValues(top = 20.dp)) { item { DetailHead(s, Real.then, D); Spacer(Modifier.height(14.dp)) }; detailSteps(s, Real.then, D) } } },
    "guidage" to { n -> val j = Real.door.options.first().first; val g = Guidance(j); val t0 = j.start + 20_000; val a = g.tick(t0); val first = j.legs.indexOfFirst { it.ride }
        while (g.leg < first) g.next()
        val w0 = j.legs[first].start - 200_000; val b = g.tick(w0); g.next(); val r0 = j.legs[first].start + 240_000; val r = g.tick(r0)
        val last = j.legs.indexOfLast { it.ride }; while (g.leg < last) g.next(); val w1 = j.legs[last].end - 100_000; val w = g.tick(w1)
        listOf("marche" to (a to t0), "attente" to (b to w0), "bord" to (r to r0), "descente" to (w to w1)).forEach { (x, q) -> picture("$n-$x", h = 860) { Column(Modifier.fillMaxSize().background(Color(0xFFDDE6DC)), Arrangement.SpaceBetween) { LiveSign(LiveState(j, q.first, true, q.second), q.second, Modifier.padding(12.dp).padding(top = 28.dp)); Column(Modifier.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.card).padding(top = 18.dp, bottom = 18.dp)) { LivePanel(LiveState(j, q.first, true, q.second - 12_000, Real.table(Real.houilles).departures.take(3)), q.second, V) } } } } },
    "accueil" to { n -> val s = HomeState(mine, mapOf("a" to TripNow(Real.found.options.first(), Real.then, false)), mapOf("w" to StopNow(Real.table(Real.houilles), false)), listOf(Real.houilles to 90), mapOf(Real.houilles.key to StopNow(Real.table(Real.houilles), false)), located = true, ai = true)
        both(n, 1300) { Column(Modifier.fillMaxSize().padding(top = 200.dp).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.bg)) { Column(Modifier.background(Ui.c.card).padding(top = 16.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) { WhereTo(true, H, Modifier.padding(horizontal = 16.dp)); Shortcuts(mine, H) }; LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) { homeItems(s, Real.then, H) } } } },
    "recherche" to { n -> val me = Real.houilles.pt; fun st(q: String): SearchState { val h = Real.open.stops.search(q, me, 8); return SearchState(TextFieldValue(q), "Où allons-nous ?", Repo.Hits(Book.search(q), h.map { Real.open.stops.place(it.row) }, runBlocking { Real.repo.rank(q, io.github.joynix28.idfmium.net.Places.addresses(q, me) + io.github.joynix28.idfmium.net.Open.search(q, me).filter { it.kind != Kind.STOP }, me) }, false), mine, near = me, ai = true) }
        both(n) { SearchView(st("nation"), S, bars) }; picture("$n-faute") { SearchView(st("houiles"), S, bars) }; picture("$n-lieu") { SearchView(st("fnac saint lazare"), S, bars) }; picture("$n-vide") { SearchView(SearchState(TextFieldValue(""), "Où allons-nous ?", null, mine, near = me, ai = true), S, bars) } },
    "arret" to { n -> val p = Real.houilles; val t = Real.table(p); val s = StopState(p, Real.open.stops.lines(Real.open.stops.find("64741")!!), t, false, saved = true, crowd = Real.open.crowd("64741", 0), hour = 20)
        both(n, 1500) { StopView(s, Real.now, A, bars) }; val c = Real.houilles; picture("$n-bus") { StopView(StopState(c, Real.open.stops.lines(Real.open.stops.find("64741")!!), Real.table(c), false), Real.now, A, bars) } },
    "ecran" to { n -> val p = Real.houilles; val t = Real.table(p); val via = Real.runs("C01739").mapNotNull { x -> val i = x.calls.indexOfFirst { it.zone == p.zone }.takeIf { it >= 0 } ?: return@mapNotNull null; "${x.mission}@${(x.calls[i].depPlan ?: x.calls[i].arrPlan ?: 0) / 60_000}" to x.calls.drop(i + 1).map { it.name } }.toMap()
        picture(n) { ScreenView(ScreenState(p, t.departures.filter { it.line.mode.heavy }.map { d -> d.copy(via = via["${d.mission}@${(d.plan ?: d.time) / 60_000}"].orEmpty()) }, t.at, false, listOfNotNull(state(Real.traffic, "C01739", Real.now)?.takeIf(::troubled)?.title), kinds = listOf(Show.TRAINS, Show.BUS)), Real.now, false, B, bars) }; val q = Real.stop("71370"); val u = Real.table(q); picture("$n-lazare", 915, 412) { ScreenView(ScreenState(q, u.departures.filter { it.line.mode.heavy }, u.at, false), Real.now, true, B, PaddingValues(12.dp)) } },
    "trafic" to { n -> both(n, 1500) { TrafficView(TrafficState(Real.traffic, listOf("C01739", "C01742"), false), Real.now, T, bars) } },
    "ligne" to { n -> val l = Real.line; val s = LineState(l, Real.traffic.by[l.id], Real.ways(l.id), Real.vehicles(l.id), listOf(io.github.joynix28.idfmium.net.Places.Sheet("Plan de la ligne J", "", true), io.github.joynix28.idfmium.net.Places.Sheet("Paris - Mantes", "", false)), true, Real.now); picture(n) { LineView(s, Real.now, 0, {}, L, bars) }; picture("$n-direct", h = 1500) { LineView(s, Real.now, 1, {}, L, bars) }; val m = Book["C01371"]!!; picture("$n-metro", h = 1500, skin = Night) { LineView(LineState(m, emptyList(), Real.ways(m.id), Real.vehicles(m.id), null, false, Real.now), Real.now, 1, {}, L, bars) } },
    "resultats" to { n -> val f = Real.found; val s = ResultsState(Real.houilles, Real.nation, Wishes(), f.options, false, f.at, f.sources, f.why)
        for ((x, skin) in listOf("" to Day, "-nuit" to Night)) picture(n + x, skin = skin) { ResultsView(s, Real.then, R, bars) }
        picture("$n-grand", skin = Day, big = 1.35f) { ResultsView(s, Real.then, R, bars) } },
    "vehicules" to { n -> for ((s, skin) in listOf("" to Day, "-nuit" to Night)) picture(n + s, 760, 620, 1.6f, skin) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            for (g in listOf(listOf("C01739", "C01742", "C01371", "C01384", "C01391", "C01784", "C01728"), listOf("C01743", "C01727", "C01374", "C01376", "C01679", "C01127", "C01740"))) Column(Modifier.background(Ui.c.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                g.forEach { id -> val l = Book[id]!!; Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) { VehicleArt(l, height = 56.dp); VehicleArt(l, height = 28.dp); Text(l.words(), style = Ui.t.small, color = Ui.c.ink2) } }
            }
            Column(Modifier.background(Ui.c.card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { for ((m, c) in listOf(Mode.TGV to 0xFF8C1D40, Mode.COACH to 0xFF6A4C93, Mode.CABLE to 0xFF3C91DC, Mode.BOAT to 0xFF0A7D8C, Mode.TGV to 0xFF0055C8)) VehicleArt(m, c.toInt(), height = 52.dp) }
        }
    } },
)
