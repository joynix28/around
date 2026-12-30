// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.OpenData
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Où monter d'après le dessin des quais : jamais une supposition, et presque toujours comme la RATP là où elle le publie. */
class DeckTest {
    private val dir = listOf(File("src/main/assets/donnees"), File("app/src/main/assets/donnees")).first { it.exists() }
    private val open = OpenData { File(dir, it).readLines().asSequence() }
    /** Un quai d'est en ouest, de 225 mètres, à Lille : rien que lui. */
    private fun one(row: String) = OpenData { if (it == "portes.tsv") sequenceOf("50.63600\t3.07000\t90\t225\t$row") else File(dir, it).readLines().asSequence() }
    private val at = Pt(50.636, 3.07); private val west = Pt(50.6361, 3.0655); private val east = Pt(50.6361, 3.0745); private val all = listOf(95, 130, 225)

    @Test fun `le dessin des quais dit comme la ratp`() { var said = 0; var right = 0; var shy = 0; var good = 0; val wrong = ArrayList<String>()
        for (l in File(dir, "quais.tsv").readLines().filter { it[0] != '#' }.map { it.split('\t') }) { val p = open.stops.find(l[1])?.pt ?: continue; val way = l[2].toDouble()
            for (e in open.exitsOf(listOf(l[0]))) { val g = Pt(e.lat, e.lon); val real = open.seat(l[0], way, null, null, g, false)?.first?.zone ?: continue
                open.deck(p, l[0], null, way, g, listOf(208, 225))?.let { said++; if (it == real) right++ else wrong += "${l[0]} ${e.name}" }; open.deck(p, l[0], null, way, g, all)?.let { shy++; if (it == real) good++ } } }
        println("où monter : $right justes sur $said, longueur connue ; $good sur $shy, longueur inconnue ; faux : $wrong"); assertTrue("$said conseils", said >= 40); assertTrue("$right sur $said : $wrong", right >= said * 0.9); assertTrue("$good sur $shy", good >= shy * 0.95) }
    @Test fun `dans un terminus on monte a l'avant`() { val p = Pt(48.8772, 2.3247); assertEquals(Board.Zone.FRONT, open.deck(p, null, null, 159.0, Pt(48.8750, 2.3258), all)) }
    @Test fun `l'issue du bout vaut pour tous les trains`() { val x = one("\t\t8,216\t"); assertEquals(Board.Zone.FRONT, x.deck(at, null, null, 90.0, east, all)); assertEquals(Board.Zone.BACK, x.deck(at, null, null, 90.0, west, all)); assertEquals(Board.Zone.BACK, x.deck(at, null, null, 270.0, east, all)) }
    @Test fun `au milieu tout depend du train`() { val x = one("\t\t112\t"); assertNull(x.deck(at, null, null, 90.0, east, all)); assertEquals(Board.Zone.MIDDLE, x.deck(at, null, null, 90.0, east, listOf(200, 225))) }
    @Test fun `une correspondance se tait des que deux issues s'opposent`() { assertNull(one("\t\t8,216\t").deck(at, null, null, 90.0, east, all, true)); assertEquals(Board.Zone.FRONT, one("\t\t210,220\t").deck(at, null, null, 90.0, west, all, true)) }
    @Test fun `au terminus la correspondance est au bout`() { val p = Pt(48.8772, 2.3247); assertEquals(Board.Zone.FRONT, open.deck(p, null, null, 159.0, Pt(48.8755, 2.3255), all, true)); assertEquals(Board.Zone.FRONT, open.deck(Pt(43.30267, 5.38041), null, null, 236.0, Pt(43.3028, 5.3800), listOf(50, 110, 220), true)) }
    @Test fun `la voie en impasse arrete le train au bout`() { assertEquals(Board.Zone.FRONT, one("\t\t225\t>").deck(at, null, null, 90.0, east, listOf(50, 110, 220))); assertNull(one("\t\t150\t").deck(at, null, null, 90.0, east, listOf(50, 110, 220))) }
    @Test fun `un quai inconnu ou mal dessine ne dit rien`() { assertNull(one("\t\t\t").deck(at, null, null, 90.0, east, all)); assertNull(one("\t\t216\t").deck(at, null, null, 0.0, east, all)); assertNull(one("\t\t216\t").deck(Pt(50.64, 3.07), null, null, 90.0, east, all)) }
}
