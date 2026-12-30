// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*

/** Les correspondances : celles que l'on peut tenir, celles qui font marcher pour rien, et le bus de quartier qui mène au train. */
object Links {
    /** Une correspondance trop juste s'efface devant un trajet sûr qui n'arrive pas beaucoup plus tard. S'il n'y en a pas, elle reste, et l'écran prévient. */
    fun safe(l: List<Journey>): List<Journey> { val sure = l.filter { it.tight == null && it.rides.isNotEmpty() }
        return l.filter { j -> j.tight == null || sure.none { s -> s.end - j.end < LATE && s.start - j.start in -LATE..LATE } } }
    private const val LATE = 3 * 3_600_000L

    /** @param at l'étape que l'on quitte trop tôt : un vrai bout de marche l'attend avant le véhicule suivant. */
    fun walksOn(j: Journey, at: Int): Boolean { val a = j.legs.getOrNull(at) ?: return false; val w = j.legs.getOrNull(at + 1) ?: return false; return a.ride && !a.sharp && a.trip != null && !w.ride && w.mode == Mode.WALK && j.legs.getOrNull(at + 2)?.let { b -> b.ride && (b.sharp || w.minutes >= 6) && Geo.meters(a.to.pt, b.from.pt) > 350 } == true }

    /** Ce changement-là, quelle que soit l'heure : la même ligne, le même arrêt, la même gare ensuite. */
    fun spot(j: Journey, at: Int) = j.legs[at].let { a -> a.line!!.id + "|" + a.toward + "|" + a.to.name + "|" + j.legs[at + 2].from.name }

    /**
     * Le même véhicule s'arrête ensuite plus près du suivant : on y reste assis.
     * @param next ses arrêts d'après, et combien de temps après la descente prévue il y est.
     */
    fun stay(j: Journey, at: Int, next: List<Pair<Call, Long>>, pace: Pace): Journey { val a = j.legs[at]; val w = j.legs[at + 1]; val b = j.legs[at + 2]
        fun feet(c: Call) = (Geo.meters(c.pt, b.from.pt) * 1.3 / pace.ms * 1000).toLong() + 60_000
        val room = if (b.sharp) Journey.AHEAD * 60_000L else 0L; val old = w.end - w.start
        val best = next.filter { (c, d) -> !c.skipped && feet(c) <= old - 120_000 && a.end + d + feet(c) + minOf(room, b.start - w.end) <= b.start }.minByOrNull { (c, _) -> feet(c) } ?: return j
        val (c, d) = best; val more = next.takeWhile { it.first !== c } + best; val end = a.end + d
        fun Call.late(x: Long) = copy(arr = a.end + x, dep = a.end + x, arrPlan = a.planEnd + x, depPlan = a.planEnd + x)
        val calls = a.calls + more.map { (x, t) -> x.late(t) }
        val legs = j.legs.toMutableList(); legs[at] = a.copy(to = calls.last(), end = end, planEnd = a.planEnd + d, calls = calls, path = a.path + more.map { it.first.pt })
        legs[at + 1] = w.copy(from = calls.last(), start = end, end = end + feet(c), planStart = end, planEnd = end + feet(c), meters = (Geo.meters(c.pt, b.from.pt) * 1.3).toInt(), path = listOf(c.pt, b.from.pt), steps = emptyList())
        return j.copy(legs = legs).settled() }

    /** Ce qui se suit de près, ensemble : rien de plus long que cette durée dans un même lot. */
    fun <T> batches(l: List<T>, span: Long, time: (T) -> Long): List<List<T>> { val out = ArrayList<MutableList<T>>(); for (x in l.sortedBy(time)) { val b = out.lastOrNull(); if (b != null && time(x) - time(b[0]) <= span) b += x else out += mutableListOf(x) }; return out }

    /** Assez de marche, à un bout, pour qu'un bus y prenne sa place. */
    fun far(l: Leg?) = l != null && !l.ride && l.minutes > 8
    /**
     * Le bus de quartier, puis le train : une longue marche vers la gare, ou depuis elle, laisse sa place.
     * @param there les bus qui mènent à la gare du départ ; @param back ceux qui partent de la gare d'arrivée.
     */
    fun fed(j: Journey, there: List<Journey>, back: List<Journey>): Journey { val a = j.rides.firstOrNull() ?: return j; val z = j.rides.last(); var x = j
        if (far(j.legs.first())) there.filter { it.end <= a.start - if (a.sharp) Journey.AHEAD * 60_000L else 60_000L }.maxWithOrNull(compareBy({ it.start }, { -it.end }))?.let { x = x.copy(legs = it.legs + x.legs.drop(1), ref = null) }
        if (far(j.legs.last())) back.filter { it.start >= z.end }.minByOrNull { it.end }?.takeIf { it.end < j.end }?.let { x = x.copy(legs = x.legs.dropLast(1) + it.legs, ref = null) }
        return if (x === j) j else x.settled() }
}
