// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.Manifest
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.guide.Guide
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.notify.Planner
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.map.Aim
import io.github.joynix28.idfmium.ui.view.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

// --- Chercher

class SearchPage(private val hint: String, private val stops: Boolean = false, private val here: Boolean = true, private val keep: Boolean = false, start: String = "", /** On cherche où aller : un trajet entier peut être tapé d'un trait. */ private val whereTo: Boolean = false, private val pick: (Place) -> Unit) : Page(), SearchActions {
    private var text by mutableStateOf(TextFieldValue(start, TextRange(start.length))); private var hits by mutableStateOf<Repo.Hits?>(null); private var asking by mutableStateOf(false); private var found by mutableStateOf<List<Place>>(emptyList()); private var askError by mutableStateOf<String?>(null); private val focus = FocusRequester(); private var job: Job? = null
    /** Un trajet entier écrit dans le champ : « Houilles vers Nation, demain 8 h 30 ». */ private var whole by mutableStateOf<Whole?>(null); private var reading: Job? = null
    init { if (start.isNotEmpty()) look() }
    fun set(t: String) { type(TextFieldValue(t, TextRange(t.length))) }
    private fun near() = Graph.where.fresh(1_800_000)?.pt ?: Nav.chart.seen?.takeIf { it.zoom > 9 }?.centre
    private fun read() { reading?.cancel(); val p = if (stops || !whereTo) null else Phrase.read(text.text, System.currentTimeMillis()); if (p == null) { whole = null; return }; whole = Whole(p.from, p.to, p.at, p.arrive, null, null, true)
        reading = scope.launch { delay(220); val m = Graph.store.mine.value; val a = p.from?.let { Graph.repo.best(it, near(), m) }; val b = Graph.repo.best(p.to, a?.pt ?: near(), m); whole = Whole(p.from, p.to, p.at, p.arrive, a, b, false) } }
    private fun look() { read(); job?.cancel(); job = scope.launch { Graph.repo.search(text.text, near(), Graph.store.mine.value.known.distinctBy { it.key }, stops).collectLatest { hits = it } } }
    @Composable
    override fun Show(pad: PaddingValues) {
        val mine by Graph.store.mine.collectAsState(); val prefs by Graph.store.prefs.collectAsState(); val keys = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) { delay(80); runCatching { focus.requestFocus() }; keys?.show() }
        // Le clavier corrige « Tarbes » en « marbres » : ici, c'est l'application qui comprend les fautes, pas lui.
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) androidx.compose.ui.platform.InterceptPlatformTextInput({ request, next -> next.startInputMethod { info -> request.createInputConnection(info).also { info.inputType = (info.inputType or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) and android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT.inv() } } }) {
        Box(Modifier.fillMaxSize().imePadding()) { SearchView(SearchState(text, hint, hits, mine, here, near(), stops, prefs.ai && Graph.repo.ai.ready, asking, found, askError, whole, whereTo), this@SearchPage, pad, focus) } }
    }
    override fun back() { Nav.back() }
    override fun type(t: TextFieldValue) { val new = t.text != text.text; text = t; if (new) { found = emptyList(); askError = null; look() } }
    override fun pick(p: Place) { if (keep) Graph.store.recent(p); pick.invoke(p) }
    override fun line(l: Line) = Nav.open(LinePage(l))
    override fun whole() { val w = whole ?: return; val b = w.b ?: return; if (w.from != null && w.a == null) return; Nav.back(); Nav.go(b, w.a, Graph.store.mine.value.wishes.copy(at = w.at, arrive = w.arrive)) }
    override fun here() = Phone.locate { ok -> if (ok) scope.launch { val f = Graph.where.now(); if (f == null) Nav.tell(tr("Position introuvable pour l'instant.", "Location not found yet."), bad = true) else { val a = withTimeoutOrNull(2_500) { attempt { Places.at(f.pt) }.getOrNull() }; pick.invoke(Nav.here().copy(lat = f.pt.lat, lon = f.pt.lon, detail = a?.name.orEmpty())) } } }
    override fun map() = Nav.open(PickPage { p -> Nav.back(); pick.invoke(p) })
    override fun mic() = Phone.listen(::set)
    override fun ask() { if (asking) return; asking = true; askError = null; scope.launch { attempt { Graph.repo.ai.find(text.text, near()) }.onSuccess { found = it; if (it.isEmpty()) Nav.tell(tr("L'IA n'a rien trouvé de plus.", "The AI found nothing more.")) }.onFailure { askError = it.say; Nav.tell(it.say, bad = true) }; asking = false } }
    override fun chat() { val t = text.text; Nav.open(AskPage(t.trim())) }
    override fun forget() = Graph.store.keep { it.copy(recents = emptyList()) }
}

/** Choisir un point en déplaçant la carte. */
class PickPage(private val done: (Place) -> Unit) : Page() {
    override val map get() = true; private var spot by mutableStateOf<Place?>(null); private var busy by mutableStateOf(false)
    @Composable
    override fun Show(pad: PaddingValues) { val chart = Nav.chart
        LaunchedEffect(Unit) { chart.clear(); chart.onStop = { spot = it; chart.go(it.pt, 16.5) }; chart.onPoint = { chart.go(it, 16.5) }; chart.onPoi = { spot = it; chart.go(it.pt, 17.0) } }
        LaunchedEffect(Unit) { snapshotFlow { chart.seen }.collectLatest { v -> v ?: return@collectLatest; if (spot?.let { Geo.meters(it.pt, v.centre) < 25 } == true) return@collectLatest; busy = true; delay(280); val a = attempt { Places.at(v.centre) }.getOrNull(); spot = Place(a?.name ?: tr("Point sur la carte", "Point on the map"), a?.detail.orEmpty(), v.centre.lat, v.centre.lon, Kind.ADDRESS); busy = false } }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.align(Alignment.Center).offset(y = (-22).dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Ic.Pin, null, Modifier.size(46.dp), Color(0xFFD33B48)); Spacer(Modifier.height(1.dp)) }
            Row(Modifier.padding(top = pad.calculateTopPadding() + 8.dp, start = 12.dp)) { GlassButton(Ic.Back, tr("Retour", "Back")) { Nav.back() } }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { chart.bottom = 0 }.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.card).padding(20.dp).padding(bottom = pad.calculateBottomPadding()), Arrangement.spacedBy(14.dp)) { Column { Txt(spot?.name ?: tr("Déplacez la carte", "Move the map"), style = Ui.t.title, lines = 2); Txt(spot?.detail?.ifEmpty { null } ?: tr("Le repère indique le point choisi", "The marker shows the chosen point"), style = Ui.t.label, color = Ui.c.ink3) }; MainButton(tr("Choisir ce point", "Choose this point"), Modifier.fillMaxWidth(), Ic.Check, enabled = spot != null && !busy) { spot?.let(done) } }
        } }
}

// --- Résultats

class ResultsPage(from: Place, to: Place, wishes: Wishes) : Page(), ResultsActions {
    var from by mutableStateOf(from); private set; var to by mutableStateOf(to); private set; var wishes by mutableStateOf(wishes); private set
    private var found by mutableStateOf<Found?>(null); private var busy by mutableStateOf(false); private var error by mutableStateOf<String?>(null); private var job: Job? = null; private var extra by mutableStateOf<List<Option>>(emptyList())

    init { load() }
    private fun load(quiet: Boolean = false) { job?.cancel(); if (!quiet) { found = null; extra = emptyList() }; error = null; busy = true
        job = scope.launch {
            suspend fun real(p: Place): Place? = if (p.kind != Kind.HERE) p else Graph.where.now()?.let { p.copy(lat = it.pt.lat, lon = it.pt.lon) } ?: p.takeIf { it.pt.valid }
            val a = real(from); val b = real(to)
            if (a == null || b == null) { busy = false; error = if (!Graph.where.allowed) tr("Autorisez la position, ou choisissez un départ.", "Allow location, or choose a start.") else tr("Votre position est introuvable. Choisissez un départ.", "Your location cannot be found. Choose a start."); return@launch }
            from = a; to = b
            attempt { Graph.repo.plan(a, b, wishes) { found = it } }.onSuccess { found = it }.onFailure { if (found == null) error = it.say else Nav.tell(it.say, bad = true) }; busy = false
        } }
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(5_000); val mine by Graph.store.mine.collectAsState()
        // Les heures affichées restent celles de l'instant.
        Seen(wishes) { while (true) { delay(35_000); val f = found ?: continue; val t = System.currentTimeMillis(); if (busy || (wishes.at ?: t) - t > 5_400_000) continue; attempt { val all = Graph.repo.refresh(f.options.flatMap { it.journeys }, t); found = Found(Rank.options(all, wishes, t).ifEmpty { f.options }, t, f.sources, f.why) } } }
        val f = found; val saved = mine.trips.any { it.to.key == to.key && (it.from?.key == from.key || it.from == null && from.kind == Kind.HERE) }
        ResultsView(ResultsState(from, to, wishes, f?.options?.let { it + extra }, busy, f?.at ?: now, f?.sources.orEmpty(), f?.why, error, saved, !Graph.repo.prim.ready && f != null && (Geo.inIdf(from.pt) || Geo.inIdf(to.pt))), now, this, pad)
    }
    override fun back() { Nav.back() }
    override fun from() = Nav.search(tr("Partir de", "Leave from"), here = true) { p -> Nav.back(); from = p; load() }
    override fun to() = Nav.search(tr("Aller à", "Go to"), here = true) { p -> Nav.back(); to = p; Graph.store.recent(p); load() }
    override fun swap() { val a = from; from = to; to = a; load() }
    override fun time() { Nav.sheet = { TimeView(wishes.at, wishes.arrive) { t, a -> Nav.sheet = null; wishes = wishes.copy(at = t, arrive = a); load() } } }
    override fun wishes() { Nav.sheet = { WishesView(wishes) { w -> Nav.sheet = null; set(w) } } }
    override fun set(w: Wishes) { wishes = w; load() }
    override fun open(o: Option, j: Journey) = Nav.open(DetailPage(j, to, wishes, this))
    override fun later() { val last = found?.options?.flatMap { it.journeys }?.filter { it.rides.isNotEmpty() }?.maxOfOrNull { it.start } ?: return; wishes = wishes.copy(at = last + 60_000, arrive = false); load() }
    override fun earlier() { val first = found?.options?.flatMap { it.journeys }?.filter { it.rides.isNotEmpty() }?.minOfOrNull { it.end } ?: return; wishes = wishes.copy(at = first - 60_000, arrive = true); load() }
    override fun retry() { if (error != null && from.kind == Kind.HERE && !Graph.where.allowed) Phone.locate { ok -> if (ok) load() else from() } else load(found != null) }
    override fun save() { val m = Graph.store.mine.value; val old = m.trips.firstOrNull { it.to.key == to.key && (it.from?.key == from.key || it.from == null && from.kind == Kind.HERE) }
        if (old != null) { Graph.store.keep { it.copy(trips = it.trips - old) }; Nav.home.forget(old.id); Nav.tell(tr("Trajet retiré", "Trip removed"), tr("Annuler", "Undo")) { Graph.store.keep { it.copy(trips = it.trips + old) } } }
        else { val t = Trip(id(), "", if (from.kind == Kind.HERE) null else from, Nav.fixed(to), wishes.copy(at = null, arrive = false)); Graph.store.keep { it.copy(trips = it.trips + t) }; Nav.tell(tr("Trajet gardé sur l'accueil", "Trip kept on the home screen"), tr("Surveiller", "Watch")) { Nav.open(AlarmPage(t)) } } }
    override fun keys() = Nav.open(KeysPage())
    fun trip() = Trip(id(), "", if (from.kind == Kind.HERE) null else from, Nav.fixed(to), wishes.copy(at = null, arrive = false))
}
fun id(): String = java.util.UUID.randomUUID().toString().take(12)

// --- Un trajet en détail

class DetailPage(j: Journey, private val to: Place, private val wishes: Wishes, private val from: ResultsPage?) : Page(), DetailActions {
    override val map get() = true; private var j by mutableStateOf(j); private var others by mutableStateOf<Map<Int, List<Departure>>>(emptyMap()); private var busy by mutableStateOf(false); private val sheet = SheetState(1); private val chart get() = Nav.chart
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(5_000); val mine by Graph.store.mine.collectAsState(); val list = rememberLazyListState()
        LaunchedEffect(Unit) { chart.clear(); chart.onStop = { Nav.stop(it) }; chart.onVehicle = { v -> Book[v.line.id]?.let { Nav.open(LinePage(it, 1)) } }; chart.onPoint = {}; chart.onPoi = {}; chart.fit(j.legs.flatMap { l -> l.path.ifEmpty { listOf(l.from.pt, l.to.pt) } }); walks() }
        LaunchedEffect(j) { chart.journey = j }
        Seen { while (true) { fresh(); delay(30_000) } }
        Seen(j.key) { val l = j.rides.firstOrNull() ?: return@Seen; if (!l.line!!.id.startsWith("C") || l.start - System.currentTimeMillis() > 3_600_000) return@Seen; while (true) { attempt { Graph.repo.runs(l.line.id) }.onSuccess { r -> repeat(15) { val t = System.currentTimeMillis(); chart.vehicles = withContext(Dispatchers.Default) { Graph.repo.place(r, t) }.filter { v -> Words.alike(v.toward, l.toward) > 0.4 || v.mission == l.mission && l.mission.isNotEmpty() }; delay(2_000) } }.onFailure { delay(30_000) } } }
        val s = DetailState(j, others, mine.trips.any { it.to.key == to.key }, mine.alarms.any { it.trip.to.key == to.key }, busy)
        Box(Modifier.fillMaxSize()) {
            Sheet(sheet, { h -> listOf(196.dp + pad.calculateBottomPadding(), h * 0.6f, h - pad.calculateTopPadding() - 66.dp) }, onVisible = { chart.bottom = it }) {
                Column(Modifier.fillMaxWidth().background(Ui.c.card)) { DetailHead(s, now, this@DetailPage) }
                Box(Modifier.weight(1f).background(Ui.c.card)) {
                    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 14.dp, bottom = 104.dp + pad.calculateBottomPadding())) { detailSteps(s, now, this@DetailPage) }
                }
            }
            Box((if (Ui.wide) Modifier.align(Alignment.BottomStart).padding(start = 12.dp).width(SIDE.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth()).background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Ui.c.card.copy(alpha = 0f), 0.35f to Ui.c.card)).padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 14.dp + pad.calculateBottomPadding())) { MainButton(tr("Démarrer", "Start"), Modifier.fillMaxWidth(), Ic.Here) { start() } }
            Row(Modifier.padding(top = pad.calculateTopPadding() + 8.dp, start = if (Ui.wide) (SIDE + 24).dp else 12.dp)) { GlassButton(Ic.Back, tr("Retour", "Back")) { Nav.back() } }
            if (!sheet.top || Ui.wide) MapButtons(Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 8.dp, end = 12.dp)) { chart.free = false; chart.fit(j.legs.flatMap { l -> l.path.ifEmpty { listOf(l.from.pt, l.to.pt) } }) }
        } }

    private suspend fun fresh() { val now = System.currentTimeMillis(); if (j.end < now) return; busy = true
        if (j.start - now < 5_400_000) attempt { Graph.repo.renew(j) }.onSuccess { n -> if (n.made > j.made) j = n }
        val soon = j.legs.withIndex().filter { it.value.ride && it.value.start - now < 7_200_000 && it.value.start > now - 300_000 }.take(3)
        others = coroutineScope { soon.map { (i, l) -> async { i to attempt { Graph.repo.departures(l.from.place(), 25_000).departures }.getOrNull()?.let { all -> Graph.repo.others(l, all).filter { !it.cancelled && it.time > now && kotlin.math.abs(it.time - l.start) > 45_000 }.take(5) } } }.awaitAll() }.mapNotNull { (i, l) -> l?.takeIf { it.isNotEmpty() }?.let { i to it } }.toMap().ifEmpty { others }; busy = false }
    /** Les vrais chemins à pied, rue par rue. */
    private suspend fun walks() = coroutineScope { j.legs.withIndex().filter { !it.value.ride && it.value.meters > 60 && it.value.mode == Mode.WALK }.take(4).forEach { (i, l) -> launch { attempt { Places.walk(l.from.pt, l.to.pt, l.to.name, wishes.pace, l.start) }.onSuccess { w -> val now = j.legs.getOrNull(i) ?: return@onSuccess; if (!now.ride) j = j.copy(legs = j.legs.toMutableList().also { it[i] = now.copy(path = w.path, steps = w.steps, /* Le chemin de la rue s'arrête à la porte ; il reste les couloirs et le quai. */ meters = maxOf(w.meters, now.meters)) }) } } } }

    override fun start() { val go = { Guide.start(j, to, wishes); Nav.open(LivePage()); if (drowsy()) Nav.sheet = { KeepGoing() } }
        // Demandées maintenant parce qu'elles servent maintenant ; refusées, le guidage démarre quand même.
        val want = listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION.takeIf { !Graph.where.precise }, Manifest.permission.ACCESS_COARSE_LOCATION.takeIf { !Graph.where.allowed }, "android.permission.POST_NOTIFICATIONS".takeIf { Build.VERSION.SDK_INT >= 33 && !io.github.joynix28.idfmium.notify.Notices.allowed(Graph.app) }); val asked = Graph.store.long("demande"); if (want.isEmpty() || System.currentTimeMillis() - asked < 86_400_000) go() else { Graph.store.long("demande", System.currentTimeMillis()); Phone.ask(*want.toTypedArray()) { go() } } }
    override fun save() { from?.save() }
    override fun share() { val a = j; Links.share(Graph.app, (listOf(tr("${a.legs.first().from.name} → ${to.name}", "${a.legs.first().from.name} → ${to.name}"), tr("Départ ${a.leaves}, arrivée ${a.reaches} (${Times.span(a.minutes)})", "Leave ${a.leaves}, arrive ${a.reaches} (${Times.span(a.minutes)})")) + a.legs.filter { it.ride || it.minutes > 0 }.map { l -> if (l.ride) "• ${l.leaves} ${l.from.name} : ${l.line!!.words()} → ${l.toward}" + (l.from.platform?.let { ", " + quay(l.line, it) } ?: "") + "\n   ${l.reaches} ${l.to.name}" else tr("• ${l.minutes} min à pied", "• ${l.minutes} min walk") }).joinToString("\n")) }
    override fun watch() { val m = Graph.store.mine.value; val t = m.trips.firstOrNull { it.to.key == to.key } ?: from?.trip() ?: return; val a = m.alarms.firstOrNull { it.trip.to.key == to.key }; Nav.open(AlarmPage(t, a, j.start.paris().let { it.hour * 60 + it.minute })) }
    override fun take(leg: Int, d: Departure) { val l = j.legs[leg]; val shift = d.time - l.start; j = Graph.repo.settle(j.copy(legs = j.legs.mapIndexed { i, x -> when { i < leg -> if (i == leg - 1 && !x.ride) x.copy(start = x.start + shift, end = x.end + shift) else x; i == leg -> x.copy(start = d.time, end = x.end + shift, planStart = d.plan ?: d.time, planEnd = (d.plan ?: d.time) + (x.planEnd - x.planStart), live = d.live, cancelled = false, mission = d.mission, toward = d.toward, from = x.from.copy(dep = d.time, depPlan = d.plan, platform = d.platform), to = x.to.copy(arr = x.to.arr?.plus(shift), platform = null), calls = x.calls.map { c -> c.copy(arr = c.arr?.plus(shift), dep = c.dep?.plus(shift), arrPlan = c.arrPlan?.plus(shift), depPlan = c.depPlan?.plus(shift)) }); else -> x } })); if (j.broken) Nav.tell(tr("Ce départ fait manquer la correspondance suivante.", "This departure misses the next connection."), tr("Recalculer", "Search again"), bad = true) { Nav.back(); from?.set(wishes.copy(at = d.time - 120_000)) } }
    override fun stop(c: Call) = Nav.open(StopPage(Graph.open.stops.find(c.zone)?.let(Graph.open.stops::place) ?: c.place()))
    override fun line(l: Line) { val c = j.legs.firstOrNull { it.line?.id == l.id }?.from; Nav.open(LinePage(Book[l.id] ?: l, near = c?.place())) }
    override fun site(url: String) { Links.web(Graph.app, url) }
    override fun show(i: Int) { val l = j.legs.getOrNull(i) ?: return; chart.fit(l.path.ifEmpty { listOf(l.from.pt, l.to.pt) }); if (sheet.top) sheet.to(1) }
    override fun alert(a: Alert, l: Line?) { Nav.sheet = { AlertSheet(a, l) } }
    override fun seat(leg: Int, z: Board.Zone?) { val l = j.legs.getOrNull(leg) ?: return; keepSeat(l, z); j = Graph.repo.enrich(j.copy(legs = j.legs.map { if (it === l) it.copy(board = null) else it }), to, wishes) }
}
/** Retient où monter pour ce quai d'arrivée. */
internal fun keepSeat(l: Leg, z: Board.Zone?) { val k = Graph.repo.spot(l); Graph.store.keep { it.copy(seats = if (z == null) it.seats - k else it.seats + (k to z)) }; if (z != null) Nav.tell(tr("Retenu : montez ", "Kept: board ") + Board(zone = z).words() + tr(" la prochaine fois.", " next time.")) }
