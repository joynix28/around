// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/** Dans une recherche, ce que gagne un endroit d'être proche. */
fun closeness(meters: Double): Float { val km = meters / 1000; return when { km < 1.5 -> 0.20f; km < 6 -> 0.15f; km < 20 -> 0.08f; km < 50 -> 0.03f; else -> 0f } }

/**
 * Les quinze mille arrêts d'Île-de-France, cherchés sur le téléphone : réponse immédiate, sans réseau,
 * fautes de frappe comprises. Chaque mot distinct n'est comparé qu'une fois à ce qui est tapé.
 */
class StopIndex(tsv: Sequence<String>) {
    class Row(val zone: String, val name: String, val town: String, val lat: Float, val lon: Float, val lines: IntArray, val words: IntArray, /** 0 nom, 1 autre nom, 2 ville. */ val field: ByteArray) {
        val pt get() = Pt(lat.toDouble(), lon.toDouble())
        /** Modes desservis, un bit chacun. */
        var modes = 0
    }

    private val dict = HashMap<String, Int>(12_000)
    private val vocab = ArrayList<String>(12_000)
    private val alias = HashMap<Int, Int>(60_000)
    val rows: List<Row>
    private val byZone: Map<String, Int>

    init {
        val out = ArrayList<Row>(16_000)
        for (l in tsv) {
            if (l.isEmpty() || l[0] == '#') continue
            val c = l.split('\t'); if (c.size < 6) continue
            val w = ArrayList<Int>(8); val f = ArrayList<Byte>(8)
            fun add(s: String, field: Byte) = Words.list(s).forEach { x -> val k = word(x); if (w.indices.none { i -> w[i] == k && f[i] <= field }) { w += k; f += field } }
            add(c[1], 0); c.getOrNull(6)?.split('|')?.forEach { add(it, 1) }; add(c[2], 2)
            c.getOrNull(7)?.split(',')?.forEach { q -> q.toIntOrNull()?.let { alias[it] = out.size } }
            val row = Row(c[0], c[1], c[2], c[3].toFloat(), c[4].toFloat(), c[5].split(',').mapNotNull { it.toIntOrNull() }.toIntArray(), w.toIntArray(), f.toByteArray())
            for (n in row.lines) Book["$n"]?.let { row.modes = row.modes or (1 shl it.mode.ordinal) }
            out += row
        }
        rows = out; byZone = out.withIndex().associate { it.value.zone to it.index }
    }

    private fun word(s: String) = dict.getOrPut(s) { vocab += s; vocab.size - 1 }

    /** Accepte un numéro d'arrêt, de quai ou de zone, avec ou sans préfixe. */
    fun find(raw: String?): Row? {
        val n = raw?.trimEnd(':')?.substringAfterLast(':') ?: return null
        return (byZone[n] ?: n.toIntOrNull()?.let { alias[it] })?.let { rows[it] }
    }

    /** Les numéros de ses quais. */
    fun quays(r: Row): List<String> { val i = byZone[r.zone] ?: return emptyList(); return alias.entries.filter { it.value == i }.map { "${it.key}" } }

    fun place(r: Row) = Place(r.name, if (Words.plain(r.town) == Words.plain(r.name)) "" else r.town, r.lat.toDouble(), r.lon.toDouble(), Kind.STOP, "IDFM:" + r.zone, lines(r).map { it.id }, modes(r), "IDFM")
    /** Un car de remplacement porte le nom du train qu'il remplace, et ne fait pas une ligne de plus. */
    fun lines(r: Row): List<Line> = r.lines.map { "$it" }.mapNotNull { Book[it] }.filter { Book.open(it) }.let { l -> l.filterNot { b -> b.mode == Mode.BUS && l.any { it.mode.rail && it.name == b.name && it.network == b.network } } }.sortedWith(Book.order)
    fun modes(r: Row): List<Mode> = Mode.entries.filter { r.modes and (1 shl it.ordinal) != 0 }

    private val rail = listOf(Mode.METRO, Mode.RER, Mode.TRAIN, Mode.TGV, Mode.TRAM).sumOf { 1 shl it.ordinal }
    private val heavy = listOf(Mode.RER, Mode.TRAIN, Mode.TGV).sumOf { 1 shl it.ordinal }
    fun isRail(r: Row) = r.modes and rail != 0

    /** Mots qui disent quel genre d'arrêt on cherche, plutôt que son nom. */
    private val hints = mapOf("gare" to heavy, "rer" to (1 shl Mode.RER.ordinal), "metro" to (1 shl Mode.METRO.ordinal), "tram" to (1 shl Mode.TRAM.ordinal), "tramway" to (1 shl Mode.TRAM.ordinal), "train" to heavy, "transilien" to heavy, "bus" to ((1 shl Mode.BUS.ordinal) or (1 shl Mode.NIGHT.ordinal)), "arret" to -1, "station" to rail, "noctilien" to (1 shl Mode.NIGHT.ordinal))

    class Hit(val row: Row, val score: Float)

    fun search(q: String, near: Pt?, limit: Int = 20, known: Set<String> = emptySet()): List<Hit> {
        val tokens = Words.list(q).take(7); if (tokens.isEmpty()) return emptyList()
        val n = vocab.size
        val table = tokens.map { t -> FloatArray(n).also { a -> for (i in 0 until n) a[i] = Words.match(t, vocab[i]) } }
        val numbers = tokens.map { t -> Book.search(t).filter { Words.plain(it.name).replace(" ", "") == t }.mapNotNull { it.id.drop(1).toIntOrNull() }.toIntArray() }
        val out = ArrayList<Hit>()
        for (r in rows) {
            var sum = 0f; var missed = 0; var named = 0; var seen = 0; var first = false
            for ((k, a) in table.withIndex()) {
                var best = 0f; var where = -1
                for (i in r.words.indices) { val m = a[r.words[i]]; if (m > 0f) { val w = m * when (r.field[i].toInt()) { 0 -> 1f; 1 -> 0.93f; else -> 0.80f }; if (w > best) { best = w; where = i } } }
                val hint = hints[tokens[k]]; if (hint != null && best < 0.8f && r.modes and hint != 0) { best = maxOf(best, 0.78f); where = maxOf(where, -1) }
                if (best < 0.7f && numbers[k].isNotEmpty() && r.lines.any { it in numbers[k] }) best = 0.72f
                if (best == 0f) { missed++; if (missed > (if (tokens.size >= 4) 1 else 0)) break } else {
                    sum += best
                    if (where >= 0 && r.field[where] < 2) { named++; if (where == 0) first = true; if (r.field[where].toInt() == 0) seen = seen or (1 shl where.coerceAtMost(30)) }
                }
            }
            if (missed > (if (tokens.size >= 4) 1 else 0) || named == 0 && tokens.size > 1 && sum < 0.75f * tokens.size) continue
            var s = sum / (tokens.size + missed)
            // Le nom entier tapé vaut mieux qu'un bout de nom : « Nation » avant « Nationale ».
            val names = r.field.count { it.toInt() == 0 }
            s += 0.22f * (Integer.bitCount(seen).toFloat() / names.coerceAtLeast(1)); if (first) s += 0.05f; if (named == 0) s -= 0.18f
            if (r.modes and heavy != 0) s += 0.13f else if (r.modes and rail != 0) s += 0.10f
            s += 0.05f * (minOf(r.lines.size, 12) / 12f)
            if (near != null) s += closeness(Geo.meters(near, r.pt))
            if (r.zone in known) s += 0.30f
            out += Hit(r, s)
        }
        out.sortByDescending { it.score }
        return if (out.size > limit) out.subList(0, limit) else out
    }

    fun near(p: Pt, meters: Double, limit: Int = 30): List<Pair<Row, Double>> {
        val dLat = meters / 110_540; val dLon = meters / (111_320 * Math.cos(Math.toRadians(p.lat)))
        return rows.asSequence().filter { Math.abs(it.lat - p.lat) <= dLat && Math.abs(it.lon - p.lon) <= dLon }.map { it to Geo.meters(p, it.pt) }.filter { it.second <= meters }.sortedBy { it.second }.take(limit).toList()
    }

    /** Les gares où passent le plus de lignes de train, de RER et de métro. Comptées, pas choisies. */
    val big: List<Row> by lazy { rows.filter { it.modes and heavy != 0 }.sortedByDescending { r -> lines(r).filter { Book.open(it) }.distinctBy { it.mode.name + it.name }.sumOf { (if (it.mode.heavy) 3 else if (it.mode.rail) 2 else 0).toInt() } }.take(8) }

    /** Le moins d'arrêts possible où, à eux tous, passent toutes ces lignes. */
    fun cover(want: Collection<Line>): List<Row> { val left = want.mapNotNullTo(HashSet()) { it.id.drop(1).toIntOrNull() }; val out = ArrayList<Row>(); val pool = rows.filter { r -> r.lines.any { it in left } }
        while (left.isNotEmpty()) { val b = pool.maxByOrNull { r -> r.lines.count { it in left } * 100 - r.lines.size } ?: break; val g = b.lines.filter { it in left }; if (g.isEmpty()) break; out += b; left -= g.toSet() }; return out }

    fun on(line: Line): List<Row> { val n = line.id.drop(1).toIntOrNull() ?: return emptyList(); return rows.filter { n in it.lines } }
}

/** Les gares du reste de la France. */
class Stations(tsv: Sequence<String>) {
    private class Row(val uic: String, val name: String, val words: List<String>, val lat: Double, val lon: Double, val big: Boolean) { val pt get() = Pt(lat, lon); fun place(what: String = tr("Gare", "Station")) = Place(name, what, lat, lon, Kind.STOP, "SNCF:$uic", modes = listOf(Mode.TRAIN), via = "SNCF") }
    private val rows = tsv.filter { it.isNotEmpty() && it[0] != '#' }.mapNotNull { l -> val c = l.split('\t'); if (c.size < 4) null else Row(c[0], c[1], Words.list(c[1]), c[2].toDouble(), c[3].toDouble(), c.getOrNull(4) == "1") }.toList()

    fun search(q: String, limit: Int = 6): List<Pair<Place, Float>> {
        val t = Words.list(q).filter { it != "gare" && it != "train" && it != "tgv" }.ifEmpty { return emptyList() }
        return rows.mapNotNull { r ->
            val s = t.map { x -> r.words.maxOfOrNull { w -> Words.match(x, w) } ?: 0f }; if (s.any { it == 0f }) return@mapNotNull null
            r.place() to (s.average().toFloat() + 0.2f * t.size.coerceAtMost(r.words.size) / r.words.size + if (r.big) 0.16f else 0f)
        }.sortedByDescending { it.second }.take(limit)
    }

    /** Le code de la gare qui est là, s'il y en a une. */
    fun uic(p: Pt, meters: Double = 420.0): String? = rows.asSequence().filter { Math.abs(it.lat - p.lat) < 0.006 && Math.abs(it.lon - p.lon) < 0.009 }.map { it to Geo.meters(p, Pt(it.lat, it.lon)) }.filter { it.second <= meters }.minByOrNull { it.second }?.first?.uic
    /** Celles d'un morceau de carte. */
    fun inside(a: Pt, b: Pt, limit: Int): List<Place> = Area(a, b).let { z -> rows.asSequence().filter { it.pt in z } }.sortedByDescending { it.big }.take(limit).map { it.place("") }.toList()

    /** De la plus proche à la plus lointaine. « Tarbes Boulevard Martinet » est l'arrêt des cars, à deux pas de « Tarbes » : la gare, c'est elle. */
    fun near(p: Pt, meters: Double): List<Place> { val l = rows.filter { Geo.meters(p, it.pt) <= meters }; return l.filterNot { r -> l.any { r.name.startsWith(it.name + " ") && Geo.meters(it.pt, r.pt) < 600 } }.sortedBy { Geo.meters(p, it.pt) }.map { it.place() } }
}
