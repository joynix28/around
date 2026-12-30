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

    /** À Bruxelles, des heures sans un mot de retard, et rien sur le terminus : l'heure prévue y est déjà passée, mais le bus n'y est pas. */
    @Test fun a_late_bus_is_late_at_its_terminus_too() = runBlocking {
        fun call(id: String, a: Long) = """{"name":"$id","stopId":"fr-ville_$id","lat":43.6,"lon":3.88,"arrival":"${Times.toIso(a)}","scheduledArrival":"${Times.toIso(a)}","departure":"${Times.toIso(a)}","scheduledDeparture":"${Times.toIso(a)}"}"""
        val leg = parse("""{"mode":"BUS","from":${call("P", now + 300_000)},"to":${call("R", now + 900_000)},"startTime":"${Times.toIso(now + 300_000)}","endTime":"${Times.toIso(now + 900_000)}","realTime":false,"routeId":"fr-ville_7","tripId":"${day}_08:00_fr-ville_77","routeShortName":"7","headsign":"X","intermediateStops":[${call("Q", now + 600_000)}]}""")
        serve(feed(now, trip("77", "7", stop("P", now + 840_000, null), stop("Q", now + 1_140_000, null)))); val r = Direct.legs(listOf(leg)).single()
        assertEquals(now + 1_140_000, Times.iso(r.all("intermediateStops").single().str("arrival"))); assertEquals("neuf minutes de retard jusqu'au bout", now + 1_440_000, Times.iso(r["to"].str("arrival"))); assertEquals(now + 1_440_000, Times.iso(r.str("endTime"))) }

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

    /** À Cascais, l'autorité dit aussi dans combien de temps le bus reviendrait aux arrêts qu'il a passés. */
    @Test fun a_bus_does_not_come_back_to_the_stops_behind_it() = runBlocking { val m = 60_000L; val plan = listOf("P" to -15L, "Q" to -10L, "R" to -2L, "S" to 1L, "T" to 6L); val told = listOf(20L, 12L, 1L, 3L, 8L)
        serve(feed(now, trip("c", "7", *plan.zip(told) { (n, p), t -> stop(n, now + t * m, ((t - p) * 60).toInt()) }.toTypedArray())), Direct.Kind.EST)
        assertNotEquals("il est passé en P, il n'y revient pas dans vingt minutes", now + 20 * m, time(Direct.stops(listOf(row("c", "7", "P", now - 15 * m))).firstOrNull() ?: parse("{}")))
        assertEquals("en S, dans trois minutes", now + 3 * m, time(Direct.stops(listOf(row("c", "7", "S", now + m))).single()))
        fun call(n: String, t: Long) = """{"name":"$n","stopId":"fr-ville_$n","lat":43.6,"lon":3.88,"arrival":"${Times.toIso(now + t * m)}","scheduledArrival":"${Times.toIso(now + t * m)}","departure":"${Times.toIso(now + t * m)}","scheduledDeparture":"${Times.toIso(now + t * m)}"}"""
        fun leg(l: List<Pair<String, Long>>) = parse("""{"mode":"BUS","from":${call(l[0].first, l[0].second)},"to":${call(l.last().first, l.last().second)},"startTime":"${Times.toIso(now + l[0].second * m)}","endTime":"${Times.toIso(now + l.last().second * m)}","realTime":false,"routeId":"fr-ville_7","tripId":"${day}_08:00_fr-ville_c","routeShortName":"7","headsign":"X","intermediateStops":[${l.drop(1).dropLast(1).joinToString { (n, t) -> call(n, t) }}]}""")
        // Une boucle : il repasse en Q puis en P au retour. Ce que l'on dit du retour ne vaut pas pour l'aller.
        serve(feed(now, trip("c", "7", stop("Q", now + 2 * m, -120), stop("P", now + 6 * m, -120))), Direct.Kind.EST)
        val o = Direct.legs(listOf(leg(listOf("P" to -40L, "Q" to -35L, "R" to -20L, "Q" to 4L, "P" to 8L)))).single(); assertEquals(2L, (Times.iso(o.all("intermediateStops").last().str("arrival"))!! - now) / m); assertEquals("deux minutes d'avance : il attendra son heure au terminus, et n'y arrive pas dans quarante minutes", 8L, (Times.iso(o["to"].str("arrival"))!! - now) / m)
        serve(feed(now, trip("c", "7", *plan.zip(told) { (n, p), t -> stop(n, now + t * m, ((t - p) * 60).toInt()) }.toTypedArray())), Direct.Kind.EST)
        val r = Direct.legs(listOf(leg(plan))).single(); assertEquals(listOf(1L, 3L), r.all("intermediateStops").drop(1).map { (Times.iso(it.str("arrival"))!! - now) / m }); assertEquals("huit minutes jusqu'au bout, et non vingt", 8L, (Times.iso(r["to"].str("arrival"))!! - now) / m) }

    @Test fun when_only_the_next_two_are_told_they_take_the_place_of_the_timetable() = runBlocking { val m = 60_000L
        assertEquals("celui de 0 est passé, celui de 10 a six minutes de retard, puis le suivant", listOf(0L, 16 * m, 23 * m, null), Direct.pair(listOf(0L, 10 * m, 20 * m, 30 * m), listOf(16 * m, 23 * m)))
        assertEquals("deux véhicules qui se suivent", listOf(10 * m, 11 * m, null), Direct.pair(listOf(5 * m, 13 * m, 21 * m), listOf(10 * m, 11 * m)))
        fun at(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(PARIS).toOffsetDateTime().toString()
        fun next(t: Long) = """{"idarret":"B","nomcourtligne":"3","depart":"${at(t)}","destination":"NORD"}"""
        serve("""{"results":[${next(now + 6 * m + 300)},${next(now + 14 * m)}]}""".toByteArray(), Direct.Kind.STAR)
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

    @Test fun a_bus_is_known_by_its_stop_and_its_terminus_when_its_number_says_nothing() = runBlocking { val m = 60_000L
        assertEquals("0355", Direct.nu("NAVINEO:StopPoint:BP:0355:LOC")); assertEquals("53152", Direct.nu("FR:01344:ZE:53152:RUBIS")); assertEquals("arrgark", Direct.nu("arrgark")); assertTrue(Direct.alike("NAVINEO:Line::197:LOC", "197-28453")); assertTrue(Direct.alike("46", "EXT46")); assertTrue(Direct.alike("4", "04")); assertTrue(Direct.alike("T1_UM", "T1")); assertFalse("la 7 n'est pas la 197", Direct.alike("7", "197")); assertFalse(Direct.alike("97", "197"))
        fun to(e: kotlinx.serialization.json.JsonElement, end: String, way: String = "0") = kotlinx.serialization.json.JsonObject((e as kotlinx.serialization.json.JsonObject) + mapOf("tripTo" to parse("""{"stopId":"fr-ville_$end"}"""), "directionId" to kotlinx.serialization.json.JsonPrimitive(way)))
        fun s(id: String, t: Long) = stop("NAV:StopPoint:BP:$id:LOC", t, null)
        serve(feed(now, trip("NAV:VehicleJourney::1:LOC", "NAV:Line::197:LOC", s("0300", now - 2 * m), s("0355", now + 6 * m), s("0999", now + 20 * m)), trip("NAV:VehicleJourney::2:LOC", "NAV:Line::8:LOC", s("0355", now + 9 * m), s("0777", now + 15 * m))), Direct.Kind.PAIR)
        val l = listOf(to(row("a", "197-28", "0355", now + 4 * m), "0999"), to(row("b", "197-28", "0355", now + 34 * m), "0999"), to(row("c", "3-28", "0355", now + 5 * m), "0111"), to(row("d", "8-28", "0355", now + 8 * m), "0666")); val r = Direct.stops(l)
        assertEquals(now + 6 * m, time(r[0])); assertTrue(r[0].yes("realTime")); assertNotNull("un seul départ possible : son retard est sûr", r[0]["place"].str("scheduledDeparture")); assertFalse("le suivant n'est pas suivi, et reste prévu", r[1].yes("realTime")); assertFalse("un autre terminus", r[2].yes("realTime"))
        assertEquals("un terminus déplacé : la ligne suffit, elle ne va que dans un sens ici", now + 9 * m, time(r[3])); assertTrue(r[3].yes("realTime"))
        // Toutes les six minutes, on ne sait plus lequel c'est : l'heure est juste, le retard ne se dit pas.
        val q = Direct.stops(listOf(to(row("e", "197-28", "0355", now + 3 * m), "0999"), to(row("f", "197-28", "0355", now + 9 * m), "0999"))); val live = q.single { it.yes("realTime") }; assertEquals(now + 6 * m, time(live)); assertNull(live["place"].str("scheduledDeparture")) }

    /** Le réseau, et la fiche de chaque course chez Transitous. */
    private fun both(b: ByteArray, sheets: Map<String, String>, kind: Direct.Kind = Direct.Kind.RT, cut: String = "") { val source = listOf(Direct.Source("ville", "", kind, "https://exemple.test/${System.nanoTime()}", Pt(43.6, 3.88), cut)); Direct.table = { source }
        Http.carrier = { url, _, _ -> if ("/trip" in url) (sheets.entries.firstOrNull { it.key in java.net.URLDecoder.decode(url, "UTF-8") }?.let { 200 to it.value } ?: (404 to "")) else 200 to String(b, Charsets.ISO_8859_1) } }
    private fun sheet(full: String, vararg stops: Pair<String, Long>): String { fun c(p: Pair<String, Long>) = """{"name":"${p.first}","stopId":"fr-ville_${p.first}","lat":43.6,"lon":3.88,"scheduledArrival":"${Times.toIso(p.second)}","scheduledDeparture":"${Times.toIso(p.second)}"}"""
        return """{"legs":[{"mode":"BUS","tripId":"$full","from":${c(stops.first())},"to":${c(stops.last())},"intermediateStops":[${stops.drop(1).dropLast(1).joinToString(",") { c(it) }}]}]}""" }
    private fun ranked(rank: Int, time: Long) = W().n(1, rank.toLong()).b(3, event(time, null)).out

    @Test fun the_sheet_gives_what_the_network_leaves_out() = runBlocking { val m = 60_000L; val full = "${day}_08:00_fr-ville_"
        val plan = arrayOf("A" to now - 6 * m, "B" to now - 2 * m, "C" to now + 4 * m, "D" to now + 9 * m)
        // Cordoue : le rang des arrêts, sans leur numéro. Une autre course, à son départ, montre que le premier est le un.
        val other = trip("T0", "9", ranked(1, now + 20 * m), ranked(7, now + 40 * m))
        both(feed(now, trip("T1", "3", ranked(2, now + m), ranked(4, now + 13 * m)), other), mapOf(full + "T1" to sheet(full + "T1", *plan)))
        val a = Direct.stops(listOf(row("T1", "3", "C", now + 4 * m))).single(); assertTrue(a.yes("realTime")); assertEquals("trois minutes de retard au deuxième arrêt, encore trois au suivant", now + 7 * m, time(a)); Http.forget()
        assertEquals("et quatre au terminus", now + 13 * m, time(Direct.stops(listOf(row("T1", "3", "D", now + 9 * m))).single()))
        // Alternéo : le prochain arrêt seulement, et rien de son retard.
        both(feed(now, trip("T2", "3", stop("B", now + 3 * m, null))), mapOf(full + "T2" to sheet(full + "T2", *plan))); val b = Direct.stops(listOf(row("T2", "3", "D", now + 9 * m))).single(); assertTrue(b.yes("realTime")); assertEquals(now + 14 * m, time(b))
        // Un ou zéro, on ne sait pas : un rang qui pourrait tomber à côté ne sert pas. Ni celui qui dépasse la fiche.
        both(feed(now, trip("T3", "3", ranked(2, now + m), ranked(3, now + 5 * m))), mapOf(full + "T3" to sheet(full + "T3", *plan))); assertFalse(Direct.stops(listOf(row("T3", "3", "D", now + 9 * m))).single().yes("realTime"))
        both(feed(now, trip("T4", "3", ranked(2, now + m), ranked(5, now + 5 * m)), other), mapOf(full + "T4" to sheet(full + "T4", *plan))); assertFalse(Direct.stops(listOf(row("T4", "3", "D", now + 9 * m))).single().yes("realTime")) }

    @Test fun a_copied_timetable_is_not_live() = runBlocking { val m = 60_000L
        serve(feed(now, trip("copie", "3", stop("B", now + 7 * m, null)), trip("suivi", "3", stop("B", now + 9 * m, 0)), trip("retard", "3", stop("B", now + 12 * m + 20_000, null))))
        val r = Direct.stops(listOf(row("copie", "3", "B", now + 7 * m), row("suivi", "3", "B", now + 9 * m), row("retard", "3", "B", now + 11 * m)))
        assertFalse("l'heure prévue, recopiée à la seconde", r[0].yes("realTime")); assertTrue("à l'heure, et le réseau le dit", r[1].yes("realTime")); assertTrue(r[2].yes("realTime")); assertEquals(now + 12 * m + 20_000, time(r[2])) }

    @Test fun a_number_is_compared_by_its_end_when_the_rest_changes() = runBlocking { val m = 60_000L; val f = feed(now, trip("LMMJV VAC RENTREE 2025C213656", "1", stop("B", now + 9 * m, 120)), trip("LMMJV VAC RENTREE 2025C213657", "1", stop("B", now + 19 * m, 60)))
        assertEquals("64036", Direct.core("64036{3_48}-Sept 2026", "debut")); assertEquals("sans chiffres au bout, le numéro entier", "V1-T", Direct.core("V1:T", "fin"))
        serve(f); assertFalse(Direct.stops(listOf(row("213656", "53", "B", now + 7 * m))).single().yes("realTime")); both(f, emptyMap(), cut = "fin"); val r = Direct.stops(listOf(row("213656", "53", "B", now + 7 * m), row("213658", "53", "B", now + 7 * m))); assertEquals(now + 9 * m, time(r[0])); assertTrue(r[0].yes("realTime")); assertFalse(r[1].yes("realTime")) }

    @Test fun a_metro_that_only_announces_departures_is_known_by_the_stop_before_its_terminus() = runBlocking { val m = 60_000L; val full = "${day}_08:00_fr-ville_"
        fun to(e: kotlinx.serialization.json.JsonElement, end: String, way: String) = kotlinx.serialization.json.JsonObject((e as kotlinx.serialization.json.JsonObject) + mapOf("tripTo" to parse("""{"stopId":"fr-ville_$end"}"""), "directionId" to kotlinx.serialization.json.JsonPrimitive(way)))
        both(feed(now, trip("1", "M", stop("8.0", now + 5 * m + 20_000, null), stop("41.0", now + 20 * m, null)), trip("2", "M", stop("8.0", now + 7 * m + 10_000, null), stop("1.0", now + 18 * m, null))),
            mapOf(full + "m1" to sheet(full + "m1", "9.0" to now, "8.0" to now + 4 * m, "41.0" to now + 19 * m, "42.0" to now + 21 * m), full + "m2" to sheet(full + "m2", "7.0" to now, "8.0" to now + 6 * m, "1.0" to now + 17 * m, "51.0" to now + 19 * m)), Direct.Kind.PAIR)
        val r = Direct.stops(listOf(to(row("m1", "M", "8.0", now + 4 * m), "42.0", "0"), to(row("m2", "M", "8.0", now + 6 * m), "51.0", "1"))); assertEquals(now + 5 * m + 20_000, time(r[0])); assertEquals(now + 7 * m + 10_000, time(r[1])); assertTrue(r.all { it.yes("realTime") }) }

    @Test fun a_trip_never_takes_the_next_bus_for_its_own() = runBlocking { val m = 60_000L; val full = "${day}_08:00_fr-ville_"
        fun call(id: String, t: Long) = """{"name":"$id","stopId":"fr-ville_$id","lat":43.6,"lon":3.88,"arrival":"${Times.toIso(t)}","departure":"${Times.toIso(t)}","scheduledArrival":"${Times.toIso(t)}","scheduledDeparture":"${Times.toIso(t)}"}"""
        fun leg(t: String, a: Long) = parse("""{"mode":"BUS","from":${call("P", a)},"to":${call("R", a + 12 * m)},"startTime":"${Times.toIso(a)}","endTime":"${Times.toIso(a + 12 * m)}","scheduledStartTime":"${Times.toIso(a)}","realTime":false,"routeId":"fr-ville_7","tripId":"$full$t","routeShortName":"7","headsign":"X","directionId":"0","tripTo":{"stopId":"fr-ville_R"},"intermediateStops":[${call("Q", a + 5 * m)}]}""")
        fun board(vararg l: Pair<String, Long>) = """{"stopTimes":[${l.joinToString(",") { (t, a) -> """{"place":${call("P", a)},"mode":"BUS","realTime":false,"headsign":"X","routeId":"fr-ville_7","tripId":"$full$t","routeShortName":"7","directionId":"0","tripTo":{"stopId":"fr-ville_R"}}""" }}]}"""
        fun serve(b: ByteArray, stops: String) { val source = listOf(Direct.Source("ville", "", Direct.Kind.PAIR, "https://exemple.test/${System.nanoTime()}", Pt(43.6, 3.88))); Direct.table = { source }; Http.forget(); Http.carrier = { url, _, _ -> if ("/stoptimes" in url) 200 to stops else if ("/trip" in url) 404 to "" else 200 to String(b, Charsets.ISO_8859_1) } }
        val all = board("p1" to now + 2 * m, "p2" to now + 22 * m, "p3" to now + 42 * m)
        // Celui de dans deux minutes est déjà passé ; le suivant, annoncé dans vingt-trois, n'est pas « le nôtre, avec vingt et une minutes de retard ».
        serve(feed(now, trip("v2", "7", stop("P", now + 23 * m, null), stop("R", now + 35 * m, null))), all); val late = Direct.legs(listOf(leg("p1", now + 2 * m), leg("p2", now + 22 * m)), now, plan = true)
        assertFalse(late[0].yes("realTime")); assertTrue(late[1].yes("realTime")); assertEquals(now + 23 * m, Times.iso(late[1].str("startTime")))
        // Reconnu une fois, il se suit jusqu'au bout, même s'il a quitté l'arrêt où on l'a vu.
        serve(feed(now, trip("v2", "7", stop("Q", now + 31 * m, null), stop("R", now + 38 * m, null))), all); val on = Direct.legs(listOf(leg("p2", now + 22 * m)), now).single(); assertTrue(on.yes("realTime")); assertEquals(now + 38 * m, Times.iso(on["to"].str("arrival")))
        // En avance, il a déjà quitté un arrêt dont l'heure n'est pas venue : le suivant est le bon.
        serve(feed(now, trip("v2", "7", stop("R", now + 3 * m, null))), all); val early = Direct.legs(listOf(leg("p2", now - 3 * m)), now).single(); assertTrue(early.yes("realTime")); assertTrue("il est passé là", Times.iso(early.all("intermediateStops")[0].str("departure"))!! < System.currentTimeMillis()); assertEquals(now + 3 * m, Times.iso(early["to"].str("arrival")))
        // Sans la liste des autres départs, on ne reconnaît personne.
        serve(feed(now, trip("v9", "7", stop("P", now + 47 * m, null), stop("R", now + 59 * m, null))), "{}"); assertFalse(Direct.legs(listOf(leg("p3", now + 42 * m)), now, plan = true).single().yes("realTime")) }

    @Test fun a_network_asked_stop_by_stop_never_calls_a_stop_passed() = runBlocking { val m = 60_000L; val zero = java.time.LocalDate.now(PARIS).atStartOfDay(PARIS).toInstant().toEpochMilli() / 1000; val s = now / 1000 - zero
        fun call(id: String, t: Long) = """{"name":"$id","stopId":"fr-ville_$id","lat":43.6,"lon":3.88,"arrival":"${Times.toIso(t)}","departure":"${Times.toIso(t)}","scheduledArrival":"${Times.toIso(t)}","scheduledDeparture":"${Times.toIso(t)}"}"""
        val leg = parse("""{"mode":"BUS","from":${call("P", now + 20 * m)},"to":${call("R", now + 32 * m)},"startTime":"${Times.toIso(now + 20 * m)}","endTime":"${Times.toIso(now + 32 * m)}","realTime":false,"routeId":"fr-ville_7","tripId":"${day}_08:00_fr-ville_77","routeShortName":"7","headsign":"X","intermediateStops":[${call("Q", now + 25 * m)}]}""")
        // Seul le terminus sait déjà que ce bus roule, avec trois minutes de retard : l'arrêt de départ n'est pas « passé » pour autant.
        val source = listOf(Direct.Source("ville", "", Direct.Kind.OTP, "https://exemple.test/{}/${System.nanoTime()}", Pt(43.6, 3.88))); Direct.table = { source }
        Http.carrier = { url, _, _ -> 200 to if ("/R/" in url) """[{"times":[{"stopId":"SEM:R","scheduledArrival":${s + 1_920},"realtimeArrival":${s + 2_100},"arrivalDelay":180,"realtime":true,"realtimeState":"UPDATED","serviceDay":$zero,"tripId":"SEM:77"}]}]""" else "[]" }
        val r = Direct.legs(listOf(leg), now, plan = true).single(); assertEquals("toujours à prendre dans vingt minutes", now + 20 * m, Times.iso(r["from"].str("departure"))); assertEquals(now + 35 * m, Times.iso(r["to"].str("arrival"))) }

    /** En Belgique, un train ne dit que les gares où son retard change ; un tampon s'ajoute à son numéro, et la voie à ses gares. */
    @Test fun a_belgian_train_only_tells_where_its_delay_changes() = runBlocking { val m = 60_000L; val id = "88____:007::8831005:8891405:13:1441"
        both(feed(now, trip("$id:T123", "", stop("8831005_2", now - 7 * m, 180), stop("8812005_4", now + 30 * m, 0)), trip("$id:2:T4", "", stop("8896008_1", now + 60 * m, 0))), emptyMap(), cut = "partiel")
        val r = Direct.stops(listOf(row(id, "IC", "8814001", now + 5 * m), row(id, "IC", "8812005", now + 30 * m), row("$id:2", "IC", "8814001", now + 5 * m))); assertEquals(3, r.size); assertTrue(r[0].yes("realTime")); assertEquals("ses trois minutes de retard tiennent jusqu'à la gare suivante", now + 8 * m, time(r[0])); assertTrue(r[1].yes("realTime")); assertEquals(now + 30 * m, time(r[1])); assertFalse("rien de dit avant cette gare : l'horaire prévu, pas un train déjà passé", r[2].yes("realTime")) }

    /** En Flandre, un bus ne donne d'heure qu'aux arrêts qu'il vient de passer ; pour les autres, le réseau dit « pas de données ». */
    @Test fun a_flemish_bus_keeps_its_last_known_delay() = runBlocking { val m = 60_000L
        both(feed(now, trip("late", "1", stop("A", now - 3 * m, 360), stop("B", now - m, 420), stop("C", null, null, 2), stop("D", null, null, 2)), trip("waiting", "1", stop("A", now + 9 * m, 0), stop("C", null, null, 2)), trip("early", "1", stop("A", now - m, -200), stop("C", null, null, 2))), emptyMap(), cut = "partiel")
        val r = Direct.stops(listOf(row("late", "1", "D", now + 5 * m), row("waiting", "1", "C", now + 15 * m), row("early", "1", "C", now + 15 * m))); assertEquals(now + 12 * m, time(r[0])); assertTrue(r[0].yes("realTime")); assertFalse("il n'est pas parti : rien n'est mesuré", r[1].yes("realTime")); assertEquals("en avance, il attendra : une minute au plus", now + 14 * m, time(r[2])) }

    @Test fun a_train_that_does_not_name_its_next_stop_is_found_between_two() { val m = 60_000L; val a = Pt(38.5, -8.9); val plan = (0..4).map { Direct.Planned("F$it", Geo.move(a, 0.0, it * 5_000.0), now + (it * 5 - 8) * m, now + (it * 5 - 8) * m) }
        // Fertagus : la place du train, rien d'autre. À mi-chemin entre F1 et F2, il a une demi-minute de retard.
        val t = Direct.follow(Direct.Car("3061", null, "", 0, false, Geo.move(a, 0.0, 7_500.0), now), plan)!!; assertEquals("F2", t.stops[0].id); assertEquals(0.5 * m, t.stops[0].late!!.toDouble(), 3_000.0)
        assertNull("loin de sa voie", Direct.follow(Direct.Car("3061", null, "", 0, false, Geo.move(a, 90.0, 9_000.0), now), plan)) }
}
