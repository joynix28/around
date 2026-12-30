// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream

/** Les vraies fiches du dépôt, toutes : un robot les refait chaque nuit, et rien ne part si le téléphone ne sait pas les lire. */
class CarnetsTest {
    private val root = listOf(File(".."), File(".")).first { File(it, "donnees/carnets").exists() }
    private val all = Local.entries(File(root, "app/src/main/assets/donnees/carnets.tsv").readLines().asSequence())
    @After fun close() { Local.table = { emptyList() }; Http.carrier = null; Http.forget() }

    @Test fun `chaque fiche du depot donne des passages et des lignes`() = runBlocking {
        Lang.forced = "fr"; Http.carrier = { _, _, _ -> 503 to "" }; val mute = ArrayList<String>(); assertTrue("${all.size} fiches", all.size >= 30)
        for (e in all) { Local.table = { listOf(e) }; val b = File(root, "donnees/carnets/${e.file}.gz").readBytes(); Local.load = { b }; val today = LocalDate.now(e.zone)
            // Une fiche d'été ou d'hiver dort hors de sa saison : on la lit alors dans sa première semaine.
            // Une fiche reconduite doit donner ses heures avant comme après son dernier jour publié.
            val spans = listOf(maxOf(today, e.from)) + if (e.to > e.sure) listOf(e.sure.plusDays(4)) else emptyList()
            val rows = GZIPInputStream(b.inputStream()).bufferedReader().readLines().map { it.split('\t') }; val stops = rows.filter { it[0] == "S" }; val some = stops.filterIndexed { i, _ -> i % maxOf(1, stops.size / 12) == 0 }
            // Un bateau ou une navette peut se taire une semaine entière : sa fiche le dit, et ce n'est pas une panne.
            val born = LocalDate.parse(rows.first { it[0] == "N" }[4]); val masks = rows.filter { it[0] == "C" }.map { BigInteger(it[1], 16) }; fun runs(d: LocalDate) = d >= born && masks.any { it.testBit(ChronoUnit.DAYS.between(born, d).toInt()) }
            for (first in spans) { val days = (0L..7L).map(first::plusDays).filter { it <= e.to }; val seen = some.flatMap { s -> val p = Pt(s[3].toDouble(), s[4].toDouble()); days.flatMap { d -> Open.sheet("${e.tag}_${s[1]}", p, d, e.zone.id) } }
            if (days.any(::runs) && seen.isEmpty()) mute += "${e.file} (${some.size} arrêts, ${days.first()} à ${days.last()})"
            for (d in seen.take(200)) { assertTrue("${e.file} : un passage sans ligne", d.line.name.isNotEmpty()); assertTrue("${e.file} : un passage sans destination", d.toward.isNotEmpty()) } } }
        assertEquals("fiches muettes", emptyList<String>(), mute) }
}
