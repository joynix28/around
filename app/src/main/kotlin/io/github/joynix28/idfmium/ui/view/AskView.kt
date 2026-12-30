// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.abs

/** Une roue que l'on fait tourner. */
@Composable
fun Wheel(all: List<Int>, now: Int, label: String, modifier: Modifier = Modifier, show: (Int) -> String = { "%02d".format(it) }, onPick: (Int) -> Unit) {
    val row = 46.dp; val start = all.indexOfFirst { it == now }.coerceAtLeast(0); val s = rememberLazyListState(start); val scope = rememberCoroutineScope(); val at by remember { derivedStateOf { val i = s.layoutInfo; val mid = (i.viewportStartOffset + i.viewportEndOffset) / 2; i.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index ?: start } }
    LaunchedEffect(at) { onPick(all[at.coerceIn(all.indices)]) }
    LaunchedEffect(now) { val i = all.indexOf(now); if (i >= 0 && i != at && !s.isScrollInProgress) s.animateScrollToItem(i) }
    Box(modifier.height(row * 3).semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..all.lastIndex.toFloat(), all.size); setProgress { v -> scope.launch { s.scrollToItem(v.toInt().coerceIn(all.indices)) }; true } }, Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(row).clip(RoundedCornerShape(14.dp)).background(Ui.c.sunk))
        LazyColumn(Modifier.fillMaxSize(), s, PaddingValues(vertical = row), horizontalAlignment = Alignment.CenterHorizontally, flingBehavior = rememberSnapFlingBehavior(s)) { items(all.size) { i -> Box(Modifier.fillMaxWidth().height(row).tap(give = 1f) { scope.launch { s.animateScrollToItem(i) } }, Alignment.Center) { Txt(show(all[i]), Modifier.graphicsLayer { alpha = if (i == at) 1f else 0.35f }, Ui.t.clock) } } }
    }
}

/** Partir maintenant, partir à, arriver avant. */
@Composable
fun TimeView(at: Long?, arrive: Boolean, clock: String? = null, onDone: (Long?, Boolean) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), Arrangement.spacedBy(16.dp)) {
    val z = Times.zone(clock); val now = remember { System.currentTimeMillis() }; val t0 = remember { java.time.Instant.ofEpochMilli(at ?: now).atZone(z) }; val today = Times.day(now, clock); var kind by remember { mutableIntStateOf(if (at == null) 0 else if (arrive) 2 else 1) }; var day by remember { mutableIntStateOf((t0.toLocalDate().toEpochDay() - today.toEpochDay()).toInt().coerceIn(0, 29)) }; var h by remember { mutableIntStateOf(t0.hour) }; var m by remember { mutableIntStateOf(t0.minute / 5 * 5) }
    Txt(tr("Quand ?", "When?"), style = Ui.t.title); Choices(listOf(0, 1, 2), kind, { listOf(tr("Maintenant", "Now"), tr("Partir à", "Leave at"), tr("Arriver avant", "Arrive by"))[it] }) { kind = it }
    if (kind != 0) {
        Picks((0..29).toList(), day, { dayName(it, now, clock) }, PaddingValues()) { day = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Wheel((0..23).toList(), h, tr("Heure", "Hour"), Modifier.weight(1f)) { h = it }; Txt(":", style = Ui.t.clock); Wheel((0..55 step 5).toList(), m, tr("Minutes", "Minutes"), Modifier.weight(1f)) { m = it } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf(15, 30, 60)) Chip("+ " + Times.span(x)) { val n = today.plusDays(day.toLong()).atTime(LocalTime.of(h, m)).atZone(z).plusMinutes(x.toLong()); day = (n.toLocalDate().toEpochDay() - today.toEpochDay()).toInt().coerceIn(0, 29); h = n.hour; m = n.minute / 5 * 5 } }
    }
    MainButton(tr("Chercher", "Search"), Modifier.fillMaxWidth(), Ic.Search) { if (kind == 0) onDone(null, false) else onDone(today.plusDays(day.toLong()).atTime(h, m).atZone(z).toInstant().toEpochMilli(), kind == 2) }
}

/** Ce que l'on accepte d'un trajet. */
@Composable
fun WishesView(w0: Wishes, title: String = tr("Options du trajet", "Trip options"), action: String = tr("Appliquer", "Apply"), onDone: (Wishes) -> Unit) { var w by remember { mutableStateOf(w0) }
  SheetColumn(18.dp, foot = { QuietButton(tr("Remettre", "Reset"), Modifier.weight(1f)) { w = Wishes(w.at, w.arrive) }; MainButton(action, Modifier.weight(1.5f)) { onDone(w) } }) { Txt(title, style = Ui.t.title)
    Card(color = Ui.c.sunk) { Item(Ic.Walk, tr("Marcher le moins possible", "Walk as little as possible"), on = w.lessWalk) { w = w.copy(lessWalk = !w.lessWalk) }; Item(Ic.Swap, tr("Éviter les correspondances", "Avoid changes"), on = w.fewChanges) { w = w.copy(fewChanges = !w.fewChanges) }; Item(Ic.Bus, tr("Bus de quartier seulement", "Local buses only"), note = tr("Celui qui mène à la gare, oui ; les cars, les express et les longs trajets en bus, non", "The one to the station, yes; coaches, express and long bus rides, no"), on = w.localBus) { w = w.copy(localBus = !w.localBus) }; Item(Ic.Wheelchair, tr("Accessible en fauteuil", "Wheelchair accessible"), note = tr("Gares et bus équipés, ascenseurs en panne signalés", "Equipped stations and buses, broken lifts reported"), on = w.wheelchair) { w = w.copy(wheelchair = !w.wheelchair) } }
    Ask(tr("Je préfère", "I prefer")) { Choices(Taste.entries, w.taste, { when (it) { Taste.ANY -> tr("Peu importe", "Either"); Taste.RAIL -> tr("Le train", "Trains"); Taste.BUS -> tr("Le bus", "Buses") } }) { w = w.copy(taste = it) } }
    Ask(tr("Je marche", "I walk")) { Choices(Pace.entries, w.pace, { when (it) { Pace.SLOW -> tr("Doucement", "Slowly"); Pace.NORMAL -> tr("Normalement", "Normally"); Pace.FAST -> tr("Vite", "Fast") } }) { w = w.copy(pace = it) } }
    Ask(tr("Marche maximale", "Longest walk")) { Picks(listOf(5, 10, 15, 20, 30, 45), w.maxWalk, { "$it min" }, PaddingValues()) { w = w.copy(maxWalk = it) } }
    Ask(tr("Ne pas prendre", "Do not use")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf(Mode.METRO, Mode.RER, Mode.TRAIN, Mode.TRAM, Mode.BUS, Mode.CABLE)) Chip(x.label(), icon = x.icon(), on = x in w.avoid) { w = w.copy(avoid = if (x in w.avoid) w.avoid - x else w.avoid + x) } } }
  } }

/** « Aujourd'hui », « Demain », « Sam. 2 janv. » : le jour qui vient dans [d] jours. */
fun dayName(d: Int, now: Long, clock: String?) = Words.cap(Times.dayLabel(Times.day(now, clock).plusDays(d.toLong()).atTime(12, 0).atZone(Times.zone(clock)).toInstant().toEpochMilli(), now, clock))

@Composable fun Ask(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { Txt(title, style = Ui.t.item); content() }
/** Un champ de texte simple. */
@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, end: @Composable () -> Unit = {}, onType: (String) -> Unit) = Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.c.sunk).heightIn(min = 54.dp).padding(start = 16.dp, end = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    if (icon != null) Icon(icon, null, Modifier.size(19.dp), Ui.c.ink3)
    Box(Modifier.weight(1f)) { if (value.isEmpty()) Txt(hint, style = Ui.t.strong.copy(fontWeight = FontWeight.Normal), color = Ui.c.ink3, lines = 1); androidx.compose.foundation.text.BasicTextField(value, onType, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = Ui.t.strong.copy(color = Ui.c.ink), singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(Ui.c.accent), visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Text)) }
    end()
}
