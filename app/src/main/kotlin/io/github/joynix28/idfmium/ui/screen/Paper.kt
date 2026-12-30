// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.net.*
import io.github.joynix28.idfmium.system.Links
import io.github.joynix28.idfmium.ui.kit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.roundToInt

/** Les documents téléchargés. Un plan ouvert une fois s'ouvre ensuite sans réseau. */
private object Desk {
    private val dir get() = File(Graph.app.filesDir, "plans").apply { mkdirs() }
    private fun name(u: String) = java.security.MessageDigest.getInstance("SHA-1").digest(u.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
    fun file(u: String, end: String = ".pdf") = File(dir, name(u) + end)
    fun has(u: String) = file(u).length() > 0

    /** Écrit à côté puis remplace : une coupure ne laisse pas de document abîmé. @param days au-delà, il est repris s'il y a du réseau. */
    suspend fun fetch(u: String, end: String = ".pdf", days: Int = 30, onPart: (Float) -> Unit = {}): File = withContext(Dispatchers.IO) { val f = file(u, end); val old = f.length() > 0; if (old && System.currentTimeMillis() - f.lastModified() < days * 86_400_000L) return@withContext f
        try { require(u.startsWith("https://")); val c = URL(u).openConnection() as HttpURLConnection; c.connectTimeout = 9_000; c.readTimeout = 25_000; c.setRequestProperty("User-Agent", "IDFMium/${Http.version} (+${Http.HOME})")
            try { if (c.responseCode !in 200..299) throw Fault(Fault.Kind.SERVER, c.responseCode); val whole = c.contentLengthLong; val t = File(f.path + ".neuf"); var n = 0L
                c.inputStream.use { i -> t.outputStream().use { o -> val b = ByteArray(64 * 1024); while (true) { ensureActive(); val k = i.read(b); if (k < 0) break; n += k; if (n > 80_000_000) throw Fault(Fault.Kind.REFUSED); o.write(b, 0, k); if (whole > 0) onPart(n / whole.toFloat()) } } }
                if (n < 100) throw Fault(Fault.Kind.NOTHING); f.delete(); t.renameTo(f); f } finally { c.disconnect() }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (old) f else throw e as? Fault ?: Fault(Fault.Kind.OFFLINE) } }
}

/** Une petite image du réseau, gardée elle aussi. */
@Composable
private fun picture(u: String?): ImageBitmap? { var b by remember(u) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(u) { if (u != null) b = attempt { val f = Desk.fetch(u, ".img", 60); withContext(Dispatchers.IO) { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); o.inJustDecodeBounds = false; o.inSampleSize = max(1, minOf(o.outWidth, o.outHeight) / 260); BitmapFactory.decodeFile(f.path, o)?.asImageBitmap() } }.getOrNull() }
    return b }

/** Tous les plans : ceux d'ici, puis ceux de la région. */
class PapersPage : Page() {
    private var here by mutableStateOf<List<Papers.Paper>?>(null); private var region by mutableStateOf<List<Papers.Paper>?>(null); private var error by mutableStateOf<String?>(null)
    private fun load() { error = null; scope.launch { attempt { Papers.region() }.onSuccess { region = it }.onFailure { error = it.say } }; scope.launch { val p = Graph.where.fresh(3_600_000)?.pt ?: Nav.chart.seen?.takeIf { it.zoom > 10 }?.centre; here = if (p == null || !Geo.inIdf(p)) emptyList() else attempt { Papers.around(p) }.getOrDefault(emptyList()) } }
    init { load() }
    @Composable
    override fun Show(pad: PaddingValues) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) { Bar(tr("Plans officiels", "Official maps"), pad)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 28.dp + pad.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Txt(tr("Publiés par Île-de-France Mobilités. Un plan ouvert une fois reste lisible sans réseau.", "Published by Île-de-France Mobilités. A map opened once stays readable offline."), Modifier.padding(horizontal = 6.dp), Ui.t.label, Ui.c.ink2) }
            here?.takeIf { it.isNotEmpty() }?.let { l -> item { Title(tr("Autour d'ici", "Around here")) }; items(l.size) { Row_(l[it], it) } }
            val r = region; if (r != null) { item { Title(tr("Toute la région", "The whole region")) }; items(r.size) { Row_(r[it], it) } } else if (error != null) item { Empty(Ic.Offline, tr("Plans indisponibles", "Maps unavailable"), error!!, action = tr("Réessayer", "Try again"), onAction = ::load) } else items(4) { Ghost(88.dp) }
        } }
    @Composable
    private fun Row_(p: Papers.Paper, i: Int) = Card(Modifier.arrive(i, p.url), onClick = { Nav.open(PaperPage(p)) }) { Row(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { val b = picture(p.thumb); val s = RoundedCornerShape(12.dp)
        Box(Modifier.size(64.dp).clip(s).background(Ui.c.sunk).border(HAIR, Ui.c.rule, s), Alignment.Center) { if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium) else Icon(Ic.Map, null, Modifier.size(26.dp), Ui.c.accent) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Txt(p.name, style = Ui.t.item, lines = 3); val saved = remember(p.url) { Desk.has(p.url) }; Txt(listOfNotNull(Papers.month(p.day).ifEmpty { null }, p.mega.takeIf { it > 0 }?.let { "%.1f ".format(Lang.locale, it) + if (Lang.french) "Mo" else "MB" }, if (saved) tr("gardé", "saved") else null).joinToString(" · "), style = Ui.t.label, color = Ui.c.ink3) }
        Icon(Ic.Next, null, Modifier.size(16.dp), Ui.c.ink3) } }
}

/** Le document ouvert : ses pages, dessinées à la taille où on les regarde. */
private class Pdf(f: File) : java.io.Closeable {
    private val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); private val r = PdfRenderer(fd); private val lock = Mutex(); private var shut = false; val count = r.pageCount
    suspend fun size(i: Int): IntSize = withContext(Dispatchers.IO) { lock.withLock { r.openPage(i).use { IntSize(it.width, it.height) } } }
    suspend fun draw(i: Int, w: Int, h: Int, m: Matrix): Bitmap? = withContext(Dispatchers.IO) { lock.withLock { if (shut) null else r.openPage(i).use { p -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(android.graphics.Color.WHITE); p.render(b, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
    override fun close() { Graph.scope.launch(Dispatchers.IO) { lock.withLock { if (!shut) { shut = true; runCatching { r.close(); fd.close() } } } } }
}

/** Un plan, net à tous les agrandissements : la partie que l'on regarde est redessinée dès que le doigt s'arrête. */
class PaperPage(private val p: Papers.Paper) : Page() {
    override val full get() = true
    private var pdf by mutableStateOf<Pdf?>(null); private var part by mutableFloatStateOf(0f); private var error by mutableStateOf<String?>(null); private var page by mutableIntStateOf(0)
    private fun load() { error = null; scope.launch { attempt { val f = Desk.fetch(p.url) { part = it }; withContext(Dispatchers.IO) { try { Pdf(f) } catch (e: Exception) { f.delete(); throw Fault(Fault.Kind.SERVER) } } }.onSuccess { pdf = it }.onFailure { error = it.say } } }
    init { load() }
    override fun leave() { pdf?.close(); super.leave() }
    @Composable
    override fun Show(pad: PaddingValues) = Column(Modifier.fillMaxSize().background(Ui.c.bg)) {
        Bar(p.name, pad); val d = pdf
        Box(Modifier.weight(1f).fillMaxWidth().background(if (Ui.c.dark) Color(0xFF1A212C) else Color(0xFFDDE3EA))) {
            if (d != null) key(page) { Leafs(d, page) } else if (error != null) Box(Modifier.align(Alignment.Center)) { Empty(Ic.Offline, tr("Ce plan ne s'ouvre pas", "This map does not open"), error!!, action = tr("Réessayer", "Try again"), onAction = ::load) } else Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Spinner(size = 34.dp); Txt(if (part > 0) "${(part * 100).roundToInt()} %" else tr("Téléchargement", "Downloading"), style = Ui.t.label, color = Ui.c.ink2) }
        }
        Row(Modifier.fillMaxWidth().background(Ui.c.card).padding(horizontal = 14.dp, vertical = 8.dp).padding(bottom = pad.calculateBottomPadding()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Txt(listOf(Papers.month(p.day), "Île-de-France Mobilités").filter { it.isNotEmpty() }.joinToString(" · "), Modifier.weight(1f), Ui.t.label, Ui.c.ink2, 2)
            if (d != null && d.count > 1) { IconButton(Ic.Back, tr("Page précédente", "Previous page"), enabled = page > 0) { page-- }; Txt("${page + 1}/${d.count}", style = Ui.t.label); IconButton(Ic.Next, tr("Page suivante", "Next page"), enabled = page < d.count - 1) { page++ } }
            IconButton(Ic.Link, tr("Ouvrir dans une autre application", "Open in another app")) { Links.web(Graph.app, p.url) }
        }
    }

    private class Shot(val image: ImageBitmap, val scale: Float, val at: Offset)
    @Composable
    private fun Leafs(d: Pdf, i: Int) { var view by remember { mutableStateOf(IntSize.Zero) }; var paper by remember { mutableStateOf(IntSize.Zero) }; var base by remember { mutableStateOf<ImageBitmap?>(null) }; var shot by remember { mutableStateOf<Shot?>(null) }; val go = rememberCoroutineScope()
        // [zoom] 1 : la page tient en entier. [at] : le coin de la page à l'écran.
        val zoom = remember { Animatable(1f) }; val x = remember { Animatable(0f) }; val y = remember { Animatable(0f) }
        fun fit() = if (paper.width == 0 || view.width == 0) 1f else minOf(view.width / paper.width.toFloat(), view.height / paper.height.toFloat())
        fun hold(v: Float, full: Float, room: Int) = if (full <= room) (room - full) / 2 else v.coerceIn(room - full, 0f)
        suspend fun place(z: Float, ax: Float, ay: Float, soft: Boolean = false) { val k = fit() * z; val nx = hold(ax, paper.width * k, view.width); val ny = hold(ay, paper.height * k, view.height); if (soft) coroutineScope { launch { zoom.animateTo(z, tween(280, easing = Motion.out)) }; launch { x.animateTo(nx, tween(280, easing = Motion.out)) }; launch { y.animateTo(ny, tween(280, easing = Motion.out)) } } else { zoom.snapTo(z); x.snapTo(nx); y.snapTo(ny) } }
        fun around(c: Offset, z: Float): Offset { val r = z / zoom.value; return Offset(c.x - (c.x - x.value) * r, c.y - (c.y - y.value) * r) }
        LaunchedEffect(d, i) { paper = d.size(i) }
        LaunchedEffect(paper, view) { if (paper.width == 0 || view.width == 0) return@LaunchedEffect; place(1f, 0f, 0f); val k = fit() * 1.6f; val m = Matrix().apply { setScale(k, k) }; base = d.draw(i, (paper.width * k).roundToInt().coerceIn(1, 4000), (paper.height * k).roundToInt().coerceIn(1, 4000), m)?.asImageBitmap() }
        LaunchedEffect(zoom.value, x.value, y.value, base) { if (base == null || zoom.value < 1.5f) { if (zoom.value < 1.5f) shot = null; return@LaunchedEffect }; delay(130); val z = zoom.value; val o = Offset(x.value, y.value); val k = fit() * z; val m = Matrix().apply { setScale(k, k); postTranslate(o.x, o.y) }; d.draw(i, view.width, view.height, m)?.let { shot = Shot(it.asImageBitmap(), z, o) } }
        Canvas(Modifier.fillMaxSize().clipToBounds().onSizeChanged { view = it }
            .pointerInput(d) { detectTransformGestures { c, pan, by, _ -> val z = (zoom.value * by).coerceIn(1f, 14f); val o = around(c, z) + pan; go.launch { place(z, o.x, o.y) } } }
            .pointerInput(d) { detectTapGestures(onDoubleTap = { c -> val z = if (zoom.value > 3.4f) 1f else (zoom.value * 2.6f).coerceAtMost(14f); val o = around(c, z); go.launch { place(z, o.x, o.y, true) } }) }) {
            val b = base ?: return@Canvas; val k = fit() * zoom.value; val o = Offset(x.value, y.value)
            drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), IntOffset(o.x.roundToInt(), o.y.roundToInt()), IntSize((paper.width * k).roundToInt(), (paper.height * k).roundToInt()), filterQuality = FilterQuality.Medium)
            shot?.let { s -> val r = zoom.value / s.scale; drawImage(s.image, IntOffset.Zero, IntSize(s.image.width, s.image.height), IntOffset((o.x - s.at.x * r).roundToInt(), (o.y - s.at.y * r).roundToInt()), IntSize((s.image.width * r).roundToInt(), (s.image.height * r).roundToInt()), filterQuality = FilterQuality.Medium) }
        } }
}
