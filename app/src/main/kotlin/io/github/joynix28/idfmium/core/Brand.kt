// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/**
 * Le nom qu'un voyageur lit sur le quai. Chaque pays écrit ses trains à sa façon : la Deutsche Bahn donne un
 * numéro de ligne interne, Eurostar deux codes de gare, Trenitalia deux lettres. Rien d'inventé ici : seulement
 * ce que ces codes veulent dire.
 */
object Brand {
    class Name(val name: String, val number: String = "")

    private val codes = mapOf(
        "EST" to "Eurostar", "NTV" to "Italo", "FR" to "Frecciarossa", "FA" to "Frecciargento", "FB" to "Frecciabianca", "ICN" to "IC Notte", "REG" to "Regionale", "AP" to "Alfa Pendular",
        "AVE Euromed" to "Euromed", "ECC" to "EuroCity", "ECE" to "EuroCity", "NJ" to "Nightjet", "EN" to "EuroNight", "TGV INOUI" to "TGV", "TGV Lyria" to "Lyria", "OUIGO Train Classique" to "OUIGO",
    )
    /** Des métros que leur réseau désigne par un code, et le quai par une lettre ou une couleur. */
    private val metros = mapOf("Atac" to mapOf("MEA" to "A", "MEB" to "B", "MEB1" to "B1", "MEC" to "C"), "Metropolitano de Lisboa" to mapOf("Vd" to "Verde", "Vm" to "Vermelha", "Az" to "Azul", "Am" to "Amarela"))
    /** Londres ne publie pas les couleurs de son métro avec ses horaires. */
    private val london = mapOf("Bakerloo" to 0xB36305, "Central" to 0xE32017, "Circle" to 0xFFD300, "District" to 0x00782A, "Hammersmith & City" to 0xF3A9BB, "Jubilee" to 0x7B868C, "Metropolitan" to 0x9B0056, "Northern" to 0x1A1A1A, "Piccadilly" to 0x003688, "Victoria" to 0x0098D4, "Waterloo & City" to 0x95CDBA, "Elizabeth line" to 0x6950A1, "DLR" to 0x00A4A7)

    private val spaced = Regex("^(\\p{L}[\\p{L} ]*?) \\d+$"); private val digits = Regex("\\d+"); private val british = Regex("^[A-Z]{2}\\d{6}$")
    /** « ICE 277 » → « ICE ». Rien si ce n'est pas un nom suivi d'un numéro. */
    private fun kind(s: String) = spaced.matchEntire(s)?.groupValues?.get(1)

    /** Le numéro du train, tel qu'il s'affiche : la plus longue suite de chiffres, sans ses zéros. */
    fun number(trip: String?, said: String): String { val t = trip.orEmpty().ifEmpty { said.takeIf { kind(it) != null }.orEmpty() }; if (british.matches(t)) return ""
        return digits.findAll(t).map { it.value }.fold("") { a, b -> if (b.length > a.length) b else a }.trimStart('0').takeIf { it.length in 1..6 }.orEmpty() }

    fun train(short: String?, said: String, trip: String?, agency: String, fast: Boolean = false): Name {
        val s = short.orEmpty().trim(); val n = number(trip, said); val brand = kind(said)
        val raw = when {
            "->" in s || s.isEmpty() -> brand ?: agency.takeIf { british.matches(said) || said.isEmpty() || said.length > 24 } ?: said
            // La Deutsche Bahn numérote ses lignes sans dire le train : son nom se devine à sa vitesse.
            s.all(Char::isDigit) -> brand ?: if (agency.startsWith("DB Fernverkehr") || agency.startsWith("Deutsche Bahn")) (if (fast) "ICE" else "IC") else s
            else -> kind(s) ?: s
        }
        return Name(codes[raw] ?: raw, n)
    }

    fun metro(short: String, agency: String) = metros.entries.firstOrNull { agency.startsWith(it.key) }?.value?.get(short) ?: short
    fun color(name: String, agency: String): Int? = if ("TfL" in agency || agency.startsWith("London Underground") || agency == "Elizabeth line" || agency.startsWith("Docklands")) london[name]?.let { it or (0xFF shl 24) } else null

    /** Un nom trop long pour une plaque : les premiers mots qui tiennent. */
    fun fit(s: String, max: Int = 14): String { val t = s.replace('_', ' ').trim().let { if (it.length > max) it.substringBefore(" (") else it }; if (t.length <= max) return t; val w = t.split(' '); var out = w[0]; for (x in w.drop(1)) { if (out.length + 1 + x.length > max) break; out += " $x" }; return out.take(max).trimEnd('&', ' ', '-') }
}
