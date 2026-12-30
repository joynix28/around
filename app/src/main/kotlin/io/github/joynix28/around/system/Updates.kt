// SPDX-License-Identifier: MIT
package io.github.joynix28.around.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.joynix28.around.BuildConfig
import io.github.joynix28.around.Graph
import io.github.joynix28.around.core.Lang
import io.github.joynix28.around.core.tr
import io.github.joynix28.around.data.Change
import io.github.joynix28.around.data.Release
import io.github.joynix28.around.net.Http
import io.github.joynix28.around.net.Jx
import io.github.joynix28.around.net.attempt
import io.github.joynix28.around.net.say
import io.github.joynix28.around.ui.view.Fetch
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/**
 * Les nouvelles versions, prises et installées depuis l'application. Android demande toujours son accord avant d'installer.
 * Le fichier est vérifié deux fois : son empreinte est celle que publie la version, et la même clé que celle de
 * l'application déjà là l'a signé.
 */
object Updates {
    val now: String get() = BuildConfig.VERSION_NAME.substringBefore('-')
    val fetch = MutableStateFlow<Fetch>(Fetch.Idle); private var job: Job? = null; /** Ce que l'on est en train de prendre. */ private var going: Release? = null
    private val dir get() = File(Graph.app.cacheDir, "maj")
    private class Stop(val why: String) : Exception(why)

    /** Une version plus récente que celle-ci ? Demandé une fois par jour au plus. */
    suspend fun check(force: Boolean = false): Release? { val s = Graph.store; val t = System.currentTimeMillis()
        if (force || s.prefs.value.updates && t - s.long("maj") > 86_400_000) attempt { Release.read(Http.get(Http.HOME + "/releases/latest/download/sha256.txt", timeout = 10_000)) }.onSuccess { r -> s.long("maj", t); if (r != null) s.text("version", Jx.encodeToString(Release.serializer(), r)) }.onFailure { if (force) throw it }
        return known().also { if (it == null && going == null) dir.deleteRecursively() } }
    fun known(): Release? = Graph.store.text("version")?.let { runCatching { Jx.decodeFromString(Release.serializer(), it) }.getOrNull() }?.takeIf { Release.newer(it.version, now) }

    /** Ce qui change depuis la version de ce téléphone, ou dans celle-ci quand il n'y en a pas de plus récente. */
    suspend fun changes(): List<Change> = Change.read(Http.get(Http.RAW + if (Lang.french) "CHANGELOG.md" else "CHANGELOG.en.md", ttl = 600_000, timeout = 10_000), now, known()?.version ?: now)

    fun stop() { job?.cancel(); going = null; fetch.value = Fetch.Idle }
    /** Prend la version, la vérifie, puis propose de l'installer. Un téléchargement coupé reprend où il en était. @param who l'application qu'elle remplace : celle-ci, ou l'ancienne. */
    fun load(r: Release, who: String = Graph.app.packageName) { if (job?.isActive == true) return; going = r; fetch.value = Fetch.Load(0, 0)
        job = Graph.scope.launch { attempt { dir.mkdirs(); val done = File(dir, r.file); val part = File(dir, r.file + ".part"); dir.listFiles()?.forEach { if (it != done && it != part) it.delete() }
            if (!done.exists()) { Http.file(Http.HOME + "/releases/download/v${r.version}/${r.file}", part) { a, b -> fetch.value = Fetch.Load(a, b) }; fetch.value = Fetch.Check; if (!part.renameTo(done)) throw Stop(tr("Il n'y a plus de place sur ce téléphone.", "There is no room left on this phone.")) } else fetch.value = Fetch.Check
            wrong(done, r, who)?.let { why -> done.delete(); throw Stop(why) } }
            .onSuccess { fetch.value = Fetch.Ready; install() }.onFailure { fetch.value = Fetch.Failed((it as? Stop)?.why ?: it.say) } } }

    /** Ce qui empêche d'installer ce fichier, ou rien. */
    private fun wrong(f: File, r: Release, who: String): String? { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { s -> val b = ByteArray(65_536); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        if (d.digest().joinToString("") { "%02x".format(it) } != r.mark) return tr("Le fichier reçu est abîmé. Il a été effacé : réessayez.", "The file received is damaged. It was deleted: try again.")
        // Les deux façons de demander la signature : selon la version d'Android, une seule répond pour un fichier.
        val pm = Graph.app.packageManager; @Suppress("DEPRECATION") val flags = PackageManager.GET_SIGNATURES or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        @Suppress("DEPRECATION") fun keys(p: PackageInfo?) = ((if (Build.VERSION.SDK_INT >= 28) p?.signingInfo?.apkContentsSigners else null) ?: p?.signatures)?.mapTo(HashSet()) { it.toCharsString() }.orEmpty()
        val new = pm.getPackageArchiveInfo(f.path, flags); val old = pm.getPackageInfo(who, flags)
        return if (new?.packageName == old.packageName && (keys(new).isEmpty() || keys(new) == keys(old))) null else tr("Cette application n'a pas été installée depuis GitHub : sa signature est différente. Désinstallez-la, puis prenez la nouvelle version sur la page du projet.", "This app was not installed from GitHub: its signature is different. Uninstall it, then get the new version from the project page.") }

    /** Android laisse-t-il l'application proposer une installation ? */
    val allowed get() = Graph.app.packageManager.canRequestPackageInstalls()
    fun allow() = io.github.joynix28.around.ui.screen.Phone.start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + Graph.app.packageName)))
    /** Ouvre l'installateur du téléphone. */
    fun install() { val f = (going ?: known())?.let { File(dir, it.file) }?.takeIf { it.exists() } ?: return; if (!allowed) return; val c: Context = Graph.app
        io.github.joynix28.around.ui.screen.Phone.start(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(c, c.packageName + ".fichiers", f), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
}
