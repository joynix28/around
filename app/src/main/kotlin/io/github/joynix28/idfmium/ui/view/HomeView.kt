// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.ui.kit.*

/** Ce que l'on sait d'un trajet gardé, à cet instant. */
class TripNow(val option: Option?, val at: Long, val busy: Boolean, val error: String? = null)
class StopNow(val table: Table?, val busy: Boolean, val error: String? = null)

class HomeState(val mine: Mine, val trips: Map<String, TripNow>, val watches: Map<String, StopNow>, val around: List<Pair<Place, Int>>, val aroundNow: Map<String, StopNow>, val ongoing: Journey? = null, val cue: Cue? = null, val located: Boolean = false, val ai: Boolean = false, val nokey: Boolean = false, val update: String? = null, val move: Moving = Moving.READY, val alerts: List<Pair<Line, Alert>> = emptyList())
interface HomeActions { fun search(); fun mic(); fun ask(); fun go(p: Place); fun setHome(); fun setWork(); fun addPlace(); fun edit(p: Place); fun trip(t: Trip, j: Journey?); fun tripMenu(t: Trip); fun stop(p: Place); fun locate(); fun resume(); fun keys(); fun update(); fun line(l: Line); fun plans(); /** Toutes les lignes d'ici. */ fun lines() {} }

/** Le champ de recherche : la seule chose qu'on doit voir en ouvrant l'application. */
@Composable
fun WhereTo(ai: Boolean, a: HomeActions, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().shared("recherche").clip(RoundedCornerShape(18.dp)).background(Ui.c.sunk).tap(onClick = a::search).heightIn(min = 60.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Ic.Search, null, Modifier.size(23.dp), Ui.c.accent); Txt(tr("Où allons-nous ?", "Where to?"), Modifier.weight(1f).padding(horizontal = 14.dp), Ui.t.head)
    if (ai) IconButton(Ic.Spark, tr("Demander à l'assistant", "Ask the assistant"), tint = Ui.c.accent, onClick = a::ask); IconButton(Ic.Mic, tr("Dicter", "Dictate"), tint = Ui.c.ink2, onClick = a::mic)
}

@Composable
fun Shortcuts(m: Mine, a: HomeActions, modifier: Modifier = Modifier) = Sliding(PaddingValues(horizontal = 16.dp), modifier) {
    Quick(Ic.Home, tr("Maison", "Home"), m.home?.name ?: tr("Ajouter", "Add"), m.home != null, { m.home?.let(a::edit) ?: a.setHome() }) { m.home?.let(a::go) ?: a.setHome() }
    Quick(Ic.Work, tr("Travail", "Work"), m.work?.name ?: tr("Ajouter", "Add"), m.work != null, { m.work?.let(a::edit) ?: a.setWork() }) { m.work?.let(a::go) ?: a.setWork() }
    m.places.forEach { p -> Quick(if (p.kind == Kind.STOP) p.modes.firstOrNull()?.icon() ?: Ic.Pin else Ic.StarFill, p.name, p.detail, true, { a.edit(p) }) { a.go(p) } }
    Quick(Ic.Plus, tr("Un lieu", "A place"), tr("Ajouter", "Add"), false, {}, a::addPlace)
}

@Composable
private fun Quick(icon: ImageVector, title: String, note: String, set: Boolean, onLong: () -> Unit, onClick: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(16.dp)).background(Ui.c.sunk).tap(onLong = onLong, onClick = onClick).heightIn(min = 56.dp).padding(start = 13.dp, end = 16.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(21.dp), if (set) Ui.c.accent else Ui.c.ink3); Column { Txt(title, Modifier.widthIn(max = 150.dp), Ui.t.label.copy(fontWeight = FontWeight.Bold), lines = 1); Txt(note, Modifier.widthIn(max = 130.dp), Ui.t.small, Ui.c.ink3, 1) }
}

fun LazyListScope.homeItems(s: HomeState, now: Long, a: HomeActions) {
    val side = Modifier.padding(horizontal = 12.dp)
    s.ongoing?.let { j -> item("encours") { Ongoing(j, s.cue, now, a, side) } }
    s.update?.let { v -> item("maj") { when (s.move) {
        Moving.READY -> Notice(Level.INFO, tr("Around $v est disponible", "Around $v is available"), tr("Touchez pour voir ce qui change et l'installer.", "Touch to see what changes and install it."), side, onClick = a::update)
        Moving.THERE -> Notice(Level.INFO, tr("Le nouvel Around est installé", "The new Around is installed"), tr("Ouvrez-le : il reprend vos lieux, vos trajets, vos réglages et vos clés.", "Open it: it takes over your places, trips, settings and keys."), side, onClick = a::update)
        Moving.LEFT -> Notice(Level.INFO, tr("Tout est dans le nouvel Around", "Everything is in the new Around"), tr("Cette ancienne application ne sert plus : vous pouvez l'enlever.", "This old app is no longer needed: you can remove it."), side, onClick = a::update) } } }
    // Un message à la fois : la clé attend que la mise à jour soit faite.
    if (s.nokey && s.update == null) item("cle") { Notice(Level.INFO, tr("Ajoutez votre clé Île-de-France Mobilités", "Add your Île-de-France Mobilités key"), tr("Le temps réel marche déjà sans elle, par un relais libre. Avec elle, l'application lit aussi la source officielle : plus de passages en direct et plus de voies. Elle est gratuite.", "Live times already work without it, through a free relay. With it, the app also reads the official source: more live departures and more platforms. It is free."), side, 5, a::keys) }
    if (s.alerts.isNotEmpty()) items(s.alerts.shared().take(3), { "alerte" + it.first.first().id }) { (l, x) -> AlertRow(l, x, side, 18.dp) { a.line(l.first()) } }
    if (s.mine.trips.isNotEmpty()) { item("trajets") { Title(tr("Mes trajets", "My trips"), Modifier.padding(horizontal = 16.dp), tr("Surveiller", "Watch"), a::plans) }; items(s.mine.trips, { "t" + it.id }) { t -> TripCard(t, s.trips[t.id], now, a, side.animateItem()) } }
    if (s.mine.watches.isNotEmpty()) { item("arrets") { Title(tr("Mes arrêts", "My stops"), Modifier.padding(horizontal = 16.dp)) }; items(s.mine.watches, { "w" + it.id }) { w -> StopCard(w.stop, null, s.watches[w.id], now, side.animateItem(), w) { a.stop(w.stop) } } }
    item("autour") { if (s.located) Title(tr("Autour de moi", "Around me"), Modifier.padding(horizontal = 16.dp), tr("Les lignes", "Lines"), a::lines) else Title(tr("Autour de moi", "Around me"), Modifier.padding(horizontal = 16.dp)) }
    if (!s.located) item("ou") { Card(side, onClick = a::locate) { Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.HereLine, null, Modifier.size(24.dp), Ui.c.accent); Column(Modifier.weight(1f)) { Txt(tr("Voir les arrêts proches", "See nearby stops"), style = Ui.t.strong); Txt(tr("Autorisez la position pour les prochains passages autour de vous.", "Allow location for the next departures around you."), style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = Ui.c.ink3) } } } }
    else if (s.around.isEmpty()) item("rien") { Txt(tr("Aucun arrêt à proximité.", "No stop nearby."), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Ui.c.ink3) }
    else items(s.around, { "a" + it.first.key }) { (p, m) -> StopCard(p, m, s.aroundNow[p.key], now, side.animateItem()) { a.stop(p) } }
}

@Composable
private fun Ongoing(j: Journey, q: Cue?, now: Long, a: HomeActions, modifier: Modifier) = Card(modifier, Ui.c.accent, onClick = a::resume) { Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.Here, null, Modifier.size(26.dp), Ui.c.onAccent); Column(Modifier.weight(1f)) { Txt(q?.title ?: tr("Trajet en cours", "Trip in progress"), style = Ui.t.item, color = Ui.c.onAccent, lines = 2); Txt(tr("Arrivée ", "Arrives ") + Times.hm(q?.arrive ?: j.end, j.legs.last().to.clock) + " · " + (j.legs.lastOrNull()?.to?.name ?: ""), style = Ui.t.label, color = Ui.c.onAccent.copy(alpha = 0.85f), lines = 1) }; Icon(Ic.Next, null, Modifier.size(18.dp), Ui.c.onAccent) } }

/** Un trajet gardé, avec son prochain départ : ce que l'on vient voir cinquante fois par jour. */
@Composable
fun TripCard(t: Trip, s: TripNow?, now: Long, a: HomeActions, modifier: Modifier = Modifier) {
    val o = s?.option; val js = o?.journeys?.filter { it.start > now - 60_000 || it.cancelled }.orEmpty(); val j = js.firstOrNull { !it.cancelled && !it.broken } ?: js.firstOrNull(); val c = Ui.c
    Card(modifier, onClick = { a.trip(t, j) }, onLong = { a.tripMenu(t) }) {
        Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 14.dp).semantics(true) {}) {
            Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(t.title, style = Ui.t.item, lines = 1); Txt((t.from?.name ?: tr("Ma position", "My location")) + " → " + t.to.name, style = Ui.t.small, color = c.ink3, lines = 1) }; if (s?.busy == true) Spinner(Modifier.padding(horizontal = 8.dp), 16.dp); IconButton(Ic.More, tr("Modifier", "Edit"), tint = c.ink3, size = 42.dp, glyph = 18.dp) { a.tripMenu(t) } }
            if (j == null) Txt(s?.error ?: if (s == null || s.busy) tr("Recherche des prochains départs", "Looking for the next departures") else tr("Rien à venir pour l'instant", "Nothing coming up"), Modifier.padding(top = 4.dp, end = 10.dp), Ui.t.label, c.ink3)
            else Column(Modifier.padding(end = 10.dp)) {
                val m = Times.left(j.start, now)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Row(Modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { if (j.live && !j.cancelled) Live(); Counted(when { j.cancelled -> tr("Supprimé", "Cancelled"); m <= 0 -> tr("Partez maintenant", "Leave now"); m < 60 -> tr("Partez dans $m min", "Leave in $m min"); else -> tr("Partez à ", "Leave at ") + j.leaves }, Ui.t.title, if (j.cancelled) c.bad else if (j.live) c.live else c.ink) } }
                    Column(horizontalAlignment = Alignment.End) { Txt(j.lands, style = Ui.t.item); Txt(Times.span(j.minutes), style = Ui.t.small, color = c.ink3) }
                }
                Strip(j, Modifier.padding(top = 12.dp), art = 26.dp)
                val more = js.filter { it !== j && !it.cancelled }.map { it.leaves }.distinct().filter { it != j.leaves }.take(3); if (more.isNotEmpty()) Txt(tr("Ensuite ", "Then ") + more.joinToString(" · "), Modifier.padding(top = 8.dp), Ui.t.label, c.ink3)
                j.alerts().filter { it.level.ordinal <= 1 }.minByOrNull { it.level.ordinal }?.let { Notice(it.level, it.title, modifier = Modifier.padding(top = 10.dp), lines = 1) }
            }
        }
    }
}

/** Un arrêt et ses prochains passages, ligne par ligne, direction par direction. */
@Composable
fun StopCard(p: Place, meters: Int?, s: StopNow?, now: Long, modifier: Modifier = Modifier, w: Watch? = null, onClick: () -> Unit) = Card(modifier, onClick = onClick) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Txt(p.name, Modifier.weight(1f), Ui.t.item, lines = Ui.line); if (s?.busy == true) Spinner(size = 14.dp) else if (meters != null) Row(Modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(Ic.Walk, tr("à pied", "on foot"), Modifier.size(14.dp), Ui.c.ink3); Txt("${(meters * 1.25 / 72).toInt().coerceAtLeast(1)} min", style = Ui.t.label, color = Ui.c.ink2) } }
        val rows = s?.table?.departures.orEmpty().filter { (w?.line == null || it.line.id == w.line) && (w?.toward == null || Words.alike(it.toward, w.toward) > 0.6) }.let { groups(it, now) }.take(if (w != null) 3 else 4)
        if (rows.isEmpty()) { Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { p.lines.mapNotNull { Book[it] }.take(7).forEach { Badge(it, size = 22.dp) }; if (s?.error != null) Txt(s.error, Modifier.padding(start = 4.dp), Ui.t.small, Ui.c.ink3, 1) else if (s?.table != null) Txt(tr("Aucun passage annoncé", "No departure announced"), Modifier.padding(start = 4.dp), Ui.t.small, Ui.c.ink3, 1) } }
        else rows.forEach { g -> GroupRow(g, now, Modifier.padding(top = 9.dp)) }
    }
}

/** Les passages d'une même ligne dans une même direction. */
class Group(val line: Line, val toward: String, val next: List<Departure>)
fun groups(l: List<Departure>, now: Long): List<Group> = l.filter { it.time > now - 30_000 || it.atStop }.groupBy { it.line.id to Words.plain(it.toward) }.values.map { g -> Group(g[0].line, g[0].toward, g.sortedBy { it.time }) }.sortedBy { it.next.firstOrNull { d -> !d.cancelled }?.time ?: Long.MAX_VALUE }

@Composable
fun GroupRow(g: Group, now: Long, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().semantics(true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Badge(g.line, size = 25.dp); Txt(g.toward, Modifier.weight(1f), Ui.t.body, lines = Ui.line); g.next.take(2).forEachIndexed { i, d -> Wait(d, now, i == 0) }
}

/** « 4 min », « à quai », « 21:05 ». L'attente en direct est verte et porte ses ondes ; l'horaire théorique reste gris ; un départ supprimé se barre, pour qu'on ne le prenne pas pour son voisin. */
@Composable
fun Wait(d: Departure, now: Long, main: Boolean) { val m = Times.left(d.time, now); val c = Ui.c
    Row(if (d.cancelled) Modifier.clearAndSetSemantics { contentDescription = d.hm + ", " + tr("supprimé", "cancelled") } else Modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { if (d.live && main && !d.cancelled) Live(size = 11.dp); Counted(when { d.atStop && m <= 1 -> tr("à quai", "at stop"); m <= 0 -> tr("arrive", "due"); m < 60 -> if (main) "$m min" else "$m"; else -> d.hm }, (if (main) Ui.t.item else Ui.t.label).let { if (d.cancelled) it.copy(textDecoration = TextDecoration.LineThrough) else it }, when { d.cancelled -> c.bad; !main -> c.ink3; d.live -> c.live; else -> c.ink2 }) }
}
