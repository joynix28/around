// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.view

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import io.github.joynix28.around.core.*
import io.github.joynix28.around.data.Change
import io.github.joynix28.around.ui.kit.*

/** Où en est une nouvelle version : rien, en route, vérifiée, prête, ou ratée. */
sealed interface Fetch { data object Idle : Fetch; data class Load(val done: Long, val all: Long) : Fetch { val part get() = if (all > 0) (done.toFloat() / all).coerceIn(0f, 1f) else 0f }; data object Check : Fetch; data object Ready : Fetch; data class Failed(val why: String) : Fetch }

/** @param next la nouvelle version ; null, celle-ci est la dernière. @param asking on regarde s'il y en a une. @param allowed Android laisse l'application proposer une installation. */
class UpdateState(val now: String, val next: String?, val asking: Boolean, val fetch: Fetch, val changes: List<Change>, val allowed: Boolean, val daily: Boolean, val error: String? = null)
/** Prendre un fichier, puis le confier à l'installateur du téléphone. */
interface FetchActions { fun load(); fun stop(); fun allow(); fun install() }
interface UpdateActions : FetchActions { fun back(); fun look(); fun daily(); fun page() }

private fun size(b: Long) = "%.1f".format(Lang.locale, b / 1_048_576.0)

/** La page des mises à jour : le train va de la version d'ici à la nouvelle, au rythme du téléchargement. */
@Composable
fun UpdateView(s: UpdateState, a: UpdateActions, pad: PaddingValues = PaddingValues()) { val c = Ui.c
    VoyagePage(a::back, s.now, s.next, when (val f = s.fetch) { is Fetch.Load -> f.part; Fetch.Check, Fetch.Ready -> 1f; else -> 0f }, when { s.next != null -> "Around ${s.next}"; s.asking -> tr("Une nouvelle version ?", "A new version?"); else -> tr("Vous êtes à jour", "You are up to date") },
        if (s.next != null) tr("Vous avez la ${s.now}. Vos lieux, vos clés et vos widgets restent en place.", "You have ${s.now}. Your places, keys and widgets stay where they are.") else tr("Version ", "Version ") + s.now, pad) {
        item("bouton") { Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            s.error?.let { Notice(Level.DISTURBED, tr("La page des versions ne répond pas", "The versions page is not answering"), it) }
            when {
                s.next == null -> QuietButton(if (s.asking) tr("Recherche en cours", "Looking") else tr("Chercher à nouveau", "Look again"), Modifier.fillMaxWidth(), Ic.Refresh, enabled = !s.asking, onClick = a::look)
                else -> Fetching(s.fetch, s.allowed, tr("Mettre à jour", "Update"), a)
            } } }
        if (s.changes.isNotEmpty()) item("quoi") { Title(if (s.next != null) tr("Ce qui change", "What changes") else tr("Dans cette version", "In this version"), Modifier.padding(horizontal = 16.dp)) }
        for (x in s.changes) item("v" + x.version) { Card(Modifier.padding(horizontal = 12.dp)) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(9.dp)) { if (s.changes.size > 1) Txt(x.version, style = Ui.t.item)
            for ((deep, t) in x.points) Row(Modifier.padding(start = (deep * 14).dp), Arrangement.spacedBy(10.dp)) { Box(Modifier.padding(top = 8.dp).size(if (deep == 0) 6.dp else 5.dp).clip(CircleShape).background(if (deep == 0) c.accent else c.ink3)); Txt(rich(t), style = Ui.t.body, color = c.ink2) } } } }
        item("choix") { Card(Modifier.padding(horizontal = 12.dp)) { Item(Ic.Refresh, tr("Regarder chaque jour", "Look every day"), note = tr("Une petite demande à GitHub quand vous ouvrez l'application. Rien ne s'installe sans vous.", "One small request to GitHub when you open the app. Nothing installs without you."), on = s.daily, onClick = a::daily); Rule(); Item(Ic.Code, tr("Toutes les versions", "All versions"), note = tr("Sur GitHub, avec leur code", "On GitHub, with their code"), onClick = a::page) } }
    } }

/** Où en est le fichier : le prendre, l'attendre, le vérifier, l'accord d'Android, l'installer. À poser dans une colonne. */
@Composable
fun Fetching(f: Fetch, allowed: Boolean, label: String, a: FetchActions) { val c = Ui.c
    when {
        f is Fetch.Load -> { Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Txt(tr("Téléchargement", "Downloading"), Modifier.weight(1f), Ui.t.strong); if (f.all > 0) Txt(tr("${size(f.done)} sur ${size(f.all)} Mo", "${size(f.done)} of ${size(f.all)} MB"), style = Ui.t.label, color = c.ink2) }; QuietButton(tr("Arrêter", "Stop"), Modifier.fillMaxWidth(), Ic.Close, onClick = a::stop) }
        f is Fetch.Check -> Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Spinner(size = 20.dp); Txt(tr("Vérification du fichier", "Checking the file"), style = Ui.t.strong) }
        f is Fetch.Ready && !allowed -> { Notice(Level.INFO, tr("Android demande votre accord, une seule fois", "Android asks for your consent, only once"), tr("Dans l'écran qui s'ouvre, autorisez Around à installer des applications, puis revenez ici.", "On the screen that opens, allow Around to install apps, then come back here."), lines = 4); MainButton(tr("Autoriser", "Allow"), Modifier.fillMaxWidth(), Ic.Ok, onClick = a::allow) }
        f is Fetch.Ready -> { MainButton(tr("Installer", "Install"), Modifier.fillMaxWidth(), Ic.Check, onClick = a::install); Txt(tr("Le fichier est vérifié : c'est bien celui d'Around.", "The file is checked: it really is Around's."), Modifier.fillMaxWidth(), Ui.t.small, c.ink3, align = androidx.compose.ui.text.style.TextAlign.Center) }
        else -> { if (f is Fetch.Failed) Notice(Level.BLOCKED, tr("La mise à jour n'a pas abouti", "The update did not go through"), f.why, lines = 6); MainButton(if (f is Fetch.Failed) tr("Réessayer", "Try again") else label, Modifier.fillMaxWidth(), Ic.Refresh, onClick = a::load) }
    } }

/** Les passages entre ** ** en gras. */
@Composable
private fun rich(t: String) = buildAnnotatedString { t.split("**").forEachIndexed { i, x -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Ui.c.ink)) { append(x) } else append(x) } }

/** Une page qui avance : le bandeau et son train, un titre, une phrase, puis le reste. */
@Composable
fun VoyagePage(back: () -> Unit, from: String, to: String?, at: Float, title: String, text: String, pad: PaddingValues, content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.veiled(pad), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("haut") { TopRow(back); Voyage(from, to, at) }
        item("titre") { Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(3.dp)) { Txt(title, style = Ui.t.hero); Txt(text, style = Ui.t.body, color = Ui.c.ink2) } }
        content()
    }

/** Deux gares, et le train entre les deux. @param to null : rien où aller. @param at où en est le train, de 0 à 1. */
@Composable
private fun Voyage(from: String, to: String?, at: Float) { val train = Drawings.of(Mode.TGV); val part by animateFloatAsState(at, tween(420)); val logo = rememberVectorPainter(Logo.around); val sky = Brush.linearGradient(listOf(Color(0xFF3D8BFF), Color(0xFF0A2C86)))
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(sky).padding(top = 22.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(logo, null, Modifier.height(148.dp).aspectRatio(Logo.around.viewportWidth / Logo.around.viewportHeight))
        if (to != null) { Canvas(Modifier.padding(horizontal = 34.dp).padding(top = 14.dp).fillMaxWidth().height(44.dp).clearAndSetSemantics { }) { val y = size.height - 7.dp.toPx(); val line = 5.dp.toPx(); val k = 0.86.dp.toPx(); val w = train.width * k; val x = (size.width - w) * part; val gold = Color(0xFFFFC83A)
            drawLine(Color.White.copy(alpha = 0.32f), Offset(0f, y), Offset(size.width, y), line, StrokeCap.Round); if (part > 0f) drawLine(gold, Offset(0f, y), Offset(if (part >= 1f) size.width else x + w / 2, y), line, StrokeCap.Round)
            for (o in listOf(0f, size.width)) { drawCircle(Color(0xFF0B2C80), 7.dp.toPx(), Offset(o, y)); drawCircle(Color.White, 4.6.dp.toPx(), Offset(o, y)) }
            vehicle(train, 0xFFEB3B52.toInt(), true, x, y - line / 2 - 39.6f * k, k) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) { Txt(from, Modifier.weight(1f), Ui.t.label, Color.White.copy(alpha = 0.85f)); Txt(to, style = Ui.t.label, color = Color.White) } }
    } }
