// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.tr
import io.github.joynix28.idfmium.core.Place
import io.github.joynix28.idfmium.notify.Planner
import io.github.joynix28.idfmium.system.Store
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.screen.*
import kotlinx.coroutines.launch

/** Le réglage d'un widget déjà posé, ouvert par l'écran d'accueil. */
class ConfigActivity : ComponentActivity() {
    private var search by mutableStateOf<Page?>(null)
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); Graph.start(this); enableEdgeToEdge(); setResult(Activity.RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0); val f = Widgets.family(this, id); if (id == 0 || f == null) { finish(); return }
        val old = Graph.store.widget(id); val m = Graph.store.mine.value; var look by mutableStateOf(old ?: Store.Look(f.name, trip = m.trips.firstOrNull().takeIf { f.needs == Family.Need.TRIP }, watch = m.watches.firstOrNull().takeIf { f.needs == Family.Need.STOP || f.needs == Family.Need.LINE }, lines = if (f.needs == Family.Need.LINES) m.lines else emptyList()))
        fun done() { Graph.store.widget(id, look); setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); Graph.scope.launch { runCatching { Widgets.one(applicationContext, id, true) }; Planner.set(applicationContext) }; finish() }
        Finder.open = { hint, stops, pick -> search = SearchPage(hint, stops, !stops) { p: Place -> search?.leave(); search = null; pick(p) } }
        setContent { AppTheme { val pad = bars(); val q = search
            if (q != null) { BackHandler { q.leave(); search = null }; q.Show(pad) } else Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Row(Modifier.fillMaxWidth().background(Ui.c.card).padding(top = pad.calculateTopPadding()).padding(horizontal = 20.dp, vertical = 14.dp)) { Txt(f.label(), style = Ui.t.head) }; Box(Modifier.weight(1f)) { Studio(f, look) { look = it } }; Box(Modifier.fillMaxWidth().background(Ui.c.card).padding(16.dp).padding(bottom = pad.calculateBottomPadding())) { MainButton(tr("Enregistrer", "Save"), Modifier.fillMaxWidth(), Ic.Check, enabled = complete(f, look)) { done() } } } } }
    }
    override fun onDestroy() { if (isFinishing) Finder.open = null; super.onDestroy() }
}
