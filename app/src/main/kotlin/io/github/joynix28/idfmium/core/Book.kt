// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/** Les lignes d'Île-de-France, telles que publiées. Sert partout où une ligne n'est connue que par son numéro. */
object Book {
    private var all: Map<String, Line> = emptyMap()
    private var soon: Set<String> = emptySet(); private var far: Set<String> = emptySet(); private var rer: Set<String> = emptySet(); private var ease: Map<String, Ease> = emptyMap()
    val lines: Collection<Line> get() = all.values

    fun load(tsv: Sequence<String>) {
        val s = HashSet<String>(); val f = HashSet<String>(); val e = HashMap<String, Ease>()
        all = tsv.filter { it.isNotEmpty() && it[0] != '#' }.mapNotNull { row ->
            val c = row.split('\t'); if (c.size < 6) return@mapNotNull null
            val mode = Mode.entries.firstOrNull { it.name == c[2] } ?: Mode.BUS; val color = Tint.hex(c[3]) ?: Tint.fallback(mode)
            if (c.getOrNull(6) == "1") s += c[0]; if (c.getOrNull(7) == "1") f += c[0]; if (c.size > 9 && (c[8].isNotEmpty() || c[9].isNotEmpty())) e[c[0]] = Ease(c[8].toIntOrNull(), c[9].toIntOrNull())
            // « 3B » s'affiche « 3bis », « T3a » reste « T3a ».
            val name = if (mode == Mode.METRO && c[1].endsWith("B")) c[1].dropLast(1) + "bis" else if (mode == Mode.FUNI) "Fun" else c[1]
            Line(c[0], name, mode, color, Tint.hex(c[4])?.takeIf { Tint.contrast(it, color) >= 2.6 } ?: Tint.inkOn(color), c[5])
        }.associateBy { it.id }
        soon = s; far = f; ease = e; rer = all.values.filter { it.mode == Mode.RER }.mapTo(HashSet()) { it.name }
    }

    /** Ce que le référentiel dit du confort : 1 oui, 0 non, 2 en partie. */
    class Ease(val cool: Int?, val wheels: Int?)
    fun ease(l: Line): Ease? = ease[l.id]
    /** Un train régional qui ne fait que passer en Île-de-France : il ne se dessine pas sur le plan. */
    fun regional(l: Line) = l.id in far
    fun isRer(name: String?) = name != null && name in rer

    /** Accepte « C01742 », « 1742 », « line:IDFM:C01742 », « STIF:Line::C01742: ». */
    fun id(raw: String?): String? {
        val r = raw ?: return null; val m = Regex("C\\d{5}").find(r); if (m != null) return m.value
        return r.toIntOrNull()?.let { "C%05d".format(it) }
    }

    operator fun get(raw: String?): Line? = id(raw)?.let { all[it] }
    fun open(l: Line) = l.id !in soon

    /** Ce que tout le monde connaît, dans l'ordre des plans. */
    val famous: List<Line> by lazy { all.values.filter { (it.mode.rail || it.mode == Mode.CABLE || it.mode == Mode.FUNI) && it.id !in far && it.id !in soon }.sortedWith(order) }

    val order = compareBy<Line>({ it.mode.ordinal }, { it.name.length > 4 }, { it.name.removePrefix("T").removePrefix("N").takeWhile(Char::isDigit).toIntOrNull() ?: 9999 }, { it.name })

    /** « rer a », « ligne J », « 96 », « t3a », « m14 », « noctilien 151 ». */
    fun search(q: String): List<Line> {
        val p = Words.plain(q); if (p.isEmpty()) return emptyList()
        var want: Set<Mode>? = null; val rest = ArrayList<String>()
        for (w in p.split(' ')) when (w) { "rer" -> want = setOf(Mode.RER); "metro", "m" -> want = setOf(Mode.METRO); "tram", "tramway", "t" -> want = setOf(Mode.TRAM); "bus" -> want = setOf(Mode.BUS, Mode.NIGHT); "noctilien" -> want = setOf(Mode.NIGHT); "train", "transilien" -> want = setOf(Mode.TRAIN, Mode.RER); "ligne", "la", "le" -> {}; else -> rest += w }
        val name = rest.joinToString(""); if (name.isEmpty()) return if (want == null) emptyList() else all.values.filter { it.mode in want }.sortedWith(order).take(20)
        if (name.length > 7) return emptyList()
        fun n(l: Line) = Words.plain(l.name).replace(" ", "")
        val hits = all.values.filter { l -> (want == null || l.mode in want) && l.id !in soon }.mapNotNull { l ->
            val k = n(l); val s = when { k == name -> 3; l.mode == Mode.TRAM && "t$name" == k && want != null -> 3; l.mode == Mode.METRO && "m$k" == name -> 3; l.mode == Mode.NIGHT && want != null && k == "n$name" -> 3; name.length >= 2 && name.any(Char::isDigit) && k.startsWith(name) -> 1; else -> 0 }
            if (s == 0 || name.length == 1 && name[0].isLetter() && !l.mode.heavy) null else l to s
        }
        return hits.sortedWith(compareByDescending<Pair<Line, Int>> { it.second }.thenBy(order) { it.first }).map { it.first }.take(12)
    }
}
