// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*

class LiveState(val journey: Journey, val cue: Cue, val voice: Boolean, val checked: Long, val others: List<Departure> = emptyList(), val missed: Boolean = false, val news: String? = null, /** Demander où était la sortie, en descendant d'un train que personne ne décrit. */ val askSeat: Boolean = false)
interface LiveActions { fun quit(); fun voice(); fun next(); fun back(); fun steps(); fun take(d: Departure); fun replan(); fun seat(z: Board.Zone) {} }

private val SIGN = Color(0xFF0F3B8C); private val SIGN_LATE = Color(0xFFB01625)

/** La consigne du moment, sur fond de plaque de rue : lisible d'un coup d'œil, bras tendu, en marchant. */
@Composable
fun LiveSign(s: LiveState, now: Long, modifier: Modifier = Modifier) {
    val q = s.cue; val l = s.journey.legs.getOrNull(q.leg); val hot = q.phase == Phase.RIDE && q.hops <= 1; val white = Color.White; val pale = white.copy(alpha = 0.82f); val late = l?.cancelled == true || q.off
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (late) SIGN_LATE else SIGN).animateContentSize().padding(16.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
        AnimatedContent(q.phase to q.leg, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "consigne") { (phase, _) ->
            Row(Modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                if (phase == Phase.WAIT || phase == Phase.RIDE) l?.line?.let { Box(Modifier.clip(RoundedCornerShape(12.dp)).background(white).padding(5.dp)) { Badge(it, size = 42.dp) } } else Icon(when { q.off -> Ic.UTurn; phase == Phase.DONE -> Ic.Flag; phase == Phase.SOON -> Ic.Clock; else -> (q.turn ?: Turn.STRAIGHT).icon() }, null, Modifier.size(50.dp), white)
                Column(Modifier.weight(1f)) {
                    when {
                        q.off -> { Txt(tr("Vous vous éloignez", "You are off the route"), style = Ui.t.title, color = white); Txt(tr("Nouveau chemin en cours de calcul", "Working out a new way"), style = Ui.t.strong, color = pale) }
                        phase == Phase.WALK && q.turn != null -> { Txt(if (q.turnIn <= 14 && q.turn != Turn.STRAIGHT) tr("Maintenant", "Now") else Geo.words(q.turnIn), style = Ui.t.hero, color = white); Txt(q.title + if (q.turn != Turn.STRAIGHT && q.street.isNotEmpty()) "\n" + q.street else "", style = Ui.t.strong, color = pale, lines = 3) }
                        phase == Phase.WAIT && l != null -> { val m = Times.left(l.start, now); Txt(if (l.cancelled) tr("Supprimé", "Cancelled") else if (m <= 0) tr("Il arrive", "Arriving") else if (m < 60) "$m min" else Times.hm(l.start), style = Ui.t.hero, color = white); Txt(l.toward, style = Ui.t.strong, color = pale, lines = 2) }
                        else -> { Txt(q.title, style = Ui.t.title, color = white); Txt(q.text, style = Ui.t.strong, color = pale, lines = 3) }
                    }
                }
                if (phase == Phase.WAIT && l?.live == true && !l.cancelled) Live(size = 20.dp, color = Color(0xFF7CF0B4))
            }
        }
        if (q.phase == Phase.WAIT && l != null) {
            val bits = listOfNotNull(l.from.platform?.let { tr("Voie ", "Platform ") + it }, l.long?.let { if (it) tr("Rame longue", "Long train") else tr("Rame courte", "Short train") }, if (l.late >= 1) tr("+${l.late} min de retard", "+${l.late} min late") else null)
            // Sur le quai, c'est ce qui compte : où se mettre, dessiné.
            l.board?.let { b -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Txt(tr("Montez ", "Board ") + b.words() + if (b.of > 0) tr(", voiture ${b.car} sur ${b.of}", ", car ${b.car} of ${b.of}") else "", style = Ui.t.head, color = white); Cars(b, l.line!!, sign = true); if (b.goal.isNotEmpty()) Txt(Words.cap(b.goal), style = Ui.t.label, color = pale) } }
            if (bits.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { bits.forEach { Txt(it, Modifier.clip(RoundedCornerShape(9.dp)).background(white.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 5.dp), Ui.t.label, white) } }
        }
        if (q.phase == Phase.RIDE && l != null) NextStops(l, q, hot)
    }
}

/** Les arrêts qui viennent, sur une petite ligne. */
@Composable
private fun NextStops(l: Leg, q: Cue, hot: Boolean) { val i = l.calls.indexOfFirst { it === q.nextStop }.coerceAtLeast(0); val show = l.calls.drop(i).let { if (it.size > 3) it.take(2) + it.last() else it }; val white = Color.White
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { show.forEachIndexed { k, c -> val end = k == show.lastIndex; Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(if (end) 13.dp else 9.dp).clip(CircleShape).background(if (end) Color(0xFFFFD34D) else white)); if (!end) Box(Modifier.weight(1f).height(3.dp).background(white.copy(alpha = 0.45f))) }; Txt(c.name, style = if (end) Ui.t.label.copy(fontWeight = FontWeight.Bold) else Ui.t.small, color = if (end) Color(0xFFFFE08A) else white.copy(alpha = 0.85f), lines = 2) } } } }

/** Le bas de l'écran : quand on arrive, où l'on en est, et de quoi reprendre la main. */
@Composable
fun LivePanel(s: LiveState, now: Long, a: LiveActions, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
    val q = s.cue; val c = Ui.c; val l = s.journey.legs.getOrNull(q.leg)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(Times.hm(q.arrive), style = Ui.t.clock)
            Txt(tr("arrivée, dans ", "arrival, in ") + Times.span(((q.arrive - now) / 60_000).toInt().coerceAtLeast(0)) + if (q.phase == Phase.WALK) " · " + Geo.words(q.metersLeft) else "", style = Ui.t.label, color = c.ink2)
        }
        IconButton(if (s.voice) Ic.Voice else Ic.VoiceOff, if (s.voice) tr("Couper la voix", "Mute") else tr("Remettre la voix", "Unmute"), back = c.sunk, onClick = a::voice); Spacer(Modifier.width(8.dp))
        IconButton(Ic.Close, tr("Quitter le guidage", "Stop guidance"), back = c.badSoft, tint = c.bad, onClick = a::quit)
    }
    Strip(s.journey, art = 24.dp, at = q.progress)
    s.news?.let { Notice(Level.DISTURBED, it, onClick = a::replan) }
    if (s.askSeat) s.journey.legs.getOrNull(q.leg - 1)?.line?.let { SeatAsk(it, title = tr("Où était la sortie ? Touchez la voiture, c'est retenu pour la prochaine fois", "Where was the exit? Touch the car, it is kept for next time"), onPick = a::seat) }
    if (s.missed) Notice(Level.DISTURBED, tr("Ce véhicule est parti sans vous.", "This one left without you."), tr("Choisissez le suivant, ou cherchez un autre trajet.", "Pick the next one, or look for another route."), onClick = a::replan)
    val m = q.margin
    if (q.phase == Phase.WALK && m != null && m < 2) Notice(if (m < 0) Level.BLOCKED else Level.DISTURBED, if (m < 0) tr("À ce rythme, vous arrivez ${-m} min trop tard.", "At this pace you arrive ${-m} min too late.") else tr("C'est juste : pressez le pas.", "It is tight: walk faster."))
    if ((q.phase == Phase.WAIT || s.missed) && s.others.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Txt(tr("Autres", "Others"), style = Ui.t.label, color = c.ink3); s.others.take(3).forEach { d -> Row(Modifier.clip(Tight).background(c.sunk).tap(onClick = { a.take(d) }).heightIn(min = 40.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (d.live) Live(size = 10.dp); Txt(Times.hm(d.time), style = Ui.t.label, color = if (d.cancelled) c.bad else c.ink) } } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        QuietButton(tr("Étapes", "Steps"), Modifier.weight(1f), Ic.Route, onClick = a::steps)
        MainButton(when { q.phase == Phase.DONE -> tr("Terminer", "Finish"); q.phase == Phase.WAIT -> tr("Je suis dedans", "I am on board"); q.phase == Phase.RIDE -> tr("Je suis descendu", "I got off"); else -> tr("J'y suis", "I am there") }, Modifier.weight(1.35f), onClick = if (q.phase == Phase.DONE) a::quit else a::next)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon(if (q.located) Ic.LocateFill else Ic.Clock, null, Modifier.size(13.dp), c.ink3)
        Txt((if (q.located) tr("Suivi par votre position", "Following your position") else tr("Sans position : suivi d'après les horaires", "No position: following the timetable")) + " · " + tr("horaires ", "times ") + Times.ago(s.checked, now), style = Ui.t.small, color = c.ink3, lines = 2)
    }
}
