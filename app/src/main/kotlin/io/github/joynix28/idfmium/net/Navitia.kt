// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.serialization.json.JsonElement

/** Le calculateur Navitia : celui d'Île-de-France Mobilités (PRIM) et celui de la SNCF, chacun avec sa clé. */
class Navitia(private val base: String, private val source: Source, private val keys: Ring, private val header: (String) -> Map<String, String>) {
    val ready get() = keys.ready

    private suspend fun ask(path: String, ttl: Long = 0, timeout: Int = 15_000): JsonElement = parse(keys.use("itinéraires") { k -> Http.get("$base/$path", header(k), ttl, timeout) })

    private fun point(p: Place) = p.zone?.takeIf { source == Source.PRIM }?.let { "stop_area:IDFM:$it" } ?: "${p.lon};${p.lat}"

    // --- Trajets

    /** @param skip des lignes à ne pas prendre. */
    suspend fun plan(from: Place, to: Place, w: Wishes, skip: Set<String> = emptySet()): List<Journey> {
        val avoid = (w.avoid.mapNotNull(::physical).flatMap { it } + skip.map { "line:IDFM:$it" }).joinToString("") { "&" + Http.q("forbidden_uris[]" to it) }
        val url = "journeys?" + Http.q(
            "from" to point(from), "to" to point(to), "datetime" to Times.toNavitia(w.at ?: System.currentTimeMillis()), "datetime_represents" to if (w.arrive) "arrival" else "departure",
            "data_freshness" to "realtime", "min_nb_journeys" to 5, "max_nb_journeys" to 9, "walking_speed" to w.pace.ms, "wheelchair" to if (w.wheelchair) true else null,
            "max_walking_duration_to_pt" to (if (w.lessWalk) 480 else (w.maxWalk * 60).coerceIn(300, 2700)), "max_nb_transfers" to if (w.fewChanges) 1 else null,
        ) + avoid
        val r = try { ask(url, 20_000, 22_000) } catch (e: Fault) { if (e.kind == Fault.Kind.NOTHING && "no_solution" in e.detail) return emptyList() else throw e }
        val alerts = r.all("disruptions").mapNotNull { d -> (d.str("id") ?: return@mapNotNull null) to alert(d) }.toMap()
        return r.all("journeys").mapNotNull { runCatching { journey(it, alerts, from, to) }.getOrNull() }.filter { j -> j.end >= j.start && j.legs.all { it.end >= it.start && it.from.pt.valid && it.to.pt.valid } }
    }

    private fun physical(m: Mode): List<String>? = when (m) {
        Mode.BUS -> listOf("physical_mode:Bus"); Mode.METRO -> listOf("physical_mode:Metro"); Mode.RER -> listOf("physical_mode:RapidTransit"); Mode.TRAIN -> listOf("physical_mode:LocalTrain", "physical_mode:Train")
        Mode.TRAM -> listOf("physical_mode:Tramway"); Mode.COACH -> listOf("physical_mode:Coach"); Mode.TGV -> listOf("physical_mode:LongDistanceTrain"); Mode.NIGHT -> listOf("commercial_mode:Noctilien"); else -> null
    }

    fun journey(j: JsonElement, alerts: Map<String, Alert>, from: Place?, to: Place?): Journey? {
        val legs = ArrayList<Leg>(); var board: Board? = null; var exit: Exit? = null
        for (s in j.all("sections")) {
            val type = s.str("type"); val zone = s.all("best_boarding_positions").firstNotNullOfOrNull { zone(it.text()) }
            if (zone != null && type != "public_transport") board = Board(zone = zone)
            // La sortie que le calculateur conseille, pour toutes les gares.
            if (exit == null && type != "public_transport" && legs.lastOrNull()?.ride == true) exit = s.all("vias").firstOrNull { it.yes("is_exit") }?.let { v -> val p = v["access_point"]; Exit("", Places.sign(v.str("name").orEmpty()), p["coord"].num("lat") ?: return@let null, p["coord"].num("lon") ?: return@let null, v.str("id").orEmpty().substringAfterLast(':')) }
            if (type in setOf("waiting", "boarding", "alighting", "park", "leave_parking", "bss_rent", "bss_put_back")) continue
            val a = Times.navitia(s.str("departure_date_time")) ?: continue; val b = Times.navitia(s.str("arrival_date_time")) ?: continue
            val path = (s["geojson"].all("coordinates")).mapNotNull { c -> Pt(c.at(1).text()?.toDoubleOrNull() ?: return@mapNotNull null, c.at(0).text()?.toDoubleOrNull() ?: return@mapNotNull null) }
            if (type == "public_transport" || type == "on_demand_transport") {
                val i = s["display_informations"]; val links = s.all("links"); val line = line(i, links.firstOrNull { it.str("type") == "line" }.str("id"))
                val calls = s.all("stop_date_times").map(::call)
                val pa = Times.navitia(s.str("base_departure_date_time")) ?: a; val pb = Times.navitia(s.str("base_arrival_date_time")) ?: b
                val own = i.all("links").filter { it.str("type") == "disruption" || it.str("rel") == "disruptions" }.mapNotNull { alerts[it.str("id")] }.filter { (it.active(a) || it.active(b)) && !(it.text.isEmpty() && it.title.startsWith("trip ")) }.distinctBy { it.title + it.text }
                val f = end(s["from"], a, pa).copy(dep = a, depPlan = pa); val t = end(s["to"], b, pb).copy(arr = b, arrPlan = pb)
                val mission = if (line.mode.heavy) i.str("headsign").orEmpty().takeIf { it.length <= 6 }.orEmpty() else ""
                legs += Leg(line.mode, f, t, a, b, pa, pb, line, Words.town(i.str("direction")).first, mission, links.firstOrNull { it.str("type") == "vehicle_journey" }.str("id"), s.str("data_freshness") == "realtime",
                    calls = if (calls.size >= 2) listOf(f) + calls.drop(1).dropLast(1) + t else listOf(f, t), path = path, board = zone?.let { Board(zone = it) }, alerts = own)
            } else {
                val f = end(s["from"], a, a).let { if (from != null && legs.isEmpty()) named(it, s["from"], from) else it }; val t = end(s["to"], b, b).let { if (to != null) named(it, s["to"], to) else it }
                val meters = s["geojson"].all("properties").firstOrNull().int("length") ?: 0
                if (a == b && Geo.meters(f.pt, t.pt) < 300) continue
                var at = 0
                val steps = s.all("path").map { p -> val d = p.int("direction") ?: 0; val m = p.int("length") ?: 0; Step(if (d > 60) Turn.RIGHT else if (d > 25) Turn.SLIGHT_RIGHT else if (d < -60) Turn.LEFT else if (d < -25) Turn.SLIGHT_LEFT else Turn.STRAIGHT, p.str("name").orEmpty(), m, at).also { at += m } }
                val mode = if (s.str("mode") == "bike" || s.str("mode") == "bss") Mode.BIKE else Mode.WALK
                val walk = Leg(mode, f, t, a, b, path = path.ifEmpty { listOf(f.pt, t.pt) }, meters = if (meters > 0) meters else Track(path).length.toInt(), steps = steps)
                val last = legs.lastOrNull()
                // Deux marches qui se suivent n'en font qu'une.
                if (last != null && last.mode == mode && !last.ride) legs[legs.lastIndex] = last.copy(to = walk.to, end = walk.end, planEnd = walk.end, path = last.path + walk.path, meters = last.meters + walk.meters, steps = last.steps + walk.steps.map { it.copy(at = it.at + last.meters) }) else legs += walk
                if (board != null) { val r = legs.indexOfLast { it.ride }; if (r >= 0 && legs[r].board == null) legs[r] = legs[r].copy(board = board); board = null }
                if (exit != null) { val r = legs.indexOfLast { it.ride }; if (r >= 0) legs[r] = legs[r].copy(exit = exit); exit = null }
            }
        }
        if (legs.isEmpty()) return null
        val fare = j["fare"]; val cents = fare["total"].num("value")?.toInt()?.takeIf { it > 0 && fare.yes("found") }
        return Journey(legs, source, System.currentTimeMillis(), cents, j["co2_emission"].num("value")?.toInt())
    }

    private fun zone(s: String?) = when (s?.uppercase()) { "FRONT" -> Board.Zone.FRONT; "MIDDLE" -> Board.Zone.MIDDLE; "BACK" -> Board.Zone.BACK; else -> null }
    /** Une adresse trouvée par le calculateur garde le nom que la personne a choisi. */
    private fun named(c: Call, e: JsonElement?, p: Place) = if (e.str("embedded_type") == "address" && Geo.meters(c.pt, p.pt) < 400) c.copy(name = p.name) else c

    private fun end(e: JsonElement?, at: Long, plan: Long): Call {
        val o = e["stop_point"] ?: e["stop_area"] ?: e["address"] ?: e["poi"] ?: e["administrative_region"]; val c = o["coord"]; val (n, town) = Words.town(e.str("name"))
        return Call(n, c.num("lat") ?: 0.0, c.num("lon") ?: 0.0, (e["stop_point"]["stop_area"].str("id") ?: e["stop_area"].str("id"))?.substringAfterLast(':'), e["stop_point"].str("id")?.substringAfterLast(':'), at, at, plan, plan, e["stop_point"].str("platform_code"), town = town)
    }

    private fun call(e: JsonElement): Call {
        val p = e["stop_point"]; val c = p["coord"]; val (n, town) = Words.town(p.str("name")); fun t(k: String) = Times.navitia(e.str(k))
        return Call(n, c.num("lat") ?: 0.0, c.num("lon") ?: 0.0, p["stop_area"].str("id")?.substringAfterLast(':'), p.str("id")?.substringAfterLast(':'), t("arrival_date_time"), t("departure_date_time"), t("base_arrival_date_time"), t("base_departure_date_time"), town = town)
    }

    fun mode(physical: String?, commercial: String?, name: String = ""): Mode {
        val p = Words.plain(physical.orEmpty()); val c = Words.plain(commercial.orEmpty())
        return when {
            "metro" in c || "metro" in p -> Mode.METRO; c == "rer" || "rapid" in p || "rer" in p.split(' ') -> Mode.RER; "tram" in c || "tram" in p -> Mode.TRAM; "noctilien" in c -> Mode.NIGHT
            "tgv" in c || "ouigo" in c || "inoui" in c || "long distance" in p || "longdistance" in p -> Mode.TGV; "coach" in p || "autocar" in p || c.startsWith("car") -> Mode.COACH; "bus" in p || "bus" in c -> Mode.BUS
            "funi" in p || "funi" in c -> Mode.FUNI; "cable" in c || "cable" in p || "suspended" in p -> Mode.CABLE; "ferry" in p || "boat" in p -> Mode.BOAT
            "train" in p || "transilien" in c || "ter" == c || "train" in c || "intercites" in c -> Mode.TRAIN; else -> Mode.OTHER
        }
    }

    private fun line(i: JsonElement?, rawId: String?): Line {
        (if (source == Source.PRIM) Book[rawId] else null)?.let { return it }
        val m = mode(i.str("physical_mode"), i.str("commercial_mode")); val network = i.str("network").orEmpty()
        val color = Tint.hex(i.str("color"))?.takeIf { it != 0xFF000000.toInt() && it != -1 } ?: Tint.fallback(m)
        val name = i.str("code") ?: i.str("commercial_mode")?.takeIf { it != "Train" } ?: network.ifEmpty { null } ?: i.str("label") ?: m.label()
        return Line(rawId ?: "?", name, m, color, Tint.hex(i.str("text_color"))?.takeIf { Tint.contrast(it, color) >= 2.6 } ?: Tint.inkOn(color), network)
    }

    fun alert(d: JsonElement): Alert {
        val msgs = d.all("messages"); fun of(vararg n: String) = msgs.firstOrNull { m -> m["channel"].str("name")?.lowercase() in n }?.str("text")
        val title = Words.fromHtml(of("titre", "title") ?: msgs.minByOrNull { it.str("text")?.length ?: 9999 }.str("text").orEmpty()); val body = Words.fromHtml(of("moteur", "web", "app") ?: msgs.maxByOrNull { it.str("text")?.length ?: 0 }.str("text").orEmpty())
        val works = "travaux" in Words.plain(d.str("cause").orEmpty() + " " + d.str("category").orEmpty()); val lift = d.all("tags").any { "ascenseur" in Words.plain(it.text().orEmpty()) } || Prim.isLift(title)
        val level = when { lift -> Level.LIFT; Prim.isLighter(title) -> Level.INFO; d["severity"].str("effect") == "NO_SERVICE" -> Level.BLOCKED; d["severity"].str("effect") in setOf("SIGNIFICANT_DELAYS", "REDUCED_SERVICE", "DETOUR", "MODIFIED_SERVICE") -> if (works) Level.WORKS else Level.DISTURBED; works -> Level.WORKS; else -> Level.INFO }
        val periods = Dated.periods(title, body, d.all("application_periods").map { listOf(Times.navitia(it.str("begin")) ?: 0L, Times.navitia(it.str("end")) ?: Long.MAX_VALUE) })
        return Alert(d.str("disruption_id") ?: d.str("id").orEmpty(), title.ifEmpty { d["severity"].str("name").orEmpty() }.lineSequence().first().take(200), if (body == title) "" else body, level, periods, updated = Times.navitia(d.str("updated_at")) ?: 0)
    }

    // --- Recherche

    suspend fun search(text: String, near: Pt?): List<Place> = ask("places?" + Http.q("q" to text, "count" to 10, "from" to near?.let { "${it.lon};${it.lat}" }), 600_000).all("places").mapNotNull { e ->
        val t = e.str("embedded_type") ?: return@mapNotNull null; val o = e[t]; val c = o["coord"]; val lat = c.num("lat") ?: return@mapNotNull null; val lon = c.num("lon") ?: return@mapNotNull null
        val region = o.all("administrative_regions").firstOrNull(); val town = listOfNotNull(region.str("zip_code")?.substringBefore(';'), region.str("name")).joinToString(" ")
        val (n, _) = Words.town(e.str("name"))
        when (t) {
            "stop_area", "stop_point" -> Place(n, region.str("name").orEmpty(), lat, lon, Kind.STOP, if (source == Source.PRIM) "IDFM:" + (o["stop_area"].str("id") ?: o.str("id")).orEmpty().substringAfterLast(':') else null, modes = if (source == Source.SNCF) listOf(Mode.TRAIN) else emptyList(), via = source.label)
            "address" -> Place(n, town, lat, lon, Kind.ADDRESS, via = source.label)
            "poi" -> Place(n, town, lat, lon, Kind.POI, via = source.label)
            else -> null
        }
    }

    // --- Une ligne

    /** Les arrêts d'une ligne, dans l'ordre, direction par direction. */
    class Way(val toward: String, val calls: List<Call>)
    suspend fun ways(line: String, day: Long): List<Way> {
        val r = ask("lines/line:IDFM:$line/route_schedules?" + Http.q("from_datetime" to Times.toNavitia(day), "duration" to 86_400, "items_per_schedule" to 1, "disable_geojson" to true, "count" to 12), 43_200_000, 25_000)
        return r.all("route_schedules").map { s ->
            Way(Words.town(s["display_informations"].str("direction")).first, s["table"].all("rows").map { x -> val p = x["stop_point"]; val (n, town) = Words.town(p.str("name")); Call(n, p["coord"].num("lat") ?: 0.0, p["coord"].num("lon") ?: 0.0, p["stop_area"].str("id")?.substringAfterLast(':'), p.str("id")?.substringAfterLast(':'), town = town) })
        }.filter { it.calls.size > 1 }.sortedByDescending { it.calls.size }.distinctBy { it.toward }
    }

    /** Les départs théoriques, quand le temps réel ne dit rien : premiers et derniers passages compris. */
    suspend fun departures(zone: String, at: Long, hours: Int = 6): List<Departure> = ask("stop_areas/stop_area:IDFM:$zone/departures?" + Http.q("from_datetime" to Times.toNavitia(at), "count" to 80, "duration" to hours * 3600, "data_freshness" to "realtime", "disable_geojson" to true), 60_000).all("departures").mapNotNull { e ->
        val t = e["stop_date_time"]; val time = Times.navitia(t.str("departure_date_time")) ?: return@mapNotNull null; val i = e["display_informations"]; val l = line(i, e["route"]["line"].str("id"))
        Departure(l, Words.town(i.str("direction")).first, time, Times.navitia(t.str("base_departure_date_time")), t.str("data_freshness") == "realtime", mission = if (l.mode.heavy) i.str("headsign").orEmpty() else "", quay = e["stop_point"].str("id")?.substringAfterLast(':'), zone = zone, trip = e.all("links").firstOrNull { it.str("type") == "vehicle_journey" }.str("id"))
    }

    /** Un numéro de course de ce calculateur. */
    fun isTrip(id: String?) = id != null && id.startsWith("vehicle_journey:")
    /** La course entière d'un véhicule. Les heures y sont écrites « 083000 », sans date : celle du passage [d] la donne. */
    suspend fun run(id: String, d: Departure, at: Place): Prim.Run? {
        val v = ask("vehicle_journeys/" + java.net.URLEncoder.encode(id, "UTF-8") + "?" + Http.q("data_freshness" to "realtime", "disable_geojson" to true), 30_000).all("vehicle_journeys").firstOrNull() ?: return null
        fun secs(s: String?) = s?.takeIf { it.length == 6 }?.let { it.take(2).toInt() * 3600 + it.substring(2, 4).toInt() * 60 + it.drop(4).toInt() }
        val raw = v.all("stop_times").map { s -> Triple(call(s), secs(s.str("arrival_time")), secs(s.str("departure_time"))) }.filter { it.second != null || it.third != null }; if (raw.size < 2) return null
        var add = 0; var last = -1; val next = raw.map { (_, a, b) -> val x = (a ?: b)!!; if (x + add < last - 3_600) add += 86_400; last = x + add; add }
        val mine = raw.indices.minByOrNull { Geo.meters(raw[it].first.pt, at.pt) } ?: return null; val base = d.time - ((raw[mine].third ?: raw[mine].second)!! + next[mine]) * 1000L
        val calls = raw.mapIndexed { i, (c, a, b) -> c.copy(arr = a?.let { base + (it + next[i]) * 1000L }, dep = b?.let { base + (it + next[i]) * 1000L }) }; val now = System.currentTimeMillis()
        return Prim.Run(id, d.line, d.toward.ifEmpty { calls.last().name }, d.mission, d.mission, null, calls, calls.indexOfFirst { maxOf(it.dep ?: 0, it.arr ?: 0) > now - 15_000 }, d.cancelled, live = d.live)
    }
}
