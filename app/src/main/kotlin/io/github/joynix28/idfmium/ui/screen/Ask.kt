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
    private sealed interface Said; private class Me(val text: String) : Said; private class It(val text: String, val by: String = "", val bad: Boolean = false) : Said; private class Trips(val to: Place, val w: Wishes, val from: Place, val l: List<Option>) : Said; private class Board(val stop: Place, val t: Table) : Said; private class Lines(val l: List<Pair<Line, Alert?>>) : Said; private class Spots(val l: List<Place>) : Said
    private val said = mutableStateListOf<Said>(); private var text by mutableStateOf(""); private val talk = Ai.Talk(); private var job: Job? = null; private val voice by lazy { Talk(Graph.app) }
    /** Une question est en cours. */ private var busy by mutableStateOf(false); /** Rien à montrer encore : l'attente prend tout l'écran. */ private var cover by mutableStateOf(false)
    private val stages = mutableStateListOf<Stage>(); private var by by mutableStateOf(""); private var asked by mutableStateOf("")
    init { if (start.isNotBlank()) send(start, aloud) }

    private fun send(t: String, aloud: Boolean = false) { val q = t.trim(); if (q.isEmpty() || busy) return
        text = ""; said += Me(q); asked = q; by = ""; stages.clear(); stages += Stage("tête", tr("Je comprends votre demande", "Understanding your question"), Ic.Spark); busy = true; cover = true; val t0 = System.currentTimeMillis()
        job = scope.launch { attempt { Graph.repo.ai.talk(talk, q, ::news, ::run) }
            .onSuccess { said += It(it, by + " · " + seconds((System.currentTimeMillis() - t0).toInt())); if (Graph.store.prefs.value.buzz) Buzz.play(Graph.app, Buzz.Kind.TICK); if (aloud && Graph.store.prefs.value.voice) voice.say(it) }
            .onFailure { said += It(it.say, bad = true) }; busy = false; cover = false } }
    private fun stop() { job?.cancel(); busy = false; cover = false; if (said.lastOrNull() is Me) { said.removeAt(said.lastIndex); text = asked } }

    // --- Ce qui se passe, dit au moment où cela se passe

    private fun mark(id: String, ok: Boolean, text: String? = null) { val i = stages.indexOfFirst { it.id == id }; if (i >= 0) stages[i] = stages[i].let { Stage(it.id, text ?: it.text, it.icon, ok) } }
    private fun news(n: Ai.News) { when (n) {
        is Ai.News.Ask -> { by = n.service; if (n.more) stages += Stage("+${stages.size}", tr("C'est long : je demande aussi à ${n.service}", "This is slow: asking ${n.service} too"), Ic.Bolt) else if (stages.none { it.ok == null }) stages += Stage("fin${stages.size}", tr("Je prépare la réponse", "Preparing the answer"), Ic.Spark) }
        is Ai.News.Miss -> { stages.add(stages.indexOfLast { it.ok != null } + 1, Stage("x${stages.size}", n.service + " : " + when (n.why.kind) { Fault.Kind.QUOTA -> tr("limite atteinte", "limit reached"); Fault.Kind.CREDIT -> tr("plus de crédit", "no credit left"); Fault.Kind.KEY -> tr("clé refusée", "key refused"); Fault.Kind.SLOW -> tr("pas de réponse", "no answer"); Fault.Kind.OFFLINE -> tr("pas de connexion", "no connection"); else -> tr("saturé, je passe au suivant", "overloaded, trying the next one") }, Ic.Warn, false)) }
        is Ai.News.Work -> { stages.filter { it.ok == null }.forEach { if (it.id == "tête" || it.id.startsWith("fin") || it.id.startsWith("+")) mark(it.id, true) }; val a = n.call.args; fun x(k: String) = a.str(k)?.let { when (it.uppercase()) { "HOME" -> tr("la maison", "home"); "WORK" -> tr("le travail", "work"); "HERE" -> tr("ici", "here"); else -> it } }.orEmpty().take(40)
            stages += when (n.call.name) { "plan_trip" -> Stage(n.call.id, tr("Je cherche les trajets vers ", "Looking for trips to ") + x("to"), Ic.Route); "next_departures" -> Stage(n.call.id, tr("Je regarde les passages à ", "Checking departures at ") + x("stop"), Ic.ClockFill); "line_status" -> Stage(n.call.id, if (x("line").isEmpty()) tr("Je vérifie le trafic", "Checking traffic") else tr("Je vérifie la ligne ", "Checking line ") + x("line"), Ic.PulseFill); else -> Stage(n.call.id, tr("Je cherche ", "Looking for ") + x("text"), Ic.Search) } }
        is Ai.News.Done -> mark(n.call.id, n.ok)
    } }

    // --- Les outils

    /** Un résultat à montrer : l'attente s'efface, la phrase de l'assistant arrivera dessous. */
    private fun show(s: Said) { said += s; cover = false }

    private suspend fun place(s: String?): Place? { val t = s?.trim().orEmpty(); val m = Graph.store.mine.value
        if (t.isEmpty() || t.equals("HERE", true)) return Graph.where.now()?.let { Locator.place(it.pt) }
        if (t.equals("HOME", true)) return m.home; if (t.equals("WORK", true)) return m.work
        m.places.firstOrNull { Words.alike(it.name, t) > 0.85 }?.let { return it }
        val near = Graph.where.fresh(1_800_000)?.pt; val stop = Graph.open.stops.search(t, near, 1, m.known.mapNotNull { it.zone }.toSet()).firstOrNull(); val digits = t.any(Char::isDigit)
        if (stop != null && stop.score > 1.4f && !digits) return Graph.open.stops.place(stop.row)
        return (attempt { Graph.repo.rank(t, Places.addresses(t, near) + Open.search(t, near), near) }.getOrDefault(emptyList())).firstOrNull() ?: stop?.let { Graph.open.stops.place(it.row) } ?: attempt { Places.firms(t).firstOrNull() }.getOrNull() }

    private suspend fun run(c: Ai.Call): String { val a = c.args; val now = System.currentTimeMillis()
        return when (c.name) {
            "plan_trip" -> {
                val to = place(a.str("to")) ?: return "error: destination not found, or no address saved for it"; val from = place(a.str("from")) ?: return "error: start not found; location may be off, ask where they start from"
                val day = a.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }; val time = a.str("time")?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() }; val at = if (day == null && time == null) null else ((day ?: Times.day(now)).atTime(time ?: LocalTime.of(8, 0)).atZone(PARIS).toInstant().toEpochMilli()).let { if (day == null && it < now - 3_600_000) it + 86_400_000 else it }
                val w = Graph.store.mine.value.wishes.copy(at = at, arrive = a.yes("arrive"), lessWalk = a.yes("less_walk") || Graph.store.mine.value.wishes.lessWalk, avoid = a.str("avoid").orEmpty().split(',').mapNotNull { n -> Mode.entries.firstOrNull { it.name == n.trim().uppercase() } }.toSet() + Graph.store.mine.value.wishes.avoid)
                val r = Graph.repo.plan(from, to, w); mark(c.id, true, count(r.options.size, "trajet trouvé", "trip found", "trajets trouvés", "trips found") + tr(" vers ", " to ") + to.name); show(Trips(to, w, from, r.options.take(3)))
                "from ${from.name} to ${to.name} (${to.detail}):\n" + r.options.take(3).joinToString("\n") { o -> val j = o.first; "leave ${Times.hm(j.start)}, arrive ${Times.hm(j.end)}, ${j.minutes} min, walk ${j.walk} min, ${j.changes} changes, live=${j.live}, cancelled=${j.cancelled}: " + j.rides.joinToString(" then ") { "${it.line!!.words()} from ${it.from.name} at ${Times.hm(it.start)}" + (it.from.platform?.let { p -> " platform $p" } ?: "") + (it.board?.let { b -> ", board " + when (b.zone) { io.github.joynix28.idfmium.core.Board.Zone.FRONT -> "at the front"; io.github.joynix28.idfmium.core.Board.Zone.MIDDLE -> "in the middle"; else -> "at the back" } } ?: "") + " to ${it.to.name}" + (it.exit?.let { e -> " exit ${e.words()}" } ?: "") } + j.alerts().filter { it.level <= Level.WORKS }.take(2).joinToString("") { " ! " + it.title } } }
            "next_departures" -> { val p = place(a.str("stop")).let { x -> if (x != null && x.kind != Kind.STOP) Graph.repo.around(x.pt).firstOrNull()?.first else x } ?: return "error: stop not found"; val t = Graph.repo.departures(p); val l = a.str("line")?.let { q -> Book.search(q).firstOrNull() }; val d = t.departures.filter { (l == null || it.line.id == l.id) && it.time > now - 20_000 }; show(Board(p, t.copy(departures = d))); "${p.name}:\n" + d.take(12).joinToString("\n") { "${it.line.words()} to ${it.toward} at ${Times.hm(it.time)} (${Times.left(it.time, now)} min) live=${it.live} cancelled=${it.cancelled} late=${it.late}" + (it.platform?.let { x -> " platform $x" } ?: "") } }
            "line_status" -> { val t = Graph.repo.traffic(); val l = a.str("line")?.takeIf { it.isNotBlank() }?.let { Book.search(it).take(1) } ?: Graph.store.mine.value.lines.mapNotNull { Book[it] }.ifEmpty { Book.famous.filter { x -> troubled(state(t, x.id, now)) } }; if (l.isEmpty()) return "no disruption on metro, RER, train and tram"; show(Lines(l.map { it to state(t, it.id, now) })); l.joinToString("\n") { x -> x.words() + ": " + (t.by[x.id].orEmpty().filter { it.active(now) && it.level != Level.LIFT }.take(4).joinToString(" / ") { "${it.level} ${it.title}. ${it.text.take(240)}" }.ifEmpty { "normal" }) } }
            "find_place" -> { val near = Graph.where.fresh(1_800_000)?.pt; val q = a.str("text").orEmpty()
                // Les annuaires publics d'abord : une seconde de gagnée quand ils savent.
                val l = Graph.repo.rank(q, attempt { Open.search(q, near) }.getOrDefault(emptyList()) + attempt { Places.addresses(q, near) }.getOrDefault(emptyList()) + attempt { Places.firms(q) }.getOrDefault(emptyList()), near).take(4).ifEmpty { attempt { Graph.repo.ai.find(q, near) }.getOrDefault(emptyList()) }
                if (l.isEmpty()) return "nothing found"; show(Spots(l)); l.joinToString("\n") { "${it.name}, ${it.detail}" + (near?.let { n -> " (" + Geo.words(Geo.meters(n, it.pt).toInt()) + ")" } ?: "") } }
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
                    if (said.isEmpty()) item { Column(Modifier.padding(8.dp), Arrangement.spacedBy(10.dp)) { Txt(tr("Dites où vous allez, comme à quelqu'un.", "Say where you are going, as you would to someone."), Modifier.padding(vertical = 10.dp), Ui.t.title); for (x in examples(mine)) Row(Modifier.fillMaxWidth().clip(Soft).background(Ui.c.card).tap { send(x) }.padding(16.dp)) { Txt(x, style = Ui.t.strong) }; Txt(tr("Votre question et les horaires trouvés partent chez l'IA qui répond. Les horaires viennent toujours des transports, jamais de l'IA.", "Your question and the times found go to the AI that answers. Times always come from the transport services, never from the AI."), Modifier.padding(top = 8.dp), Ui.t.small, Ui.c.ink3) } }
                    itemsIndexed(said) { _, m -> when (m) {
                        is Me -> Row(Modifier.fillMaxWidth(), Arrangement.End) { Box(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(Ui.c.accent).padding(horizontal = 15.dp, vertical = 11.dp)) { Txt(m.text, style = Ui.t.strong, color = Ui.c.onAccent) } }
                        is It -> Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp)) { Icon(if (m.bad) Ic.Warn else Ic.Spark, null, Modifier.padding(top = 2.dp).size(18.dp), if (m.bad) Ui.c.late else Ui.c.accent); Column(Modifier.weight(1f)) { Txt(m.text, style = Ui.t.strong); if (m.by.isNotEmpty()) Txt(m.by, Modifier.padding(top = 3.dp), Ui.t.small, Ui.c.ink3); if (m.bad) Txt(tr("Voir mes clés d'IA", "See my AI keys"), Modifier.tap { Nav.open(KeysPage(Services.GROQ.id)) }.padding(vertical = 8.dp), Ui.t.strong, Ui.c.accent) } }
                        is Trips -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { m.l.forEachIndexed { i, o -> OptionCard(o, now, i == 0, planned = m.w.at != null) { j -> Nav.open(DetailPage(j, m.to, m.w, null)) } } }
                        is Board -> StopCard(m.stop, null, StopNow(m.t, false), now) { Nav.open(StopPage(m.stop)) }
                        is Lines -> Card { m.l.forEachIndexed { i, (l, a) -> if (i > 0) Rule(60.dp); Row(Modifier.fillMaxWidth().tap { Nav.open(LinePage(l)) }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Badge(l, size = 30.dp); Txt(if (troubled(a)) a!!.title else tr("Trafic normal", "Normal service"), Modifier.weight(1f), Ui.t.label, if (troubled(a)) a!!.level.tint() else Ui.c.live, 2) } } }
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
