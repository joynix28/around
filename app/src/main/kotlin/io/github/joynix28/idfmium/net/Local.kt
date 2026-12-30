// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.Area
import io.github.joynix28.idfmium.core.Geo
import io.github.joynix28.idfmium.core.Pt
import io.github.joynix28.idfmium.core.Times
import io.github.joynix28.idfmium.core.Track
import io.github.joynix28.idfmium.core.Words
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.cos

/**
 * Les réseaux que le calculateur ouvert ne sert pas encore : navettes de station, petites villes, Porto, Coimbra…
 * Leur fiche horaire officielle tient dans un petit fichier (voir tools/donnees/carnets.py), pris quand on passe chez
 * eux et gardé. Les passages, les fiches et les trajets se calculent alors dans le téléphone, même sans réseau.
 *
 * Tout sort sous la même forme que chez Transitous : le reste de l'application n'y voit aucune différence.
 */
object Local {
    /** @param a coin bas du territoire. @param b coin haut. @param to dernier jour de la fiche : au-delà, elle ne dit plus rien. */
    class Entry(val file: String, val name: String, val land: String, val a: Pt, val b: Pt, val from: LocalDate, val to: LocalDate, val bytes: Int, val zone: ZoneId, val credit: String, val mark: String, /** Où lire la place de ses véhicules, quand la ville la publie. */ val live: String? = null, /** Le dernier jour publié par le réseau lui-même : passé ce jour, sa fiche est reconduite en attendant la suite. */ val sure: LocalDate = to) {
        val tag get() = HEAD + file
        fun has(p: Pt, margin: Double = 0.03) = p.lat in a.lat - margin..b.lat + margin && p.lon in a.lon - margin * 1.4..b.lon + margin * 1.4
    }
    const val HEAD = "carnet-"
    @Volatile var table: () -> List<Entry> = { emptyList() }
    /** Le fichier d'un réseau, gardé dans le téléphone ou pris dans le dépôt. */
    @Volatile var load: suspend (Entry) -> ByteArray? = { null }

    fun entries(l: Sequence<String>): List<Entry> = l.filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }.mapNotNull { c -> runCatching { Entry(c[0], c[1], c[2], Pt(c[3].toDouble(), c[4].toDouble()), Pt(c[5].toDouble(), c[6].toDouble()), LocalDate.parse(c[7]), LocalDate.parse(c.getOrNull(14) ?: c[8]), c[9].toInt(), ZoneId.of(c[10]), c.getOrElse(11) { "" }, c.getOrElse(12) { c[9] }, c.getOrNull(13)?.takeIf { it.startsWith("https://") }, LocalDate.parse(c[8])) }.getOrNull() }.toList()

    // --- Un réseau, tel qu'il est lu

    private class Stop(val id: String, val name: String, val pt: Pt, val quay: String?)
    private class Route(val id: String, val short: String, val long: String, val mode: String, val color: String?, val ink: String?)
    /** Un parcours : ses arrêts dans l'ordre. @param marks par arrêt : « m » on n'y monte pas, « d » on n'y descend pas, « r » sur réservation. */
    private class Way(val route: Route, val dir: String, val head: String, val stops: IntArray, val marks: String, val path: String) { val times = ArrayList<Time>(); val last get() = stops.lastIndex; fun mark(i: Int) = marks.getOrElse(i) { '.' }; val line by lazy { Geo.decode(path, 5) }
        var n = 0; /** Entre le départ et chaque arrêt, le moins et le plus de temps qu'il y met. */ val least by lazy { IntArray(stops.size) { i -> times.minOfOrNull { it.off[i] } ?: 0 } }; val most by lazy { IntArray(stops.size) { i -> times.maxOfOrNull { it.off[i] } ?: 0 } } }
    /** Les durées d'un parcours, en secondes depuis le premier arrêt. */
    private class Time(val way: Way, val off: IntArray) { val runs = ArrayList<Run>() }
    /** Des départs aux mêmes durées, les mêmes jours. @param start en secondes depuis minuit, du plus tôt au plus tard ; après 24 h, c'est la nuit suivante. */
    private class Run(val n: Int, val time: Time, val days: BigInteger, val start: IntArray, val ids: List<String>?)
    /** Un véhicule, un jour. */
    private abstract class Trip(val way: Way, val day: LocalDate) {
        /** Son heure prévue, en secondes ; inconnue quand le réseau roule sur d'autres horaires que ceux qu'il publie. */
        abstract fun plan(pos: Int): Long?
        /** Son heure réelle, quand on suit ce véhicule. */
        open fun real(pos: Int): Long? = null
        /** Le premier arrêt qu'il n'a pas encore quitté, et où il a été vu, en mètres sur son tracé. */
        open val next get() = 0; open val along get() = 0.0; open val seen get() = 0L
        fun at(pos: Int) = real(pos) ?: plan(pos)!!
    }
    /** Où est vraiment un véhicule, d'après son GPS. @param late son retard, en secondes. */
    private class Spot(val along: Double, val next: Int, val late: Int, val at: Long)
    /** Une course de la fiche, suivie ou non. */
    private class Booked(val run: Run, val k: Int, day: LocalDate, val base: Long, val spot: Spot? = null) : Trip(run.time.way, day) {
        override fun plan(pos: Int) = base + run.start[k] + run.time.off[pos]
        // Derrière lui, il est passé au plus tard au moment du relevé ; devant, son retard le suit. Une avance ne se garde que tout près : plus loin, le conducteur attendra son heure.
        override fun real(pos: Int) = spot?.let { val t = plan(pos); if (pos < it.next) minOf(t, it.at) else maxOf(it.at, t + if (it.late >= -60 || t + it.late - it.at < 300) it.late else 0) }
        override val next get() = spot?.next ?: 0; override val along get() = spot?.along ?: 0.0; override val seen get() = spot?.at ?: 0
    }
    /**
     * Un véhicule vu sur la route, que la fiche ne connaît pas : ce jour-là, le réseau roule sur d'autres horaires que
     * ceux qu'il publie. Sa place et son parcours sont sûrs ; la suite se compte au temps que ce parcours demande
     * d'habitude à cette heure-là. @param since en secondes, du départ jusqu'à l'endroit où il a été vu. @param pace le temps
     * qu'il met vraiment, comparé à la fiche : mesuré sur tous les véhicules de la ville entre deux relevés.
     */
    private class Free(val id: String, day: LocalDate, way: Way, val off: IntArray, override val along: Double, override val next: Int, val since: Int, override val seen: Long, val pace: Double) : Trip(way, day) { override fun plan(pos: Int): Long? = null; override fun real(pos: Int) = seen + ((off[pos] - since) * pace).toLong() }

    /** Les départs d'un parcours, un jour, du plus tôt au plus tard. */
    private class Day(val base: Long, val start: IntArray, val run: Array<Run>, val k: IntArray)

    private class Net(val entry: Entry, val first: LocalDate, val stops: List<Stop>, val ways: List<Way>, val runs: List<Run>) {
        /** Pour chaque arrêt : les parcours qui y passent, et à quel rang. */
        val calls: Array<IntArray> = Array(stops.size) { ArrayList<Int>() }.also { l -> ways.forEachIndexed { w, x -> x.n = w; x.stops.forEachIndexed { i, s -> l[s] += w shl 10 or i } } }.let { l -> Array(l.size) { l[it].toIntArray() } }
        private val grid = HashMap<Long, MutableList<Int>>().also { g -> stops.forEachIndexed { i, s -> g.getOrPut(cell(s.pt.lat, s.pt.lon)) { ArrayList() } += i } }
        private fun cell(la: Double, lo: Double) = Math.floor(la / STEP).toLong() * 1_000_003 + Math.floor(lo / STEP).toLong()
        fun around(p: Pt, meters: Double): List<Pair<Int, Double>> { val dy = (meters / 111_000 / STEP).toInt() + 1; val dx = (meters / 111_000 / cos(Math.toRadians(p.lat)) / STEP).toInt() + 1
            if (dy * dx > 400) return stops.indices.map { it to Geo.meters(p, stops[it].pt) }.filter { it.second <= meters }
            return (-dy..dy).flatMap { y -> (-dx..dx).flatMap { x -> grid[cell(p.lat + y * STEP, p.lon + x * STEP)].orEmpty() } }.map { it to Geo.meters(p, stops[it].pt) }.filter { it.second <= meters } }
        val foot = HashMap<Int, List<Pair<Int, Double>>>()
        fun beside(s: Int) = synchronized(foot) { foot.getOrPut(s) { around(stops[s].pt, 320.0).filter { it.first != s } } }

        /** Où sont les arrêts d'un parcours sur son tracé, en mètres. */
        private val rules = HashMap<Way, DoubleArray>()
        fun rule(w: Way): DoubleArray = synchronized(rules) { rules.getOrPut(w) { val t = Track(w.line); var at = 0.0; DoubleArray(w.stops.size) { i -> val p = stops[w.stops[i]].pt; val far = if (i == 0) 0.0 else Geo.meters(stops[w.stops[i - 1]].pt, p); t.snap(p, at, if (i == 0) 1_500.0 else at + far * 3 + 1_500)?.let { at = it.along }; at } } }
        val byId: Map<String, Pair<Run, Int>> by lazy { HashMap<String, Pair<Run, Int>>().also { m -> for (r in runs) r.ids?.forEachIndexed { k, id -> m[id] = r to k } } }
        /** À Porto, le numéro d'une course commence par celui de son parcours : « 107_0_1|350|D1|T1|N7 ». */
        val shapes: Map<String, Way> by lazy { val n = HashMap<String, HashMap<Way, Int>>(); for (r in runs) r.ids?.forEach { id -> n.getOrPut(id.substringBefore('|')) { HashMap() }.merge(r.time.way, 1, Int::plus) }; n.mapValues { (_, l) -> l.maxByOrNull { it.value }!!.key } }

        // --- Ce que l'on voit rouler
        val gate = Mutex(); var asked = 0L; /** La dernière lecture réussie, en millisecondes. */ @Volatile var good = 0L
        /** Les véhicules suivis, par parcours. */ @Volatile var moving: Map<Way, List<Trip>> = emptyMap(); @Volatile var spots: Map<String, Spot> = emptyMap()
        /** Les lignes dont on suit les véhicules, un jour où le réseau roule sur d'autres horaires que ceux de sa fiche. */ @Volatile var other: Set<String> = emptySet()
        fun booked(r: Run, k: Int, day: LocalDate, base: Long) = Booked(r, k, day, base, if (spots.isEmpty()) null else spots["${r.n}.$k.$day"])
        /** Selon la fiche, il devrait déjà rouler ; or on suit cette ligne, et on ne le voit pas : il n'existe pas. */
        fun ghost(t: Booked, pos: Int) = t.spot == null && t.way.route.id in other && t.plan(pos) < good / 1000 + t.run.time.off[pos]
        // Un jour où la fiche n'est pas la bonne est le plus souvent un jour calme : les bus vont d'abord un peu plus vite qu'elle.
        var spentReal = 600.0; var spentPlan = 600.0; val pace get() = (spentReal / spentPlan).coerceIn(0.7, 1.3); val before = HashMap<String, Pair<Int, Long>>()
        fun forget() { moving = emptyMap(); spots = emptyMap(); other = emptySet() }

        /** Minuit moins une heure les jours où l'heure change : les fiches comptent depuis midi moins douze heures. */
        fun base(d: LocalDate) = d.atTime(12, 0).atZone(entry.zone).toEpochSecond() - 43_200
        fun day(sec: Long): LocalDate = java.time.Instant.ofEpochSecond(sec).atZone(entry.zone).toLocalDate()
        fun on(r: Run, d: LocalDate): Boolean { val i = java.time.temporal.ChronoUnit.DAYS.between(first, d); return i in 0..2_000 && r.days.testBit(i.toInt()) }

        private val days = java.util.concurrent.ConcurrentHashMap<Long, Day>()
        fun table(w: Way, d: LocalDate): Day = days.getOrPut(w.n * 100_000L + d.toEpochDay()) { if (days.size > 3_000) days.clear(); val l = ArrayList<Pair<Int, Pair<Run, Int>>>(); for (t in w.times) for (r in t.runs) if (on(r, d)) r.start.forEachIndexed { k, x -> l += x to (r to k) }; l.sortBy { it.first }; Day(base(d), IntArray(l.size) { l[it].first }, Array(l.size) { l[it].second.first }, IntArray(l.size) { l[it].second.second }) }
        /** Le premier véhicule de ce parcours qui quitte cet arrêt à partir de [sec]. */
        fun next(w: Way, pos: Int, sec: Long): Trip? { var best: Trip? = moving[w]?.filter { pos >= it.next && it.at(pos) >= sec }?.minByOrNull { it.at(pos) }; var at = best?.at(pos) ?: Long.MAX_VALUE; val d0 = day(sec)
            for (n in -1L..1L) { val d = d0.plusDays(n); val t = table(w, d); if (t.start.isEmpty()) continue; val want = sec - t.base; var i = t.start.binarySearch((want - w.most[pos]).coerceIn(-1_000_000, 1_000_000).toInt()).let { if (it < 0) -it - 1 else it }; while (i > 0 && t.start[i - 1] >= want - w.most[pos]) i--
                while (i < t.start.size && t.base + t.start[i] + w.least[pos] < at) { val x = t.start[i] + t.run[i].time.off[pos]; if (x >= want && t.base + x < at) { val y = booked(t.run[i], t.k[i], d, t.base); if (y.spot == null && !ghost(y, pos)) { best = y; at = t.base + x } }; i++ } }
            return best }
        /** Le dernier qui part de [a] sans attendre pour rien, et arrive en [b] au plus tard à [sec]. */
        fun late(w: Way, a: Int, b: Int, sec: Long, than: Trip): Trip { var best = than; moving[w]?.forEach { if (a >= it.next && it.at(b) <= sec && it.at(a) > best.at(a)) best = it }; val d0 = day(sec)
            for (n in -1L..0L) { val d = d0.plusDays(n); val t = table(w, d); val want = sec - t.base; var i = t.start.lastIndex; while (i >= 0 && t.start[i] + w.least[b] > want) i--
                while (i >= 0 && t.base + t.start[i] + w.most[a] > best.at(a)) { val o = t.run[i].time.off; if (t.start[i] + o[b] <= want && t.base + t.start[i] + o[a] > best.at(a)) { val y = booked(t.run[i], t.k[i], d, t.base); if (y.spot == null && !ghost(y, a)) best = y }; i-- } }
            return best }
    }
    private const val STEP = 0.004

    private fun mode(t: Int) = when { t == 0 || t == 5 || t == 12 || t in 900..906 -> "TRAM"; t == 1 || t in 400..405 -> "SUBWAY"; t == 2 || t in 100..199 -> "REGIONAL_RAIL"; t in 200..299 -> "COACH"; t == 4 || t in 1000..1299 -> "FERRY"; t == 6 || t in 1300..1399 -> "AERIAL_LIFT"; t == 7 || t in 1400..1499 -> "FUNICULAR"; else -> "BUS" }

    private fun read(e: Entry, text: Sequence<String>): Net { val stops = ArrayList<Stop>(); val routes = ArrayList<Route>(); val ways = ArrayList<Way>(); val times = ArrayList<Time>(); val days = ArrayList<BigInteger>(); val runs = ArrayList<Run>(); var first = e.from
        for (l in text) { val c = l.split('\t')
            fun s(i: Int) = c.getOrElse(i) { "" }
            fun nums(i: Int) = s(i).split('.').let { x -> IntArray(x.size) { k -> x[k].toInt(36) } }
            when (c[0]) { "V" -> if (s(1) != "1") error("format inconnu"); "N" -> first = LocalDate.parse(s(4)); "S" -> stops += Stop(s(1), s(2), Pt(s(3).toDouble(), s(4).toDouble()), s(5).ifEmpty { null })
                "L" -> routes += Route(s(1), s(2), s(3), mode(s(4).toIntOrNull() ?: 3), s(5).ifEmpty { null }, s(6).ifEmpty { null }); "P" -> ways += Way(routes[s(1).toInt()], s(2), s(3), nums(4), s(5), s(6))
                "T" -> { val w = ways[s(1).toInt()]; val gap = nums(2); val off = IntArray(gap.size + 1); for (i in gap.indices) off[i + 1] = off[i] + gap[i]; times += Time(w, off).also { w.times += it } }
                "C" -> days += BigInteger(s(1), 16); "R" -> { val t = times[s(1).toInt()]; val x = nums(3); for (i in 1 until x.size) x[i] += x[i - 1]; runs += Run(runs.size, t, days[s(2).toInt()], x, s(4).ifEmpty { null }?.split(' ')).also { t.runs += it } } } }
        return Net(e, first, stops, ways, runs) }

    // --- Le prendre, le garder

    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val nets = object : LinkedHashMap<String, Deferred<Net?>>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Deferred<Net?>>?) = size > 10 }
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun key(e: Entry) = "${e.file}${e.mark}"
    private fun ask(e: Entry): Deferred<Net?>? = synchronized(nets) { nets[key(e)] ?: if (System.currentTimeMillis() - (failed[e.file] ?: 0) < 60_000) null else work.async { val n = attempt { load(e)?.let { b -> read(e, GZIPInputStream(b.inputStream()).bufferedReader().lineSequence()) } }.getOrNull(); if (n == null) { failed[e.file] = System.currentTimeMillis(); synchronized(nets) { nets.remove(key(e)) } }; n }.also { nets[key(e)] = it } }
    private fun live(e: Entry) = e.to >= LocalDate.now(e.zone).minusDays(1)
    /** Les réseaux d'ici. Le premier passage chez eux demande une seconde ; jamais plus de cinq. */
    private suspend fun here(p: Pt, tag: String? = null): List<Net> = table().filter { live(it) && (if (tag != null) it.tag == tag else it.has(p)) }.mapNotNull(::ask).let { l -> if (l.isEmpty()) emptyList() else withTimeoutOrNull(5_000) { l.mapNotNull { it.await() } }.orEmpty() }
    private suspend fun of(tag: String): Net? = table().firstOrNull { it.tag == tag }?.let(::ask)?.let { withTimeoutOrNull(6_000) { it.await() } }
    fun mine(id: String?) = id != null && id.contains(HEAD)

    // --- La place des véhicules, quand la ville la publie

    /** Relit les positions, trois fois par minute au plus. */
    private suspend fun follow(l: List<Net>) { for (net in l) { val u = net.entry.live ?: continue; withTimeoutOrNull(4_000) { net.gate.withLock { val now = System.currentTimeMillis(); if (now - net.asked > 20_000) { net.asked = now
        attempt { val b = Http.bytes(u, timeout = 6_000); withContext(Dispatchers.Default) { sights(b, now) } }.onSuccess { l -> withContext(Dispatchers.Default) { net.read(l, now) } }.onFailure { if (now - net.good > 90_000) net.forget() } } } } } }
    /** Un véhicule aperçu. @param id sa course. @param cap où il va, en degrés. @param at l'heure du relevé, en secondes. */
    private class Sight(val id: String, val pt: Pt, val cap: Double?, val at: Long)
    /** À Porto, les entités de la plateforme de la ville ; à Coimbra, la place des bus en GTFS-RT. */
    private fun sights(b: ByteArray, now: Long): List<Sight> = if (b.firstOrNull() != '['.code.toByte()) Direct.cars(b, now).cars.values.map { Sight(it.id, it.pt, it.cap, it.at / 1000) } else (parse(String(b, Charsets.UTF_8)) as? JsonArray).orEmpty().mapNotNull { e ->
        val id = e.all("annotations").firstNotNullOfOrNull { it.text()?.substringAfter("nr_viagem:", "")?.ifEmpty { null } } ?: return@mapNotNull null; val c = e["location"].all("coordinates").mapNotNull { it.text()?.toDoubleOrNull() }
        if (c.size < 2) null else Sight(id, Pt(c[1], c[0]), e.num("heading"), Times.iso(e.str("observationDateTime"))?.div(1000) ?: return@mapNotNull null) }
    private fun Net.read(l: List<Sight>, now: Long) { val known = HashMap<String, Spot>(); val move = HashMap<Way, ArrayList<Trip>>(); val lines = HashSet<String>(); var strange = 0; var sure = 0
        for (e in l) { val id = e.id; val t = e.at; val p = e.pt; val cap = e.cap; if (now / 1000 - t > 240) continue
            // La même course roule chaque jour : c'est celle dont l'heure est la plus proche.
            val x = byId[id]?.let { (r, k) -> listOf(day(t), day(t).minusDays(1)).filter { on(r, it) }.map { Booked(r, k, it, base(it)) }.minByOrNull { abs(t - it.plan(0)) } }
            if (x != null) { sure++; lines += x.way.route.id; val y = spot(x, p, t, cap) ?: continue; known["${x.run.n}.${x.k}.${x.day}"] = y; move.getOrPut(x.way) { ArrayList() } += Booked(x.run, x.k, x.day, x.base, y) }
            else { val w = shapes[id.substringBefore('|')] ?: continue; strange++; lines += w.route.id; free(id, w, p, t, cap)?.let { move.getOrPut(w) { ArrayList() } += it } } }
        moving = move; spots = known; other = if (strange > sure) lines else emptySet(); good = now }
    /** À quel endroit de son parcours. Une ligne repasse parfois par la même rue, dans l'autre sens : son cap tranche. */
    private fun Net.fit(w: Way, p: Pt, cap: Double?, about: Double?): Double? { val t = Track(w.line); if (t.length < 200) return null; val n = (t.length / 1_500).toInt().coerceIn(1, 24); val step = t.length / n
        return (0 until n).mapNotNull { i -> t.snap(p, i * step, (i + 1) * step) }.filter { it.off < 120 }.minByOrNull { x -> val turn = if (cap == null) 0.0 else abs((Geo.bearing(t.at((x.along - 25).coerceAtLeast(0.0)), t.at((x.along + 25).coerceAtMost(t.length))) - cap + 540) % 360 - 180); x.off + (if (turn > 100) 150 else 0) + (if (about == null) 0.0 else abs(x.along - about) / 40) }?.along }
    /** Le dernier arrêt derrière lui, et la part du chemin faite vers le suivant. */
    private fun Net.between(w: Way, a: Double): Pair<Int, Double> { val rule = rule(w); val i = rule.indexOfLast { it <= a + 15 }.coerceIn(0, w.last - 1); val span = rule[i + 1] - rule[i]; return i to if (span < 1) 0.0 else ((a - rule[i]) / span).coerceIn(0.0, 1.0) }
    private fun Net.spot(t: Booked, p: Pt, sec: Long, cap: Double?): Spot? { val w = t.way; if (w.line.size < 2) return null; val rule = rule(w); val off = t.run.time.off; val a = fit(w, p, cap, rule[off.indexOfLast { it <= sec - t.plan(0) }.coerceIn(0, w.last)]) ?: return null; val (i, share) = between(w, a)
        val late = (sec - t.plan(i) - (off[i + 1] - off[i]) * share).toInt().let { if (i == 0 && a - rule[0] < 120 && it < 0) 0 else it }; return if (late !in -1_800..5_400) null else if (late < -180) (0..w.last).firstOrNull { t.plan(it) >= sec }?.let { Spot(rule[it], it, 0, sec) } else Spot(a, if (a > rule[i] + 40) i + 1 else i, late, sec) }
    private fun Net.free(id: String, w: Way, p: Pt, sec: Long, cap: Double?): Free? { if (w.line.size < 2) return null; val rule = rule(w); val a = fit(w, p, cap, null) ?: return null
        // Au terminus, personne ne sait quand il partira ; à l'arrivée, sa course est finie.
        if (a < rule[0] + 120 || a > rule[w.last] - 40) return null; val (i, share) = between(w, a); val d = day(sec); val clock = sec - base(d)
        fun since(o: IntArray) = (o[i] + (o[i + 1] - o[i]) * share).toInt()
        // Le temps que ce parcours demande à cette heure-ci, un jour semblable si l'on en trouve un.
        val all = w.times.flatMap { t -> t.runs.map { r -> Triple(t, r, r.start.minOf { abs(clock - it - since(t.off)) }) } }; val o = (all.filter { on(it.second, d) }.ifEmpty { all }).minByOrNull { it.third }?.first?.off ?: return null
        // Le même véhicule, une minute plus tard : le chemin qu'il a fait dit à quelle allure la ville roule. Ceux qui n'ont pas bougé comptent aussi.
        val now = since(o); before.put(id, now to sec)?.let { (s, t) -> val gone = sec - t; val made = now - s; if (gone in 40..400 && made in -30..900) { spentReal = spentReal * 0.998 + gone; spentPlan = spentPlan * 0.998 + made } }; if (before.size > 2_000) before.clear()
        return Free(id, d, w, o, a, if (a > rule[i] + 40) i + 1 else i, now, sec, pace) }
    /** À cet instant, la fiche publiée de cette ligne est finie, et l'application la reconduit : de quel réseau, et depuis quand. */
    fun carried(line: String, at: Long): Pair<String, LocalDate>? = if (!mine(line)) null else table().firstOrNull { line.startsWith(it.tag + "_") }?.let { e -> (e.name to e.sure).takeIf { Times.day(at, e.zone.id) > e.sure } }
    /** Un de ces réseaux passe-t-il par ici ? */
    fun near(p: Pt) = table().any { live(it) && it.has(p) }

    // --- La même forme que Transitous

    private fun s(v: String?) = v?.let { JsonPrimitive(it) }
    private fun obj(vararg p: Pair<String, JsonElement?>) = JsonObject(LinkedHashMap<String, JsonElement>(p.size * 2).also { m -> for ((k, v) in p) if (v != null) m[k] = v })
    private fun iso(sec: Long) = JsonPrimitive(Times.toIso(sec / 60 * 60_000))
    private val NO = JsonPrimitive(false); private val YES = JsonPrimitive(true)
    private fun Net.id(x: Stop) = "${entry.tag}_${x.id}"
    private fun sec(v: Long) = JsonPrimitive(Times.toIso(v * 1000))
    /** Un arrêt, et l'heure où ce véhicule y passe. */
    private fun Net.place(i: Int, t: Trip? = null, pos: Int = 0, arr: Boolean = false, dep: Boolean = false): JsonObject { val x = stops[i]; val real = t?.real(pos)?.let(::sec); val plan = t?.plan(pos)?.let { if (real == null) iso(it) else sec(it) }; val now = real ?: plan
        return obj("name" to s(x.name), "stopId" to s(id(x)), "lat" to JsonPrimitive(x.pt.lat), "lon" to JsonPrimitive(x.pt.lon), "tz" to s(entry.zone.id), "arrival" to now.takeIf { arr }, "scheduledArrival" to plan.takeIf { arr }, "departure" to now.takeIf { dep }, "scheduledDeparture" to plan.takeIf { dep }, "track" to s(x.quay), "scheduledTrack" to s(x.quay)) }
    private fun Net.number(t: Trip) = "%s_%s_%s_%s".format(t.day.toString().replace("-", ""), if (t is Free) "00:00" else java.time.Instant.ofEpochSecond(t.at(0)).atZone(entry.zone).toLocalTime().toString().take(5), entry.tag, when (t) { is Booked -> "${t.run.n}.${t.k}"; is Free -> "v:${t.id}"; else -> "" })
    private fun Net.said(w: Way) = arrayOf("mode" to s(w.route.mode), "realTime" to NO, "headsign" to s(w.head), "agencyName" to s(entry.name), "routeId" to s("${entry.tag}_${w.route.id}"), "directionId" to s(w.dir), "routeShortName" to s(w.route.short.ifEmpty { w.route.long }), "routeLongName" to s(w.route.long), "displayName" to s(w.route.short.ifEmpty { w.route.long }), "routeColor" to s(w.route.color), "routeTextColor" to s(w.route.ink), "tripTo" to stops[w.stops.last()].let { x -> obj("name" to s(x.name), "stopId" to s(id(x))) })
    private fun encode(l: List<Pt>, f: Double = 1e5): String { val o = StringBuilder(); var pa = 0L; var po = 0L; fun put(v: Long) { var x = if (v < 0) (v shl 1).inv() else v shl 1; while (x >= 32) { o.append(((32L or (x and 31)) + 63).toInt().toChar()); x = x shr 5 }; o.append((x + 63).toInt().toChar()) }; for (p in l) { val a = Math.round(p.lat * f); val b = Math.round(p.lon * f); put(a - pa); put(b - po); pa = a; po = b }; return o.toString() }
    private fun shape(l: List<Pt>) = obj("points" to s(encode(l)), "precision" to JsonPrimitive(5), "length" to JsonPrimitive(l.size))
    /** Ce véhicule, d'un arrêt à un autre. */
    private fun Net.ride(t: Trip, a: Int, b: Int): JsonObject { val w = t.way; val p = if (w.line.size < 2) (a..b).map { stops[w.stops[it]].pt } else if (a == 0 && b == w.last) w.line else { val k = Track(w.line); val x = k.snap(stops[w.stops[a]].pt); val y = k.snap(stops[w.stops[b]].pt, x?.along ?: 0.0); if (x == null || y == null || y.along - x.along < 5) (a..b).map { stops[w.stops[it]].pt } else k.slice(x.along, y.along) }
        val plan = t.plan(a) != null; val live = t.real(a) != null; fun time(pos: Int) = t.real(pos)?.let(::sec) ?: t.plan(pos)?.let(::iso)
        return obj(*said(w), "realTime" to if (live) YES else NO, "tripId" to s(number(t)), "from" to place(w.stops[a], t, a, dep = true), "to" to place(w.stops[b], t, b, arr = true), "startTime" to time(a), "endTime" to time(b), "scheduledStartTime" to if (plan) iso(t.plan(a)!!) else null, "scheduledEndTime" to if (plan) iso(t.plan(b)!!) else null, "reservation" to if (w.mark(a) == 'r') s("COMPULSORY") else null, "distance" to JsonPrimitive(Track(p).length), "legGeometry" to shape(p), "intermediateStops" to JsonArray((a + 1 until b).map { place(w.stops[it], t, it, true, true) })) }

    /** Ce qui part d'autour d'un point, ou d'un arrêt précis et de ses quais. @param kinds les modes voulus ; vide, tous. */
    suspend fun departures(p: Pt, meters: Int, time: Long, n: Int, window: Int = 86_400, stop: String? = null, exact: Boolean = false, kinds: Set<String> = emptySet()): List<JsonElement> { val tag = stop?.takeIf(::mine)?.substringBefore('_'); val l = here(p, tag); if (l.isEmpty()) return emptyList(); val soon = abs(time - System.currentTimeMillis()) < 3_600_000; if (soon) follow(l)
        return withContext(Dispatchers.Default) { val from = time / 1000; class Hit(val net: Net, val trip: Trip, val pos: Int, val at: Long); val out = ArrayList<Hit>()
            for (net in l) { val own = if (tag == null) null else net.stops.indexOfFirst { "${tag}_${it.id}" == stop }.takeIf { it >= 0 }; val at = if (own != null && exact) listOf(own) else if (own != null) net.around(net.stops[own].pt, 110.0).map { it.first }.filter { it == own || Words.alike(net.stops[it].name, net.stops[own].name) > 0.6 } else net.around(p, meters.toDouble()).map { it.first }; val d0 = net.day(from)
                for (x in at) for (c in net.calls[x]) { val w = net.ways[c ushr 10]; val pos = c and 1023; if (pos == w.last || w.mark(pos) == 'm' || kinds.isNotEmpty() && w.route.mode !in kinds) continue
                    // En direct : celui qui est passé disparaît, celui qui est en retard reste affiché après son heure prévue.
                    if (soon) net.moving[w]?.forEach { t -> if (pos >= t.next && t.at(pos) in from - 45..from + window) out += Hit(net, t, pos, t.at(pos)) }
                    for (d in -1L..(window / 86_400 + 1L)) { val day = d0.plusDays(d); val base = net.base(day); if (base > from + window) break; for (t in w.times) for (r in t.runs) if (net.on(r, day)) for (k in r.start.indices) { val sec = base + r.start[k] + t.off[pos]; if (sec > from + window) break; if (sec < from) continue; val y = net.booked(r, k, day, base); if (!soon || y.spot == null && !net.ghost(y, pos)) out += Hit(net, y, pos, sec) } } } }
            // Une télécabine part chaque minute : elle ne doit pas cacher le bus qui passe une fois par heure.
            val all = out.sortedBy { it.at }; val some = if (exact || all.size <= n) all else { val g = all.groupBy { it.trip.way.route.id + it.trip.way.head }; val each = maxOf(6, n / g.size); g.values.flatMap { it.take(each) }.sortedBy { it.at } }
            some.take(n).map { h -> val w = h.trip.way; h.net.run { obj(*said(w), "tripId" to s(number(h.trip)), "place" to JsonObject(mark(w.stops[h.pos]) + place(w.stops[h.pos], h.trip, h.pos, true, true)), "realTime" to if (h.trip.real(h.pos) != null) YES else NO, "pickupDropoffType" to s("NORMAL")) } } } }

    private val inner = Regex("^(\\d{4})(\\d\\d)(\\d\\d)_\\d\\d:\\d\\d_(${HEAD}[^_]+)_(?:v:(.+)|(\\d+)\\.(\\d+))$")
    /** Un véhicule d'après son numéro, avec sa place d'à présent. */
    private suspend fun find(id: String): Pair<Net, Trip>? { val m = inner.find(id)?.groupValues ?: return null; val net = of(m[4]) ?: return null; follow(listOf(net)); val d = LocalDate.of(m[1].toInt(), m[2].toInt(), m[3].toInt())
        if (m[5].isNotEmpty()) return net.moving.values.firstNotNullOfOrNull { l -> l.firstOrNull { it is Free && it.id == m[5] } }?.let { net to it }
        val r = net.runs.getOrNull(m[6].toInt()) ?: return null; val k = m[7].toInt(); return if (k in r.start.indices) net to net.booked(r, k, d, net.base(d)) else null }
    /** La course entière d'un véhicule. */
    suspend fun trip(id: String): JsonElement? = find(id)?.let { (net, t) -> net.ride(t, 0, t.way.last) }

    /** Un parcours de chaque ligne qui passe autour d'un point. */
    private fun Net.passing(p: Pt, meters: Int): List<Way> = around(p, meters.toDouble()).flatMap { (x, _) -> calls[x].map { ways[it ushr 10] } }.distinctBy { it.route.id }
    /** Les lignes d'ici qui roulent aujourd'hui sur d'autres horaires que ceux de leur fiche. */
    suspend fun strange(p: Pt, meters: Int): List<JsonElement> = here(p).filter { it.entry.live != null }.also { follow(it) }.flatMap { net -> net.passing(p, meters).filter { it.route.id in net.other }.map { net.run { obj(*said(it)) } } }
    /** Les lignes qui passent autour d'un point, qu'il en roule une maintenant ou non. */
    suspend fun lines(p: Pt, meters: Int): List<JsonElement> = here(p).flatMap { net -> net.passing(p, meters).map { net.run { obj(*said(it)) } } }
    /** Les arrêts d'un morceau de carte. */
    suspend fun stops(a: Pt, b: Pt): List<JsonElement> { val z = Area(a, b); return here(z.mid).flatMap { net -> net.stops.indices.filter { i -> net.stops[i].pt in z && net.calls[i].isNotEmpty() }.take(500).map { net.mark(it) } } }
    private fun Net.mark(i: Int) = JsonObject(place(i) + mapOf("modes" to JsonArray(calls[i].map { ways[it ushr 10].route.mode }.distinct().map { JsonPrimitive(it) }), "importance" to JsonPrimitive(calls[i].size / 100.0)))
    /** Des arrêts d'après leur nom, dans les réseaux d'ici. */
    suspend fun named(text: String, near: Pt?): List<JsonElement> { if (near == null) return emptyList(); val t = Words.list(text); if (t.isEmpty()) return emptyList()
        return here(near).flatMap { net -> net.stops.indices.mapNotNull { i -> val n = Words.list(net.stops[i].name); val k = t.map { x -> n.maxOfOrNull { Words.match(x, it) } ?: 0f }; if (k.any { it < 0.55f } || net.calls[i].isEmpty()) null else Triple(i, k.average(), Geo.meters(near, net.stops[i].pt)) }.sortedWith(compareBy({ -Math.round(it.second * 5) }, { it.third })).distinctBy { Words.plain(net.stops[it.first].name) }.take(6)
            .map { (i, _, _) -> JsonObject(net.mark(i) + mapOf("type" to JsonPrimitive("STOP"), "id" to JsonPrimitive(net.id(net.stops[i])), "country" to JsonPrimitive(net.entry.land))) } } }

    private val pieces = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** Un véhicule, de l'arrêt précédent à l'arrêt [n], entre deux instants. */
    private fun Net.hop(x: Trip, n: Int, start: Long, end: Long, line: String): JsonObject { val w = x.way; val o = said(w); val late = x.plan(n)?.let { x.at(n) - it } ?: 0
        return obj(*o, "realTime" to if (x.real(n) != null) YES else NO, "trips" to JsonArray(listOf(obj(*o, "tripId" to s(number(x))))), "departure" to sec(start), "scheduledDeparture" to sec(start - late), "arrival" to sec(end), "scheduledArrival" to sec(end - late), "from" to place(w.stops[n - 1], x, n - 1, dep = true), "to" to place(w.stops[n], x, n, arr = true), "polyline" to s(line)) }
    /** Ce qui roule dans ce cadre, sur deux minutes. @param fine décimales des tracés. */
    suspend fun hops(a: Pt, b: Pt, now: Long, fine: Int): List<JsonElement> { val z = Area(a, b); val l = here(z.mid); if (l.isEmpty()) return emptyList(); follow(l)
        return withContext(Dispatchers.Default) { if (pieces.size > 4_000) pieces.clear(); val out = ArrayList<JsonElement>(); val t0 = now / 1000 - 15; val t1 = t0 + 115; val f = Math.pow(10.0, fine.toDouble()); fun seen(p: Pt) = p in z
            for (net in l) for ((wi, w) in net.ways.withIndex()) { if (w.stops.none { seen(net.stops[it].pt) }) continue; val list = net.moving[w].orEmpty()
                fun piece(i: Int) = pieces.getOrPut("${net.entry.tag}$wi.$i.$fine") { val p = net.stops[w.stops[i]].pt; val q = net.stops[w.stops[i + 1]].pt; val track = if (w.line.size < 2) null else Track(w.line); val m = track?.snap(p); val n = track?.snap(q, m?.along ?: 0.0); encode(if (m == null || n == null || n.along - m.along < 5) listOf(p, q) else track.slice(m.along, n.along), f) }
                fun near(n: Int) = seen(net.stops[w.stops[n - 1]].pt) || seen(net.stops[w.stops[n]].pt)
                // Suivi par GPS, il part de l'endroit même où il a été vu ; la suite se compte d'arrêt en arrêt.
                if (list.isNotEmpty()) { val track = Track(w.line); val rule = net.rule(w); for (x in list) { val n0 = x.next.coerceAtLeast(1); for (n in n0..w.last) { val start = if (n == n0) x.seen else x.at(n - 1); if (start > t1) break; val end = maxOf(x.at(n), start + 3); if (end < t0 || !near(n)) continue; val from = if (n == n0) x.along else rule[n - 1]; out += net.hop(x, n, start, end, encode(track.slice(from, maxOf(from + 3, rule[n])), f)) } } }
                // Les autres : leur place se déduit de leur fiche.
                if (w.route.id !in net.other) for (t in w.times) for (r in t.runs) for (day in listOf(net.day(t0).minusDays(1), net.day(t0))) if (net.on(r, day)) { val base = net.base(day)
                    for (k in r.start.indices) { val gone = t0 - base - r.start[k]; if (gone < -115) break; if (gone >= t.off.last()) continue; val x = net.booked(r, k, day, base); if (x.spot != null) continue
                        for (n in t.off.indexOfLast { it <= maxOf(gone, 0) }.coerceIn(0, w.last - 1) + 1..w.last) { val start = x.at(n - 1); if (start > t1) break; if (near(n)) out += net.hop(x, n, start, maxOf(x.at(n), start + 1), piece(n - 1)) } } } }
            out.take(900) } }

    // --- Des trajets, sans quitter le téléphone

    private class Label(val at: Long, val trip: Trip?, val board: Int, val alight: Int, val stop: Int, val prev: Label?, val walk: Int)
    /** Marcher en ville : un quart de plus que tout droit. */
    private fun steps(meters: Double, speed: Double) = (meters * 1.25 / speed).toInt() + 20
    private const val CHANGE = 60

    /** Le plus tôt possible, avec un véhicule, puis deux, puis trois : une tournée par véhicule. */
    private fun Net.first(start: Map<Int, Int>, goal: Map<Int, Int>, sec: Long, rides: Int, speed: Double, skip: Set<String>): List<Label> { val best = LongArray(stops.size) { Long.MAX_VALUE }; var front = HashMap<Int, Label>(); var end = Long.MAX_VALUE; val out = ArrayList<Label>()
        for ((x, w) in start) { best[x] = sec + w; front[x] = Label(sec + w, null, 0, 0, x, null, w) }
        repeat(rides) { val seen = HashMap<Int, Int>(); for (x in front.keys) for (c in calls[x]) { val w = c ushr 10; val pos = c and 1023; if (pos < ways[w].last && ways[w].route.mode !in skip) seen[w] = minOf(seen[w] ?: pos, pos) }
            val next = HashMap<Int, Label>()
            for ((wi, p0) in seen) { val w = ways[wi]; var cur: Trip? = null; var from: Label? = null; var board = 0
                for (pos in p0..w.last) { val x = w.stops[pos]; val t = cur; if (t != null && w.mark(pos) != 'd') { val at = t.at(pos); if (at < best[x] && at < end) { best[x] = at; next[x] = Label(at, t, board, pos, x, from, 0) } }
                    val l = front[x]; if (l != null && pos < w.last && w.mark(pos) != 'm') { val ready = l.at + if (l.prev == null) 0 else CHANGE; if (cur == null || cur.at(pos) > ready) next(w, pos, ready)?.let { n -> if (cur == null || n.at(pos) < cur!!.at(pos)) { cur = n; from = l; board = pos } } } } }
            var win: Label? = null; for ((x, l) in next) goal[x]?.let { if (l.at + it < end) { end = l.at + it; win = Label(end, null, 0, 0, -1, l, it) } }; win?.let { out += it }
            val far = HashMap(next); for ((x, l) in next) for ((y, m) in beside(x)) { val at = l.at + steps(m, speed); if (at < best[y] && at < end) { best[y] = at; far[y] = Label(at, null, 0, 0, y, l, steps(m, speed)) } }
            front = far; if (front.isEmpty()) return out }
        return out }

    /** @param arrive arriver avant [time], au lieu de partir après. @param reach en mètres, jusqu'où l'on marche. */
    suspend fun plan(from: Pt, to: Pt, time: Long, arrive: Boolean, reach: Double, speed: Double, rides: Int, skip: Set<String> = emptySet(), most: Int = 5, span: Long? = null): List<JsonElement> { val l = here(from).filter { it.entry.has(to) }; if (l.isEmpty() || Geo.meters(from, to) < 350) return emptyList(); if (abs(time - System.currentTimeMillis()) < 5_400_000) follow(l)
        return withContext(Dispatchers.Default) { l.flatMap { net -> net.journeys(from, to, time / 1000, arrive, reach, speed, rides, skip, most, span) } } }

    private fun Net.journeys(from: Pt, to: Pt, want: Long, arrive: Boolean, reach: Double, speed: Double, rides: Int, skip: Set<String>, most: Int, span: Long?): List<JsonElement> {
        val start = around(from, reach / 1.25).associate { it.first to steps(it.second, speed) }; val goal = around(to, reach / 1.25).associate { it.first to steps(it.second, speed) }; if (start.isEmpty() || goal.isEmpty()) return emptyList()
        val direct = steps(Geo.meters(from, to), speed); var t = if (arrive) want - (span ?: minOf(3 * 3_600L, direct / 2 + 5_400L)) else want; val stop = if (arrive) want else want + (span ?: (4 * 3_600L)); val out = LinkedHashMap<String, Pair<Long, JsonElement>>(); var turn = 0
        while (t < stop && turn++ < 60 && (arrive || out.size < most)) { val found = first(start, goal, t, rides, speed, skip); if (found.isEmpty()) break; var soon = Long.MAX_VALUE
            for (f in found) { val chain = generateSequence(f) { it.prev }.toList().asReversed(); val r = chain.filter { it.trip != null }.toMutableList(); if (r.isEmpty()) continue
                // Chaque véhicule, le plus tard possible sans rater le suivant : on attend le moins longtemps dehors.
                for (i in r.size - 2 downTo 0) { val b = r[i + 1]; val foot = chain[chain.indexOf(b) - 1].let { if (it.trip == null) it.walk else 0 }; val x = r[i]; val y = late(x.trip!!.way, x.board, x.alight, b.trip!!.at(b.board) - foot - CHANGE, x.trip); if (y !== x.trip) { val n = Label(y.at(x.alight), y, x.board, x.alight, x.stop, x.prev, 0); r[i] = n } }
                val a = chain[0].walk; val leave = r[0].trip!!.at(r[0].board) - a; soon = minOf(soon, leave); if (arrive && f.at > want) continue
                // Marcher irait aussi vite : ce trajet ne sert à rien.
                if (f.at - leave > direct + 300 && r.size > 1 || f.at - leave > direct * 1.3 && direct < 1_500) continue
                out.putIfAbsent(r.joinToString { number(it.trip!!) }, leave to build(from, to, a, f.walk, r, leave, f.at)) }
            t = if (soon == Long.MAX_VALUE) break else maxOf(soon, t) + 60 }
        // Un trajet qui part plus tôt et arrive plus tard qu'un autre ne se propose pas.
        val all = out.values.sortedBy { it.first }.toList(); return (if (arrive) all.takeLast(most) else all.take(most)).map { it.second } }

    private fun Net.build(from: Pt, to: Pt, access: Int, egress: Int, r: List<Label>, leave: Long, reach: Long): JsonElement { val legs = ArrayList<JsonElement>()
        fun end(n: String, p: Pt) = obj("name" to s(n), "lat" to JsonPrimitive(p.lat), "lon" to JsonPrimitive(p.lon), "tz" to s(entry.zone.id))
        fun walk(a: JsonObject, b: JsonObject, p: Pt, q: Pt, x: Long, y: Long) = obj("mode" to s("WALK"), "from" to JsonObject(a + ("departure" to iso(x))), "to" to JsonObject(b + ("arrival" to iso(y))), "startTime" to iso(x), "endTime" to iso(y), "scheduledStartTime" to iso(x), "scheduledEndTime" to iso(y), "realTime" to NO, "distance" to JsonPrimitive(Geo.meters(p, q) * 1.25), "legGeometry" to shape(listOf(p, q)))
        r.forEachIndexed { i, l -> val t = l.trip!!; val a = t.way.stops[l.board]; val b = t.way.stops[l.alight]
            if (i == 0) legs += walk(end("START", from), place(a), from, stops[a].pt, leave, leave + access)
            else { val p = r[i - 1]; val c = p.trip!!.way.stops[p.alight]; if (c != a) { val x = p.trip.at(p.alight); legs += walk(place(c), place(a), stops[c].pt, stops[a].pt, x, x + steps(Geo.meters(stops[c].pt, stops[a].pt), 1.15)) } }
            legs += ride(t, l.board, l.alight)
            if (i == r.lastIndex) legs += walk(place(b), end("END", to), stops[b].pt, to, reach - egress, reach) }
        return obj("id" to s(AGAIN + r.joinToString(";") { "${number(it.trip!!)}~${it.board}~${it.alight}" }), "startTime" to iso(leave), "endTime" to iso(reach), "transfers" to JsonPrimitive(r.size - 1), "legs" to JsonArray(legs)) }

    private val bridges = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JsonElement?>>()
    /** Le meilleur chemin par ces réseaux entre un point et un train : arrivé avant [before], en partant le plus tard possible ; ou parti après [after], arrivé le plus tôt. */
    suspend fun bridge(a: Pt, b: Pt, after: Long?, before: Long?, reach: Double, speed: Double, skip: Set<String> = emptySet()): JsonElement? { if (Geo.meters(a, b) < 600 || table().none { live(it) && it.has(a) && it.has(b) }) return null
        val now = System.currentTimeMillis(); if (bridges.size > 200) bridges.clear(); val k = "%.4f,%.4f,%.4f,%.4f,%s,%s,%s".format(java.util.Locale.ROOT, a.lat, a.lon, b.lat, b.lon, after, before, skip); bridges[k]?.let { if (now - it.first < 25_000) return it.second }
        fun end(e: JsonElement) = Times.iso(e.str("endTime")) ?: Long.MAX_VALUE
        // Un train n'attend pas : une minute et demie de marge. On part d'une heure plus tôt, puis de deux si rien ne passe.
        val r = if (after != null) plan(a, b, after + 60_000, false, reach, speed, 2, skip, 2, before?.let { (it - after) / 1_000 } ?: 5_400).minByOrNull(::end)?.takeIf { before == null || end(it) <= before - 90_000 }
            else { val usual = (Geo.meters(a, b) / 5.0).toLong() + 900; listOf(usual, usual * 2 + 1_800).firstNotNullOfOrNull { x -> plan(a, b, before!! - 90_000, true, reach, speed, 2, skip, 1, x).lastOrNull() } }
        bridges[k] = now to r; return r }

    private const val AGAIN = "carnet:"
    /** Ce même trajet, aux heures de maintenant. @param speed en mètres par seconde. */
    suspend fun again(ref: String?, from: Pt, to: Pt, speed: Double): JsonElement? { if (ref == null || !ref.startsWith(AGAIN)) return null; val l = ref.removePrefix(AGAIN).split(';').map { x -> val c = x.split('~'); val (net, t) = find(c[0]) ?: return null; Triple(net, t, c[1].toInt() to c[2].toInt()) }; val net = l[0].first
        val r = l.map { (_, t, x) -> if (x.second > t.way.last || x.first >= x.second) return null; Label(t.at(x.second), t, x.first, x.second, t.way.stops[x.second], null, 0) }; val a = steps(Geo.meters(from, net.stops[r[0].trip!!.way.stops[r[0].board]].pt), speed); val b = steps(Geo.meters(net.stops[r.last().stop].pt, to), speed)
        return net.build(from, to, a, b, r, r[0].trip!!.at(r[0].board) - a, r.last().at + b) }
}
