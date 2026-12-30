// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.Change
import io.github.joynix28.idfmium.ui.kit.*

/** Où en est une nouvelle version : rien, en route, vérifiée, prête, ou ratée. */
sealed interface Fetch { data object Idle : Fetch; data class Load(val done: Long, val all: Long) : Fetch { val part get() = if (all > 0) (done.toFloat() / all).coerceIn(0f, 1f) else 0f }; data object Check : Fetch; data object Ready : Fetch; data class Failed(val why: String) : Fetch }

/** Le passage au nouvel Around, qui est pour Android une autre application : à prendre, installé, ou déjà chez soi. */
enum class Moving { READY, THERE, LEFT }

/** @param next la nouvelle version ; null, celle-ci est la dernière. @param asking on regarde s'il y en a une. @param allowed Android laisse l'application proposer une installation. */
class UpdateState(val now: String, val next: String?, val asking: Boolean, val fetch: Fetch, val changes: List<Change>, val allowed: Boolean, val daily: Boolean, val error: String? = null, val move: Moving = Moving.READY)
interface UpdateActions { fun open(); fun remove(); fun back(); fun look(); fun load(); fun stop(); fun allow(); fun install(); fun daily(); fun page() }

private fun size(b: Long) = "%.1f".format(Lang.locale, b / 1_048_576.0)

/** La page des mises à jour : le train va de la version d'ici à la nouvelle, au rythme du téléchargement. */
@Composable
fun UpdateView(s: UpdateState, a: UpdateActions, pad: PaddingValues = PaddingValues()) { val c = Ui.c
    LazyColumn(Modifier.veiled(pad), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("haut") { TopRow(a::back); Banner(s) }
        item("titre") { Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(3.dp)) {
            Txt(when { s.move == Moving.LEFT -> tr("Tout est dans le nouvel Around", "Everything is in the new Around"); s.move == Moving.THERE -> tr("Le nouvel Around est installé", "The new Around is installed"); s.next != null -> "Around ${s.next}"; s.asking -> tr("Une nouvelle version ?", "A new version?"); else -> tr("Vous êtes à jour", "You are up to date") }, style = Ui.t.hero)
            Txt(when { s.move == Moving.LEFT -> tr("Cette ancienne application ne sert plus : vous pouvez l'enlever.", "This old app is no longer needed: you can remove it."); s.move == Moving.THERE -> tr("Ouvrez-le : il reprend vos lieux, vos trajets, vos réglages et vos clés.", "Open it: it takes over your places, trips, settings and keys.")
                s.next != null -> tr("Vous avez la ${s.now}. Pour Android, le nouvel Around est une autre application : il s'installe à côté de celle-ci, puis reprend vos lieux, vos trajets, vos réglages et vos clés. Seuls les widgets seront à reposer.", "You have ${s.now}. To Android, the new Around is another app: it installs next to this one, then takes over your places, trips, settings and keys. Only the widgets have to be placed again.") else -> tr("Version ", "Version ") + s.now }, style = Ui.t.body, color = c.ink2) } }
        item("bouton") { Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) { val f = s.fetch
            s.error?.let { Notice(Level.DISTURBED, tr("La page des versions ne répond pas", "The versions page is not answering"), it) }
            when {
                s.move == Moving.LEFT -> { MainButton(tr("Enlever cette ancienne application", "Remove this old app"), Modifier.fillMaxWidth(), Ic.Trash, onClick = a::remove); QuietButton(tr("Ouvrir le nouvel Around", "Open the new Around"), Modifier.fillMaxWidth(), Ic.Next, onClick = a::open) }
                s.move == Moving.THERE -> MainButton(tr("Ouvrir le nouvel Around", "Open the new Around"), Modifier.fillMaxWidth(), Ic.Next, onClick = a::open)
                s.next == null -> QuietButton(if (s.asking) tr("Recherche en cours", "Looking") else tr("Chercher à nouveau", "Look again"), Modifier.fillMaxWidth(), Ic.Refresh, enabled = !s.asking, onClick = a::look)
                f is Fetch.Load -> { Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Txt(tr("Téléchargement", "Downloading"), Modifier.weight(1f), Ui.t.strong); if (f.all > 0) Txt(tr("${size(f.done)} sur ${size(f.all)} Mo", "${size(f.done)} of ${size(f.all)} MB"), style = Ui.t.label, color = c.ink2) }; QuietButton(tr("Arrêter", "Stop"), Modifier.fillMaxWidth(), Ic.Close, onClick = a::stop) }
                f is Fetch.Check -> Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Spinner(size = 20.dp); Txt(tr("Vérification du fichier", "Checking the file"), style = Ui.t.strong) }
                f is Fetch.Ready && !s.allowed -> { Notice(Level.INFO, tr("Android demande votre accord, une seule fois", "Android asks for your consent, only once"), tr("Dans l'écran qui s'ouvre, autorisez Around à installer des applications, puis revenez ici.", "On the screen that opens, allow Around to install apps, then come back here."), lines = 4); MainButton(tr("Autoriser", "Allow"), Modifier.fillMaxWidth(), Ic.Ok, onClick = a::allow) }
                f is Fetch.Ready -> { MainButton(tr("Installer", "Install"), Modifier.fillMaxWidth(), Ic.Check, onClick = a::install); Txt(tr("Le fichier est vérifié : c'est bien celui d'Around.", "The file is checked: it really is Around's."), Modifier.fillMaxWidth(), Ui.t.small, c.ink3, align = androidx.compose.ui.text.style.TextAlign.Center) }
                else -> { if (f is Fetch.Failed) Notice(Level.BLOCKED, tr("La mise à jour n'a pas abouti", "The update did not go through"), f.why, lines = 6); MainButton(if (f is Fetch.Failed) tr("Réessayer", "Try again") else tr("Mettre à jour", "Update"), Modifier.fillMaxWidth(), Ic.Refresh, onClick = a::load) }
            } } }
        if (s.changes.isNotEmpty()) item("quoi") { Title(if (s.next != null) tr("Ce qui change", "What changes") else tr("Dans cette version", "In this version"), Modifier.padding(horizontal = 16.dp)) }
        for (x in s.changes) item("v" + x.version) { Card(Modifier.padding(horizontal = 12.dp)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(9.dp)) { if (s.changes.size > 1) Txt(x.version, style = Ui.t.item)
            for ((deep, t) in x.points) Row(Modifier.padding(start = (deep * 14).dp), Arrangement.spacedBy(10.dp)) { Box(Modifier.padding(top = 8.dp).size(if (deep == 0) 6.dp else 5.dp).clip(CircleShape).background(if (deep == 0) c.accent else c.ink3)); Txt(rich(t), style = Ui.t.body, color = c.ink2) } } } }
        item("choix") { Card(Modifier.padding(horizontal = 12.dp)) { Item(Ic.Refresh, tr("Regarder chaque jour", "Look every day"), note = tr("Une petite demande à GitHub quand vous ouvrez l'application. Rien ne s'installe sans vous.", "One small request to GitHub when you open the app. Nothing installs without you."), on = s.daily, onClick = a::daily); Rule(); Item(Ic.Code, tr("Toutes les versions", "All versions"), note = tr("Sur GitHub, avec leur code", "On GitHub, with their code"), onClick = a::page) } }
    } }

/** Les passages entre ** ** en gras. */
@Composable
private fun rich(t: String) = buildAnnotatedString { t.split("**").forEachIndexed { i, x -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Ui.c.ink)) { append(x) } else append(x) } }

@Composable
private fun Banner(s: UpdateState) { val train = Drawings.of(Mode.TGV); val part by animateFloatAsState(when (val f = s.fetch) { is Fetch.Load -> f.part; Fetch.Check, Fetch.Ready -> 1f; else -> 0f }, tween(420)); val logo = rememberVectorPainter(Logo.around); val sky = Brush.linearGradient(listOf(Color(0xFF3D8BFF), Color(0xFF0A2C86)))
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(sky).padding(top = 22.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(logo, null, Modifier.height(148.dp).aspectRatio(Logo.around.viewportWidth / Logo.around.viewportHeight))
        // Deux gares, deux versions, et le train entre les deux.
        if (s.next != null) { Canvas(Modifier.padding(horizontal = 34.dp).padding(top = 14.dp).fillMaxWidth().height(44.dp).clearAndSetSemantics { }) { val y = size.height - 7.dp.toPx(); val line = 5.dp.toPx(); val k = 0.86.dp.toPx(); val w = train.width * k; val x = (size.width - w) * part; val gold = Color(0xFFFFC83A)
            drawLine(Color.White.copy(alpha = 0.32f), Offset(0f, y), Offset(size.width, y), line, StrokeCap.Round); if (part > 0f) drawLine(gold, Offset(0f, y), Offset(if (part >= 1f) size.width else x + w / 2, y), line, StrokeCap.Round)
            for (o in listOf(0f, size.width)) { drawCircle(Color(0xFF0B2C80), 7.dp.toPx(), Offset(o, y)); drawCircle(Color.White, 4.6.dp.toPx(), Offset(o, y)) }
            vehicle(train, 0xFFEB3B52.toInt(), true, x, y - line / 2 - 39.6f * k, k) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) { Txt(s.now, Modifier.weight(1f), Ui.t.label, Color.White.copy(alpha = 0.85f)); Txt(s.next, style = Ui.t.label, color = Color.White) } }
    } }
