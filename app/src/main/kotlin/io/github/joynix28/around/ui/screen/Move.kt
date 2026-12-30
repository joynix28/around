// SPDX-License-Identifier: MIT
package io.github.joynix28.around.ui.screen

import android.Manifest
import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import io.github.joynix28.around.Graph
import io.github.joynix28.around.net.attempt
import io.github.joynix28.around.net.say
import io.github.joynix28.around.system.Move
import io.github.joynix28.around.system.Store
import io.github.joynix28.around.system.Updates
import io.github.joynix28.around.ui.view.*
import io.github.joynix28.around.widget.Family
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** La reprise de l'ancienne application : à la première ouverture, puis depuis l'accueil tant qu'elle est encore là. */
class MovePage : Page(), MoveActions, Fetcher { override val full get() = true
    private var took by mutableStateOf(Move.took()); private var mute by mutableStateOf(false); private var busy = false; private var looks by mutableStateOf(Move.looks())
    @Composable
    override fun Show(pad: PaddingValues) { val f by Updates.fetch.collectAsState(); val turn = Phone.turn; val here = remember(turn) { Move.here(Graph.app) }; val late = remember(turn) { Move.late(Graph.app) }
        // De retour ici, l'ancienne a peut-être appris à tout confier ; ou bien elle n'est plus là, et il n'y a rien à reprendre.
        LaunchedEffect(turn) { if (took == null) { if (!here) done() else if (!late) again() } }
        val placed by produceState(emptySet<Store.Look>(), looks) { while (looks.isNotEmpty()) { value = Move.placed(); delay(1_500) } }
        MoveView(MoveState(here, late, took, looks.map { l -> val x = Family.entries.firstOrNull { it.name == l.family }; Piece(x?.label().orEmpty(), l.trip?.title ?: l.watch?.stop?.name ?: x?.about().orEmpty(), l in placed) }, f, allowed(), mute), this, pad) }
    /** La première fois, revenir en arrière commence sans elle. */
    override fun step(): Boolean = (Nav.stack.size == 1 && !Graph.store.prefs.value.welcomed).also { if (it) done() }
    override fun back() { Nav.back() }
    private fun again() { if (busy) return; busy = true; mute = false; scope.launch { Move.take().onSuccess { Updates.stop(); looks = Move.looks(); took = it }.onFailure { mute = true }; busy = false } }
    override fun wake() = Move.open()
    override fun load() { scope.launch { attempt { Move.bridge() }.onSuccess { Updates.load(it, Move.OLD) }.onFailure { Updates.fetch.value = Fetch.Failed(it.say) } } }
    override fun remove() = Move.remove()
    override fun place(i: Int) { val l = looks.getOrNull(i) ?: return; pin(Family.entries.firstOrNull { it.name == l.family } ?: return, l) }
    override fun done() { if (!Graph.store.prefs.value.welcomed) { Nav.swap(WelcomePage()); return }; Nav.tab(0)
        if (!Graph.where.allowed) Phone.ask(*listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 }).toTypedArray()) }
}
