// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/**
 * Le véhicule que l'on attend, en route vers nous. Tout vient de sa propre course, lue en direct : on sait à
 * quel arrêt il en est, sans le deviner.
 * @param id sa course. @param calls ses arrêts jusqu'au nôtre, le dernier de la liste. @param live ses heures sont en direct ; sinon, on n'en dit rien.
 */
class Coming(val id: String, val line: Line, val calls: List<Call>, val live: Boolean) {
    private fun leaves(c: Call) = c.dep ?: c.arr ?: 0
    /** Le premier arrêt qu'il n'a pas encore quitté ; le nôtre compris. */
    private fun next(now: Long) = calls.indexOfFirst { !it.skipped && leaves(it) > now }.let { if (it < 0) calls.lastIndex else it }
    /** Il n'a pas encore quitté son départ. */
    fun parked(now: Long) = next(now) == 0 && calls.size > 1
    /** Dans combien d'arrêts il est ici : 1, c'est le prochain. */
    fun away(now: Long): Int { val i = next(now); return calls.subList(i, calls.size).count { !it.skipped } }
    /** Le dernier arrêt qu'il a quitté. */
    fun past(now: Long): Call? = calls.take(next(now)).lastOrNull { !it.skipped }

    /** Sa place, comptée en arrêts : 2.5, à mi-chemin entre le troisième et le quatrième. */
    fun place(now: Long): Double { val i = next(now); if (i == 0) return 0.0; val a = calls[i - 1]; val b = calls[i]; val from = leaves(a); val to = b.arr ?: leaves(b); return i - 1 + ((now - from).toDouble() / (to - from).coerceAtLeast(1)).coerceIn(0.0, 1.0) }

    /** Une phrase, ou rien quand ses heures ne sont pas en direct. @param here on est déjà à l'arrêt ; sinon, on y va encore. */
    fun words(now: Long, here: Boolean = true): String? { if (!live || calls.size < 2 || leaves(calls.last()) < now) return null
        if (parked(now)) return calls[0].let { c -> tr("Part de ${c.name} à ${Times.hm(leaves(c), c.clock)}", "Leaves ${c.name} at ${Times.hm(leaves(c), c.clock)}") }
        val n = away(now); return if (n <= 1) tr("Prochain arrêt : le vôtre", "Next stop: yours") else (if (here) tr("À $n arrêts d'ici", "$n stops away") else tr("À $n arrêts du vôtre", "$n stops from yours")) + (past(now)?.let { tr(", après ", ", past ") + it.name } ?: "") }

    companion object {
        /** Coupe la course à notre arrêt : le même quai, ou le même nom tout près, à l'heure que l'on attend. */
        fun of(l: Leg, id: String, calls: List<Call>, live: Boolean): Coming? {
            val at = calls.withIndex().filter { (_, c) -> !c.skipped && (c.zone != null && c.zone == l.from.zone || Geo.meters(c.pt, l.from.pt).let { it < 90 || it < 420 && Words.alike(c.name, l.from.name) > 0.6 }) }
                .minByOrNull { (_, c) -> kotlin.math.abs((c.depPlan ?: c.dep ?: c.arr ?: 0) - l.planStart) } ?: return null
            // Une boucle repasse au même arrêt : loin de l'heure attendue, ce n'est pas notre passage.
            if (kotlin.math.abs((at.value.depPlan ?: at.value.dep ?: at.value.arr ?: 0) - l.planStart) > 1_200_000) return null
            return Coming(id, l.line!!, calls.take(at.index + 1), live)
        }
    }
}
