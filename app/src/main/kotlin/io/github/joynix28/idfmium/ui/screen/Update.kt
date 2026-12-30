// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.data.Change
import io.github.joynix28.idfmium.data.Release
import io.github.joynix28.idfmium.net.Http
import io.github.joynix28.idfmium.net.attempt
import io.github.joynix28.idfmium.net.say
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.system.Move
import io.github.joynix28.idfmium.system.Updates
import io.github.joynix28.idfmium.ui.view.*
import kotlinx.coroutines.launch

/** La nouvelle version : ce qu'elle change, puis la prendre et l'installer sans quitter l'application. */
class UpdatePage : Page(), UpdateActions { override val full get() = true
    private var next by mutableStateOf(Updates.known()); private var asking by mutableStateOf(false); private var changes by mutableStateOf<List<Change>>(emptyList()); private var error by mutableStateOf<String?>(null)
    init { look() }
    @Composable
    override fun Show(pad: PaddingValues) { val f by Updates.fetch.collectAsState(); val p by Graph.store.prefs.collectAsState(); Phone.turn; val ok = Updates.allowed
        // De retour des réglages d'Android, l'installation reprend toute seule.
        var was by remember { mutableStateOf(ok) }; LaunchedEffect(ok) { if (ok && !was && Updates.fetch.value == Fetch.Ready) Updates.install(); was = ok }
        UpdateView(UpdateState(Updates.now, next?.version, asking, f, changes, ok, p.updates, error, Move.state(Graph.app)), this, pad) }
    override fun back() { Nav.back() }
    override fun look() { if (asking) return; asking = true; error = null; scope.launch { attempt { Updates.check(true) }.onSuccess { r: Release? -> next = r }.onFailure { error = it.say }; attempt { Updates.changes() }.onSuccess { changes = it }; asking = false } }
    override fun load() { next?.let(Updates::load) }
    override fun open() = Move.open(Graph.app)
    override fun remove() = Move.remove(Graph.app)
    override fun stop() = Updates.stop()
    override fun allow() = Updates.allow()
    override fun install() = Updates.install()
    override fun daily() = Graph.store.set { it.copy(updates = !it.updates) }
    override fun page() { Links.web(Graph.app, Http.HOME + "/releases") }
}
