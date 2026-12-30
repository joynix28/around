// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import org.junit.Assert.*
import org.junit.Test

/** L'ordre des propositions : c'est la première chose que l'on lit, et presque toujours la seule. */
class RankTest {
    private val now = 1_800_000_000_000L; private val m = 60_000L
    /** Un trajet écrit d'un trait : « 0 pied 5 A 29 pied 32 » part maintenant, marche cinq minutes, prend le A jusqu'à la vingt-neuvième, et marche trois minutes. */
    private fun trip(s: String, live: Boolean = false, off: Boolean = false, source: Source = Source.OPEN): Journey { val x = s.split(' '); val legs = ArrayList<Leg>()
        for (i in 1 until x.size step 2) { val a = now + x[i - 1].toInt() * m; val b = now + x[i + 1].toInt() * m; val walk = x[i] == "pied"; fun call(t: Long) = Call("Arrêt", 48.85, 2.35, arr = t, dep = t, arrPlan = t, depPlan = t)
            legs += Leg(if (walk) Mode.WALK else if (x[i].length > 1) Mode.BUS else Mode.RER, call(a), call(b), a, b, line = if (walk) null else Line(x[i], x[i], if (x[i].length > 1) Mode.BUS else Mode.RER, 0, -1), live = live && !walk, cancelled = off && !walk) }
        return Journey(legs, source, now) }
    private fun names(l: List<Option>) = l.map { o -> o.first.rides.joinToString("+") { it.line!!.name }.ifEmpty { "à pied" } }
    private fun rank(vararg j: Journey, w: Wishes = Wishes()) = Rank.options(j.toList(), w, now)

    @Test fun `le meilleur d'abord, et les departs suivants avec lui`() { val r = rank(trip("0 pied 1 B 44 pied 45"), trip("2 pied 7 A 29 pied 32"), trip("17 pied 22 A 44 pied 47")); assertEquals(listOf("A", "B"), names(r)); assertEquals("le même trajet, plus tard, est rangé avec le premier", 2, r[0].journeys.size); assertTrue(Tag.FIRST in r[0].tags && Tag.FAST in r[0].tags) }

    @Test fun `le meme vehicule annonce deux fois ne parait qu'une fois, le mieux renseigne`() { val r = rank(trip("2 pied 7 A 29 pied 32"), trip("2 pied 7 A 29 pied 32", live = true, source = Source.PRIM)).single(); assertEquals(1, r.journeys.size); assertTrue(r.first.live) }

    @Test fun `partir plus tot pour arriver plus tard ne sert a rien`() { assertEquals(listOf("A"), names(rank(trip("0 pied 5 96 40 pied 45"), trip("5 pied 9 A 29 pied 33")))) }

    @Test fun `un train supprime reste visible, mais jamais en tete`() { val r = rank(trip("0 pied 4 C 20 pied 22", off = true), trip("5 pied 9 A 39 pied 43")); assertEquals("A", names(r).first()); assertTrue("on doit savoir qu'il est supprimé", r.any { it.first.cancelled }); assertTrue("et il ne porte aucun éloge", r.first { it.first.cancelled }.tags.isEmpty()) }

    @Test fun `une correspondance devenue impossible passe derriere`() { val lost = trip("0 pied 5 A 20 96 40").let { j -> j.copy(legs = j.legs.mapIndexed { i, l -> if (i == 1) l.copy(end = l.end + 4 * m) else l }) }; assertTrue(lost.broken); assertEquals("B", names(rank(lost, trip("0 pied 6 B 55 pied 58"))).first()) }

    @Test fun `la nuit, marcher longtemps ne cache pas le premier bus`() { val r = rank(trip("0 pied 95"), trip("150 pied 155 96 180 pied 183")); assertEquals(setOf("à pied", "96"), names(r).toSet()) }

    @Test fun `les souhaits changent l'ordre`() { val far = trip("0 pied 11 A 26 pied 30"); val near = trip("0 pied 2 96 39 pied 40"); assertEquals("A", names(rank(far, near)).first()); assertEquals("96", names(rank(far, near, w = Wishes(lessWalk = true))).first())
        val two = trip("0 pied 3 A 12 pied 15 B 30 pied 32"); val one = trip("0 pied 3 96 38 pied 40"); assertEquals("A+B", names(rank(two, one)).first()); assertEquals("96", names(rank(two, one, w = Wishes(fewChanges = true))).first()); assertEquals("96", names(rank(two, one, w = Wishes(taste = Taste.BUS))).first()) }

    @Test fun `un depart deja passe disparait, sauf si l'heure est choisie`() { val gone = trip("-10 pied -5 A 20 pied 24"); val next = trip("5 pied 10 A 35 pied 39"); assertEquals(listOf(next.start), rank(gone, next).flatMap { it.journeys }.map { it.start }); assertEquals(2, rank(gone, next, w = Wishes(at = now - 15 * m)).flatMap { it.journeys }.size) }
}
