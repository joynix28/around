// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.cos

/** Les correspondances : garder de l'avance devant un train qui n'attend pas, ne pas marcher pour rien, prendre le bus de quartier. */
class LinksTest {
    private val t0 = 1_800_000_000_000L; private val m = 60_000L
    /** Un point, en mètres vers l'est et vers le nord. */
    private fun at(east: Double, north: Double = 0.0) = Pt(43.6 + north / 111_195, 1.44 + east / (111_195 * cos(43.6 * PI / 180)))
    private fun stop(name: String, p: Pt, min: Int) = Call(name, p.lat, p.lon, arr = t0 + min * m, dep = t0 + min * m, arrPlan = t0 + min * m, depPlan = t0 + min * m)
    private fun walk(a: Call, b: Call) = Leg(Mode.WALK, a, b, a.dep!!, b.arr!!)
    private fun ride(mode: Mode, name: String, vararg calls: Call) = Leg(mode, calls.first(), calls.last(), calls.first().dep!!, calls.last().arr!!, line = Line(name, name, mode, 0, -1), trip = "course $name", calls = calls.toList())
    private fun trip(vararg l: Leg) = Journey(l.toList(), Source.OPEN, t0)
    private val home = at(0.0); private val gate = at(2_000.0); private val far = at(500_000.0)

    // --- L'avance devant un train qui n'attend pas

    @Test fun `on part huit minutes plus tot pour un TGV, pas pour un RER`() {
        fun first(mode: Mode) = trip(walk(stop("Maison", home, 40), stop("Gare", gate, 60)), ride(mode, "X", stop("Gare", gate, 60), stop("Loin", far, 240))).settled()
        assertEquals(t0 + 32 * m, first(Mode.TGV).start); assertEquals(t0 + 40 * m, first(Mode.RER).start)
        assertEquals("la marche garde sa durée", 20, first(Mode.TGV).legs[0].minutes); assertEquals("et le train son heure", t0 + 60 * m, first(Mode.TGV).legs[1].start)
    }

    private fun change(minutes: Int, mode: Mode = Mode.TGV) = trip(ride(Mode.METRO, "4", stop("Quartier", home, 0), stop("Gare", gate, 20)), walk(stop("Gare", gate, 20), stop("Gare", gate, 22)), ride(mode, "X", stop("Gare", gate, 22 + minutes), stop("Loin", far, 200)))
    @Test fun `un changement trop juste se voit, et seulement devant un train qui n'attend pas`() {
        assertEquals(3, change(3).tight?.second); assertEquals("X", change(3).tight?.first?.line?.name); assertNull(change(9).tight); assertNull("le train suivant passe vite", change(3, Mode.RER).tight)
        assertNull("aller au train à pied ne prend pas de retard", trip(walk(stop("Maison", home, 0), stop("Gare", gate, 20)), ride(Mode.TGV, "X", stop("Gare", gate, 21), stop("Loin", far, 200))).tight)
    }
    @Test fun `un trajet sur chasse un trajet trop juste, sauf s'il fait attendre des heures`() { val hot = change(3); fun safe(late: Int) = trip(ride(Mode.METRO, "4", stop("Quartier", home, late), stop("Gare", gate, 20 + late)), ride(Mode.TGV, "Y", stop("Gare", gate, 32 + late), stop("Loin", far, 200 + late)))
        assertEquals(listOf("Y"), Links.safe(listOf(hot, safe(60))).map { it.rides.last().line!!.name }); assertEquals("sinon il reste, et l'écran prévient", 2, Links.safe(listOf(hot, safe(300))).size); assertEquals(1, Links.safe(listOf(hot)).size) }

    // --- Rester assis jusqu'au bon arrêt

    private val east = at(5_000.0); private val north = at(5_000.0, 800.0)
    /** Le métro s'arrête à l'Est, puis au Nord, d'où part le train. On proposait de descendre à l'Est et de finir à pied. */
    private fun early(leave: Int) = trip(ride(Mode.METRO, "4", stop("Quartier", home, 0), stop("Gare de l'Est", east, 20)), walk(stop("Gare de l'Est", east, 20), stop("Gare du Nord", north, 32)), ride(Mode.TGV, "X", stop("Gare du Nord", north, leave), stop("Loin", far, 200)))
    private val next = listOf(stop("Gare du Nord", at(5_000.0, 740.0), 22) to 2 * m, stop("Barbès", at(5_000.0, 1_900.0), 24) to 4 * m)
    @Test fun `on reste dans le metro jusqu'a la bonne gare`() { val j = early(45); assertTrue(Links.walksOn(j, 0)); val k = Links.stay(j, 0, next, Pace.NORMAL)
        assertEquals("Gare du Nord", k.legs[0].to.name); assertEquals(t0 + 22 * m, k.legs[0].end); assertEquals(3, k.legs[0].calls.size); assertTrue("deux minutes de marche au plus, au lieu de douze", k.legs[1].minutes <= 3); assertEquals("le train ne bouge pas", j.legs[2], k.legs[2]); assertFalse(k.broken) }
    @Test fun `on ne reste pas si l'on y perd le train ou si l'on n'y gagne rien`() { val j = early(45)
        assertEquals("plus loin de la gare", "Gare de l'Est", Links.stay(j, 0, listOf(next[1]), Pace.NORMAL).legs[0].to.name); assertEquals("un arrêt sauté ne sert à rien", "Gare de l'Est", Links.stay(j, 0, listOf(next[0].first.copy(skipped = true) to 2 * m), Pace.NORMAL).legs[0].to.name)
        assertEquals("arrivé après le départ du train", "Gare de l'Est", Links.stay(j, 0, listOf(next[0].first to 30 * m), Pace.NORMAL).legs[0].to.name) }

    // --- Le bus de quartier

    private fun bus(from: Pt, to: Pt, start: Int, end: Int, n: Int = 5, mode: Mode = Mode.BUS) = ride(mode, "12", *Array(n) { i -> stop("A$i", Pt(from.lat + (to.lat - from.lat) * i / (n - 1), from.lon + (to.lon - from.lon) * i / (n - 1)), start + (end - start) * i / (n - 1)) })
    @Test fun `le bus de quartier n'est pas un grand bus`() { assertFalse(bus(home, at(4_000.0), 0, 14).bigBus); assertTrue("plus d'une demi-heure", bus(home, at(9_000.0), 0, 40, 20).bigBus); assertTrue("un express : six kilomètres sans arrêt", bus(home, at(6_000.0), 0, 10, 2).bigBus); assertTrue("très loin", bus(home, at(15_000.0), 0, 25, 20).bigBus); assertTrue("un car", bus(home, at(4_000.0), 0, 14, mode = Mode.COACH).bigBus); assertFalse("un train n'est pas un bus", ride(Mode.TRAIN, "J", stop("A", home, 0), stop("B", far, 60)).bigBus) }

    private fun rail() = trip(walk(stop("Maison", home, 30), stop("Gare", gate, 57)), ride(Mode.TRAIN, "J", stop("Gare", gate, 60), stop("Ville", at(20_000.0), 85)), walk(stop("Ville", at(20_000.0), 85), stop("Bureau", at(22_000.0), 112)))
    private fun link(from: Pt, to: Pt, start: Int, end: Int) = trip(walk(stop("a", from, start - 2), stop("a", from, start)), bus(from, to, start, end), walk(stop("b", to, end), stop("b", to, end + 1)))
    @Test fun `le bus prend la place d'une longue marche, le plus tard possible`() { val k = Links.fed(rail(), listOf(link(home, gate, 40, 48), link(home, gate, 49, 57), link(home, gate, 55, 63)), emptyList())
        assertEquals(listOf("12", "J"), k.rides.map { it.line!!.name }); assertEquals(t0 + 47 * m, k.start); assertFalse(k.broken); assertEquals("l'autre bout n'a pas bougé", 27, k.legs.last().minutes); assertNull("il faut le relire véhicule par véhicule", k.ref) }
    @Test fun `et au bout, le premier qui arrive avant les pieds`() { val k = Links.fed(rail(), emptyList(), listOf(link(at(20_000.0), at(22_000.0), 84, 90), link(at(20_000.0), at(22_000.0), 90, 97), link(at(20_000.0), at(22_000.0), 118, 125))); assertEquals(listOf("J", "12"), k.rides.map { it.line!!.name }); assertEquals(t0 + 98 * m, k.end) }
    @Test fun `sans bus qui convienne, le trajet reste tel quel`() { val j = rail(); assertSame(j, Links.fed(j, listOf(link(home, gate, 55, 63)), listOf(link(at(20_000.0), at(22_000.0), 118, 125)))) }
    @Test fun `les trains qui se suivent partagent la meme question`() = assertEquals(listOf(listOf(0L, 30L, 89L), listOf(100L)), Links.batches(listOf(30L, 100L, 0L, 89L), 90) { it })

    /** Le calculateur officiel ne connaît que l'express direct ; il faut le lui interdire pour qu'il montre le bus de la gare. */
    @Test fun `le calculateur officiel est relance sans les grands bus`() { val books = OpenData { n -> File("src/main/assets/donnees/$n").useLines { it.toList() }.asSequence() }
        fun id(q: String) = Book.search(q).first().id
        val express = id("38"); val small = id("96"); val rer = id("rer a"); val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        fun end(n: String, lat: Double, lon: Double) = """{"embedded_type":"stop_point","name":"$n","stop_point":{"id":"stop_point:IDFM:$n","name":"$n","coord":{"lat":"$lat","lon":"$lon"}}}"""
        fun part(line: String, kind: String, a: String, b: String, from: String, to: String) = """{"type":"public_transport","departure_date_time":"20300103T$a","arrival_date_time":"20300103T$b","display_informations":{"code":"x","physical_mode":"$kind","commercial_mode":"$kind","direction":"Terminus"},"links":[{"type":"line","id":"line:IDFM:$line"}],"from":$from,"to":$to}"""
        val a = end("Mairie", 48.93, 2.17); val gate = end("Gare", 48.92, 2.185); val z = end("Centre", 48.85, 2.39); val long = """{"sections":[${part(express, "Bus", "080000", "085500", a, z)}]}"""; val good = """{"sections":[${part(small, "Bus", "080500", "081300", a, gate)},${part(rer, "RapidTransit", "082000", "084500", gate, z)}]}"""
        try { Http.carrier = { u, _, _ -> val x = java.net.URLDecoder.decode(u, "UTF-8"); if ("journeys?" !in x) 503 to "" else { asked += x; 200 to """{"journeys":[${if ("line:IDFM:$express" in x) good else long}]}""" } }
            val at = java.time.LocalDateTime.of(2030, 1, 3, 8, 0).atZone(PARIS).toInstant().toEpochMilli(); val repo = Repo(books, { listOf(Key("k", Services.PRIM.id, "essai")) }, null); fun go(w: Wishes) = kotlinx.coroutines.runBlocking { repo.plan(Place("Mairie", "", 48.93, 2.17, Kind.ADDRESS), Place("Centre", "", 48.85, 2.39, Kind.ADDRESS), w) }
            assertEquals("sans ce choix, l'express reste", listOf(express), go(Wishes(at = at)).options.first().first.rides.map { it.line!!.id }); asked.clear(); Http.forget()
            val f = go(Wishes(at = at, localBus = true)); assertEquals(listOf(listOf(small, rer)), f.options.map { o -> o.first.rides.map { it.line!!.id } }); assertNull(f.note); assertEquals("une fois pour voir, une fois sans lui", 2, asked.size)
        } finally { Http.carrier = null; Http.forget() } }

    // --- Les longs trajets

    @Test fun `l'arrivee dit son jour quand ce n'est plus le meme`() { Lang.forced = "fr"; val eve = java.time.ZonedDateTime.of(2026, 12, 30, 20, 0, 0, 0, PARIS).toInstant().toEpochMilli(); fun j(hours: Int) = Call("A", 48.0, 2.0, dep = eve).let { a -> val b = Call("B", 44.0, 2.0, arr = eve + hours * 60 * m); Journey(listOf(Leg(Mode.TRAIN, a, b, eve, b.arr!!, line = Line("x", "IC", Mode.TRAIN, 0, -1))), Source.OPEN, eve) }
        assertNull(j(3).nextDay); assertEquals("23:00", j(3).lands); assertEquals("jeu.", j(9).nextDay); assertEquals("jeu. 5:00", j(9).lands); assertEquals("9 h", Times.span(j(9).legs[0].minutes)) }
}
