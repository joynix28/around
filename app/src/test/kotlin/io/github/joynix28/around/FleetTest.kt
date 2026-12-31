// SPDX-License-Identifier: MIT
package io.github.joynix28.around

import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.*
import io.github.joynix28.around.net.*
import org.junit.Assert.*
import org.junit.Test

/** Les véhicules en direct : ils avancent, s'arrêtent, repartent, et ne se montrent que là où l'on sait les placer. */
class FleetTest {
    private val t0 = 1_800_000_000_000L; private val a = Pt(48.86, 2.30); private val b = Geo.move(a, 90.0, 1_000.0); private val c = Geo.move(a, 90.0, 2_000.0)
    private val metro = Line("m", "1", Mode.METRO, 0, -1); private val bus = metro.copy(id = "b", mode = Mode.BUS)
    private fun call(n: String, p: Pt) = Call(n, p.lat, p.lon)
    private fun hop(id: String, from: Pair<String, Pt>, to: Pair<String, Pt>, start: Int, end: Int, line: Line = metro, live: Boolean = true) = Open.Hop(id, line, Track(listOf(from.second, to.second)), t0 + start * 1000L, t0 + end * 1000L, call(from.first, from.second), call(to.first, to.second), 2, live, "TGV 8649")
    private val two = Fleet(listOf(hop("x", "B" to b, "C" to c, 120, 200), hop("x", "A" to a, "B" to b, 0, 90)))
    private fun Fleet.one(s: Int) = at(t0 + s * 1000L).singleOrNull()

    @Test fun `il roule, s arrete a quai, puis repart`() {
        val v = two.one(45)!!; assertFalse(v.halt); assertEquals("B", v.next); assertEquals(500.0, Geo.meters(a, v.pt), 5.0); assertEquals(90.0, v.heading, 2.0); assertEquals("TGV 8649", v.mission); assertEquals(2, v.late)
        val q = two.one(100)!!; assertTrue("entre deux trajets, il est à quai", q.halt); assertEquals("B", q.next); assertEquals(t0 + 120_000, q.nextTime); assertEquals(0.0, Geo.meters(b, q.pt), 3.0)
        val w = two.one(160)!!; assertEquals("C", w.next); assertEquals(1_500.0, Geo.meters(a, w.pt), 5.0) }

    @Test fun `il attend un peu au depart et au bout, pas plus`() {
        assertTrue(two.one(-20)!!.halt); assertNull(two.one(-60)); val end = two.one(220)!!; assertTrue(end.halt); assertEquals("C", end.next); assertNull("au bout, il n'annonce aucun départ", end.nextTime); assertNull(two.one(260)) }

    @Test fun `il ne recule jamais, et freine avant la station`() { var last = -1.0
        for (s in 0..200 step 2) { val m = Geo.meters(a, two.one(s)!!.pt); assertTrue("$s s : $m après $last", m >= last - 0.5); last = m }
        fun pace(s: Int) = Geo.meters(two.one(s)!!.pt, two.one(s + 5)!!.pt)
        val fast = pace(42); assertTrue(fast > pace(84)); assertEquals(0.0, glide(-1.0), 0.0); assertEquals(1.0, glide(2.0), 0.0)
        val road = Fleet(listOf(hop("y", "A" to a, "B" to b, 0, 100, bus))); assertEquals("un bus va à son rythme", 250.0, Geo.meters(a, road.one(25)!!.pt), 5.0) }

    @Test fun `sans direct, on le sait`() { val f = Fleet(listOf(hop("x", "A" to a, "B" to b, 0, 90, live = false), hop("y", "A" to a, "B" to b, 0, 90))); assertEquals(mapOf("x" to false, "y" to true), f.at(t0 + 9_000).associate { it.id to it.live }) }

    @Test fun `ce qu il fait se dit en une phrase`() { fun say(s: Int) = Follow(two.one(s)!!, emptyList()).words(t0 + s * 1000L)
        assertTrue(say(45), say(45).contains("B") && say(45).contains("45 s")); assertTrue(say(100), say(100).contains("20 s")); assertNotEquals("à l'approche, on ne compte plus", say(45).replace("45", "2"), say(88)); assertTrue(say(220).endsWith("C") || say(220) == "C") }

    @Test fun `une course sans numero de ligne retrouve la sienne`() { val trip = "20270101_08:39_fr-reseau-urbain-et-interurbain-dile-de-france-mobilites_IDFM:"; fun said(n: String, m: Mode, c: Int = 0) = Line("?", n, m, c, -1)
        for (n in listOf("1", "2", "3bis", "14")) assertEquals(n, Open.own(trip + "RATP:COU_RATP_01JO", said(n, Mode.METRO)).let { assertEquals(Mode.METRO, it.mode); assertNotEquals("?", it.id); it.name.lowercase() })
        assertEquals(Mode.TRAM, Open.own(trip + "x", said("T3b", Mode.TRAM)).mode); assertEquals("C01742", Open.own(trip + "x", said("A", Mode.RER)).id); assertEquals("C01371", Open.own(trip + "stif:local-1-C01371-2", said("?", Mode.METRO)).id)
        val twins = Book.lines.filter { it.mode == Mode.BUS }.groupBy { it.name }.values.first { it.size > 1 && it.map { l -> l.color }.toSet().size == it.size }; for (l in twins) assertEquals(l.id, Open.own(trip + "x", said(l.name, Mode.BUS, l.color)).id); assertEquals("deux lignes possibles : on ne devine pas", "?", Open.own(trip + "x", said(twins[0].name, Mode.BUS, 0x123456)).id)
        assertEquals("ailleurs, on n'y touche pas", "?", Open.own("20270101_08:39_fr-lyon_1", said("1", Mode.METRO)).id) }

    @Test fun `un train dit par deux reseaux ne compte qu une fois`() { val near = Geo.move(b, 0.0, 160.0); val sncf = Line("fr-horaires-sncf_1", "TER", Mode.TRAIN, 1, -1); val idf = sncf.copy(id = "?", color = 2)
        val l = Open.alone(listOf(Open.Hop("i", idf, Track(listOf(a, near)), t0, t0 + 90_000, call("A", a), call("Gare", near), 0), hop("s", "A" to a, "Gare" to b, 0, 90, sncf))); assertEquals("le plus précis des deux reste", listOf("s"), l.map { it.id }) }

    @Test fun `chaque mode a sa case`() { for (m in Mode.entries.filter { it.rail || it.road }) assertNotNull("$m", Kin.of(m)); assertEquals(Kin.BUS, Kin.of(Mode.NIGHT)); assertNull(Kin.of(Mode.WALK)); assertEquals("aucun mode en double", Kin.entries.sumOf { it.modes.size }, Kin.entries.flatMap { it.modes }.toSet().size) }

    @Test fun `de loin les trains, de pres les bus`() { val l = listOf(5.0, 8.0, 10.5, 13.0, 16.0).map { Repo.depth(it) }; assertEquals(l.sortedBy { it.first }, l); assertTrue(l.first().first < 7 && l.last().first >= 14); assertEquals(l.map { it.second }.sorted(), l.map { it.second }) }
}
