// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import io.github.joynix28.idfmium.core.Book
import io.github.joynix28.idfmium.core.Lang
import io.github.joynix28.idfmium.data.OpenData
import io.github.joynix28.idfmium.data.Repo
import io.github.joynix28.idfmium.net.Ai
import io.github.joynix28.idfmium.net.Http
import io.github.joynix28.idfmium.system.*
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Le rapport d'erreur vit dans son propre processus et n'a besoin de rien d'autre.
        if (Build.VERSION.SDK_INT >= 28 && getProcessName() != packageName) return
        Crash.watch(this); Graph.start(this)
    }
}

/** Ce que toute l'application partage. Rien n'est lu ni calculé avant d'être demandé. */
@SuppressLint("StaticFieldLeak")
object Graph {
    lateinit var app: Context; private set
    lateinit var store: Store; private set
    lateinit var vault: Vault; private set
    lateinit var repo: Repo; private set
    lateinit var where: Locator; private set
    val open get() = repo.open
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> Crash.note(e) })
    val started get() = ::app.isInitialized

    fun start(c: Context) {
        if (started) return
        app = c.applicationContext; store = Store(app); vault = Vault(app); Lang.forced = store.prefs.value.language
        Http.version = BuildConfig.VERSION_NAME; Http.restore(store.uses()); Http.onUse = { store.keepUses(it) }
        fun read(name: String): Sequence<String> = sequence { app.assets.open("donnees/$name").bufferedReader().use { r -> while (true) yield(r.readLine() ?: break) } }
        Book.load(read("lignes.tsv"))
        val keys = { vault.keys.value }; repo = Repo(OpenData(::read), keys, File(app.filesDir, "horaires").apply { mkdirs() }, Ai(keys, { store.text("ia") }, { store.text("ia", it) })); repo.seats = { store.mine.value.seats }; where = Locator(app)
        // Les arrêts sont prêts avant la première lettre tapée.
        scope.launch(Dispatchers.Default) { repo.open.stops; repo.open.stations }
        scope.launch(Dispatchers.Default) { Shortcuts.set(app) }
    }

    fun restart() { val i = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return; app.startActivity(android.content.Intent.makeRestartActivityTask(i.component)); Process.killProcess(Process.myPid()) }
}
