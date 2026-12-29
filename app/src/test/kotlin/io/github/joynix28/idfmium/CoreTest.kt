// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.OpenData
import io.github.joynix28.idfmium.net.Places
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CoreTest {
    private val dir = listOf(File("src/main/assets/donnees"), File("app/src/main/assets/donnees")).first { it.exists() }
    private val open = OpenData { File(dir, it).readLines().asSequence() }
    private fun first(q: String, near: Pt? = null) = open.stops.search(q, near).first().row

    @Test fun `les arrêts se trouvent vite et mal écrits`() {
        val near = Pt(48.9197, 2.1856)
        assertEquals("64741", first("houilles", near).zone); assertEquals("64741", first("houille carriere").zone); assertEquals("64741", first("gare de houilles").zone); assertEquals("64741", first("houiles", near).zone)
        assertEquals("71673", first("nation").zone); assertEquals("Bonne Nouvelle", first("bone nouvelle").name); assertEquals("Châtelet", first("chatlet").name); assertTrue(first("saint lazar").name.contains("Saint-Lazare")); assertTrue(first("montparnase").name.contains("Montparnasse"))
    }
    @Test fun `les lignes se trouvent par leur nom`() { assertEquals("C01742", Book.search("rer a").first().id); assertEquals("C01739", Book.search("ligne j").first().id); assertEquals("14", Book.search("m14").first().name); assertEquals("T3a", Book.search("t3a").first().name); assertEquals("96", Book.search("bus 96").first().name) }
    @Test fun `un numéro de quai mène à son arrêt`() { assertEquals("64741", open.stops.find("STIF:StopArea:SP:43082:")!!.zone); assertEquals("71673", open.stops.find("IDFM:21919")!!.zone) }
    @Test fun `le trajet suit la voie, pas une ligne droite`() {
        val s = listOf("71517", "71347", "71673").map { open.stops.find(it)!!.pt }; val p = open.rails.along("C01742", listOf(s[0], s[2]))!!
        assertTrue(p.size > 25); val m = Track(p).length; assertTrue("$m", m in 12_000.0..16_500.0); assertTrue(Geo.meters(p.first(), s[0]) < 500)
    }
    @Test fun `fautes de frappe`() { assertEquals(1, Words.typos("nation", "natoin", 2)); assertEquals(0f, Words.match("nation", "opera")); assertTrue(Words.match("nanntere", "nanterre") > 0.5f) }
    @Test fun `texte des messages`() { assertEquals("Période : dès 23h15.\nLe trafic est interrompu.", Words.fromHtml("<p>P&#233;riode : d&egrave;s 23h15.<br>Le trafic&nbsp;est interrompu.</p>")) }
    @Test fun `noms de rue du service de l'État`() { assertEquals("Avenue du Général de Gaulle", Places.street("AV DU GAL DE GAULLE")); assertEquals("Rue Louis Bleriot", Places.street("R LOUIS BLERIOT")) }
    @Test fun `polylignes`() { val p = Geo.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@"); assertEquals(38.5, p[0].lat, 1e-6); assertEquals(-126.453, p[2].lon, 1e-6) }
    @Test fun `le contraste des indices`() { for (l in Book.famous) assertTrue(l.words(), Tint.contrast(l.color, l.ink) > 2.5) }
    @Test fun `minutes comme sur les écrans`() { assertEquals(3, Times.left(239_000, 0)); assertEquals("1 h 05", Times.span(65)); assertEquals("1 h", Times.span(60)) }
}
