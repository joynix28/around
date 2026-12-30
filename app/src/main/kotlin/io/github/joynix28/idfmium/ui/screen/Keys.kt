// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.content.ClipboardManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.trains
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.Field
import kotlinx.coroutines.launch

/** Ranger et essayer des clés. L'état de chacune est gardé tant que l'application est ouverte. */
object Keys {
    class State(val ok: Boolean, val text: String)
    val seen = mutableStateMapOf<String, State>(); val busy = mutableStateListOf<String>()

    fun clip(): String = Graph.app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(Graph.app)?.toString().orEmpty()

    /** Range toutes les clés d'un texte à leur place et les essaie aussitôt. Rend un message. */
    fun take(text: String): Boolean {
        val hits = Services.find(text); val new = hits.filter { !Graph.vault.has(it.secret) }
        if (hits.isEmpty()) { Nav.tell(tr("Aucune clé reconnue dans ce texte.", "No key recognised in this text."), bad = true); return false }
        if (new.isEmpty()) { Nav.tell(tr("Ces clés sont déjà enregistrées.", "These keys are already saved.")); hits.mapNotNull { h -> Graph.vault.keys.value.firstOrNull { it.secret == h.secret } }.forEach(::test); return true }
        for (h in new) if (!add(Key(id(), h.service.id, h.secret))) return false
        Nav.tell(count(new.size, "clé enregistrée", "key saved", "clés enregistrées", "keys saved") + " : " + new.map { it.service.name }.distinct().joinToString(", ")); return true
    }
    fun add(k: Key): Boolean { val first = Graph.vault.keys.value.none { it.service?.ai == true }
        if (!Graph.vault.add(k)) { Nav.tell(tr("Ce téléphone n'a pas pu chiffrer la clé. Rien n'est enregistré.", "This phone could not encrypt the key. Nothing was saved."), bad = true); return false }
        // Ajouter une première IA, c'est vouloir s'en servir. Elle se coupe d'un geste.
        if (first && k.service?.ai == true) Graph.store.set { it.copy(ai = true) }; test(k); return true }
    fun remove(k: Key) { Graph.vault.remove(k.id); Graph.repo.ai.forget(k.id); seen.remove(k.id) }

    fun test(k: Key) { if (k.id in busy) return; busy += k.id; seen.remove(k.id); Graph.scope.launch { val r = attempt { check(k) }.getOrElse { State(false, it.say) }; seen[k.id] = r; busy -= k.id } }

    /** Une vraie demande au service, avec cette clé et aucune autre. */
    private suspend fun check(k: Key): State { val one = Ring { listOf(k.secret) }; return when (k.service) {
        Services.PRIM -> { Prim(one).departures(Graph.repo.big.first().zone.orEmpty(), 0); State(true, tr("Marche", "Working") + (Http.left("PRIM · passages")?.let { tr(" · $it demandes restantes aujourd'hui", " · $it requests left today") } ?: "")) }
        Services.SNCF -> { trains(one).search("nantes", null); State(true, tr("Marche", "Working")) }
        Services.CARTO -> { io.github.joynix28.idfmium.net.Http.get("https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json?" + io.github.joynix28.idfmium.net.Http.q("key" to k.secret)); State(true, tr("Marche", "Working")) }
        else -> { val t = Graph.repo.ai.check(k); if (t.ok) State(true, tr("Marche", "Working") + " · " + seconds(t.ms) + " · " + t.model.substringAfterLast('/')) else State(false, t.why) }
    } }
}
fun seconds(ms: Int) = "%.1f".format(java.util.Locale.ROOT, ms / 1000f).replace('.', if (Lang.code == "en") '.' else ',') + " s"

/** Les clés : lesquelles, à quoi elles servent, où les obtenir. La première est la seule nécessaire. */
class KeysPage(private val first: String? = null) : Page() {
    @Composable
    override fun Show(pad: PaddingValues) { val keys by Graph.vault.keys.collectAsState(); val p by Graph.store.prefs.collectAsState(); val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().background(Ui.c.bg).imePadding()) { Bar(tr("Clés d'accès", "Access keys"), pad)
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 32.dp + pad.calculateBottomPadding()), Arrangement.spacedBy(12.dp)) {
                PasteCard()
                val transit: @Composable () -> Unit = { Title(tr("Transports et carte", "Transport and map")); Services.transit.forEach { ServiceCard(it, keys, it.id == first || it === Services.PRIM && keys.none { k -> k.of == it.id }) } }
                val brains: @Composable () -> Unit = { Title(tr("Assistant", "Assistant")); BrainCard(keys, p.ai) }
                if (first != null && Services[first]?.ai != false) { brains(); transit() } else { transit(); brains() }
                Title(tr("Sans clé", "No key needed")); FreeCard()
            } }
    }
}

/** Coller un message entier : chaque clé est reconnue et rangée. */
@Composable
fun PasteCard() { var text by remember { mutableStateOf("") }; val found = remember(text) { if (text.isBlank()) emptyList() else Services.find(text) }
    Card { Column(Modifier.padding(16.dp).animateContentSize(), Arrangement.spacedBy(12.dp)) {
        Txt(tr("Collez toutes vos clés d'un coup", "Paste all your keys at once"), style = Ui.t.item)
        Txt(tr("Un message, une note, un fichier : IDFMium reconnaît chaque clé et la range. Elles restent chiffrées sur ce téléphone.", "A message, a note, a file: IDFMium recognises each key and files it. They stay encrypted on this phone."), style = Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Ui.c.ink2)
        Field(text, tr("Coller ou écrire ici", "Paste or type here"), secret = true, icon = Ic.Key, end = { if (text.isNotEmpty()) IconButton(Ic.Close, tr("Effacer", "Clear"), tint = Ui.c.ink3, glyph = 18.dp) { text = "" } }) { text = it }
        if (text.isNotBlank()) Txt(if (found.isEmpty()) tr("Aucune clé reconnue pour l'instant.", "No key recognised yet.") else tr("Reconnu : ", "Recognised: ") + found.joinToString(", ") { it.service.name }, style = Ui.t.label, color = if (found.isEmpty()) Ui.c.ink3 else Ui.c.live)
        if (found.isNotEmpty()) MainButton(tr("Enregistrer", "Save"), Modifier.fillMaxWidth(), Ic.Check) { if (Keys.take(text)) text = "" }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { MainButton(tr("Coller", "Paste"), Modifier.weight(1f), Ic.Paste) { val t = Keys.clip(); if (t.isBlank()) Nav.tell(tr("Rien n'est copié pour l'instant.", "Nothing is copied yet."), bad = true) else if (Services.find(t).isEmpty()) text = t.trim().take(4_000) else Keys.take(t) }
            QuietButton(tr("Un fichier", "A file"), Modifier.weight(1f), Ic.Doc) { Phone.load { u -> val t = runCatching { Graph.app.contentResolver.openInputStream(u)!!.use { it.let { i -> val b = java.io.ByteArrayOutputStream(); val part = ByteArray(8_192); while (b.size() < 400_000) { val n = i.read(part); if (n < 0) break; b.write(part, 0, n) }; b.toByteArray() }.decodeToString() } }.getOrNull(); if (t == null) Nav.tell(tr("Ce fichier ne s'ouvre pas.", "This file does not open."), bad = true) else Keys.take(t) } } }
    } } }

/** Un service de transport : ses clés, à quoi elles servent, comment en obtenir une. */
@Composable
fun ServiceCard(s: Service, keys: List<Key>, open: Boolean = false) { val mine = keys.filter { it.of == s.id }; var how by remember(s, open) { mutableStateOf(open) }; val must = s === Services.PRIM
    Card { Column(Modifier.animateContentSize()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (mine.isEmpty()) Ic.Key else Ic.KeyFill, null, Modifier.size(22.dp), if (mine.isNotEmpty()) Ui.c.live else if (must) Ui.c.accent else Ui.c.ink3); Txt(s.name, Modifier.weight(1f), Ui.t.item); if (must) Tagged(tr("Conseillée", "Recommended"), Ui.c.onSoft, Ui.c.soft) else Tagged(tr("Facultative", "Optional"), Ui.c.ink2, Ui.c.sunk); Tagged(s.cost.label(), Ui.c.live, Ui.c.liveSoft) }
            Txt(s.what, style = Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Ui.c.ink2)
        }
        mine.forEach { Rule(16.dp); KeyRow(it) }
        Rule(0.dp); Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { if (how) { HowTo(s) } else Txt(if (mine.isEmpty()) tr("Obtenir une clé", "Get a key") else tr("Ajouter une autre clé", "Add another key"), Modifier.fillMaxWidth().tap { how = true }.padding(vertical = 4.dp), Ui.t.strong, Ui.c.accent) }
    } } }

/** Les étapes, le lien, et le champ où coller. */
@Composable
private fun ColumnScope.HowTo(s: Service, onDone: () -> Unit = {}) { var text by remember { mutableStateOf("") }; var see by remember { mutableStateOf(false) }; var url by remember { mutableStateOf("") }; var model by remember { mutableStateOf("") }; val other = s === Services.OTHER
    if (s.steps.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(Soft).background(Ui.c.sunk).padding(14.dp), Arrangement.spacedBy(8.dp)) { s.steps.forEachIndexed { i, x -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Txt("${i + 1}", style = Ui.t.item, color = Ui.c.accent); Txt(x, Modifier.weight(1f), Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), Ui.c.ink2) } } }
    if (s.page.isNotEmpty()) QuietButton(s.page.removePrefix("https://").substringBefore('/'), Modifier.fillMaxWidth(), Ic.Link) { Links.web(Graph.app, s.page) }
    if (other) { Field(url, "https://…/v1", icon = Ic.Globe) { url = it.trim() }; Field(model, tr("Modèle, si vous en voulez un précis", "Model, if you want a given one"), icon = Ic.Spark) { model = it.trim() } }
    Field(text, tr("Coller la clé ici", "Paste the key here"), secret = !see, icon = Ic.Key, end = { if (text.isEmpty()) IconButton(Ic.Paste, tr("Coller", "Paste"), tint = Ui.c.accent) { text = Keys.clip().trim() } else IconButton(if (see) Ic.EyeOff else Ic.Eye, tr("Montrer", "Show"), tint = Ui.c.ink3) { see = !see } }) { text = it }
    if (text.isNotBlank()) MainButton(tr("Enregistrer", "Save"), Modifier.fillMaxWidth(), Ic.Check, enabled = text.filter { !it.isWhitespace() }.length >= 12 && (!other || url.startsWith("https://"))) { if (Keys.add(Key(id(), s.id, text.filter { !it.isWhitespace() }, url.trimEnd('/').removeSuffix("/chat/completions"), model))) { text = ""; onDone() } } }

/** Une clé enregistrée : marche-t-elle, à quelle vitesse. */
@Composable
private fun KeyRow(k: Key) { val st = Keys.seen[k.id]; val busy = k.id in Keys.busy; val ai = k.service?.ai == true
    Row(Modifier.fillMaxWidth().tap(give = 1f) { Nav.sheet = { KeySheet(k.id) } }.padding(start = 16.dp, end = 10.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (busy) Spinner(size = 20.dp) else Icon(if (!k.on) Ic.Pause else if (st == null) Ic.KeyFill else if (st.ok) Ic.Ok else Ic.Warn, null, Modifier.size(20.dp), if (!k.on || st == null) Ui.c.ink3 else if (st.ok) Ui.c.live else Ui.c.bad)
        Column(Modifier.weight(1f)) { Txt(if (ai) k.service!!.name else k.hint, style = Ui.t.strong, lines = 1); Txt(if (busy) tr("Vérification", "Checking") else if (!k.on) tr("En pause", "Paused") else st?.text ?: if (ai) listOfNotNull(k.hint, Graph.repo.ai.model(k)?.substringAfterLast('/')).joinToString(" · ") else tr("Enregistrée", "Saved"), style = Ui.t.small, color = if (st?.ok == false && !busy) Ui.c.bad else Ui.c.ink3, lines = 3) }
        Icon(Ic.Next, null, Modifier.size(16.dp), Ui.c.ink3)
    } }

/** Tout ce que l'on peut faire d'une clé. */
@Composable
private fun KeySheet(id: String) { val keys by Graph.vault.keys.collectAsState(); val k = keys.firstOrNull { it.id == id } ?: return; val s = k.service ?: return; val st = Keys.seen[id]; val busy = id in Keys.busy
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
        Column { Txt(s.name, style = Ui.t.title); Txt(k.hint, Modifier.padding(top = 3.dp), Ui.t.strong, Ui.c.ink3) }
        if (st != null && !busy) Row(Modifier.fillMaxWidth().clip(Soft).background(if (st.ok) Ui.c.liveSoft else Ui.c.badSoft).padding(12.dp), Arrangement.spacedBy(10.dp)) { Icon(if (st.ok) Ic.Ok else Ic.Warn, null, Modifier.size(18.dp), if (st.ok) Ui.c.live else Ui.c.bad); Txt(st.text, Modifier.weight(1f), Ui.t.label) }
        if (s.ai) { val l = Graph.repo.ai.models(k.copy(model = "")); if (l.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { Txt(tr("Modèle", "Model"), style = Ui.t.item); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Chip(tr("Le meilleur du moment", "Best at the moment"), on = k.model.isEmpty()) { Graph.vault.set(k.copy(model = "")) }; l.forEach { m -> Chip(m.substringAfterLast('/'), on = k.model == m) { Graph.vault.set(k.copy(model = m)) } } }; Txt(tr("S'il est saturé, les autres prennent le relais.", "If it is overloaded, the others take over."), style = Ui.t.small, color = Ui.c.ink3) } }
        Card(color = Ui.c.sunk) { Item(Ic.Test, if (busy) tr("Vérification", "Checking") else tr("Vérifier maintenant", "Check now"), arrow = false, enabled = !busy) { Keys.test(k) }; Item(Ic.Pause, tr("Utiliser cette clé", "Use this key"), on = k.on) { Graph.vault.set(k.copy(on = !k.on)) }; if (s.page.isNotEmpty()) Item(Ic.Link, tr("Ouvrir ", "Open ") + s.page.removePrefix("https://").substringBefore('/')) { Links.web(Graph.app, s.page) }; Item(Ic.Trash, tr("Retirer", "Remove"), tint = Ui.c.bad, arrow = false) { Keys.remove(k); Nav.sheet = null } }
    } }

/** Les IA : celles que l'on a, et toutes celles que l'on peut ajouter. */
@Composable
private fun BrainCard(keys: List<Key>, on: Boolean) { val mine = keys.filter { it.service?.ai == true }.sortedBy { Graph.repo.ai.speed(it) }; var all by remember { mutableStateOf(mine.isEmpty()) }
    Card { Column(Modifier.animateContentSize()) {
        Item(Ic.Spark, tr("Utiliser l'IA dans IDFMium", "Use AI in IDFMium"), note = tr("Facultatif. Vos questions partent chez l'IA qui répond, jamais les horaires.", "Optional. Your questions go to the AI that answers."), on = on && mine.isNotEmpty(), tint = if (on && mine.isNotEmpty()) Ui.c.accent else Ui.c.ink3) { if (mine.isEmpty()) all = true else Graph.store.set { it.copy(ai = !it.ai) } }
        mine.forEach { Rule(16.dp); KeyRow(it) }
        if (mine.isNotEmpty()) Txt(if (mine.size == 1) tr("Ajoutez une deuxième IA, d'un autre fournisseur : elle répondra quand celle-ci sera saturée.", "Add a second AI from another provider: it will answer when this one is overloaded.") else tr("La plus rapide répond. Si elle est saturée ou trop lente, la suivante prend le relais toute seule.", "The fastest one answers. If it is overloaded or slow, the next one takes over by itself."), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), Ui.c.ink3)
        Rule(0.dp); if (!all) Txt(tr("Ajouter une IA", "Add an AI"), Modifier.fillMaxWidth().tap { all = true }.padding(16.dp), Ui.t.strong, Ui.c.accent)
        else Services.ai.forEachIndexed { i, s -> if (i > 0) Rule(16.dp); Row(Modifier.fillMaxWidth().tap(give = 1f) { Nav.sheet = { AddSheet(s) } }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Txt(s.name, style = Ui.t.strong); if (s !== Services.OTHER) Tagged(s.cost.label(), if (s.cost == Service.Cost.FREE) Ui.c.live else Ui.c.ink2, if (s.cost == Service.Cost.FREE) Ui.c.liveSoft else Ui.c.sunk) }; Txt(s.what, Modifier.padding(top = 2.dp), Ui.t.small, Ui.c.ink3) }; Icon(Ic.Plus, null, Modifier.size(20.dp), Ui.c.accent) } }
    } } }

@Composable
private fun AddSheet(s: Service) = Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp), Arrangement.spacedBy(14.dp)) { Column { Txt(s.name, style = Ui.t.title); Txt(s.what, Modifier.padding(top = 3.dp), Ui.t.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), Ui.c.ink2) }; HowTo(s) { Nav.sheet = null } }

/** Tout ce qui marche déjà, sans compte ni clé. */
@Composable
private fun FreeCard() = Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) { for ((a, b) in listOf("Transitous" to tr("trajets et passages en France et ailleurs", "trips and departures in France and beyond"), "IGN" to tr("adresses, chemins à pied, photos aériennes", "addresses, walking routes, aerial photos"), "OpenFreeMap" to tr("fond de carte", "map background"), "Carto" to tr("deux autres cartes, à choisir dans les réglages", "two more maps, to pick in the settings"), tr("Données ouvertes d'Île-de-France Mobilités", "Île-de-France Mobilités open data") to tr("lignes, couleurs, arrêts, tracés, sorties", "lines, colours, stops, tracks, exits"), tr("Annuaire des entreprises", "Business directory") to tr("magasins, écoles, entreprises", "shops, schools, companies"), "Vélib' Métropole" to tr("vélos disponibles", "available bikes"))) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Ic.Ok, null, Modifier.padding(top = 1.dp).size(17.dp), Ui.c.live); Column { Txt(a, style = Ui.t.strong); Txt(b, style = Ui.t.small, color = Ui.c.ink3) } } } }
