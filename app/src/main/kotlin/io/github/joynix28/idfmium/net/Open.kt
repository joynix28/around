// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * Transitous : les horaires ouverts de toute la France, avec leur temps réel, sans clé. Tenu par des
 * bénévoles : il sert hors d'Île-de-France, et de secours quand le service officiel ne répond pas.
 */
object Open {
    private const val API = "https://api.transitous.org/api/v5"
    private const val IDF = "fr-reseau-urbain-et-interurbain-dile-de-france-mobilites_"

    private fun JsonElement?.stopId() = (str("parentId") ?: str("stopId"))

    fun mode(m: String?, name: String?, idf: Boolean): Mode = when (m) {
        "WALK" -> Mode.WALK; "BIKE", "RENTAL" -> Mode.BIKE; "SUBWAY", "METRO" -> Mode.METRO; "SUBURBAN" -> if (idf) Mode.RER else Mode.TRAIN
        "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "RAIL", "LONG_DISTANCE", "NIGHT_RAIL" -> if (idf && name in setOf("A", "B", "C", "D", "E")) Mode.RER else Mode.TRAIN
        "HIGHSPEED_RAIL" -> Mode.TGV; "TRAM" -> Mode.TRAM; "BUS", "FLEX", "ODM" -> Mode.BUS; "COACH" -> Mode.COACH; "FUNICULAR" -> Mode.FUNI; "AERIAL_LIFT", "AREAL_LIFT", "CABLE_CAR" -> Mode.CABLE; "FERRY" -> Mode.BOAT; else -> Mode.OTHER
    }

    private fun line(e: JsonElement?): Line {
        val route = e.str("routeId"); val idf = route?.startsWith(IDF) == true; if (idf) Book[route]?.let { return it }
        var m = mode(e.str("mode"), e.str("routeShortName"), idf); val agency = e.str("agencyName").orEmpty()
        // Les trains régionaux de la SNCF arrivent parfois marqués « tram ».
        if (m == Mode.TRAM && agency.contains("SNCF", true)) m = Mode.TRAIN
        val name = e.str("routeShortName") ?: when { m == Mode.TGV -> if (agency.contains("OUIGO", true)) "OUIGO" else "TGV"; agency.contains("Intercit", true) -> "Intercités"; m == Mode.TRAIN && agency.contains("SNCF", true) -> "TER"; else -> e.str("displayName") ?: m.label() }
        val color = Tint.hex(e.str("routeColor"))?.takeIf { it != -1 && it != 0xFF000000.toInt() } ?: Tint.fallback(m)
        return Line(route ?: "?", name.trim().take(12), m, color, Tint.hex(e.str("routeTextColor"))?.takeIf { it != color && Tint.contrast(it, color) >= 2.6 } ?: Tint.inkOn(color), agency)
    }

    private fun code(s: String) = s.length == 4 && s.all { it.isUpperCase() || it.isDigit() } && s.any(Char::isLetter)
    private fun way(e: JsonElement?, at: String?): Pair<String, String> {
        val head = e.str("headsign").orEmpty(); val last = e["tripTo"].str("name").orEmpty(); val letters = code(head) && e.str("mode") !in setOf("BUS", "SUBWAY", "TRAM", "COACH")
        return (if (head.isEmpty() || letters || at != null && Words.plain(head) == Words.plain(at)) last.ifEmpty { head } else head) to if (letters) head else ""
    }

    private fun call(p: JsonElement?): Call { val id = p.stopId(); return Call(p.str("name").orEmpty(), p.num("lat") ?: 0.0, p.num("lon") ?: 0.0, id?.takeIf { it.startsWith(IDF) }?.substringAfterLast(':'), p.str("stopId")?.takeIf { it.startsWith(IDF) }?.substringAfterLast(':'), Times.iso(p.str("arrival")), Times.iso(p.str("departure")), Times.iso(p.str("scheduledArrival")), Times.iso(p.str("scheduledDeparture")), p.str("track"), p.yes("cancelled")) }

    private fun turn(s: String?) = when (s) { "LEFT", "HARD_LEFT" -> Turn.LEFT; "SLIGHTLY_LEFT" -> Turn.SLIGHT_LEFT; "RIGHT", "HARD_RIGHT" -> Turn.RIGHT; "SLIGHTLY_RIGHT" -> Turn.SLIGHT_RIGHT; "STAIRS" -> Turn.STAIRS; "ELEVATOR" -> Turn.LIFT; "UTURN_LEFT", "UTURN_RIGHT" -> Turn.UTURN; else -> Turn.STRAIGHT }

    private fun alert(a: JsonElement): Alert {
        val title = Words.fromHtml(a.str("headerText").orEmpty()); val body = Words.fromHtml(a.str("descriptionText").orEmpty()); val works = a.str("cause") in setOf("CONSTRUCTION", "MAINTENANCE")
        val level = when { Prim.isLift(title) -> Level.LIFT; Prim.isLighter(title) -> Level.INFO; works -> Level.WORKS; a.str("effect") == "NO_SERVICE" -> Level.BLOCKED; a.str("effect") in setOf("SIGNIFICANT_DELAYS", "REDUCED_SERVICE", "DETOUR", "MODIFIED_SERVICE", "STOP_MOVED") -> Level.DISTURBED; else -> Level.INFO }
        return Alert(title.hashCode().toString(), title, if (body == title) "" else body, level, a.all("impactPeriod").map { listOf(Times.iso(it.str("start")) ?: 0L, Times.iso(it.str("end"))?.takeIf { t -> t > 0 } ?: Long.MAX_VALUE) })
    }

    private fun leg(e: JsonElement, from: Place?, to: Place?): Leg {
        val l = if (e.str("routeId") != null || e.str("tripId") != null) line(e) else null
        fun named(c: Call, p: Place?) = if (c.name == "START" || c.name == "END") c.copy(name = p?.name ?: tr("Point choisi", "Chosen point")) else c
        val a = named(call(e["from"]), from); val b = named(call(e["to"]), to); val start = Times.iso(e.str("startTime")) ?: 0; val end = Times.iso(e.str("endTime")) ?: start
        val g = e["legGeometry"]; val path = Geo.decode(g.str("points").orEmpty(), g.int("precision") ?: 6); val (toward, mission) = if (l == null) "" to "" else way(e, a.name)
        var at = 0; val steps = ArrayList<Step>()
        for (s in e.all("steps")) { val m = s.num("distance")?.toInt() ?: 0; val t = turn(s.str("relativeDirection")); val n = s.str("streetName").orEmpty(); val last = steps.lastOrNull(); if (last != null && t == Turn.STRAIGHT && (n.isEmpty() || n == last.street)) steps[steps.lastIndex] = last.copy(meters = last.meters + m) else steps += Step(t, n, m, at); at += m }
        val now = System.currentTimeMillis()
        return Leg(l?.mode ?: mode(e.str("mode"), null, false), a, b, start, end, Times.iso(e.str("scheduledStartTime")) ?: start, Times.iso(e.str("scheduledEndTime")) ?: end, l, toward, mission, e.str("tripId"), e.yes("realTime"), e.yes("cancelled"),
            if (l == null) emptyList() else listOf(a) + e.all("intermediateStops").map(::call) + b, path.ifEmpty { listOf(a.pt, b.pt) }, e.num("distance")?.toInt() ?: Track(path).length.toInt(), steps, alerts = e.all("alerts").map(::alert).filter { it.active(start) || it.active(now) }.distinctBy { it.title })
    }

    fun journey(e: JsonElement, from: Place?, to: Place?): Journey? = e.all("legs").map { leg(it, from, to) }.let { l -> l.filterNot { !it.ride && it.end - it.start < 60_000 && it.meters < 40 && l.size > 1 } }.takeIf { it.isNotEmpty() }?.let { Journey(it, Source.OPEN, System.currentTimeMillis(), ref = e.str("id")) }

    private fun point(p: Place) = "${p.lat},${p.lon}"

    suspend fun plan(from: Place, to: Place, w: Wishes): List<Journey> {
        val all = linkedMapOf("TRAM" to Mode.TRAM, "SUBWAY" to Mode.METRO, "FERRY" to Mode.BOAT, "BUS" to Mode.BUS, "COACH" to Mode.COACH, "HIGHSPEED_RAIL" to Mode.TGV, "LONG_DISTANCE" to Mode.TRAIN, "NIGHT_RAIL" to Mode.TRAIN, "REGIONAL_RAIL" to Mode.TRAIN, "SUBURBAN" to Mode.RER, "FUNICULAR" to Mode.FUNI, "AERIAL_LIFT" to Mode.CABLE)
        val modes = if (w.avoid.isEmpty()) null else all.filter { (_, m) -> m !in w.avoid }.keys.joinToString(",").ifEmpty { "SUBWAY" }; val walk = if (w.lessWalk) 480 else w.maxWalk.coerceIn(5, 45) * 60
        val r = parse(Http.get("$API/plan?" + Http.q("fromPlace" to point(from), "toPlace" to point(to), "time" to Times.toIso(w.at ?: System.currentTimeMillis()), "arriveBy" to w.arrive, "numItineraries" to 6, "transitModes" to modes, "maxPreTransitTime" to walk, "maxPostTransitTime" to walk, "maxDirectTime" to 2700, "maxTransfers" to if (w.fewChanges) 1 else null,
            "pedestrianProfile" to if (w.wheelchair) "WHEELCHAIR" else null, "language" to Lang.code), ttl = 25_000, timeout = 25_000))
        val rides = r.all("itineraries").mapNotNull { journey(it, from, to) }; val best = rides.minOfOrNull { it.minutes } ?: Int.MAX_VALUE
        return rides + r.all("direct").mapNotNull { journey(it, from, to) }.filter { rides.isEmpty() || it.minutes <= best + 12 }.take(1)
    }

    suspend fun departures(p: Place, meters: Int = 250): List<Departure> = parse(Http.get("$API/stoptimes?" + Http.q("center" to "${p.lat},${p.lon}", "radius" to meters, "n" to 90, "language" to Lang.code), ttl = 20_000, timeout = 20_000)).all("stopTimes").mapNotNull { e ->
        val c = e["place"]; val time = Times.iso(c.str("departure")) ?: return@mapNotNull null; val off = e.yes("cancelled") || e.yes("tripCancelled")
        if (e.str("pickupDropoffType") == "NOT_ALLOWED" && !off || e["tripTo"].stopId() == c.stopId() && c.stopId() != null) return@mapNotNull null
        val (to, mission) = way(e, c.str("name")); Departure(line(e), to, time, Times.iso(c.str("scheduledDeparture")), e.yes("realTime"), off, c.str("track"), mission, trip = e.str("tripId"))
    }

    suspend fun search(text: String, near: Pt?): List<Place> = (parse(Http.get("$API/geocode?".replace("/v5/", "/v1/") + Http.q("text" to text, "language" to Lang.code, "place" to near?.let { "${it.lat},${it.lon}" }, "placeBias" to near?.let { 2 }), ttl = 600_000, timeout = 9_000)) as? JsonArray).orEmpty().mapNotNull { e ->
        if (e.str("country").let { it != null && it != "FR" && it != "MC" }) return@mapNotNull null
        val lat = e.num("lat") ?: return@mapNotNull null; val lon = e.num("lon") ?: return@mapNotNull null; val type = e.str("type"); val areas = e.all("areas")
        val town = (areas.firstOrNull { it.yes("default") } ?: areas.lastOrNull { (it.num("adminLevel") ?: 99.0) <= 8.0 }).str("name").orEmpty(); val zip = e.str("zip")?.takeIf { it.length == 5 }.orEmpty()
        val name = if (type == "ADDRESS" && e.str("houseNumber") != null) "${e.str("houseNumber")} ${e.str("street") ?: e.str("name")}" else e.str("name") ?: return@mapNotNull null
        Place(name, "$zip $town".trim(), lat, lon, when (type) { "STOP" -> Kind.STOP; "ADDRESS" -> Kind.ADDRESS; else -> Kind.POI }, if (type == "STOP") e.str("id")?.let { if (it.startsWith(IDF)) "IDFM:" + it.substringAfterLast(':') else "MOTIS:$it" } else null, modes = e.all("modes").mapNotNull { it.text() }.map { mode(it, null, false) }.distinct(), via = "OpenStreetMap")
    }

    /** Les trains qui roulent dans ce cadre, d'après leurs horaires en direct. */
    /** Un véhicule entre deux arrêts. Sa place se recalcule à chaque instant, sans rien redemander. */
    class Hop(val id: String, val line: Line, private val track: Track, val start: Long, val end: Long, private val next: String, private val late: Int) {
        fun at(now: Long): Vehicle? { if (now !in start..end) return null; val m = track.length * (now - start) / (end - start).coerceAtLeast(1); return Vehicle(id, line, track.at(m), track.heading(m), "", "", next, end, late) }
    }

    /** Tout ce qui roule dans ce cadre, sur quelques minutes. */
    suspend fun hops(a: Pt, b: Pt, zoom: Double, now: Long): List<Hop> {
        val r = parse(Http.get("$API/map/trips?" + Http.q("zoom" to "%.1f".format(java.util.Locale.ROOT, zoom), "min" to "${minOf(a.lat, b.lat)},${minOf(a.lon, b.lon)}", "max" to "${maxOf(a.lat, b.lat)},${maxOf(a.lon, b.lon)}", "startTime" to Times.toIso(now - 15_000), "endTime" to Times.toIso(now + 100_000)), ttl = 20_000, timeout = 20_000))
        return (r as? JsonArray).orEmpty().mapNotNull { e ->
            val start = Times.iso(e.str("departure")) ?: return@mapNotNull null; val end = Times.iso(e.str("arrival")) ?: return@mapNotNull null
            val trip = e.all("trips").firstOrNull(); val t = Track(Geo.decode(e.str("polyline").orEmpty(), 5)); if (t.pts.size < 2) return@mapNotNull null
            val l = line(kotlinx.serialization.json.JsonObject((trip as? kotlinx.serialization.json.JsonObject).orEmpty() + mapOf("mode" to (e["mode"] ?: return@mapNotNull null)) + listOfNotNull(e["routeColor"]?.let { "routeColor" to it })))
            Hop(trip.str("tripId") ?: "$start", l, t, start, end, e["to"].str("name").orEmpty(), Math.round((start - (Times.iso(e.str("scheduledDeparture")) ?: start)) / 60_000.0).toInt())
        }
    }
}
