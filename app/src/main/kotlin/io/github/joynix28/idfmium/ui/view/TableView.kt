// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*
import java.time.Instant

/** Une heure de la journée, et ce qui part pendant elle. @param index 3 à 27 : après minuit, c'est encore la même nuit. */
class Hour(val index: Int, val at: List<Departure>) { val label get() = "${index % 24}" }

/** La fiche horaire telle qu'on la lit au poteau. @param marks une lettre pour chaque destination qui n'est pas la principale. */
class Timetable(all: List<Departure>, clock: String?) {
    val rows = all.sortedBy { it.plan ?: it.time }
    val main: String = rows.groupingBy { it.toward }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
    val marks: Map<String, Char> = rows.map { it.toward }.filter { it != main }.distinct().take(20).withIndex().associate { (i, t) -> t to 'a' + i }
    private val zone = Times.zone(clock); private fun hour(t: Long): Int = Instant.ofEpochMilli(t).atZone(zone).hour.let { if (it < 3) it + 24 else it }
    val hours: List<Hour> = rows.groupBy { hour(it.plan ?: it.time) }.toSortedMap().map { (h, l) -> Hour(h, l) }
    /** L'écart habituel entre deux passages en journée, en minutes : du plus serré au plus lâche, sans les extrêmes. */
    val pace: IntRange? = rows.map { it.plan ?: it.time }.filter { hour(it) in 7..20 }.zipWithNext { a, b -> ((b - a) / 60_000).toInt() }.filter { it in 1..90 }.sorted().takeIf { it.size >= 8 }?.let { it[it.size / 5]..it[it.size * 4 / 5] }
}

/** @param ways où l'on va, quai par quai. @param day jours après aujourd'hui. @param until dernier jour publié par le réseau, quand on le connaît. */
class TableState(val line: Line, val stop: Place, val ways: List<String>, val way: Int, val day: Int, val table: Timetable?, val error: String? = null, val until: String? = null)
interface TableActions { fun back(); fun way(i: Int); fun day(i: Int); fun open(d: Departure); fun retry() }

@Composable
fun TableView(s: TableState, now: Long, a: TableActions, pad: PaddingValues = PaddingValues()) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) {
    val c = Ui.c; val list = rememberLazyListState(); val t = s.table; val clock = s.stop.clock; val hourNow = Instant.ofEpochMilli(now).atZone(Times.zone(clock)).hour.let { if (it < 3) it + 24 else it }
    Column(Modifier.fillMaxWidth().background(c.card).padding(top = pad.calculateTopPadding())) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Back, tr("Retour", "Back"), onClick = a::back); Txt(tr("Fiche horaire", "Timetable"), Modifier.weight(1f).padding(start = 4.dp), Ui.t.item, c.ink3) }
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Badge(s.line, size = 46.dp); Column(Modifier.weight(1f)) { Txt(s.stop.name, style = Ui.t.title, lines = 2); val town = listOf(s.stop.detail, s.line.network).filter { it.isNotEmpty() }.distinct().joinToString(" · "); if (town.isNotEmpty()) Txt(town, style = Ui.t.label, color = c.ink3, lines = 1) } }
        if (s.ways.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 14.dp), Arrangement.spacedBy(8.dp)) { s.ways.forEachIndexed { i, w -> Chip("→ $w", on = i == s.way) { a.way(i) } } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { val today = Times.day(now, clock); for (d in 0..30) Chip(Words.cap(Times.dayLabel(today.plusDays(d.toLong()).atTime(12, 0).atZone(Times.zone(clock)).toInstant().toEpochMilli(), now, clock)), on = d == s.day) { a.day(d) } }
    }
    // L'heure qu'il est arrive d'elle-même sous les yeux.
    LaunchedEffect(t) { if (t != null && s.day == 0) { val i = t.hours.indexOfFirst { it.index >= hourNow }; if (i > 1) list.animateScrollToItem(i) } }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            t == null && s.error != null -> item { Empty(Ic.Clock, tr("Horaires indisponibles", "Times unavailable"), s.error, action = tr("Réessayer", "Try again"), onAction = a::retry) }
            t == null -> items(5) { Ghost(72.dp) }
            t.rows.isEmpty() -> item { Empty(Ic.Calendar, tr("Rien ce jour-là", "Nothing that day"), if (s.until != null) tr("Ce réseau a publié ses horaires jusqu'au ${s.until}. La suite n'est pas encore connue.", "This network has published its times until ${s.until}. What follows is not known yet.") else tr("Aucun passage de cette ligne n'est publié pour ce jour. Elle ne roule peut-être pas, ou le réseau n'a pas encore publié ses horaires.", "No departure of this line is published for this day. It may not run, or the network has not published its times yet.")) }
            else -> {
                item("bilan") { Rhythm(s.line, t, if (s.day == 0) hourNow else -1, clock) }
                t.hours.forEach { h -> item("h${h.index}") { HourRow(h, t, s.line, if (s.day == 0) now else 0L, s.day == 0 && h.index == hourNow, a) } }
                if (t.marks.isNotEmpty()) item("notes") { Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(7.dp)) { t.marks.forEach { (to, k) -> Row(Modifier, Arrangement.spacedBy(10.dp)) { Txt("$k", Modifier.width(16.dp), Ui.t.strong.copy(fontWeight = FontWeight.Bold), c.accent); Txt(tr("vers ", "to ") + to, Modifier.weight(1f), Ui.t.label) } } } } }
                item("source") { Txt(tr("Horaires prévus, publiés par le réseau et servis par Transitous. Touchez une heure pour voir toute la course.", "Planned times, published by the network and served by Transitous. Tap a time to see the whole trip."), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), Ui.t.small, c.ink3) }
            }
        }
    }
}

/** La journée d'un coup d'œil : premier, dernier, et combien il en passe à chaque heure. */
@Composable
private fun Rhythm(l: Line, t: Timetable, hour: Int, clock: String?) { val c = Ui.c; val most = t.hours.maxOf { it.at.size }; var on by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { on = true }; val k by animateFloatAsState(if (on) 1f else 0f, tween(620, easing = Motion.out), label = "levée")
    Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth()) { @Composable fun fact(a: String, b: String) = Column(Modifier.weight(1f)) { Txt(a, style = Ui.t.small, color = c.ink3); Txt(b, style = Ui.t.title) }
            fact(tr("Premier", "First"), Times.hm(t.rows.first().let { it.plan ?: it.time }, clock)); fact(tr("Dernier", "Last"), Times.hm(t.rows.last().let { it.plan ?: it.time }, clock)); fact(tr("Passages", "Services"), "${t.rows.size}") }
        t.pace?.let { p -> Txt(if (p.first == p.last || p.last - p.first <= 1) tr("En journée, un toutes les ${p.last} min environ", "By day, one every ${p.last} min or so") else tr("En journée, un toutes les ${p.first} à ${p.last} min", "By day, one every ${p.first} to ${p.last} min"), style = Ui.t.label, color = c.ink2) }
        val color = c.line(l.color).color(); val pale = c.sunk; val words = t.hours.joinToString(", ") { "${it.label} h : ${it.at.size}" }
        Canvas(Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = words }) { val from = t.hours.first().index; val n = t.hours.last().index - from + 1; val w = size.width / n; val gap = minOf(w * 0.22f, 4.dp.toPx())
            for (i in 0 until n) { val h = t.hours.firstOrNull { it.index == from + i }; val v = (h?.at?.size ?: 0) / most.toFloat() * k; val y = size.height * v; drawRoundRect(pale, Offset(i * w + gap / 2, 0f), Size(w - gap, size.height), CornerRadius(4.dp.toPx())); if (y > 0) drawRoundRect(color.copy(alpha = if (hour < 0 || from + i == hour) 1f else 0.55f), Offset(i * w + gap / 2, size.height - y), Size(w - gap, y), CornerRadius(4.dp.toPx())) } }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { val a = t.hours.first(); val b = t.hours.last(); for (h in listOf(a.index, (a.index + b.index) / 2, b.index).distinct()) Txt("${h % 24} h", style = Ui.t.small, color = c.ink3) }
    } }
}

/** Une heure, ses minutes. Celle d'après est entourée ; celles d'avant s'effacent. */
@Composable
private fun HourRow(h: Hour, t: Timetable, l: Line, now: Long, here: Boolean, a: TableActions) { val c = Ui.c; val next = if (now > 0) t.rows.firstOrNull { !it.cancelled && it.time > now } else null
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).height(IntrinsicSize.Min)) {
        Box(Modifier.width(58.dp).fillMaxHeight().background(if (here) l.color.color() else c.sunk), Alignment.TopCenter) { Txt(h.label, Modifier.padding(top = 13.dp), Ui.t.title, if (here) l.ink.color() else c.ink) }
        FlowRow(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp)) { h.at.forEach { d -> val at = d.plan ?: d.time; val past = now > 0 && d.time < now - 30_000; val mine = d === next; val mark = t.marks[d.toward]
            Row(Modifier.clip(RoundedCornerShape(11.dp)).then(if (mine) Modifier.background(c.accent) else Modifier).tap(Times.hm(at, d.clock) + ", " + d.toward, give = 0.92f) { a.open(d) }.heightIn(min = 40.dp).widthIn(min = 42.dp).padding(horizontal = 8.dp).graphicsLayer { alpha = if (past) 0.38f else 1f }, Arrangement.Center, Alignment.CenterVertically) {
                Txt(Times.hm(at, d.clock).substringAfter(':'), style = Ui.t.item.copy(fontWeight = if (mine) FontWeight.Bold else FontWeight.Medium, textDecoration = if (d.cancelled) TextDecoration.LineThrough else null), color = if (mine) c.onAccent else if (d.cancelled) c.bad else c.ink)
                if (mark != null) Txt("$mark", Modifier.padding(start = 1.dp, bottom = 7.dp), Ui.t.small.copy(fontWeight = FontWeight.Bold), if (mine) c.onAccent else c.accent) } } }
    }
}
