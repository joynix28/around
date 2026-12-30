// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*

/** Ce qu'un tableau de départs montre. */
enum class Show { TRAINS, METRO, TRAM, BUS, ALL;
    fun has(m: Mode) = when (this) { TRAINS -> m.heavy; METRO -> m == Mode.METRO || m == Mode.FUNI || m == Mode.CABLE; TRAM -> m == Mode.TRAM; BUS -> m.road || m == Mode.BOAT; ALL -> true }
    fun label() = when (this) { TRAINS -> tr("Trains", "Trains"); METRO -> tr("Métro", "Metro"); TRAM -> "Trams"; BUS -> tr("Bus et cars", "Buses"); ALL -> tr("Tout", "All") }
}

/** Les mêmes règles pour l'écran de gare de l'application et pour son widget : ils montrent toujours la même chose. */
object Boards {
    /** Ce qui part d'ici, du plus attendu au moins attendu. */
    fun kinds(modes: Collection<Mode>): List<Show> = Show.entries.filter { s -> s != Show.ALL && modes.any(s::has) }
    /** Une gare montre ses trains ; une station sans train, son métro ; puis viennent les trams, et enfin les bus. */
    fun first(modes: Collection<Mode>): Show = kinds(modes).firstOrNull() ?: Show.ALL

    /** Les lignes d'un arrêt : celles du référentiel, ou celles des passages quand l'arrêt est ailleurs en France. */
    fun modes(lines: List<Line>, l: List<Departure>): List<Mode> = (lines.ifEmpty { l.map { it.line } }).map { it.mode }.distinct()

    /**
     * Les départs choisis, propres : ni passés, ni en double, ni sans destination.
     * @param kind null : tout. @param now 0 pour garder aussi ceux qui viennent de partir.
     */
    fun pick(l: List<Departure>, w: Watch?, kind: Show?, now: Long): List<Departure> = l.asSequence()
        .filter { d -> (d.time > now - 20_000 || d.atStop && d.time > now - 180_000) && d.toward.isNotBlank() && d.line.name.isNotBlank() && (kind == null || kind.has(d.line.mode)) }
        .filter { d -> w == null || (w.line == null || d.line.id == w.line) && (w.toward == null || Words.alike(d.toward, w.toward) > 0.6) && (w.platform == null || d.platform == w.platform) }
        .sortedBy { it.time }.distinctBy { listOf(it.line.id, Words.plain(it.toward), it.time / 60_000, it.mission, it.platform) }.toList()

    /** Les voies annoncées, dans l'ordre où elles se lisent. */
    fun platforms(l: List<Departure>, kind: Show?): List<String> = l.filter { kind == null || kind.has(it.line.mode) }.mapNotNull { it.platform }.distinct().sortedWith(compareBy({ it.takeWhile(Char::isDigit).toIntOrNull() ?: 999 }, { it }))
}
