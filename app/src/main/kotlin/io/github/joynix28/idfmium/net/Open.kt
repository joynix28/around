// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Transitous : les horaires ouverts de toute la France et du monde, avec leur temps réel, sans clé. Il réunit
 * ce que publient les réseaux, en France sur transport.data.gouv.fr : bus, cars, trams, métros, trains, bacs.
 * Tenu par des bénévoles : on lui demande peu, et on le nomme.
 */
object Open {
    private const val HOST = "https://api.transitous.org/api"
    private const val API = "$HOST/v6"
    private const val IDF = "fr-reseau-urbain-et-interurbain-dile-de-france-mobilites_"
    /** Ce qui distingue ses numéros d'arrêt de ceux des autres services. */
    const val OWN = "MOTIS:"

    private val trips = Regex("^\\d{8}_\\d{2}:\\d{2}_.+")
    /** Un numéro de course de ce service. Lui en demander un autre n'aurait pas de sens. */
    fun isTrip(id: String?) = id != null && trips.matches(id)

    private fun JsonElement?.stopId() = (str("parentId") ?: str("stopId"))

    /** Ce que dit Transitous, et ce que disent les réseaux que le téléphone lit lui-même. L'un des deux suffit : une panne ne se voit que si les deux se taisent. */
    private suspend fun both(own: suspend () -> List<JsonElement>, ask: suspend () -> List<JsonElement>): List<JsonElement> = coroutineScope { val a = async { attempt { ask() } }; val b = attempt { own() }.getOrDefault(emptyList()); val l = a.await(); if (b.isEmpty()) l.getOrThrow() else l.getOrDefault(emptyList()) + b }

    fun mode(m: String?, idf: Boolean = false, name: String? = null): Mode = when (m) {
        "WALK" -> Mode.WALK; "BIKE", "RENTAL" -> Mode.BIKE; "SUBWAY", "METRO" -> Mode.METRO; "SUBURBAN" -> if (idf) Mode.RER else Mode.TRAIN
        "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "RAIL", "LONG_DISTANCE", "NIGHT_RAIL" -> if (idf && Book.isRer(name)) Mode.RER else Mode.TRAIN
        "HIGHSPEED_RAIL" -> Mode.TGV; "TRAM" -> Mode.TRAM; "BUS", "FLEX", "ODM" -> Mode.BUS; "COACH" -> Mode.COACH; "FUNICULAR" -> Mode.FUNI; "AERIAL_LIFT", "AREAL_LIFT", "CABLE_CAR" -> Mode.CABLE; "FERRY" -> Mode.BOAT; else -> Mode.OTHER
    }

    /** Le nom d'usage d'un réseau, d'après le numéro d'une de ses lignes. Le catalogue national le connaît mieux que ses fichiers. */
    @Volatile var named: (String) -> String? = { null }
    /** Les réseaux qu'une région publie aussi, moins bien qu'eux : flux de la région, début des numéros. Voir doubles.tsv. */
    @Volatile var doubles: () -> Map<String, List<String>> = { emptyMap() }
    /** Cette course est la copie d'une autre : l'afficher ferait passer deux fois le même tram, ou un tram qui n'existe plus. */
    private fun copy(e: JsonElement?): Boolean { val route = e.str("routeId") ?: return false; val tag = route.substringBefore('_'); val l = doubles()[tag.removePrefix("fr-").replace(many, "")] ?: return false; val r = route.substring(tag.length + 1); val t = e.str("tripId")?.takeIf { it.startsWith(tag + "_", 15) }?.substring(16 + tag.length)
        return l.any { r.startsWith(it) || t?.startsWith(it) == true } }
    private val many = Regex("--\\d+$")
    private val years = Regex(" ?\\(?20\\d\\d ?[-/] ?(?:20)?\\d\\d\\)?$")

    private fun line(e: JsonElement?): Line {
        val route = e.str("routeId"); val idf = route?.startsWith(IDF) == true; if (idf) Book[route]?.let { return it }
        var m = mode(e.str("mode"), idf, e.str("routeShortName")); val agency = route?.let(named) ?: e.str("agencyName").orEmpty().replace(years, "")
        // Les trains régionaux de la SNCF arrivent parfois marqués « tram ».
        if (m == Mode.TRAM && agency.contains("SNCF", true)) m = Mode.TRAIN
        val said = e.str("displayName").orEmpty(); val brand = said.trimEnd { it.isDigit() || it == ' ' }.takeIf { it.isNotEmpty() && said.length - it.length > 4 }; val short = e.str("routeShortName"); val french = agency.contains("SNCF", true) || agency.contains("TER", false) || agency == "CFF" && brand != null
        // Un autocar de remplacement garde le nom du train, sans son numéro.
        val name = when {
            m.heavy && !french -> Brand.train(short, said, e.str("tripShortName"), agency, m == Mode.TGV).name
            // Des cars de très loin n'ont pas de nom de ligne : celui de la compagnie en dit plus que « Car ».
            m == Mode.COACH && short.isNullOrEmpty() && said.isEmpty() -> agency
            m == Mode.METRO && short != null -> Brand.metro(short, agency)
            else -> short?.takeUnless { it == said && brand != null } ?: when { brand != null && m.road -> brand; m == Mode.TGV -> when { (brand ?: agency).contains("OUIGO", true) -> "OUIGO"; said.contains("Lyria") -> "Lyria"; else -> "TGV" }; (brand ?: agency).contains("Intercit", true) -> "Intercités"; m == Mode.TRAIN && (brand.equals("TER", true) || french) -> "TER"; else -> said.ifEmpty { m.label() } }
        }
        val paint = Tint.hex(e.str("routeColor")); val pen = Tint.hex(e.str("routeTextColor"))
        // Le blanc, le noir et les teintes si pâles qu'elles se perdent sur une carte blanche ne disent rien : l'encre publiée avec, si elle est franche, en dit plus.
        val color = Brand.color(name, agency) ?: paint?.takeIf { it != 0xFF000000.toInt() && Tint.light(it) < 0.82 } ?: pen?.takeIf { paint != null && it != 0xFF000000.toInt() && Tint.contrast(it, -1) >= 3.0 } ?: Tint.fallback(m)
        return Line(route ?: "?", Brand.fit(name.ifEmpty { m.label() }), m, color, pen?.takeIf { it != color && Tint.contrast(it, color) >= 2.6 } ?: Tint.inkOn(color), agency)
    }

    private fun code(s: String) = s.length == 4 && s.all { it.isUpperCase() || it.isDigit() } && s.any(Char::isLetter)
    /** Où il va, et son numéro ou sa mission quand on peut le lire sur le quai. */
    private fun way(e: JsonElement?, at: String?): Pair<String, String> {
        val head = e.str("headsign").orEmpty(); val last = e["tripTo"].str("name").orEmpty(); val heavy = mode(e.str("mode")).heavy; val letters = code(head) && heavy
        fun digits(s: String?) = s?.takeIf { x -> x.length in 3..7 && x.all(Char::isDigit) }
        val number = if (heavy) Brand.number(e.str("tripShortName"), e.str("displayName").orEmpty()).ifEmpty { digits(head).orEmpty() } else ""
        return Words.stop(if (head.isEmpty() || letters || digits(head) != null || at != null && Words.plain(head) == Words.plain(at)) last.ifEmpty { head } else head).let { (n, t) -> if (t.isEmpty() || t in n) n else "$n, $t" } to if (letters) head else number
    }

    private fun call(p: JsonElement?): Call { val id = p.stopId(); val idf = id?.startsWith(IDF) == true; val (n, t) = if (idf) p.str("name").orEmpty() to "" else Words.stop(p.str("name").orEmpty())
        return Call(n, p.num("lat") ?: 0.0, p.num("lon") ?: 0.0, id?.takeIf { idf }?.substringAfterLast(':'), p.str("stopId")?.let { if (it.startsWith(IDF)) it.substringAfterLast(':') else OWN + (id ?: it) }, Times.iso(p.str("arrival")), Times.iso(p.str("departure")), Times.iso(p.str("scheduledArrival")), Times.iso(p.str("scheduledDeparture")), p.str("track"), p.yes("cancelled"), t, Times.clock(p.str("tz"))) }

    private fun turn(s: String?) = when (s) { "LEFT", "HARD_LEFT" -> Turn.LEFT; "SLIGHTLY_LEFT" -> Turn.SLIGHT_LEFT; "RIGHT", "HARD_RIGHT" -> Turn.RIGHT; "SLIGHTLY_RIGHT" -> Turn.SLIGHT_RIGHT; "STAIRS" -> Turn.STAIRS; "ELEVATOR" -> Turn.LIFT; "UTURN_LEFT", "UTURN_RIGHT" -> Turn.UTURN; else -> Turn.STRAIGHT }

    private fun alert(a: JsonElement): Alert {
        val title = Words.fromHtml(a.str("headerText").orEmpty()); val body = Words.fromHtml(a.str("descriptionText").orEmpty()); val works = a.str("cause") in setOf("CONSTRUCTION", "MAINTENANCE")
        val level = when { Prim.isLift(title) || a.str("effect") == "ACCESSIBILITY_ISSUE" -> Level.LIFT; Prim.isLighter(title) || a.str("effect") == "NO_EFFECT" -> Level.INFO; works -> Level.WORKS; a.str("effect") == "NO_SERVICE" || cut.containsMatchIn(title) -> if (part.containsMatchIn(title)) Level.DISTURBED else Level.BLOCKED; a.str("effect") in setOf("SIGNIFICANT_DELAYS", "REDUCED_SERVICE", "DETOUR", "MODIFIED_SERVICE", "STOP_MOVED") -> Level.DISTURBED; else -> Level.INFO }
        return Alert(title.hashCode().toString(), title, if (body == title) "" else body, level, a.all("impactPeriod").map { listOf(Times.iso(it.str("start")) ?: 0L, Times.iso(it.str("end"))?.takeIf { t -> t > 0 } ?: Long.MAX_VALUE) }, whole = level != Level.LIFT && !part.containsMatchIn(title), stops = if (level == Level.LIFT) listOfNotNull(title.substringAfterLast(" — ", "").trim().ifEmpty { null }) else emptyList())
    }
    private val cut = Regex("(?i)trafic (?:totalement )?interrompu|traffic suspended"); private val part = Regex("(?i)arr[eê]t(?:\\(s\\)|s)?\\b|station(?:s)? (?:ferm|non)|stop\\(s\\)")
    /** « Métro 14 : … » : de quelle ligne parle vraiment cette annonce, lue à un arrêt où il en passe dix. */
    private val about = Regex("(?i)^\\W*(?:m[ée]tro|rer|tram(?:way)?|bus|noctilien|ligne|transilien|train)\\s+([A-Z]{0,2}\\d{0,4}[a-z]?(?:\\s?bis)?)\\b")

    private val kinds = mapOf(Mode.METRO to "SUBWAY", Mode.RER to "SUBURBAN,REGIONAL_RAIL,RAIL,REGIONAL_FAST_RAIL", Mode.TRAIN to "SUBURBAN,REGIONAL_RAIL,RAIL,REGIONAL_FAST_RAIL,LONG_DISTANCE", Mode.TGV to "HIGHSPEED_RAIL", Mode.TRAM to "TRAM", Mode.BUS to "BUS", Mode.NIGHT to "BUS", Mode.COACH to "COACH", Mode.CABLE to "AERIAL_LIFT", Mode.FUNI to "FUNICULAR", Mode.BOAT to "FERRY")
    /** Les annonces des réseaux sur les lignes qui passent ici, lues à dix heures du matin, quand tout roule. Vide pour une ligne : elle passe, et rien n'est annoncé. */
    suspend fun news(p: Pt, meters: Int, modes: Set<Mode> = emptySet()): Map<Line, List<Alert>> {
        val ten = Times.day(System.currentTimeMillis()).atTime(10, 0).atZone(PARIS).toInstant().toEpochMilli(); val want = modes.mapNotNull { kinds[it] }.flatMap { it.split(',') }.distinct().joinToString(",")
        val out = LinkedHashMap<String, Pair<Line, LinkedHashMap<String, Alert>>>()
        for (e in parse(Http.get("$API/stoptimes?" + Http.q("center" to "%.4f,%.4f".format(java.util.Locale.ROOT, p.lat, p.lon), "radius" to meters, "exactRadius" to true, "n" to 60, "window" to 1_500, "mode" to want, "time" to Times.toIso(ten), "withAlerts" to true, "language" to Lang.code), timeout = 20_000)).all("stopTimes")) {
            val l = line(e); val box = out.getOrPut(l.id) { l to LinkedHashMap() }.second
            for (x in e["place"].all("alerts")) { val a = alert(x); val who = about.find(a.title)?.groupValues?.get(1)?.lowercase().orEmpty(); if (who.isEmpty() || who == l.name.lowercase() || "t$who" == l.name.lowercase()) box.putIfAbsent(a.title, a.copy(lines = listOf(l.id))) }
        }
        // Le réseau roule sur d'autres horaires que ceux qu'il publie : on le dit, sur chacune de ses lignes.
        for (e in Local.strange(p, meters)) { val l = line(e); out.getOrPut(l.id) { l to LinkedHashMap() }.second.let { it["jour"] = Alert("carnet-jour", tr("Horaires du jour non publiés", "Today's timetable is not published"), tr("Ce réseau roule aujourd'hui sur d'autres horaires que ceux qu'il a publiés. Les passages en direct sont sûrs : ils viennent de la position de chaque bus. Les autres peuvent être faux.", "This network is running a different timetable from the one it published. Live times are safe: they come from the position of each bus. The others may be wrong."), Level.INFO, lines = listOf(l.id)) } }
        return out.values.associate { (l, m) -> l to m.values.sortedWith(compareBy({ it.level.ordinal }, { !it.whole })) }
    }

    /** Le prochain jour de semaine, au moment où tout roule. */
    fun busy(hour: Int, clock: String? = null): Long { var d = Times.day(System.currentTimeMillis(), clock); while (d.dayOfWeek.value > 5) d = d.plusDays(1); return d.atTime(hour, 0).atZone(Times.zone(clock)).toInstant().toEpochMilli() }

    /** Les parcours d'une ligne : une course vers chaque destination, prise à un arrêt où elle passe. @param meters autour de ces points. */
    suspend fun ways(l: Line, at: List<Pt>, meters: Int = 220, clock: String? = null): List<Prim.Run> { val seen = LinkedHashMap<String, Departure>()
        // Une ligne rare ne passe pas à dix heures : on regarde alors le matin, puis la fin de l'après-midi.
        for (hour in listOf(10, 7, 16)) { for (p in at) departures(Place("", "", p.lat, p.lon, Kind.STOP), meters, busy(hour, clock), setOf(l.mode)).filter { it.line.id == l.id && it.trip != null }.forEach { seen.putIfAbsent(Words.plain(it.toward), it) }; if (seen.isNotEmpty()) break }
        // Trois demandes à la fois : au-delà, ce service gratuit en laisse tomber, et une branche manquerait.
        val gate = kotlinx.coroutines.sync.Semaphore(3); return coroutineScope { seen.values.take(12).map { d -> async { gate.acquire(); val x = try { attempt { run(d.trip!!, null) }.getOrNull() ?: run { kotlinx.coroutines.delay(500); attempt { run(d.trip!!, null) }.getOrNull() } } finally { gate.release() }; x?.let { r -> Prim.Run(r.id, r.line, d.toward, r.mission, r.number, r.long, r.calls, r.next, r.cancelled, r.path, r.live) } } }.awaitAll().filterNotNull() }.filter { it.calls.size > 1 }.sortedByDescending { it.calls.size } }

    // --- Trajets

    private fun leg(e: JsonElement, from: Place?, to: Place?): Leg {
        val l = if (e.str("routeId") != null || e.str("tripId") != null) line(e) else null
        fun named(c: Call, p: Place?) = if (c.name.uppercase() == "START" || c.name.uppercase() == "END") c.copy(name = p?.name ?: tr("Point choisi", "Chosen point")) else c
        val a = named(call(e["from"]), from); val b = named(call(e["to"]), to); val start = Times.iso(e.str("startTime")) ?: 0; val end = Times.iso(e.str("endTime")) ?: start
        val g = e["legGeometry"]; val path = Geo.decode(g.str("points").orEmpty(), g.int("precision") ?: 6); val (toward, mission) = if (l == null) "" to "" else way(e, a.name)
        var at = 0; val steps = ArrayList<Step>()
        for (s in e.all("steps")) { val m = s.num("distance")?.toInt() ?: 0; val t = turn(s.str("relativeDirection")); val n = s.str("streetName").orEmpty(); val last = steps.lastOrNull(); if (last != null && t == Turn.STRAIGHT && (n.isEmpty() || n == last.street)) steps[steps.lastIndex] = last.copy(meters = last.meters + m) else steps += Step(t, n, m, at); at += m }
        val now = System.currentTimeMillis()
        return Leg(l?.mode ?: mode(e.str("mode")), a, b, start, end, Times.iso(e.str("scheduledStartTime")) ?: start, Times.iso(e.str("scheduledEndTime")) ?: end, l, toward, mission, e.str("tripId"), e.yes("realTime"), e.yes("cancelled"),
            if (l == null) emptyList() else listOf(a) + e.all("intermediateStops").map(::call) + b, path.ifEmpty { listOf(a.pt, b.pt) }, book = (e.str("mode") == "ODM" || e.str("mode") == "FLEX").let { call -> if (call || e.str("reservation") == "COMPULSORY") Book2(call, e.str("agencyUrl")?.takeIf { it.startsWith("http") }.orEmpty()) else null }, meters = e.num("distance")?.toInt() ?: Track(path).length.toInt(), steps = steps, alerts = e.all("alerts").map(::alert).filter { it.active(start) || it.active(now) }.distinctBy { it.title })
    }

    fun journey(e: JsonElement, from: Place?, to: Place?): Journey? = e.all("legs").map { leg(it, from, to) }.let { l -> l.filterNot { !it.ride && it.end - it.start < 60_000 && it.meters < 40 && l.size > 1 } }.takeIf { it.isNotEmpty() }?.let { Journey(it, Source.OPEN, System.currentTimeMillis(), ref = e.str("id")) }

    private fun point(p: Place) = p.open?.takeUnless(Local::mine) ?: "${p.lat},${p.lon}"

    suspend fun plan(from: Place, to: Place, w: Wishes): List<Journey> {
        val all = linkedMapOf("TRAM" to Mode.TRAM, "SUBWAY" to Mode.METRO, "FERRY" to Mode.BOAT, "BUS" to Mode.BUS, "COACH" to Mode.COACH, "HIGHSPEED_RAIL" to Mode.TGV, "LONG_DISTANCE" to Mode.TRAIN, "NIGHT_RAIL" to Mode.TRAIN, "REGIONAL_RAIL" to Mode.TRAIN, "SUBURBAN" to Mode.RER, "FUNICULAR" to Mode.FUNI, "AERIAL_LIFT" to Mode.CABLE)
        val modes = if (w.avoid.isEmpty()) null else all.filter { (_, m) -> m !in w.avoid }.keys.joinToString(",").ifEmpty { "SUBWAY" }; val walk = if (w.lessWalk) 480 else w.maxWalk.coerceIn(5, 45) * 60
        suspend fun ask(max: Int, direct: Int = 2_700) = parse(Http.get("$API/plan?" + Http.q("fromPlace" to point(from), "toPlace" to point(to), "time" to Times.toIso(w.at ?: System.currentTimeMillis()), "arriveBy" to w.arrive, "numItineraries" to if (Direct.near(from.pt)) 10 else 6, "transitModes" to modes, "maxPreTransitTime" to max, "maxPostTransitTime" to max, "maxDirectTime" to direct, "maxTransfers" to if (w.fewChanges) 1 else null,
            "pedestrianSpeed" to w.pace.ms.takeIf { w.pace != Pace.NORMAL }, "pedestrianProfile" to if (w.wheelchair) "WHEELCHAIR" else null, "language" to Lang.code), ttl = 25_000, timeout = 25_000))
        // Les réseaux lus par le téléphone cherchent en même temps, et répondent même sans connexion.
        val own = coroutineScope { val x = async { attempt { Local.plan(from.pt, to.pt, w.at ?: System.currentTimeMillis(), w.arrive, walk * w.pace.ms, w.pace.ms, if (w.fewChanges) 2 else 3, w.avoid.mapNotNull { kinds[it] }.flatMap { it.split(',') }.toSet()) }.getOrDefault(emptyList()) }; val y = async { attempt { ask(walk) } }; x.await() to y.await() }
        var r = own.second.getOrElse { if (own.first.isEmpty()) throw it else JsonObject(emptyMap()) }; val feet = r.all("direct")
        // Quand marcher suffit, le service ne cherche pas plus loin que deux heures : on lui redemande sans la marche,
        // sinon le premier bus du matin ne sortirait jamais. Et à la campagne, l'arrêt est parfois loin.
        if (r.all("itineraries").isEmpty() && own.first.isEmpty()) r = attempt { ask(if (feet.isEmpty()) maxOf(walk, 2_400) else walk, 0) }.getOrDefault(r)
        val every = r.all("itineraries") + own.first; val found = every.filter { i -> i.all("legs").none(::copy) }.ifEmpty { every }; val live = Direct.plans(found); val rides = twins(live.mapIndexedNotNull { i, e -> journey(e, from, to)?.let { if (e === found[i]) it else it.settled() } }); val best = rides.minOfOrNull { it.minutes } ?: Int.MAX_VALUE
        return rides + feet.mapNotNull { journey(it, from, to) }.filter { rides.isEmpty() || it.minutes <= best + 20 }.take(1)
    }

    /** Le même trajet, avec les heures de cet instant. */
    suspend fun renew(j: Journey): Journey? { val a = j.legs.first().from; val b = j.legs.last().to
        fun p(c: Call) = Place(c.name, c.town, c.lat, c.lon, Kind.ADDRESS)
        Local.again(j.ref, a.pt, b.pt, 1.15)?.let { return journey(it, p(a), p(b)) }
        val e = parse(Http.get("$API/refresh-itinerary?" + Http.q("itineraryId" to (j.ref ?: return null), "language" to Lang.code), ttl = 15_000, timeout = 12_000)); val n = Direct.plans(listOf(e)).first()
        return journey(n, p(a), p(b))?.let { if (n === e) it else it.settled() } }

    // --- Passages

    /** Le nom entier des quais d'Île-de-France, dont on ne garde ailleurs que le numéro. */
    private val quays = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun departure(e: JsonElement): Departure? { if (copy(e)) return null
        val c = e["place"]; val time = Times.iso(c.str("departure")) ?: return null; val off = e.yes("cancelled") || e.yes("tripCancelled") || c.yes("cancelled")
        if (e.str("pickupDropoffType") == "NOT_ALLOWED" && !off || c.str("pickupType") == "NOT_ALLOWED" && !off || e["tripTo"].stopId() == c.stopId() && c.stopId() != null) return null
        val (to, mission) = way(e, c.str("name")); c.str("stopId")?.takeIf { it.startsWith(IDF) }?.let { quays[it.substringAfterLast(':')] = it }; return Departure(line(e), to, time, Times.iso(c.str("scheduledDeparture")), e.yes("realTime"), off, c.str("track"), mission, quay = c.str("stopId")?.let { if (it.startsWith(IDF)) it.substringAfterLast(':') else it }, trip = e.str("tripId"), clock = Times.clock(c.str("tz")), way = e.str("directionId"))
    }

    private fun feed(l: Line) = l.id.substringBefore('_')
    private fun family(l: Line) = l.name.lowercase() + if (l.mode.road) "" else l.mode.name

    /**
     * La même ligne publiée deux fois, par son réseau et par la région qui les rassemble tous : chaque bus passerait
     * deux fois, une fois en direct et une fois non. Seule reste la source qui en sait le plus.
     */
    fun single(l: List<Departure>): List<Departure> { val drop = HashSet<Pair<String, String>>()
        for ((f, all) in l.filter { !it.line.mode.heavy }.groupBy { family(it.line) }) { val by = all.groupBy { feed(it.line) }; if (by.size < 2) continue
            val ranked = by.entries.sortedByDescending { (_, d) -> d.count { it.live } * 10 + d.size + if (named(d[0].line.id) != null) 6 else 0 }
            for (i in 1 until ranked.size) { val mine = ranked[i].value
                for (j in 0 until i) { val top = ranked[j]; if (top.key to f in drop) continue
                    val twin = mine.count { d -> val p = (d.plan ?: d.time) / 60_000; top.value.any { o -> kotlin.math.abs((o.plan ?: o.time) / 60_000 - p) <= 1 && (mine.size > 2 || o.line.network == d.line.network || Words.alike(o.toward, d.toward) > 0.45) } }
                    if (twin > 0 && twin >= mine.size * 0.6) { drop += ranked[i].key to f; break } } } }
        return if (drop.isEmpty()) l else l.filterNot { feed(it.line) to family(it.line) in drop } }

    /** Deux propositions faites des mêmes véhicules, publiés deux fois : la mieux renseignée suffit. */
    private fun twins(l: List<Journey>): List<Journey> = l.groupBy { j -> if (j.rides.isEmpty()) "${j.hashCode()}" else j.rides.joinToString("|") { "${family(it.line!!)}@${it.planStart / 60_000}>${it.planEnd / 60_000}" } }.values.map { g -> g.maxByOrNull { j -> j.rides.sumOf { (if (it.live) 10 else 0) + (if (named(it.line!!.id) != null) 1 else 0).toInt() } }!! }

    /** Le même train annoncé par deux pays n'en fait qu'un : celui dont on sait le plus, avec la voie que l'autre connaît. */
    fun once(l: List<Departure>): List<Departure> { val out = ArrayList<Departure>(l.size)
        for (d in l) { val i = if (!d.line.mode.heavy || d.mission.isEmpty()) -1 else out.indexOfFirst { o -> o.line.mode.heavy && o.mission == d.mission && kotlin.math.abs((o.plan ?: o.time) - (d.plan ?: d.time)) < 180_000 }
            if (i < 0) { out += d; continue }; val o = out[i]; fun worth(x: Departure) = (if (x.live) 4 else 0) + (if (x.platform != null) 2 else 0) + if (x.line.name.any(Char::isLetter)) 1 else 0
            val (a, b) = if (worth(d) > worth(o)) d to o else o to d; out[i] = a.copy(platform = a.platform ?: b.platform, cancelled = a.cancelled || b.cancelled && b.live) }
        return out }

    /** Ce qui part d'un arrêt. Avec son numéro, lui et ses quais ; sinon, ce qui passe autour. @param at un autre moment que maintenant. */
    suspend fun departures(p: Place, meters: Int = 250, at: Long? = null, modes: Set<Mode> = emptySet()): List<Departure> = coroutineScope {
        val back = if (at == null) back(p.pt) else null; if (back != null) launch { Direct.warm(p.pt) }
        val want = modes.mapNotNull { kinds[it] }.flatMap { it.split(',') }.toSet(); val many = if (back != null) 260 else 90
        val l = both({ Local.departures(p.pt, if (p.open != null) 110 else meters, at ?: back ?: System.currentTimeMillis(), many, stop = p.open, kinds = want) }) { parse(Http.get("$API/stoptimes?" + Http.q("mode" to want.joinToString(","), "stopId" to p.open?.takeUnless(Local::mine), "center" to "${p.lat},${p.lon}", "radius" to if (p.open != null) 110 else meters, "n" to many, "time" to (at ?: back)?.let(Times::toIso), "withAlerts" to false, "language" to Lang.code), ttl = 20_000, timeout = 20_000)).all("stopTimes") }
        now(l, back).distinctBy { listOf(it.line.name, it.toward, it.time / 60_000, it.mission) }.let(::single).let(::once) }

    /** Là où le temps réel se lit chez le réseau, un bus en retard est encore à venir après son heure : on regarde un peu avant. */
    private fun back(p: Pt): Long? = if (Direct.near(p)) (System.currentTimeMillis() - 900_000) / 60_000 * 60_000 else null
    private suspend fun now(l: List<JsonElement>, back: Long?): List<Departure> { val t = System.currentTimeMillis() - 45_000; return Direct.stops(l).mapNotNull(::departure).filter { back == null || it.time > t } }

    /** Un arrêt, sa distance, et ce qui en part. */
    class Near(val place: Place, val meters: Int, val departures: List<Departure>)

    /**
     * La fiche horaire d'un quai : tout ce qui en part dans la journée, de trois heures du matin à la fin de la nuit
     * suivante, à l'heure prévue. Ce quai seul : quelques kilo-octets, même pour le métro 1.
     */
    suspend fun sheet(quay: String, at: Pt, day: java.time.LocalDate, clock: String?): List<Departure> { val from = day.atTime(3, 0).atZone(Times.zone(clock)).toInstant().toEpochMilli()
        if (Local.mine(quay)) return Local.departures(at, 1, from, 5_000, 90_000, stop = quay, exact = true).mapNotNull(::departure)
        val id = if (quay.all(Char::isDigit)) quays[quay] ?: (IDF + "IDFM:" + quay) else quay
        return parse(Http.get("$API/stoptimes?" + Http.q("stopId" to id, "center" to "%.5f,%.5f".format(java.util.Locale.ROOT, at.lat, at.lon), "radius" to 1, "exactRadius" to true, "n" to 1, "window" to 90_000, "time" to Times.toIso(from), "withAlerts" to false, "language" to Lang.code), ttl = 1_800_000, timeout = 25_000)).all("stopTimes").mapNotNull(::departure).filter { (it.plan ?: it.time) in from..from + 90_000_000L }.distinctBy { listOf(it.line.id, it.toward, it.plan ?: it.time, it.mission) } }

    /** Tout ce qui part d'ici en une heure, d'un grand pôle comme d'un village. */
    suspend fun hour(p: Place, meters: Int, at: Long): List<Departure> = both({ Local.departures(p.pt, if (p.open != null) 110 else meters, at, 1_500, 5_400, stop = p.open) }) { parse(Http.get("$API/stoptimes?" + Http.q("stopId" to p.open?.takeUnless(Local::mine), "center" to "${p.lat},${p.lon}", "radius" to if (p.open != null) 110 else meters, "n" to 1, "window" to 5_400, "time" to Times.toIso(at), "withAlerts" to false, "language" to Lang.code), ttl = 600_000, timeout = 20_000)).all("stopTimes") }.mapNotNull(::departure)

    /** Toutes les lignes qui desservent un endroit, de tous les réseaux, qu'il en passe une maintenant ou non. */
    suspend fun lines(p: Pt, meters: Int): List<Line> = both({ Local.lines(p, meters) }) { parse(Http.get("$API/stop?" + Http.q("center" to "%.4f,%.4f".format(java.util.Locale.ROOT, p.lat, p.lon), "radius" to meters, "exactRadius" to true, "language" to Lang.code), ttl = 21_600_000, timeout = 15_000)).all("routes") }.filterNot(::copy).map { e -> line(e).let { l -> if (l.route.isEmpty()) l.copy(route = Words.title(e.str("routeLongName").orEmpty()).takeIf { it != l.name }.orEmpty()) else l } }
        .distinctBy { if (it.mode.heavy) listOf(it.name, it.mode) else listOf(it.name, it.network, it.mode) }

    /** Tout ce qui passe autour d'un point, arrêt par arrêt, en une seule demande. La nuit, ce sont les premiers du matin. */
    suspend fun around(p: Pt, meters: Int, limit: Int = 12): List<Near> = coroutineScope { val back = back(p); if (back != null) launch { Direct.warm(p) }
        val many = if (back != null) 240 else 160; val span = if (back != null) 3_300 else 2_400
        val all = both({ Local.departures(p, meters, back ?: System.currentTimeMillis(), many, span) }) { parse(Http.get("$API/stoptimes?" + Http.q("center" to "%.4f,%.4f".format(java.util.Locale.ROOT, p.lat, p.lon), "radius" to meters, "exactRadius" to true, "n" to many, "window" to span, "time" to back?.let(Times::toIso), "withAlerts" to false, "language" to Lang.code), ttl = 25_000, timeout = 20_000)).all("stopTimes") }
        val live = if (back == null) all else Direct.stops(all); val t = System.currentTimeMillis() - 45_000; val stops = merge(all.mapNotNull { raw(it["place"]) }); val by = live.groupBy { stops.of[it["place"].stopId()] }
        stops.places.map { s -> Near(s, Geo.meters(p, s.pt).toInt(), once(single(by[s].orEmpty().mapNotNull(::departure).filter { back == null || it.time > t }.distinctBy { listOf(it.line.name, it.toward, it.time / 60_000, it.mission) }))) }.filter { it.departures.isNotEmpty() }.sortedBy { it.meters }.take(limit)
    }

    private val clocks = listOf("arrival", "departure", "scheduledArrival", "scheduledDeparture")
    /** La même course, à l'heure où elle passe vraiment ici. */
    private fun moved(e: JsonElement, near: Pt, plan: Long): JsonElement { val calls = listOfNotNull(e["from"]) + e.all("intermediateStops") + listOfNotNull(e["to"])
        val gap = calls.filter { Geo.meters(Pt(it.num("lat") ?: 0.0, it.num("lon") ?: 0.0), near) < 260 }.mapNotNull { c -> Times.iso(c.str("scheduledDeparture") ?: c.str("scheduledArrival"))?.let { plan - it } }.minByOrNull { kotlin.math.abs(it) } ?: return e; if (kotlin.math.abs(gap) < 180_000) return e
        fun late(s: String?) = Times.iso(s)?.let { kotlinx.serialization.json.JsonPrimitive(Times.toIso(it + gap)) }
        fun call(c: JsonElement) = JsonObject((c as JsonObject) + clocks.mapNotNull { k -> late(c.str(k.removePrefix("scheduled").replaceFirstChar(Char::lowercaseChar).let { n -> "scheduled" + n.replaceFirstChar(Char::uppercaseChar) }))?.let { k to it } })
        return JsonObject((e as JsonObject) + mapOf("from" to call(e["from"] ?: return e), "to" to call(e["to"] ?: return e), "intermediateStops" to JsonArray(e.all("intermediateStops").map(::call)), "realTime" to kotlinx.serialization.json.JsonPrimitive(false)) + listOf("startTime", "endTime").mapNotNull { k -> late(e.str("scheduled" + k.replaceFirstChar(Char::uppercaseChar)) ?: e.str(k))?.let { k to it } }) }

    /** La course entière d'un véhicule : ses arrêts, leurs heures, son tracé. @param plan l'heure prévue du passage que l'on suit. Une ligne publiée « toutes les dix minutes » ne donne que sa première course : elle est alors décalée. */
    suspend fun run(id: String, near: Pt?, plan: Long? = null): Prim.Run? {
        if (!isTrip(id)) return null
        val said = if (Local.mine(id)) listOfNotNull(Local.trip(id)) else parse(Http.get("$API/trip?" + Http.q("tripId" to id, "joinInterlinedLegs" to false, "language" to Lang.code), ttl = 25_000, timeout = 15_000)).all("legs").filter { it.str("mode") != "WALK" }
        val legs = Direct.legs(if (near == null || plan == null) said else said.map { moved(it, near, plan) }, here = near).map { leg(it, null, null) }
        val l = legs.firstOrNull { x -> near != null && x.calls.any { Geo.meters(it.pt, near) < 260 } } ?: legs.firstOrNull() ?: return null; val now = System.currentTimeMillis()
        return Prim.Run(id, l.line ?: return null, l.toward.ifEmpty { l.to.name }, l.mission, l.mission, null, l.calls, l.calls.indexOfFirst { !it.skipped && maxOf(it.dep ?: 0, it.arr ?: 0) > now - 15_000 }, l.cancelled, l.path, l.live)
    }

    // --- Arrêts

    private class Raw(val id: String, val name: String, val town: String, val pt: Pt, val modes: Set<Mode>, val weight: Double)
    private fun raw(e: JsonElement?): Raw? { val id = e.stopId() ?: return null; val (n, t) = Words.stop(e.str("name").orEmpty()); if (n.isEmpty()) return null; return Raw(id, n, t, Pt(e.num("lat") ?: return null, e.num("lon") ?: return null), e.all("modes").mapNotNull { it.text() }.mapTo(LinkedHashSet()) { mode(it) }, e.num("importance") ?: 0.0) }

    private class Merged(val places: List<Place>, val of: Map<String, Place>)
    /** Les quais d'un même arrêt, et le même arrêt décrit par deux réseaux, n'en font qu'un. */
    private fun merge(l: List<Raw>): Merged {
        class Pile(val top: Raw) { val ids = LinkedHashSet<String>(); val modes = LinkedHashSet<Mode>(); var lat = 0.0; var lon = 0.0; var n = 0; fun add(r: Raw) { ids += r.id; modes += r.modes; lat += r.pt.lat; lon += r.pt.lon; n++ }; val pt get() = Pt(lat / n, lon / n) }
        val piles = ArrayList<Pile>(); val by = HashMap<String, Pile>(); val grid = HashMap<Long, MutableList<Pile>>()
        fun cell(p: Pt, dx: Int = 0, dy: Int = 0) = (Math.floor(p.lat / 0.002).toLong() + dy) * 1_000_003 + Math.floor(p.lon / 0.003).toLong() + dx
        for (r in l.sortedByDescending { it.weight }) {
            val near = by[r.id] ?: (-1..1).flatMap { x -> (-1..1).flatMap { y -> grid[cell(r.pt, x, y)].orEmpty() } }.filter { val d = Geo.meters(it.pt, r.pt); d < 45 || d < 170 && Words.alike(it.top.name, r.name) > 0.6 }.minByOrNull { Geo.meters(it.pt, r.pt) }
            val pile = near ?: Pile(r).also { piles += it; grid.getOrPut(cell(r.pt)) { ArrayList() } += it }; pile.add(r); by[r.id] = pile
        }
        val made = piles.associateWith { x -> Place(x.top.name, x.top.town, x.pt.lat, x.pt.lon, Kind.STOP, OWN + x.top.id, modes = x.modes.sortedBy { it.ordinal }, via = "Transitous") }
        return Merged(made.values.toList(), by.mapValues { made[it.value]!! })
    }

    /** Les arrêts d'un morceau de carte. */
    suspend fun stops(a: Pt, b: Pt): List<Place> = merge(both({ Local.stops(a, b) }) { (parse(Http.get("$API/map/stops?" + Http.q("min" to pair(minOf(a.lat, b.lat), minOf(a.lon, b.lon)), "max" to pair(maxOf(a.lat, b.lat), maxOf(a.lon, b.lon)), "language" to Lang.code), ttl = 600_000, timeout = 15_000)) as? JsonArray).orEmpty() }.mapNotNull(::raw)).places
    private fun pair(la: Double, lo: Double) = "%.4f,%.4f".format(java.util.Locale.ROOT, la, lo)


    /** L'adresse d'un point, dans n'importe quel pays. */
    suspend fun at(p: Pt): Place? = (parse(Http.get("$HOST/v1/reverse-geocode?" + Http.q("place" to "%.5f,%.5f".format(java.util.Locale.ROOT, p.lat, p.lon), "type" to "ADDRESS", "language" to Lang.code), ttl = 3_600_000, timeout = 8_000)) as? JsonArray).orEmpty().firstNotNullOfOrNull(::place)

    /** Des lieux et des arrêts, du monde entier. Les arrêts d'Île-de-France viennent du téléphone, plus vite et mieux. */
    suspend fun search(text: String, near: Pt?): List<Place> = both({ Local.named(text, near) }) { (parse(Http.get("$HOST/v1/geocode?" + Http.q("text" to text, "language" to Lang.code, "place" to near?.let { "${it.lat},${it.lon}" }, "placeBias" to near?.let { 2 }), ttl = 600_000, timeout = 9_000)) as? JsonArray).orEmpty() }.mapNotNull(::place)

    private fun place(e: JsonElement): Place? {
        val type = e.str("type"); val lat = e.num("lat") ?: return null; val lon = e.num("lon") ?: return null; val modes = e.all("modes").mapNotNull { it.text() }.map { mode(it) }.distinct()
        val code = e.str("country")?.uppercase() ?: "FR"; val land = code.takeIf { it != "FR" }; val areas = e.all("areas"); val zip = e.str("zip")?.takeIf { it.length in 4..8 && land != null || it.length == 5 }.orEmpty()
        // Bruxelles s'écrit en deux langues sur la carte : une seule suffit dans une liste.
        val town = (areas.firstOrNull { it.yes("default") } ?: areas.lastOrNull { (it.num("adminLevel") ?: 99.0) <= 8.0 }).str("name").orEmpty().substringBefore(" - ").substringBefore(" / ")
        fun full(s: String) = listOf(s, land?.let(Lands::name).orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
        val clock = Times.clock(e.str("tz"))
        if (type == "STOP") { val id = e.str("id")?.takeIf { modes.isNotEmpty() } ?: return null; val (n, t) = Words.stop(e.str("name") ?: return null); val idf = id.startsWith(IDF)
            return Place(n, full(town.ifEmpty { t }), lat, lon, Kind.STOP, if (idf) "IDFM:" + id.substringAfterLast(':') else OWN + id, modes = modes.sortedBy { it.ordinal }, via = "Transitous", clock = clock, land = land) }
        val name = if (type == "ADDRESS" && e.str("houseNumber") != null) "${e.str("houseNumber")} ${e.str("street") ?: e.str("name")}" else e.str("name") ?: return null
        return Place(name, full("$zip $town".trim()), lat, lon, if (type == "ADDRESS") Kind.ADDRESS else Kind.POI, via = "OpenStreetMap", clock = clock, land = land)
    }

    // --- Vélos en libre-service, dans toutes les villes qui publient les leurs

    suspend fun bikes(a: Pt, b: Pt): List<Places.Dock> {
        val r = parse(Http.get("$HOST/v1/rentals?" + Http.q("min" to pair(minOf(a.lat, b.lat), minOf(a.lon, b.lon)), "max" to pair(maxOf(a.lat, b.lat), maxOf(a.lon, b.lon))), ttl = 60_000, timeout = 12_000)); val brand = r.all("providers").associate { it.str("id") to it.str("name").orEmpty() }
        return r.all("stations").filter { s -> s.all("formFactors").any { it.text() == "BICYCLE" || it.text() == "CARGO_BICYCLE" } && s["isRenting"].text() != "false" }.mapNotNull { s -> Places.Dock(s.str("id") ?: return@mapNotNull null, listOf(brand[s.str("providerId")].orEmpty(), Words.title(s.str("name").orEmpty())).filter { it.isNotEmpty() }.joinToString(" · "), s.num("lat") ?: return@mapNotNull null, s.num("lon") ?: return@mapNotNull null, s.int("numVehiclesAvailable") ?: 0, 0, (s["vehicleDocksAvailable"] as? JsonObject)?.values?.sumOf { it.text()?.toIntOrNull() ?: 0 } ?: 0) }
    }

    // --- Véhicules

    /** Un véhicule entre deux arrêts. Sa place se recalcule à chaque instant, sans rien redemander. */
    class Hop(val id: String, val line: Line, private val track: Track, val start: Long, val end: Long, val from: Call, val to: Call, private val late: Int) {
        /** Le même véhicule sur un tracé plus juste : les vraies voies, quand on les connaît. */
        fun along(p: List<Pt>?) = if (p == null || p.size < 2) this else Hop(id, line, Track(p), start, end, from, to, late)
        fun at(now: Long): Vehicle? { if (now !in start..end) return null; val m = track.length * (now - start) / (end - start).coerceAtLeast(1); return Vehicle(id, line, track.at(m), track.heading(m), "", "", to.name, end, late, listOf(from, to)) }
    }

    private val code = Regex("C\\d{5}")
    /** Une course d'Île-de-France porte le numéro de sa ligne, ou au moins sa lettre : on retrouve la vraie. */
    private fun own(trip: String?, l: Line): Line { if (trip == null || IDF !in trip) return l; code.find(trip)?.let { Book[it.value] }?.let { return it }; return Book.lines.firstOrNull { it.mode.heavy && it.name.equals(l.name, true) && !Book.regional(it) } ?: l }

    /** Tout ce qui roule dans ce cadre, sur quelques minutes. @param fine décimales des tracés : 5 pour une rue, 3 pour une région, bien plus léger. */
    suspend fun hops(a: Pt, b: Pt, zoom: Double, now: Long, fine: Int = 5): List<Hop> {
        val r = both({ Local.hops(a, b, now, fine) }) { (parse(Http.get("$API/map/trips?" + Http.q("precision" to fine, "zoom" to "%.1f".format(java.util.Locale.ROOT, zoom), "min" to "${minOf(a.lat, b.lat)},${minOf(a.lon, b.lon)}", "max" to "${maxOf(a.lat, b.lat)},${maxOf(a.lon, b.lon)}", "startTime" to Times.toIso(now - 15_000), "endTime" to Times.toIso(now + 100_000)), ttl = 20_000, timeout = 20_000)) as? JsonArray).orEmpty() }
        return r.mapNotNull { e ->
            val start = Times.iso(e.str("departure")) ?: return@mapNotNull null; val end = Times.iso(e.str("arrival")) ?: return@mapNotNull null
            val trip = e.all("trips").firstOrNull { !copy(it) } ?: return@mapNotNull null; val t = Track(Geo.decode(e.str("polyline").orEmpty(), fine)); if (t.pts.size < 2) return@mapNotNull null
            val l = line(JsonObject((trip as? JsonObject).orEmpty() + mapOf("mode" to (e["mode"] ?: return@mapNotNull null)) + listOfNotNull(e["routeColor"]?.let { "routeColor" to it }))).let { own(trip.str("tripId"), it) }
            Hop(trip.str("tripId") ?: "$start", l, t, start, end, call(e["from"]).copy(dep = start, arr = null), call(e["to"]).copy(arr = end, dep = null), Math.round((start - (Times.iso(e.str("scheduledDeparture")) ?: start)) / 60_000.0).toInt())
        }.let(::alone)
    }
    /** Le même véhicule décrit par son réseau et par sa région : un seul sur la carte. */
    private fun alone(l: List<Hop>): List<Hop> = l.groupBy { "${family(it.line)}|${it.end / 60_000}" }.values.flatMap { g -> if (g.size < 2) g else { val kept = ArrayList<Hop>()
        for (h in g.sortedByDescending { named(it.line.id) != null }) if (kept.none { feed(it.line) != feed(h.line) && Geo.meters(it.to.pt, h.to.pt) < 120 && Geo.meters(it.from.pt, h.from.pt) < 160 }) kept += h; kept } }
}
