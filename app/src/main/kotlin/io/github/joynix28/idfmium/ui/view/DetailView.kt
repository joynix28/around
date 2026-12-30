// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*

/** @param others pour chaque étape, les prochains départs de la même ligne, en direct. */
class DetailState(val journey: Journey, val others: Map<Int, List<Departure>> = emptyMap(), val saved: Boolean = false, val watched: Boolean = false, val busy: Boolean = false)
interface DetailActions { fun start(); fun save(); fun share(); fun watch(); fun take(leg: Int, d: Departure); fun stop(c: Call); fun line(l: Line); fun show(i: Int); fun alert(a: Alert, l: Line?); /** Ouvre le site du réseau, pour réserver. */ fun site(url: String) {}; /** Retient où monter sur ce trajet-là ; null l'oublie. */ fun seat(leg: Int, z: Board.Zone?) {} }

/** L'en-tête : ce que l'on retient d'un trajet avant d'en lire les étapes. */
@Composable
fun DetailHead(s: DetailState, now: Long, a: DetailActions, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
    val j = s.journey; val c = Ui.c; val left = Times.left(j.start, now)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(buildAnnotatedString { append(Times.span(j.minutes)); withStyle(SpanStyle(color = c.ink3, fontWeight = FontWeight.Medium, fontSize = Ui.t.head.fontSize)) { append(tr("  arrivée ", "  arrives ") + j.reaches) } }, style = Ui.t.clock)
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                if (j.live && !j.cancelled) Live(size = 12.dp)
                Txt(when { j.cancelled -> tr("Un véhicule est supprimé", "A vehicle is cancelled"); j.broken -> tr("Correspondance manquée", "Connection missed"); left <= 0 -> tr("Partez maintenant", "Leave now"); left < 90 -> tr("Partez dans $left min, à ", "Leave in $left min, at ") + j.leaves; else -> tr("Départ ", "Leaves ") + moment(j.start, now, j.clock) }, style = Ui.t.strong, color = if (j.cancelled || j.broken) c.bad else if (j.live) c.live else c.ink2)
            }
        }
        IconButton(if (s.saved) Ic.StarFill else Ic.Star, if (s.saved) tr("Retirer de mes trajets", "Remove from my trips") else tr("Garder ce trajet", "Keep this trip"), tint = if (s.saved) Color(0xFFE8A100) else c.ink, onClick = a::save)
        IconButton(if (s.watched) Ic.BellFill else Ic.Bell, if (s.watched) tr("Ne plus surveiller", "Stop watching") else tr("Me prévenir d'un changement", "Tell me about changes"), tint = if (s.watched) c.accent else c.ink, onClick = a::watch)
        IconButton(Ic.Share, tr("Partager", "Share"), onClick = a::share)
    }
    Strip(j, Modifier.padding(top = 10.dp, bottom = 4.dp), at = if (now in j.start..j.end) ((now - j.start).toFloat() / (j.end - j.start)) else -1f)
    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (j.walkMeters > 0) Fact(Ic.Walk, "${j.walk} min · ${Geo.words(j.walkMeters)}"); j.cents?.let { Fact(Ic.Ticket, "%.2f €".format(Lang.locale, it / 100.0)) }; j.grams?.let { Fact(Ic.Leaf, if (it >= 1000) "%.1f kg CO₂".format(Lang.locale, it / 1000.0) else "$it g CO₂") }
    }
}

@Composable private fun Fact(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) = Row(Modifier, Arrangement.spacedBy(5.dp)) { Icon(icon, null, Modifier.size(15.dp), Ui.c.ink3); Txt(text, style = Ui.t.label, color = Ui.c.ink2, lines = 1) }

/** Les étapes, de haut en bas, comme un plan de ligne accroché au mur. */
fun LazyListScope.detailSteps(s: DetailState, now: Long, a: DetailActions) {
    s.journey.legs.forEachIndexed { i, l -> item("etape$i") { if (l.ride) RideStep(l, i, s.others[i].orEmpty(), now, a) else WalkStep(l, i, i == 0, i == s.journey.legs.lastIndex, a) } }
    if (s.journey.legs.last().ride) item("fin") { StopLine(s.journey.legs.last().to, s.journey.legs.last().end, null, null, true) }
}

private val HOUR = 54.dp; private val RAIL = 30.dp

@Composable
private fun StopLine(c: Call, time: Long, above: Color?, below: Color?, last: Boolean = false, plan: Long? = null, onClick: (() -> Unit)? = null, extra: @Composable () -> Unit = {}) = Row((if (onClick != null) Modifier.tap(give = 1f, onClick = onClick) else Modifier).fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 12.dp)) {
    val ink = Ui.c.ink; val card = Ui.c.card; val late = plan != null && kotlin.math.abs(time - plan) >= 60_000
    Column(Modifier.width(HOUR).padding(top = 9.dp), horizontalAlignment = Alignment.End) { Txt(Times.hm(time, c.clock), style = Ui.t.strong.copy(fontWeight = FontWeight.Bold), color = if (late) (if (time > plan!!) Ui.c.late else Ui.c.live) else ink); if (late) Txt(Times.hm(plan!!, c.clock), style = Ui.t.small.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough), color = Ui.c.ink3) }
    Box(Modifier.width(RAIL).fillMaxHeight().drawBehind { val x = size.width / 2; val y = 20.dp.toPx(); val w = 9.dp.toPx(); if (above != null) drawLine(above, Offset(x, 0f), Offset(x, y), w); if (below != null) drawLine(below, Offset(x, y), Offset(x, size.height), w); drawCircle(ink, 8.dp.toPx(), Offset(x, y)); drawCircle(card, 4.6.dp.toPx(), Offset(x, y)) })
    Column(Modifier.weight(1f).padding(top = 8.dp, bottom = if (last) 16.dp else 8.dp), Arrangement.spacedBy(2.dp)) { Txt(c.name, style = Ui.t.item); if (c.town.isNotEmpty() && Words.alike(c.town, c.name) < 0.9) Txt(c.town, style = Ui.t.small, color = Ui.c.ink3); extra() }
}

@Composable
private fun RideStep(l: Leg, i: Int, others: List<Departure>, now: Long, a: DetailActions) {
    val line = l.line!!; val c = Ui.c; val color = c.line(line.color).color(); var open by remember { mutableStateOf(false) }
    Column(Modifier.background(c.card)) {
        StopLine(l.from, l.start, null, color, plan = if (l.live) l.planStart else null, onClick = { a.stop(l.from) }) { l.from.platform?.let { Platform(it, Modifier.padding(top = 4.dp), line = line) } }
        Rail(color) {
            Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp, end = 4.dp).semantics(true) {}, Arrangement.spacedBy(10.dp)) {
                Row(Modifier.clip(Soft).tap(onClick = { a.line(line) }), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Badge(line, size = 30.dp); Column(Modifier.weight(1f)) { Txt(l.toward, style = Ui.t.strong, lines = 2); Txt(listOfNotNull(line.mode.label(), l.mission.ifEmpty { null }, l.long?.let { if (it) tr("rame longue", "long train") else tr("rame courte", "short train") }).joinToString(" · "), style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = c.ink3) } }
                VehicleArt(line, height = 40.dp)
                if (l.cancelled) Notice(Level.BLOCKED, tr("Ce passage est supprimé. Choisissez un autre départ.", "This one is cancelled. Pick another departure."))
                l.alerts.sortedBy { it.level.ordinal }.take(2).forEach { x -> Notice(x.level, x.title, onClick = { a.alert(x, line) }) }
                l.book?.let { k -> Row(Modifier.fillMaxWidth().clip(Soft).background(if (k.call) c.lateSoft else c.sunk).then(if (k.site.isNotEmpty()) Modifier.tap(onClick = { a.site(k.site) }) else Modifier).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(if (k.call) Ic.Phone else Ic.Ticket, null, Modifier.size(19.dp), if (k.call) c.late else c.ink2); Column(Modifier.weight(1f)) { Txt(k.words(), style = Ui.t.label); if (k.site.isNotEmpty()) Txt(tr("Le site du réseau", "The network's website"), style = Ui.t.small, color = c.accent) } } }
                l.board?.let { b -> Column(Modifier.fillMaxWidth().clip(Soft).background(c.sunk).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) { Txt(buildAnnotatedString { append(tr("Montez ", "Board ")); append(b.words()); if (b.of > 0) withStyle(SpanStyle(color = c.ink2, fontWeight = FontWeight.Normal)) { append(tr(", voiture ${b.car} sur ${b.of}", ", car ${b.car} of ${b.of}")) } }, style = Ui.t.item); if (b.goal.isNotEmpty()) Txt(b.goal, style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = c.ink2); Cars(b, line)
                    if (b.mine) Txt(tr("Votre repère. Le changer", "Your own mark. Change it"), Modifier.clip(Tight).tap { a.seat(i, null) }.padding(vertical = 3.dp), Ui.t.label, c.accent) } } ?: if (line.mode.heavy || line.mode == Mode.METRO) SeatAsk(line) { a.seat(i, it) } else Unit
                val more = others.filter { it.time > now - 20_000 && kotlin.math.abs(it.time - l.start) > 40_000 }.take(4)
                if (more.isNotEmpty()) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { Txt(tr("Autres départs", "Other departures"), style = Ui.t.small, color = c.ink3); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { more.forEach { d -> Row(Modifier.clip(Tight).background(c.sunk).tap(tr("Prendre ce départ", "Take this one"), onClick = { a.take(i, d) }).heightIn(min = 38.dp).padding(horizontal = 11.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (d.live) Live(size = 10.dp); Txt(d.hm, style = Ui.t.label.copy(textDecoration = if (d.cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null), color = if (d.cancelled) c.bad else c.ink) } } } }
                val n = l.calls.size - 2; val words = count(l.hops, "arrêt", "stop") + " · ${l.minutes} min"
                Row(Modifier.clip(Tight).then(if (n > 0) Modifier.tap(onClick = { open = !open }) else Modifier).heightIn(min = 36.dp).padding(end = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Txt(words, style = Ui.t.label, color = if (n > 0) c.accent else c.ink2); if (n > 0) Icon(Ic.Down, null, Modifier.size(14.dp).rotate(if (open) 180f else 0f), c.accent) }
            }
        }
        AnimatedVisibility(open) { Column { l.calls.drop(1).dropLast(1).forEach { x -> Small(x, color, now) { a.stop(x) } } } }
        // Quand un autre véhicule part du même arrêt, l'étape suivante le dit elle-même.
        StopLine(l.to, l.end, color, null, plan = if (l.live) l.planEnd else null, onClick = { a.stop(l.to) }) { l.exit?.let { e -> Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Ic.Exit, null, Modifier.size(15.dp), c.ink2); Txt(tr("Sortie ", "Exit ") + e.words(), style = Ui.t.label, color = c.ink2, lines = 2) } } }
    }
}

/** Aucune donnée publique ne dit où monter ici : la rame est là quand même, et la voiture que l'on touche est retenue. */
@Composable
fun SeatAsk(line: Line, modifier: Modifier = Modifier, title: String = tr("Où sera la sortie ? Touchez la voiture, c'est retenu", "Where is the exit? Touch the car, it is kept"), onPick: (Board.Zone) -> Unit) = Column(modifier.fillMaxWidth().clip(Soft).background(Ui.c.sunk).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) { Txt(title, style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = Ui.c.ink2); Cars(null, line, onPick = onPick) }

@Composable
private fun Rail(color: Color, content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 12.dp)) { Spacer(Modifier.width(HOUR)); Box(Modifier.width(RAIL).fillMaxHeight().drawBehind { drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 9.dp.toPx()) }); Box(Modifier.weight(1f)) { content() } }

@Composable
private fun Small(x: Call, color: Color, now: Long, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(give = 1f, onClick = onClick).height(IntrinsicSize.Min).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    val t = x.time; val gone = t != null && t < now; Txt(t?.let(Times::hm).orEmpty(), Modifier.width(HOUR), Ui.t.label, if (gone) Ui.c.ink3 else Ui.c.ink2, align = androidx.compose.ui.text.style.TextAlign.End)
    Box(Modifier.width(RAIL).heightIn(min = 34.dp).fillMaxHeight().drawBehind { val m = Offset(size.width / 2, size.height / 2); drawLine(color, Offset(m.x, 0f), Offset(m.x, size.height), 9.dp.toPx()); drawCircle(Color.White, 2.8.dp.toPx(), m) })
    Txt(x.name, Modifier.weight(1f).padding(vertical = 6.dp), Ui.t.body.copy(textDecoration = if (x.skipped) androidx.compose.ui.text.style.TextDecoration.LineThrough else null), if (gone || x.skipped) Ui.c.ink3 else Ui.c.ink)
}

@Composable
private fun WalkStep(l: Leg, i: Int, first: Boolean, last: Boolean, a: DetailActions) {
    val c = Ui.c; var open by remember { mutableStateOf(false) }; val steps = l.steps.filter { it.meters > 0 && (it.street.isNotEmpty() || it.turn != Turn.STRAIGHT) }
    Column(Modifier.background(c.card).animateContentSize()) {
        if (first) StopLine(l.from, l.start, null, null)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 12.dp)) {
            Spacer(Modifier.width(HOUR)); val dots = c.walk
            Canvas(Modifier.width(RAIL).fillMaxHeight()) { val n = (size.height / 9.dp.toPx()).toInt().coerceAtLeast(2); for (k in 0 until n) drawCircle(dots, 2.1.dp.toPx(), Offset(size.width / 2, size.height * (k + 0.5f) / n)) }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().clip(Soft).then(if (steps.isNotEmpty()) Modifier.tap(onClick = { open = !open }) else Modifier).heightIn(min = 46.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(c.sunk), Alignment.Center) { Icon(if (l.mode == Mode.BIKE) Ic.Bike else Ic.Walk, null, Modifier.size(21.dp), c.ink) }
                    Column(Modifier.weight(1f)) { Txt((if (l.mode == Mode.BIKE) tr("Roulez ", "Ride ") else tr("Marchez ", "Walk ")) + Times.span(l.minutes.coerceAtLeast(1)), style = Ui.t.strong); Txt(if (l.meters > 0) Geo.words(l.meters) + (if (l.to.name.isNotEmpty()) tr(" jusqu'à ", " to ") + l.to.name else "") else l.to.name, style = Ui.t.label.copy(fontWeight = FontWeight.Normal), color = c.ink3, lines = 2) }
                    if (steps.isNotEmpty()) Icon(Ic.Down, tr("Voir les rues", "Show the streets"), Modifier.size(16.dp).rotate(if (open) 180f else 0f), c.ink3)
                }
                if (open) steps.forEach { x -> Row(Modifier.padding(start = 9.dp, top = 8.dp), Arrangement.spacedBy(19.dp), Alignment.CenterVertically) { Icon(x.turn.icon(), null, Modifier.size(20.dp), c.ink2); Txt(if (x.turn == Turn.STRAIGHT) x.street.ifEmpty { Guidance.verb(x.turn) } else Guidance.verb(x.turn) + if (x.street.isEmpty()) "" else ", " + x.street, Modifier.weight(1f), Ui.t.label); Txt(Geo.words(x.meters), style = Ui.t.label, color = c.ink3) } }
            }
        }
        if (last) StopLine(l.to, l.end, null, null, true)
    }
}

fun Turn.icon() = when (this) { Turn.STRAIGHT -> Ic.Ahead; Turn.LEFT -> Ic.Left; Turn.RIGHT -> Ic.Right; Turn.SLIGHT_LEFT -> Ic.SlightLeft; Turn.SLIGHT_RIGHT -> Ic.SlightRight; Turn.UTURN -> Ic.UTurn; Turn.STAIRS -> Ic.Stairs; Turn.LIFT -> Ic.Lift; Turn.ARRIVE -> Ic.Flag }
