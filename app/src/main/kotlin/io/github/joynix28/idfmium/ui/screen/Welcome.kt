// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.notify.Notices
import io.github.joynix28.idfmium.net.Services
import io.github.joynix28.idfmium.ui.kit.*

/** La première ouverture : ce que fait l'application, la clé dont elle a besoin, et rien d'imposé. */
class WelcomePage : Page() {
    private var step by mutableIntStateOf(0); private val last = 3
    private fun done() { Graph.store.set { it.copy(welcomed = true) }; Nav.tab(0) }
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Show(pad: PaddingValues) { val typing = WindowInsets.isImeVisible; val keys by Graph.vault.keys.collectAsState(); val mine by Graph.store.mine.collectAsState(); val has = keys.any { it.of == Services.PRIM.id }; Phone.turn
        Column(Modifier.fillMaxSize().background(Ui.c.bg).imePadding()) {
            if (typing) Spacer(Modifier.height(pad.calculateTopPadding())) else Hall(Modifier.fillMaxWidth(), step, pad.calculateTopPadding())
            AnimatedContent(step, Modifier.weight(1f), { (fadeIn(tween(220)) + slideInHorizontally { it / 8 }) togetherWith fadeOut(tween(120)) }, label = "étape") { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp), Arrangement.spacedBy(16.dp)) { when (s) {
                    0 -> { Txt(tr("Tous les transports, en direct", "All public transport, live"), style = Ui.t.hero); Txt(tr("Paris, Lille, Tarbes, Rennes… toute la France et les pays voisins, dans une seule application libre.", "Paris, Lille, Tarbes, Rennes… all of France and the countries around it, in one free app."), color = Ui.c.ink2)
                        for ((i, a, b) in listOf(Triple(Ic.PulseFill, tr("Les vraies heures", "The real times"), tr("Retards, suppressions et voies, mis à jour sans cesse. Un horaire théorique est toujours signalé.", "Delays, cancellations and platforms, updated all the time. A scheduled time is always marked.")), Triple(Ic.Here, tr("Porte à porte", "Door to door"), tr("Le chemin à pied, la bonne voiture, l'arrêt où descendre, à voix haute si vous voulez.", "The way on foot, the right carriage, the stop to get off at, aloud if you like.")), Triple(Ic.Screen, tr("L'écran de votre gare", "Your station's screen"), tr("Chez vous, avant de sortir.", "At home, before you go out.")), Triple(Ic.AlarmFill, tr("Prévenu avant de partir", "Told before you leave"), tr("Vos trajets sont vérifiés à votre place.", "Your trips are checked for you.")))) Feature(i, a, b) }
                    1 -> { Txt(tr("Une clé, pour que ça marche", "One key, to make it work"), style = Ui.t.hero); Txt(tr("Idfmium n'a pas de serveur : votre téléphone parle directement aux transports, avec votre clé personnelle, gratuite. Sans celle d'Île-de-France Mobilités, le temps réel des métros, des trams et des bus de la région ne marche pas : il ne reste que les fiches horaires.", "Idfmium has no server: your phone talks directly to the transport services, with your own free key. Without the Île-de-France Mobilités one, live times for the region's metros, trams and buses do not work: only the timetables are left."), color = Ui.c.ink2)
                        ServiceCard(Services.PRIM, keys, !has); PasteCard(); Txt(tr("Le reste de la France, le trafic et la carte marchent sans aucune clé. L'assistant a la sienne, facultative, expliquée dans Plus, Clés d'accès.", "The rest of France, traffic and the map work without any key. The assistant has its own, optional, explained in More, Access keys."), style = Ui.t.label, color = Ui.c.ink3) }
                    2 -> { Txt(tr("Deux autorisations, au choix", "Two permissions, up to you"), style = Ui.t.hero); Txt(tr("Tout fonctionne sans elles, un peu moins bien.", "Everything works without them, a little less well."), color = Ui.c.ink2)
                        val here = Graph.where.allowed; val notes = Notices.allowed(Graph.app); Allow(Ic.Here, tr("Votre position", "Your location"), tr("Pour partir d'où vous êtes et vous guider rue par rue. Jamais lue quand vous n'utilisez pas l'application.", "To start from where you are and guide you street by street. Never read when you are not using the app."), here) { Phone.locate() }; Allow(Ic.BellFill, tr("Les notifications", "Notifications"), tr("L'heure de partir, un train supprimé, la prochaine étape sur l'écran verrouillé.", "Time to leave, a cancelled train, the next step on the lock screen."), notes) { Notices.channels(Graph.app); if (android.os.Build.VERSION.SDK_INT >= 33) Phone.ask("android.permission.POST_NOTIFICATIONS") else Phone.app() } }
                    else -> { Txt(tr("Vos adresses", "Your addresses"), style = Ui.t.hero); Txt(tr("Pour rentrer ou aller au travail en un geste. Vous pouvez aussi le faire plus tard.", "To go home or to work in one touch. You can also do it later."), color = Ui.c.ink2)
                        Card { Item(Ic.Home, tr("Maison", "Home"), note = mine.home?.let { listOf(it.name, it.detail).filter { x -> x.isNotEmpty() }.joinToString(", ") } ?: tr("Ajouter l'adresse", "Add the address"), tint = Ui.c.accent) { Nav.setHome() }; Rule(); Item(Ic.Work, tr("Travail ou école", "Work or school"), note = mine.work?.let { listOf(it.name, it.detail).filter { x -> x.isNotEmpty() }.joinToString(", ") } ?: tr("Ajouter l'adresse", "Add the address"), tint = Ui.c.accent) { Nav.setWork() } }
                        val p by Graph.store.prefs.collectAsState(); Card { Item(Ic.Heart, tr("Mode simple", "Simple mode"), note = tr("Grand texte, contraste fort, l'essentiel seulement", "Large text, strong contrast, essentials only"), on = p.simple) { Graph.store.set { if (it.simple) it.copy(simple = false, big = 1f, strong = false, calm = false) else it.copy(simple = true, big = 1.3f, strong = true, calm = true) } } } }
                } } }
            if (!typing) Column(Modifier.fillMaxWidth().background(Ui.c.card).padding(horizontal = 16.dp, vertical = 14.dp).padding(bottom = pad.calculateBottomPadding()), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 2.dp), Arrangement.spacedBy(6.dp)) { for (i in 0..last) Box(Modifier.size(if (i == step) 22.dp else 7.dp, 7.dp).clip(RoundedCornerShape(4.dp)).background(if (i == step) Ui.c.accent else Ui.c.rule)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (step == 1 && !has) QuietButton(tr("Plus tard", "Later"), Modifier.weight(1f)) { step++ } else if (step > 0) QuietButton(tr("Retour", "Back"), Modifier.weight(1f)) { step-- }; MainButton(when { step == 0 -> tr("Commencer", "Begin"); step == last -> tr("C'est parti", "Let's go"); step == 1 && !has -> tr("Ajouter ma clé", "Add my key"); else -> tr("Continuer", "Continue") }, Modifier.weight(1.4f), enabled = !(step == 1 && !has)) { if (step == last) done() else step++ } }
            }
        } }
    override fun step(): Boolean { if (step > 0) step-- else Phone.activity?.finish(); return true }
}

@Composable private fun Feature(i: ImageVector, a: String, b: String) = Row(Modifier.fillMaxWidth().clip(Round).background(Ui.c.card).padding(16.dp), Arrangement.spacedBy(14.dp)) { Box(Modifier.size(42.dp).clip(Tight).background(Ui.c.soft), Alignment.Center) { Icon(i, null, Modifier.size(21.dp), Ui.c.onSoft) }; Column(Modifier.weight(1f)) { Txt(a, style = Ui.t.item); Txt(b, style = Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Ui.c.ink2) } }
@Composable private fun Allow(i: ImageVector, a: String, b: String, ok: Boolean, onAsk: () -> Unit) = Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Icon(i, null, Modifier.padding(top = 2.dp).size(24.dp), if (ok) Ui.c.live else Ui.c.accent); Column(Modifier.weight(1f)) { Txt(a, style = Ui.t.item); Txt(b, style = Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Ui.c.ink2) } }; if (ok) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.Ok, null, Modifier.size(18.dp), Ui.c.live); Txt(tr("Autorisée", "Allowed"), style = Ui.t.strong, color = Ui.c.live) } else QuietButton(tr("Autoriser", "Allow"), Modifier.fillMaxWidth(), onClick = onAsk) } }

/** Le quai : un train arrive à chaque étape. */
@Composable
private fun Hall(modifier: Modifier, step: Int, top: androidx.compose.ui.unit.Dp) { val lines = remember { Book.famous.let { l -> listOf(Mode.RER, Mode.TRAIN, Mode.METRO, Mode.TRAM).mapNotNull { m -> l.firstOrNull { it.mode == m } } } }; val l = lines.getOrNull(step % lines.size.coerceAtLeast(1)) ?: return; val x = remember { Animatable(-1.2f) }; val calm = Ui.feel.calm; val dark = Ui.c.dark
    LaunchedEffect(step) { if (calm) x.snapTo(0f) else { x.snapTo(-1.2f); x.animateTo(0f, tween(1100, easing = CubicBezierEasing(0.1f, 0.7f, 0.2f, 1f))) } }
    Canvas(modifier.height(108.dp + top).clipToBounds().background(Ui.c.soft)) { val d = Drawings.of(l.mode); val k = 74.dp.toPx() / 40f; val band = 12.dp.toPx(); val y = size.height - band; drawRect(l.color.color(), Offset(0f, y), Size(size.width, band)); for (i in 0..12) drawCircle(Color.White, band * 0.24f, Offset(24.dp.toPx() + i * 40.dp.toPx(), y + band / 2)); vehicle(d, l.color, dark, (size.width - d.width * k) / 2 + x.value * size.width, y - 39.6f * k, k) } }
