// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.Places
import io.github.joynix28.idfmium.net.parse
import org.junit.Assert.*
import org.junit.Test

/** Autour de soi : une pharmacie, un supermarché ; et ce que l'on dessine d'un virage. */
class AroundTest {
    private val here = Pt(48.9197, 2.1856)
    private fun shop(name: String, sign: String?, lat: Double, lon: Double, road: String, naf: String = "47.73Z", state: String = "A", form: String = "5485", full: String = name) = """{"nom_complet":"$full","nom_raison_sociale":${if (form == "1000") "null" else "\"$name\""},"nature_juridique":"$form","matching_etablissements":[{"activite_principale":"$naf","etat_administratif":"$state","adresse":"$road 78800 HOUILLES","code_postal":"78800","libelle_commune":"HOUILLES","latitude":"$lat","longitude":"$lon","liste_enseignes":${if (sign == null) "null" else "[\"$sign\"]"},"nom_commercial":null}]}"""
    private fun shops(t: Trade, vararg l: String) = Places.shops(t, listOf(parse("{\"results\":[${l.joinToString(",")}]}")), here)

    @Test fun `un genre de lieu se reconnait, un nom non`() {
        for ((q, t) in listOf("pharmacie" to Trade.PHARMACY, "Pharmacie" to Trade.PHARMACY, "une boulangerie" to Trade.BAKERY, "supermarché le plus proche" to Trade.SHOP, "la poste" to Trade.POST, "hôpital" to Trade.HOSPITAL, "farmacia" to Trade.PHARMACY, "Bäckerei" to Trade.BAKERY, "nearest pharmacy" to Trade.PHARMACY, "station-service" to Trade.FUEL, "Café" to Trade.CAFE)) assertEquals(q, t, Trade.of(q))
        for (q in listOf("lidl", "nation", "rue de la pharmacie", "pharmacie du marché", "gare", "", "la", "bar-le-duc")) assertNull(q, Trade.of(q))
        for (t in Trade.entries) assertEquals("$t se retrouve par son propre nom", t, Trade.of(t.label()))
    }
    @Test fun `la plus proche d'abord, une fois par adresse, sous son enseigne`() {
        val l = shops(Trade.PHARMACY, shop("PHARMACIE DU MARCHE", null, 48.92369, 2.18837, "12 AVENUE CARNOT"), shop("SELAS TAVEAU", "PHARMACIE DES FERMETTES", 48.92080, 2.18600, "20 AVENUE JEAN JACQUES ROUSSEAU"), shop("x", null, 48.92080, 2.18600, "20 AVENUE JEAN JACQUES ROUSSEAU", form = "1000", full = "DURAND MARIE"), shop("ANCIENNE", "PHARMACIE FERMEE", 48.9198, 2.1857, "1 RUE X", state = "F"), shop("HOLDING", null, 48.9199, 2.1857, "2 RUE X", naf = "64.30Z"))
        assertEquals(listOf("Pharmacie des Fermettes", "Pharmacie du Marche"), l.map { it.name }); assertTrue(l[0].detail, "78800 Houilles" in l[0].detail) }
    @Test fun `sans enseigne, le genre du lieu plutot que le nom de quelqu'un`() {
        assertEquals(listOf(Trade.PHARMACY.label()), shops(Trade.PHARMACY, shop("x", null, 48.921, 2.186, "3 RUE Y", form = "1000", full = "DURAND MARIE")).map { it.name }); assertEquals(listOf(Trade.PHARMACY.label()), shops(Trade.PHARMACY, shop("SNC RAYNAL NORMAND", null, 48.921, 2.186, "3 RUE Y")).map { it.name })
        assertEquals("sa forme de société n'est pas son nom", listOf("Pharmacie de la Madeleine"), shops(Trade.PHARMACY, shop("SNC PHARMACIE DE LA MADELEINE", null, 48.921, 2.186, "3 RUE Y")).map { it.name })
        assertEquals("Netto", shops(Trade.SHOP, shop("HK2E", "NETTO", 48.921, 2.186, "11 PLACE MICHELET", "47.11D")).single().name) }

    @Test fun `les hopitaux viennent de la carte`() { fun h(name: String, lat: Double, kind: String? = null) = """{"properties":{"toponyme":"$name","nature_detaillee":${if (kind == null) "null" else "\"$kind\""}},"geometry":{"type":"MultiPolygon","coordinates":[[[[2.0,$lat],[2.2,$lat],[2.2,${lat + 0.002}],[2.0,${lat + 0.002}]]]]}}"""
        val l = Places.clinics(parse("{\"features\":[${listOf(h("Hôpital Loin", 49.0), h("clinique du Parc", 48.93), h("Hôpital Loin", 49.01), h("Foyer", 48.92, "Hôpital spécialisé")).joinToString(",")}]}"), here)
        assertEquals("le plus proche d'abord, chacun une fois", listOf("Clinique du Parc", "Hôpital Loin"), l.map { it.name }); assertEquals(2.1, l[0].lon, 1e-6); assertEquals(48.931, l[0].lat, 1e-6) }

    // --- Le dessin d'un virage
    @Test fun `un releve en zigzag donne un virage net`() { val zig = (0..10).map { Pt(48.0 + it * 4 / 111_320.0, 2.0 + (if (it % 2 == 0) 2.0 else -2.0) / 74_500) } + (1..8).map { Pt(48.0 + 40 / 111_320.0, 2.0 + it * 5 / 74_500.0) }
        val b = Track(zig).bend(Track(zig.take(11)).length); fun turn(l: List<Pt>) = l.zipWithNext { a, c -> Geo.bearing(a, c) }.zipWithNext { a, c -> kotlin.math.abs((c - a + 540) % 360 - 180) }.sum()
        assertTrue("${turn(b)}° au lieu de ${turn(zig)}°", turn(b) < 130); assertTrue("il reste un vrai virage", turn(b) > 50); assertEquals(zig.last().lat, b.last().lat, 1e-3) }
    @Test fun `un trait droit reste droit`() { val l = (0..20).map { Pt(48.0 + it / 11_132.0, 2.0) }; assertEquals(2, Geo.simplify(l, 3.0).size); assertEquals(2, Track(l).bend(100.0).size) }

    // --- À quelques instants près, à pied
    private val bus = Line("b", "73", Mode.BUS, 0, -1); private val a = Call("A", 48.8733, 2.2966); private val z = Call("Z", 48.8720, 2.3008); private val t0 = 1_798_704_000_000L
    private fun walk(from: Long, min: Int) = Leg(Mode.WALK, a, z, from, from + min * 60_000L)
    private fun ride(from: Long, min: Int) = Leg(Mode.BUS, a, z, from, from + min * 60_000L, line = bus, toward = "Z")
    @Test fun `cinq minutes a pied passent avant cinq minutes de bus`() { val foot = Journey(listOf(walk(t0, 5)), Source.OPEN, t0); val byBus = Journey(listOf(walk(t0, 1), ride(t0 + 60_000, 2), walk(t0 + 180_000, 2)), Source.OPEN, t0)
        val o = Rank.options(listOf(byBus, foot), Wishes(), t0); assertTrue(o.first().first.rides.isEmpty()); assertTrue("il n'arrive pas en premier", o.none { Tag.FIRST in it.tags })
        val far = Journey(listOf(walk(t0, 32)), Source.OPEN, t0); assertFalse("trente-deux minutes, non", Rank.options(listOf(byBus, far), Wishes(), t0).first().first.rides.isEmpty()) }

    @Test fun `les textes officiels se lisent bien`() { assertEquals("RER A - Adaptation de l'offre", Words.fromHtml("RER A- Adaptation de l'offre")); assertEquals("du 25/12/26 au 01/01/27, bus 12-14", Words.fromHtml("du 25/12/26 au 01/01/27, bus 12-14")); assertEquals("Saint-Germain-en-Laye - Fourqueux", Words.fromHtml("Saint-Germain-en-Laye - Fourqueux"))
        assertEquals("Villeneuve d'Ascq 4 Cantons", Words.stop("Villeneuve D Ascq 4 Cantons").first); assertEquals("Quai D", Words.stop("Quai D").first); assertEquals("Porte D Ouest", "Porte d'Ouest", Words.stop("Porte D Ouest").first) }
}
