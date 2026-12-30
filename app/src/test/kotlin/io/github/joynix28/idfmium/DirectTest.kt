// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Le temps réel lu chez les réseaux : les bonnes courses, les bonnes minutes, et rien d'inventé. */
class DirectTest {
    @After fun clean() { Http.carrier = null; Direct.table = { emptyList() }; Http.forget() }

    // --- Un petit écrivain de protobuf, pour fabriquer des flux
    private class W { val o = ByteArrayOutputStream()
        fun v(x: Long): W { var r = x; while (true) { val b = (r and 0x7F).toInt(); r = r ushr 7; if (r == 0L) { o.write(b); return this }; o.write(b or 0x80) } }
        fun n(f: Int, x: Long) = v((f shl 3).toLong()).v(x); fun b(f: Int, x: ByteArray) = v((f shl 3 or 2).toLong()).v(x.size.toLong()).also { o.write(x) }; fun s(f: Int, x: String) = b(f, x.toByteArray()); val out get() = o.toByteArray() }
    private fun event(time: Long?, late: Int?) = W().also { w -> late?.let { w.n(1, it.toLong()) }; time?.let { w.n(2, it / 1000) } }.out
    private fun stop(id: String, time: Long?, late: Int?, how: Int = 0) = W().s(4, id).also { w -> if (time != null || late != null) w.b(3, event(time, late)); if (how > 0) w.n(5, how.toLong()) }.out
    private fun trip(id: String, line: String, vararg stops: ByteArray, how: Int = 0, day: String? = null) = W().b(1, W().s(1, id).also { w -> day?.let { w.s(3, it) }; if (how > 0) w.n(4, how.toLong()) }.s(5, line).out).also { w -> stops.forEach { w.b(2, it) } }.out
    private fun feed(stamp: Long, vararg trips: ByteArray) = W().b(1, W().s(1, "2.0").n(3, stamp / 1000).out).also { w -> trips.forEachIndexed { i, t -> w.b(2, W().s(1, "$i").b(3, t).out) } }.out

    private val now = System.currentTimeMillis() / 60_000 * 60_000; private val day = java.time.LocalDate.now(PARIS).toString().replace("-", "")
    private fun row(trip: String, line: String, stop: String, at: Long, live: Boolean = false) = parse("""{"place":{"name":"Gare","stopId":"fr-ville_$stop","lat":43.6,"lon":3.88,"departure":"${Times.toIso(at)}","scheduledDeparture":"${Times.toIso(at)}"},"mode":"BUS","realTime":$live,"headsign":"Centre","routeId":"fr-ville_$line","tripId":"${day}_08:00_fr-ville_$trip","routeShortName":"$line","agencyName":"Ville"}""")
    private fun serve(b: ByteArray, kind: Direct.Kind = Direct.Kind.RT) { val source = listOf(Direct.Source("ville", "", kind, "https://exemple.test/${System.nanoTime()}", Pt(43.6, 3.88))); Direct.table = { source }; Http.carrier = { _, _, _ -> 200 to String(b, Charsets.ISO_8859_1) } }
    private fun time(e: kotlinx.serialization.json.JsonElement) = Times.iso(e["place"].str("departure"))

    @Test fun a_trip_found_by_its_number_takes_its_live_time() = runBlocking {
        serve(feed(now, trip("T1", "3", stop("A", now + 300_000, 120), stop("B", now + 600_000, 120))))
        val r = Direct.stops(listOf(row("T1", "3", "B", now + 480_000), row("T2", "3", "B", now + 900_000)))
        assertEquals(now + 600_000, time(r[0])); assertTrue(r[0].yes("realTime")); assertEquals(now + 900_000, time(r[1])); assertFalse("rien n'est su de la seconde", r[1].yes("realTime"))
    }

    @Test fun line_stop_and_planned_minute_are_enough() = runBlocking {
        serve(feed(now, trip("autre-numéro", "3", stop("B", now + 600_000, 180))))
        val r = Direct.stops(listOf(row("T1", "3", "B", now + 420_000), row("T1", "4", "B", now + 420_000)))
        assertEquals(now + 600_000, time(r[0])); assertFalse("une autre ligne n'est pas concernée", r[1].yes("realTime"))
    }

    @Test fun two_trips_at_the_same_minute_stay_apart() = runBlocking {
        serve(feed(now, trip("x", "3", stop("B", now + 600_000, 180)), trip("y", "3", stop("B", now + 480_000, 60))))
        assertFalse(Direct.stops(listOf(row("T1", "3", "B", now + 420_000))).single().yes("realTime"))
    }

    @Test fun cancelled_skipped_gone_unknown() = runBlocking {
        serve(feed(now, trip("S", "3", how = 3), trip("K", "3", stop("B", null, null, how = 1)), trip("P", "3", stop("C", now + 900_000, 0)), trip("N", "3", stop("B", null, null, how = 2))))
        val r = Direct.stops(listOf(row("S", "3", "B", now + 420_000), row("K", "3", "B", now + 420_000), row("P", "3", "B", now + 420_000), row("N", "3", "B", now + 420_000)))
        assertEquals("celui qui est déjà passé disparaît", 3, r.size); assertTrue(r[0].yes("cancelled")); assertTrue(r[1]["place"].yes("cancelled")); assertFalse(r[2].yes("realTime")) }

    @Test fun a_frozen_feed_says_nothing() = runBlocking {
        serve(feed(now - 1_200_000, trip("T1", "3", stop("B", now + 600_000, 180)))); assertFalse(Direct.stops(listOf(row("T1", "3", "B", now + 420_000))).single().yes("realTime")) }

    @Test fun another_day_is_another_trip() = runBlocking {
        serve(feed(now, trip("T1", "3", stop("B", now + 600_000, 180), day = "20200101"))); assertFalse(Direct.stops(listOf(row("T1", "3", "B", now + 420_000))).single().yes("realTime")) }

    @Test fun delays_carry_over_and_a_lost_connection_shows() = runBlocking {
        fun call(id: String, a: Long, dep: Boolean = true) = """{"name":"$id","stopId":"fr-ville_$id","lat":43.6,"lon":3.88,"arrival":"${Times.toIso(a)}","scheduledArrival":"${Times.toIso(a)}"${if (dep) ""","departure":"${Times.toIso(a)}","scheduledDeparture":"${Times.toIso(a)}"""" else ""}}"""
        fun leg(t: String, l: String, a: Long, b: Long, mid: String) = """{"mode":"BUS","from":${call("A$l", a)},"to":${call("D$l", b, false)},"startTime":"${Times.toIso(a)}","endTime":"${Times.toIso(b)}","realTime":false,"routeId":"fr-ville_$l","tripId":"${day}_08:00_fr-ville_$t","routeShortName":"$l","agencyName":"Ville","headsign":"X","intermediateStops":[$mid],"legGeometry":{"points":"","precision":6}}"""
        val it = parse("""{"legs":[${leg("T1", "3", now + 300_000, now + 900_000, call("M", now + 600_000))},{"mode":"WALK","from":{"name":"D","lat":43.6,"lon":3.88},"to":{"name":"A","lat":43.6,"lon":3.88},"startTime":"${Times.toIso(now + 900_000)}","endTime":"${Times.toIso(now + 1_020_000)}","legGeometry":{"points":"","precision":6}},${leg("T2", "4", now + 1_080_000, now + 1_500_000, call("N", now + 1_200_000))}]}""")
        serve(feed(now, trip("T1", "3", stop("A3", now + 540_000, 240))))
        val j = Open.journey(Direct.plans(listOf(it)).single(), null, null)!!.settled(); val l = j.legs
        assertEquals("quatre minutes de retard au départ", now + 540_000, l[0].start); assertEquals("au milieu aussi", now + 840_000, l[0].calls[1].dep); assertEquals("et à l'arrivée", now + 1_140_000, l[0].end); assertTrue(l[0].live)
        assertEquals("la marche suit", now + 1_140_000, l[1].start); assertTrue("le second bus part sans nous", j.broken); assertFalse(l[2].live)
    }

    @Test fun siri_grenoble_and_marseille_read_alike() = runBlocking {
        val x = """<S:Envelope xmlns:S="s"><S:Body><siri:EstimatedVehicleJourney xmlns:siri="i"><LineRef>VILLE:Line:3:LOC</LineRef><DatedVehicleJourneyRef>VILLE:ServiceJourney:155:LOC</DatedVehicleJourneyRef><Monitored>true</Monitored><EstimatedCalls><EstimatedCall><StopPointRef>B</StopPointRef><AimedDepartureTime>${Times.toIso(now + 420_000)}</AimedDepartureTime><ExpectedDepartureTime>${Times.toIso(now + 600_000)}</ExpectedDepartureTime></EstimatedCall></EstimatedCalls></siri:EstimatedVehicleJourney></S:Body></S:Envelope>"""
        serve(x.toByteArray(), Direct.Kind.ET); assertEquals(now + 600_000, time(Direct.stops(listOf(row("VILLE:VehicleJourney:155", "VILLE:Line:3", "B", now + 420_000))).single()))
        val zero = java.time.LocalDate.now(PARIS).atStartOfDay(PARIS).toInstant().toEpochMilli() / 1000; val s = now / 1000 - zero
        serve("""[{"times":[{"stopId":"SEM:B","scheduledDeparture":${s + 420},"realtimeDeparture":${s + 600},"departureDelay":180,"realtime":true,"realtimeState":"UPDATED","serviceDay":$zero,"tripId":"SEM:77"}]}]""".toByteArray(), Direct.Kind.OTP); assertEquals(now + 600_000, time(Direct.stops(listOf(row("77", "C", "B", now + 420_000))).single()))
        serve("""{"stop_id":"B","departures":[{"id":"q","route_id":"M1","AimedDepartureTime":"${Times.toIso(now + 420_000)}","ExpectedDepartureTime":"${Times.toIso(now + 600_000)}"},{"id":"r","route_id":"M1","AimedDepartureTime":"${Times.toIso(now + 900_000)}","ExpectedDepartureTime":null}]}""".toByteArray(), Direct.Kind.RTM)
        val r = Direct.stops(listOf(row("n-importe", "M1", "B", now + 420_000), row("autre", "M1", "B", now + 900_000))); assertEquals(now + 600_000, time(r[0])); assertFalse("sans heure annoncée, l'horaire prévu", r[1].yes("realTime"))
    }

    @Test fun a_line_published_twice_shows_once() {
        val a = Tint.fallback(Mode.BUS); fun d(feed: String, l: String, min: Int, live: Boolean = false, to: String = "Gare") = Departure(Line("fr-${feed}_$l", l, Mode.BUS, a, -1, "TBM"), to, now + min * 60_000L + if (live) 60_000 else 0, now + min * 60_000L, live)
        val r = Open.single(listOf(d("ville", "4", 2, true), d("region", "4", 2), d("ville", "4", 12, true), d("region", "4", 12), d("region", "9", 5), d("ville", "4", 7, to = "Lac")))
        assertEquals(listOf("fr-ville_4", "fr-ville_4", "fr-region_9", "fr-ville_4"), r.map { it.line.id }) }

    @Test fun a_portuguese_train_keeps_its_number_when_its_timetable_changes() = runBlocking { assertEquals("18818", Direct.core("[76XA2][N18KL]18818_20260516")); assertEquals("18818", Direct.core("18818_20261213")); assertEquals("002_0_1_0800_0829_1_UNE_046", Direct.core("op1_002_0_1_0800_0829_1_UNE_046")); assertEquals("M04-1-018-A-U-08h15-Cascais", Direct.core("[KASW2][HF16N]M04-1-018-A-U-08h15-Cascais"))
        // Le chemin de fer ne donne que le retard du train, sans heure, avec d'autres numéros d'arrêt.
        serve(feed(now, trip("[76XA2][N18KL]18818_20260516", "", stop("234295", null, 240), stop("519110", null, 240))), Direct.Kind.EST)
        val r = Direct.stops(listOf(row("18818_20261213", "s", "94-61093", now + 480_000))).single(); assertTrue(r.yes("realTime")); assertEquals(now + 720_000, time(r)) }

    @Test fun a_guess_far_too_early_is_not_believed() = runBlocking { val m = 60_000L
        serve(feed(now, trip("loin", "", stop("Y", now + 2 * m, -90), stop("Z", now + 14 * m, -600)), trip("pres", "", stop("Z", now + 2 * m, -120)), trip("tard", "", stop("Y", now + m, 200), stop("Z", now + 14 * m, 240)), trip("muet", "", stop("Y", now - 25 * m, 60), stop("Z", now - 12 * m, 60)), trip("perdu", "", stop("Z", now + 5 * m, -2700))), Direct.Kind.EST)
        fun late(e: kotlinx.serialization.json.JsonElement, plan: Long) = if (e.yes("realTime")) (time(e)!! - plan) / 1000 else null
        val r = Direct.stops(listOf(row("loin", "3", "B", now + 24 * m), row("pres", "3", "B", now + 4 * m), row("tard", "3", "B", now + 10 * m), row("muet", "3", "B", now + 5 * m), row("perdu", "3", "B", now + 50 * m)))
        assertEquals("dix minutes d'avance dans un quart d'heure : le conducteur attendra", 0L, late(r[0], now + 24 * m)); assertEquals("deux minutes d'avance, et il arrive", -120L, late(r[1], now + 4 * m)); assertEquals(240L, late(r[2], now + 10 * m)); assertNull("plus de nouvelles", late(r[3], now + 5 * m)); assertNull("quarante-cinq minutes d'avance : une erreur", late(r[4], now + 50 * m)) }

    @Test fun in_brussels_the_next_two_take_the_place_of_the_timetable() = runBlocking { val m = 60_000L
        assertEquals("celui de 0 est passé, celui de 10 a six minutes de retard, puis le suivant", listOf(0L, 16 * m, 23 * m, null), Direct.pair(listOf(0L, 10 * m, 20 * m, 30 * m), listOf(16 * m, 23 * m)))
        assertEquals("deux véhicules qui se suivent", listOf(10 * m, 11 * m, null), Direct.pair(listOf(5 * m, 13 * m, 21 * m), listOf(10 * m, 11 * m)))
        fun at(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(PARIS).toOffsetDateTime().toString()
        serve("""{"results":[{"pointid":"B","lineid":"3","passingtimes":"[{\"destination\":{\"fr\":\"NORD\"},\"expectedArrivalTime\":\"${at(now + 6 * m + 300)}\",\"lineId\":\"3\"},{\"destination\":{\"fr\":\"NORD\"},\"expectedArrivalTime\":\"${at(now + 14 * m)}\",\"lineId\":\"3\"}]"}]}""".toByteArray(), Direct.Kind.STIB)
        val r = Direct.stops(listOf(row("a", "3", "B", now - 12 * m), row("b", "3", "B", now + 3 * m), row("c", "3", "B", now + 13 * m), row("d", "3", "B", now + 23 * m), row("e", "4", "B", now + 5 * m)))
        assertEquals("celui qui est déjà passé disparaît", 4, r.size); assertEquals(now + 6 * m, time(r[0])!! / m * m); assertTrue(r[0].yes("realTime")); assertEquals(now + 14 * m, time(r[1])); assertFalse(r[2].yes("realTime")); assertFalse("une autre ligne", r[3].yes("realTime")) }

    @Test fun where_a_bus_is_tells_how_late_it_is() = runBlocking { val m = 60_000L; val a = Pt(50.45, 4.0); fun p(i: Int) = Geo.move(a, 90.0, i * 1_000.0)
        val plan = (0..4).map { Direct.Planned("S$it", p(it), now + (it * 4 - 8) * m, now + (it * 4 - 8) * m) }
        // Selon la fiche il devrait quitter S2 ; il est à mi-chemin entre S1 et S2 : deux minutes de retard.
        fun car(stop: String, rank: Int, at: Pt, held: Boolean = false) = Direct.Car("T", null, stop, rank, held, at, now)
        val t = Direct.follow(car("S2", 2, Geo.move(a, 90.0, 1_500.0)), plan)!!; assertEquals(listOf("S2", "S3", "S4"), t.stops.map { it.id }); assertEquals(2.0 * m, t.stops[1].late!!.toDouble(), 3_000.0)
        assertEquals("à l'arrêt, porte ouverte", 4 * m, Direct.follow(car("S1", 1, p(1), true), plan)!!.stops[0].late)
        assertEquals("en avance de deux minutes : cru tout près, pas plus loin", listOf(-2L, 0L), Direct.follow(car("S3", 3, Geo.move(a, 90.0, 2_500.0)), plan)!!.stops.map { Math.round(it.late!! / 60_000.0) })
        assertEquals("au terminus, il attend son heure", 0L, Direct.follow(car("S0", 0, p(0)), plan.map { Direct.Planned(it.id, it.pt, it.arr!! + 20 * m, it.dep!! + 20 * m) })!!.stops[0].late); assertEquals("un arrêt renuméroté se retrouve à son rang", "S1", Direct.follow(car("ailleurs", 1, p(1)), plan)!!.stops[0].id); assertEquals("douze minutes d'avance : il attend l'heure de sa prochaine course", listOf(0L, 0L), Direct.follow(car("S3", 3, p(3)), plan.map { Direct.Planned(it.id, it.pt, it.arr!! + 12 * m, it.dep!! + 12 * m) })!!.stops.take(2).map { it.late })
        assertNull("un véhicule qui n'est pas sur sa route", Direct.follow(car("ailleurs", 1, Geo.move(a, 0.0, 9_000.0)), plan))
        assertEquals("annoncé vers le second arrêt, il attend encore au terminus", listOf("S0", 0L), Direct.follow(car("S1", 1, Geo.move(a, 90.0, 30.0)), plan.map { Direct.Planned(it.id, it.pt, it.arr!! + 13 * m, it.dep!! + 13 * m) })!!.stops[0].let { listOf(it.id, it.late) }) }
}
