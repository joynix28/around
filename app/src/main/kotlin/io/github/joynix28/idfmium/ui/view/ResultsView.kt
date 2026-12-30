// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Option
import io.github.joynix28.idfmium.data.Tag
import io.github.joynix28.idfmium.ui.kit.*

/** Ce que l'écran des trajets montre. */
class ResultsState(val from: Place, val to: Place, val wishes: Wishes, val options: List<Option>?, val busy: Boolean, val at: Long, val sources: List<Source>, val why: String? = null, val error: String? = null, val saved: Boolean = false, val nokey: Boolean = false, /** Ce qui n'a pas pu être respecté, et pourquoi. */ val note: String? = null)

interface ResultsActions { fun back(); fun from(); fun to(); fun swap(); fun time(); fun wishes(); fun set(w: Wishes); fun open(o: Option, j: Journey); fun later(); fun earlier(); fun retry(); fun save(); fun keys() }

@Composable
fun ResultsView(s: ResultsState, now: Long, a: ResultsActions, pad: PaddingValues = PaddingValues()) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) {
    Column(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding())) {
        Ends(s.from.name, s.to.name, a::back, a::from, a::to, a::swap, Modifier.padding(start = 4.dp, end = 8.dp, top = 6.dp))
        Sliding(PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            val w = s.wishes
            Pick(when { w.at == null -> tr("Partir maintenant", "Leaving now"); w.arrive -> tr("Arriver ", "Arrive ") + moment(w.at, now, s.from.clock); else -> tr("Partir ", "Leaving ") + moment(w.at, now, s.from.clock) }, Ic.Clock, w.at != null, a::time)
            Pick(tr("Options", "Options") + if (w.changed > 0) " · ${w.changed}" else "", Ic.Sliders, w.changed > 0, a::wishes)
            Pick(if (s.saved) tr("Gardé", "Kept") else tr("Garder", "Keep"), if (s.saved) Ic.StarFill else Ic.Star, s.saved, null) { a.save() }
            Pick(tr("Moins de marche", "Less walking"), Ic.Walk, w.lessWalk, null) { a.set(w.copy(lessWalk = !w.lessWalk)) }
            Pick(tr("Peu de changements", "Few changes"), Ic.Swap, w.fewChanges, null) { a.set(w.copy(fewChanges = !w.fewChanges)) }
            Pick(tr("Bus de quartier", "Local buses"), Ic.Bus, w.localBus, null) { a.set(w.copy(localBus = !w.localBus)) }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 24.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val l = s.options
        when {
            s.error != null && l.isNullOrEmpty() -> item { Empty(Ic.Route, tr("Pas de trajet", "No route"), s.error, action = tr("Réessayer", "Try again"), onAction = a::retry) }
            l == null -> items(4) { Ghost(168.dp) }
            else -> {
                item("etat") { Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { if (s.busy) Spinner(size = 13.dp) else Live(size = 12.dp); Txt(s.sources.joinToString(" + ") { it.label } + " · " + Times.ago(s.at, now), Modifier.weight(1f), Ui.t.small, Ui.c.ink3, 1) } }
                if (s.nokey) item("cle") { Notice(Level.INFO, tr("Ajoutez votre clé Île-de-France Mobilités", "Add your Île-de-France Mobilités key"), tr("Ces trajets viennent de Transitous, un service libre. Avec votre clé, gratuite, le calculateur officiel les complète.", "These trips come from Transitous, a free service. With your free key, the official planner completes them."), lines = 4, onClick = a::keys) }
                else s.why?.let { w -> item("panne") { Notice(Level.INFO, tr("Le service officiel n'a pas répondu.", "The official service did not answer."), w) } }
                s.note?.let { x -> item("note") { Notice(Level.INFO, x) } }
                // La nuit : le dire, plutôt que de laisser croire qu'il n'y a que la marche.
                val first = l.map { it.first }.filter { it.rides.isNotEmpty() && !it.cancelled }.minOfOrNull { it.start }; if (s.wishes.at == null && first != null && first - now > 5_400_000) item("nuit") { Notice(Level.INFO, tr("Plus rien ne passe pour l'instant. Premier départ ", "Nothing is running right now. First departure ") + moment(first, now, s.from.clock) + ".") }
                itemsIndexed(l, { _, o -> o.key }) { i, o -> OptionCard(o, now, i == 0, Modifier.animateItem(fadeInSpec = null).arrive(i), s.wishes.at != null) { a.open(o, it) } }
                item("suite") { Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(10.dp)) { QuietButton(tr("Plus tôt", "Earlier"), Modifier.weight(1f), Ic.Up, !s.busy, a::earlier); QuietButton(tr("Plus tard", "Later"), Modifier.weight(1f), Ic.Down, !s.busy, a::later) } }
            }
        }
    }
}

fun moment(t: Long, now: Long, clock: String? = null) = (if (Times.day(t, clock) == Times.day(now, clock)) "" else Times.dayLabel(t, now, clock) + " ") + tr("à ", "at ") + Times.hm(t, clock)

/** Un filtre posé sur la barre : il ne ressemble à un bouton que s'il est actif. */
@Composable
private fun Pick(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, drop: (() -> Unit)?, onClick: () -> Unit = {}) = Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Ui.c.soft else Ui.c.sunk).tap(onClick = drop ?: onClick).heightIn(min = 38.dp).padding(start = 11.dp, end = if (drop != null) 9.dp else 13.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    val ink = if (on) Ui.c.onSoft else Ui.c.ink; Icon(icon, null, Modifier.size(16.dp), ink); Txt(text, style = Ui.t.label, color = ink, lines = 1); if (drop != null) Icon(Ic.Down, null, Modifier.size(13.dp), ink.copy(alpha = 0.65f))
}

/** Départ et arrivée, reliés comme deux stations. */
@Composable
fun Ends(from: String?, to: String?, onBack: () -> Unit, onFrom: () -> Unit, onTo: () -> Unit, onSwap: () -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    IconButton(Ic.Back, tr("Retour", "Back"), onClick = onBack)
    Row(Modifier.weight(1f).height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).background(Ui.c.sunk)) {
        Column(Modifier.fillMaxHeight().padding(start = 14.dp).width(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(18.dp)); Box(Modifier.size(12.dp).clip(CircleShape).background(Ui.c.accent), Alignment.Center) { Box(Modifier.size(5.dp).clip(CircleShape).background(Ui.c.sunk)) }
            Box(Modifier.weight(1f).width(3.dp).background(Ui.c.accent)); Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(Ui.c.accent)); Spacer(Modifier.height(18.dp))
        }
        Column(Modifier.weight(1f)) {
            End(from ?: tr("Ma position", "My location"), from == null, onFrom); Box(Modifier.padding(start = 12.dp).fillMaxWidth().height(1.dp).background(Ui.c.rule)); End(to ?: tr("Où allons-nous ?", "Where to?"), to == null, onTo)
        }
    }
    IconButton(Ic.Swap, tr("Inverser le départ et l'arrivée", "Swap start and destination"), onClick = onSwap)
}

@Composable private fun End(text: String, hint: Boolean, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().tap(tr("Changer", "Change"), onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.CenterStart) { Txt(text, style = Ui.t.strong, color = if (hint) Ui.c.ink2 else Ui.c.ink, lines = 1) }

/** Le peu de temps qu'il reste devant un train qui n'attend pas. */
fun tight(t: Pair<Leg, Int>) = Words.cap(t.first.line!!.words()) + tr(" : ${t.second.coerceAtLeast(0)} min pour changer", ": ${t.second.coerceAtLeast(0)} min to change")

// --- Une proposition

@Composable
fun OptionCard(o: Option, now: Long, best: Boolean, modifier: Modifier = Modifier, planned: Boolean = false, onOpen: (Journey) -> Unit) {
    val j = o.first; val c = Ui.c; val first = j.rides.firstOrNull(); val left = Times.left(j.start, now)
    Card(modifier, onClick = { onOpen(j) }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp).semantics(true) {}) {
            val tags = o.tags.mapNotNull { when (it) { Tag.FIRST -> tr("Arrive en premier", "Arrives first"); Tag.FAST -> tr("Le plus court", "Shortest"); Tag.WALK -> tr("Le moins de marche", "Least walking"); Tag.DIRECT -> if (j.changes == 0) tr("Direct", "Direct") else tr("Le moins de changements", "Fewest changes") } }.take(2)
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Txt(buildAnnotatedString { append(j.leaves); withStyle(SpanStyle(color = c.ink3, fontWeight = FontWeight.Normal)) { append(" → ") }; append(j.reaches); j.nextDay?.let { withStyle(SpanStyle(color = c.ink2, fontWeight = FontWeight.Medium, fontSize = Ui.t.item.fontSize)) { append(" $it") } } }, style = Ui.t.clock, color = if (j.cancelled) c.ink3 else c.ink)
                    Row(Modifier.padding(top = 1.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        when {
                            j.cancelled -> Txt(tr("Supprimé", "Cancelled"), style = Ui.t.strong, color = c.bad)
                            j.broken -> Txt(tr("Correspondance manquée", "Connection missed"), style = Ui.t.strong, color = c.bad)
                            planned || left >= 60 -> Txt(Words.cap(Times.dayLabel(j.start, now, j.clock)) + if (planned) "" else tr(", dans ", ", in ") + Times.span(left), style = Ui.t.strong, color = c.ink2)
                            else -> { if (j.live) Live(size = 12.dp); Counted(if (left <= 0) tr("Partez maintenant", "Leave now") else tr("Partez dans $left min", "Leave in $left min"), Ui.t.strong, if (j.live) c.live else c.ink2) }
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Txt(Times.span(j.minutes), style = Ui.t.title)
                    if (j.walk > 0) Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(Ic.Walk, tr("à pied", "on foot"), Modifier.size(15.dp), c.ink2); Txt("${j.walk} min", style = Ui.t.label, color = c.ink2) }
                }
            }
            Strip(j, Modifier.padding(top = 14.dp))
            if (first != null) {
                val soon = o.journeys.drop(1).filter { !it.cancelled }.take(3).joinToString(" · ") { x -> (x.rides.firstOrNull()?.leaves ?: x.leaves) }
                Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(buildAnnotatedString { withStyle(SpanStyle(color = c.ink)) { append(Words.cap(first.line!!.words()) + tr(" à ", " at ")) }; withStyle(SpanStyle(color = if (first.was != null && first.late > 0) c.late else c.ink)) { append(first.leaves) }; first.was?.let { append(" "); withStyle(SpanStyle(color = c.ink3, textDecoration = TextDecoration.LineThrough)) { append(it) } }; append(" · ${first.from.name}") }, style = Ui.t.label, color = c.ink2, lines = 1)
                        if (soon.isNotEmpty()) Txt(tr("Ensuite ", "Then ") + soon, Modifier.padding(top = 2.dp), Ui.t.label, c.ink3, 1)
                    }
                    first.from.platform?.let { Platform(it, line = first.line) }
                }
                j.rides.firstOrNull { it.book?.call == true }?.let { k -> Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Ic.Phone, null, Modifier.size(15.dp), c.late); Txt(Words.cap(k.line!!.words()) + tr(" : à réserver avant", ": book first"), style = Ui.t.label, color = c.late, lines = 1) } }
            }
            val seats = j.rides.filter { it.board != null }
            if (seats.isNotEmpty() && !Ui.feel.simple) FlowRow(Modifier.padding(top = 9.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) { Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.Door, null, Modifier.size(15.dp), c.accent); Txt(tr("Montez", "Board"), style = Ui.t.label, color = c.ink) }; seats.take(3).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Badge(l.line!!, size = 18.dp); MiniCars(l.board!!, l.line); Txt(l.board.words(), style = Ui.t.label, color = c.ink2) } } }
            val bad = j.alerts().filter { it.level.ordinal <= Level.WORKS.ordinal }.minByOrNull { it.level.ordinal }
            val unsure = j.alerts().firstOrNull { it.unsure }
            val tight = j.tight
            if (tags.isNotEmpty() || bad != null || unsure != null || tight != null) FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                tags.forEach { Tagged(it) }
                if (tight != null) Tagged(tight(tight), Level.DISTURBED.tint(), Level.DISTURBED.back(), Ic.Warn)
                if (bad != null) Tagged(bad.level.label() + (j.legs.firstOrNull { l -> bad in l.alerts }?.line?.let { " · ${it.words()}" } ?: ""), bad.level.tint(), bad.level.back(), bad.level.icon())
                if (unsure != null) Tagged(unsure.title, unsure.level.tint(), unsure.level.back(), unsure.level.icon())
            }
        }
    }
}
