// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Des fichiers pris à la source et gardés sur le téléphone. Vieux, ils sont repris ; sans réseau, ou si la
 * nouvelle copie est abîmée, la dernière bonne sert encore.
 */
class Shelf(private val dir: File) {
    init { dir.mkdirs() }
    private fun file(name: String) = File(dir, name)

    /** Âge de la copie en jours, ou null si elle n'existe pas. */
    fun age(name: String): Double? = file(name).takeIf { it.exists() }?.let { (System.currentTimeMillis() - it.lastModified()) / 86_400_000.0 }
    fun read(name: String): String? = runCatching { file(name).takeIf { it.exists() }?.readText() }.getOrNull()

    /** Écrit d'abord à côté, puis remplace d'un coup : une coupure ne laisse jamais un fichier à moitié. */
    fun write(name: String, text: String): Boolean = runCatching { val t = file("$name.neuf"); t.writeText(text); if (!t.renameTo(file(name))) { file(name).delete(); t.renameTo(file(name)) } else true }.getOrDefault(false)
    fun drop(name: String) { file(name).delete() }

    /** Un fichier compressé, gardé tel quel. Une autre empreinte est une autre version : l'ancienne s'en va. */
    suspend fun pack(name: String, mark: String, url: String): ByteArray? = withContext(Dispatchers.IO) { val f = file("$name-$mark.gz"); if (f.length() > 0) return@withContext f.readBytes()
        val old = dir.listFiles { x -> x.name.startsWith("$name-") && x.name.endsWith(".gz") }.orEmpty(); val b = attempt { Http.bytes(url, timeout = 20_000) }.getOrNull()?.takeIf { it.size > 40 && it[0] == 0x1F.toByte() && it[1] == 0x8B.toByte() }
        // Sans réseau, la version d'avant vaut mieux que rien : ses jours de service sont écrits dedans.
        if (b == null) old.maxByOrNull { it.lastModified() }?.readBytes() else { val t = file("$name.neuf"); t.writeBytes(b); if (t.renameTo(f)) old.forEach { it.delete() }; b } }

    /** @param ok dit si la nouvelle copie est entière. */
    suspend fun text(name: String, url: String, days: Int, ok: (String) -> Boolean = { it.isNotBlank() }): String? = withContext(Dispatchers.IO) {
        val a = age(name); if (a != null && a < days) read(name)?.let { return@withContext it }
        attempt { Http.get(url, timeout = 25_000) }.getOrNull()?.takeIf(ok)?.also { write(name, it) } ?: read(name)
    }
}
