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

    /** Les conseils tirés du dessin, comparés à la voiture que publie la RATP, sortie par sortie. @return ceux qui tombent juste, et les autres. */
    private fun judge(sizes: List<Int>, half: Boolean): Pair<List<String>, List<String>> = buildList { for (l in File(dir, "quais.tsv").readLines().filter { it[0] != '#' }.map { it.split('\t') }) { val p = open.stops.find(l[1])?.pt ?: continue; val way = l[2].toDouble()
        for (e in open.exitsOf(listOf(l[0]))) { val g = Pt(e.lat, e.lon); val real = open.seat(l[0], way, null, null, g, false)?.first ?: continue; val x = open.deck(p, l[0], null, way, g, sizes)?.takeIf { it.half == half } ?: continue
            // Dans une moitié : la voiture de la RATP y est, ou touche celles-là.
            add((if (half) (if (x.zone == Board.Zone.FRONT) real.car else real.of + 1 - real.car) <= real.of / 2 + 1 else x.zone == real.zone) to "${l[0]} ${e.name} : ${x.words()}, voiture ${real.car} sur ${real.of}") } } }.let { l -> l.filter { it.first }.map { it.second } to l.filter { !it.first }.map { it.second } }

    @Test fun `le dessin des quais dit comme la ratp`() { for ((name, sizes) in listOf("longueur connue" to listOf(208, 225), "longueur inconnue" to all)) {
        val (third, off) = judge(sizes, false); val (half, astray) = judge(sizes, true); val right = third.size + half.size; val said = right + off.size + astray.size
        println("où monter, $name : $right justes sur $said, dont ${half.size} sur ${half.size + astray.size} par moitié ; faux : ${off + astray}")
        assertTrue("$name : $said conseils seulement", said >= 55); assertTrue("$name : ${off + astray}", right >= said * 0.95) } }
    @Test fun `dans un terminus on monte a l'avant`() { val p = Pt(48.8772, 2.3247); assertEquals(Board(zone = Board.Zone.FRONT), open.deck(p, null, null, 159.0, Pt(48.8750, 2.3258), all)) }
    @Test fun `l'issue du bout vaut pour tous les trains`() { val x = one("\t\t8,216\t"); assertEquals(Board(zone = Board.Zone.FRONT), x.deck(at, null, null, 90.0, east, all)); assertEquals(Board(zone = Board.Zone.BACK), x.deck(at, null, null, 90.0, west, all)); assertEquals(Board(zone = Board.Zone.BACK), x.deck(at, null, null, 270.0, east, all)) }
    @Test fun `au milieu tout depend du train`() { val x = one("\t\t112\t"); assertNull(x.deck(at, null, null, 90.0, east, all)); assertEquals(Board(zone = Board.Zone.MIDDLE), x.deck(at, null, null, 90.0, east, listOf(200, 225))) }
    @Test fun `une correspondance se tait des que deux issues s'opposent`() { assertNull(one("\t\t8,216\t").deck(at, null, null, 90.0, east, all, true)); assertEquals(Board(zone = Board.Zone.FRONT), one("\t\t210,220\t").deck(at, null, null, 90.0, west, all, true)) }
    @Test fun `au terminus la correspondance est au bout`() { val p = Pt(48.8772, 2.3247); assertEquals(Board(zone = Board.Zone.FRONT), open.deck(p, null, null, 159.0, Pt(48.8755, 2.3255), all, true)); assertEquals(Board(zone = Board.Zone.FRONT), open.deck(Pt(43.30267, 5.38041), null, null, 236.0, Pt(43.3028, 5.3800), listOf(50, 110, 220), true)) }
    @Test fun `dans une grande gare, un quai mal dessine ne fait pas taire les autres`() { val front = Board(zone = Board.Zone.FRONT)
        assertEquals("Montparnasse, sans connaître la voie", front, open.deck(Pt(48.84211, 2.32124), "43238", null, 38.0, Pt(48.8412, 2.3208), all)); assertEquals("gare du Nord", front, open.deck(Pt(48.8809, 2.3553), "462394", null, 197.0, Pt(48.8800, 2.3551), all)); assertEquals("Austerlitz", front, open.deck(Pt(48.8424, 2.3655), "43072", null, 330.0, Pt(48.8430, 2.3640), all)) }
    @Test fun `la voie en impasse arrete le train au bout`() { assertEquals(Board(zone = Board.Zone.FRONT), one("\t\t225\t>").deck(at, null, null, 90.0, east, listOf(50, 110, 220))); assertNull(one("\t\t150\t").deck(at, null, null, 90.0, east, listOf(50, 110, 220))) }
    @Test fun `un quai inconnu ou mal dessine ne dit rien`() { assertNull(one("\t\t\t").deck(at, null, null, 90.0, east, all)); assertNull(one("\t\t216\t").deck(at, null, null, 0.0, east, all)); assertNull(one("\t\t216\t").deck(Pt(50.64, 3.07), null, null, 90.0, east, all)) }
}
