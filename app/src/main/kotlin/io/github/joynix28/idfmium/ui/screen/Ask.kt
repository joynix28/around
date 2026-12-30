// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.system.Buzz
import io.github.joynix28.idfmium.system.Locator
import io.github.joynix28.idfmium.system.Talk
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** L'assistant. Il ne sait rien par lui-même : il interroge les mêmes services que le reste, et montre ce qu'ils répondent. */
class AskPage(start: String = "", aloud: Boolean = false) : Page() {
    private sealed interface Said; private class Me(val text: String) : Said; private class It(val text: String, val by: String = "", val bad: Boolean = false) : Said; private class Trips(val to: Place, val w: Wishes, val from: Place, val l: List<Option>) : Said; private class Board(val stop: Place, val t: Table) : Said; private class Lines(val l: List<Pair<Line, Alert?>>) : Said; private class Spots(val l: List<Place>) : Said; /** Des suites proposées sous la réponse : un toucher, sans rien écrire. */ private class Next(val l: List<Pair<String, () -> Unit>>) : Said; private class Around(val l: List<Repo.Spot>) : Said; /** Une chose que l'assistant prépare, et que la personne confirme. */ private class Offer(val title: String, val note: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val action: String, val run: () -> Unit) : Said
    private val said = mutableStateListOf<Said>(); private var text by mutableStateOf(""); private val talk = Ai.Talk(); private var job: Job? = null; private val voice by lazy { Talk(Graph.app) }
    /** Une question est en cours. */ private var busy by mutableStateOf(false); /** Rien à montrer encore : l'attente prend tout l'écran. */ private var cover by mutableStateOf(false)
    private val stages = mutableStateListOf<Stage>(); private var by by mutableStateOf(""); private var asked by mutableStateOf("")
    init { if (start.isNotBlank()) send(start, aloud); scope.launch { attempt { Graph.repo.ai.freshen() } } }

    private fun send(t: String, aloud: Boolean = false) { val q = t.trim(); if (q.isEmpty() || busy) return
        text = ""; said += Me(q); asked = q; by = ""; stages.clear(); stages += Stage("tête", tr("Je comprends votre demande", "Understanding your question"), Ic.Spark); busy = true; cover = true; val t0 = System.currentTimeMillis()
        said.removeAll { it is Next }
        job = scope.launch {
            // Une demande simple n'a pas besoin d'une IA : lue ici, la réponse est immédiate et la question ne part nulle part.
            val quick = if (talk.said.isEmpty() || !Graph.repo.ai.ready) attempt { simple(q) }.getOrNull() else null
            if (quick != null) { said += It(quick, tr("compris sur le téléphone, ", "understood on the phone, ") + seconds((System.currentTimeMillis() - t0).toInt())); follow(); busy = false; cover = false; if (aloud && Graph.store.prefs.value.voice) voice.say(quick); return@launch }
            if (!Graph.repo.ai.ready) { said += It(tr("Sans clé d'IA, je comprends un trajet (« Houilles vers Nation, demain 8 h 30, sans bus »), un arrêt (« prochain train à Houilles ») ou une ligne (« le RER A roule bien ? »). Pour le reste, une clé Groq gratuite suffit.", "Without an AI key, I understand a trip (“Houilles to Nation, tomorrow 8:30, no bus”), a stop (“next train at Houilles”) or a line (“is the RER A running well?”). For anything else, a free Groq key is enough."), bad = true); busy = false; cover = false; return@launch }
            attempt { Graph.repo.ai.talk(talk, q, ::news, ::run) }
            .onSuccess { said += It(it, by + " · " + seconds((System.currentTimeMillis() - t0).toInt())); if (Graph.store.prefs.value.buzz) Buzz.play(Graph.app, Buzz.Kind.TICK); if (aloud && Graph.store.prefs.value.voice) voice.say(it) }
            .onFailure { said += It(it.say, bad = true) }; follow(); busy = false; cover = false } }

    /** Répond sans IA quand la demande est claire et que les lieux se trouvent sans hésiter ; sinon null. */
    private suspend fun simple(q: String): String? { val now = System.currentTimeMillis(); fun call(name: String, vararg p: Pair<String, String>) = Ai.Call(name, kotlinx.serialization.json.JsonObject(p.associate { it.first to kotlinx.serialization.json.JsonPrimitive(it.second) }))
        fun sure(asked: String?, p: Place?) = asked == null || p != null && (p.kind != Kind.STOP || Words.alike(p.name, asked) > 0.55 || Words.plain(p.name + " " + p.detail).contains(Words.plain(asked)))
        when (val w = Want.read(q, now)) { null -> return null
            is Want.Go -> { val from = place(w.trip.from); val to = place(w.trip.to); if (to == null || !sure(w.trip.to, to) || w.trip.from != null && (from == null || !sure(w.trip.from, from))) return null
                if (from == null) return tr("Je ne sais pas où vous êtes. Autorisez la position, ou écrivez « de tel endroit vers ${to.name} ».", "I do not know where you are. Allow location, or write “from somewhere to ${to.name}”.")
                val mine = Graph.store.mine.value.wishes; return plan(from, to, mine.copy(at = w.trip.at, arrive = w.trip.arrive, avoid = mine.avoid + w.avoid, lessWalk = mine.lessWalk || w.lessWalk)) }
            is Want.Next -> { val p = if (w.stop.isEmpty()) null else place(w.stop) ?: return null; if (w.stop.isNotEmpty() && !sure(w.stop, p)) return null
                val out = run(call("next_departures", *listOfNotNull("stop" to (if (w.stop.isEmpty()) "HERE" else w.stop), w.line?.let { "line" to it }).toTypedArray())); if (out.startsWith("error")) return null; val b = said.lastOrNull() as? Board ?: return null
                val d = b.t.departures.firstOrNull { !it.cancelled } ?: return tr("Aucun passage annoncé à ${b.stop.name} pour l'instant.", "No departure announced at ${b.stop.name} right now."); val m = Times.left(d.time, now)
                return Words.cap(d.line.words()) + tr(" vers ", " towards ") + d.toward + (if (m <= 0) tr(" arrive maintenant", " is coming now") else if (m < 60) tr(" dans $m min", " in $m min") else tr(" à ", " at ") + d.hm) + (d.platform?.let { ", " + quay(d.line, it) } ?: "") + (if (d.late >= 2) tr(", ${d.late} min de retard", ", ${d.late} min late") else "") + (if (d.live) "." else tr(", d'après la fiche horaire.", ", from the timetable.")) }
            is Want.State -> { val l = Book.search(w.line).firstOrNull() ?: return null; val t = Graph.repo.traffic(only = listOf(l)); val a = state(t, l.id, now); show(Lines(listOf(l to a))); return Words.cap(l.words()) + if (troubled(a)) " : " + a!!.title.trimEnd('.') + "." else tr(" roule normalement.", " is running normally.") }
        } }

    /** Cherche, montre, et dit l'essentiel en une phrase. */
    private suspend fun plan(from: Place, to: Place, w: Wishes): String { val r = Graph.repo.plan(from, to, w); if (r.options.isEmpty()) return tr("Aucun trajet trouvé.", "No trip found."); show(Trips(to, w, from, r.options.take(3))); val j = r.options.first().first; val now = System.currentTimeMillis(); val m = Times.left(j.start, now); val first = j.rides.firstOrNull()
        return tr("Partez ", "Leave ") + (if (m <= 1) tr("maintenant", "now") else if (m < 60) tr("dans $m min", "in $m min") else (if (Times.day(j.start, j.clock) == Times.day(now, j.clock)) "" else Times.dayLabel(j.start, now, j.clock) + " ") + tr("à ", "at ") + j.leaves) + (if (first == null) tr(", à pied", ", on foot") else " : " + j.rides.joinToString(tr(" puis ", " then ")) { it.line!!.words() }) + tr(", arrivée à ", ", arriving at ") + j.reaches + "." + (first?.board?.let { tr(" Montez ", " Board ") + it.words() + "." } ?: "") + if (j.cancelled) tr(" Attention, un véhicule est supprimé.", " Careful, a vehicle is cancelled.") else "" }

    /** Ce que l'on demande d'habitude après un trajet. */
    private fun follow() { val x = said.lastOrNull { it is Trips } as? Trips ?: return; if (said.lastIndexOf(x) < said.lastIndex - 3) return; val used = x.l.flatMap { it.first.rides }.map { it.mode }.toSet()
        fun again(label: String, from: Place, to: Place, w: Wishes) = label to { if (!busy) { said.removeAll { it is Next }; said += Me(label); busy = true; job = scope.launch { attempt { plan(from, to, w) }.onSuccess { said += It(it) }.onFailure { said += It(it.say, bad = true) }; follow(); busy = false } }; Unit }
        said += Next(listOfNotNull(
            again(tr("Le retour", "The way back"), x.to, x.from, x.w.copy(at = null, arrive = false)), again(tr("Plus tard", "Later"), x.from, x.to, x.w.copy(at = x.l.maxOf { it.first.start } + 60_000, arrive = false)),
            if (!x.w.lessWalk && x.l.any { it.first.walk > 5 }) again(tr("Moins de marche", "Less walking"), x.from, x.to, x.w.copy(lessWalk = true)) else null,
            listOf(Mode.BUS to tr("Sans bus", "No bus"), Mode.METRO to tr("Sans métro", "No metro"), Mode.RER to tr("Sans RER", "No RER")).firstOrNull { it.first in used && it.first !in x.w.avoid }?.let { (m, n) -> again(n, x.from, x.to, x.w.copy(avoid = x.w.avoid + m + if (m == Mode.BUS) setOf(Mode.NIGHT) else emptySet())) },
            tr("Me prévenir", "Tell me") to { val j = x.l.first().first; Nav.open(AlarmPage(Trip(id(), "", if (x.from.kind == Kind.HERE) null else x.from, Nav.fixed(x.to), x.w.copy(at = null, arrive = false)), null, j.start.paris().let { it.hour * 60 + it.minute })) })) }
    private fun stop() { job?.cancel(); busy = false; cover = false; if (said.lastOrNull() is Me) { said.removeAt(said.lastIndex); text = asked } }

    // --- Ce qui se passe, dit au moment où cela se passe

    private fun mark(id: String, ok: Boolean, text: String? = null) { val i = stages.indexOfFirst { it.id == id }; if (i >= 0) stages[i] = stages[i].let { Stage(it.id, text ?: it.text, it.icon, ok) } }
    private fun news(n: Ai.News) { when (n) {
        is Ai.News.Ask -> { by = n.service; if (n.more) stages += Stage("+${stages.size}", tr("C'est long : je demande aussi à ${n.service}", "This is slow: asking ${n.service} too"), Ic.Bolt) else if (stages.none { it.ok == null }) stages += Stage("fin${stages.size}", tr("Je prépare la réponse", "Preparing the answer"), Ic.Spark) }
        is Ai.News.Miss -> { stages.add(stages.indexOfLast { it.ok != null } + 1, Stage("x${stages.size}", n.service + " : " + when (n.why.kind) { Fault.Kind.QUOTA -> tr("limite atteinte", "limit reached"); Fault.Kind.CREDIT -> tr("plus de crédit", "no credit left"); Fault.Kind.KEY -> tr("clé refusée", "key refused"); Fault.Kind.SLOW -> tr("pas de réponse", "no answer"); Fault.Kind.OFFLINE -> tr("pas de connexion", "no connection"); else -> tr("saturé, je passe au suivant", "overloaded, trying the next one") }, Ic.Warn, false)) }
        is Ai.News.Work -> { stages.filter { it.ok == null }.forEach { if (it.id == "tête" || it.id.startsWith("fin") || it.id.startsWith("+")) mark(it.id, true) }; val a = n.call.args; fun x(k: String) = a.str(k)?.let { when (it.uppercase()) { "HOME" -> tr("la maison", "home"); "WORK" -> tr("le travail", "work"); "HERE" -> tr("ici", "here"); else -> it } }.orEmpty().take(40)
            stages += when (n.call.name) { "plan_trip" -> Stage(n.call.id, tr("Je cherche les trajets vers ", "Looking for trips to ") + x("to"), Ic.Route); "next_departures" -> Stage(n.call.id, tr("Je regarde les passages à ", "Checking departures at ") + x("stop"), Ic.ClockFill); "nearby" -> Stage(n.call.id, tr("Je regarde autour de vous", "Looking around you"), Ic.Locate); "watch_trip" -> Stage(n.call.id, tr("Je prépare l'alerte vers ", "Preparing the alert to ") + x("to"), Ic.AlarmFill); "open_screen" -> Stage(n.call.id, tr("Je trouve le bon écran", "Finding the right screen"), Ic.Search); "line_status" -> Stage(n.call.id, if (x("line").isEmpty()) tr("Je vérifie le trafic", "Checking traffic") else tr("Je vérifie la ligne ", "Checking line ") + x("line"), Ic.PulseFill); else -> Stage(n.call.id, tr("Je cherche ", "Looking for ") + x("text"), Ic.Search) } }
        is Ai.News.Done -> mark(n.call.id, n.ok)
    } }

    // --- Les outils

    /** Un résultat à montrer : l'attente s'efface, la phrase de l'assistant arrivera dessous. */
    private fun show(s: Said) { said += s; cover = false }

    private suspend fun place(s: String?): Place? { val t = s?.trim().orEmpty(); val m = Graph.store.mine.value
        if (t.isEmpty() || t.equals("HERE", true)) return Graph.where.now()?.let { Locator.place(it.pt) }
        if (t.equals("HOME", true)) return m.home; if (t.equals("WORK", true)) return m.work
        return attempt { Graph.repo.best(t, Graph.where.fresh(1_800_000)?.pt, m) }.getOrNull() }

    private suspend fun run(c: Ai.Call): String { val a = c.args; val now = System.currentTimeMillis()
        return when (c.name) {
            "plan_trip" -> {
                val to = place(a.str("to")) ?: return "error: destination not found, or no address saved for it"; val from = place(a.str("from")) ?: return "error: start not found; location may be off, ask where they start from"
                val day = a.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }; val time = a.str("time")?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() }; val at = if (day == null && time == null) null else ((day ?: Times.day(now)).atTime(time ?: LocalTime.of(8, 0)).atZone(PARIS).toInstant().toEpochMilli()).let { if (day == null && it < now - 3_600_000) it + 86_400_000 else it }
                val w = Graph.store.mine.value.wishes.copy(at = at, arrive = a.yes("arrive"), lessWalk = a.yes("less_walk") || Graph.store.mine.value.wishes.lessWalk, avoid = a.str("avoid").orEmpty().split(',').mapNotNull { n -> Mode.entries.firstOrNull { it.name == n.trim().uppercase() } }.toSet() + Graph.store.mine.value.wishes.avoid)
                val r = Graph.repo.plan(from, to, w); mark(c.id, true, count(r.options.size, "trajet trouvé", "trip found", "trajets trouvés", "trips found") + tr(" vers ", " to ") + to.name); show(Trips(to, w, from, r.options.take(3)))
                "from ${from.name} to ${to.name} (${to.detail}):\n" + r.options.take(3).joinToString("\n") { o -> val j = o.first; "leave ${j.leaves}, arrive ${j.reaches}, ${j.minutes} min, walk ${j.walk} min, ${j.changes} changes, live=${j.live}, cancelled=${j.cancelled}: " + j.rides.joinToString(" then ") { "${it.line!!.words()} from ${it.from.name} at ${it.leaves}" + (it.from.platform?.let { p -> " platform $p" } ?: "") + (it.board?.let { b -> ", board " + when (b.zone) { io.github.joynix28.idfmium.core.Board.Zone.FRONT -> "at the front"; io.github.joynix28.idfmium.core.Board.Zone.MIDDLE -> "in the middle"; else -> "at the back" } } ?: "") + " to ${it.to.name}" + (it.exit?.let { e -> " exit ${e.words()}" } ?: "") } + j.alerts().filter { it.level <= Level.WORKS }.take(2).joinToString("") { " ! " + it.title } } }
            "next_departures" -> { val p = place(a.str("stop")).let { x -> if (x != null && x.kind != Kind.STOP) attempt { Graph.repo.nearby(x.pt) }.getOrNull()?.firstOrNull()?.place else x } ?: return "error: stop not found"; val t = Graph.repo.departures(p); val l = a.str("line")?.let { q -> Book.search(q).firstOrNull() }; val d = t.departures.filter { (l == null || it.line.id == l.id) && it.time > now - 20_000 }; show(Board(p, t.copy(departures = d))); "${p.name}:\n" + d.take(12).joinToString("\n") { "${it.line.words()} to ${it.toward} at ${it.hm} (${Times.left(it.time, now)} min) live=${it.live} cancelled=${it.cancelled} late=${it.late}" + (it.platform?.let { x -> " platform $x" } ?: "") } }
            "line_status" -> { val one = a.str("line")?.takeIf { it.isNotBlank() }?.let { Book.search(it).take(1) }; val t = Graph.repo.traffic(only = one); val l = one ?: Graph.store.mine.value.lines.mapNotNull { Book[it] }.ifEmpty { Book.famous.filter { x -> troubled(state(t, x.id, now)) } }; if (l.isEmpty()) return "no disruption on metro, RER, train and tram"; show(Lines(l.map { it to state(t, it.id, now) })); l.joinToString("\n") { x -> x.words() + ": " + (t.by[x.id].orEmpty().filter { it.active(now) && it.level != Level.LIFT }.take(4).joinToString(" / ") { "${it.level} ${it.title}. ${it.text.take(240)}" }.ifEmpty { "normal" }) } }
            "find_place" -> { val near = Graph.where.fresh(1_800_000)?.pt; val q = a.str("text").orEmpty()
                // Les annuaires publics d'abord : une seconde de gagnée quand ils savent.
                val l = Graph.repo.rank(q, attempt { Open.search(q, near) }.getOrDefault(emptyList()) + attempt { Places.addresses(q, near) }.getOrDefault(emptyList()) + attempt { Places.firms(q) }.getOrDefault(emptyList()), near).take(4).ifEmpty { attempt { Graph.repo.ai.find(q, near) }.getOrDefault(emptyList()) }
                if (l.isEmpty()) return "nothing found"; show(Spots(l)); l.joinToString("\n") { "${it.name}, ${it.detail}" + (near?.let { n -> " (" + Geo.words(Geo.meters(n, it.pt).toInt()) + ")" } ?: "") } }
            "nearby" -> { val p = place(a.str("place")) ?: return "error: location off, ask where the person is"; val l = attempt { Graph.repo.nearby(p.pt) }.getOrThrow().take(4); if (l.isEmpty()) return "no stop within walking distance"; val full = l.map { s -> if (s.table != null) s else attempt { Graph.repo.departures(s.place, 25_000) }.getOrNull()?.let { Repo.Spot(s.place, s.meters, it) } ?: s }; show(Around(full))
                full.joinToString("\n") { s -> "${s.place.name}, ${s.meters} m: " + groups(s.table?.departures.orEmpty(), now).take(6).joinToString("; ") { g -> "${g.line.words()} to ${g.toward} in ${g.next.take(2).joinToString(" and ") { Times.left(it.time, now).toString() }} min" } } }
            "watch_trip" -> { val to = place(a.str("to")) ?: return "error: destination not found"; val from = a.str("from")?.takeIf { it.isNotBlank() && !it.equals("HERE", true) }?.let { place(it) ?: return "error: start not found" }; val at = a.str("time")?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() } ?: return "error: ask at what time they leave or must arrive"; val on = a.str("days").orEmpty().filter { it in '1'..'7' }.map { it - '0' }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }
                val t = Trip(id(), "", from, Nav.fixed(to), Graph.store.mine.value.wishes.copy(at = null, arrive = false)); show(Offer((from?.name ?: tr("Ma position", "My location")) + " → " + to.name, days(on) + ", " + (if (a.yes("arrive")) tr("arriver avant ", "arrive before ") else tr("vers ", "around ")) + hour(at.hour * 60 + at.minute), Ic.AlarmFill, tr("Régler et activer", "Set up and turn on")) { Nav.open(AlarmPage(t, Alarm(id(), t, on, at.hour * 60 + at.minute, a.yes("arrive")), at.hour * 60 + at.minute)) }); "prepared; the person confirms on the card, nothing is active yet" }
            "open_screen" -> { val s = a.str("screen").orEmpty().uppercase(); fun o(t: String, n: String, i: androidx.compose.ui.graphics.vector.ImageVector, f: () -> Unit) = Offer(t, n, i, tr("Ouvrir", "Open"), f)
                val x = when (s) { "MAPS" -> o(tr("Plans officiels", "Official maps"), tr("Métro, RER, nuit, quartier", "Metro, RER, night, area"), Ic.MapFill) { Nav.open(PapersPage()) }; "COVERAGE" -> o(tr("Où ça marche", "Where it works"), tr("Régions, réseaux, pays", "Regions, networks, countries"), Ic.Globe) { Nav.open(CoverPage()) }; "WIDGETS" -> o("Widgets", tr("Pour l'écran d'accueil", "For the home screen"), Ic.Widgets) { Nav.open(WidgetsPage()) }; "ALERTS" -> o(tr("Trajets surveillés", "Watched trips"), tr("Prévenu avant de partir", "Told before you leave"), Ic.AlarmFill) { Nav.open(AlarmsPage()) }; "KEYS" -> o(tr("Clés d'accès", "Access keys"), tr("Horaires en direct et IA", "Live times and AI"), Ic.KeyFill) { Nav.open(KeysPage()) }; "DISPLAY" -> o(tr("Affichage", "Display"), tr("Thème, taille du texte, mode simple", "Theme, text size, simple mode"), Ic.Palette) { Nav.open(LookPage()) }; "GUIDANCE" -> o(tr("Guidage", "Guidance"), tr("Voix, vibrations, écran", "Voice, vibration, screen"), Ic.Here) { Nav.open(GuidePage()) }; "TRAFFIC" -> o(tr("Trafic", "Traffic"), tr("Toutes les lignes", "Every line"), Ic.PulseFill) { Nav.tab(2) }; else -> return "error: unknown screen" }; show(x); "a button to open it is shown" }
            else -> "error: unknown tool"
        } }

    override fun step(): Boolean { if (busy) { stop(); return true }; return false }
    override fun leave() { runCatching { voice.close() }; super.leave() }

    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(10_000); val list = rememberLazyListState(); val keys = LocalSoftwareKeyboardController.current; val mine by Graph.store.mine.collectAsState()
        LaunchedEffect(said.size, busy) { if (said.isNotEmpty()) list.animateScrollToItem(said.size) }; LaunchedEffect(cover) { if (cover) keys?.hide() }
        // Écran sombre : l'heure et la batterie restent lisibles.
        val view = LocalView.current; val dark = Ui.c.dark; DisposableEffect(cover, dark) { val w = (view.context as? Activity)?.window; if (w != null) WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark && !cover; isAppearanceLightNavigationBars = !dark && !cover }; onDispose { if (w != null) WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } } }
        val colors = remember(mine.lines) { (mine.lines.mapNotNull { Book[it] } + Book.famous.filter { it.mode.heavy } + Book.famous).distinctBy { it.color }.take(5).map { it.color.color() } }
        Box(Modifier.fillMaxSize().background(Ui.c.bg)) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Back, tr("Retour", "Back")) { Nav.back() }; Txt(tr("Assistant", "Assistant"), Modifier.weight(1f).padding(start = 6.dp), Ui.t.head); IconButton(Ic.SettingsFill, tr("Clés et modèles", "Keys and models"), tint = Ui.c.ink3) { Nav.open(KeysPage(Services.GROQ.id)) }; if (said.isNotEmpty() && !busy) IconButton(Ic.Trash, tr("Effacer la conversation", "Clear the conversation"), tint = Ui.c.ink3) { said.clear(); talk.clear() } }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (said.isEmpty()) item { Column(Modifier.padding(8.dp), Arrangement.spacedBy(10.dp)) { Txt(tr("Dites où vous allez, comme à quelqu'un.", "Say where you are going, as you would to someone."), Modifier.padding(vertical = 10.dp), Ui.t.title); if (!Graph.repo.ai.ready) Card { Item(Ic.Spark, tr("Ajouter une IA, gratuitement", "Add an AI, for free"), note = tr("Une clé Groq se crée en une minute. Sans elle, l'assistant comprend déjà un trajet écrit simplement.", "A Groq key takes a minute. Without it, the assistant already understands a trip written simply."), tint = Ui.c.accent) { Nav.open(KeysPage(Services.GROQ.id)) } }; for (x in examples(mine)) Row(Modifier.fillMaxWidth().clip(Soft).background(Ui.c.card).tap { send(x) }.padding(16.dp)) { Txt(x, style = Ui.t.strong) }; Txt(tr("Votre question et les horaires trouvés partent chez l'IA qui répond. Les horaires viennent toujours des transports, jamais de l'IA.", "Your question and the times found go to the AI that answers. Times always come from the transport services, never from the AI."), Modifier.padding(top = 8.dp), Ui.t.small, Ui.c.ink3) } }
                    itemsIndexed(said) { _, m -> when (m) {
                        is Me -> Row(Modifier.fillMaxWidth(), Arrangement.End) { Box(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Ui.c.accent).padding(horizontal = 15.dp, vertical = 11.dp)) { Txt(m.text, style = Ui.t.strong, color = Ui.c.onAccent) } }
                        is It -> Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp)) { Icon(if (m.bad) Ic.Warn else Ic.Spark, null, Modifier.padding(top = 2.dp).size(18.dp), if (m.bad) Ui.c.late else Ui.c.accent); Column(Modifier.weight(1f)) { Txt(m.text, style = Ui.t.strong); if (m.by.isNotEmpty()) Txt(m.by, Modifier.padding(top = 3.dp), Ui.t.small, Ui.c.ink3); if (m.bad) Txt(tr("Voir mes clés d'IA", "See my AI keys"), Modifier.tap { Nav.open(KeysPage(Services.GROQ.id)) }.padding(vertical = 8.dp), Ui.t.strong, Ui.c.accent) } }
                        is Trips -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { m.l.forEachIndexed { i, o -> OptionCard(o, now, i == 0, planned = m.w.at != null) { j -> Nav.open(DetailPage(j, m.to, m.w, null)) } } }
                        is Board -> StopCard(m.stop, null, StopNow(m.t, false), now) { Nav.open(StopPage(m.stop)) }
                        is Lines -> Card { m.l.forEachIndexed { i, (l, a) -> if (i > 0) Rule(60.dp); Row(Modifier.fillMaxWidth().tap { Nav.open(LinePage(l)) }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Badge(l, size = 30.dp); Txt(if (troubled(a)) a!!.title else tr("Trafic normal", "Normal service"), Modifier.weight(1f), Ui.t.label, if (troubled(a)) a!!.level.tint() else Ui.c.live, 2) } } }
                        is Next -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) { m.l.forEachIndexed { i, (t, f) -> Chip(t, Modifier.arrive(i)) { f() } } }
                        is Around -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { m.l.forEach { x -> StopCard(x.place, x.meters, StopNow(x.table, false), now) { Nav.open(StopPage(x.place)) } } }
                        is Offer -> Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tile(m.icon, Ui.c.accent.let { if (Ui.c.dark) Color(0xFF2B6BE0) else it }, size = 40.dp); Column(Modifier.weight(1f)) { Txt(m.title, style = Ui.t.item); Txt(m.note, style = Ui.t.label, color = Ui.c.ink3) } }; MainButton(m.action, Modifier.fillMaxWidth(), onClick = m.run) } }
                        is Spots -> Card { val near = Graph.where.fresh(1_800_000)?.pt; m.l.forEachIndexed { i, p -> if (i > 0) Rule(66.dp); PlaceRow(p, "", near, null) { Nav.go(p) } } }
                    } }
                    if (busy && !cover) item { Row(Modifier.padding(8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Spinner(); Txt(tr("$by écrit sa réponse", "$by is writing"), style = Ui.t.label, color = Ui.c.ink3) } }
                }
                Row(Modifier.fillMaxWidth().background(Ui.c.card).above().padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Ui.c.sunk).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 14.dp), Alignment.CenterStart) { if (text.isEmpty()) Txt(tr("Votre question", "Your question"), style = Ui.t.strong, color = Ui.c.ink3); BasicTextField(text, { text = it }, Modifier.fillMaxWidth(), textStyle = Ui.t.strong.copy(color = Ui.c.ink), maxLines = 4, cursorBrush = SolidColor(Ui.c.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(text) })) }; IconButton(if (text.isBlank()) Ic.Mic else Ic.Send, if (text.isBlank()) tr("Dicter", "Dictate") else tr("Envoyer", "Send"), tint = Ui.c.onAccent, back = Ui.c.accent, size = 52.dp, enabled = !busy) { if (text.isBlank()) Phone.listen { send(it, true) } else send(text) } }
            }
            AnimatedVisibility(cover, Modifier.fillMaxSize(), fadeIn(tween(220)), fadeOut(tween(260))) { WaitView(WaitState(asked, stages.toList(), by, colors), pad) { stop() } }
        } }

    /** Des exemples avec les lieux de la personne, quand elle en a. */
    private fun examples(m: Mine): List<String> { val stop = (m.watches.map { it.stop } + m.recents.filter { it.kind == Kind.STOP }).firstOrNull()?.name ?: Graph.repo.big.first().name; val line = (m.lines.mapNotNull { Book[it] } + Book.famous.filter { it.mode == Mode.RER }).firstOrNull()?.words() ?: "RER A"; val to = m.recents.firstOrNull { it.name != stop }?.name ?: Graph.repo.big[3].name
        return listOf(tr("Je dois être à $to demain à 9 h, sans bus", "I need to be at $to at 9 tomorrow, no bus"), tr("Quand passe le prochain train à $stop ?", "When is the next train at $stop?"), tr("Le $line roule bien ?", "Is the $line running well?"), tr("Trouve une pharmacie près de chez moi", "Find a pharmacy near my home")) }
}
