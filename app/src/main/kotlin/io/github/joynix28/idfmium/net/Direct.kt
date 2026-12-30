// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.Geo
import io.github.joynix28.idfmium.core.Pt
import io.github.joynix28.idfmium.core.Times
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Le temps réel lu chez le réseau lui-même, quand Transitous ne le relaie pas : Montpellier, Clermont-Ferrand,
 * Saint-Étienne, Le Mans, Grenoble, Niort… Les courses viennent de Transitous ; seules leurs heures sont remplacées,
 * et seulement si c'est bien la même course : même numéro, ou même ligne, même arrêt et même minute prévue.
 * Sinon, la fiche horaire reste, et l'application le dit.
 */
object Direct {
    /** RT : GTFS-RT, tout le réseau d'un coup. EST : pareil, mais des heures calculées par une autorité pour ses réseaux, comme au Portugal. ET : SIRI, tout le réseau d'un coup. OTP et RTM : un arrêt à la fois, à Grenoble et à Marseille. VP : la place des véhicules, sans aucune heure, comme en Wallonie. STIB : l'attente à chaque arrêt de Bruxelles, sans dire quelle course arrive. PAIR : du GTFS-RT dont les numéros de course ne sont pas ceux de la fiche, comme à Valenciennes ou à Venise ; chaque véhicule se reconnaît à son arrêt et à son terminus. ETP : pareil, en SIRI, comme à Libourne. STAR : les deux prochaines rames de chaque station du métro de Rennes. */
    enum class Kind { RT, EST, VP, PAIR, ET, ETP, OTP, RTM, STIB, STAR;
        /** On demande un arrêt à la fois. */ val single get() = this == OTP || this == RTM || waits
        /** Il dit quand le prochain arrive, pas lequel c'est. */ val waits get() = this == STIB || this == STAR
        /** Ses numéros de course ne sont pas ceux de la fiche. */ val paired get() = this == PAIR || this == ETP
        /** Le numéro d'un arrêt, tel que ce service l'écrit. */ fun stop(id: String) = if (paired) nu(id) else if (this == STAR) id.substringAfterLast('-') else id }

    /** @param feed son nom chez Transitous. @param head le début de ses numéros de course, quand plusieurs réseaux partagent un flux. @param cut ce qui se compare de ces numéros : « debut » ou « fin », les chiffres d'un bout, quand le reste change d'un fichier à l'autre ; « partiel », tout sauf le tampon « :T3992197117 » de la SNCB, pour un réseau qui ne parle que de quelques arrêts : voir [Trip.some]. */
    data class Source(val feed: String, val head: String, val kind: Kind, val url: String, val pt: Pt, val cut: String = "")

    /** La liste, refaite et essayée chaque semaine : direct.tsv. */
    @Volatile var table: () -> List<Source> = { emptyList() }
    private fun source(feed: String, trip: String): Source? = table().firstOrNull { it.feed == feed && trip.startsWith(it.head) }

    /** Un de ces réseaux roule-t-il par ici ? Un bus en retard doit alors se chercher un peu avant maintenant. */
    fun near(p: Pt): Boolean = table().any { abs(it.pt.lat - p.lat) < 0.4 && Geo.meters(it.pt, p) < 35_000 }

    // --- Ce que dit un réseau

    /** Un arrêt annoncé. @param late son retard, en millisecondes. @param how 1 : pas desservi, 2 : on n'en sait rien. @param rank son rang dans la course, le seul repère quand il n'a pas de numéro. */
    class Stop(val id: String, val arr: Long?, val dep: Long?, val late: Long?, val how: Int = 0, val rank: Int = -1) { val time get() = dep ?: arr; val plan get() = late?.let { l -> time?.minus(l) } }
    /** @param sure faux quand son heure est juste, mais que son retard ne l'est peut-être pas : un autre départ prévu lui irait presque aussi bien. @param some vrai quand il ne parle que de quelques arrêts : à la SNCB, ceux où son retard change ; chez De Lijn, ceux qu'il vient de passer. Se taire sur les autres ne veut pas dire qu'il y est passé, ni qu'on n'en sait rien. */
    class Trip(val id: String, val line: String, val day: String?, val off: Boolean, val late: Long?, val sure: Boolean = true, val some: Boolean = false, stops: () -> List<Stop>) { val stops: List<Stop> by lazy(stops) }
    /** Un véhicule vu sur la route. @param stop l'arrêt où il est, si [held], ou vers lequel il roule ; vide quand personne ne le dit. @param rank le rang de cet arrêt dans sa course. */
    class Car(val id: String, val day: String?, val stop: String, val rank: Int, val held: Boolean, val pt: Pt, val at: Long, val cap: Double? = null)
    /** Les prochains d'une ligne à un arrêt, dont on sait l'heure et la destination, mais pas la course. */
    class Wait(val time: Long, val toward: String)
    class Feed(val trips: List<Trip>, val cars: Map<String, Car> = emptyMap(), val waits: Map<String, List<Wait>> = emptyMap()) {
        private val byId by lazy { trips.associateBy { it.id } }
        /** La même ligne, au même arrêt, à la même minute prévue. Deux courses à la même place ne se distinguent pas : aucune. */
        private val byPlan by lazy { val m = HashMap<String, Trip?>(); for (t in trips) for (s in t.stops) { val p = s.plan ?: continue; val k = "${t.line}|${s.id}|${Math.floorDiv(p, 60_000L)}"; m[k] = if (k in m && m[k] !== t) null else t }; m }
        operator fun get(id: String) = byId[id]
        fun at(line: String, stop: String, plan: Long): Trip? = byPlan["$line|$stop|${Math.floorDiv(plan, 60_000L)}"]
        /** Le rang du premier arrêt d'une course : un, parfois zéro. Rien tant qu'aucune course à son départ ne le montre. */
        val base: Int? by lazy { var one = false; for (t in trips) for (s in t.stops) if (s.rank == 0) return@lazy 0 else if (s.rank == 1) one = true; if (one) 1 else null }
        /** Les arrêts où finissent les courses annoncées. */
        val ends: Set<String> by lazy { trips.mapNotNullTo(HashSet()) { it.stops.lastOrNull()?.id } }
        /** Les véhicules qui vont passer à un arrêt. */
        val passing: Map<String, List<Pair<Trip, Long>>> by lazy { val m = HashMap<String, MutableList<Pair<Trip, Long>>>(); for (t in trips) if (!t.off) for ((i, s) in t.stops.withIndex()) if (i < t.stops.lastIndex && s.how == 0) s.time?.let { m.getOrPut(s.id) { ArrayList() } += t to it }; m }
    }

    private val wrapped = Regex("^[^:]*:(?:Service|Vehicle)Journey:(.+?)(?::LOC)?$"); private val hub = Regex("^\\[\\w+]\\[\\w+]|^op\\d_"); private val train = Regex("^(\\d{1,6})_20\\d{6}$"); private val lap = Regex(":T\\d+$")
    /** « CA_TULLE:VehicleJourney:155 » et « CA_TULLE:ServiceJourney:155:LOC » sont la même course. Un train portugais garde son numéro quand la date de sa fiche change. */
    fun core(s: String, cut: String): String = when (cut) { "debut" -> s.takeWhile(Char::isDigit); "fin" -> s.takeLastWhile(Char::isDigit); "partiel" -> core(lap.replace(s, "")); else -> "" }.ifEmpty { core(s) }
    fun core(s: String): String { val t = if (s.startsWith("[") || s.startsWith("op")) hub.replaceFirst(s, "") else s; return (wrapped.find(t) ?: train.find(t))?.groupValues?.get(1).let { it ?: t }.replace(':', '-') }
    private fun bare(s: String) = s.removeSuffix(":LOC")
    /** Ce qui reste d'un numéro d'arrêt ou de ligne une fois l'habillage ôté : « NAVINEO:StopPoint:BP:0355:LOC » et « 0355 » sont le même arrêt. */
    fun nu(s: String): String { if (':' !in s) return s; val l = s.split(':').filter { it.isNotEmpty() && it != "LOC" }; return l.lastOrNull { x -> x.any(Char::isDigit) } ?: l.lastOrNull() ?: s }
    /** « 187 », « 187-28453 » et « EXT187 » : la même ligne, d'une édition de la fiche à l'autre. */
    fun alike(a: String, b: String): Boolean { val x = nu(a).substringBefore('_').lowercase(); val y = nu(b).substringBefore('_').lowercase(); if (x.isEmpty() || y.isEmpty()) return false; val c = x.substringBefore('-'); val d = y.substringBefore('-'); return c == d || c.trimStart('0') == d.trimStart('0') || c.length > 1 && d.endsWith(c) && !d[d.length - c.length - 1].isDigit() || d.length > 1 && c.endsWith(d) && !c[c.length - d.length - 1].isDigit() }

    /** « 30024 » et « FR:76057:ZE:30024:ATOUMOD041 » sont le même arrêt. */
    private fun same(a: String, b: String) = a == b || a.length > 2 && b.length > a.length && ":$a:" in ":$b:"

    // --- GTFS-RT, en protobuf, lu sans bibliothèque

    private class Proto(val b: ByteArray, var i: Int = 0, val end: Int = b.size) {
        fun num(): Long { var r = 0L; var s = 0; while (true) { val x = b[i++].toInt(); r = r or ((x and 0x7F).toLong() shl s); if (x >= 0) return r; s += 7; if (s > 63) error("nombre trop long") } }
        inline fun each(f: (field: Int, value: Long, inner: Proto?) -> Unit) { while (i < end) { val k = num().toInt(); when (k and 7) {
            0 -> f(k ushr 3, num(), null); 1 -> i += 8; 5 -> i += 4
            2 -> { val n = num().toInt(); if (n < 0 || i + n > end) error("message coupé"); val p = Proto(b, i, i + n); i += n; f(k ushr 3, 0, p) }
            else -> error("format inconnu") } } }
        fun text() = String(b, i, end - i, Charsets.UTF_8)
        /** Un nombre à virgule de ce message, sans l'avancer. */
        fun float(field: Int): Float { var j = i; while (j < end) { val k = b[j++].toInt() and 0xFF; when (k and 7) { 5 -> { if (k ushr 3 == field) return Float.fromBits((b[j].toInt() and 0xFF) or (b[j + 1].toInt() and 0xFF shl 8) or (b[j + 2].toInt() and 0xFF shl 16) or (b[j + 3].toInt() shl 24)); j += 4 }; 1 -> j += 8; 0 -> while (b[j++] < 0) Unit; else -> return 0f } }; return 0f }
    }

    /** @param now un flux arrêté depuis longtemps ne dit plus rien de vrai : il est ignoré. @param guess des heures calculées, et non mesurées : voir [wise]. */
    fun gtfs(b: ByteArray, now: Long, guess: Boolean = false, plain: Boolean = false, cut: String = ""): Feed { var stamp = 0L; val out = ArrayList<Trip>()
        Proto(b).each { f, _, m -> if (f == 1) m?.each { g, v, _ -> if (g == 3) stamp = v * 1000 } else if (f == 2) m?.each { g, _, u -> if (g == 3 && u != null) (if (guess) wise(update(u, cut), now) else update(u, cut))?.let { t -> out += if (plain) Trip(t.id, t.line, t.day, t.off, t.late) { t.stops.map { Stop(nu(it.id), it.arr, it.dep, null, it.how, it.rank) } } else t } } }
        return Feed(if (stamp > 0 && now - stamp > STALE) emptyList() else out) }

    private fun update(u: Proto, cut: String): Trip { var id = ""; var line = ""; var day: String? = null; var how = 0; var late: Long? = null; val at = ArrayList<Proto>()
        u.each { f, v, m -> when (f) { 1 -> m?.each { g, w, x -> when (g) { 1 -> id = x!!.text(); 3 -> day = x!!.text(); 4 -> how = w.toInt(); 5 -> line = x!!.text() } }; 2 -> at += m!!; 5 -> late = v.toInt() * 1000L } }
        val some = cut == "partiel"; return Trip(core(id, cut), bare(line), day?.takeIf { it.length == 8 }, how == 3 || how == 7, late, some = some) { at.mapNotNull { stop(it, some) } } }

    /**
     * Des heures calculées se trompent toujours dans le même sens : elles croient le bus plus rapide que son horaire. Or un
     * conducteur en avance attend. Une avance n'est donc crue que tout près de l'arrêt, et le bus muet depuis dix minutes est oublié.
     */
    private fun wise(t: Trip, now: Long): Trip? { val timed = t.stops.filter { it.time != null && it.late != null }; if (timed.isEmpty()) return t
        val next = timed.firstOrNull { it.time!! > now - 90_000 } ?: return null; if (next.late!! !in -420_000L..5_400_000L || timed[0].time!! < now - 600_000 && timed.last().time!! < now) return null
        val l = t.stops.map { s -> val e = s.late; if (s.time == null || e == null || e >= -EARLY || s.time!! - now < 300_000 && e >= -300_000) s else Stop(s.id, s.arr?.minus(e), s.dep?.minus(e), 0, s.how) }; return Trip(t.id, t.line, t.day, t.off, t.late) { l } }

    /** @param quay « 8814001_5 » est la voie 5 de la gare 8814001. */
    private fun stop(p: Proto, quay: Boolean): Stop? { var id = ""; var how = 0; var rank = -1; val time = arrayOfNulls<Long>(2); val late = arrayOfNulls<Long>(2)
        p.each { f, v, m -> when (f) { 2, 3 -> m?.each { g, w, _ -> if (g == 1) late[f - 2] = w.toInt() * 1000L else if (g == 2) time[f - 2] = w * 1000 }; 1 -> rank = v.toInt(); 4 -> id = m!!.text().let { if (quay) it.substringBefore('_') else it }; 5 -> how = v.toInt() } }
        return if (id.isEmpty() && rank < 0) null else Stop(id, time[0], time[1], late[1] ?: late[0], if (how == 0 && time[0] == null && time[1] == null && late[0] == null && late[1] == null) 2 else how, rank) }

    /** La place des véhicules, en GTFS-RT. */
    fun cars(b: ByteArray, now: Long): Feed { val out = HashMap<String, Car>(); Proto(b).each { f, _, m -> if (f == 2) m?.each { g, _, u -> if (g == 4 && u != null) { var id = ""; var day: String? = null; var la = 0f; var lo = 0f; var cap = 0f; var rank = 0; var stop = ""; var how = 2; var at = 0L
        u.each { h, v, x -> when (h) { 1 -> x?.each { k, _, y -> if (k == 1) id = y!!.text() else if (k == 3) day = y!!.text() }; 2 -> x?.let { q -> la = q.float(1); lo = q.float(2); cap = q.float(3) }; 3 -> rank = v.toInt(); 4 -> how = v.toInt(); 5 -> at = v * 1000; 7 -> stop = x!!.text() } }
        if (id.isNotEmpty() && now - at < STALE && (la != 0f || lo != 0f)) core(id).let { out[it] = Car(it, day?.takeIf { d -> d.length == 8 }, stop, rank, how == 1, Pt(la.toDouble(), lo.toDouble()), at, cap.toDouble().takeIf { c -> c != 0.0 }) } } } }
        return Feed(emptyList(), out) }

    /** Un arrêt d'une course, tel que sa fiche le prévoit. */
    class Planned(val id: String, val pt: Pt, val arr: Long?, val dep: Long?)
    /**
     * Ce que devient une course, d'après l'endroit où l'on voit son véhicule : entre deux arrêts, l'heure prévue se partage
     * comme le chemin. Ses arrêts passés disparaissent. Une avance ne se garde que tout près : plus loin, il attendra son heure.
     */
    fun follow(c: Car, l: List<Planned>, line: String = ""): Trip? {
        // Son arrêt porte parfois un autre numéro : son rang le retrouve, s'il est bien dans le coin. Ni l'un ni l'autre, comme chez Fertagus ? C'est le bout du tronçon où il se trouve.
        var i = l.indices.filter { l[it].id == c.stop }.minByOrNull { abs(it - c.rank) } ?: c.rank.takeIf { (it > 0 || c.stop.isNotEmpty()) && it in l.indices && Geo.meters(l[it].pt, c.pt) < 1_500 } ?: l.indices.drop(1).takeIf { c.stop.isEmpty() }?.minByOrNull { away(c, l, it) }?.takeIf { away(c, l, it) < Geo.meters(l[it - 1].pt, l[it].pt) * 0.25 + 400 } ?: return null; var held = c.held && c.stop.isNotEmpty()
        // On le dit déjà en route vers l'arrêt suivant, mais il attend encore son heure au départ.
        if (i > 0 && !held && c.at < (l[i - 1].dep ?: 0) && Geo.meters(l[i - 1].pt, c.pt) < if (i == 1) 160 else 40) { i--; held = true }
        val b = l[i]; var late = if (i == 0) maxOf(0, c.at - (b.dep ?: return null)) else if (held) c.at - (b.arr ?: b.dep ?: return null) else { val a = l[i - 1]; val x = a.dep ?: a.arr ?: return null; val y = b.arr ?: b.dep ?: return null; val d = Geo.meters(a.pt, c.pt); val e = Geo.meters(c.pt, b.pt); c.at - x - ((y - x) * if (d + e < 1) 0.0 else d / (d + e)).toLong() }
        if (late !in -1_800_000L..7_200_000L) return null
        // Aucun bus n'a dix minutes d'avance : celui-ci attend l'heure de sa course, tout près de son départ.
        if (late < -180_000) { i = l.indexOfFirst { (it.dep ?: it.arr ?: 0) >= c.at }; if (i < 0) return null; late = 0 }
        val stops = (i..l.lastIndex).map { k -> val p = l[k]; val t = p.dep ?: p.arr ?: return null; val x = if (late >= -EARLY || t + late - c.at < 300_000) late else 0; Stop(p.id, p.arr?.plus(x), p.dep?.plus(x), x) }; return Trip(c.id, line, c.day, false, null) { stops } }

    /** De combien de mètres un véhicule s'écarte de la ligne droite entre deux arrêts. */
    private fun away(c: Car, l: List<Planned>, i: Int): Double { val a = l[i - 1].pt; val b = l[i].pt; return Geo.meters(a, c.pt) + Geo.meters(c.pt, b) - Geo.meters(a, b) }

    /**
     * Ce qu'une course annonce, posé sur sa fiche. De là viennent le retard, quand seule l'heure est donnée, et l'arrêt, quand
     * seul son rang l'est ; le dernier retard connu vaut pour la suite. Rien si l'on n'y reconnaît pas la même course.
     * @param base le rang du premier arrêt chez ce réseau.
     */
    fun fill(t: Trip, l: List<Planned>, base: Int? = null): Trip? { val out = ArrayList<Stop>(); var from = 0
        for (s in t.stops) { val i = (from until l.size).firstOrNull { same(s.id, l[it].id) } ?: base?.takeIf { s.rank >= it }?.let { s.rank - it }?.also { if (it >= l.size) return null }?.takeIf { it >= from } ?: continue; val p = l[i]; from = i
            val late = s.late ?: (if (s.dep != null) p.dep ?: p.arr else p.arr ?: p.dep)?.let { q -> s.time?.minus(q) }; if (late != null && late !in -2_700_000..7_200_000) return null
            out += Stop(p.id, s.arr, s.dep, late, if (s.how == 0 && (late == null || s.late == null && late == 0L)) 2 else s.how, s.rank) }
        return if (out.isEmpty()) null else Trip(t.id, t.line, t.day, t.off, t.late) { out } }

    // --- SIRI, en XML

    fun siri(b: ByteArray, plain: Boolean = false): Feed { val out = ArrayList<Trip>()
        val h = object : DefaultHandler() {
            val text = StringBuilder(); var id = ""; var line = ""; var off = false; var known = true; var stops = ArrayList<Stop>(); var call: HashMap<String, String>? = null
            override fun resolveEntity(a: String?, b: String?) = InputSource(java.io.StringReader(""))
            override fun characters(c: CharArray, s: Int, n: Int) { text.append(c, s, n) }
            override fun startElement(u: String?, l: String?, q: String, a: org.xml.sax.Attributes?) { text.setLength(0); when (q.substringAfterLast(':')) { "EstimatedVehicleJourney" -> { id = ""; line = ""; off = false; known = true; stops = ArrayList() }; "EstimatedCall", "RecordedCall" -> call = HashMap() } }
            override fun endElement(u: String?, l: String?, q: String) { val n = q.substringAfterLast(':'); val t = text.toString().trim(); text.setLength(0); val c = call
                when {
                    n == "EstimatedCall" || n == "RecordedCall" -> { call = null; if (c != null) read(c)?.let { stops += it } }
                    c != null -> if (t.isNotEmpty()) c[n] = t
                    n == "LineRef" -> line = bare(t); n == "DatedVehicleJourneyRef" -> if (t.isNotEmpty()) id = core(t); n == "Cancellation" -> off = t == "true"; n == "Monitored" -> known = t != "false"
                    n == "EstimatedVehicleJourney" -> if (known) { val s = stops; out += Trip(id, line, null, off, null) { s } }
                } }
            fun read(c: Map<String, String>): Stop? { val a = Times.iso(c["ExpectedArrivalTime"]); val d = Times.iso(c["ExpectedDepartureTime"]); val pa = Times.iso(c["AimedArrivalTime"]); val pd = Times.iso(c["AimedDepartureTime"])
                val how = when { c["Cancellation"] == "true" || "cancelled" in listOf(c["DepartureStatus"], c["ArrivalStatus"]) -> 1; a == null && d == null -> 2; else -> 0 }
                return Stop((c["StopPointRef"] ?: return null).let { if (plain) nu(it) else it }, a, d, if (d != null && pd != null) d - pd else if (a != null && pa != null) a - pa else null, how) }
        }
        javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(b.inputStream(), h); return Feed(out) }

    private fun ask(now: Long): String { val t = Times.toIso(now); val head = "<siri:RequestTimestamp>$t</siri:RequestTimestamp>"; val tail = "<siri:MessageIdentifier>IDFMium::${now / 1000}</siri:MessageIdentifier>"
        return "<S:Envelope xmlns:S=\"http://schemas.xmlsoap.org/soap/envelope/\"><S:Body><sw:GetEstimatedTimetable xmlns:sw=\"http://wsdl.siri.org.uk\" xmlns:siri=\"http://www.siri.org.uk/siri\"><ServiceRequestInfo>$head<siri:RequestorRef>open-data</siri:RequestorRef>$tail</ServiceRequestInfo><Request version=\"2.0:FR-IDF-2.4\">$head$tail</Request><RequestExtension/></sw:GetEstimatedTimetable></S:Body></S:Envelope>" }

    // --- Un arrêt à la fois, comme à Grenoble

    fun board(r: JsonElement): Feed = Feed((r as? JsonArray).orEmpty().flatMap { it.all("times") }.mapNotNull { e ->
        val day = e.str("serviceDay")?.toLongOrNull() ?: return@mapNotNull null; val off = e.str("realtimeState") == "CANCELED"; if (!e.yes("realtime") && !off) return@mapNotNull null
        fun t(k: String) = e.str(k)?.toLongOrNull()?.let { (day + it) * 1000 }
        val s = Stop(e.str("stopId").orEmpty().substringAfter(':'), t("realtimeArrival"), t("realtimeDeparture"), (e.num("departureDelay") ?: e.num("arrivalDelay"))?.times(1000)?.toLong())
        Trip(core(e.str("tripId").orEmpty().substringAfter(':')), "", null, off, null) { listOf(s) } })

    fun marseille(r: JsonElement): Feed { val stop = r.str("stop_id").orEmpty(); return Feed(r.all("departures").mapNotNull { e -> val t = Times.iso(e.str("ExpectedDepartureTime")) ?: return@mapNotNull null; val p = Times.iso(e.str("AimedDepartureTime")) ?: return@mapNotNull null
        Trip(e.str("id").orEmpty(), e.str("route_id").orEmpty(), null, false, null) { listOf(Stop(stop, null, t, t - p)) } }) }

    /** À Bruxelles : pour chaque arrêt et chaque ligne, l'heure des deux prochains. */
    fun brussels(r: JsonElement): Feed = Feed(emptyList(), waits = r.all("results").mapNotNull { e -> val l = runCatching { parse(e.str("passingtimes") ?: "[]") as? JsonArray }.getOrNull().orEmpty().mapNotNull { x -> Wait(Times.iso(x.str("expectedArrivalTime")) ?: return@mapNotNull null, x["destination"].str("fr").orEmpty()) }.sortedBy { it.time }; if (l.isEmpty()) null else "${e.str("pointid")}|${e.str("lineid")}" to l }.toMap())
    /** Le métro de Rennes, en données ouvertes : l'heure de départ des deux prochaines rames de chaque quai. */
    fun rennes(r: JsonElement): Feed = Feed(emptyList(), waits = r.all("results").mapNotNull { e -> Times.iso(e.str("depart"))?.let { "${e.str("idarret")}|${e.str("nomcourtligne")}" to Wait(it, e.str("destination").orEmpty()) } }.groupBy({ it.first }, { it.second }))
    /**
     * Quel véhicule attendu est lequel de la fiche ? Le premier annoncé est le plus proche de son heure, le suivant vient après
     * lui. Rend pour chaque heure prévue, dans l'ordre : son heure réelle, zéro s'il ne viendra pas, rien si l'on n'en sait rien.
     */
    fun pair(plan: List<Long>, real: List<Long>, most: Int = 4): List<Long?> { val out = arrayOfNulls<Long>(plan.size); val e = real.sorted().take(most); val cost = HashMap<Int, Double>()
        // On essaie toutes les façons de les faire se suivre : le plus de véhicules reconnus, puis le moins d'écart. Une avance est plus rare qu'un retard.
        fun gap(k: Int, i: Int): Double? { val d = e[k] - plan[i]; return if (d !in -180_000L..1_500_000L) null else if (d < 0) -d * 1.5 else d.toDouble() }
        fun best(k: Int, from: Int): Double = if (k == e.size) 0.0 else cost.getOrPut(k * 1_000 + from) { minOf(LOST + best(k + 1, from), (from until plan.size).minOfOrNull { i -> gap(k, i)?.let { it + best(k + 1, i + 1) } ?: Double.MAX_VALUE } ?: Double.MAX_VALUE) }
        var from = 0; for (k in e.indices) { val i = (from until plan.size).firstOrNull { i -> gap(k, i)?.let { it + best(k + 1, i + 1) == best(k, from) } == true } ?: continue; out[i] = e[k]; from = i + 1 }
        val end = real.maxOrNull() ?: return out.toList(); for (i in plan.indices) if (out[i] == null && plan[i] < end) out[i] = 0; return out.toList() }

    // --- Le garder un instant, ne pas insister quand il ne répond pas

    private const val STALE = 300_000L; private const val EARLY = 60_000L; private const val QUIET = 60_000L; private const val LOST = 1e8
    /** Le portail belge accepte cent demandes par jour sans compte : on s'arrête avant, et les horaires prévus reprennent leur place. */
    private const val BELGIUM = 95; private var spent = 0L to 0
    private fun afford(url: String): Boolean = synchronized(slots) { if ("azure-api.net" !in url) return true; val d = System.currentTimeMillis() / 86_400_000; val n = if (spent.first == d) spent.second else 0; if (n >= BELGIUM) false else { spent = d to n + 1; true } }
    private class Slot { val gate = Mutex(); var asked = 0L; var good = 0L; var feed: Feed? = null; var rest = 22_000L }
    private val slots = ConcurrentHashMap<String, Slot>()

    /** @param stop le numéro d'un arrêt, pour un service qui répond arrêt par arrêt. */
    private suspend fun load(s: Source, stop: String): Feed? { if (slots.size > 300) slots.clear(); val url = s.url.replace("{}", stop); val slot = slots.getOrPut(url) { Slot() }
        return slot.gate.withLock { val now = System.currentTimeMillis()
            if (now - slot.asked > (if (slot.feed == null) QUIET else slot.rest) && afford(url)) { slot.asked = now
                // Un gros réseau pèse plusieurs centaines de kilo-octets : il est relu moins souvent, et moins encore en 4G.
                fun rest(b: ByteArray) = b.also { slot.rest = (if (it.size > 300_000 && Http.metered()) 3 else 1) * when { it.size > 2_200_000 -> 120_000L; it.size > 600_000 -> 60_000L; it.size > 300_000 || s.kind == Kind.ET || s.kind == Kind.ETP -> 34_000L; else -> 22_000L } }
                attempt { withContext(Dispatchers.Default) { when (s.kind) { Kind.RT, Kind.EST, Kind.PAIR -> gtfs(rest(Http.bytes(url)), now, s.kind == Kind.EST, s.kind == Kind.PAIR, s.cut); Kind.RTM -> marseille(parse(Http.get(url, timeout = 7_000))); Kind.ET, Kind.ETP -> siri(rest(Http.bytes(url, ask(now), mapOf("Content-Type" to "text/xml; charset=utf-8"))), s.kind == Kind.ETP); Kind.OTP -> board(parse(Http.get(url, mapOf("Origin" to Http.HOME), timeout = 7_000)))
                    Kind.VP -> cars(Http.bytes(url).also { slot.rest = 45_000 }, now); Kind.STIB -> brussels(parse(Http.get(url, timeout = 7_000))).also { slot.rest = 45_000 }; Kind.STAR -> rennes(parse(Http.get(url, timeout = 7_000))) } } }
                    .onSuccess { slot.feed = it; slot.good = now }.onFailure { if (now - slot.good > 90_000) slot.feed = null } }
            slot.feed } }

    /** Commence à lire le réseau d'ici, sans attendre d'en avoir besoin. */
    suspend fun warm(p: Pt) { table().filter { !it.kind.single && Geo.meters(it.pt, p) < 12_000 }.distinctBy { it.url }.take(2).forEach { load(it, "") } }

    // --- Le poser sur ce que dit Transitous

    /** @param stops les arrêts où l'on veut l'heure, avec celle qui est prévue. */
    private class Key(val from: Source, val tag: String, val trip: String, val line: String, val day: String, val stops: List<Pair<String, Long?>>, val full: String, val name: String, val whole: List<Planned>?, /** Son terminus. */ val end: String, /** Son sens. */ val way: String?, /** L'arrêt où on le cherche. */ val spot: JsonElement?) {
        /** Son numéro, tel qu'il se compare à ceux du réseau. */ val id = core(trip, from.cut)
        val road get() = "${from.feed}|$line|$end"
        /** Le véhicule déjà reconnu sans doute possible fait toujours cette course, même s'il a quitté l'arrêt où on l'a vu. */
        fun known(feeds: Map<Pair<Source, String>, Feed>): Trip? = found[full]?.let { feeds[from to ""]?.get(it) } }
    private val found = ConcurrentHashMap<String, String>()
    /** @param at les arrêts où l'on veut l'heure ; le premier sert à reconnaître une course sans numéro commun. */
    private fun key(e: JsonElement, at: List<JsonElement?>, whole: Boolean = false): Key? { if (e.yes("realTime") || e.yes("cancelled") || e.yes("tripCancelled")) return null
        val route = e.str("routeId") ?: return null; val tag = route.substringBefore('_'); val t = e.str("tripId") ?: return null; if (!t.startsWith(tag + "_", 15)) return null
        val trip = t.substring(16 + tag.length); val feed = tag.removePrefix("fr-").replace(suffix, "")
        val from = source(feed, trip) ?: return null; fun id(x: String) = from.kind.stop(x.removePrefix(tag + "_"))
        return Key(from, tag, trip, bare(route.substring(tag.length + 1)), t.substring(0, 8), at.mapNotNull { c -> c.str("stopId")?.let { id(it) to planned(c) } }, t, e.str("routeShortName") ?: bare(route.substring(tag.length + 1)), if (whole) calls(e, tag) else null,
            id((e["tripTo"].str("stopId") ?: if (whole) e["to"].str("stopId") else null).orEmpty()), e.str("directionId"), at.firstOrNull { it.str("stopId") != null }) }
    private fun calls(e: JsonElement, tag: String) = (listOf(e["from"]) + e.all("intermediateStops") + e["to"]).map { c -> Planned(c.str("stopId").orEmpty().removePrefix(tag + "_"), Pt(c.num("lat") ?: 0.0, c.num("lon") ?: 0.0), Times.iso(c.str("scheduledArrival")), Times.iso(c.str("scheduledDeparture"))) }
    /** La fiche d'une course, qui ne change pas de la journée. Le même bus en enchaîne parfois deux : on prend la bonne. */
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default); private val asking = ConcurrentHashMap<String, Job>()
    private val books = ConcurrentHashMap<String, List<Planned>>(); private val three = kotlinx.coroutines.sync.Semaphore(3)
    private suspend fun book(k: Key): List<Planned>? = k.whole ?: books[k.full] ?: attempt { three.withPermit { parse(Http.get("${Open.API}/trip?" + Http.q("tripId" to k.full, "joinInterlinedLegs" to false), ttl = 3_600_000, timeout = 6_000)) }.all("legs").let { l -> l.firstOrNull { it.str("tripId") == k.full } ?: l.first { it.str("mode") != "WALK" } }.let { calls(it, k.tag) } }.getOrNull()?.also { if (books.size > 400) books.clear(); books[k.full] = it }
    private val suffix = Regex("--\\d+$")
    private fun planned(p: JsonElement?) = Times.iso(p.str("scheduledDeparture")) ?: Times.iso(p.str("scheduledArrival"))

    /** Les courses de ces réseaux, retrouvées chez eux. Six secondes au plus : l'horaire prévu n'attend pas davantage. */
    private suspend fun find(l: List<Key?>, alone: Boolean = false, until: Long = Long.MAX_VALUE): List<List<Trip>?> { val want = l.filterNotNull(); if (want.isEmpty()) return l.map { null }
        val feeds = HashMap<Pair<Source, String>, Feed>()
        withTimeoutOrNull(6_500) { coroutineScope { want.groupBy { it.from }.flatMap { (s, k) -> if (s.kind.waits) listOf(s to k.flatMap { it.stops.take(1) }.map { "%22${it.first}%22" }.distinct().sorted().take(40).joinToString(",")) else if (s.kind.single) k.flatMap { it.stops }.map { it.first }.distinct().take(10).map { s to it } else listOf(s to "") }.map { (s, stop) -> async { load(s, stop)?.let { synchronized(feeds) { feeds[s to stop] = it } } } }.awaitAll() } }
        val seen = track(want, feeds); val crowd = if (alone) company(want.filter { k -> k.from.kind.paired && k.known(feeds) == null && feeds[k.from to ""]?.trips?.isNotEmpty() == true }) else emptyMap()
        val some = if (alone) want.filter { !it.from.kind.paired || it in crowd || it.known(feeds) != null } + crowd.values.flatten().distinctBy { it.full } else want; ends(some, feeds); val due = await(want, feeds) + pairs(some, feeds, until)
        // Certains services numérotent leurs courses autrement, parfois pour une partie de leurs lignes : la minute prévue les reconnaît alors.
        val same = want.filter { k -> !k.from.kind.single && feeds[k.from to ""]?.get(k.id) != null }.mapTo(HashSet()) { it.from to it.line }
        return l.map { k -> if (k == null) null else if (k.from.kind == Kind.VP || k in seen) seen[k]?.let(::listOf) else if (k.from.kind.waits || k.from.kind.paired) due[k]?.let(::listOf) else k.stops.mapNotNull { (stop, plan) -> val f = feeds[k.from to if (k.from.kind.single) stop else ""] ?: return@mapNotNull null
            f[k.id]?.takeIf { it.day == null || it.day == k.day } ?: if (plan == null || (k.from to k.line) in same) null else f.at(k.line, stop, plan) }.distinct().ifEmpty { null } } }

    /** Les courses qui ne se lisent qu'avec leur fiche : dont on voit seulement rouler le véhicule, ou qui taisent le retard ou le numéro de leurs arrêts. Seize nouvelles au plus : chaque fiche se demande une fois dans la journée. */
    private suspend fun track(l: List<Key>, feeds: Map<Pair<Source, String>, Feed>): Map<Key, Trip> { val out = ConcurrentHashMap<Key, Trip>()
            val all = l.filter { !it.from.kind.single && !it.from.kind.paired }.mapNotNull { k -> val f = feeds[k.from to ""] ?: return@mapNotNull null
                if (k.from.kind == Kind.VP) f.cars[k.id]?.takeIf { it.day == null || it.day == k.day }?.let { c -> k to { b: List<Planned> -> follow(c, b, k.line) } }
                else f[k.id]?.takeIf { (it.day == null || it.day == k.day) && vague(it, k) }?.let { t -> k to { b: List<Planned> -> fill(t, b, f.base) } } }
            // Ceux qui vont passer d'abord ; ceux dont l'heure est passée, peut-être en retard, ensuite.
            .sortedBy { val t = (it.first.stops.firstOrNull()?.second ?: 0) - System.currentTimeMillis(); if (t >= -60_000) t else -t * 2 }; if (all.isEmpty()) return out
        ask(all.map { it.first }, 16); for ((k, f) in all) (k.whole ?: books[k.full])?.let(f)?.let { out[k] = it }; return out }
    /** On n'attend pas plus d'une seconde et demie : les fiches qui tardent serviront au prochain passage. */
    private suspend fun ask(l: List<Key>, most: Int) { val new = l.filter { it.whole == null && !books.containsKey(it.full) }.distinctBy { it.full }.take(most).map { k -> asking.getOrPut(k.full) { work.launch { try { book(k) } finally { asking.remove(k.full) } } } }; if (new.isNotEmpty()) withTimeoutOrNull(1_500) { new.joinAll() } }
    /** Cette course annonce des heures, mais pas de quoi dire son retard à cet arrêt. Si elle n'a pas encore quitté son départ, prévu à cette minute même, il n'y a rien à en tirer. */
    private fun vague(t: Trip, k: Key): Boolean { val (stop, plan) = k.stops.firstOrNull() ?: return false; if (plan == null || t.off || t.late != null || t.stops.any { it.late != null || same(it.id, stop) }) return false
        val first = t.stops.firstOrNull { it.time != null }?.time ?: return false; return first <= plan + 120_000 && Times.hm(first) != k.full.substring(9, 14) }
    /** Certains réseaux n'annoncent que des départs : le terminus n'y est pas, et c'est l'arrêt d'avant qui dit où va le véhicule. */
    private val tails = ConcurrentHashMap<String, String>()
    private suspend fun ends(l: List<Key>, feeds: Map<Pair<Source, String>, Feed>) { val new = l.filter { it.from.kind.paired && it.end.isNotEmpty() && !tails.containsKey(it.road) && feeds[it.from to ""]?.ends?.contains(it.end) == false }.distinctBy { it.road }.take(8); if (new.isEmpty()) return
        ask(new, 8); for (k in new) (k.whole ?: books[k.full])?.let { b -> if (b.size > 2) tails[k.road] = nu(b[b.size - 2].id) } }
    /** Les véhicules attendus à un arrêt, rendus à leur course. */
    private fun await(l: List<Key>, feeds: Map<Pair<Source, String>, Feed>): Map<Key, Trip> { val out = HashMap<Key, Trip>()
        for ((s, all) in l.filter { it.from.kind.waits && it.stops.isNotEmpty() && it.stops[0].second != null }.groupBy { it.from }) { val f = feeds.entries.firstOrNull { it.key.first == s }?.value ?: continue
            for ((k, g) in all.groupBy { it.stops[0].first + "|" + it.name }) { val w = f.waits[k] ?: f.waits[k.replace(letter, "|")] ?: continue; val plans = g.map { it.stops[0].second!! }.distinct().sorted(); val real = pair(plans, w.map { it.time })
                for (x in g) { val p = x.stops[0].second!!; val t = real[plans.indexOf(p)] ?: continue; val stop = x.stops[0].first
                    // Zéro : aucun véhicule ne correspond, il est déjà passé ou ne viendra pas.
                    out[x] = Trip(x.trip, x.line, null, false, null) { listOf(if (t == 0L) Stop("", p + 7_200_000, p + 7_200_000, 0) else Stop(stop, t, t, t - p)) } } } }
        return out }
    /**
     * Les autres départs prévus de l'arrêt où l'on cherche un véhicule sans numéro : sans eux, le suivant passerait pour
     * celui-ci, très en retard. Leur liste ne change pas de la journée. Sans elle, on ne reconnaît personne.
     */
    private suspend fun company(l: List<Key>): Map<Key, List<Key>> { val want = l.filter { it.spot != null && it.stops.firstOrNull()?.second != null }; if (want.isEmpty()) return emptyMap()
        return coroutineScope { want.groupBy { it.spot.str("stopId")!! to Math.floorDiv(it.stops[0].second!!, 1_200_000L) }.entries.take(8).map { (at, g) -> async {
            val p = g[0].spot; val r = attempt { three.withPermit { parse(Http.get("${Open.API}/stoptimes?" + Http.q("stopId" to at.first, "center" to "${p.str("lat")},${p.str("lon")}", "radius" to 1, "exactRadius" to true, "n" to 1, "window" to 4_800, "time" to Times.toIso(at.second * 1_200_000 - 1_800_000), "withAlerts" to false), ttl = 900_000, timeout = 5_000)) } }.getOrNull().all("stopTimes")
            val all = r.filter { it["place"].str("stopId") == at.first && g[0].tag !in busy(r) }.mapNotNull { key(it, listOf(it["place"])) }; if (all.isEmpty()) emptyList() else g.map { it to all } } }.awaitAll().flatten().toMap() } }
    /** Un véhicule sans numéro connu est celui qui part de cet arrêt vers ce terminus, à l'heure la plus proche. Un terminus changé pour des travaux ? Sa ligne suffit, si elle ne va que dans un sens ici. */
    private fun pairs(l: List<Key>, feeds: Map<Pair<Source, String>, Feed>, until: Long): Map<Key, Trip> { val out = HashMap<Key, Trip>(); if (found.size > 3_000) found.clear()
        for ((s, all) in l.filter { it.from.kind.paired && it.stops.isNotEmpty() && it.stops[0].second != null }.groupBy { it.from }) { val f = feeds[s to ""] ?: continue; val taken = HashSet<String>(); fun own(l: List<Key>) = l.filter { k -> k.known(feeds)?.let { out[k] = it; taken += it.id } == null }
            // Un véhicule reconnu à un arrêt l'est aussi aux suivants, et n'y passe plus pour un autre.
            for ((stop, g) in own(all).groupBy { it.stops[0].first }) { val here = own(g); val passes = f.passing[stop] ?: continue; val by = LinkedHashMap<List<Key>, MutableList<Pair<Trip, Long>>>()
                for (x in passes) { if (x.second < System.currentTimeMillis() - 900_000 || until < Long.MAX_VALUE && x.second > until + 180_000 || x.first.id in taken) continue; val end = x.first.stops.last().id; val a = here.filter { it.end == end || tails[it.road] == end }; val mine = (if (a.distinctBy { it.line }.size > 1) a.filter { alike(it.line, x.first.line) || alike(it.name, x.first.line) }.ifEmpty { a } else a).ifEmpty { here.filter { alike(it.line, x.first.line) || alike(it.name, x.first.line) }.takeIf { b -> b.distinctBy { it.way }.size == 1 && b[0].way != null }.orEmpty() }
                    if (mine.isNotEmpty()) by.getOrPut(mine) { ArrayList() } += x }
                for ((g, r) in by) { val plans = g.map { it.stops[0].second!! }.distinct().sorted(); val real = pair(plans, r.map { it.second }, 12)
                    for (k in g) { val p = k.stops[0].second!!; val t = real[plans.indexOf(p)] ?: continue; if (t == 0L) continue; val x = r.firstOrNull { it.second == t }?.first ?: continue
                        // Le retard se lit-il sans doute possible ? Non quand un autre départ prévu est presque aussi proche de cette heure, ou pourrait l'être juste après la fin du tableau.
                        val gap = abs(t - p) + 180_000; if (plans.none { q -> q != p && abs(t - q) < gap } && until - gap >= t) { found[k.full] = x.id; out[k] = x } else out[k] = Trip(x.id, x.line, x.day, x.off, x.late, false) { x.stops } } } } }
        return out }
    private val letter = Regex("[A-Z]\\|")

    private class Seen(val arr: Long?, val dep: Long?, val skip: Boolean, val gone: Boolean = false)
    /** L'heure annoncée à cet arrêt : la sienne, sinon le dernier retard connu avant lui. Rien si l'on n'en sait rien. */
    private fun seen(t: List<Trip>, stop: String, arr: Long?, dep: Long?): Seen? { val ref = dep ?: arr ?: return null; val all = t.flatMap { it.stops }
        val s = (all.filter { it.id == stop }.ifEmpty { all.filter { same(it.id, stop) } }).minByOrNull { abs((it.plan ?: it.time ?: ref) - ref) }
        if (s != null) { if (s.how == 1) return Seen(null, null, true)
            if (s.how == 2) { if (t.none { it.some }) return null
                // Son dernier retard connu tient pour la suite. Pas encore parti, il n'en a pas ; et une avance fond avant l'arrêt.
                val known = all.filter { it.how == 0 && it.late != null && it.time != null }; val now = System.currentTimeMillis(); if (known.all { it.late == 0L && it.time!! > now + 60_000 }) return null
                val l = known.filter { it.plan!! <= ref }.maxByOrNull { it.plan!! }?.late?.coerceAtLeast(-EARLY) ?: return null; return Seen(arr?.plus(l), dep?.plus(l), false) }
            val shift = s.late ?: ((s.time ?: return null) - if (s.dep != null) ref else arr ?: ref); if (abs(shift) > 10_800_000) return null
            // L'heure de la fiche, à la seconde près, sans un mot de retard : elle est recopiée, pas mesurée. Ce n'est pas du direct.
            if (s.late == null && shift == 0L) return null
            val a = s.arr ?: arr?.plus(shift); return Seen(a, (s.dep ?: dep?.plus(shift))?.let { maxOf(it, a ?: it) }, false) }
        val before = all.filter { it.how == 0 && it.late != null && (it.plan ?: Long.MAX_VALUE) <= ref }.maxByOrNull { it.plan!! }
        // Tous les arrêts annoncés sont plus loin : le véhicule est déjà passé ici.
        if (before == null && all.isNotEmpty() && t.none { it.some } && all.all { (it.plan ?: it.time ?: 0) > ref + 60_000 }) return Seen(null, null, false, true)
        // Certains ne donnent qu'un retard, le même pour toute la course, sans une seule heure.
        val late = before?.late ?: t.firstNotNullOfOrNull { it.late } ?: all.firstOrNull { it.how == 0 }?.late?.takeIf { x -> all.all { it.time == null && (it.late == x || it.how != 0) } } ?: return null; return if (abs(late) > 10_800_000) null else Seen(arr?.plus(late), dep?.plus(late), false) }

    private fun iso(t: Long) = JsonPrimitive(Times.toIso(t)); private val YES = JsonPrimitive(true)
    private fun stamp(p: JsonElement?, x: Seen): JsonObject = JsonObject((p as JsonObject) + listOfNotNull(x.arr?.let { "arrival" to iso(it) }, x.dep?.let { "departure" to iso(it) }, if (x.skip) "cancelled" to YES else null))

    /** Les passages d'un arrêt. Un véhicule déjà passé disparaît ; un arrêt sauté est barré. */
    suspend fun stops(l: List<JsonElement>): List<JsonElement> { val busy = busy(l); val keys = l.map { e -> key(e, listOf(e["place"]))?.takeIf { !it.from.kind.paired || it.tag !in busy } }; val found = find(keys, until = l.mapNotNull { planned(it["place"]) }.maxOrNull() ?: 0)
        return l.mapIndexedNotNull { i, e -> val k = keys[i] ?: return@mapIndexedNotNull e; val t = found[i] ?: return@mapIndexedNotNull e; val p = e["place"]
            if (t.any { it.off }) return@mapIndexedNotNull JsonObject((e as JsonObject) + mapOf("cancelled" to YES, "realTime" to YES))
            val x = seen(t, k.stops.firstOrNull()?.first.orEmpty(), Times.iso(p.str("scheduledArrival")), Times.iso(p.str("scheduledDeparture"))) ?: return@mapIndexedNotNull e
            if (x.gone) null else JsonObject((e as JsonObject) + mapOf("place" to stamp(p, x).let { y -> if (k.from.kind.waits || t.any { !it.sure }) JsonObject(y - PLAN) else y }, "realTime" to YES)) } }
    /** Les réseaux que Transitous suit déjà : leurs véhicules sont pris, et ceux qu'il ne suit pas n'en ont pas. Aucun ne se cherche plus à son terminus. */
    private fun busy(l: List<JsonElement>): Set<String> = l.groupBy { it.str("routeId").orEmpty().substringBefore('_') }.filterValues { g -> g.count { it.yes("realTime") } * 20 > g.size }.keys
    /** On sait quand le prochain arrive, pas toujours lequel c'est : son retard serait inventé. */
    private val PLAN = setOf("scheduledArrival", "scheduledDeparture", "scheduledStartTime", "scheduledEndTime")

    /** Les étapes d'un trajet, ou la course entière d'un véhicule. @param plan un trajet proposé, qu'il faut encore pouvoir prendre. @param here l'arrêt d'où l'on suit cette course : on sait déjà qu'elle y est annoncée. */
    suspend fun legs(l: List<JsonElement>, now: Long = System.currentTimeMillis(), plan: Boolean = false, here: Pt? = null): List<JsonElement> {
        val keys = l.map { e -> val mid = e.all("intermediateStops"); key(e, if (mid.size < 2) listOf(e["from"], e["to"]) else (listOf(e["from"]) + mid + e["to"]).let { c -> listOfNotNull(c.firstOrNull { (planned(it) ?: 0) > now + 60_000 }, here?.let { h -> c.minByOrNull { Geo.meters(Pt(it.num("lat") ?: 0.0, it.num("lon") ?: 0.0), h) } }, e["from"], c.firstOrNull { (planned(it) ?: 0) > now - 240_000 }, e["to"]).distinct() }, !plan) }; val found = find(keys, true)
        return l.mapIndexed { i, e -> val k = keys[i]; val t = found[i]; if (k == null || t == null) e else ride(e as JsonObject, k.tag, t, if (plan) now else null, k.from.kind).let { x -> if (t.all { it.sure } || !x.yes("realTime")) x else JsonObject((x - PLAN).mapValues { (n, v) -> if (n == "from" || n == "to") JsonObject((v as JsonObject) - PLAN) else if (n == "intermediateStops") JsonArray((v as JsonArray).map { JsonObject((it as JsonObject) - PLAN) }) else v }) } } }

    private fun ride(e: JsonObject, tag: String, t: List<Trip>, now: Long?, kind: Kind): JsonObject { fun id(c: JsonElement?) = kind.stop(c.str("stopId")?.removePrefix(tag + "_").orEmpty())
         if (t.any { it.off }) return JsonObject(e + mapOf("cancelled" to YES, "realTime" to YES))
        // Un réseau annonce les arrêts qui restent : ceux d'avant le premier sont passés, même si leur heure n'est pas venue. Sauf s'il répond un arrêt à la fois : on n'en a demandé que quelques-uns.
        val all = listOf(e["from"]) + e.all("intermediateStops") + e["to"]; val told = t.flatMap { it.stops }.filter { it.how == 0 }.mapTo(HashSet()) { it.id }; val first = if (kind.single || t.any { it.some }) -1 else all.indexOfFirst { id(it) in told }; val past = System.currentTimeMillis() - 30_000
        // Il est déjà passé à l'arrêt où il fallait le prendre : ce départ est du passé, il ne sera plus proposé.
        if (now != null) { val d = Times.iso(e["from"].str("scheduledDeparture")); if (d != null && (first > 0 || !kind.single && seen(t, id(e["from"]), null, d)?.gone == true)) minOf(d, now - 120_000).let { g -> return JsonObject(e + mapOf("startTime" to iso(g), "from" to JsonObject((e["from"] as JsonObject) + ("departure" to iso(g))), "realTime" to YES)) } }
        var shift: Long? = null; var last = 0L; var any = false; var skip = false
        fun fix(k: Int): JsonElement { val c = all[k]; val a = Times.iso(c.str("scheduledArrival")); val d = Times.iso(c.str("scheduledDeparture")); val x = seen(t, id(c), a, d).takeIf { it?.gone != true || !kind.single && k <= first }
            if (k < first || x?.gone == true) return stamp(c, Seen(a?.let { minOf(it, past) }, d?.let { minOf(it, past) }, false))
            // Entre deux arrêts annoncés, et jusqu'au terminus dont certains ne disent rien, le retard du dernier se garde.
            val y = x ?: shift?.let { s -> Seen(a?.plus(s), d?.plus(s), false) } ?: return c!!
            if (y.skip) { skip = true; return stamp(c, y) }; (y.dep ?: y.arr)?.let { n -> (d ?: a)?.let { shift = n - it } }; any = true
            val z = Seen(y.arr?.let { maxOf(it, last) }, y.dep?.let { maxOf(it, y.arr ?: it, last) }, false); last = z.dep ?: z.arr ?: last; return stamp(c, z) }
        val from = fix(0); val off = skip; val mid = (1 until all.lastIndex).map(::fix); skip = false; val to = fix(all.lastIndex); if (!any && !off && !skip) return e
        return JsonObject(e + mapOf("from" to from, "to" to to, "realTime" to YES) + listOfNotNull(if (mid.isEmpty()) null else "intermediateStops" to JsonArray(mid), from.str("departure")?.let { "startTime" to JsonPrimitive(it) }, to.str("arrival")?.let { "endTime" to JsonPrimitive(it) }, if (off || skip) "cancelled" to YES else null)) }

    /** Les trajets proposés : chaque véhicule de ces réseaux prend son heure annoncée. */
    suspend fun plans(l: List<JsonElement>): List<JsonElement> { val flat = l.flatMap { it.all("legs") }; val new = legs(flat, plan = true); var i = 0
        return l.map { e -> val n = e.all("legs").size; val mine = new.subList(i, i + n); val old = flat.subList(i, i + n); i += n; if (mine.indices.all { mine[it] === old[it] }) e else JsonObject((e as JsonObject) + mapOf("legs" to JsonArray(mine))) } }
}
