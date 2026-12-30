// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.view

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.Moved
import io.github.joynix28.around.ui.kit.*

/** Un widget de l'ancienne application. @param on il est déjà reposé. */
class Piece(val name: String, val about: String, val on: Boolean)

/**
 * La reprise de l'ancienne application.
 * @param here elle est encore sur le téléphone. @param late elle est trop ancienne pour confier ce qu'elle garde. @param took ce qui est arrivé ; null, on le demande encore. @param mute elle ne répond pas.
 */
class MoveState(val here: Boolean, val late: Boolean, val took: Moved?, val pieces: List<Piece>, val fetch: Fetch, val allowed: Boolean, val mute: Boolean = false)
interface MoveActions : FetchActions { fun back(); /** Ouvre l'ancienne application. */ fun wake(); fun remove(); fun place(i: Int); fun done() }

/** Le train va de l'ancienne application à celle-ci, et dit ce qu'il apporte. */
@Composable
fun MoveView(s: MoveState, a: MoveActions, pad: PaddingValues = PaddingValues()) { val c = Ui.c; val full = Modifier.fillMaxWidth()
    VoyagePage(a::back, tr("Ancienne application", "Old app"), "Around", if (s.took != null) 1f else if (s.late) 0f else 0.5f,
        if (s.took != null) tr("Tout est là", "Everything is here") else if (s.late) tr("L'ancienne application d'abord", "The old app first") else tr("Vos affaires arrivent", "Your things are on their way"),
        when { s.took != null && s.here -> tr("Pour Android, Around est maintenant une autre application. L'ancienne ne sert plus : vous pouvez l'enlever.", "To Android, Around is now another app. The old one is no longer needed: you can remove it.")
            s.took != null -> tr("L'ancienne application est partie. Il n'y a plus qu'un Around.", "The old app is gone. There is only one Around now.")
            s.late -> tr("Vos lieux, vos trajets, vos réglages et vos clés y sont encore. Mettez-la à jour : elle saura les confier au nouvel Around.", "Your places, trips, settings and keys are still in it. Update it: it will then hand them over to the new Around.")
            else -> tr("Vos lieux, vos trajets, vos réglages et vos clés viennent de l'ancienne application. Rien ne passe par internet.", "Your places, trips, settings and keys come from the old app. Nothing goes through the internet.") }, pad) {
        item("bouton") { Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            when {
                s.took != null -> { if (s.here) MainButton(tr("Enlever l'ancienne application", "Remove the old app"), full, Ic.Trash, onClick = a::remove); if (s.here) QuietButton(tr("Continuer", "Continue"), full, onClick = a::done) else MainButton(tr("Continuer", "Continue"), full, onClick = a::done) }
                s.late -> { Fetching(s.fetch, s.allowed, tr("Mettre à jour l'ancienne application", "Update the old app"), a); if (s.fetch !is Fetch.Load && s.fetch !is Fetch.Check) QuietButton(tr("Commencer sans elle", "Start without it"), full, onClick = a::done) }
                s.mute -> { Notice(Level.DISTURBED, tr("L'ancienne application ne répond pas", "The old app is not answering"), tr("Certains téléphones l'empêchent de se réveiller toute seule. Ouvrez-la, puis revenez ici.", "Some phones stop it from waking up by itself. Open it, then come back here."), lines = 4); MainButton(tr("Ouvrir l'ancienne application", "Open the old app"), full, Ic.Next, onClick = a::wake); QuietButton(tr("Commencer sans elle", "Start without it"), full, onClick = a::done) }
                else -> Row(full.heightIn(min = 54.dp), Arrangement.Center, Alignment.CenterVertically) { Spinner(size = 22.dp) }
            } } }
        s.took?.let { t -> item("quoi") { Card(Modifier.padding(horizontal = 12.dp)) { t.words().forEachIndexed { i, x -> if (i > 0) Rule(52.dp); Row(full.padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Ic.Ok, null, Modifier.size(22.dp), c.live); Txt(x, style = Ui.t.strong) } } } }
            if (t.lost > 0) item("cles") { Notice(Level.DISTURBED, tr("Il manque des clés", "Some keys are missing"), tr("Ce téléphone n'a pas pu les chiffrer. Ajoutez-les à nouveau dans Plus, Clés d'accès.", "This phone could not encrypt them. Add them again in More, Access keys."), Modifier.padding(horizontal = 16.dp), 4) } }
        if (s.took != null && s.pieces.isNotEmpty()) { item("widgets") { Column(Modifier.padding(horizontal = 20.dp).padding(top = 6.dp), Arrangement.spacedBy(3.dp)) { Txt(tr("Vos widgets", "Your widgets"), style = Ui.t.title); Txt(tr("Android ne les transfère pas. Un geste les repose, réglés comme avant.", "Android does not move them. One touch places them again, set up as before."), style = Ui.t.label, color = c.ink3) } }
            item("poser") { Card(Modifier.padding(horizontal = 12.dp)) { s.pieces.forEachIndexed { i, p -> if (i > 0) Rule(); Item(Ic.Widgets, p.name, note = p.about, value = if (p.on) tr("Posé", "In place") else tr("Poser", "Place it"), tint = if (p.on) c.live else c.accent, arrow = !p.on, onClick = { a.place(i) }) } } } }
        if (s.took != null) item("reste") { Txt(tr("Android vous redemandera la position et les notifications : lui seul peut les accorder.", "Android will ask you again for location and notifications: only it can grant them."), Modifier.padding(horizontal = 20.dp), Ui.t.small, c.ink3) }
    } }
