// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.screen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import io.github.joynix28.around.Graph
import io.github.joynix28.around.data.Change
import io.github.joynix28.around.data.Release
import io.github.joynix28.around.net.Http
import io.github.joynix28.around.net.attempt
import io.github.joynix28.around.net.say
import io.github.joynix28.around.system.Links
import io.github.joynix28.around.system.Updates
import io.github.joynix28.around.ui.view.*
import kotlinx.coroutines.launch

/** Ce que partagent les pages qui prennent un fichier et l'installent. */
interface Fetcher : FetchActions { override fun stop() = Updates.stop(); override fun allow() = Updates.allow(); override fun install() = Updates.install() }
/** Android laisse-t-il installer ? De retour de ses réglages, l'installation reprend toute seule. */
@Composable
internal fun allowed(): Boolean { Phone.turn; val ok = Updates.allowed; var was by remember { mutableStateOf(ok) }; LaunchedEffect(ok) { if (ok && !was && Updates.fetch.value == Fetch.Ready) Updates.install(); was = ok }; return ok }

/** La nouvelle version : ce qu'elle change, puis la prendre et l'installer sans quitter l'application. */
class UpdatePage : Page(), UpdateActions, Fetcher { override val full get() = true
    private var next by mutableStateOf(Updates.known()); private var asking by mutableStateOf(false); private var changes by mutableStateOf<List<Change>>(emptyList()); private var error by mutableStateOf<String?>(null)
    init { look() }
    @Composable
    override fun Show(pad: PaddingValues) { val f by Updates.fetch.collectAsState(); val p by Graph.store.prefs.collectAsState()
        UpdateView(UpdateState(Updates.now, next?.version, asking, f, changes, allowed(), p.updates, error), this, pad) }
    override fun back() { Nav.back() }
    override fun look() { if (asking) return; asking = true; error = null; scope.launch { attempt { Updates.check(true) }.onSuccess { r: Release? -> next = r }.onFailure { error = it.say }; attempt { Updates.changes() }.onSuccess { changes = it }; asking = false } }
    override fun load() { next?.let(Updates::load) }
    override fun daily() = Graph.store.set { it.copy(updates = !it.updates) }
    override fun page() { Links.web(Graph.app, Http.HOME + "/releases") }
}
