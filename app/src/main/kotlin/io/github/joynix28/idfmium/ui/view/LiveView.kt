// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*

/** @param askSeat demander où était la sortie, en descendant d'un train que personne ne décrit. @param better un autre trajet, quand celui-ci ne tient plus. @param quick il arrive seulement plus tôt, rien ne presse. @param coming le véhicule attendu. @param changed pourquoi le trajet vient de changer tout seul. */
class LiveState(val journey: Journey, val cue: Cue, val voice: Boolean, val checked: Long, val others: List<Departure> = emptyList(), val missed: Boolean = false, val news: String? = null, val askSeat: Boolean = false, val gps: Gps = Gps.GOOD, val fix: Fix? = null, val why: String? = null, val better: Journey? = null, val seeking: Boolean = false, val quick: Boolean = false, val coming: Coming? = null, val changed: String? = null)
interface LiveActions { fun quit(); fun voice(); fun next(); fun back(); fun steps(); fun take(d: Departure); fun replan(); fun seat(z: Board.Zone) {}; /** Recalculer tout de suite. */ fun again() {}; fun follow(j: Journey) {}; fun gps() {}; /** Revenir au trajet d'avant. */ fun undo() {}; /** Garder ce trajet, ranger le bandeau. */ fun dismiss() {}; /** Dire à quelqu'un quand on arrive. */ fun share() {} }

private val WALK = Color(0xFF077A48); private val WALK_DEEP = Color(0xFF05643A); private val PLATE = Color(0xFF12429B); private val PLATE_DEEP = Color(0xFF0C3079); private val ALARM = Color(0xFFB01625); private val ALARM_DEEP = Color(0xFF8E0E1B)

/** Vert à pied, la couleur de la ligne dans un véhicule, rouge quand cela ne va plus. */
fun tone(s: LiveState): Tone { val q = s.cue; val l = s.journey.legs.getOrNull(q.leg)
    return when {
        l?.cancelled == true || q.off || s.missed -> Tone(ALARM, ALARM_DEEP, Color.White)
        q.phase == Phase.WALK || q.phase == Phase.DONE -> Tone(WALK, WALK_DEEP, Color.White)
        (q.phase == Phase.WAIT || q.phase == Phase.RIDE) && l?.line != null -> { val k = l.line.color; val ink = if (Tint.contrast(l.line.ink, k) >= 3.0) l.line.ink else Tint.inkOn(k); Tone(k.color(), Tint.mix(k, Tint.INK, 0.2).color(), ink.color()) }
        else -> Tone(PLATE, PLATE_DEEP, Color.White)
    } }

/** La consigne du moment : lisible d'un coup d'œil, bras tendu, en marchant. */
@Composable
fun LiveSign(s: LiveState, now: Long, modifier: Modifier = Modifier, onAgain: (() -> Unit)? = null) {
    val q = s.cue; val l = s.journey.legs.getOrNull(q.leg); val hot = q.phase == Phase.RIDE && q.hops <= 1; val tone = tone(s); val calm = Ui.feel.calm
    val back by animateColorAsState(tone.back, tween(if (calm) 0 else Motion.SLOW), label = "fond"); val deep by animateColorAsState(tone.deep, tween(if (calm) 0 else Motion.SLOW), label = "bas"); val ink by animateColorAsState(tone.ink, tween(if (calm) 0 else Motion.CALM), label = "encre"); val pale = ink.copy(alpha = 0.84f)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(back).gleam("${q.leg}${q.phase}").then(if (calm) Modifier else Modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))).semantics(true) { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
            AnimatedContent(q.phase to q.leg, transitionSpec = { if (calm) quiet() else (slideInHorizontally(tween(Motion.CALM, easing = Motion.out)) { it / 5 } + fadeIn(tween(Motion.CALM))) togetherWith (slideOutHorizontally(tween(Motion.QUICK)) { -it / 6 } + fadeOut(tween(Motion.QUICK))) }, label = "consigne") { (phase, _) ->
                Row(Modifier, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    when { phase == Phase.DONE -> Done(size = 54.dp, color = ink); (phase == Phase.WAIT || phase == Phase.RIDE) && l?.line != null -> Emblem(l.line)
                        else -> AnimatedContent(if (q.off) Turn.UTURN else if (phase == Phase.SOON) null else q.turn ?: Turn.STRAIGHT, transitionSpec = { if (calm) quiet() else (scaleIn(tween(Motion.CALM, easing = Motion.out), 0.6f) + fadeIn(tween(Motion.QUICK))) togetherWith (scaleOut(tween(Motion.QUICK), 1.25f) + fadeOut(tween(Motion.QUICK))) }, label = "sens") { t -> Icon(t?.icon() ?: Ic.Clock, null, Modifier.size(56.dp), ink) } }
                    Column(Modifier.weight(1f)) {
                        when {
                            q.off -> { Txt(tr("Vous vous éloignez", "You are off the route"), style = Ui.t.title, color = ink); Txt(tr("Nouveau chemin en cours de calcul", "Working out a new way"), style = Ui.t.strong, color = pale) }
                            phase == Phase.WALK && q.turn != null -> { Rolling(if (q.turnIn <= 14 && q.turn != Turn.STRAIGHT) tr("Maintenant", "Now") else Geo.words(q.turnIn), Ui.t.giant.copy(fontSize = Ui.t.giant.fontSize * 0.86f, lineHeight = Ui.t.giant.lineHeight * 0.86f), ink); Txt(q.title, style = Ui.t.head, color = ink, lines = 2); if (q.turn != Turn.STRAIGHT && q.street.isNotEmpty()) Txt(q.street, style = Ui.t.strong, color = pale, lines = 2) }
                            phase == Phase.WAIT && s.missed -> { Txt(tr("Il est parti", "It has left"), style = Ui.t.title, color = ink); Txt(s.others.firstOrNull { it.time > now }?.let { tr("Le prochain est à ", "The next one is at ") + it.hm } ?: tr("Recherche du suivant", "Looking for the next one"), style = Ui.t.strong, color = pale, lines = 2) }
                            phase == Phase.WAIT && l != null -> { val m = Times.left(l.start, now); Rolling(if (l.cancelled) tr("Supprimé", "Cancelled") else if (m <= 0) tr("Il arrive", "Arriving") else if (m < 60) "$m min" else l.leaves, Ui.t.giant.copy(fontSize = Ui.t.giant.fontSize * 0.86f, lineHeight = Ui.t.giant.lineHeight * 0.86f), ink); Txt(l.toward, style = Ui.t.head, color = ink, lines = 2); if (m in 1..59) Txt(tr("départ à ", "leaves at ") + l.leaves, style = Ui.t.label, color = pale) }
                            else -> { Txt(q.title, style = Ui.t.title, color = ink); Txt(q.text, style = Ui.t.strong, color = pale, lines = 3) }
                        }
                    }
                    if (phase == Phase.WAIT && l?.live == true && !l.cancelled && !s.missed) Live(size = 20.dp, color = if (tone.ink == Color.White) Color(0xFFB9FFD9) else ink)
                }
            }
            if (q.off && onAgain != null) Row(Modifier.clip(RoundedCornerShape(16.dp)).background(ink).tap(onClick = onAgain).heightIn(min = 48.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.Refresh, null, Modifier.size(20.dp), tone.back); Txt(tr("Recalculer maintenant", "Recalculate now"), style = Ui.t.item, color = tone.back) }
            if (q.phase == Phase.WAIT && l != null && !s.missed) {
                val bits = listOfNotNull(l.from.platform?.let { Words.cap(quay(l.line, it)) }, l.long?.let { if (it) tr("Rame longue", "Long train") else tr("Rame courte", "Short train") }, if (l.late >= 1) tr("+${l.late} min de retard", "+${l.late} min late") else null)
                // Sur le quai, c'est ce qui compte : où se mettre, dessiné.
                l.board?.let { b -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Txt(tr("Montez ", "Board ") + b.words() + if (b.of > 0) tr(", voiture ${b.car} sur ${b.of}", ", car ${b.car} of ${b.of}") else "", style = Ui.t.head, color = ink); Cars(b, l.line!!, sign = tone); if (b.goal.isNotEmpty()) Txt(Words.cap(b.goal), style = Ui.t.label, color = pale) } }
                s.coming?.let { Approach(it, now) }
                if (bits.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { bits.forEach { Txt(it, Modifier.clip(RoundedCornerShape(9.dp)).background(ink.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 5.dp), Ui.t.label, ink) } }
            }
            if (q.phase == Phase.RIDE && l != null) NextStops(l, q, hot, tone)
        }
        // Ce qui vient ensuite, un ton plus sombre : on se prépare sans y penser.
        AnimatedVisibility(q.after != null && !q.off && q.phase != Phase.DONE, enter = if (calm) EnterTransition.None else expandVertically() + fadeIn(), exit = if (calm) ExitTransition.None else shrinkVertically() + fadeOut()) { val a = remember(q.after?.text) { q.after } ?: return@AnimatedVisibility
            Row(Modifier.fillMaxWidth().background(deep).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { a.turn?.let { Icon(it.icon(), null, Modifier.size(20.dp), ink) }; if (a.exit) Icon(Ic.Exit, null, Modifier.size(20.dp), ink); a.line?.let { Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(2.dp)) { Badge(it, size = 22.dp) } }; Txt(a.text, Modifier.weight(1f), Ui.t.strong, ink, 2) } }
    }
}

/** La plaque de la ligne sur son propre fond : cerclée de blanc, elle s'en détache toujours. */
@Composable
private fun Emblem(l: Line, size: Dp = 44.dp) = Box(Modifier.clip(RoundedCornerShape(if (l.mode == Mode.METRO) 30.dp else 14.dp)).background(Color.White).padding(4.dp)) { Badge(l, size = size) }

/**
 * Le véhicule attendu, qui avance vers nous d'arrêt en arrêt. Rien ne s'affiche quand ses heures ne sont que
 * prévues : on ne montre pas un bus que l'on ne voit pas.
 * @param here on l'attend à l'arrêt ; sinon, on y va encore.
 */
@Composable
fun Approach(a: Coming, now: Long, modifier: Modifier = Modifier, here: Boolean = true, back: Color = Ui.c.card) { val words = a.words(now, here) ?: return; val c = Ui.c; val calm = Ui.feel.calm
    val last = a.calls.lastIndex; val span = minOf(5, last).coerceAtLeast(1); val far = a.place(now) < last - span; val spot = ((a.place(now) - (last - span)) / span).coerceIn(0.0, 1.0).toFloat()
    val at = if (calm) spot else animateFloatAsState(spot, tween(1_000, easing = LinearEasing), label = "approche").value; val beat = if (calm) 0.5f else breath(1_300, 0.25f)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(back).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 9.dp), Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(37.dp)) { val color = c.line(a.line.color).color(); val d = Drawings.of(a.line.mode); val k = 26.dp.toPx() / 40f; val w = d.width * k; val y = 30.dp.toPx(); val h = 5.dp.toPx(); val from = w / 2 + 2.dp.toPx(); val to = size.width - 9.dp.toPx(); fun x(v: Float) = from + (to - from) * v
            // Derrière lui, la ligne est pâle ; devant, elle est pleine jusqu'à nous.
            drawRoundRect(color.copy(alpha = 0.26f), Offset(if (far) 0f else x(0f) - h / 2, y - h / 2), Size(to - (if (far) 0f else x(0f) - h / 2), h), CornerRadius(h / 2)); drawRoundRect(color, Offset(x(at), y - h / 2), Size((to - x(at)).coerceAtLeast(0f), h), CornerRadius(h / 2))
            for (i in 0 until span) { val v = i / span.toFloat(); drawCircle(if (v < at) color.copy(alpha = 0.5f) else color, 4.2.dp.toPx(), Offset(x(v), y)); drawCircle(c.card, 2.dp.toPx(), Offset(x(v), y)) }
            drawCircle(color.copy(alpha = 0.32f * beat), 9.dp.toPx(), Offset(to, y)); drawCircle(c.ink, 6.4.dp.toPx(), Offset(to, y)); drawCircle(c.card, 3.dp.toPx(), Offset(to, y))
            vehicle(d, c.line(a.line.color), c.dark, x(at) - w / 2, y - h / 2 - 39.6f * k + 1.dp.toPx(), k) }
        Row(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Live(size = 13.dp); Txt(words, Modifier.weight(1f), Ui.t.label, c.ink, 2) }
    } }

/** La consigne réduite à l'essentiel : une fenêtre grande comme deux timbres, lue du coin de l'œil dans une autre application. */
@Composable
fun SmallSign(s: LiveState, now: Long, modifier: Modifier = Modifier) { val q = s.cue; val l = s.journey.legs.getOrNull(q.leg); val t = tone(s); val ink = t.ink; val pale = ink.copy(alpha = 0.86f); val m = if (l == null) 0 else Times.left(l.start, now)
    val (big, note) = when { q.off -> tr("Demi-tour", "Turn back") to tr("Nouveau chemin en calcul", "Finding a new way"); s.missed -> tr("Il est parti", "It has left") to (s.others.firstOrNull { it.time > now }?.let { tr("Prochain à ", "Next at ") + it.hm } ?: tr("Recherche du suivant", "Looking for the next"))
        q.phase == Phase.DONE -> tr("Arrivé", "Arrived") to q.text; q.phase == Phase.SOON -> tr("Départ ", "Leave ") + (l?.leaves ?: "") to (q.after?.text ?: "")
        q.phase == Phase.WALK -> (if (q.turn != null && q.turn != Turn.STRAIGHT && q.turnIn <= 14) tr("Maintenant", "Now") else Geo.words(if (q.turnIn > 0) q.turnIn else q.metersLeft)) to (if (q.turn == null || q.turn == Turn.STRAIGHT) l?.to?.name.orEmpty() else q.street.ifEmpty { q.title })
        q.phase == Phase.WAIT && l != null -> (if (l.cancelled) tr("Supprimé", "Cancelled") else if (m <= 0) tr("Il arrive", "Arriving") else if (m < 60) "$m min" else l.leaves) to (s.coming?.words(now) ?: l.from.platform?.let { Words.cap(quay(l.line, it)) } ?: l.toward)
        else -> (if (q.hops <= 1) tr("Descendez", "Get off") else tr("${q.hops} arrêts", "${q.hops} stops")) to (l?.to?.name.orEmpty()) }
    Column(modifier.fillMaxWidth().background(t.back)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if ((q.phase == Phase.WAIT || q.phase == Phase.RIDE) && l?.line != null) Emblem(l.line, 32.dp) else Icon(when { q.phase == Phase.DONE -> Ic.Check; q.off -> Ic.UTurn; q.phase == Phase.SOON -> Ic.Clock; else -> (q.turn ?: Turn.STRAIGHT).icon() }, null, Modifier.size(38.dp), ink)
            Column(Modifier.weight(1f)) { Txt(big, style = Ui.t.title, color = ink, lines = 1); Txt(note, style = Ui.t.label, color = pale, lines = 2) }
        }
        val warn = s.why != null; val a = q.after; if (warn || a != null && q.phase != Phase.DONE && !q.off) Row(Modifier.fillMaxWidth().background(t.deep).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            if (warn) { Icon(Ic.Warn, null, Modifier.size(16.dp), ink); Txt(s.better?.let { tr("Autre trajet : arrivée ${it.reaches}", "Other trip: arrives ${it.reaches}") } ?: s.why!!, Modifier.weight(1f), Ui.t.small, ink, 2) }
            else { a!!.turn?.let { Icon(it.icon(), null, Modifier.size(16.dp), ink) }; if (a.exit) Icon(Ic.Exit, null, Modifier.size(16.dp), ink); a.line?.let { Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White).padding(1.5.dp)) { Badge(it, size = 17.dp) } }; Txt(a.text, Modifier.weight(1f), Ui.t.small, ink, 1) } }
    } }

/** Sous la petite carte : l'heure d'arrivée, et le chemin déjà fait. */
@Composable
fun SmallFoot(s: LiveState, modifier: Modifier = Modifier) { val c = Ui.c; val q = s.cue
    Column(modifier.fillMaxWidth()) { Row(Modifier.padding(start = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(c.card).padding(horizontal = 10.dp, vertical = 5.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Ic.Flag, null, Modifier.size(14.dp), c.ink2); Txt(Times.hm(q.arrive, s.journey.legs.last().to.clock), style = Ui.t.strong, color = c.ink) }
        Box(Modifier.fillMaxWidth().height(5.dp).background(c.sunk)) { Box(Modifier.fillMaxWidth(q.progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(c.accent)) } } }

/** Le trajet vient de changer tout seul : pourquoi, et de quoi revenir en arrière. */
@Composable
fun ChangedCard(why: String, j: Journey, a: LiveActions, modifier: Modifier = Modifier) { val c = Ui.c
    Column(modifier.fillMaxWidth().clip(Round).background(c.soft).padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.Route, null, Modifier.size(20.dp), c.onSoft); Column(Modifier.weight(1f)) { Txt(tr("Trajet recalculé, arrivée à ", "New route, arriving at ") + j.reaches, style = Ui.t.item, color = c.onSoft); Txt(why, style = Ui.t.label, color = c.onSoft.copy(alpha = 0.86f)) } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { QuietButton(tr("Revenir à l'ancien", "Back to the old one"), Modifier.weight(1.3f), onClick = a::undo); MainButton(tr("D'accord", "OK"), Modifier.weight(1f), Ic.Check, onClick = a::dismiss) }
    } }

/** Les arrêts qui viennent, sur une petite ligne ; un point y avance avec le véhicule. */
@Composable
private fun NextStops(l: Leg, q: Cue, hot: Boolean, tone: Tone) { val i = l.calls.indexOfFirst { it === q.nextStop }.coerceAtLeast(0); val show = l.calls.drop(i).let { if (it.size > 3) it.take(2) + it.last() else it }; if (show.size < 2) return; val ink = tone.ink; val beat = breath(900, 0.55f)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { show.forEachIndexed { k, c -> val end = k == show.lastIndex; Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(if (end) 14.dp else 9.dp).clip(CircleShape).background(if (end) ink else ink.copy(alpha = if (k == 0) beat else 0.75f)), Alignment.Center) { if (end) Box(Modifier.size(6.dp).clip(CircleShape).background(tone.back)) }; if (!end) Box(Modifier.weight(1f).height(3.dp).background(ink.copy(alpha = 0.42f))) }; Txt(c.name, style = if (end) Ui.t.label.copy(fontWeight = FontWeight.ExtraBold) else Ui.t.small, color = if (end) ink else ink.copy(alpha = 0.88f), lines = 2); c.arr?.takeIf { end || k == 0 }?.let { Txt(Times.hm(it, c.clock), style = Ui.t.small, color = ink.copy(alpha = 0.8f)) } } } } }

/** Ce que vaut la position en ce moment, en deux mots, posé sur la carte. */
@Composable
fun GpsChip(g: Gps, fix: Fix?, riding: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) { val c = Ui.c
    val (text, tint) = when (g) { Gps.GOOD -> { val v = ((fix?.speed ?: 0f) * 3.6f).toInt(); (if (riding && v >= 12) "$v km/h" else tr("GPS précis", "Precise GPS")) to c.live }; Gps.WEAK -> tr("GPS faible", "Weak GPS") + (fix?.let { " · ${it.accuracy.toInt()} m" } ?: "") to c.late; Gps.LOST -> tr("Sans GPS : horaires", "No GPS: timetable") to c.ink3; Gps.OFF -> tr("Position éteinte", "Location is off") to c.bad; Gps.DENIED -> tr("Position non autorisée", "Location not allowed") to c.bad }
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(c.card.copy(alpha = 0.94f)).border(0.6.dp, c.rule, RoundedCornerShape(16.dp)).tap(tr("À propos de la position", "About your location"), onClick = onClick).heightIn(min = 34.dp).padding(horizontal = 11.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        val beat = if (g == Gps.GOOD) breath(1100, 0.45f) else 1f; Box(Modifier.size(8.dp).clip(CircleShape).background(tint.copy(alpha = beat))); if (riding && g == Gps.GOOD) Rolling(text, Ui.t.label, c.ink) else Txt(text, style = Ui.t.label, color = c.ink, lines = 1) }
}

/** L'autre trajet, trouvé tout seul quand le premier ne tient plus. */
@Composable
fun BetterCard(s: LiveState, a: LiveActions, modifier: Modifier = Modifier) { val c = Ui.c; val j = s.better
    Column(modifier.fillMaxWidth().clip(Round).background(if (s.quick) c.liveSoft else c.lateSoft).padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (s.seeking) Spinner(size = 20.dp, color = c.late) else Icon(if (s.quick) Ic.Bolt else Ic.Warn, null, Modifier.size(20.dp), if (s.quick) c.live else c.late); Column(Modifier.weight(1f)) { Txt(s.why.orEmpty(), style = Ui.t.item); Txt(if (j != null && s.quick) tr("Arrivée à ${j.reaches} au lieu de ${s.journey.reaches}", "Arrives at ${j.reaches}, not ${s.journey.reaches}") else if (j != null) tr("Ce trajet arrive à ", "This trip arrives at ") + j.reaches else if (s.seeking) tr("Recherche d'un autre trajet", "Looking for another trip") else tr("Aucun autre trajet trouvé pour l'instant", "No other trip found yet"), style = Ui.t.label, color = c.ink2) } }
        if (j != null) { Strip(j, art = 24.dp); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { if (s.quick) QuietButton(tr("Non merci", "No thanks"), Modifier.weight(1f), onClick = a::dismiss) else QuietButton(tr("Autres", "Others"), Modifier.weight(1f), onClick = a::replan); MainButton(tr("Le suivre", "Follow it"), Modifier.weight(1.5f), Ic.Check) { a.follow(j) } } }
        else if (!s.seeking) QuietButton(tr("Réessayer", "Try again"), Modifier.fillMaxWidth(), Ic.Refresh, onClick = a::again)
    } }

/** Le bas de l'écran : quand on arrive, où l'on en est, et de quoi reprendre la main. */
@Composable
fun LivePanel(s: LiveState, now: Long, a: LiveActions, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
    val q = s.cue; val c = Ui.c; val l = s.journey.legs.getOrNull(q.leg)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Rolling(Times.hm(q.arrive, s.journey.legs.last().to.clock), Ui.t.clock)
            Txt(tr("arrivée, dans ", "arrival, in ") + Times.span(((q.arrive - now) / 60_000).toInt().coerceAtLeast(0)) + if (q.phase == Phase.WALK) " · " + Geo.words(q.metersLeft) else "", style = Ui.t.label, color = c.ink2)
        }
        IconButton(Ic.Share, tr("Partager mon heure d'arrivée", "Share my arrival time"), back = c.sunk, onClick = a::share); Spacer(Modifier.width(8.dp))
        IconButton(if (s.voice) Ic.Voice else Ic.VoiceOff, if (s.voice) tr("Couper la voix", "Mute") else tr("Remettre la voix", "Unmute"), back = c.sunk, onClick = a::voice); Spacer(Modifier.width(8.dp))
        IconButton(Ic.Close, tr("Quitter le guidage", "Stop guidance"), back = c.badSoft, tint = c.bad, onClick = a::quit)
    }
    Strip(s.journey, art = 24.dp, at = q.progress)
    if (s.changed != null) ChangedCard(s.changed, s.journey, a) else if (s.why != null) BetterCard(s, a) else s.news?.let { Notice(Level.DISTURBED, it, onClick = a::replan) }
    if (q.phase == Phase.WALK || q.phase == Phase.SOON) s.coming?.let { Approach(it, now, here = false, back = c.sunk) }
    if (s.askSeat) s.journey.legs.getOrNull(q.leg - 1)?.line?.let { SeatAsk(it, title = tr("Où était la sortie ? Touchez la voiture, c'est retenu pour la prochaine fois", "Where was the exit? Touch the car, it is kept for next time"), onPick = a::seat) }
    val m = q.margin
    // Partir à l'heure dite n'est pas être en retard : on ne presse que si l'on traîne vraiment.
    if (q.phase == Phase.WALK && m != null && (m < 0 || m < 2 && l != null && q.until > l.end + 60_000)) Notice(if (m < 0) Level.BLOCKED else Level.DISTURBED, if (m < 0) tr("À ce rythme, vous arrivez ${-m} min trop tard.", "At this pace you arrive ${-m} min too late.") else tr("C'est juste : pressez le pas.", "It is tight: walk faster."))
    if ((q.phase == Phase.WAIT || s.missed) && s.others.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Txt(tr("Autres", "Others"), style = Ui.t.label, color = c.ink3); s.others.take(3).forEach { d -> Row(Modifier.clip(Tight).background(c.sunk).tap(onClick = { a.take(d) }).heightIn(min = 40.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (d.live) Live(size = 10.dp); Txt(d.hm, style = Ui.t.label, color = if (d.cancelled) c.bad else c.ink) } } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        QuietButton(tr("Étapes", "Steps"), Modifier.weight(1f), Ic.Route, onClick = a::steps)
        MainButton(when { q.phase == Phase.DONE -> tr("Terminer", "Finish"); q.phase == Phase.WAIT -> tr("Je suis dedans", "I am on board"); q.phase == Phase.RIDE -> tr("Je suis descendu", "I got off"); else -> tr("J'y suis", "I am there") }, Modifier.weight(1.35f), onClick = if (q.phase == Phase.DONE) a::quit else a::next)
    }
    Txt((if (q.located) tr("Suivi par votre position", "Following your position") else tr("Suivi d'après les horaires", "Following the timetable")) + " · " + tr("vérifiés ", "checked ") + Times.ago(s.checked, now), Modifier.fillMaxWidth(), Ui.t.small, c.ink3, 2, androidx.compose.ui.text.style.TextAlign.Center)
}
