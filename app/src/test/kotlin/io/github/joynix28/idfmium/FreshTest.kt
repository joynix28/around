// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.data.Fresh
import io.github.joynix28.idfmium.net.Http
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

/** Un nouveau lot de données ne remplace l'ancien que s'il est entier, et ne fait jamais tomber l'application deux fois. */
class FreshTest {
    private val dir = Files.createTempDirectory("lot").toFile(); private var bad = false
    private fun shipped(n: String) = if (n == "date.tsv") sequenceOf("# jour", "2026-12-01") else sequenceOf("# titre") + (1..100).asSequence().map { "ancien\t$it" }
    private fun fresh() = Fresh(dir, ::shipped) { v -> val old = bad; if (v != null) bad = v; old }
    private fun serve(day: String, rows: Int) { Http.forget(); Http.carrier = { url, _, _ -> 200 to if (url.endsWith("date.tsv")) "# jour\n$day\n" else "# titre\n" + (1..rows).joinToString("\n") { "nouveau\t$it" } } }
    @After fun off() { Http.carrier = null; dir.deleteRecursively() }

    @Test fun `le meme jour, rien ne bouge`() = runBlocking { serve("2026-12-01", 100); val f = fresh(); assertEquals(false, f.check().getOrThrow()); assertEquals("ancien\t1", f.read("lignes.tsv").elementAt(1)) }

    @Test fun `un lot plus recent sert tout de suite, et au prochain demarrage`() = runBlocking { serve("2027-01-04", 104); assertEquals(true, fresh().check().getOrThrow()); val f = fresh(); assertEquals("nouveau\t1", f.read("lignes.tsv").elementAt(1)); assertEquals("2027-01-04", f.read("date.tsv").elementAt(1)); assertEquals(false, f.check().getOrThrow()) }

    @Test fun `un lot ampute est refuse`() = runBlocking { serve("2027-01-04", 40); val f = fresh(); assertTrue(f.check().isFailure); assertEquals("ancien\t1", f.read("arrets.tsv").elementAt(1)); assertEquals("ancien\t1", fresh().read("arrets.tsv").elementAt(1)) }

    @Test fun `un lot qui a fait tomber l'application est jete`() = runBlocking { serve("2027-01-04", 104); fresh().check().getOrThrow(); val f = fresh(); assertEquals("nouveau\t1", f.read("lignes.tsv").elementAt(1)); f.trying(true)
        val g = fresh(); assertEquals("ancien\t1", g.read("lignes.tsv").elementAt(1)); assertFalse(bad) }
}
