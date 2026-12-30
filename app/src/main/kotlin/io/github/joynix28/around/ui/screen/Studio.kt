// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.screen

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.joynix28.around.Graph
import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.*
import io.github.joynix28.around.net.attempt
import io.github.joynix28.around.system.Move
import io.github.joynix28.around.system.Store
import io.github.joynix28.around.ui.kit.*
import io.github.joynix28.around.ui.view.Ask
import io.github.joynix28.around.ui.view.groups
import io.github.joynix28.around.widget.*

/** De quoi montrer un widget avant qu'il ait de vraies données. */
object Sample {
    private fun line(id: String) = Book[id] ?: Line(id, "A", Mode.RER, 0xFFE3051C.toInt(), -1)
    val stop get() = Graph.open.stops.find("64741")?.let(Graph.open.stops::place) ?: Place("Houilles - Carrières-sur-Seine", "Houilles", 48.9197, 2.1856, Kind.STOP, "IDFM:64741")
    val trip get() = Trip("exemple", "Bercy", stop, Graph.open.stops.find("71607")?.let(Graph.open.stops::place) ?: stop)
    private fun t(now: Long, m: Int) = now / 60_000 * 60_000 + m * 60_000L
    fun journey(now: Long, at: Int = 6): Journey {
        fun c(n: String, a: Int) = Call(n, 48.9, 2.0, arr = t(now, a), dep = t(now, a))
        fun leg(m: Mode, a: Int, b: Int, l: Line? = null, to: String = "") = Leg(m, c("", at + a), c("", at + b), t(now, at + a), t(now, at + b), line = l, toward = to, live = l != null, calls = if (l == null) emptyList() else listOf(c("", at + a), c("", at + b)))
        return Journey(listOf(leg(Mode.WALK, 0, 4), leg(Mode.RER, 6, 23, line("C01742"), "Boissy-Saint-Léger").let { it.copy(from = it.from.copy(platform = "B"), board = Board(zone = Board.Zone.FRONT)) }, leg(Mode.WALK, 23, 27), leg(Mode.METRO, 28, 34, line("C01384"), "Aéroport d'Orly"), leg(Mode.WALK, 34, 37)), Source.PRIM, now) }
    fun shown(f: Family, now: Long): Shown {
        fun d(l: String, to: String, m: Int, p: String? = null, live: Boolean = true) = Departure(line(l), to, t(now, m), t(now, m), live, platform = p)
        return when (f.needs) { Family.Need.TRIP -> Shown(now, listOf(journey(now), journey(now, 36), journey(now, 66))); Family.Need.LINES -> Shown(now, states = mapOf("C01742" to Alert("1", tr("RER A : trafic ralenti", "RER A: slow service"), "", Level.DISTURBED))); Family.Need.NOTHING -> Shown(now); else -> Shown(now, departures = listOf(d("C01742", "Boissy-Saint-Léger", 4, "B"), d("C01742", "Cergy le Haut", 7, "A"), d("C01742", "Marne-la-Vallée Chessy", 11, "B"), d("C01739", "Paris Saint-Lazare", 14, "E"), d("C01742", "Poissy", 17, "A"), d("C01742", "Boissy-Saint-Léger", 21, "B"), d("C01742", "Boissy-Saint-Léger", 34, "B"))) } }
    fun look(f: Family, trip: Trip?, watch: Watch?): Store.Look = when (f.needs) { Family.Need.TRIP -> Store.Look(f.name, trip = trip ?: this.trip); Family.Need.STOP -> Store.Look(f.name, watch = watch ?: Watch("", stop)); Family.Need.LINE -> Store.Look(f.name, watch = watch?.takeIf { it.line != null } ?: Watch("", stop, "C01742", "Boissy-Saint-Léger")); Family.Need.LINES -> Store.Look(f.name, lines = Graph.store.mine.value.lines.ifEmpty { listOf("C01742", "C01743", "C01727", "C01739", "C01371", "C01384", "C01381", "C01386") }); else -> Store.Look(f.name) }
}

/** Le vrai widget, dessiné par le même code que sur l'écran d'accueil. */
@Composable
fun Shot(f: Family, look: Store.Look, s: Shown, modifier: Modifier = Modifier, h: Int = f.h) = BoxWithConstraints(modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF7FA3C7), Color(0xFFB7A6C9), Color(0xFFE2B79B)))).padding(14.dp), Alignment.Center) { val w = minOf(maxWidth.value.toInt(), f.w); AndroidView({ FrameLayout(it) }, Modifier.size(w.dp, h.dp).clearAndSetSemantics { }, update = { v -> v.removeAllViews(); runCatching { v.addView(Widgets.build(v.context, f, look, s, 0, w, h).apply(v.context.applicationContext, v)) } }) }

/** La galerie. Huit familles, onze habillages : quatre-vingt-huit widgets, et chacun se pose autant de fois que l'on veut. */
class WidgetsPage(first: Family = Family.TRIP, private val watch: Watch? = null, private val trip: Trip? = null) : Page() {
    private var f by mutableStateOf(first)
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(60_000); val mine by Graph.store.mine.collectAsState(); val s = remember(f, now) { Sample.shown(f, now) }; val left = remember(Phone.turn) { val l = Move.looks(); l.isNotEmpty() && !Move.placed().containsAll(l) }
        Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Bar("Widgets", pad)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Picks(Family.entries, f, { it.label() }, PaddingValues(horizontal = 12.dp)) { f = it } }
                item { Column(Modifier.padding(horizontal = 20.dp)) { Txt(f.about(), style = Ui.t.strong); Txt(tr("Touchez un habillage pour le régler et le poser.", "Touch a look to set it up and place it."), style = Ui.t.label, color = Ui.c.ink3) } }
                if (left) item { Card(Modifier.padding(horizontal = 12.dp)) { Item(Ic.Widgets, tr("Vos widgets d'avant", "Your earlier widgets"), note = tr("Un geste les repose, réglés comme ils l'étaient.", "One touch places them again, set up as they were."), tint = Ui.c.accent) { Nav.open(MovePage()) } } }
                items(Dress.entries, { it.name }) { d -> val look = Sample.look(f, trip ?: mine.trips.firstOrNull(), watch ?: mine.watches.firstOrNull()).copy(look = d.name); Column(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(22.dp)).tap { Nav.open(StudioPage(f, d, watch, trip)) }) { Shot(f, look, s, Modifier.fillMaxWidth()); Txt(d.label(), Modifier.padding(horizontal = 10.dp, vertical = 8.dp), Ui.t.label, Ui.c.ink2) } }
            } } }
}

/** Régler un widget avant de le poser. */
class StudioPage(private val f: Family, d: Dress, watch: Watch?, trip: Trip?) : Page() {
    private var look by mutableStateOf(Store.Look(f.name, d.name, trip ?: Graph.store.mine.value.trips.firstOrNull().takeIf { f.needs == Family.Need.TRIP }, watch ?: Graph.store.mine.value.watches.firstOrNull().takeIf { f.needs == Family.Need.STOP || f.needs == Family.Need.LINE }, if (f.needs == Family.Need.LINES) Graph.store.mine.value.lines else emptyList()))
    @Composable
    override fun Show(pad: PaddingValues) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Bar(f.label(), pad); Box(Modifier.weight(1f)) { Studio(f, look) { look = it } }
        Box(Modifier.fillMaxWidth().background(Ui.c.card).padding(16.dp).padding(bottom = pad.calculateBottomPadding())) { MainButton(tr("Poser sur l'écran d'accueil", "Place on the home screen"), Modifier.fillMaxWidth(), Ic.Plus, enabled = complete(f, look)) { pin(f, look) } } }
}
/** Demande au téléphone de poser ce widget, ou dit comment faire quand l'écran d'accueil ne le permet pas. */
fun pin(f: Family, l: Store.Look) { if (!Widgets.pin(Graph.app, f, l)) Nav.tell(tr("Votre écran d'accueil ne permet pas de le poser d'ici. Appuyez longuement dessus, puis Widgets, Around.", "Your home screen does not allow placing it from here. Long-press it, then Widgets, Around."), bad = true) }
fun complete(f: Family, l: Store.Look) = when (f.needs) { Family.Need.TRIP -> l.trip != null; Family.Need.STOP -> l.watch != null; Family.Need.LINE -> l.watch?.line != null; else -> true }

@Composable
fun Studio(f: Family, look: Store.Look, onChange: (Store.Look) -> Unit) { val mine by Graph.store.mine.collectAsState(); val now = rememberNow(60_000); var real by remember { mutableStateOf<Shown?>(null) }; var all by remember { mutableStateOf<List<Departure>?>(null) }; val pick by rememberUpdatedState(onChange); val current by rememberUpdatedState(look)
    LaunchedEffect(look.trip, look.watch, look.lines) { real = null; real = attempt { Widgets.load(look, f) }.getOrNull()?.takeIf { it.error == null } }
    // Les arrêts d'à côté se choisissent d'un geste, sans rien écrire.
    var near by remember { mutableStateOf<List<Pair<Place, Int>>>(emptyList()) }
    LaunchedEffect(f) { if ((f.needs == Family.Need.STOP || f.needs == Family.Need.LINE) && Graph.where.allowed) Graph.where.now(6_000)?.let { p -> near = attempt { Graph.repo.nearby(p.pt, 1_200.0, 8) }.getOrDefault(emptyList()).map { it.place to it.meters } } }
    LaunchedEffect(look.watch?.stop?.key) { val p = look.watch?.stop ?: return@LaunchedEffect; all = null; all = attempt { Graph.repo.departures(p).departures }.getOrDefault(emptyList()) }
    val modes = remember(all, look.watch?.stop?.key) { Boards.modes(Graph.open.stops.find(look.watch?.stop?.zone)?.let(Graph.open.stops::lines).orEmpty(), all.orEmpty()) }; val kinds = Boards.kinds(modes); val kind = look.watch?.let { it.kind ?: if (f == Family.BOARD) Boards.first(modes) else null }; val ways = remember(all, kind) { all?.let { l -> groups(Boards.pick(l, null, kind, System.currentTimeMillis()), System.currentTimeMillis()).map { it.line to it.toward } } }; val platforms = remember(all, kind) { Boards.platforms(all.orEmpty(), kind) }
    Column(Modifier.fillMaxSize()) {
        Shot(f, if (complete(f, look)) look else Sample.look(f, null, null).copy(look = look.look), real ?: Sample.shown(f, now), Modifier.fillMaxWidth().padding(12.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item { Ask(tr("Habillage", "Look")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Dress.entries.forEach { d -> Chip(d.label(), on = look.look == d.name) { onChange(look.copy(look = d.name)) } } } } }
            if (f.needs == Family.Need.TRIP) item { Ask(tr("Quel trajet ?", "Which trip?")) { Card { mine.trips.forEach { t -> Choice(t.title, (t.from?.name ?: tr("Ma position", "My location")) + " → " + t.to.name, look.trip?.id == t.id) { onChange(look.copy(trip = t)) } }; Item(Ic.Plus, tr("Un autre trajet", "Another trip"), tint = Ui.c.accent) { Finder.find(tr("Aller où ?", "Go where?")) { to -> Finder.find(tr("Partir d'où ?", "Leave from where?")) { from -> pick(current.copy(trip = Trip(id(), "", if (from.kind == Kind.HERE) null else from, to))) } } } } } }
            if (f.needs == Family.Need.STOP || f.needs == Family.Need.LINE) { item { Ask(tr("Quel arrêt ?", "Which stop?")) { Card { mine.watches.distinctBy { it.stop.key }.forEach { w -> Choice(w.stop.name, w.stop.detail, look.watch?.stop?.key == w.stop.key) { onChange(look.copy(watch = Watch(id(), w.stop))) } }; val beside = near.filter { a -> mine.watches.none { it.stop.key == a.first.key } }.take(4); if (look.watch != null && mine.watches.none { it.stop.key == look.watch.stop.key } && beside.none { it.first.key == look.watch.stop.key }) Choice(look.watch.stop.name, look.watch.stop.detail, true) {}; beside.forEach { (p, m) -> Choice(p.name, listOf(p.detail, Geo.words(m)).filter { it.isNotEmpty() }.joinToString(" · "), look.watch?.stop?.key == p.key) { onChange(look.copy(watch = Watch(id(), p))) } }; Item(Ic.Search, tr("Chercher un arrêt", "Find a stop"), tint = Ui.c.accent) { Finder.find(tr("Un arrêt ou une gare", "A stop or a station"), true) { p -> pick(current.copy(watch = Watch(id(), p))) } } } } }
                if (look.watch != null && f.needs == Family.Need.STOP && kinds.size > 1) item { Ask(tr("Que montrer ?", "Show what?")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { (if (f == Family.BOARD) kinds else listOf(null) + kinds).forEach { k -> Chip(k?.label() ?: tr("Tout", "All"), on = kind == k) { onChange(look.copy(watch = look.watch.copy(kind = k, line = null, toward = null, platform = null))) } } } } }
                if (look.watch != null && f.needs == Family.Need.STOP && platforms.size > 1) item { Ask(tr("Quelle voie ? (facultatif)", "Which platform? (optional)")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Chip(tr("Toutes", "All"), on = look.watch.platform == null) { onChange(look.copy(watch = look.watch.copy(platform = null))) }; platforms.take(40).forEach { v -> Chip(v, on = look.watch.platform == v) { onChange(look.copy(watch = look.watch.copy(platform = v))) } } } } }
                if (look.watch != null) item { Ask(if (f.needs == Family.Need.LINE) tr("Quelle ligne, quelle direction ?", "Which line, which direction?") else tr("Une seule ligne ? (facultatif)", "One line only? (optional)")) { if (ways == null) Ghost(80.dp) else if (ways.isEmpty()) Txt(tr("Aucun passage annoncé pour l'instant : revenez en journée pour choisir une ligne.", "Nothing announced right now: come back during the day to pick a line."), style = Ui.t.label, color = Ui.c.ink3) else Card { if (f.needs == Family.Need.STOP) Choice(tr("Toutes", "All"), null, look.watch.line == null) { onChange(look.copy(watch = look.watch.copy(line = null, toward = null))) }; ways.forEach { (l, to) -> val on = look.watch.line == l.id && look.watch.toward == to; Row(Modifier.fillMaxWidth().tap(give = 1f) { onChange(look.copy(watch = look.watch.copy(line = l.id, toward = to))) }.background(if (on) Ui.c.soft else Color.Transparent).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Badge(l, size = 26.dp); Txt(to, Modifier.weight(1f), Ui.t.strong, lines = 1); if (on) androidx.compose.material3.Icon(Ic.Check, null, Modifier.size(18.dp), Ui.c.accent) } } } } } }
            if (f.needs == Family.Need.LINES) item { Ask(tr("Quelles lignes ?", "Which lines?")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { Book.famous.forEach { l -> val on = l.id in look.lines; Box(Modifier.clip(RoundedCornerShape(12.dp)).then(if (on) Modifier.border(2.5.dp, Ui.c.ink, RoundedCornerShape(12.dp)) else Modifier).tap { onChange(look.copy(lines = if (on) look.lines - l.id else look.lines + l.id)) }.padding(5.dp)) { Badge(l, size = 30.dp) } } } } }
            item { Spacer(Modifier.height(24.dp)) }
        } } }
@Composable private fun Choice(a: String, b: String?, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).background(if (on) Ui.c.soft else Color.Transparent).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(a, style = Ui.t.strong, lines = 1); if (!b.isNullOrEmpty()) Txt(b, style = Ui.t.small, color = Ui.c.ink3, lines = 1) }; if (on) androidx.compose.material3.Icon(Ic.Check, null, Modifier.size(18.dp), Ui.c.accent) }

/** Chercher un lieu, que l'on soit dans l'application ou dans le réglage d'un widget. */
object Finder { var open: ((String, Boolean, (Place) -> Unit) -> Unit)? = null; fun find(hint: String, stops: Boolean = false, f: (Place) -> Unit) { val o = open; if (o != null) o(hint, stops, f) else Nav.search(hint, stops, here = !stops) { p -> Nav.back(); f(p) } } }
