// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.GZIPOutputStream

/** Une petite ville à deux lignes, lue par le téléphone : passages, fiche, course, correspondance, nuit, jours fériés. */
class LocalTest {
    private val monday = LocalDate.of(2027, 1, 4); private val zone = java.time.ZoneId.of("Europe/Lisbon")
    private fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun n(x: Int) = x.toString(36); private val a = Pt(41.1500, -8.6100); private fun far(e: Double, n: Double) = Geo.move(Geo.move(a, 90.0, e), 0.0, n)
    // Ligne 1 : A › B › C, vers l'est. Ligne 2 : D › E, vers le nord, D à 100 m de C. Navette : toutes les minutes, A › F.
    private val spots = listOf("A" to far(0.0, 0.0), "B" to far(1_500.0, 0.0), "C" to far(3_000.0, 0.0), "D" to far(3_000.0, 100.0), "E" to far(3_000.0, 3_000.0), "F" to far(0.0, -400.0))
    private fun file(): ByteArray { val o = ArrayList<String>(); o += "V\t1"; o += "N\tVille\tEurope/Lisbon\thttps://exemple.test\t2027-01-04\t2027-01-10"
        spots.forEach { (i, p) -> o += "S\t$i\tArrêt $i\t%.5f\t%.5f".format(java.util.Locale.ROOT, p.lat, p.lon) }
        o += "L\tr1\t1\tUn\t3\tFF0000\tFFFFFF"; o += "L\tr2\t2\tDeux\t0"; o += "L\tr3\tNav\tNavette\t6"
        o += "P\t0\t0\tEst\t0.1.2\t\t"; o += "P\t1\t0\tNord\t3.4"; o += "P\t2\t0\tBas\t0.5"
        o += "T\t0\t${n(300)}.${n(300)}"; o += "T\t1\t${n(600)}"; o += "T\t2\t${n(120)}"
        o += "C\t1f"; o += "C\t60" // du lundi au vendredi ; le week-end
        // Semaine : ligne 1 à 8 h, 8 h 30, puis 24 h 10 la nuit ; ligne 2 à 8 h 11, 8 h 45.
        o += "R\t0\t0\t${n(28_800)}.${n(1_800)}.${n(87_000 - 30_600)}"; o += "R\t0\t1\t${n(36_000)}"; o += "R\t1\t0\t${n(29_460)}.${n(2_040)}"; o += "R\t2\t0\t" + (listOf(n(28_800)) + List(59) { n(60) }).joinToString(".")
        return ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(o.joinToString("\n").toByteArray()) } }.toByteArray() }

    @Before fun open() { Lang.forced = "fr"; val e = Local.Entry("ville${System.nanoTime()}", "Ville", "PT", far(-200.0, -500.0), far(3_200.0, 3_200.0), monday, LocalDate.of(2099, 1, 1), 0, zone, "", "x"); Local.table = { listOf(e) }; Local.load = { file() }; Http.carrier = { _, _, _ -> 503 to "" } }
    @After fun close() { Local.table = { emptyList() }; Http.carrier = null; Http.forget() }

    @Test fun what_leaves_from_here_even_without_a_connection() = runBlocking {
        val l = Open.departures(Place("ici", "", a.lat, a.lon, Kind.ADDRESS), 200, at(monday, 7, 58)); val bus = l.filter { it.line.name == "1" }
        assertEquals(listOf("8:00", "8:30"), bus.take(2).map { it.hm }); assertEquals("Est", bus[0].toward); assertFalse("une heure de fiche n'est pas en direct", bus[0].live); assertEquals(0xFFFF0000.toInt(), bus[0].line.color)
        assertEquals("la navette qui part chaque minute ne cache pas le bus", 3, bus.size) }

    @Test fun after_midnight_belongs_to_the_day_before_and_the_week_end_has_its_own_times() = runBlocking { val p = Place("ici", "", a.lat, a.lon, Kind.ADDRESS); val sat = monday.plusDays(5)
        assertEquals("0:10", Open.departures(p, 200, at(sat, 0, 1)).first { it.line.name == "1" }.hm); assertEquals("10:00", Open.departures(p, 200, at(sat, 1, 0)).first { it.line.name == "1" }.hm)
        assertTrue("rien après le dernier jour de la fiche", Local.departures(a, 200, at(monday.plusDays(8), 8, 0), 50).isEmpty()) }

    @Test fun the_whole_run_of_a_vehicle_and_the_sheet_of_a_stop() = runBlocking { val d = Open.departures(Place("ici", "", a.lat, a.lon, Kind.ADDRESS), 200, at(monday, 7, 58)).first { it.line.name == "1" }
        val r = Open.run(d.trip!!, a)!!; assertEquals(listOf("Arrêt A", "Arrêt B", "Arrêt C"), r.calls.map { it.name }); assertEquals(at(monday, 8, 10), r.calls.last().arr)
        assertEquals(listOf("8:00", "8:30", "0:10"), Open.sheet(d.quay!!, a, monday, "Europe/Lisbon").filter { it.line.name == "1" }.map { it.hm }) }

    @Test fun a_finished_timetable_is_carried_over_and_says_so() = runBlocking { val e = Local.Entry("ville${System.nanoTime()}", "Ville", "PT", far(-200.0, -500.0), far(3_200.0, 3_200.0), monday, LocalDate.of(2099, 1, 1), 0, zone, "", "x", sure = monday); Local.table = { listOf(e) }
        suspend fun trip(d: LocalDate) = Local.plan(a, spots[2].second, at(d, 7, 50), false, 900.0, 1.2, 2).firstNotNullOf { Open.journey(it, null, null) }
        assertFalse("le dernier jour publié, tout est sûr", trip(monday).alerts().any { it.unsure }); val x = trip(monday.plusDays(1)).alerts().first { it.unsure }; assertEquals("Horaires à confirmer", x.title); assertTrue(x.text, Times.date(monday) in x.text)
        // Une application plus ancienne lit la même liste et s'arrête au dernier jour publié ; celle-ci continue.
        val l = Local.entries(sequenceOf("f\tN\tPT\t1\t2\t3\t4\t2026-12-01\t2026-12-31\t9\tEurope/Lisbon\tc\tm\t\t2027-06-29", "g\tN\tPT\t1\t2\t3\t4\t2026-12-01\t2026-12-31\t9\tEurope/Lisbon\tc\tm")); assertEquals(listOf("2027-06-29", "2026-12-31"), l.map { "${it.to}" }); assertEquals(listOf("2026-12-31", "2026-12-31"), l.map { "${it.sure}" }) }

    @Test fun a_change_with_a_short_walk_is_found() = runBlocking { val to = spots[4].second
        val l = Local.plan(a, to, at(monday, 7, 40), false, 1_400.0, 1.15, 3).mapNotNull { Open.journey(it, null, null) }; val j = l.first(); assertEquals(l.joinToString { it.leaves + it.reaches + it.rides.map { r -> r.line!!.name } }, listOf("1", "2"), j.rides.map { it.line!!.name })
        // Descendu à 8 h 10, à cent mètres : le tram de 8 h 11 est déjà parti, celui de 8 h 45 est le bon, et le bus de 8 h 30 suffit.
        assertEquals("8:45", j.rides[1].leaves); assertEquals("on n'attend pas dehors pour rien", "8:30", j.rides[0].leaves); assertFalse(j.broken); assertEquals("8:55", j.rides[1].reaches) }

    @Test fun arriving_before_a_given_time() = runBlocking { val l = Local.plan(a, spots[2].second, at(monday, 8, 45), true, 1_400.0, 1.15, 3).mapNotNull { Open.journey(it, null, null) }; assertEquals("8:30", l.last().rides.single().leaves); assertTrue(l.all { it.end <= at(monday, 8, 45) }) }

    @Test fun lines_stops_and_names() = runBlocking { assertEquals(setOf("1", "Nav"), Open.lines(a, 200).map { it.name }.toSet()); assertEquals(6, Open.stops(far(-300.0, -600.0), far(3_300.0, 3_300.0)).size); assertEquals("Arrêt E", Open.search("arret e", a).first().name) }

    // --- Une ville qui dit où sont ses bus : la ligne 1, une rue droite de trois kilomètres, dix minutes de bout en bout.

    private val now = System.currentTimeMillis() / 1000
    /** La place d'un bus en GTFS-RT, comme à Coimbra. */
    private fun place(id: String, q: Pt): String { fun v(x: Long): ByteArray { var r = x; val o = ByteArrayOutputStream(); while (r >= 0x80) { o.write((r and 0x7F).toInt() or 0x80); r = r ushr 7 }; o.write(r.toInt()); return o.toByteArray() }
        fun b(f: Int, x: ByteArray) = v((f shl 3 or 2).toLong()) + v(x.size.toLong()) + x
        fun f(n: Int, x: Double) = v((n shl 3 or 5).toLong()) + java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(x.toFloat()).array()
        return String(b(1, b(1, "2.0".toByteArray())) + b(2, b(1, "1".toByteArray()) + b(4, b(1, b(1, id.toByteArray())) + b(2, f(1, q.lat) + f(2, q.lon) + f(3, 90.0)) + v(40) + v(now))), Charsets.ISO_8859_1) }
    /** @param id le numéro que porte le bus. @param along où il se trouve, en mètres. */
    private fun city(id: String, along: Double, rt: Boolean = false) { val day = java.time.Instant.ofEpochSecond(now - 1_200).atZone(zone).toLocalDate(); val base = day.atTime(12, 0).atZone(zone).toEpochSecond() - 43_200; val line = StringBuilder(); var pa = 0L; var po = 0L
        fun put(v: Long) { var x = if (v < 0) (v shl 1).inv() else v shl 1; while (x >= 32) { line.append(((32L or (x and 31)) + 63).toInt().toChar()); x = x shr 5 }; line.append((x + 63).toInt().toChar()) }
        for (m in 0..30) { val q = far(m * 100.0, 0.0); val y = Math.round(q.lat * 1e5); val z = Math.round(q.lon * 1e5); put(y - pa); put(z - po); pa = y; po = z }
        val o = listOf("V\t1", "N\tVille\tEurope/Lisbon\t\t$day\t2099-01-01") + spots.take(3).map { (i, q) -> "S\t$i\tArrêt $i\t%.5f\t%.5f".format(java.util.Locale.ROOT, q.lat, q.lon) } + listOf("L\tr1\t1\tUn\t3", "P\t0\t0\tEst\t0.1.2\t...\t$line", "T\t0\t${n(300)}.${n(300)}", "C\t1", "R\t0\t0\t${n((now - 200 - base).toInt())}.${n(1_100)}\tX_0_1|350|D1|T1|N1 X_0_1|350|D1|T1|N2")
        val b = ByteArrayOutputStream().also { x -> GZIPOutputStream(x).use { it.write(o.joinToString("\n").toByteArray()) } }.toByteArray(); val e = Local.Entry("vivante${System.nanoTime()}", "Ville", "PT", far(-200.0, -500.0), far(3_200.0, 3_200.0), day, LocalDate.of(2099, 1, 1), 0, zone, "", "x", "https://ville.test/bus${System.nanoTime()}"); Local.table = { listOf(e) }; Local.load = { b }
        val q = far(along, 8.0); Http.carrier = { u, _, _ -> if ("ville.test" in u) 200 to if (rt) place(id, q) else """[{"annotations":["stcp:route:1","stcp:nr_viagem:$id"],"heading":90,"location":{"coordinates":[${q.lon},${q.lat}]},"observationDateTime":"${java.time.Instant.ofEpochSecond(now)}"}]""" else 503 to "" } }
    private suspend fun leaving(i: Int) = Open.departures(Place("ici", "", spots[i].second.lat, spots[i].second.lon, Kind.ADDRESS), 200)

    @Test fun a_bus_seen_on_the_road_gives_its_real_time() = runBlocking { city("X_0_1|350|D1|T1|N1", 500.0)
        // Parti il y a deux cents secondes, il devrait être à mille mètres : il n'en a fait que cinq cents.
        val l = leaving(1); assertEquals(2, l.size); assertTrue(l[0].live); assertEquals((now + 200).toDouble(), l[0].time / 1000.0, 8.0); assertEquals(2, l[0].late); assertFalse("le suivant n'est pas encore parti", l[1].live)
        assertEquals("il a quitté le premier arrêt : on ne l'y annonce plus", 1, leaving(0).size)
        val r = Open.run(l[0].trip!!, a)!!; assertTrue(r.live); assertEquals(1, r.next); assertEquals((now + 500).toDouble(), r.calls.last().arr!! / 1000.0, 8.0)
        val h = Open.hops(far(-100.0, -300.0), far(3_100.0, 300.0), 14.0, now * 1000).single(); assertEquals("sur la carte, il est là où il a été vu", 500.0, Geo.meters(a, h.at(now * 1000 + 1_000)!!.pt), 40.0) }

    @Test fun the_same_bus_told_in_gtfs_rt() = runBlocking { city("X_0_1|350|D1|T1|N1", 500.0, rt = true); val l = leaving(1); assertEquals(2, l.size); assertTrue(l[0].live); assertEquals((now + 200).toDouble(), l[0].time / 1000.0, 8.0); assertEquals(2, l[0].late); assertFalse(l[1].live) }

    @Test fun a_bus_missing_from_the_sheet_replaces_the_one_that_does_not_exist() = runBlocking { city("X_0_1|355|D6|T9|N3", 500.0)
        val l = leaving(1); assertEquals(l.joinToString { it.hm + it.live }, 2, l.size); assertTrue(l[0].live); assertNull("aucune heure prévue : on n'invente pas de retard", l[0].plan); assertEquals("au rythme de la fiche, tant que rien n'est mesuré", (now + 200).toDouble(), l[0].time / 1000.0, 8.0); assertFalse(l[1].live)
        assertEquals("ce réseau roule sur d'autres horaires, et le dit", 1, Local.strange(spots[1].second, 200).size)
        val r = Open.run(l[0].trip!!, a)!!; assertTrue(r.live); assertEquals(1, r.next); assertEquals(3, r.calls.size) }

    @Test fun a_trip_follows_the_real_bus() = runBlocking { city("X_0_1|350|D1|T1|N1", 500.0)
        val j = Local.plan(spots[1].second, spots[2].second, now * 1000, false, 1_400.0, 1.15, 2).mapNotNull { Open.journey(it, null, null) }.first(); val l = j.rides.single(); assertTrue(l.live); assertEquals((now + 200).toDouble(), l.start / 1000.0, 8.0)
        // Redemandé plus tard, c'est le même bus, à son heure du moment.
        val r = Open.renew(j)!!; assertEquals(l.trip, r.rides.single().trip); assertTrue(r.rides.single().live); assertEquals(j.legs.size, r.legs.size); assertEquals(j.end, r.end) }

    @Test fun a_bus_only_the_phone_knows_leads_to_the_train() = runBlocking { city("aucun", 0.0); val bus = Http.carrier!!; val z = far(50_000.0, 0.0); val gate = far(3_080.0, 0.0); val go = now + 5_400
        fun iso(t: Long) = java.time.Instant.ofEpochSecond(t).toString()
        fun end(n: String, p: Pt, k: String, t: Long) = """{"name":"$n","stopId":"t_$n","lat":${p.lat},"lon":${p.lon},"$k":"${iso(t)}"}"""
        // Transitous ne connaît que le train : il fait marcher trois kilomètres jusqu'à la gare.
        fun plan() = """{"direct":[],"itineraries":[{"id":"t1","startTime":"${iso(go - 2_700)}","endTime":"${iso(go + 3_000)}","legs":[{"mode":"WALK","from":${end("START", a, "departure", go - 2_700)},"to":${end("Gare", gate, "arrival", go)},"startTime":"${iso(go - 2_700)}","endTime":"${iso(go)}"},{"mode":"REGIONAL_RAIL","routeId":"t_r","tripId":"20270104_08:00_t_x","routeShortName":"R","headsign":"Loin","from":${end("Gare", gate, "departure", go)},"to":${end("END", z, "arrival", go + 3_000)},"startTime":"${iso(go)}","endTime":"${iso(go + 3_000)}"}]}]}"""
        Http.carrier = { u, x, y -> if ("/plan?" in u) 200 to plan() else if ("refresh-itinerary" in u) 200 to plan().substringAfter("\"itineraries\":[").removeSuffix("]}") else bus(u, x, y) }
        val l = Open.plan(Place("Chez nous", "", a.lat, a.lon, Kind.ADDRESS), Place("Loin", "", z.lat, z.lon, Kind.ADDRESS), Wishes()); val j = l.single { it.rides.size == 2 }; assertEquals(listOf("1", "R"), j.rides.map { it.line!!.name })
        assertEquals("il part de chez nous", 0.0, Geo.meters(a, j.legs.first().from.pt), 1.0); assertEquals(z.lon, j.legs.last().to.lon, 1e-6); j.legs.zipWithNext { x, y -> assertTrue("${x.end} ${y.start}", y.start >= x.end - 1_000) }; assertTrue("il a le temps de monter", j.rides[1].start - j.rides[0].end >= 90_000); assertFalse(j.broken)
        val r = Open.renew(j)!!; assertEquals(j.rides.map { it.trip }, r.rides.map { it.trip }); assertEquals(j.legs.size, r.legs.size); assertEquals(0.0, Geo.meters(a, r.legs.first().from.pt), 1.0) }
}
