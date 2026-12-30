// SPDX-License-Identifier: MIT
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.view.*
import java.io.File

/** Dessine une suite d'images : ce que l'application fait, seconde après seconde. */
@OptIn(ExperimentalComposeUiApi::class)
fun film(name: String, seconds: Float, fps: Int = 16, w: Int = 412, h: Int = 915, scale: Float = 1.3f, skin: Skin = Day, content: @Composable (Float) -> Unit) {
    val clock = mutableFloatStateOf(0f); val dir = File(out, name).apply { deleteRecursively(); mkdirs() }
    val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) { Theme(skin, fonts) { Box(Modifier.fillMaxSize().background(Ui.c.bg)) { content(clock.floatValue) } } }
    val n = (seconds * fps).toInt(); for (i in 0 until n) { clock.floatValue = i / fps.toFloat(); val img = scene.render(i * 1_000_000_000L / fps); File(dir, "%03d.png".format(i)).writeBytes(img.encodeToData()!!.bytes); Thread.sleep(12) }
    scene.close(); println("$name : $n images")
}

/** Le film du README : choisir, comprendre, marcher, attendre au bon endroit, descendre. Les cartes viennent de CARTES. */
fun story(name: String) {
    val j = Real.story; val a = Place(tr("Place des Vosges", "Place des Vosges"), "Paris", 48.85472, 2.36553, Kind.POI); val b = Place("Arc de Triomphe", "Paris", 48.87379, 2.29504, Kind.POI); val found = Real.morning(a, b); val first = j.legs.indexOfFirst { it.ride }; val ride = j.legs[first]
    val maps = System.getenv("CARTES")?.let { d -> File(d).listFiles().orEmpty().filter { it.name.endsWith(".png") }.sorted().map { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() } }.orEmpty()
    val opts = listOf(Option(listOf(j) + found.options.flatMap { it.journeys }.filter { it.rides.size == 1 && it.rides[0].line!!.id == "C01371" && it.start > j.start }.take(3), setOf(Tag.FIRST, Tag.DIRECT))) + found.options.filter { it.first.rides.none { r -> r.line!!.id == "C01371" } }.take(3)
    val soon = j.start - 180_000; val nothing = object : LiveActions { override fun quit() {}; override fun voice() {}; override fun next() {}; override fun back() {}; override fun steps() {}; override fun take(d: Departure) {}; override fun replan() {} }
    val res = object : ResultsActions { override fun back() {}; override fun from() {}; override fun to() {}; override fun swap() {}; override fun time() {}; override fun wishes() {}; override fun set(w: Wishes) {}; override fun open(o: Option, j: Journey) {}; override fun later() {}; override fun earlier() {}; override fun retry() {}; override fun save() {}; override fun keys() {} }
    val det = object : DetailActions { override fun start() {}; override fun save() {}; override fun share() {}; override fun watch() {}; override fun take(leg: Int, d: Departure) {}; override fun stop(c: Call) {}; override fun line(l: Line) {}; override fun show(i: Int) {}; override fun alert(a: Alert, l: Line?) {} }
    // Chaque scène : quand elle commence.
    val marks = listOf(0f, 2.3f, 4.9f, 8.6f, 11.4f); val end = 13.6f
    fun live(f: (Guidance) -> Cue): Cue = f(Guidance(j))
    film(name, end) { t -> val k = marks.indexOfLast { t >= it }
        AnimatedContent(k, transitionSpec = { (slideInHorizontally(tween(420, easing = Motion.out)) { it / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(300)) { -it / 6 } + fadeOut(tween(200))) }, label = "scène") { s -> when (s) {
            0 -> ResultsView(ResultsState(a, b, Wishes(), opts, false, soon - 3_000, found.sources, null), soon, res, PaddingValues(top = 34.dp, bottom = 20.dp))
            1 -> { val ds = DetailState(j, emptyMap(), true); LazyColumn(Modifier.fillMaxSize().background(Ui.c.card), contentPadding = PaddingValues(top = 40.dp)) { item { DetailHead(ds, soon + 40_000, det); Spacer(Modifier.height(14.dp)) }; detailSteps(ds, soon + 40_000, det) } }
            else -> { val u = if (s == k) t - marks[s] else marks.getOrElse(s + 1) { end } - marks[s]; val now: Long; val cue: Cue; var gps = Gps.GOOD; var fix: Fix? = null; val back: ImageBitmap?
                when (s) {
                    2 -> { val m = (30.0 + u.coerceIn(0f, 3.6f) * 19).coerceAtMost(98.0); now = j.start + (m / 1.15 * 1000).toLong(); val g = Guidance(j); val tr = Track(j.legs[0].path); for (x in 0..(m / 4).toInt()) g.locate(Fix(tr.at(x * 4.0), 6f, 1.2f, now - 200)); g.locate(Fix(tr.at(m), 6f, 1.2f, now)); cue = g.tick(now); back = maps.getOrNull(((m - 30) / 1.0).toInt().coerceIn(0, maps.lastIndex.coerceAtLeast(0))) }
                    3 -> { now = ride.start - 121_000 + (u * 26_000).toLong(); val g = Guidance(j); while (g.leg < first) g.next(); cue = g.tick(now); back = null }
                    else -> { now = ride.start + 320_000 + (u * 62_000).toLong(); val g = Guidance(j); while (g.leg < first) g.next(); g.next(); cue = g.tick(now); back = null; gps = Gps.LOST } }
                Box(Modifier.fillMaxSize().background(Color(0xFFE4E8E6))) { if (back != null) Image(back, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else maps.lastOrNull()?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.55f) }
                    val st = LiveState(j, cue, true, now - 9_000, gps = gps, fix = fix); Column(Modifier.align(Alignment.TopStart)) { LiveSign(st, now, Modifier.padding(12.dp).padding(top = 30.dp)); GpsChip(gps, fix, false, Modifier.padding(start = 12.dp)) {} }
                    Column(Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.card).padding(top = 18.dp, bottom = 22.dp)) { LivePanel(st, now, nothing) } } } } }
        // L'heure, comme sur un téléphone.
        Txt(tr("8:30", "8:30"), Modifier.padding(start = 26.dp, top = 9.dp), Ui.t.label, if (k >= 2) Color(0xFF0C1A2B) else Ui.c.ink) }
}
