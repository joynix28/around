// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.guide.Guide
import io.github.joynix28.idfmium.guide.Small
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.map.Aim
import io.github.joynix28.idfmium.ui.map.Chart
import io.github.joynix28.idfmium.ui.view.*
import kotlinx.coroutines.*

/** Ce que les vues montrent du guidage, en grand comme en petit. */
private fun state(s: Guide.State, p: Prefs, askSeat: Boolean = false) = LiveState(s.journey, s.cue, p.voice, s.checked, s.others, s.missed, s.news ?: s.trouble, askSeat, s.gps, s.fix, s.better?.why, s.better?.journey, s.better?.busy == true, s.better?.quick == true, s.coming, s.changed?.why)

/**
 * La carte suit le guidage : au sol dans le sens de la marche, plus haut dans un véhicule. À l'arrêt, elle montre
 * à la fois nous et le bus qui vient. @param small dans la petite fenêtre, d'un peu plus loin.
 */
@Composable
private fun FollowMap(chart: Chart, s: Guide.State, northUp: Boolean, small: Boolean = false) { val view = LocalView.current; val q = s.cue; val far = if (small) 1.0 else 0.0
    LaunchedEffect(s) { chart.journey = s.journey; chart.cue = s.cue; chart.me = s.fix; val l = s.journey.legs.drop(q.leg).firstOrNull { it.ride }; chart.vehicles = s.vehicles.filter { v -> l != null && v.line.id == l.line!!.id && (v.id == s.coming?.id || Words.alike(v.toward, l.toward) > 0.4 || v.mission == l.mission && l.mission.isNotEmpty()) } }
    Seen { Graph.where.heading { view.display?.rotation ?: 0 }.collect { chart.heading = it } }
    val bus = if (q.phase == Phase.WAIT) s.vehicles.firstOrNull { it.id == s.coming?.id }?.pt?.takeIf { p -> val at = q.here ?: s.journey.legs[q.leg].from.pt; Geo.meters(p, at) in 60.0..4_000.0 } else null
    LaunchedEffect(q.here, q.leg, q.phase, chart.free, northUp, small, q.heading?.let { (it / 12).toInt() }, bus?.let { (it.lat * 1_500).toInt() to (it.lon * 1_500).toInt() }) { if (chart.free) return@LaunchedEffect; val at = q.here ?: s.journey.legs.getOrNull(q.leg)?.from?.pt ?: return@LaunchedEffect
        chart.aim = when (q.phase) { Phase.WALK -> if (northUp) Aim(listOf(at), 17.0 - far) else Aim(listOf(at), 17.3 - far, up = q.heading, tilt = 48.0); Phase.WAIT -> if (bus != null) Aim(listOf(at, bus)) else Aim(listOf(at), 16.2 - far); Phase.RIDE -> Aim(listOf(at), 14.6 - far); Phase.DONE -> Aim(listOf(s.journey.legs.last().to.pt), 16.0 - far); Phase.SOON -> { val l = s.journey.legs[q.leg]; Aim(l.path.ifEmpty { listOf(l.from.pt, l.to.pt) } + listOfNotNull(q.here?.takeIf { Geo.meters(it, l.from.pt) < 1_200 })) } } }
}

/** Le guidage se lit sans déverrouiller le téléphone. En quittant cette page, le verrou reprend sa place. */
@Composable
private fun OverLock(on: Boolean) { val a = Phone.activity ?: return
    DisposableEffect(a, on) { fun set(v: Boolean) { runCatching { if (Build.VERSION.SDK_INT >= 27) a.setShowWhenLocked(v) else @Suppress("DEPRECATION") a.window.run { if (v) addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED) else clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED) } } }; set(on); onDispose { set(false) } } }

/** La petite fenêtre : la consigne, la carte, l'heure d'arrivée. Tout y est dessiné à sa taille, quelle qu'elle soit. */
@Composable
fun SmallView() { val g by Guide.state.collectAsState(); val prefs by Graph.store.prefs.collectAsState(); val now = rememberNow(1_000); val chart = Nav.chart; val s = g ?: return
    DisposableEffect(Unit) { Guide.watched = true; chart.free = false; chart.bottom = 0; chart.left = 0; onDispose { Guide.watched = false } }
    FollowMap(chart, s, prefs.northUp, true)
    BoxWithConstraints(Modifier.fillMaxSize()) { val d = LocalDensity.current; val k = (maxWidth / 210.dp).coerceIn(0.45f, 1.6f)
        CompositionLocalProvider(LocalDensity provides Density(d.density * k, 1f)) { val live = state(s, prefs)
            SmallSign(live, now, Modifier.onSizeChanged { chart.top = it.height }); SmallFoot(live, Modifier.align(Alignment.BottomStart).onSizeChanged { chart.bottom = it.height }) } } }

class LivePage : Page(), LiveActions {
    override val map get() = true; private val chart get() = Nav.chart; private var steps by mutableStateOf(false); private var busy by mutableStateOf(false); /** L'étape pour laquelle on a déjà répondu. */ private var told by mutableIntStateOf(-1)
    override fun leave() { Guide.watched = false; super.leave() }
    @Composable
    override fun Show(pad: PaddingValues) {
        val g by Guide.state.collectAsState(); val prefs by Graph.store.prefs.collectAsState(); val now = rememberNow(1_000); val view = LocalView.current; var high by remember { mutableIntStateOf(0) }; val d = androidx.compose.ui.platform.LocalDensity.current
        val s = g; LaunchedEffect(s == null) { if (s == null) { delay(50); if (Guide.state.value == null && Nav.top === this@LivePage) Nav.back() } }; if (s == null) return
        val before = s.journey.legs.getOrNull(s.cue.leg - 1)?.takeIf { it.ride && s.cue.phase != Phase.RIDE && it.board == null && (it.line!!.mode.heavy || it.line.mode == Mode.METRO) }; val live = state(s, prefs, before != null && told != s.cue.leg)
        DisposableEffect(prefs.wakeScreen) { view.keepScreenOn = prefs.wakeScreen; Guide.watched = true; onDispose { view.keepScreenOn = false; Guide.watched = false } }
        DisposableEffect(Unit) { chart.note = with(d) { 44.dp.roundToPx() }; onDispose { chart.note = 0 } }
        LaunchedEffect(Unit) { chart.clear(); chart.onStop = { Nav.stop(it) }; chart.onVehicle = {}; chart.onPoint = {}; chart.onPoi = {}; chart.free = false }
        // La position vient d'être autorisée : le guidage la garde aussi écran éteint.
        LaunchedEffect(Phone.turn) { if (Phone.turn > 0) Guide.anchor() }
        OverLock(prefs.locked)
        FollowMap(chart, s, prefs.northUp); val q = s.cue
        Box(Modifier.fillMaxSize()) {
            val wide = Ui.wide; Column((if (wide) Modifier.width((SIDE + 24).dp) else Modifier.fillMaxWidth()).padding(top = pad.calculateTopPadding() + 8.dp, start = 12.dp, end = 12.dp).onSizeChanged { high = it.height; chart.top = it.height + with(d) { (pad.calculateTopPadding() + 8.dp).roundToPx() } }, Arrangement.spacedBy(8.dp)) { LiveSign(live, now) { Guide.again() } }
            GpsChip(s.gps, s.fix, q.phase == Phase.RIDE, Modifier.padding(top = pad.calculateTopPadding() + 18.dp + with(d) { high.toDp() }, start = 12.dp)) { gps() }
            Column(Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 18.dp + with(d) { high.toDp() }, end = 12.dp), Arrangement.spacedBy(10.dp)) { AnimatedVisibility(chart.free, enter = scaleIn(spring(0.7f, 500f)) + fadeIn(), exit = scaleOut() + fadeOut()) { GlassButton(Ic.Here, tr("Recentrer", "Recentre"), tint = Ui.c.accent) { chart.free = false } }
                GlassButton(Ic.Compass, if (prefs.northUp) tr("Tourner la carte dans le sens de la marche", "Turn the map the way you walk") else tr("Garder le nord en haut", "Keep north up"), turn = if (prefs.northUp) 0f else -chart.bearing) { Graph.store.set { it.copy(northUp = !it.northUp) }; chart.free = false; Nav.tell(if (Graph.store.prefs.value.northUp) tr("Le nord reste en haut", "North stays up") else tr("La carte tourne avec vous", "The map turns with you")) }
                if (prefs.small && Small.able(Graph.app)) GlassButton(Ic.Small, tr("Garder dans une petite fenêtre", "Keep in a small window")) { Phone.activity?.let(Small::open) }
                GlassButton(Ic.Expand, tr("Voir tout le trajet", "See the whole trip")) { chart.fit(s.journey.legs.flatMap { l -> l.path.ifEmpty { listOf(l.from.pt, l.to.pt) } }); chart.free = false; scope.launch { delay(60); chart.free = true } } }
            Column((if (wide) Modifier.align(Alignment.BottomStart).padding(start = 12.dp).width(SIDE.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth()).onSizeChanged { chart.bottom = if (wide) 0 else it.height }.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.card).padding(top = 18.dp, bottom = 14.dp + pad.calculateBottomPadding())) { LivePanel(live, now, this@LivePage) }
        }
    }
    override fun quit() { if (Guide.state.value?.cue?.phase == Phase.DONE) { Guide.stop(); Nav.tab(0) } else Nav.sheet = { Sure(tr("Arrêter le guidage ?", "Stop guidance?"), tr("Vous pourrez le relancer depuis le trajet.", "You can start it again from the trip."), tr("Arrêter", "Stop")) { Guide.stop() } } }
    override fun voice() = Guide.voice()
    override fun next() { if (Guide.state.value?.cue?.phase == Phase.DONE) quit() else Guide.next() }
    override fun back() = Guide.back()
    override fun steps() { Nav.sheet = { val s = Guide.state.collectAsState().value; if (s != null) StepsSheet(s) } }
    override fun take(d: Departure) = Guide.take(d)
    override fun again() = Guide.again()
    override fun follow(j: Journey) { Guide.follow(j); Nav.tell(tr("Nouveau trajet suivi", "Following the new trip")) }
    override fun undo() = Guide.undo()
    override fun share() { val s = Guide.state.value ?: return; val j = s.journey; val to = Guide.target?.name ?: j.legs.last().to.name; val by = j.rides.joinToString(tr(", puis ", ", then ")) { it.line!!.words() }; val at = Times.hm(s.cue.arrive, j.legs.last().to.clock)
        io.github.joynix28.idfmium.system.Links.share(Graph.app, tr("J'arrive à $to vers $at", "I get to $to around $at") + (if (by.isEmpty()) "" else " ($by)") + ".") }
    override fun dismiss() = Guide.dismiss()
    override fun gps() { when (Guide.state.value?.gps) { Gps.DENIED -> Phone.locate { }; Gps.OFF -> Phone.start(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)); Gps.LOST -> Nav.tell(tr("Le GPS ne répond pas, souvent sous terre. Le guidage suit les horaires en direct.", "No GPS signal, often underground. Guidance follows live times.")); Gps.WEAK -> Nav.tell(tr("Position approximative. Elle se précise à l'air libre.", "Approximate position. It sharpens in the open.")); else -> Nav.tell(tr("Position précise à ${Guide.state.value?.fix?.accuracy?.toInt() ?: 0} m.", "Position precise to ${Guide.state.value?.fix?.accuracy?.toInt() ?: 0} m.")) } }
    override fun seat(z: Board.Zone) { val s = Guide.state.value ?: return; val l = s.journey.legs.getOrNull(s.cue.leg - 1)?.takeIf { it.ride } ?: return; told = s.cue.leg; keepSeat(l, z) }
    override fun replan() { if (busy) return; busy = true; scope.launch { attempt { Guide.replan() }.onSuccess { l -> val o = l.firstOrNull(); if (o == null) Nav.tell(tr("Aucun autre trajet trouvé.", "No other trip found."), bad = true) else Nav.sheet = { OtherTrips(l) { j -> Nav.sheet = null; Guide.follow(j) } } }.onFailure { Nav.tell(it.say, bad = true) }; busy = false } }
}

/** Ce que le téléphone doit autoriser pour que le guidage tienne jusqu'au bout. Demandé une fois, au premier guidage. */
@Composable
fun KeepGoing() = Page0(tr("Garder le guidage en route", "Keep guidance running"), tr("Écran éteint ou dans une autre application, votre téléphone peut arrêter Idfmium pour économiser la batterie. Autorisez-le, et le guidage vous suit jusqu'à l'arrivée.", "With the screen off or in another app, your phone may stop Idfmium to save battery. Allow it, and guidance follows you to the end.")) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { MainButton(tr("Autoriser", "Allow"), Modifier.fillMaxWidth(), Ic.Battery) { Nav.sheet = null; Phone.awake() }; QuietButton(tr("Plus tard", "Later"), Modifier.fillMaxWidth()) { Nav.sheet = null } } }
/** Vrai une seule fois : le téléphone endort l'application, et on ne l'a jamais proposé. */
fun drowsy(): Boolean { if (Graph.store.flag("eveil") || Graph.app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(Graph.app.packageName)) return false; Graph.store.flag("eveil", true); return true }
