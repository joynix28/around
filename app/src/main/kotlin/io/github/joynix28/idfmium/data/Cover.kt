// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.Direct
import io.github.joynix28.idfmium.net.Local
import java.time.LocalDate

/**
 * Où l'application marche. Les réseaux de France viennent du point d'accès national ; les villes sont celles
 * où l'on a vu passer des véhicules, vérifiées chaque semaine. Rien n'est promis d'après une carte.
 */
class Cover(read: (String) -> Sequence<String>) {
    /** @param kind U ville, I cars, T trains, B bateau, C câble, S saison, K scolaire, D à la demande, N aéroport, E national. @param live 2 : son temps réel arrive jusqu'ici. */
    class Network(val name: String, val kind: Char, val regions: List<String>, val area: String, val pt: Pt, val modes: String, val lines: Int, val stops: Int, val until: LocalDate?, val live: Int, val served: Boolean, val feeds: List<String>)
    class City(val land: String, val region: String, private val names: List<String>, val pt: Pt, val people: Int, val lines: Int, val modes: String, val live: Boolean, val networks: List<String>) { val name get() = names.getOrNull(Lang.rank) ?: names[0]; fun called(q: String) = names.maxOf { Words.alike(q, it) } }

    private fun rows(n: String, f: (String) -> Sequence<String>) = f(n).filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }
    /** Les réseaux dont le téléphone lit lui-même la fiche horaire. */
    val local: List<Local.Entry> by lazy { runCatching { Local.entries(read("carnets.tsv")) }.getOrDefault(emptyList()) }
    private val own by lazy { local.filter { it.land == "FR" }.mapTo(HashSet()) { it.name } }
    val networks: List<Network> by lazy { rows("reseaux.tsv", read).filter { it.size >= 13 }.map { r -> Network(r[0], r[1].firstOrNull() ?: 'U', r[2].split(',').filter { it.isNotEmpty() }, r[3], Pt(r[4].toDouble(), r[5].toDouble()), r[6], r[7].toIntOrNull() ?: 0, r[8].toIntOrNull() ?: 0, runCatching { LocalDate.parse(r[9]) }.getOrNull(), r[10].toIntOrNull() ?: 0, r[11] == "1" || r[0] in own, r.getOrNull(13)?.split(',')?.filter { it.isNotEmpty() }?.ifEmpty { null } ?: listOf(r[12])) }.toList() }
    val cities: List<City> by lazy { rows("villes.tsv", read).filter { it.size >= 10 }.map { r -> City(r[0], r[1], r[2].split('|'), Pt(r[3].toDouble(), r[4].toDouble()), r[5].toIntOrNull() ?: 0, r[6].toIntOrNull() ?: 0, r[7], r[8] == "1", r[9].split(" · ").filter { it.isNotEmpty() }) }.toList() }

    /** Les réseaux dont le temps réel se lit chez eux : flux, début de leurs numéros, genre, adresse, position. */
    val direct: List<Direct.Source> by lazy { runCatching { rows("direct.tsv", read).filter { it.size >= 6 && it[3].startsWith("https://") }.mapNotNull { r -> Direct.Kind.entries.firstOrNull { it.name == r[2] }?.let { Direct.Source(r[0], r[1], it, r[3], Pt(r[4].toDouble(), r[5].toDouble()), r.getOrNull(7).orEmpty()) } }.toList() }.getOrDefault(emptyList()) }

    /** Les réseaux publiés deux fois : par eux-mêmes, et par une région dont les horaires ont vieilli. Flux de la région, début des numéros. */
    val doubles: Map<String, List<String>> by lazy { runCatching { rows("doubles.tsv", read).filter { it.size >= 2 && it[1].isNotEmpty() }.groupBy({ it[0] }, { it[1] }) }.getOrDefault(emptyMap()) }

    private val feeds by lazy { networks.flatMap { n -> n.feeds.map { it to n } }.toMap() }
    /** Le réseau d'une ligne, d'après le flux qui la publie : « fr-gtfs-3_T1 » est à TLP, le réseau de Tarbes. */
    fun of(l: Line): Network? = feed(l.id)?.let(feeds::get)

    /** Le nom d'un réseau de ville ou de cars. La SNCF garde le sien : ses trains se nomment d'après elle. */
    fun name(id: String): String? = feed(id)?.let(feeds::get)?.takeIf { it.kind in "UISBCD" && it.name.length <= 34 }?.name

    /** Jusqu'à quand son réseau a publié ses horaires, écrit pour être lu ; rien si c'est loin. */
    fun until(l: Line): String? = of(l)?.until?.takeIf { it < LocalDate.now().plusDays(40) }?.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Lang.locale))

    companion object {
        private val suffix = Regex("--\\d+$")
        fun feed(id: String): String? = id.substringBefore('_', "").takeIf { it.startsWith("fr-") }?.drop(3)?.replace(suffix, "")
    }
}
