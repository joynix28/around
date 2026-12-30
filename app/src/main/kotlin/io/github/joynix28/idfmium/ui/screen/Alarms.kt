// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.notify.Notices
import io.github.joynix28.idfmium.notify.Planner
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.Ask
import io.github.joynix28.idfmium.ui.view.Wheel
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.format.TextStyle

@Composable
fun Bar(title: String, pad: PaddingValues, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Ic.Back, tr("Retour", "Back")) { Nav.back() }; Txt(title, Modifier.weight(1f).padding(start = 6.dp), Ui.t.head, lines = 1); end() }

private fun day(d: Int) = DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, Lang.locale).removeSuffix(".")
fun hour(m: Int) = "%d:%02d".format(m / 60, m % 60)
fun days(s: Set<Int>) = when { s.size == 7 -> tr("tous les jours", "every day"); s == setOf(1, 2, 3, 4, 5) -> tr("du lundi au vendredi", "Monday to Friday"); s == setOf(6, 7) -> tr("le week-end", "at weekends"); else -> s.sorted().joinToString(", ") { day(it) } }
/** « demain à 5:30 ». */
private fun when_(t: Long, now: Long) = Times.dayLabel(t, now) + tr(" à ", " at ") + Times.hm(t)

/** Ce qu'il faut pour qu'un trajet surveillé prévienne vraiment. */
@Composable
fun Reliable() { Phone.turn; val c = Graph.app; val notes = Notices.allowed(c); val awake = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName); val exact = Planner.exact(c); val mi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco") && !Graph.store.flag("demarrage"); if (notes && awake && exact && !mi) return
    Card(color = Ui.c.lateSoft) { Column(Modifier.padding(vertical = 4.dp)) {
        if (!notes) Item(Ic.Bell, tr("Autoriser les notifications", "Allow notifications"), note = tr("Sans elles, rien ne peut vous prévenir", "Without them, nothing can tell you"), tint = Ui.c.late) { if (Build.VERSION.SDK_INT >= 33) Phone.ask("android.permission.POST_NOTIFICATIONS") { ok -> if (!ok) Phone.start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) } else Phone.start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)) }
        if (!awake) Item(Ic.Battery, tr("Laisser travailler en arrière-plan", "Allow background work"), note = tr("Xiaomi, Samsung et d'autres endorment les applications ; ceci évite un oubli", "Xiaomi, Samsung and others put apps to sleep; this avoids a miss"), tint = Ui.c.late) { @Suppress("BatteryLife") Phone.start(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.packageName))) }
        if (mi) Item(Ic.Bolt, tr("Démarrage automatique", "Autostart"), note = tr("Réglage propre à Xiaomi : activez Idfmium dans la liste", "A Xiaomi setting: turn Idfmium on in the list"), tint = Ui.c.late) { Graph.store.flag("demarrage", true); Phone.turn++; runCatching { (Phone.activity ?: c).startActivity(Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Phone.app() } }
        if (!exact && Build.VERSION.SDK_INT >= 31) Item(Ic.AlarmFill, tr("Prévenir à l'heure exacte", "Tell me at the exact time"), note = tr("Sinon, l'alerte peut avoir quelques minutes de retard", "Otherwise the alert may be a few minutes late"), tint = Ui.c.late) { Phone.start(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + c.packageName))) }
    } } }

class AlarmsPage : Page() {
    @Composable
    override fun Show(pad: PaddingValues) { val mine by Graph.store.mine.collectAsState(); val now = rememberNow(30_000)
        Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Bar(tr("Trajets surveillés", "Watched trips"), pad) { IconButton(Ic.Plus, tr("Ajouter", "Add"), tint = Ui.c.accent, onClick = ::add) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 32.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Reliable() }
                if (mine.alarms.isEmpty()) item { Empty(Ic.AlarmFill, tr("Partez sans regarder l'heure", "Leave without checking the time"), tr("Choisissez un trajet, des jours et une heure. Idfmium vérifie les horaires en direct, puis vous dit quand partir et ce qui a changé.", "Choose a trip, days and a time. Idfmium checks live times, then tells you when to leave and what has changed."), action = tr("Surveiller un trajet", "Watch a trip"), onAction = ::add) }
                items(mine.alarms, { it.id }) { a -> Card(onClick = { Nav.open(AlarmPage(a.trip, a)) }) { Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt((if (a.arrive) tr("Arriver à ", "Arrive at ") else tr("Partir à ", "Leaving at ")) + hour(a.minute), style = Ui.t.title, color = if (a.on) Ui.c.ink else Ui.c.ink3); Txt(a.trip.title + ", " + days(a.days), style = Ui.t.strong, color = Ui.c.ink2); val n = Planner.checks(a, now).firstOrNull(); if (n != null) Txt(tr("Prochaine vérification ", "Next check ") + when_(n.at, now), style = Ui.t.small, color = Ui.c.ink3) }; Box(Modifier.tap(role = Role.Switch, label = tr("Activer", "Turn on")) { Graph.store.keep { m -> m.copy(alarms = m.alarms.map { if (it.id == a.id) it.copy(on = !it.on) else it }) }; Planner.set(Graph.app) }.padding(8.dp)) { Toggle(a.on) } } } }
            } } }
    private fun add() { val t = Graph.store.mine.value.trips; if (t.isEmpty()) Nav.search(tr("Aller où ?", "Go where?"), here = false) { to -> Nav.back(); Nav.search(tr("Partir d'où ?", "Leave from where?")) { from -> Nav.back(); Nav.open(AlarmPage(Trip(id(), "", if (from.kind == Kind.HERE) null else from, to))) } } else Nav.sheet = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) { Txt(tr("Quel trajet ?", "Which trip?"), style = Ui.t.title); Card(color = Ui.c.sunk) { t.forEach { x -> Item(Ic.Route, x.title, note = (x.from?.name ?: tr("Ma position", "My location")) + " → " + x.to.name) { Nav.sheet = null; Nav.open(AlarmPage(x)) } }; Item(Ic.Plus, tr("Un autre trajet", "Another trip"), tint = Ui.c.accent) { Nav.sheet = null; Nav.search(tr("Aller où ?", "Go where?"), here = false) { to -> Nav.back(); Nav.search(tr("Partir d'où ?", "Leave from where?")) { from -> Nav.back(); Nav.open(AlarmPage(Trip(id(), "", if (from.kind == Kind.HERE) null else from, to))) } } } } } } }
}

class AlarmPage(private val trip: Trip, private val old: Alarm? = null, start: Int? = null) : Page() {
    private var a by mutableStateOf(old ?: Alarm(id(), trip, setOf(1, 2, 3, 4, 5), start ?: 480)); private var testing by mutableStateOf(false)
    @Composable
    override fun Show(pad: PaddingValues) { val now = rememberNow(30_000)
        Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Bar(tr("Surveiller ce trajet", "Watch this trip"), pad) { if (old != null) IconButton(Ic.Trash, tr("Supprimer", "Delete"), tint = Ui.c.bad) { Graph.store.keep { m -> m.copy(alarms = m.alarms.filter { it.id != old.id }) }; Planner.set(Graph.app); Nav.back() } }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(20.dp)) {
                Column { Txt(trip.title, style = Ui.t.title); Txt((trip.from?.name ?: tr("Ma position", "My location")) + " → " + trip.to.name, style = Ui.t.strong, color = Ui.c.ink3) }
                Choices(listOf(false, true), a.arrive, { if (it) tr("Arriver avant", "Arrive by") else tr("Partir vers", "Leave around") }) { a = a.copy(arrive = it) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Wheel((0..23).toList(), a.minute / 60, tr("Heure", "Hour"), Modifier.weight(1f)) { a = a.copy(minute = it * 60 + a.minute % 60) }; Txt(":", style = Ui.t.clock); Wheel((0..55 step 5).toList(), a.minute % 60 / 5 * 5, tr("Minutes", "Minutes"), Modifier.weight(1f)) { a = a.copy(minute = a.minute / 60 * 60 + it) } }
                Ask(tr("Les jours", "Days")) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for (d in 1..7) { val on = d in a.days; Box(Modifier.size(43.dp).clip(CircleShape).background(if (on) Ui.c.accent else Ui.c.sunk).tap(DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Lang.locale), role = Role.Checkbox) { a = a.copy(days = if (on) a.days - d else a.days + d) }, Alignment.Center) { Txt(day(d).take(3), style = Ui.t.label, color = if (on) Ui.c.onAccent else Ui.c.ink2) } } } }
                Ask(tr("Me prévenir avant de partir", "Tell me before leaving")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf(5, 10, 15, 20, 30, 45, 60)) Chip("$x min", on = a.lead == x) { a = a.copy(lead = x) } } }
                Ask(tr("Vérifier à l'avance", "Check ahead")) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (x in listOf(0, 1, 2, 4)) Chip(if (x == 0) tr("Non", "No") else tr("Toutes les $x h", "Every $x h").replace("Toutes les 1 h", "Toutes les heures").replace("Every 1 h", "Every hour"), on = a.every == x) { a = a.copy(every = x) } }; Txt(if (a.every == 0) tr("Une seule recherche, juste avant de partir.", "One search only, just before leaving.") else tr("Dès la veille au soir. Vous n'êtes prévenu que d'un problème : travaux, suppression, retard.", "From the evening before. You are only told about a problem: works, cancellation, delay."), style = Ui.t.label, color = Ui.c.ink3) }
                Card { Item(Ic.Bell, tr("Seulement en cas de problème", "Only when there is a problem"), note = tr("Aucune notification si tout va bien", "No notification when all is well"), on = a.quiet) { a = a.copy(quiet = !a.quiet) } }
                val l = Planner.checks(a.copy(on = true), now, 7).take(3); if (l.isNotEmpty()) Txt(tr("Prochaines vérifications : ", "Next checks: ") + l.joinToString(", ") { when_(it.at, now) } + ".", style = Ui.t.label, color = Ui.c.ink3)
                Reliable()
                QuietButton(if (testing) tr("Recherche en cours", "Searching") else tr("Essayer maintenant", "Try it now"), Modifier.fillMaxWidth(), Ic.Test, enabled = !testing) { testing = true; scope.launch { val ok = runCatching { Planner.trip(Graph.app, Planner.Check(a, System.currentTimeMillis(), System.currentTimeMillis(), true), true) }.getOrDefault(false); testing = false; Nav.tell(if (!Notices.allowed(Graph.app)) tr("Recherche faite, mais les notifications sont refusées.", "Search done, but notifications are denied.") else if (ok) tr("Notification envoyée", "Notification sent") else tr("La recherche a échoué. Vérifiez le départ et la connexion.", "The search failed. Check the start and the connection."), bad = !ok) } }
            }
            Box(Modifier.fillMaxWidth().background(Ui.c.card).padding(16.dp).padding(bottom = pad.calculateBottomPadding())) { MainButton(tr("Enregistrer", "Save"), Modifier.fillMaxWidth(), Ic.Check, enabled = a.days.isNotEmpty()) { Graph.store.keep { m -> m.copy(alarms = m.alarms.filter { it.id != a.id } + a.copy(on = true)) }; Notices.channels(Graph.app); Planner.set(Graph.app); Nav.back(); val n = Planner.checks(a, System.currentTimeMillis()).firstOrNull(); Nav.tell(tr("C'est noté. Première vérification ", "Noted. First check ") + (n?.let { when_(it.at, System.currentTimeMillis()) } ?: "")); if (!Notices.allowed(Graph.app) && Build.VERSION.SDK_INT >= 33) Phone.ask("android.permission.POST_NOTIFICATIONS") } }
        } }
}
