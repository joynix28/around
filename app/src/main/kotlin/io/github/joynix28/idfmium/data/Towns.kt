// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*
import kotlin.math.log10

/** Une ville. @param people ses habitants ; @param land son pays ; @param code son numéro officiel et [area] son département, en France. */
class Town(val name: String, val pt: Pt, val people: Int, val land: String, val code: String = "", val area: String = "") {
    val french get() = code.isNotEmpty()
    /** On vise son centre, comme sur une carte. */
    val place get() = Place(name, area.takeIf { french && it != name } ?: Lands.name(land), pt.lat, pt.lon, Kind.TOWN, land = land.takeIf { !french })
    /** Jusqu'où l'on y est encore : une grande ville va plus loin qu'un village. */
    val reach get() = if (people > 400_000) 14_000.0 else 9_000.0
}

/** Ce que l'on cherche quand une ville est dite avec : « Lidl Tarbes », « Lisbonne Oriente ». */
class Quest(val what: String, val town: Town) {
    /** « gare de Lisbonne » : ses gares, et rien d'autre. */
    val gate get() = Words.list(what).let { l -> l.isNotEmpty() && l.all { it in gates } }
    val names by lazy { Towns.names(what) }
    /** @return ce lieu est bien dans cette ville, ou juste à côté. */
    fun near(p: Pt) = Geo.meters(town.pt, p) < town.reach
    private companion object { val gates = setOf("gare", "gares", "train", "station", "stations", "railway", "estacion", "estacao", "stazione", "bahnhof", "hauptbahnhof", "hbf", "centrale", "principale") }
}

/**
 * Les villes que l'on peut nommer, sans réseau : toutes les communes de France, et les grandes villes des autres pays
 * dans les sept langues de l'application.
 */
class Towns(communes: Sequence<String>, private val cities: List<Cover.City>) {
    // Trente-cinq mille communes : des tableaux, rangés par nom, plutôt qu'autant d'objets.
    private val areas = HashMap<String, String>(); private val names: Array<String>; private val codes: Array<String>; private val lat: FloatArray; private val lon: FloatArray; private val people: IntArray; private val keys: Array<String>; private val order: List<Int>
    init {
        val n = ArrayList<String>(36_000); val c = ArrayList<String>(36_000); val a = ArrayList<Float>(36_000); val o = ArrayList<Float>(36_000); val p = ArrayList<Int>(36_000)
        for (l in communes) { if (l.isEmpty() || l[0] == '#') continue; val r = l.split('\t'); if (l[0] == '@') { areas[r[0].drop(1)] = r[1]; continue }; if (r.size < 5) continue; n += r[1]; c += r[0]; a += r[2].toFloat(); o += r[3].toFloat(); p += (r[4].toIntOrNull() ?: 0) * 100 }
        names = n.toTypedArray(); codes = c.toTypedArray(); lat = a.toFloatArray(); lon = o.toFloatArray(); people = p.toIntArray(); keys = Array(names.size) { key(names[it]) }; order = names.indices.sortedBy { keys[it] }
    }
    private val abroad by lazy { cities.filter { it.land != "FR" }.map { c -> c to c.names.map(::key).distinct() } }

    private fun key(s: String) = Words.list(s).joinToString(" ")
    private fun town(i: Int) = Town(names[i], Pt(lat[i].toDouble(), lon[i].toDouble()), people[i], "FR", codes[i], areas[codes[i].take(3)] ?: areas[codes[i].take(2)].orEmpty())
    private fun town(c: Cover.City) = Town(c.name, c.pt, c.people * 1000, c.land)
    /** Les communes dont le nom commence ainsi : elles se suivent. */
    private fun from(k: String): Sequence<Int> { var lo = 0; var hi = order.size; while (lo < hi) { val m = (lo + hi) / 2; if (keys[order[m]] < k) lo = m + 1 else hi = m }; return (lo until order.size).asSequence().map { order[it] }.takeWhile { keys[it].startsWith(k) } }

    /** Une grande ville, ou une ville proche, passe devant ses homonymes. */
    private fun weight(people: Int, p: Pt, near: Pt?) = 0.05f * log10(people + 10f) + (near?.let { closeness(Geo.meters(it, p)) } ?: 0f)

    /** Les villes qui s'appellent ainsi, ou dont le nom commence ainsi, la plus probable d'abord. @return avec, pour chacune, 1 quand son nom est écrit en entier. */
    fun named(q: String, near: Pt?, limit: Int = 3): List<Pair<Town, Float>> { val k = key(q); if (k.length < 3) return emptyList(); val out = ArrayList<Triple<Town, Float, Float>>()
        fun add(t: Town, m: Float) { out += Triple(t, m, m + weight(t.people, t.pt, near)) }
        // Un village loin d'ici ne se devine pas : il faut l'écrire en entier.
        for (i in from(k)) { val m = Words.match(k, keys[i]); if (m == 1f || people[i] >= 5_000 || near != null && Geo.meters(near, Pt(lat[i].toDouble(), lon[i].toDouble())) < 30_000) add(town(i), m) }
        for ((c, l) in abroad) l.maxOf { Words.match(k, it) }.takeIf { it > 0.78f }?.let { add(town(c), it) }
        if (out.isEmpty() && k.length >= 5) for (i in keys.indices) if (people[i] >= 5_000 && keys[i][0] == k[0]) Words.match(k, keys[i]).takeIf { it > 0.7f }?.let { add(town(i), it) }
        val best = out.maxOfOrNull { it.third } ?: return emptyList(); return out.filter { it.third > best - 0.3f }.sortedByDescending { it.third }.take(limit).map { it.first to it.second } }

    /** La ville qui porte exactement ce nom : la plus grande, ou la plus proche. */
    private fun exact(k: String, near: Pt?): Town? = (from(k).takeWhile { keys[it] == k }.map(::town).toList() + abroad.filter { k in it.second }.map { town(it.first) }).maxByOrNull { weight(it.people, it.pt, near) }

    /** La ville écrite à un bout de la question, et ce que l'on y cherche. « rue de Lisbonne » n'est pas à Lisbonne. */
    fun split(q: String, near: Pt?): List<Quest> { val w = q.trim().split(blank).filter { it.isNotEmpty() }; if (w.size < 2 || street(q)) return emptyList(); val out = ArrayList<Quest>()
        // « Fnac de Lyon » cherche Fnac ; « mc do Lille » ne cherche pas « mc ».
        fun rest(l: List<String>, end: Boolean): String? { var r = l; while (r.size > 1) { val (x, s) = if (end) r.last() to r.dropLast(1) else r.first() to r.drop(1); if (Words.plain(x) !in links || Words.plain(s.joinToString("")).length < 3) break; r = s }; return r.joinToString(" ").trim(',', ';', '-', ' ').takeIf { s -> Words.plain(s).length >= 2 } }
        for (n in minOf(4, w.size - 1) downTo 1) { val t = exact(key(w.takeLast(n).joinToString(" ")), near) ?: continue; val r = rest(w.dropLast(n), true) ?: continue; out += Quest(r, t); break }
        for (n in minOf(4, w.size - 1) downTo 1) { val t = exact(key(w.take(n).joinToString(" ")), near) ?: continue; val r = rest(w.drop(n), false) ?: continue; out += Quest(r, t); break }
        // Une grande ville écrite au début, « Lisbonne Oriente », ne cède pas à un village écrit à la fin.
        return out.sortedByDescending { it.town.people >= 50_000 } }

    companion object {
        /** Ce que l'on dit, quand l'enseigne porte un autre nom. */
        private val nicknames = mapOf("mcdo" to listOf("McDonald's", "Mc Donald's"), "macdo" to listOf("McDonald's", "Mc Donald's"), "bk" to listOf("Burger King"), "carouf" to listOf("Carrefour"), "monop" to listOf("Monoprix"), "decat" to listOf("Decathlon"), "dekat" to listOf("Decathlon"))
        /** Ce qu'il faut demander pour trouver ce nom : « mc do » s'écrit aussi « mcdo », et l'enseigne dit McDonald's. */
        fun names(what: String): List<String> { val w = Words.plain(what).split(' '); val glued = w.joinToString(""); return nicknames[glued] ?: listOfNotNull(what, glued.takeIf { w.size > 1 && w.all { it.length < 4 } }) }
        /** Une adresse plutôt qu'un nom. */
        fun street(q: String) = Words.plain(q).split(' ').any { it in streets }
        val NONE by lazy { Towns(emptySequence(), emptyList()) }
        private val blank = Regex("[\\s,;]+")
        private val links = setOf("a", "de", "du", "des", "d", "la", "le", "les", "l", "au", "aux", "en", "sur", "in", "at", "of", "the", "em", "do", "da", "el", "del", "di", "von", "am", "van")
        private val streets = setOf("rue", "avenue", "av", "ave", "boulevard", "bd", "chemin", "allee", "allees", "impasse", "route", "square", "quai", "street", "road", "rua", "avenida", "calle", "via", "strasse", "straat")
    }
}
