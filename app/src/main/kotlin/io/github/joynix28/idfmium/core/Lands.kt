// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.util.Locale

/** Un contour que l'on peut dessiner, et dont on sait dire s'il contient un point. */
class Outline(val rings: List<List<Pt>>) {
    val south = rings.minOf { r -> r.minOf { it.lat } }; val north = rings.maxOf { r -> r.maxOf { it.lat } }; val west = rings.minOf { r -> r.minOf { it.lon } }; val east = rings.maxOf { r -> r.maxOf { it.lon } }
    operator fun contains(p: Pt): Boolean { if (p.lat !in south..north || p.lon !in west..east) return false
        return rings.any { r -> var on = false; var j = r.lastIndex; for (i in r.indices) { val a = r[i]; val b = r[j]; if ((a.lat > p.lat) != (b.lat > p.lat) && p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon) on = !on; j = i }; on } }
}

/** Les pays et les régions de France, avec leurs contours. Lus dans l'application, sans réseau, la première fois qu'on les demande. */
object Lands {
    class Region(val code: String, val name: String, shape: () -> Outline) { val shape by lazy(shape) }
    @Volatile var read: (String) -> Sequence<String> = { emptySequence() }
    private fun rows(n: String) = read(n).filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }.toList()
    private fun shape(l: List<String>, fine: Int = 3) = Outline(l.map { Geo.decode(it, fine) })
    val shapes: Map<String, Outline> by lazy { rows("pays.tsv").filter { it.size > 1 }.associate { it[0] to shape(it.drop(1)) } }
    /** Le reste de la Terre, à grands traits, pour la mappemonde. L'outre-mer et les îles lointaines des pays d'Europe y sont aussi. */
    val far: Map<String, Outline> by lazy { rows("terre.tsv").filter { it.size > 1 }.associate { it[0] to shape(it.drop(1), 2) } }
    val regions: List<Region> by lazy { rows("regions.tsv").filter { it.size > 2 }.map { r -> Region(r[0], r[1]) { shape(r.drop(2)) } } }

    /** Le nom du pays dans la langue de l'application. */
    fun name(code: String): String = Locale("", code).getDisplayCountry(Lang.locale).ifEmpty { code }

    /** L'outre-mer, à grands traits : ces îles sont loin de tout voisin. */
    private fun islands(p: Pt) = p.lat in -21.6..-20.7 && p.lon in 55.1..55.95 || p.lat in -13.2..-12.4 && p.lon in 44.8..45.5 || p.lat in 14.3..16.6 && p.lon in -61.9..-60.7 || p.lat in 17.8..18.2 && p.lon in -63.2..-62.7 || p.lat in 2.0..6.0 && p.lon in -54.7..-51.5 || p.lat in 46.7..47.2 && p.lon in -56.5..-56.0 || p.lat in -23.5..-19.0 && p.lon in 163.0..168.5 || p.lat in -28.0..-7.0 && p.lon in -155.0..-134.0
    @Volatile private var last: Pair<Pt, String?>? = null
    /** Le pays de ce point. Un point en mer, tout près d'une côte simplifiée, n'en a pas : on garde alors le plus proche à dix kilomètres. */
    fun at(p: Pt): String? { last?.takeIf { Geo.meters(it.first, p) < 300 }?.let { return it.second }
        val c = when { islands(p) -> "FR"; else -> shapes.entries.firstOrNull { p in it.value }?.key ?: listOf(0.0, 90.0, 180.0, 270.0).firstNotNullOfOrNull { b -> val q = Geo.move(p, b, 6_000.0); shapes.entries.firstOrNull { q in it.value }?.key } }
        last = p to c; return c }
    fun french(p: Pt) = at(p) == "FR"
    fun region(p: Pt): Region? = regions.firstOrNull { p in it.shape }
}
