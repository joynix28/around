// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.net.Http
import io.github.joynix28.idfmium.net.attempt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Les lignes, les arrêts, les tracés et les sorties, plus frais que ceux livrés avec l'application.
 *
 * Le dépôt les refait chaque semaine à partir des données ouvertes (voir .github/workflows/donnees.yml). Le
 * téléphone regarde la date une fois par jour ; si elle a changé, il prend tout le lot, le vérifie, et ne
 * remplace l'ancien que s'il est entier. Un lot qui fait tomber l'application au démarrage est jeté au suivant.
 */
class Fresh(private val dir: File, private val shipped: (String) -> Sequence<String>, private val flag: (Boolean?) -> Boolean) {
    private val now = File(dir, "lot"); private val next = File(dir, "lot.neuf")
    private val whole get() = FILES.all { File(now, it).length() > 0 }
    private fun day(l: Sequence<String>) = l.firstOrNull { it.isNotEmpty() && it[0] != '#' }.orEmpty().trim()

    /** Le lot du téléphone n'est lu que s'il est entier, plus récent que celui de l'application, et n'a jamais fait de mal. */
    private val use: Boolean = runCatching { if (flag(null)) { now.deleteRecursively(); flag(false) }; whole && day(File(now, "date.tsv").readLines().asSequence()) > day(shipped("date.tsv")) }.getOrDefault(false)
    @Volatile private var fresh = use
    fun read(name: String): Sequence<String> = if (fresh && (name in FILES || name in MORE && File(now, name).length() > 0)) File(now, name).let { f -> sequence { f.bufferedReader().use { r -> while (true) yield(r.readLine() ?: break) } } } else shipped(name)
    /** À appeler avant de lire le lot, puis après : une chute entre les deux le condamne. */
    fun trying(on: Boolean) { if (fresh) flag(on) }

    /** @return un nouveau lot est en place. */
    suspend fun check(): Result<Boolean> = attempt { withContext(Dispatchers.IO) {
        val have = day(read("date.tsv")); val there = day(Http.get(HOME + "date.tsv", timeout = 15_000).lineSequence()); if (there <= have) return@withContext false
        next.deleteRecursively(); next.mkdirs()
        for (f in FILES + MORE) { val t = Http.get(HOME + f, timeout = 60_000); val rows = t.lineSequence().count { it.isNotEmpty() && it[0] != '#' }; val old = shipped(f).count { it.isNotEmpty() && it[0] != '#' }
            // Un lot deux fois plus petit que celui d'origine n'est pas une mise à jour, c'est une panne.
            if (rows < old * 0.7) error("$f : $rows lignes au lieu de $old"); File(next, f).writeText(t) }
        now.deleteRecursively(); if (!next.renameTo(now)) error("remplacement impossible"); fresh = true; true } }

    companion object {
        const val HOME = "https://raw.githubusercontent.com/joynix28/idfmium/main/app/src/main/assets/donnees/"
        val FILES = listOf("lignes.tsv", "arrets.tsv", "gares.tsv", "rails.tsv", "voitures.tsv", "sorties.tsv", "quais.tsv", "confort.tsv", "affluence.tsv", "date.tsv")
        /** Venus après : un lot pris par une version d'avant ne les a pas, et reste bon. */
        val MORE = listOf("reseaux.tsv", "villes.tsv", "direct.tsv", "doubles.tsv", "carnets.tsv", "portes.tsv")
    }
}
