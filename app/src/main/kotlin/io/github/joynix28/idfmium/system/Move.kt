// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.system

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.net.Jx
import io.github.joynix28.idfmium.net.Key
import io.github.joynix28.idfmium.notify.Wake
import io.github.joynix28.idfmium.ui.screen.Phone
import io.github.joynix28.idfmium.ui.view.Moving
import io.github.joynix28.idfmium.widget.Widgets
import kotlinx.serialization.builtins.ListSerializer

/**
 * Le passage au nouvel Around. Pour Android, un autre nom de paquet est une autre application : elle s'installe à côté de
 * celle-ci, vient prendre ce que l'on y a mis, puis propose de l'enlever.
 */
object Move {
    /** Le nom de paquet de la suite. */
    const val NEXT = "io.github.joynix28.around"
    private const val DONE = "parti"

    fun there(c: Context): Boolean = runCatching { c.packageManager.getPackageInfo(NEXT, 0) }.isSuccess
    /** Le nouvel Around a tout repris : c'est lui qui prévient, et non plus celle-ci. S'il est enlevé, elle reprend. */
    fun left(c: Context): Boolean = Graph.store.flag(DONE) && there(c)
    fun state(c: Context): Moving = when { left(c) -> Moving.LEFT; there(c) -> Moving.THERE; else -> Moving.READY }

    fun open(c: Context) { c.packageManager.getLaunchIntentForPackage(NEXT)?.let(Phone::start) }
    /** Android demande toujours son accord. */
    fun remove(c: Context) = Phone.start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", c.packageName, null)))

    /** Tout ce que l'on a mis ici. Les clés aussi : elles ne quittent pas le téléphone. */
    internal fun pack(c: Context): Bundle { val s = Store(c); return Bundle().apply { putInt("version", 1); putString("tout", s.export())
        putString("cles", Jx.encodeToString(ListSerializer(Key.serializer()), Vault(c).keys.value))
        putString("widgets", Jx.encodeToString(ListSerializer(Store.Look.serializer()), Widgets.ids(c).mapNotNull(s::widget))) } }
    internal fun done(c: Context) { Store(c).flag(DONE, true); c.sendBroadcast(Intent(c, Wake::class.java)) }
}

/** Ce que le nouvel Around vient chercher, et lui seul : Android vérifie que la même clé l'a signé. */
class Boxes : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? { val c = context ?: return null
        if (c.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) throw SecurityException("Réservé à Around")
        return when (method) { "prendre" -> Move.pack(c); "fini" -> { Move.done(c); Bundle.EMPTY }; else -> null } }
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
}
