// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

/** Un trajet simulé d'un bout à l'autre, avec un GPS imparfait. */
class GuidanceTest {
    @Before fun french() { Lang.forced = "fr" }
    private val t0 = 1_798_570_000_000L
    private val bus = Line("C01127", "96", Mode.BUS, 0xFF6ECA97.toInt(), 0xFF000000.toInt())
    private val a = Pt(48.86000, 2.34000); private val corner = Geo.move(a, 0.0, 200.0); private val stop = Geo.move(corner, 90.0, 150.0); private val mid = Geo.move(stop, 45.0, 700.0); private val off = Geo.move(mid, 45.0, 700.0); private val goal = Geo.move(off, 180.0, 120.0)
    private fun call(n: String, p: Pt, t: Long) = Call(n, p.lat, p.lon, arr = t, dep = t, arrPlan = t, depPlan = t)
    private fun trip(): Journey {
        val w = Leg(Mode.WALK, call("Maison", a, t0), call("Mairie", stop, t0 + 300_000), t0, t0 + 300_000, path = listOf(a, corner, stop), meters = 350, steps = listOf(Step(Turn.STRAIGHT, "Rue A", 200, 0), Step(Turn.RIGHT, "Rue B", 150, 200)))
        val s = t0 + 420_000; val e = s + 240_000
        val r = Leg(Mode.BUS, call("Mairie", stop, s), call("Gare", off, e), s, e, line = bus, toward = "Gare", calls = listOf(call("Mairie", stop, s), call("Milieu", mid, s + 120_000), call("Gare", off, e)), path = listOf(stop, mid, off))
        val z = Leg(Mode.WALK, call("Gare", off, e), call("Nation", goal, e + 110_000), e, e + 110_000, path = listOf(off, goal), meters = 120)
        return Journey(listOf(w, r, z), Source.PRIM, t0)
    }

    @Test fun `du départ à l'arrivée avec un gps qui tremble`() {
        val g = Guidance(trip()); val s = Smoother(); val rnd = Random(4); var now = t0; val phases = ArrayList<Phase>(); val said = LinkedHashSet<String>()
        fun step(p: Pt, v: Float, acc: Float = 12f) { now += 1000; s.push(Fix(Geo.move(p, rnd.nextDouble() * 360, rnd.nextDouble() * acc * 0.7), acc, v, now))?.let(g::locate); val c = g.tick(now); if (phases.lastOrNull() != c.phase) phases += c.phase; c.say?.let { said += c.key } }
        val w = Track(listOf(a, corner, stop)); var m = 0.0; while (m < w.length) { step(w.at(m), 1.3f); m += 1.3 }
        repeat(40) { step(stop, 0f) }
        val r = Track(listOf(stop, mid, off)); m = 0.0; while (m < r.length) { step(r.at(m), 9f, 18f); m += 9 }; repeat(6) { step(off, 0.5f) }
        val z = Track(listOf(off, goal)); m = 0.0; while (m < z.length) { step(z.at(m), 1.3f); m += 1.3 }; repeat(5) { step(goal, 0f) }
        assertEquals(listOf(Phase.WALK, Phase.WAIT, Phase.RIDE, Phase.WALK, Phase.DONE), phases)
        assertTrue(said.toString(), said.containsAll(listOf("marche0", "tourne0-200", "ici0-200", "attente1a", "route1c", "marche2")))
    }

    @Test fun `sans position, l'horloge avance`() { val g = Guidance(trip()); assertEquals(Phase.WALK, g.tick(t0 + 5_000).phase); assertEquals(Phase.WAIT, g.tick(t0 + 380_000).phase); val r = g.tick(t0 + 470_000); assertEquals(Phase.RIDE, r.phase); assertEquals(2, r.hops); assertEquals(1, g.tick(t0 + 600_000).hops); assertEquals(Phase.WALK, g.tick(t0 + 690_000).phase); assertEquals(Phase.DONE, g.tick(t0 + 900_000).phase) }

    @Test fun `un saut du gps ne déplace pas le marcheur`() { val s = Smoother(); s.push(Fix(a, 8f, 1f, t0)); assertNull(s.push(Fix(Geo.move(a, 90.0, 3000.0), 20f, 1f, t0 + 1000))); assertNull(s.push(Fix(Geo.move(a, 200.0, 2500.0), 900f, null, t0 + 2000))); val b = s.push(Fix(Geo.move(a, 0.0, 2.0), 8f, 1f, t0 + 3000)); assertNotNull(b); assertTrue(Geo.meters(a, b!!.pt) < 4) }

    @Test fun `hors du chemin, on le dit, et un nouveau chemin repart de zéro`() {
        val g = Guidance(trip()); for (i in 1..5) g.locate(Fix(Geo.move(a, 270.0, 60.0 + 5 * i), 10f, 1.3f, t0 + i * 1000L)); assertTrue(g.astray); assertTrue(g.tick(t0 + 6000).off)
        val here = Geo.move(a, 270.0, 85.0); g.reroute(Leg(Mode.WALK, call("Ici", here, t0), call("Mairie", stop, t0), t0, t0 + 300_000, path = listOf(here, stop), meters = 300)); assertFalse(g.astray); g.locate(Fix(here, 10f, 1f, t0 + 7000)); assertFalse(g.tick(t0 + 7000).off)
    }

    @Test fun `resté à l'arrêt après le départ, le bus est raté, le suivant décale la suite`() {
        val g = Guidance(trip()); g.next(); assertEquals(1, g.leg); val s = trip().legs[1].start
        g.locate(Fix(stop, 10f, 0f, s + 90_000)); assertTrue(g.missed)
        g.retake(Departure(bus, "Gare", s + 600_000, s + 600_000, true)); assertFalse(g.missed); assertEquals(s + 600_000, g.journey.legs[1].start); assertEquals(trip().end + 600_000, g.journey.end)
    }

    @Test fun `la personne peut toujours passer à la suite`() { val g = Guidance(trip()); g.next(); assertEquals(Phase.WAIT, g.tick(t0).phase); g.next(); assertEquals(Phase.RIDE, g.tick(t0).phase); g.back(); assertEquals(Phase.WAIT, g.tick(t0).phase); g.next(); g.next(); g.next(); assertTrue(g.done) }

    @Test fun `le reseau se tait tant que le gps repond`() { val g = Gate(); assertTrue(g.lets(Fix(a, 900f, null, t0, rough = true))); assertTrue(g.lets(Fix(a, 8f, 1f, t0 + 1_000)))
        assertFalse(g.lets(Fix(a, 20f, null, t0 + 2_500, rough = true))); assertFalse("trop vague face au GPS", g.lets(Fix(a, 90f, null, t0 + 6_000, rough = true))); assertTrue(g.lets(Fix(a, 40f, null, t0 + 6_000, rough = true))); assertTrue("le GPS est muet depuis longtemps", g.lets(Fix(a, 900f, null, t0 + 30_000, rough = true))) }

    @Test fun `la consigne annonce aussi la suite`() { val g = Guidance(trip()); g.next(); val w = g.tick(t0); assertEquals(Phase.WAIT, w.phase); assertTrue(w.after!!.text, w.after!!.text.startsWith("Puis descendez à")); g.next(); assertNotNull(g.tick(t0).after) }

    @Test fun `dans le mauvais vehicule, on le sait`() { val g = Guidance(trip()); g.next(); g.next(); repeat(5) { i -> g.locate(Fix(Geo.move(a, 180.0, 4_000.0 + 300 * i), 12f, 14f, t0 + i * 1_000L)) }; assertTrue(g.strayed) }
}
