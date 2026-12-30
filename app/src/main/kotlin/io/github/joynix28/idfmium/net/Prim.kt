// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.serialization.json.JsonElement

/**
 * Le temps réel d'Île-de-France Mobilités : les passages d'un arrêt, les véhicules d'une ligne, et l'état
 * de tout le réseau en une seule demande.
 */
class Prim(private val keys: Ring) {
    private val base = "https://prim.iledefrance-mobilites.fr/marketplace"
    val ready get() = keys.ready
    private suspend fun ask(what: String, path: String, ttl: Long, timeout: Int = 15_000): JsonElement = parse(keys.use(what) { k -> Http.get("$base/$path", mapOf("apikey" to k), ttl, timeout) })

    // --- Passages d'un arrêt

    /** @param line une ligne que [Book] ne connaît pas encore reste affichée, sous son numéro. */
    suspend fun departures(zone: String, ttl: Long = 20_000): List<Departure> = readStop(ask("passages", "stop-monitoring?" + Http.q("MonitoringRef" to "STIF:StopArea:SP:$zone:"), ttl), zone)

    fun readStop(r: JsonElement, zone: String): List<Departure> {
        val d = r["Siri"]["ServiceDelivery"].all("StopMonitoringDelivery")
        // L'arrêt n'est pas suivi en temps réel : ce n'est pas une panne, c'est une absence d'information.
        if (d.any { it["ErrorCondition"] != null } && d.all { it.all("MonitoredStopVisit").isEmpty() }) throw Fault(Fault.Kind.NOTHING, 0, "arrêt inconnu du temps réel")
        return d.flatMap { it.all("MonitoredStopVisit") }.mapNotNull { v ->
            val j = v["MonitoredVehicleJourney"]; val c = j["MonitoredCall"].let { if (it is kotlinx.serialization.json.JsonArray) it.firstOrNull { x -> x.str("ExpectedDepartureTime") != null || x.str("AimedDepartureTime") != null } else it }
            val live = Times.iso(c.str("ExpectedDepartureTime")); val plan = Times.iso(c.str("AimedDepartureTime")); val status = c.str("DepartureStatus").orEmpty()
            // Sans heure de départ, c'est un terminus : personne n'y monte.
            val time = live ?: plan ?: return@mapNotNull null
            val l = Book[j.str("LineRef")] ?: return@mapNotNull null
            val at = c.str("StopPointName").orEmpty(); val to = tidy(c.str("DestinationDisplay") ?: j.str("DestinationName") ?: j.str("DirectionName") ?: "")
            if (to.isNotEmpty() && Words.plain(to) == Words.plain(at)) return@mapNotNull null
            val note = j.str("JourneyNote").orEmpty(); val f = j.all("VehicleFeatureRef").mapNotNull { it.text() }
            Departure(l, to, time, plan, live != null && status != "noReport", status == "cancelled", platform(c), if (l.mode.heavy && note.length in 3..6) note else "", c.yes("VehicleAtStop") && l.mode.rail, if ("longTrain" in f) true else if ("shortTrain" in f) false else null, v.str("MonitoringRef")?.trimEnd(':')?.substringAfterLast(':'), j["TrainNumbers"].str("TrainNumberRef") ?: j["FramedVehicleJourneyRef"].str("DatedVehicleJourneyRef"), zone)
        }.distinctBy { listOf(it.line.id, it.toward, it.time / 1000, it.mission, it.quay) }.sortedBy { it.time }
    }

    private fun platform(c: JsonElement?) = (c.str("DeparturePlatformName") ?: c.str("ArrivalPlatformName"))?.takeIf { !it.equals("unknown", true) && it.length <= 4 }
    private fun tidy(s: String) = Words.town(s.replace(" - Quai ", " · Quai ")).first

    // --- Véhicules d'une ligne

    class Run(val id: String, val line: Line, val toward: String, val mission: String, val number: String, val long: Boolean?, val calls: List<Call>, /** Premier arrêt encore à venir. */ val next: Int, val cancelled: Boolean, /** Son tracé, quand le service le donne. */ val path: List<Pt> = emptyList(), val live: Boolean = true)

    suspend fun runs(line: String, stops: (String?) -> StopIndex.Row?, ttl: Long = 25_000): List<Run> = readRuns(ask("véhicules", "estimated-timetable?" + Http.q("LineRef" to "STIF:Line::$line:"), ttl, 20_000), line, stops, System.currentTimeMillis())

    fun readRuns(r: JsonElement, lineId: String, stops: (String?) -> StopIndex.Row?, now: Long): List<Run> {
        val l = Book[lineId] ?: return emptyList()
        return r["Siri"]["ServiceDelivery"].all("EstimatedTimetableDelivery").flatMap { it.all("EstimatedJourneyVersionFrame") }.flatMap { it.all("EstimatedVehicleJourney") }.mapNotNull { j ->
            var gone = 0; var off = 0
            fun call(c: JsonElement, past: Boolean): Pair<Int, Call>? {
                val s = stops(c.str("StopPointRef")); val name = Words.town(c.str("StopPointName") ?: s?.name).first
                val arr = Times.iso(c.str("ActualArrivalTime")) ?: Times.iso(c.str("ExpectedArrivalTime")); val dep = Times.iso(c.str("ActualDepartureTime")) ?: Times.iso(c.str("ExpectedDepartureTime")); val pa = Times.iso(c.str("AimedArrivalTime")); val pd = Times.iso(c.str("AimedDepartureTime"))
                if (s == null || arr == null && dep == null && pa == null && pd == null) return null
                val states = listOfNotNull(c.str("ArrivalStatus"), c.str("DepartureStatus")); val skipped = states.isNotEmpty() && states.all { it.equals("cancelled", true) }
                if (past) gone++; if (skipped) off++
                return (c.int("Order") ?: -1) to Call(name.ifEmpty { s.name }, s.pt.lat, s.pt.lon, s.zone, c.str("StopPointRef")?.trimEnd(':')?.substringAfterLast(':'), arr ?: pa, dep ?: pd, pa, pd, platform(c), skipped)
            }
            val past = j["RecordedCalls"].all("RecordedCall").mapNotNull { call(it, true) }; val soon = j["EstimatedCalls"].all("EstimatedCall").mapNotNull { call(it, false) }
            fun time(c: Call) = c.dep ?: c.arr ?: 0L
            val calls = (past + soon).sortedWith(compareBy({ time(it.second) }, { it.first })).map { it.second }; if (calls.isEmpty()) return@mapNotNull null
            val next = calls.indexOfFirst { !it.skipped && maxOf(it.dep ?: 0, it.arr ?: 0) > now - 15_000 }; val note = j.str("JourneyNote").orEmpty(); val f = j.all("VehicleFeatureRef").mapNotNull { it.text() }
            val number = j["TrainNumbers"].str("TrainNumberRef") ?: j.str("VehicleJourneyName") ?: ""
            Run(j.str("DatedVehicleJourneyRef") ?: "$number@${time(calls[0])}", l, tidy(j.str("DestinationName") ?: calls.last().name), if (l.mode.heavy && note.length in 3..6) note else "", number, if ("longTrain" in f) true else if ("shortTrain" in f) false else null, calls, next, off == calls.size)
        }
    }

    // --- Trafic de tout le réseau

    /** @param by les messages de chaque ligne, le plus grave d'abord. @param open lus dans le service ouvert, sans clé. */
    class Traffic(val at: Long, val by: Map<String, List<Alert>>, val open: Boolean = false)

    suspend fun traffic(ttl: Long = 60_000): Traffic = readTraffic(ask("trafic", "disruptions_bulk/disruptions/v2", ttl, 25_000))

    fun readTraffic(r: JsonElement): Traffic {
        val whole = HashMap<String, MutableSet<String>>(); val part = HashMap<String, MutableMap<String, MutableSet<String>>>()
        for (l in r.all("lines")) {
            val id = Book.id(l.str("id")) ?: continue
            for (o in l.all("impactedObjects")) for (d in o.all("disruptionIds")) { val k = d.text() ?: continue; if (o.str("type") == "line") whole.getOrPut(k) { HashSet() } += id else part.getOrPut(k) { HashMap() }.getOrPut(id) { LinkedHashSet() } += o.str("name").orEmpty() }
        }
        val by = HashMap<String, MutableList<Alert>>()
        for (d in r.all("disruptions")) {
            val id = d.str("id") ?: continue; val title = Words.fromHtml(d.str("title").orEmpty()); val text = Words.fromHtml(d.str("message").orEmpty()); val works = d.str("cause") == "TRAVAUX"; val short = d.str("shortMessage").orEmpty()
            val periods = Dated.periods(title, text, d.all("applicationPeriods").map { listOf(Times.navitia(it.str("begin")) ?: 0L, Times.navitia(it.str("end")) ?: Long.MAX_VALUE) })
            val lift = isLift(title)
            // Un arrêt fermé ne coupe pas une ligne : la gravité d'un message local ne dépasse pas « perturbé ».
            fun level(all: Boolean) = when { lift -> Level.LIFT; isLighter(title) -> Level.INFO; d.str("severity") == "BLOQUANTE" && all && !works -> Level.BLOCKED; works -> Level.WORKS; d.str("severity") == "INFORMATION" || d.str("cause") == "INFORMATION" -> Level.INFO; else -> Level.DISTURBED }
            for (l in whole[id].orEmpty()) by.getOrPut(l) { ArrayList() } += Alert(id, title.ifEmpty { short }, text, level(true), periods, listOf(l), true, updated = Times.navitia(d.str("lastUpdate")) ?: 0)
            for ((l, names) in part[id].orEmpty()) if (l !in whole[id].orEmpty()) by.getOrPut(l) { ArrayList() } += Alert(id, title.ifEmpty { short }, text, level(false), periods, listOf(l), false, names.filter { it.isNotEmpty() }.distinct(), Times.navitia(d.str("lastUpdate")) ?: 0)
        }
        by.values.forEach { l -> l.sortWith(compareBy<Alert>({ it.level.ordinal }, { !it.whole }, { it.periods.minOfOrNull { p -> p[0] } ?: 0L })) }
        return Traffic(System.currentTimeMillis(), by)
    }

    companion object {
        /** Des horaires de vacances ne sont pas une panne : on le dit, sans alarmer. */
        fun isLighter(title: String) = Words.plain(title).let { t -> listOf("adaptation de l offre", "reduction de l offre", "trafic allege", "offre de transport", "frequence desserte", "horaires modifies").any { it in t } }
        fun isLift(title: String) = Words.plain(title).let { ("ascenseur" in it || "escalier mecanique" in it || "escalator" in it) }
    }
}
