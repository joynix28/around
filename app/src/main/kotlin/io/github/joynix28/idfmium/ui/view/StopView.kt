// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Show
import io.github.joynix28.idfmium.data.Table
import io.github.joynix28.idfmium.ui.kit.*

class StopState(val stop: Place, val lines: List<Line>, val table: Table?, val busy: Boolean, val error: String? = null, val saved: Boolean = false, val only: String? = null, val alerts: List<Pair<Line, Alert>> = emptyList(), val crowd: IntArray? = null, val hour: Int = 0, val toilets: List<String> = emptyList(), val exits: List<Exit> = emptyList(), val lifts: List<Alert> = emptyList())
interface StopActions { fun back(); fun save(); fun from(); fun to(); fun screen(); fun only(id: String?); fun line(l: Line); fun open(d: Departure); fun retry(); fun widget(); fun alert(a: Alert, l: Line?); /** La fiche horaire. */ fun sheet() {} }

@Composable
fun StopView(s: StopState, now: Long, a: StopActions, pad: PaddingValues = PaddingValues()) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) {
    val c = Ui.c
    Column(Modifier.fillMaxWidth().background(c.card).padding(top = pad.calculateTopPadding())) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Back, tr("Retour", "Back"), onClick = a::back); Spacer(Modifier.weight(1f)); IconButton(Ic.Widgets, tr("En faire un widget", "Make a widget"), onClick = a::widget); IconButton(if (s.saved) Ic.StarFill else Ic.Star, if (s.saved) tr("Retirer de mes arrêts", "Remove from my stops") else tr("Ajouter à mes arrêts", "Add to my stops"), tint = if (s.saved) Color(0xFFE8A100) else c.ink, onClick = a::save) }
        Column(Modifier.padding(horizontal = 20.dp)) { Txt(s.stop.name, style = Ui.t.hero, lines = 2); if (s.stop.detail.isNotEmpty()) Txt(s.stop.detail, style = Ui.t.strong, color = c.ink3) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) { Act(Ic.Screen, tr("Écran de gare", "Station screen"), true, a::screen); Act(Ic.Calendar, tr("Fiche horaire", "Timetable"), false, a::sheet); Act(Ic.Flag, tr("Y aller", "Go there"), false, a::to); Act(Ic.Route, tr("Partir d'ici", "Leave from here"), false, a::from) }
        if (s.lines.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { s.lines.forEach { l -> val on = s.only == l.id; Box(Modifier.clip(RoundedCornerShape(12.dp)).then(if (on) Modifier.border(2.5.dp, c.ink, RoundedCornerShape(12.dp)) else Modifier).tap(onClick = { a.only(if (on) null else l.id) }).padding(5.dp)) { Badge(l, size = 28.dp) } } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val t = s.table
        if (t != null) item("etat") { Fresh(t, s.busy, now, a::retry) }
        s.alerts.filter { s.only == null || it.first.id == s.only }.take(3).forEach { (l, x) -> item("al" + l.id + x.id) { Row(Modifier.fillMaxWidth().clip(Soft).background(x.level.back()).tap(onClick = { a.alert(x, l) }).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Badge(l, size = 24.dp); Txt(x.title, Modifier.weight(1f), Ui.t.label, lines = 2); Icon(x.level.icon(), x.level.label(), Modifier.size(17.dp), x.level.tint()) } } }
        when {
            t == null && s.error != null -> item { Empty(Ic.Clock, tr("Horaires indisponibles", "Times unavailable"), s.error, action = tr("Réessayer", "Try again"), onAction = a::retry) }
            t == null -> items(4) { Ghost(96.dp) }
            else -> {
                val all = t.departures.filter { (s.only == null || it.line.id == s.only) && (it.time > now - 30_000 || it.atStop) }
                val (trains, rest) = all.partition { it.line.mode.heavy }
                if (all.isEmpty()) item { Empty(Ic.Clock, tr("Aucun passage annoncé", "No departure announced"), tr("Le réseau n'annonce rien dans les prochaines heures.", "The network announces nothing in the coming hours.")) }
                if (trains.isNotEmpty()) item("trains") { Card { Column(Modifier.padding(vertical = 4.dp)) { trains.take(if (s.only != null) 40 else 9).forEachIndexed { i, d -> if (i > 0) Rule(16.dp); TrainRow(d, now) { a.open(d) } } } } }
                val byLine = groups(rest, now).groupBy { it.line.id }.values.sortedWith(compareBy({ it[0].line.mode.ordinal.coerceAtMost(Mode.BUS.ordinal) }, { g -> g.minOf { it.next.first().time } }))
                items(byLine, { "l" + it[0].line.id }) { g -> LineCard(g, now, Modifier.animateItem(), a) }
            }
        }
        s.crowd?.let { x -> item("affluence") { Crowd(x, s.hour) } }
        if (s.exits.isNotEmpty() || s.toilets.isNotEmpty() || s.lifts.isNotEmpty()) item("place") { Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Txt(tr("Sur place", "At the station"), style = Ui.t.item); s.lifts.take(3).forEach { Bit(Ic.Lift, it.title + if (it.text.isNotEmpty()) "\n" + it.text else "", c.late) }; s.toilets.take(2).forEach { Bit(Ic.Toilet, tr("Toilettes. ", "Toilets. ") + it) }
            if (s.exits.isNotEmpty()) Bit(Ic.Exit, s.exits.take(12).joinToString("\n") { it.words() })
        } } }
    }
}

@Composable private fun Bit(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, tint: Color = Ui.c.ink2) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(icon, null, Modifier.padding(top = 1.dp).size(18.dp), tint); Txt(text, Modifier.weight(1f), Ui.t.label.copy(fontWeight = FontWeight.Normal), Ui.c.ink2) }
@Composable private fun Act(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, main: Boolean, onClick: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(14.dp)).background(if (main) Ui.c.accent else Ui.c.sunk).tap(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val ink = if (main) Ui.c.onAccent else Ui.c.ink; Icon(icon, null, Modifier.size(18.dp), ink); Txt(text, style = Ui.t.label, color = ink, lines = 1) }

/** D'où viennent les horaires, et de quand ils datent. */
@Composable
fun Fresh(t: Table, busy: Boolean, now: Long, onAgain: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    if (busy) Spinner(size = 13.dp) else if (t.stale) Icon(Ic.Offline, null, Modifier.size(13.dp), Ui.c.late) else Live(size = 12.dp)
    Txt(if (t.stale) tr("Hors connexion : derniers horaires connus, ", "Offline: last known times, ") + Times.ago(t.at, now) else t.source.label + " · " + Times.ago(t.at, now), Modifier.weight(1f), Ui.t.small, if (t.stale) Ui.c.late else Ui.c.ink3, 2)
    Row(Modifier.clip(Tight).tap(onClick = onAgain).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Icon(Ic.Refresh, null, Modifier.size(14.dp), Ui.c.accent); Txt(tr("Actualiser", "Refresh"), style = Ui.t.small.copy(fontWeight = FontWeight.Medium), color = Ui.c.accent) }
}

@Composable
private fun TrainRow(d: Departure, now: Long, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 9.dp).semantics(true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val c = Ui.c; val m = Times.left(d.time, now)
    Column(Modifier.width(48.dp)) { Txt(d.hm, style = Ui.t.item.copy(textDecoration = if (d.cancelled) TextDecoration.LineThrough else null), color = if (d.cancelled) c.bad else if (d.late >= 1) c.late else c.ink); if (d.late >= 1 && !d.cancelled) Txt("+${d.late} min", style = Ui.t.small, color = c.late) }
    Badge(d.line, size = 26.dp)
    Column(Modifier.weight(1f)) { Txt(d.toward, style = Ui.t.strong, lines = 1); val bits = listOfNotNull(d.mission.ifEmpty { null }, d.long?.let { if (it) tr("long", "long") else tr("court", "short") }); if (d.cancelled) Txt(tr("Supprimé", "Cancelled"), style = Ui.t.label, color = c.bad) else if (bits.isNotEmpty()) Txt(bits.joinToString(" · "), style = Ui.t.small, color = c.ink3) }
    if (!d.cancelled) { d.platform?.let { Platform(it, words = false, line = d.line) }; Row(Modifier.widthIn(min = 52.dp), Arrangement.spacedBy(3.dp, Alignment.End), Alignment.CenterVertically) { if (d.live) Live(size = 10.dp); Counted(if (d.atStop) tr("à quai", "at stop") else if (m <= 0) tr("arrive", "due") else if (m < 60) "$m min" else "", Ui.t.label, if (d.live) c.live else c.ink2) } }
}

@Composable
private fun LineCard(g: List<Group>, now: Long, modifier: Modifier, a: StopActions) = Card(modifier) { val l = g[0].line; val c = Ui.c
    Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = { a.line(l) }).padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Badge(l, size = 28.dp); Txt(l.mode.label(), Modifier.weight(1f), Ui.t.label, c.ink3); VehicleArt(l, height = 20.dp) }
    g.forEachIndexed { i, x -> if (i > 0) Rule(16.dp); Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = { a.open(x.next.first()) }).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp).semantics(true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Txt(x.toward, style = Ui.t.strong, lines = 2); x.next.firstOrNull()?.platform?.let { Txt(tr("quai ", "bay ") + it, style = Ui.t.small, color = c.ink3) } }
        x.next.take(3).forEachIndexed { k, d -> Wait(d, now, k == 0); }
    } }
    Spacer(Modifier.height(4.dp))
}

/** L'heure à laquelle la gare se remplit, d'habitude. Aucune application officielle ne le montre. */
@Composable
private fun Crowd(v: IntArray, hour: Int) = Card { val c = Ui.c; val words = when { v[hour] >= 75 -> tr("Très fréquentée à cette heure", "Very busy at this hour"); v[hour] >= 45 -> tr("Assez fréquentée à cette heure", "Fairly busy at this hour"); else -> tr("Plutôt calme à cette heure", "Rather quiet at this hour") }
    Column(Modifier.padding(16.dp).semantics(true) { contentDescription = words }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Txt(tr("Affluence habituelle", "Usual crowds"), Modifier.weight(1f), Ui.t.item); Icon(Ic.People, null, Modifier.size(18.dp), c.ink3) }; Txt(words, Modifier.padding(top = 2.dp, bottom = 12.dp), Ui.t.label, c.ink2)
        Canvas(Modifier.fillMaxWidth().height(58.dp)) { val h = (5..23).toList(); val w = size.width / h.size; h.forEachIndexed { i, x -> val b = (size.height * (0.05f + 0.95f * v[x] / 99f)); drawRoundRect(if (x == hour) c.accent else c.soft, Offset(i * w + w * 0.14f, size.height - b), Size(w * 0.72f, b), CornerRadius(3.dp.toPx())) } }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) { listOf("5 h", "9 h", "14 h", "18 h", "23 h").forEach { Txt(it, Modifier.weight(1f), Ui.t.small, c.ink3, align = TextAlign.Center) } }
    }
}

// --- Écran de gare

class ScreenState(val stop: Place, val departures: List<Departure>, val at: Long, val stale: Boolean, val messages: List<String> = emptyList(), val lines: List<Line> = emptyList(), val only: String? = null, val kinds: List<Show> = emptyList(), val kind: Show = Show.TRAINS, val platforms: List<String> = emptyList(), val platform: String? = null, val toward: String? = null, val ready: Boolean = true)
interface ScreenActions { fun back(); fun only(id: String?); fun kind(k: Show); fun platform(v: String?); fun toward(t: String?); fun widget() }

/** L'écran de la gare, chez soi : heure, destination, voie, arrêts desservis. Se lit de loin, à poser à côté de la porte. */
@Composable
fun ScreenView(s: ScreenState, now: Long, wide: Boolean, a: ScreenActions, pad: PaddingValues = PaddingValues()) = Column(Modifier.fillMaxSize().background(Color(0xFF07152E)).padding(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding())) {
    val white = Color.White; val pale = Color(0xFFA9BEE3); val amber = Color(0xFFFFD24A); val green = Color(0xFF6BF0AE)
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 18.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Close, tr("Fermer", "Close"), tint = white, onClick = a::back); Txt(s.stop.name, Modifier.weight(1f), Ui.t.head, white, 2); IconButton(Ic.Widgets, tr("En faire un widget", "Make a widget"), tint = pale, onClick = a::widget); Rolling(Times.hm(now, s.stop.clock), Ui.t.hero, amber) }
    // Ce que l'écran montre : un genre de véhicule, puis une ligne ou une voie si l'on veut.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        @Composable fun Pill(t: String, on: Boolean, f: () -> Unit) = Box(Modifier.clip(RoundedCornerShape(11.dp)).background(if (on) white else Color(0xFF14305F)).tap(onClick = f).heightIn(min = 36.dp).padding(horizontal = 12.dp), Alignment.Center) { Txt(t, style = Ui.t.label, color = if (on) Color(0xFF07152E) else white, lines = 1) }
        if (s.kinds.size > 1) s.kinds.forEach { k -> Pill(k.label(), k == s.kind) { a.kind(k) } }
        if (s.lines.size > 1) { if (s.kinds.size > 1) Box(Modifier.width(1.dp).height(24.dp).background(Color(0xFF2B4A80))); s.lines.take(24).forEach { l -> Box(Modifier.clip(RoundedCornerShape(11.dp)).background(if (s.only == l.id) white else Color.Transparent).tap(onClick = { a.only(if (s.only == l.id) null else l.id) }).padding(4.dp)) { Badge(l, size = 26.dp) } } }
        if (s.platforms.size > 1) { Box(Modifier.width(1.dp).height(24.dp).background(Color(0xFF2B4A80))); s.platforms.take(30).forEach { v -> Pill(Words.cap(quay(s.departures.firstOrNull { it.platform == v }?.line ?: s.lines.firstOrNull(), v)), s.platform == v) { a.platform(if (s.platform == v) null else v) } } }
        s.toward?.let { t -> Pill("→ $t  ×", true) { a.toward(null) } }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        val l = s.departures.take(24)
        if (!s.ready) item { Txt(tr("Lecture du tableau", "Reading the board"), Modifier.fillMaxWidth().padding(40.dp), Ui.t.head, pale, align = TextAlign.Center) } else if (l.isEmpty()) item { Txt(tr("Aucun départ annoncé.", "No departure announced."), Modifier.fillMaxWidth().padding(40.dp), Ui.t.head, pale, align = TextAlign.Center) }
        // Un train parti quitte le tableau, les autres montent d'une ligne, comme sur un vrai.
        val once = HashMap<String, Int>(); items(l.mapIndexed { i, d -> val k = "${d.line.id}${d.plan ?: d.time}${d.toward}${d.mission}"; val n = once.merge(k, 1, Int::plus); Triple(i, d, "$k#$n") }, { it.third }) { (i, d) -> val m = Times.left(d.time, now)
            Column((if (Ui.feel.calm) Modifier else Modifier.animateItem()).fillMaxWidth().background(if (i % 2 == 0) Color(0xFF0D2148) else Color(0xFF0A1A3A)).padding(horizontal = 16.dp, vertical = 11.dp).semantics(true) {}) {
                Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Badge(d.line, size = 32.dp); Column(Modifier.width(66.dp)) { Txt(Times.hm(d.plan ?: d.time, d.clock), style = Ui.t.title.copy(textDecoration = if (d.cancelled) TextDecoration.LineThrough else null), color = if (d.cancelled) Color(0xFFFF8B8B) else amber); if (d.late >= 1 && !d.cancelled) Txt("+${d.late} min", style = Ui.t.label, color = Color(0xFFFFA24A)) }
                    Column(Modifier.weight(1f)) { Txt(d.toward, style = Ui.t.head, color = white, lines = 2); if (d.mission.isNotEmpty() || d.long != null) Txt(listOfNotNull(d.mission.ifEmpty { null }, d.long?.let { if (it) tr("train long", "long train") else tr("train court", "short train") }).joinToString(" · "), style = Ui.t.label, color = pale) }
                    if (d.cancelled) Txt(tr("supprimé", "cancelled"), style = Ui.t.strong, color = Color(0xFFFF8B8B)) else { Counted(if (d.atStop) tr("à quai", "at stop") else if (m <= 0) tr("arrive", "due") else if (m < 60) "$m min" else "", Ui.t.item, if (d.live) green else pale); d.platform?.let { Box(Modifier.size(38.dp).clip(RoundedCornerShape(7.dp)).border(2.dp, white, RoundedCornerShape(7.dp)), Alignment.Center) { Rolling(it, Ui.t.head, white) } } }
                }
                if (d.via.isNotEmpty() && !d.cancelled) Txt(d.via.joinToString("  •  "), Modifier.padding(start = 44.dp, top = 5.dp), Ui.t.label.copy(fontWeight = FontWeight.Normal), pale, if (wide) 2 else 3)
            } }
    }
    if (s.messages.isNotEmpty()) Row(Modifier.fillMaxWidth().background(Color(0xFFFFD24A)).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.Warn, null, Modifier.size(20.dp), Color(0xFF07152E)); Txt(s.messages.first(), style = Ui.t.strong, color = Color(0xFF07152E), lines = 3) }
    Txt((if (s.stale) tr("Hors connexion, derniers horaires connus ", "Offline, last known times ") else tr("Mis à jour ", "Updated ")) + Times.ago(s.at, now), Modifier.fillMaxWidth().padding(8.dp), Ui.t.small, pale, align = TextAlign.Center)
}
