// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*

/** Les données ouvertes embarquées : tout ce que l'application sait sans réseau. Lues une fois, quand on en a besoin. */
class OpenData(private val read: (String) -> Sequence<String>) {
    init { Book.load(read("lignes.tsv")) }
    val stops by lazy { StopIndex(read("arrets.tsv")) }
    val stations by lazy { Stations(read("gares.tsv")) }
    val rails by lazy { Rails(read("rails.tsv")) }
    val day by lazy { read("date.tsv").firstOrNull { it.isNotEmpty() && it[0] != '#' }.orEmpty() }

    private fun rows(name: String) = read(name).filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }

    // --- Où monter

    private class Seat(val target: String, val car: Int, val of: Int, val by: String)
    private val seats: Map<String, List<Seat>> by lazy { rows("voitures.tsv").filter { it.size >= 4 }.groupBy({ it[0] }, { Seat(it[1], it[2].toIntOrNull() ?: 0, it[3].toIntOrNull() ?: 0, it.getOrElse(4) { "" }) }) }
    private val exits: Map<String, Exit> by lazy { rows("sorties.tsv").filter { it.size >= 5 }.associate { it[0] to Exit(it[1], it[2], it[3].toDouble(), it[4].toDouble(), it[0]) } }
    fun exit(id: String): Exit? = exits[id]

    private fun board(s: Seat): Board? = if (s.of < 2) null else Board(s.car, s.of, when { s.car <= (s.of + 2) / 3 -> Board.Zone.FRONT; s.car > s.of - (s.of + 2) / 3 -> Board.Zone.BACK; else -> Board.Zone.MIDDLE }, s.by)

    /** @param quay où l'on descend. @param next le quai du véhicule suivant, sinon on va vers [goal]. */
    fun seat(quay: String?, next: String?, goal: Pt?, wheelchair: Boolean): Pair<Board, Exit?>? {
        val all = seats[quay ?: return null]?.let { l -> if (wheelchair) l.filter { it.by == "A" }.ifEmpty { l } else l } ?: return null
        if (next != null) return all.firstOrNull { it.target == "s$next" }?.let { s -> board(s)?.let { it to null } }
        val g = goal ?: return null
        val best = all.mapNotNull { s -> if (s.target[0] == 'a') exits[s.target.substring(1)]?.let { s to it } else null }.minByOrNull { (_, e) -> Geo.meters(g, Pt(e.lat, e.lon)) } ?: return null
        return board(best.first)?.let { it to best.second }
    }

    fun exitsOf(quays: Collection<String>): List<Exit> = quays.flatMap { seats[it].orEmpty() }.mapNotNull { if (it.target[0] == 'a') exits[it.target.substring(1)] else null }.distinct().sortedBy { it.number.toIntOrNull() ?: 99 }

    // --- Confort

    class Comfort(val toilets: Boolean, val pt: Pt, val note: String)
    val comforts: List<Comfort> by lazy { rows("confort.tsv").filter { it.size >= 3 }.map { Comfort(it[0] == "T", Pt(it[1].toDouble(), it[2].toDouble()), it.getOrElse(3) { "" }) }.toList() }

    /** L'affluence habituelle à l'entrée, heure par heure, de 0 à 99. @param day 0 ouvré, 1 samedi, 2 dimanche. */
    private val crowds: Map<String, List<String>> by lazy { rows("affluence.tsv").filter { it.size >= 4 }.associate { it[0] to it.drop(1) } }
    fun crowd(zone: String, day: Int): IntArray? = crowds[zone]?.getOrNull(day)?.takeIf { it.length == 48 }?.let { s -> IntArray(24) { s.substring(it * 2, it * 2 + 2).toInt() } }?.takeIf { a -> a.count { it > 0 } > 8 }
}
