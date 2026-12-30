// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** De vraies réponses des services, gardées le jour où l'application les a mal comprises. */
class TripTest {
    private fun trips(n: String) = Json.parseToJsonElement(File("src/test/reponses/$n.json").readText()).jsonObject["itineraries"]!!.jsonArray
    /** La même réponse, avec ces champs changés dans ses étapes. */
    private fun JsonElement.legs(f: (JsonObject) -> JsonObject) = JsonObject(jsonObject + ("legs" to JsonArray(jsonObject["legs"]!!.jsonArray.map { f(it.jsonObject) })))
    private val yes = JsonPrimitive(true)

    /** Un train qui ne repart pas de son terminus y est « supprimé » ; le calculateur le dit de la marche qui le quitte, et tout roule. */
    @Test fun `une marche supprimee ne supprime pas le trajet`() { val l = trips("transitous-marche-supprimee"); assertTrue(l.isNotEmpty())
        for (e in l) { val j = Open.journey(e, null, null)!!; assertTrue("la réponse le dit pourtant", e.jsonObject["legs"]!!.jsonArray.any { it.jsonObject["cancelled"] == yes }); assertFalse(j.rides.joinToString { it.line!!.name }, j.cancelled); assertTrue(j.rides.size >= 2); assertFalse(j.broken) } }

    @Test fun `un vehicule supprime supprime le trajet`() { val e = trips("transitous-marche-supprimee").first().legs { if (it["mode"] == JsonPrimitive("WALK")) it else JsonObject(it + ("cancelled" to yes)) }; assertTrue(Open.journey(e, null, null)!!.cancelled) }

    @Test fun `les heures restent celles de la reponse, en direct ou prevues`() { val j = Open.journey(trips("transitous-marche-supprimee").first(), null, null)!!; assertTrue(j.live); for ((a, b) in j.legs.zipWithNext()) assertTrue(a.end <= b.start); assertEquals(j.minutes, ((j.end - j.start) / 60_000).toInt()) }
}
