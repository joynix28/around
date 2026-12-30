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
    @Test fun `la gare la plus proche est une gare, pas l'arrêt des cars d'à côté`() { assertEquals("Tarbes", open.stations.near(Pt(43.2329, 0.0785), 30_000.0).first().name) }
    @Test fun `un trajet ecrit d'un trait`() {
        val now = java.time.LocalDate.of(2026, 12, 30).atTime(10, 0).atZone(PARIS).toInstant().toEpochMilli(); fun r(s: String) = Phrase.read(s, now)?.let { "${it.from ?: "ici"} > ${it.to}" + (it.at?.let { t -> " " + Times.day(t).dayOfMonth + " " + Times.hm(t) } ?: "") + if (it.arrive) " arrivée" else "" }
        assertEquals("Houilles > Nation", r("Houilles vers Nation")); assertEquals("Tarbes Verdun > Gare", r("Tarbes Verdun -> Gare")); assertEquals("Lille > Paris Nord 31 8:30", r("de Lille à Paris Nord demain 8h30")); assertEquals("Houilles > Nation", r("Houilles → Nation"))
        assertEquals("ici > Nation 31 9:00 arrivée", r("Nation avant 9 h")); assertEquals("ici > Nation", r("je vais à Nation")); assertEquals("ici > Opéra 30 18:00", r("Opéra à 18h")); assertEquals("ici > Nation 31 9:00 arrivée", r("je dois être à Nation demain pour 9h"))
        for (s in listOf("houilles", "gare de lyon", "saint-lazare", "12 rue de la paix paris", "marne-la-vallée chessy", "place d'italie", "rer a", "96", "7 rue du 8 mai")) assertNull(s, r(s))
    }
    @Test fun `une demande simple se comprend sans ia`() {
        val now = java.time.LocalDate.of(2026, 12, 30).atTime(10, 0).atZone(PARIS).toInstant().toEpochMilli()
        fun r(s: String) = when (val w = Want.read(s, now)) { null -> null; is Want.Go -> "${w.trip.from ?: "ici"} > ${w.trip.to}" + (w.trip.at?.let { " " + Times.day(it).dayOfMonth + " " + Times.hm(it) } ?: "") + (if (w.trip.arrive) " arrivée" else "") + w.avoid.sorted().joinToString("") { " -" + it.name } + (if (w.lessWalk) " peu" else "") + if (w.localBus) " quartier" else ""; is Want.Next -> "passages ${w.stop} [${w.line ?: ""}]"; is Want.State -> "état ${w.line}" }
        assertEquals("ici > Nation 31 9:00 arrivée -BUS -NIGHT", r("Je dois être à Nation demain à 9 h, sans bus")); assertEquals("Houilles > Nation", r("Houilles vers Nation")); assertEquals("ici > Chatelet", r("comment aller à Châtelet ?")); assertEquals("ici > Bastille peu", r("Je veux aller à Bastille en marchant le moins possible"))
        assertEquals("Lille > Tourcoing -METRO", r("de Lille à Tourcoing sans métro")); for (s in listOf("Houilles vers Nation sans les grands bus", "Houilles vers Nation, bus de quartier seulement", "Houilles vers Nation avec les petits bus", "de Houilles à Nation sans prendre de car", "Houilles to Nation, local buses only")) assertEquals(s, "Houilles > Nation quartier", r(s)); assertEquals("ici > Nation -METRO quartier", r("je vais à Nation sans métro, pas de gros bus")); assertEquals("ici > Republique 30 18:30 arrivée", r("il faut que je sois à République à 18h30 s'il te plaît"))
        assertEquals("passages Houilles []", r("Quand passe le prochain train à Houilles ?")); assertEquals("passages Nation [rer A]", r("prochain RER A à Nation")); assertEquals("passages Bastille [bus 96]", r("prochains bus 96 à Bastille")); assertEquals("passages  []", r("prochain bus ?"))
        assertEquals("état rer A", r("Le RER A roule bien ?")); assertEquals("état metro 13", r("trafic métro 13")); assertEquals("état J", r("il y a un problème sur la ligne J ?")); assertEquals("état T3b", r("le T3b fonctionne ?"))
        // Tout ce qui demande de réfléchir est laissé à une IA.
        for (s in listOf("Trouve une pharmacie près de chez moi", "Quel est le meilleur moyen d'éviter la ligne 13 avec une poussette ?", "combien coûte un ticket", "je voudrais passer par Bastille puis aller à Nation", "bonjour", "à quelle heure faut-il partir pour être à Nation à 9h si je passe chez Paul")) assertNull(s + " : " + r(s), r(s))
    }
    @Test fun `noms des autres reseaux`() {
        assertEquals("Verdun" to "Tarbes", Words.stop("TARBES - Verdun")); assertEquals("Gare SNCF Hautmont" to "", Words.stop("GARE SNCF HAUTMONT")); assertEquals("Piscine" to "Hautmont", Words.stop("PISCINE (HAUTMONT)")); assertEquals("Villeneuve d'Ascq Hôtel de Ville", Words.stop("Villeneuve D'Ascq Hôtel De Ville").first); assertEquals("La Défense", Words.stop("La Défense").first); assertEquals("Rue d'Hautmont", Words.stop("RUE D' HAUTMONT").first)
    }
    @Test fun `ou monter en rer`() {
        // Arrivée à Vincennes par l'ouest : le service ne donne que la gare, le sens du train donne le quai.
        val zone = File(dir, "quais.tsv").readLines().first { it.startsWith("474000\t") }.split('\t'); val exits = open.exitsOf(listOf("474000")); assertTrue(exits.size >= 2)
        val a = exits.map { open.seat(zone[1], zone[2].toDouble(), null, null, Pt(it.lat, it.lon), false)!!.first.zone }; val b = exits.map { open.seat(zone[1], zone[2].toDouble() + 180, null, null, Pt(it.lat, it.lon), false)!!.first.zone }
        assertTrue(Board.Zone.FRONT in a && Board.Zone.BACK in a); a.zip(b).filter { it.first != Board.Zone.MIDDLE }.forEach { (x, y) -> assertNotEquals(x, y) }; assertNull(open.seat(zone[1], null, null, null, Pt(48.0, 2.0), false))
    }
    @Test fun `fautes de frappe`() { assertEquals(1, Words.typos("nation", "natoin", 2)); assertEquals(0f, Words.match("nation", "opera")); assertTrue(Words.match("nanntere", "nanterre") > 0.5f) }
    @Test fun `texte des messages`() { assertEquals("Période : dès 23h15.\nLe trafic est interrompu.", Words.fromHtml("<p>P&#233;riode : d&egrave;s 23h15.<br>Le trafic&nbsp;est interrompu.</p>")) }
    @Test fun `une annonce sans ses petits dessins`() {
        assertEquals("Ligne 12 - travaux", Words.fromHtml("\u26A0\uFE0F\uD83D\uDE8D Ligne 12 - travaux")); assertEquals("Nation → Étoile, quai n°5 ©", Words.fromHtml("Nation \u279C Étoile, quai n°5 ©"))
    }
    @Test fun `l'heure prévue ne se montre que si la vraie en diffère`() {
        val t = 1_798_650_000_000L; fun d(late: Long, live: Boolean = true, off: Boolean = false) = Departure(Line("x", "A", Mode.RER, -1, -1), "Nation", t + late, t, live, off, clock = "Europe/Paris")
        assertEquals(Times.hm(t, "Europe/Paris"), d(660_000).was); assertEquals(Times.hm(t + 660_000, "Europe/Paris"), d(660_000).hm); assertEquals(Times.hm(t, "Europe/Paris"), d(-120_000).was)
        for (x in listOf(d(0), d(40_000), d(660_000, live = false), d(660_000, off = true))) assertNull(x.was)
    }
    @Test fun `noms de rue du service de l'État`() { assertEquals("Avenue du Général de Gaulle", Places.street("AV DU GAL DE GAULLE")); assertEquals("Rue Louis Bleriot", Places.street("R LOUIS BLERIOT")) }
    @Test fun `polylignes`() { val p = Geo.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@"); assertEquals(38.5, p[0].lat, 1e-6); assertEquals(-126.453, p[2].lon, 1e-6) }
    @Test fun `le contraste des indices`() { for (l in Book.famous) assertTrue(l.words(), Tint.contrast(l.color, l.ink) > 2.5) }
    @Test fun `minutes comme sur les écrans`() { assertEquals(3, Times.left(239_000, 0)); assertEquals("1 h 05", Times.span(65)); assertEquals("1 h", Times.span(60)) }
}
