// SPDX-License-Identifier: MIT
package io.github.joynix28.around

import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.*
import io.github.joynix28.around.net.Jx
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek

/** Reprendre ce que gardait l'ancienne application, sans rien perdre ni rien doubler. */
class MovedTest {
    private val gare = Place("Houilles - Carrières-sur-Seine", "Houilles", 48.9197, 2.1856, Kind.STOP, "stop:64741"); private val nation = Place("Nation", "Paris", 48.8484, 2.3959, Kind.STOP, "stop:nation"); private val lille = Place("Gare Lille Flandres", "Lille", 50.6365, 3.0700, Kind.STOP, "stop:lille")
    private val aller = Trip("a", "Aller", gare, nation); private val alarme = Alarm("r", aller, setOf(DayOfWeek.MONDAY.value), 8 * 60)
    private val avant = Mine(home = gare, places = listOf(nation), recents = listOf(nation, lille), trips = listOf(aller), watches = listOf(Watch("w", gare)), lines = listOf("C01742"), alarms = listOf(alarme), wishes = Wishes(avoid = setOf(Mode.BUS)))

    @Test fun `sur une application neuve, tout arrive`() { assertEquals(avant, Mine().with(avant)) }
    @Test fun `rien n'est double, rien n'est perdu`() { val ici = Mine(home = lille, places = listOf(lille, nation), trips = listOf(aller.copy(name = "Le matin"), Trip("b", "", null, lille))); val m = ici.with(avant)
        assertEquals("la maison d'ici reste", lille, m.home); assertEquals(listOf(lille, nation), m.places); assertEquals(listOf("Le matin", ""), m.trips.map { it.name }); assertEquals(avant.watches, m.watches); assertEquals(avant.alarms, m.alarms); assertEquals(avant.wishes, m.wishes); assertEquals("reprendre deux fois ne change rien", m, m.with(avant)) }
    @Test fun `on dit ce qui est arrive, et rien d'autre`() { Lang.forced = "fr"; try {
        assertEquals(listOf("2 lieux", "1 trajet", "1 arrêt suivi", "1 trajet surveillé", "3 clés d'accès", "Vos réglages"), Moved(avant, 3, 0).words()); assertEquals(listOf("Vos réglages"), Moved(Mine(), 0, 0).words()) } finally { Lang.forced = null } }
    /** Un réglage d'avant, sous un nom qui n'existe plus, ne fait pas perdre les autres. */
    @Test fun `les reglages d'avant se lisent encore`() { val p = Jx.decodeFromString(Prefs.serializer(), """{"look":"NIGHT","colors":"IDFMIUM","map":"IGN","voice":false,"welcomed":true}"""); assertEquals(Look.NIGHT, p.look); assertEquals(Colors.AROUND, p.colors); assertEquals(MapStyle.IGN, p.map); assertFalse(p.voice); assertTrue(p.welcomed) }
}
