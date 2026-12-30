// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.Sncf
import org.junit.Assert.*
import org.junit.Test

/** Les messages de la SNCF : ce qui s'affiche, pour quel train, et la voiture qu'ils conseillent. */
class SncfTest {
    private val at = Times.iso("2026-12-30T10:00:00+01:00")!!
    private fun note(id: String, trains: String, vararg said: Pair<String, String>, from: String = "2026-12-30T00:00:00+01:00", to: String = "2026-12-30T23:59:00+01:00") =
        "<PtSituationElement><SituationNumber>$id</SituationNumber><Progress>published</Progress><ValidityPeriod><StartTime>$from</StartTime><EndTime>$to</EndTime></ValidityPeriod>" + said.joinToString("") { (k, v) -> k.split('.').let { (l, n) -> "<$n xml:lang=\"$l\">" + v.replace("&", "&amp;").replace("<", "&lt;") + "</$n>" } } + "<Consequences>" + trains.split(' ').joinToString("") { "<TrainNumberRef>$it</TrainNumberRef>" } + "</Consequences></PtSituationElement>"
    private fun read(vararg notes: String, lang: String = "fr") = Sncf.read(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Siri xmlns=\"http://www.siri.org.uk/siri\"><Situations>" + notes.joinToString("") + "</Situations></Siri>").toByteArray(), lang)
    private fun by(l: List<Sncf.Note>) = l.flatMap { n -> n.trains.map { it to n } }.groupBy({ it.first }, { it.second })
    private fun leg(number: String, to: String, toward: String = to) = Leg(Mode.TRAIN, Call("Paris Gare de Lyon", 48.844, 2.373), Call(to, 43.58, 4.99), at, at + 3_600_000, line = Line("t", "TER", Mode.TRAIN, 0, -1), toward = toward, mission = number)

    @Test fun a_cause_is_said_in_one_line() { val n = read(note("1", "4655", "FR.Summary" to "Trafic perturbé", "FR.Detail" to "<p>Nos équipes interviennent.&nbsp;Cause : panne de signalisation entre TOULOUSE MATABIAU et CARCASSONNE.</p>")).single()
        assertEquals("Trafic perturbé : panne de signalisation entre Toulouse Matabiau et Carcassonne", n.title); assertEquals(Level.DISTURBED, Sncf.alert(n).level) }
    @Test fun an_empty_title_gives_way_to_the_message() { val n = read(note("1", "876254", "FR.Summary" to "Plus d'information :", "FR.Detail" to "Un train en panne sur la ligne perturbe la circulation. Merci.")).single(); assertEquals("Un train en panne sur la ligne perturbe la circulation", n.title) }
    @Test fun the_language_of_the_app_comes_first() { val x = note("1", "886174", "FR.Summary" to "Placement à l'avant du train", "EN.Summary" to "Board at the front of the train", "FR.Detail" to "Montez à l'avant pour Miramas", "EN.Detail" to "Board at the front for Miramas"); assertEquals("Board at the front of the train", read(x, lang = "en").single().title); assertEquals("Placement à l'avant du train", read(x, lang = "es").single().title) }
    @Test fun short_platforms_and_split_trains_say_where_to_board() {
        val all = by(read(note("1", "17700", "FR.Summary" to "Placement à l'avant", "FR.Detail" to "Les portes ne seront pas à quai en gares de Miramas et St-Rambert d'Albon. Les voyageurs à destination de ces gares sont priés de monter à l'avant du train."),
            note("2", "859273 859123", "FR.Summary" to "Positionnement rame", "FR.Detail" to "La rame du 859273, à destination de Pornic, se situe en queue de train. La rame du 859123, à destination de St-Gilles, se situe en tête de train.")))
        assertEquals(Board.Zone.FRONT, Sncf.tell(leg("17700", "Miramas"), all).board?.zone); assertEquals(Board.Zone.FRONT, Sncf.tell(leg("17700", "Saint-Rambert-d'Albon"), all).board?.zone); assertNull(Sncf.tell(leg("17700", "Avignon Centre"), all).board)
        assertEquals(Board.Zone.BACK, Sncf.tell(leg("859273", "Pornic"), all).board?.zone); assertEquals(Board.Zone.FRONT, Sncf.tell(leg("859123", "Saint-Gilles-Croix-de-Vie"), all).board?.zone) }
    @Test fun a_message_about_another_day_stays_away() { val all = by(read(note("1", "866523", "FR.Summary" to "Votre TER du 31/12 sera supprimé", "FR.Detail" to "Votre TER du 31/12 sera supprimé.", to = "2026-12-31T23:59:00+01:00")))
        assertTrue(Sncf.about("866523", at, all).isEmpty()); assertEquals(1, Sncf.about("866523", at + 86_400_000, all).size) }
    @Test fun works_planned_for_later_and_travel_tips_are_dropped() { assertTrue(read(note("1", "1", "FR.Summary" to "Travaux prévus en janvier", "FR.Detail" to "Travaux prévus du 18 au 29 janvier."), note("2", "2", "FR.Summary" to "N'oubliez pas vos bagages", "FR.Detail" to "N'oubliez rien, surtout vos bagages.")).isEmpty()) }
    @Test fun old_messages_leave_with_their_reason() { val all = by(read(note("1", "4655", "FR.Summary" to "Train retardé", "FR.Detail" to "Cause : panne de train."))); val l = Sncf.tell(leg("4655", "Miramas"), all); assertEquals(1, l.alerts.size); assertEquals(0, Sncf.tell(l, mapOf("9" to emptyList())).alerts.size); assertEquals(1, Sncf.tell(l, all).alerts.size) }
}
