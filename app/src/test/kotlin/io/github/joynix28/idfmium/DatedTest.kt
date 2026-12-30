// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.Alert
import io.github.joynix28.idfmium.core.Dated
import io.github.joynix28.idfmium.core.Level
import io.github.joynix28.idfmium.core.Times
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une annonce publiée la veille ne perturbe pas le trajet du jour. Les titres sont de vrais titres, lus le 30 décembre 2026. */
class DatedTest {
    private val now = Times.iso("2026-12-30T17:00:00+01:00")!!
    private fun says(title: String, body: String = "", near: Long = now) = Dated.start(title, body, near)?.let { Times.toNavitia(it) }

    @Test fun `le jour écrit dans le titre`() {
        assertEquals("20261231T140000", says("Charles de Gaulle Étoile non desservie le 31/12 partir de 14h"))
        assertEquals("20270101T000000", says("Alerte météo - Tempête Eric le 1er janvier"))
        assertEquals("20270104T000000", says("Ligne L : Mouvement social local lundi 4 janvier 2027"))
        assertEquals("20261225T000000", says("RER A- Adaptation de l'offre de transport du 25/12/26 au 01/01/27"))
        assertEquals("20270104T000000", says("Ligne J : Issou Porcheville -> Mantes la Jolie du 04 au 08/01"))
        assertEquals("20270122T000000", says("Ligne J : Paris St-Lazare <> Houilles C. les 22, 29/01 et 05/02"))
        assertEquals("20261223T000000", says("RER D : Paris Lyon <> Melun", "Période : dans la nuit.\nDates : du mercredi 23 au au jeudi 31 décembre hors jours fériés."))
        assertEquals("20270111T224000", says("Ligne J : Paris St-Lazare <> Mantes via Poissy du 11/01 au 04/02", "Période : en semaine, à partir de 22h40.\nDates : du lundi 11 janvier au jeudi 04 février, sauf les 22 et 29 janvier."))
    }

    @Test fun `une liste qui passe d'un mois à l'autre commence le mois d'avant`() {
        assertEquals("20261228T000000", says("Travaux du 28 au 3 janvier")); assertEquals("20261231T000000", says("Métro 14 : horaires modifiés les 31 décembre et 1er janvier"))
    }

    @Test fun `le jour écrit dans le texte, quand le titre se tait`() {
        assertEquals("20270102T000000", says("Travaux entre Auber et Nation", "Travaux entre Auber et Nation\nDate : samedi 2 janvier\nUn bus de remplacement circule."))
        assertEquals("20270102T220000", says("Trafic interrompu", "Le trafic sera interrompu le samedi 2 janvier à partir de 22 h. Pensez à préparer votre trajet."))
        assertNull(says("Trafic perturbé", "Le trafic est perturbé sur toute la ligne. Pour préparer votre trajet du lundi 4 janvier, consultez l'application."))
    }

    @Test fun `ce qui n'est pas un début`() {
        for (t in listOf("Station Auber fermée jusqu'au 5 janvier", "Reprise du trafic lundi 4 janvier", "Travaux prolongés du 2 au 4 janvier", "Lignes 10/12 : trafic perturbé", "1/3 des trains supprimés", "Ligne L : ralenti", "Service assuré 24/7", "Trafic interrompu ce jour, le 31/12 aussi", "T3a/T3b : interconnexion", "Fin prévue le 2 janvier")) assertNull(t, says(t))
    }

    @Test fun `la période ne bouge que si le jour nommé y tombe`() {
        val given = listOf(listOf(now - 3_600_000, now + 40 * 3_600_000)); val t = "Étoile non desservie le 31/12 à partir de 14h"
        val a = Alert("1", t, "", Level.DISTURBED, Dated.periods(t, "", given)); val at = Times.iso("2026-12-31T14:00:00+01:00")!!
        assertFalse(a.active(now)); assertTrue(a.active(at + 1)); assertEquals(at, a.next(now))
        assertFalse("un trajet de ce soir n'est pas perturbé", a.during(now + 600_000, now + 3_000_000, now)); assertTrue(a.during(at + 600_000, at + 1_200_000, now))
        // Un jour hors de la période, sans doute mal compris : rien ne change.
        val far = "Travaux le 12 mars"; assertEquals(given, Dated.periods(far, "", given)); assertEquals(listOf(listOf(0L, Long.MAX_VALUE)), Dated.periods(t, "", listOf(listOf(0L, Long.MAX_VALUE))))
    }

    @Test fun `une annonce en cours touche le train qui part bientôt, pas celui de demain`() {
        val a = Alert("1", "Trafic ralenti", "", Level.DISTURBED, listOf(listOf(now - 600_000, now + 600_000)))
        assertTrue(a.during(now + 3_000_000, now + 4_000_000, now)); assertFalse(a.during(now + 80_000_000, now + 82_000_000, now)); assertTrue(a.during(now - 3_000_000, now + 3_000_000, now))
    }
}
