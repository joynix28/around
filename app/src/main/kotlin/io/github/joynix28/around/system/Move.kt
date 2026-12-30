// SPDX-License-Identifier: MIT
package io.github.joynix28.around.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import io.github.joynix28.around.Graph
import io.github.joynix28.around.core.Lang
import io.github.joynix28.around.data.Moved
import io.github.joynix28.around.data.Release
import io.github.joynix28.around.net.Fault
import io.github.joynix28.around.net.Http
import io.github.joynix28.around.net.Jx
import io.github.joynix28.around.net.Key
import io.github.joynix28.around.net.attempt
import io.github.joynix28.around.notify.Planner
import io.github.joynix28.around.ui.screen.Phone
import io.github.joynix28.around.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/**
 * Jusqu'à la 1.7, Around portait un autre nom de paquet : pour Android, c'était une autre application. Celle-ci reprend ce
 * que l'on y avait mis, d'une application à l'autre et sans rien envoyer ailleurs, puis propose de l'enlever.
 */
object Move {
    const val OLD = "io.github.joynix28.idfmium"
    /** La version de l'ancienne qui sait confier ce qu'elle garde. */
    private const val BRIDGE = "1.7.3"
    private val box = Uri.parse("content://$OLD.demenagement")

    /** L'ancienne application est sur ce téléphone, et c'est bien la nôtre : la même clé l'a signée. */
    fun here(c: Context): Boolean = c.packageManager.checkSignatures(OLD, c.packageName) == PackageManager.SIGNATURE_MATCH
    /** Elle est là, mais trop ancienne pour confier quoi que ce soit. */
    fun late(c: Context): Boolean = here(c) && c.packageManager.resolveContentProvider(box.authority!!, 0) == null
    /** Ce qui en est venu ; null, rien encore. */
    fun took(): Moved? = Graph.store.text("repris")?.let { runCatching { Jx.decodeFromString(Moved.serializer(), it) }.getOrNull() }
    /** Les widgets que l'on y avait posés, avec leurs réglages. */
    fun looks(): List<Store.Look> = Graph.store.text("reposer")?.let { runCatching { Jx.decodeFromString(ListSerializer(Store.Look.serializer()), it) }.getOrNull() }.orEmpty()

    /** Parmi eux, ceux qui sont déjà sur l'écran d'accueil. */
    fun placed(): Set<Store.Look> = Widgets.ids(Graph.app).mapNotNull(Graph.store::widget).toSet()

    private suspend fun ask(what: String): Bundle = withContext(Dispatchers.IO) { Graph.app.contentResolver.call(box, what, null, null) } ?: throw Fault(Fault.Kind.NOTHING)
    /** Prend tout ; ce qui est déjà ici reste. L'ancienne n'est prévenue qu'une fois tout rangé : elle cesse alors d'alerter. */
    suspend fun take(): Result<Moved> = attempt { val c = Graph.app; val b = ask("prendre")
        val m = b.getString("tout")?.let(Graph.store::join) ?: throw Fault(Fault.Kind.NOTHING); val keys = Jx.decodeFromString(ListSerializer(Key.serializer()), b.getString("cles") ?: "[]"); val lost = keys.count { !Graph.vault.add(it) }
        Graph.store.text("reposer", b.getString("widgets") ?: "[]"); val r = Moved(m, keys.size - lost, lost); Graph.store.text("repris", Jx.encodeToString(Moved.serializer(), r))
        Lang.forced = Graph.store.prefs.value.language; Planner.set(c); Shortcuts.set(c); attempt { ask("fini") }; r }

    /** Le fichier qui met l'ancienne à jour, pour qu'elle sache tout confier. */
    suspend fun bridge(): Release = Release.read(Http.get(Http.HOME + "/releases/download/v$BRIDGE/sha256.txt", timeout = 10_000)) ?: throw Fault(Fault.Kind.NOTHING)
    fun open() { Graph.app.packageManager.getLaunchIntentForPackage(OLD)?.let(Phone::start) }
    /** Android demande toujours son accord. Par-dessus l'application : à part, la fin de l'installation d'avant reparaîtrait. */
    fun remove() = Phone.start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", OLD, null)), apart = false)
}
