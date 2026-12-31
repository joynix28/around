// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.*
import io.github.joynix28.around.ui.kit.*

class SearchState(val text: TextFieldValue, val hint: String, val hits: Repo.Hits?, val mine: Mine, val here: Boolean = true, val near: Pt? = null, val stopsOnly: Boolean = false, val ai: Boolean = false, val asking: Boolean = false, val found: List<Place> = emptyList(), val askError: String? = null, val whole: Whole? = null, val whereTo: Boolean = false, /** Les trains en route qui portent le numéro tapé. */ val trains: List<Vehicle> = emptyList())
/** Un trajet écrit d'un trait, et les lieux reconnus. @param from null : là où l'on est. */
class Whole(val from: String?, val to: String, val at: Long?, val arrive: Boolean, val a: Place?, val b: Place?, val busy: Boolean) { val ready get() = b != null && (from == null || a != null) }
interface SearchActions { /** Une ligne, un train ou tout ce qui roule, sur la carte. */ fun live(l: Line?) {}; fun train(v: Vehicle) {}; fun back(); fun whole() {} fun type(t: TextFieldValue); fun pick(p: Place); fun line(l: Line); fun here(); fun map(); fun mic(); fun ask(); fun chat(); fun forget() }

@Composable
fun SearchView(s: SearchState, a: SearchActions, pad: PaddingValues = PaddingValues(), focus: FocusRequester? = null) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) {
    Row(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding()).padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Ic.Back, tr("Retour", "Back"), onClick = a::back)
        Row(Modifier.weight(1f).then(if (s.whereTo) Modifier.shared("recherche") else Modifier).clip(RoundedCornerShape(16.dp)).background(Ui.c.sunk).heightIn(min = 54.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (s.text.text.isEmpty()) Txt(s.hint, style = Ui.t.head.copy(fontWeight = FontWeight.Medium), color = Ui.c.ink3, lines = 1)
                BasicTextField(s.text, a::type, Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier), textStyle = Ui.t.head.copy(color = Ui.c.ink, fontWeight = FontWeight.Medium), singleLine = true, cursorBrush = SolidColor(Ui.c.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false), keyboardActions = KeyboardActions(onSearch = { if (s.whole?.ready == true) a.whole() else s.hits?.first?.let(a::pick) }))
            }
            if (s.hits?.busy == true || s.asking) Spinner(Modifier.padding(end = 6.dp), 16.dp)
            if (s.text.text.isNotEmpty()) IconButton(Ic.Close, tr("Effacer", "Clear"), tint = Ui.c.ink2, glyph = 18.dp) { a.type(TextFieldValue("", TextRange.Zero)) } else IconButton(Ic.Mic, tr("Dicter", "Dictate"), tint = Ui.c.ink2, onClick = a::mic)
        }
    }
    val q = s.text.text.trim()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp + pad.calculateBottomPadding())) {
        if (q.isEmpty()) {
            item { Card { if (s.here) { Item(Ic.Here, tr("Ma position", "My location"), tint = Ui.c.accent, arrow = false, onClick = a::here); Rule() }; Item(Ic.Map, tr("Choisir sur la carte", "Pick on the map"), arrow = false, onClick = a::map); if (!s.stopsOnly) { Rule(); Item(Ic.Train, tr("Véhicules en direct", "Live vehicles"), note = tr("Ou tapez une ligne, ou le numéro d'un train", "Or type a line, or a train number"), arrow = false) { a.live(null) } }; if (s.ai) { Rule(); Item(Ic.Spark, tr("Demander à l'assistant", "Ask the assistant"), note = tr("« Je dois être à Nation à 9 h demain, sans bus »", "“I need to be at Nation at 9 tomorrow, no bus”"), tint = Ui.c.accent, arrow = false, onClick = a::chat) } } }
            if (s.whereTo) item { Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp), Arrangement.spacedBy(9.dp)) { Icon(Ic.Route, null, Modifier.padding(top = 1.dp).size(16.dp), Ui.c.ink3); Txt(tr("Tout tient en une ligne : « Houilles vers Nation, demain 8 h 30 »", "All in one line: “Houilles to Nation, tomorrow 8:30”"), style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = Ui.c.ink3) } }
            val kept = (listOfNotNull(s.mine.home, s.mine.work) + s.mine.places).filter { !s.stopsOnly || it.kind == Kind.STOP }; if (kept.isNotEmpty()) { item { Title(tr("Mes lieux", "My places")) }; group(kept, s, a, "g") }
            val recent = s.mine.recents.filter { r -> kept.none { it.key == r.key } && (!s.stopsOnly || r.kind == Kind.STOP) }.take(12); if (recent.isNotEmpty()) { item { Title(tr("Récents", "Recent"), action = tr("Effacer", "Clear"), onAction = a::forget) }; group(recent, s, a, "r") }
            if (!s.stopsOnly && s.near != null) { item { Title(tr("Autour de vous", "Around you")) }; item { Around(Lands.french(s.near)) { t -> a.type(TextFieldValue(t.label(), TextRange(t.label().length))) } } }
            return@LazyColumn
        }
        // Les deux bouts sont reconnus : le reste de la liste ne ferait que distraire du trajet.
        s.whole?.let { w -> item("trajet") { WholeCard(w, a::whole) }; if (w.ready) return@LazyColumn }
        val h = s.hits ?: return@LazyColumn
        if (h.lines.isNotEmpty()) { item { Title(tr("Lignes", "Lines")) }; item { Card { h.lines.forEachIndexed { i, l -> if (i > 0) Rule(60.dp); Row(Modifier.fillMaxWidth().tap(onClick = { a.line(l) }).heightIn(min = 58.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Box(Modifier.widthIn(min = 30.dp), Alignment.Center) { Badge(l, size = 28.dp) }; Column(Modifier.weight(1f)) { Txt(Words.cap(l.words()), style = Ui.t.strong); if (l.network.isNotEmpty()) Txt(l.network, style = Ui.t.small, color = Ui.c.ink3, lines = 1) }; Chip(tr("En direct", "Live"), icon = l.mode.icon()) { a.live(l) } } } } } }
        if (s.trains.isNotEmpty()) { item { Title(tr("Trains en circulation", "Trains running now")) }; item { Card { s.trains.forEachIndexed { i, v -> if (i > 0) Rule(64.dp); VehicleRow(v) { a.train(v) } } } } }
        fun block(title: String, l: List<Place>, k: String) { if (l.isNotEmpty()) { item { Title(title) }; group(l, s, a, k, q) } }
        val towns = { block(if (h.towns.size > 1) tr("Villes", "Towns") else tr("Ville", "Town"), h.towns, "v") }; val stops = { block(tr("Arrêts et gares", "Stops and stations"), h.stops, "s") }; val places = { block(tr("Adresses et lieux", "Addresses and places"), h.places, "p") }
        // Ce que l'on cherche sans doute vient en premier : une ville lointaine, un magasin dans une ville, ou un arrêt d'ici.
        for (f in if (h.far) listOf(towns, stops, places) else if (h.shop) listOf(places, stops, towns) else listOf(stops, towns, places)) f()
        if (s.found.isNotEmpty()) { item { Title("Google Maps") }; group(s.found, s, a, "m", q) }
        if (!h.busy && h.none && s.trains.isEmpty() && s.found.isEmpty() && !s.asking && s.whole?.let { it.busy || it.ready } != true) item { Empty(Ic.Search, tr("Rien trouvé", "Nothing found"), h.failed ?: s.askError ?: tr("Ajoutez la ville, ou essayez avec l'adresse.", "Add the town, or try with the address.")) }
        if (s.ai && q.length >= 3 && !s.stopsOnly) item { Card(Modifier.padding(top = 12.dp)) { Item(Ic.Spark, if (s.asking) tr("Recherche avec Google Maps", "Searching with Google Maps") else tr("Chercher « $q » avec Google Maps", "Search “$q” with Google Maps"), tint = Ui.c.accent, arrow = false, enabled = !s.asking, onClick = a::ask); Rule(); Item(Ic.Chat, tr("En parler à l'assistant", "Ask the assistant"), arrow = false, onClick = a::chat) } }
    }
}

fun Trade.icon() = when (this) { Trade.SHOP -> Ic.Cart; Trade.PHARMACY -> Ic.Pill; Trade.BAKERY -> Ic.Bread; Trade.FOOD -> Ic.Food; Trade.CAFE -> Ic.Coffee; Trade.HOSPITAL -> Ic.Aid; Trade.DOCTOR -> Ic.Doctor; Trade.DENTIST -> Ic.Tooth; Trade.BANK -> Ic.Bank; Trade.POST -> Ic.Mail; Trade.HOTEL -> Ic.Bed; Trade.CINEMA -> Ic.Film; Trade.FUEL -> Ic.Fuel; Trade.LIBRARY, Trade.BOOKS -> Ic.Book; Trade.HAIR -> Ic.Scissors; Trade.GYM -> Ic.Gym }

/** Ce que l'on cherche le plus souvent autour de soi, en un geste. @param all le registre national les connaît tous ; ailleurs, seulement ce que les cartes nomment. */
@Composable
private fun Around(all: Boolean, onPick: (Trade) -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (t in if (all) listOf(Trade.SHOP, Trade.PHARMACY, Trade.BAKERY, Trade.FOOD, Trade.CAFE, Trade.BANK, Trade.POST, Trade.DOCTOR, Trade.HOSPITAL, Trade.HOTEL, Trade.CINEMA, Trade.FUEL) else listOf(Trade.SHOP, Trade.PHARMACY, Trade.FOOD, Trade.HOSPITAL, Trade.BANK, Trade.HOTEL)) Chip(t.label(), icon = t.icon()) { onPick(t) } }

/** Le trajet entier, prêt à partir : un seul geste. */
@Composable
private fun WholeCard(w: Whole, onGo: () -> Unit) { val c = Ui.c; val now = System.currentTimeMillis()
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(20.dp)).background(c.accent).tap(onClick = { if (w.ready) onGo() }).padding(horizontal = 16.dp, vertical = 14.dp).semantics(true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Column(Modifier.width(12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(11.dp).clip(CircleShape).background(c.onAccent)); Box(Modifier.width(3.dp).height(20.dp).background(c.onAccent.copy(alpha = 0.6f))); Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(c.onAccent)) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            fun name(p: Place?, t: String) = p?.let { it.name + if (it.detail.isNotEmpty() && it.kind == Kind.STOP) ", ${it.detail}" else "" } ?: Words.cap(t)
            Txt(if (w.from == null) tr("Ma position", "My location") else name(w.a, w.from), style = Ui.t.strong, color = c.onAccent, lines = 1); Txt(name(w.b, w.to), style = Ui.t.item, color = c.onAccent, lines = 1)
            if (w.at != null || !w.busy && !w.ready) Txt(if (!w.busy && !w.ready) tr("Lieu non reconnu : précisez la ville", "Place not found: add the town") else (if (w.arrive) tr("Arriver ", "Arrive ") else tr("Partir ", "Leaving ")) + moment(w.at!!, now, w.a?.clock), style = Ui.t.label, color = c.onAccent.copy(alpha = 0.85f))
        }
        if (w.busy) Spinner(size = 20.dp, color = c.onAccent) else if (w.ready) Icon(Ic.Next, tr("Voir les trajets", "See the trips"), Modifier.size(22.dp), c.onAccent)
    } }

private fun androidx.compose.foundation.lazy.LazyListScope.group(l: List<Place>, s: SearchState, a: SearchActions, k: String, q: String = "") = items(l.withIndex().toList(), { k + it.index + it.value.key }) { (i, p) ->
    Box(Modifier.clip(RoundedCornerShape(topStart = if (i == 0) 20.dp else 0.dp, topEnd = if (i == 0) 20.dp else 0.dp, bottomStart = if (i == l.lastIndex) 20.dp else 0.dp, bottomEnd = if (i == l.lastIndex) 20.dp else 0.dp)).background(Ui.c.card)) { Column { if (i > 0) Rule(66.dp); PlaceRow(p, q, s.near, s.mine) { a.pick(p) } } }
}

fun Place.icon(m: Mine? = null) = when { m?.home?.key == key -> Ic.Home; m?.work?.key == key -> Ic.Work; kind == Kind.HERE -> Ic.Here; kind == Kind.TOWN -> Ic.Building; kind == Kind.STOP -> (modes.firstOrNull() ?: Mode.BUS).icon(); m?.places?.any { it.key == key } == true -> Ic.StarFill; kind == Kind.POI -> if (Words.plain(name).let { "ecole" in it || "lycee" in it || "universite" in it || "college" in it }) Ic.School else Ic.Shop; else -> Ic.Pin }

/** Un résultat : son genre, son nom avec ce qui a été tapé en gras, sa ville, ses lignes, sa distance. */
@Composable
fun PlaceRow(p: Place, q: String, near: Pt?, m: Mine?, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 11.dp).semantics(true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (p.kind == Kind.STOP) Ui.c.soft else Ui.c.sunk), Alignment.Center) { Icon(p.icon(m), null, Modifier.size(20.dp), if (p.kind == Kind.STOP) Ui.c.onSoft else Ui.c.ink2) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Txt(mark(p.name, q), style = Ui.t.strong, lines = 2); if (p.detail.isNotEmpty()) Txt(p.detail, style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = Ui.c.ink3, lines = 1)
        val l = p.lines.mapNotNull { Book[it] }; if (l.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp), maxLines = 1) { l.take(8).forEach { Badge(it, size = 20.dp) }; if (l.size > 8) Txt("+${l.size - 8}", style = Ui.t.small, color = Ui.c.ink3) }
    }
    if (near != null) { val d = Geo.meters(near, p.pt).toInt(); if (d < 150_000) Txt(Geo.words(d), style = Ui.t.label, color = Ui.c.ink3) }
}

/** Met en gras ce qui répond à ce qui est tapé. */
@Composable
private fun mark(name: String, q: String): AnnotatedString { val t = Words.list(q); if (t.isEmpty()) return AnnotatedString(name)
    return buildAnnotatedString { var i = 0; for (m in Regex("[\\p{L}\\p{N}]+").findAll(name)) { append(name.substring(i, m.range.first)); val w = Words.plain(m.value); if (t.any { Words.match(it, w) > 0.55f }) withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(m.value) } else append(m.value); i = m.range.last + 1 }; append(name.substring(i)) } }
