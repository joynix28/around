// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.io.File

/** Taper une ville, un magasin, ou un magasin dans une ville : ce que l'on attend d'une carte. */
class TownsTest {
    companion object {
        private fun asset(n: String) = File("src/main/assets/$n").useLines { it.toList() }.asSequence()
        private val towns by lazy { Towns(asset("monde/communes.tsv"), Cover { asset("donnees/$it") }.cities) }
        private val open by lazy { OpenData { asset("donnees/$it") } }
    }
    private val houilles = Pt(48.9232, 2.1865); private val tarbes = Pt(43.2331, 0.0781)
    @Before fun french() { Lang.forced = "fr"; Lands.read = { asset("monde/$it") } }
    @After fun clean() { Http.carrier = null; Http.forget() }

    // --- Les mots

    @Test fun `des noms par milliers, mis au propre comme avant`() { val names = asset("monde/communes.tsv").drop(1).map { it.split('\t')[1] } + asset("donnees/arrets.tsv").drop(1).map { it.split('\t')[1] }
        fun slow(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().replace("œ", "oe").replace("æ", "ae").replace(Regex("[^a-z0-9]+"), " ").trim()
        for (n in names + listOf("Œuf à la coque", "Žižkov", "Straße 12", "Αθήνα", "e\u0301te\u0301", "  l'Haÿ-les-Roses ", "")) assertEquals(n, slow(n), Words.plain(n)) }
    @Test fun `colles ou non, ce sont les memes mots`() { fun f(q: String, n: String) = Words.found(Words.list(q), Words.list(n)).minOrNull()!!
        for ((q, n) in listOf("eleclerc" to "E Leclerc", "e leclerc" to "ELECLERC", "mcdonalds" to "Mc Donald's", "mc do" to "McDonald's", "mcdo" to "McDonald's", "leclerc" to "E.Leclerc")) assertTrue("$q, $n : ${f(q, n)}", f(q, n) > 0.75f)
        for ((q, n) in listOf("lidl" to "Aldi", "casino" to "Carrefour Market", "fnac" to "Picard")) assertTrue("$q, $n", f(q, n) < 0.5f) }

    // --- Les villes

    private fun named(q: String, near: Pt? = houilles) = towns.named(q, near).map { it.first }
    @Test fun `une ville se trouve dans sa langue, et avant la fin de son nom`() { assertEquals("Lisbonne", named("lisbonne")[0].name); assertEquals("PT", named("lisboa")[0].land); assertEquals("Lisbonne", named("lisbo")[0].name); assertEquals("Lille", named("lille")[0].name); assertEquals("Tarbes", named("tarb")[0].name)
        Lang.forced = "es"; assertEquals("Lisboa", named("lisbonne")[0].name) }
    @Test fun `une commune dit son departement, une ville d'ailleurs son pays`() { assertEquals("Hautes-Pyrénées", named("tarbes")[0].place.detail); assertEquals("Portugal", named("lisbonne")[0].place.detail); assertEquals("France", named("paris")[0].place.detail); assertEquals("PT", named("lisbonne")[0].place.land); assertNull(named("tarbes")[0].place.land); assertEquals(Kind.TOWN, named("tarbes")[0].place.kind) }
    @Test fun `des homonymes, la plus grande ou la plus proche`() { assertEquals("93066", named("saint-denis")[0].code); assertEquals("97411", named("saint-denis", Pt(-20.89, 55.45))[0].code) }
    @Test fun `un village lointain ne se devine pas, il s'ecrit`() { assertTrue(named("colomi", tarbes).none { it.code == "01110" }); assertEquals("01110", named("colomieu", tarbes)[0].code); assertTrue(named("zzz").isEmpty()); assertTrue(named("li").isEmpty()) }
    @Test fun `chaque commune a son departement et sa place`() { val rows = asset("monde/communes.tsv").filter { it[0] != '#' && it[0] != '@' }.map { it.split('\t') }.toList(); assertTrue(rows.size > 34_000); assertEquals(rows.size, rows.map { it[0] }.toSet().size)
        for (r in rows) { assertEquals(r[0], 5, r[0].length); assertTrue(r[1], r[2].toDouble() in -28.0..52.0 && r[3].toDouble() in -180.0..180.0) }; assertTrue(asset("monde/communes.tsv").count { it.startsWith("@") } >= 101) }

    // --- Une ville, et ce que l'on y cherche

    private fun split(q: String) = towns.split(q, houilles).firstOrNull()?.let { it.what to it.town.name }
    @Test fun `un magasin et sa ville`() { assertEquals("Lidl" to "Tarbes", split("Lidl Tarbes")); assertEquals("mc do" to "Lille", split("mc do à lille")); assertEquals("fnac" to "Lyon", split("fnac de lyon")); assertEquals("piscine" to "Saint-Pierre-des-Corps", split("piscine saint pierre des corps"))
        assertEquals("Oriente" to "Lisbonne", split("Lisbonne Oriente")); assertEquals("decathlon" to "Tarbes", split("tarbes, decathlon")) }
    @Test fun `une gare et sa ville`() { assertTrue(towns.split("gare de lisbonne", houilles)[0].gate); assertFalse(towns.split("gare routière tarbes", houilles)[0].gate); assertFalse(towns.split("lidl tarbes", houilles)[0].gate) }
    @Test fun `une rue n'est pas une ville`() { assertNull(split("rue de lisbonne")); assertNull(split("12 avenue de tarbes")); assertNull(split("lidl")); assertNull(split("tarbes")); assertNull(split("bidule truc")) }

    // --- Le tout, avec de fausses réponses

    private fun poi(name: String, town: String, p: Pt, sort: String = "supermarket_14", land: String = "FR") = """{"type":"PLACE","category":"$sort","name":"$name","id":"$name","lat":${p.lat},"lon":${p.lon},"country":"$land","zip":"65000","areas":[{"name":"$town","adminLevel":8,"default":true}],"tokens":[],"score":1}"""
    private fun near(p: Pt, m: Double, way: Double = 90.0) = Geo.move(p, way, m)
    private fun ask(q: String, at: Pt = houilles, stops: Boolean = false, answer: (String) -> String?): Repo.Hits = runBlocking { val urls = java.util.Collections.synchronizedList(ArrayList<String>()); Http.carrier = { u, _, _ -> val x = java.net.URLDecoder.decode(u, "UTF-8"); urls += x; 200 to (answer(x) ?: if ("geocode" in x && "geopf" !in x) "[]" else "{}") }
        seen = urls; Repo(open, { emptyList() }, null) { towns }.search(q, at, emptyList(), stops).toList().last() }
    private var seen: List<String> = emptyList()

    @Test fun `quatre magasins du meme nom gardent chacun leur rue, leur parking disparait`() { val shops = listOf(400.0, 900.0, 2_000.0).map { poi("Lidl", "Tarbes", near(tarbes, it)) } + poi("Lidl", "Tarbes", near(tarbes, 420.0), "parking_16") + poi("Lidl", "Pau", near(tarbes, 40_000.0))
        val h = ask("lidl tarbes") { u -> when { "geocode" in u && "text=Lidl" in u.replace("text=lidl", "text=Lidl") && "placeBias=5" in u -> shops.joinToString(",", "[", "]"); "reverse" in u -> """{"features":[{"geometry":{"coordinates":[0.08,43.23]},"properties":{"type":"housenumber","name":"${u.substringAfter("lon=").take(7)} Avenue Foch","postcode":"65000","city":"Tarbes"}}]}"""; else -> null } }
        assertEquals(3, h.places.size); assertTrue(h.places.all { it.name == "Lidl" && "Avenue Foch, 65000 Tarbes" in it.detail }); assertEquals(3, h.places.map { it.detail }.toSet().size); assertTrue("un magasin demandé passe avant les arrêts", h.shop); assertEquals("Lidl", h.first?.name) }

    @Test fun `le registre complete la carte, sans les sieges ni les societes`() { fun firm(name: String, naf: String, sign: String?, lat: Double) = """{"nom_complet":"$name","matching_etablissements":[{"liste_enseignes":${sign?.let { "[\"$it\"]" } ?: "null"},"adresse":"12 AV FOCH 65000 TARBES","code_postal":"65000","libelle_commune":"TARBES","activite_principale":"$naf","latitude":"$lat","longitude":"0.07","etat_administratif":"A"}]}"""
        val h = ask("eleclerc tarbes") { u -> if ("recherche-entreprises" !in u) null else if ("q=e leclerc" in u) """{"results":[${firm("ELECLERC HOLDING", "70.10Z", null, 43.25)},${firm("SODI DISTRIBUTION", "47.11F", "E LECLERC", 43.23)}]}""" else """{"results":[]}""" }
        assertEquals(listOf("E Leclerc"), h.places.map { it.name }); assertEquals("12 Avenue Foch, 65000 Tarbes", h.places[0].detail); assertEquals(43.23, h.places[0].lat, 1e-6); assertTrue("demandé dans cette commune", seen.any { "code_commune=65440" in it }) }

    @Test fun `mcdo se dit, McDonald's s'ecrit`() { assertEquals(listOf("McDonald's", "Mc Donald's"), Towns.names("mc do")); assertEquals(listOf("lidl"), Towns.names("lidl")); assertEquals(listOf("so bio", "sobio"), Towns.names("so bio"))
        val h = ask("mcdo tarbes") { u -> if ("recherche-entreprises" in u && "q=McDonald's" in u) """{"results":[{"nom_raison_sociale":"MCDONALD'S SYSTEM OF FRANCE INC","matching_etablissements":[{"adresse":"66 AVENUE ARISTIDE BRIAND 65000 TARBES","code_postal":"65000","libelle_commune":"TARBES","activite_principale":"68.20B","latitude":"43.22","longitude":"0.07","etat_administratif":"A"}]},{"nom_raison_sociale":"SCI DU MCDONALD'S","matching_etablissements":[{"adresse":"1 PL DE VERDUN 65000 TARBES","code_postal":"65000","libelle_commune":"TARBES","activite_principale":"68.20B","latitude":"43.23","longitude":"0.07","etat_administratif":"A"}]}]}""" else null }
        assertEquals(listOf("McDonald's"), h.places.map { it.name }); assertTrue(h.shop) }
    @Test fun `une abreviation collee garde sa majuscule`() { assertEquals("Venezia S.Lucia", Words.title("VENEZIA S.LUCIA")); assertEquals("Avenue de la Gare SNCF", Words.title("AVENUE DE LA GARE SNCF")) }

    @Test fun `une ville lointaine vient d'abord, avec ses gares`() { val lisbon = Pt(38.7251, -9.1498); fun train(id: String, name: String, p: Pt, mode: String) = """{"place":{"name":"$name","stopId":"$id","lat":${p.lat},"lon":${p.lon},"modes":["$mode"]},"mode":"$mode"}"""
        val h = ask("lisbonne") { u -> when { "stoptimes" in u -> """{"stopTimes":[${train("a", "Sete Rios", near(lisbon, 2_000.0), "LONG_DISTANCE")},${train("b", "Lisboa Oriente", near(lisbon, 6_000.0), "HIGHSPEED_RAIL")},${train("b", "Lisboa Oriente", near(lisbon, 6_000.0), "LONG_DISTANCE")}]}"""; "type=PLACE" in u -> "[${poi("Aéroport de Lisbonne", "Olivais", near(lisbon, 6_500.0, 20.0), "aerodrome", "PT")}]"; "text=lisbonne" in u -> "[${poi("Lisbonne", "Santa Maria Maior", lisbon, "place_6", "PT")},${poi("Rue de Lisbonne", "Paris", houilles, "highway")}]"; else -> null } }
        assertTrue(h.far); assertEquals(listOf("Lisbonne"), h.towns.map { it.name }); assertEquals("la plus desservie d'abord", listOf("Lisboa Oriente", "Sete Rios"), h.stops.take(2).map { it.name }); assertEquals("Lisbonne, Portugal", h.stops[0].detail); assertEquals("Aéroport de Lisbonne", h.places[0].name); assertEquals(Kind.TOWN, h.first?.kind) }

    @Test fun `un quartier de la ville ou l'on est n'est pas une ville lointaine`() { val lisbon = Pt(38.7075, -9.1365); val belem = Pt(38.6970, -9.1990)
        val h = ask("belem", lisbon) { u -> if ("text=belem" in u && "type=PLACE" !in u) """[${poi("Belém", "Belém", belem, "place_capital_8", "PT")},{"type":"STOP","name":"Belém","id":"pt_belem","modes":["SUBURBAN","BUS"],"lat":38.6965,"lon":-9.1980,"country":"PT","areas":[{"name":"Belém","adminLevel":8,"default":true}],"tokens":[],"score":1}]""" else null }
        assertFalse(h.far); assertEquals("Belém", h.stops[0].name); assertEquals("Belém, Portugal", h.stops[0].detail); assertTrue("les gares de Lisbonne ne sont pas à Belém", seen.none { "stoptimes" in it }); assertEquals(Kind.STOP, h.first?.kind) }
    @Test fun `une petite ville n'a pas les gares de ses voisines`() { val como = Pt(45.8081, 9.0852); val h = ask("como") { u -> if ("text=como" in u && "type=PLACE" !in u) "[${poi("Como", "Como", como, "place_6", "IT")}]" else null }; assertTrue(h.far); assertEquals("Como", h.first?.name); assertTrue(seen.any { "stoptimes" in it && "radius=3000" in it }) }
    @Test fun `la meme gare vue par deux services garde sa ville et ses metros`() { val h = ask("lille flandres", Pt(50.8456, 4.3571)) { u -> if ("text=lille flandres" in u) """[{"type":"STOP","name":"Lille Flandres","id":"fr_lille","modes":["HIGHSPEED_RAIL","REGIONAL_RAIL","SUBWAY"],"lat":50.6365,"lon":3.0706,"country":"FR","areas":[{"name":"Lille","adminLevel":8,"default":true}],"tokens":[],"score":1}]""" else null }
        assertEquals(1, h.stops.count { "flandres" in Words.plain(it.name) }); assertEquals("Lille", h.stops[0].detail); assertTrue(Mode.METRO in h.stops[0].modes && Mode.TGV in h.stops[0].modes) }

    @Test fun `un arret d'ici garde sa place devant une ville du meme nom`() { val h = ask("rome") { null }; assertFalse(h.far); assertEquals("Rome", h.stops[0].name); assertTrue(h.stops[0].modes.any { it.rail }); assertEquals("IT", h.towns[0].land); assertEquals(Kind.STOP, h.first?.kind) }
    @Test fun `houilles, c'est d'abord sa gare`() { val h = ask("houilles") { null }; assertEquals(Kind.STOP, h.first?.kind); assertEquals("Yvelines", h.towns[0].detail) }
    @Test fun `choisir un arret ne propose ni ville ni magasin`() { val h = ask("lidl tarbes", stops = true) { u -> if ("geocode" in u) "[${poi("Lidl", "Tarbes", tarbes)}]" else null }; assertTrue(h.towns.isEmpty() && h.places.none { it.kind == Kind.POI && false }); assertTrue(seen.none { "recherche-entreprises" in it }) }
}
