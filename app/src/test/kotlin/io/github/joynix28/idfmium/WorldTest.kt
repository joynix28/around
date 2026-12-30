// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Cover
import io.github.joynix28.idfmium.ui.view.Earth
import io.github.joynix28.idfmium.ui.view.Eye
import io.github.joynix28.idfmium.ui.view.Globe
import io.github.joynix28.idfmium.ui.view.Zone
import io.github.joynix28.idfmium.ui.view.Timetable
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Hors d'Île-de-France : les noms des trains, les horloges, les frontières, la fiche horaire et les langues. */
class WorldTest {
    private fun asset(n: String) = File("src/main/assets/$n").readLines().asSequence()

    @Test fun trains_carry_the_name_read_on_the_platform() {
        fun n(short: String?, said: String, trip: String?, agency: String, fast: Boolean = false) = Brand.train(short, said, trip, agency, fast).let { it.name to it.number }
        assertEquals("ICE" to "277", n("12", "ICE 277", "ICE 277", "DB Fernverkehr AG", true))
        assertEquals("Eurostar" to "9015", n("FRPNO -> GBSPX", "EST 9015", "9015", "Eurostar", true))
        assertEquals("Frecciarossa" to "9520", n("FR", "FR 9520", "9520", "TRENITALIA", true)); assertEquals("Italo" to "9972", n("NTV", "NTV", "9972", "Italo", true))
        assertEquals("RB26" to "17113", n("RB26", "RB26 (17113)", "017113", "DB Regio AG")); assertEquals("S6" to "18627", n("S6", "S6", "18627", "SBB"))
        assertEquals("RE2" to "2217", n("RE2", "RE2", "RE_2 - 2217", "Trenord")); assertEquals("REX" to "22312", n("REX 22312", "REX 22312", "REX 22312", "OEBB"))
        assertEquals("AVE" to "2100", n("AVE", "AVE 02100", "02100", "RENFE OPERADORA", true)); assertEquals("iryo" to "6108", n("", "iryo 06108", "06108", "iryo", true))
        assertEquals("Alfa Pendular" to "121", n("AP", "AP", "121", "CP - Comboios de Portugal", true)); assertEquals("Thameslink" to "", n("", "TL309400", "TL309400", "Thameslink"))
        assertEquals("IC" to "2131", n("IC", "IC 2131", "2131", "NMBS/SNCB")); assertEquals("B1", Brand.metro("MEB1", "Atac")); assertEquals("M1", Brand.metro("M1", "GTT"))
        assertEquals("Hammersmith", Brand.fit("Hammersmith & City")); assertEquals("Lumo", Brand.fit("Lumo (East Coast Trains)"))
    }

    @Test fun times_follow_the_clock_of_the_place() {
        val t = Times.iso("2026-12-30T09:08:00Z")!!
        assertEquals("10:08", Times.hm(t)); assertEquals("9:08", Times.hm(t, "Europe/Lisbon")); assertEquals("13:08", Times.hm(t, "Indian/Reunion"))
        // À Bruxelles, Madrid ou Zurich il est la même heure qu'à Paris : rien à retenir.
        for (z in listOf("Europe/Brussels", "Europe/Madrid", "Europe/Zurich", "Europe/Rome", "Europe/Paris", null)) assertNull(z, Times.clock(z))
        for (z in listOf("Europe/London", "Europe/Lisbon", "America/Martinique", "Indian/Reunion")) assertEquals(z, Times.clock(z))
        assertEquals(LocalDate.of(2026, 12, 31), Times.day(Times.iso("2026-12-30T22:00:00Z")!!, "Indian/Reunion"))
    }

    @Test fun borders_and_regions_are_known_offline() {
        Lands.read = { asset("monde/$it") }
        for ((c, p) in listOf("FR" to Pt(48.8566, 2.3522), "FR" to Pt(50.6292, 3.0573), "BE" to Pt(50.8466, 4.3528), "CH" to Pt(46.2044, 6.1432), "LU" to Pt(49.6116, 6.1319), "DE" to Pt(48.4765, 7.9468), "IT" to Pt(43.7912, 7.6076), "ES" to Pt(43.3183, -1.9812), "PT" to Pt(38.7223, -9.1393), "GB" to Pt(51.5074, -0.1278), "FR" to Pt(-20.8789, 55.4481), "FR" to Pt(14.6037, -61.0660), "FR" to Pt(48.5839, 7.7455), "FR" to Pt(41.9192, 8.7386))) assertEquals("$p", c, Lands.at(p))
        for ((r, p) in listOf("Occitanie" to Pt(43.2329, 0.0781), "Grand Est" to Pt(49.2583, 4.0317), "Centre-Val de Loire" to Pt(47.3941, 0.6848), "Bretagne" to Pt(48.1173, -1.6778), "Hauts-de-France" to Pt(50.2492, 3.9156), "La Réunion" to Pt(-20.8789, 55.4481))) assertEquals(r, Lands.region(p)?.name)
        assertEquals(18, Lands.regions.size); assertTrue(Lands.shapes.size > 35)
    }

    @Test fun the_globe_goes_there_and_back() { val e = Eye(48.5, 7.0, 500.0); for (p in listOf(Pt(48.8566, 2.3522), Pt(38.7, -9.1), Pt(60.2, 24.9), Pt(48.5, 7.0), Pt(40.7, -74.0), Pt(5.0, 20.0))) { val q = e.back(e.of(p)!!)!!; assertEquals(p.lat, q.lat, 1e-3); assertEquals(p.lon, q.lon, 1e-3) }
        assertNull("Sydney est derrière", e.of(Pt(-33.87, 151.2))); assertNull("à côté, c'est le ciel", e.back(androidx.compose.ui.geometry.Offset(400f, 400f))); assertTrue("le nord en haut", e.of(Pt(60.0, 7.0))!!.y < 0); assertTrue("l'est à droite", e.of(Pt(48.5, 20.0))!!.x > 0) }
    @Test fun the_globe_turns_under_the_finger() { val g = Globe(46.0, 2.0, 1.0); g.turn(100.0, 0.0, 500.0); assertTrue("tirée à droite, elle montre l'ouest", g.lon < 2.0); g.turn(0.0, 100.0, 500.0); assertTrue("tirée vers le bas, elle montre le nord", g.lat > 46.0); repeat(60) { g.turn(-300.0, 900.0, 500.0) }; assertEquals("jamais la tête en bas", 84.0, g.lat, 1e-9); assertTrue(g.lon in -180.0..180.0)
        repeat(40) { g.zoom(2.0, androidx.compose.ui.geometry.Offset.Zero, 500.0) }; assertEquals(Globe.MAX, g.size, 1e-9); repeat(80) { g.zoom(0.5, androidx.compose.ui.geometry.Offset.Zero, 500.0) }; assertEquals(Globe.MIN, g.size, 1e-9) }
    @Test fun every_country_opens_when_touched() { Lands.read = { asset("monde/$it") }; val e = Earth(Cover { asset("donnees/$it") }); fun at(la: Double, lo: Double) = e.at(Pt(la, lo), 30_000.0)?.code
        for ((c, p) in listOf("US" to Pt(39.0, -98.0), "US" to Pt(40.75, -73.98), "CA" to Pt(46.81, -71.21), "JP" to Pt(35.68, 139.76), "AU" to Pt(-33.87, 151.1), "NZ" to Pt(-36.9, 174.8), "BR" to Pt(-23.55, -46.63), "FR" to Pt(46.5, 2.5), "PT" to Pt(39.5, -8.0), "AR" to Pt(-34.0, -64.0), "RU" to Pt(60.0, 90.0), "CN" to Pt(35.0, 105.0), "FR" to Pt(-21.1, 55.5), "FR" to Pt(4.0, -53.0))) assertEquals("$p", c, at(p.lat, p.lon))
        assertNull("en plein océan", e.at(Pt(30.0, -40.0), 1_000.0)); assertEquals("de loin, le doigt touche l'île d'à côté", "IS", e.at(Pt(63.2, -19.0), 120_000.0)?.code)
        // Chaque pays où l'application marche se montre, avec ses villes dans le cadre.
        for (l in e.served) { val (mid, wide) = e.frame(Zone(l))!!; assertTrue("$l : $wide", wide in 0.01..45.0); val near = e.dots.filter { it.city.land == l && it.city.region.firstOrNull() != '0' }; assertTrue("$l : une ville au moins dans le cadre", near.any { Geo.meters(it.city.pt, mid) / 111_195 <= wide * 1.05 }) } 
        val (us, wide) = e.frame(Zone("US"))!!; assertTrue("les États-Unis sans l'Alaska ni Hawaï : $us $wide", us.lat in 35.0..43.0 && us.lon in -102.0..-90.0 && wide < 26) }

    @Test fun a_timetable_reads_like_the_one_at_the_stop() { val l = Line("x", "T1", Mode.BUS, 0, -1); val day = LocalDate.of(2027, 1, 5); val z = ZoneId.of("Europe/Paris")
        fun at(h: Int, m: Int, to: String = "Hôpital") = day.atStartOfDay(z).plusHours(h.toLong()).plusMinutes(m.toLong()).toInstant().toEpochMilli().let { Departure(l, to, it, it, false) }
        val t = Timetable((6..20).flatMap { h -> listOf(at(h, 5), at(h, 25), at(h, 45)) } + at(12, 15, "Gare") + at(24, 10), null)
        assertEquals("Hôpital", t.main); assertEquals(mapOf("Gare" to 'a'), t.marks); assertEquals(6, t.hours.first().index); assertEquals(24, t.hours.last().index); assertEquals("0", t.hours.last().label); assertEquals(20, t.pace!!.last) }

    @Test fun every_language_is_whole() { val holes = Regex("\\{\\d}"); val want = asset("langues/es.tsv").filter { it.isNotEmpty() && it[0] != '#' }.map { it.substringBefore('\t') }.toList(); assertTrue(want.size > 700)
        for (c in listOf("es", "it", "de", "nl", "pt")) { val rows = asset("langues/$c.tsv").filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }.toList(); assertEquals(c, want, rows.map { it[0] })
            for (r in rows) { assertEquals("$c : $r", 2, r.size); assertEquals("$c : $r", holes.findAll(r[0]).map { it.value }.sorted().toList(), holes.findAll(r[1]).map { it.value }.sorted().toList()); assertEquals("$c : bords de $r", r[0].startsWith("␣") to r[0].endsWith("␣"), r[1].startsWith("␣") to r[1].endsWith("␣")) } }
        val b = Lang.Book(sequenceOf("Leave now\tSal ya", "Leave in {1} min\tSal en {1} min", "in␣\ten␣", "{1} stops\t{1} paradas", "Get off in {1} stops\tBaja en {1} paradas")); assertEquals("Baja en 7 paradas", b["Get off in 7 stops"]); assertEquals("7 paradas", b["7 stops"]); assertEquals("Sal en 12 min", b["Leave in 12 min"]); assertEquals("Sal ya", b["Leave now"]); assertEquals("en ", b["in "]); assertEquals("Unknown", b["Unknown"]) }

    @Test fun a_sentence_is_understood_in_every_language() {
        val now = LocalDate.of(2026, 12, 30).atTime(10, 0).atZone(PARIS).toInstant().toEpochMilli()
        fun r(s: String) = when (val w = Want.read(s, now)) { null -> null; is Want.Go -> "${w.trip.from ?: "ici"} > ${w.trip.to}" + (w.trip.at?.let { " " + Times.day(it).dayOfMonth + " " + Times.hm(it) } ?: "") + (if (w.trip.arrive) " arrivée" else "") + w.avoid.sorted().joinToString("") { " -" + it.name }; is Want.Next -> "passages ${w.stop} [${w.line ?: ""}]"; is Want.State -> "état ${w.line}" }
        val said = mapOf(
            "en" to listOf("Houilles to Nation, tomorrow 8:30, no bus", "I need to be at Nation at 9 tomorrow, no bus", "When is the next train at Houilles?", "Is the RER A running well?"),
            "es" to listOf("de Houilles a Nation, mañana 8:30, sin bus", "Tengo que estar en Nation mañana a las 9, sin bus", "¿Cuándo pasa el próximo tren en Houilles?", "¿Va bien el RER A?"),
            "it" to listOf("da Houilles a Nation, domani 8:30, senza bus", "Devo essere a Nation domani alle 9, senza bus", "Quando passa il prossimo treno a Houilles?", "Il RER A va bene?"),
            "de" to listOf("Houilles nach Nation, morgen 8:30, ohne Bus", "Ich muss morgen um 9 in Nation sein, ohne Bus", "Wann fährt der nächste Zug in Houilles?", "Fährt der RER A normal?"),
            "nl" to listOf("Houilles naar Nation, morgen 8:30, zonder bus", "Ik moet morgen om 9 uur bij Nation zijn, zonder bus", "Wanneer komt de volgende trein in Houilles?", "Rijdt de RER A goed?"),
            "pt" to listOf("Houilles para Nation, amanhã 8:30, sem autocarro", "Tenho de estar em Nation amanhã às 9, sem autocarro", "Quando passa o próximo comboio em Houilles?", "O RER A está a andar bem?"))
        try {
            for ((c, l) in said) { Lang.forced = c; val x = l.map { it to r(it) }
                assertEquals("$c ${x[0]} « ${Tongue.french(x[0].first)} »", "Houilles > Nation 31 8:30 -BUS -NIGHT", x[0].second); assertEquals("$c ${x[1]} « ${Tongue.french(x[1].first)} »", "ici > Nation 31 9:00 arrivée -BUS -NIGHT", x[1].second)
                assertEquals("$c ${x[2]} « ${Tongue.french(x[2].first)} »", "passages Houilles []", x[2].second); assertEquals("$c ${x[3]} « ${Tongue.french(x[3].first)} »", "état rer A", x[3].second)
                // Le français reste compris, et un nom de lieu reste un nom de lieu.
                assertEquals(c, "ici > Nation 31 9:00 arrivée -BUS -NIGHT", r("Je dois être à Nation demain à 9 h, sans bus")); assertEquals(c, "Lille > Tourcoing", r("de Lille à Tourcoing")) }
            fun p(c: String, s: String): String? { Lang.forced = c; return Phrase.read(s, now)?.let { "${it.from ?: "ici"} > ${it.to}" + (it.at?.let { t -> " " + Times.day(t).dayOfMonth + " " + Times.hm(t) } ?: "") + if (it.arrive) " arrivée" else "" } }
            assertEquals("Berlin Hbf > Köln 31 17:00", p("de", "von Berlin Hbf nach Köln morgen um 17 Uhr")); assertEquals("Madrid > Sevilla 1 18:15", p("es", "desde Madrid hasta Sevilla el viernes a las 18.15")); assertEquals("Milano Centrale > Roma Termini 30 19:00", p("it", "da Milano Centrale a Roma Termini stasera"))
            assertEquals("Gent > Oostende 2 8:00", p("nl", "van Gent naar Oostende zaterdag")); assertEquals("Porto > Lisboa 30 17:00", p("pt", "do Porto para Lisboa às 17")); assertEquals("Leeds > York 4 17:30", p("en", "from Leeds to York on Monday at 5:30 pm"))
            assertEquals("Houilles > 12 rue de la Paix", p("es", "de Houilles a 12 rue de la Paix")); assertEquals("Houilles > 12 rue de la Paix", p("fr", "Houilles vers 12 rue de la Paix")); assertEquals("ici > Nation 31 9:00 arrivée", p("fr", "Nation demain avant 9")); assertEquals("Lille > Lyon 1 9:30", p("fr", "Lille vers Lyon vendredi à 9.30"))
            for ((c, l) in mapOf("it" to listOf("Bagno a Ripoli", "Ponte a Ema"), "es" to listOf("Plaza de España", "San Juan de la Cruz"), "de" to listOf("Am Bahnhof Gesundbrunnen", "Zum Hirschen"), "nl" to listOf("Van Baerlestraat", "Voor Clingendael"), "pt" to listOf("Vila Nova de Gaia", "Rua da Prata"), "en" to listOf("King's Cross", "Bank"))) for (x in l) assertNull("$c $x " + p(c, x), p(c, x))
        } finally { Lang.forced = null }
    }
}
