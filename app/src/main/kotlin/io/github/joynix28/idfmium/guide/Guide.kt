// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.guide

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Option
import io.github.joynix28.idfmium.net.Places
import io.github.joynix28.idfmium.net.attempt
import io.github.joynix28.idfmium.net.say
import io.github.joynix28.idfmium.notify.Notices
import io.github.joynix28.idfmium.system.Buzz
import io.github.joynix28.idfmium.system.Talk
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Le trajet en cours. Démarre toujours : sans position il suit les horaires, sans réseau il suit le dernier
 * horaire connu, sans autorisation de notification il vit dans l'application.
 */
object Guide {
    /** @param checked la dernière vérification des horaires. @param trouble pourquoi elle a échoué. @param better un autre trajet, cherché tout seul quand celui-ci ne tient plus. */
    class State(val journey: Journey, val cue: Cue, val checked: Long, val missed: Boolean, val others: List<Departure>, val vehicles: List<Vehicle>, val news: String?, val trouble: String?, val fix: Fix?, val gps: Gps = Gps.LOST, val better: Better? = null)
    /** @param why ce qui ne va plus avec le trajet en cours. @param busy la recherche est en route. */
    class Better(val why: String, val journey: Journey?, val busy: Boolean)

    private val state_ = MutableStateFlow<State?>(null); val state: StateFlow<State?> = state_
    val on get() = state_.value != null
    private var g: Guidance? = null; private var job: Job? = null; private var goal: Place? = null; private var wishes = Wishes()
    private var checked = 0L; private var others = emptyList<Departure>(); private var vehicles = emptyList<Vehicle>(); private var news: String? = null; private var newsAt = 0L; private var trouble: String? = null
    private var doneAt = 0L; private var fix: Fix? = null; private var said = HashSet<String>(); private var routed = 0L; private var walked = HashSet<Int>(); private var better: Better? = null; private var sought = 0L; private var off = false; private var offAt = 0L
    /** L'écran montre le guidage : la carte demande alors les véhicules. */
    @Volatile var watched = false
    private val talk by lazy { Talk(Graph.app) }

    fun start(j: Journey, to: Place?, w: Wishes) {
        close(); goal = to ?: j.legs.last().to.let { Place(it.name, it.town, it.lat, it.lon, if (it.zone != null) Kind.STOP else Kind.ADDRESS, it.zone?.let { z -> "IDFM:$z" }) }; wishes = w
        g = Guidance(j, w.pace); checked = j.made; Graph.store.ongoing(j); tick()
        job = Graph.scope.launch {
            launch { while (isActive) { if (Graph.where.allowed) Graph.where.follow(if (g?.journey?.legs?.getOrNull(g?.leg ?: 0)?.ride == true) 2_500 else 1_200).collect { fix = it; g?.locate(it); tick() }; delay(3_000) } }
            launch { while (isActive) { tick(); delay(1_000) } }
            launch { while (isActive) { refresh(); delay(pause()) } }
            launch { while (isActive) { if (watched) runs(); delay(25_000) } }
        }
        runCatching { ContextCompat.startForegroundService(Graph.app, Intent(Graph.app, GuideService::class.java)) }
    }
    /** Reprend un trajet qu'une fermeture avait coupé. */
    fun resume(): Boolean { if (on) return true; val j = Graph.store.ongoing() ?: return false; if (j.end < System.currentTimeMillis() - 600_000) { Graph.store.ongoing(null); return false }; start(j, null, Graph.store.mine.value.wishes); return true }

    private fun close() { job?.cancel(); job = null; g = null; others = emptyList(); vehicles = emptyList(); news = null; trouble = null; fix = null; said.clear(); walked.clear(); routed = 0; better = null; sought = 0; talk.hush(); state_.value = null }
    fun stop() { close(); talk.close(); Graph.store.ongoing(null); runCatching { Graph.app.stopService(Intent(Graph.app, GuideService::class.java)) }; Notices.clearGuide(Graph.app) }

    fun next() { g?.next(); said.clear(); tick(); Graph.scope.launch { refresh() } }
    fun back() { g?.back(); said.clear(); tick() }
    fun take(d: Departure) { g?.retake(d); tick(); Graph.scope.launch { refresh() } }
    fun hush() = talk.hush()
    /** Une phrase d'essai, pour entendre la voix. */
    fun sample() = talk.say(tr("Dans 80 mètres, tournez à droite. Puis métro 1, direction Château de Vincennes.", "In 80 metres, turn right. Then metro 1, towards Château de Vincennes."))
    /** Cherche tout de suite un nouveau chemin à pied, puis un autre trajet s'il le faut. */
    fun again() { routed = 0; sought = 0; val x = g ?: return; val l = x.journey.legs.getOrNull(x.leg); if (l != null && !l.ride) walk(x, true) else seek(x, tr("Recherche depuis ici", "Searching from here"), true) }

    /** Moins souvent quand rien ne presse : la clé a un nombre de demandes limité par jour. */
    private fun pause(): Long { val s = state_.value ?: return 30_000; val short = (io.github.joynix28.idfmium.net.Http.left("prim:stop-monitoring") ?: 999) < 150; return (when (s.cue.phase) { Phase.WAIT -> if (s.cue.until - System.currentTimeMillis() < 600_000) 22_000L else 40_000L; Phase.RIDE -> 45_000L; Phase.DONE -> 600_000L; else -> 35_000L }) * if (short) 3 else 1 }

    private suspend fun refresh() {
        val x = g ?: return; val now = System.currentTimeMillis(); if (x.done) return
        val before = x.journey
        val r = attempt { Graph.repo.renew(before) }
        r.onSuccess { j -> if (x !== g) return; if (j.made > before.made) { checked = now; trouble = null; Guidance.news(before, j, x.leg, now)?.let(::announce); x.update(j); Graph.store.ongoing(j) } else if (Graph.repo.prim.ready && before.rides.any { it.start in now - 120_000..now + 4_500_000 && it.from.zone != null }) trouble = tr("Dernière vérification des horaires : ${Times.ago(checked, now)}", "Times last checked ${Times.ago(checked, now)}") }.onFailure { trouble = it.say }
        val l = x.journey.legs.drop(x.leg).firstOrNull { it.ride }
        others = if (l == null) emptyList() else attempt { Graph.repo.departures(place(l.from), 25_000).departures }.getOrNull()?.let { all -> Graph.repo.others(l, all).filter { it.time > now - 20_000 && !it.cancelled && kotlin.math.abs(it.time - l.start) > 45_000 }.take(4) } ?: others
        tick()
    }
    fun place(c: Call) = Place(c.name, c.town, c.lat, c.lon, Kind.STOP, c.zone?.let { "IDFM:$it" } ?: c.quay?.takeIf { it.startsWith(io.github.joynix28.idfmium.net.Open.OWN) }, clock = c.clock)
    private suspend fun runs() { val x = g ?: return; val l = x.journey.legs.drop(x.leg).firstOrNull { it.ride } ?: return; attempt { Graph.repo.vehicles(l.line!!.id) }.onSuccess { vehicles = it; tick() } }

    private fun announce(text: String) { news = text; newsAt = System.currentTimeMillis(); Notices.news(Graph.app, text); val p = Graph.store.prefs.value; if (p.voice) talk.say(text); if (p.buzz) Buzz.play(Graph.app, Buzz.Kind.WARN) }

    private fun gps(now: Long): Gps { val f = fix; if (now - offAt > 5_000) { off = Graph.where.off; offAt = now }; return when { !Graph.where.allowed -> Gps.DENIED; off -> Gps.OFF; f == null || now - f.at > 20_000 -> Gps.LOST; f.accuracy > 40 -> Gps.WEAK; else -> Gps.GOOD } }

    /** Pourquoi le trajet en cours ne tient plus ; null : tout va bien. */
    private fun why(x: Guidance, q: Cue): String? { val rest = x.journey.legs.drop(x.leg); return when {
        x.done -> null; x.missed -> tr("Il est parti sans vous", "It left without you"); x.strayed -> tr("Vous n'êtes plus sur le trajet prévu", "You are no longer on the planned trip")
        rest.any { it.ride && it.cancelled } -> tr("Un véhicule est supprimé", "A vehicle is cancelled"); x.journey.broken && rest.count { it.ride } > 0 -> tr("Les retards font manquer une correspondance", "Delays break a connection")
        q.phase == Phase.WALK && q.margin != null && q.margin < -1 && q.located -> tr("Vous arriverez après son départ", "You will get there after it leaves"); else -> null } }

    /** Cherche un autre trajet depuis ici, sans rien demander, et le propose. Jamais plus d'une fois par minute. */
    private fun seek(x: Guidance, why: String, force: Boolean = false) { val now = System.currentTimeMillis(); if (better?.busy == true || !force && now - sought < 60_000) return; sought = now; better = Better(why, better?.journey, true); tick()
        Graph.scope.launch { val bad = x.journey.legs.drop(x.leg).firstOrNull { it.ride }; val l = attempt { replan() }.getOrDefault(emptyList()).flatMap { it.journeys }.filter { j -> !j.cancelled && !j.broken && j.rides.firstOrNull().let { r -> r == null || bad == null || r.line!!.id != bad.line!!.id || kotlin.math.abs(r.planStart - bad.planStart) > 45_000 } }.minByOrNull { io.github.joynix28.idfmium.data.Rank.cost(it, wishes, now) }
            if (x !== g) return@launch; val before = better?.journey; better = Better(why, l, false)
            if (l != null && before?.key != l.key) { val t = tr("$why. Un autre trajet arrive à ${l.reaches}.", "$why. Another trip arrives at ${l.reaches}."); val p = Graph.store.prefs.value; if (!force) Notices.news(Graph.app, t); if (p.voice) talk.say(t); if (p.buzz) Buzz.play(Graph.app, Buzz.Kind.WARN) }; tick() } }

    private fun walk(x: Guidance, again: Boolean) { val now = System.currentTimeMillis(); val l = x.journey.legs.getOrNull(x.leg) ?: return; walked += x.leg; routed = now; val leg = x.leg; val from = fix?.takeIf { it.accuracy < 60 && now - it.at < 30_000 && Geo.meters(it.pt, l.from.pt) < 1_500 }?.pt ?: l.from.pt
        Graph.scope.launch { attempt { Places.walk(from, l.to.pt, l.to.name, wishes.pace, System.currentTimeMillis()) }.onSuccess { w -> if (x === g && x.leg == leg) { x.reroute(if (again) w else w.copy(start = l.start, end = l.end)); if (again) { said.clear(); if (Graph.store.prefs.value.voice) talk.say(tr("Nouveau chemin.", "New route.")) }; tick() } } } }

    private fun tick() {
        val x = g ?: return; val now = System.currentTimeMillis(); val q = x.tick(now); if (now - newsAt > 90_000) news = null
        val w = why(x, q); if (w == null) { if (better?.busy != true && now - sought > 20_000) better = null } else seek(x, w)
        state_.value = State(x.journey, q, checked, x.missed, others, vehicles, news, trouble, fix, gps(now), better)
        val p = Graph.store.prefs.value
        if (q.say != null && said.add(q.key)) { if (p.voice) talk.say(q.say); if (p.buzz) Buzz.play(Graph.app, when { q.phase == Phase.DONE -> Buzz.Kind.GOOD; q.phase == Phase.RIDE && q.hops <= 1 -> Buzz.Kind.OFF; q.turn == Turn.LEFT || q.turn == Turn.SLIGHT_LEFT -> Buzz.Kind.LEFT; q.turn == Turn.RIGHT || q.turn == Turn.SLIGHT_RIGHT -> Buzz.Kind.RIGHT; else -> Buzz.Kind.TICK }) }
        // Un vrai chemin, rue par rue, pour chaque marche ; et un nouveau dès que l'on s'écarte.
        val l = x.journey.legs.getOrNull(x.leg); if (l != null && !l.ride && l.mode == Mode.WALK) { val first = x.leg !in walked && (l.steps.size < 2 || fix != null) && l.meters > 60; if ((first || x.astray) && now - routed > (if (first) 0 else 12_000)) walk(x, x.astray) }
        if (q.phase == Phase.DONE && doneAt == 0L) { doneAt = now; Graph.scope.launch { delay(120_000); if (x === g) stop() } } else if (q.phase != Phase.DONE) doneAt = 0
    }

    /** Un autre trajet depuis ici, quand le premier ne tient plus. */
    suspend fun replan(): List<Option> { val to = goal ?: return emptyList(); val here = fix?.pt ?: g?.let { it.journey.legs.getOrNull(it.leg)?.from?.pt } ?: return emptyList(); return Graph.repo.plan(Place(tr("Ma position", "My location"), "", here.lat, here.lon, Kind.HERE), to, wishes.copy(at = null, arrive = false)).options }
    val target get() = goal
    val taste get() = wishes
}

/** Garde le guidage vivant écran éteint, et le montre sur l'écran de verrouillage. */
class GuideService : Service() {
    private var lock: PowerManager.WakeLock? = null; private var job: Job? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { Guide.stop(); return START_NOT_STICKY }
        if (i?.action == NEXT) { Guide.next(); return START_STICKY }
        if (!Guide.on && !Guide.resume()) { show(null); stopSelf(); return START_NOT_STICKY }
        if (!show(Guide.state.value)) { stopSelf(); return START_NOT_STICKY }
        if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "idfmium:guidage").apply { setReferenceCounted(false); runCatching { acquire(4 * 3_600_000L) } }
        if (job == null) job = Graph.scope.launch { var last = ""; Guide.state.collect { s -> if (s == null) { stopSelf(); return@collect }; val k = Notices.key(s); if (k != last) { last = k; runCatching { Notices.post(this@GuideService, Notices.GUIDE_ID, Notices.guide(this@GuideService, s)) } } } }
        return START_STICKY
    }

    private fun show(s: Guide.State?): Boolean {
        Notices.channels(this); val n = Notices.guide(this, s)
        val kinds = if (Build.VERSION.SDK_INT < 29) listOf(0) else listOfNotNull(if (Graph.where.allowed) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else null, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
        // Le système peut refuser un genre de service ; le suivant prend le relais.
        return kinds.any { k -> runCatching { ServiceCompat.startForeground(this, Notices.GUIDE_ID, n, k) }.isSuccess }
    }
    override fun onDestroy() { job?.cancel(); runCatching { lock?.release() }; lock = null; super.onDestroy() }

    companion object { const val STOP = "stop"; const val NEXT = "suite"; fun intent(c: Context, a: String) = Intent(c, GuideService::class.java).setAction(a) }
}
