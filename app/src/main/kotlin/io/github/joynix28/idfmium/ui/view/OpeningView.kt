// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.view

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.joynix28.idfmium.core.Book
import io.github.joynix28.idfmium.core.Drawings
import io.github.joynix28.idfmium.core.Line
import io.github.joynix28.idfmium.core.Mode
import io.github.joynix28.idfmium.ui.kit.Motion
import io.github.joynix28.idfmium.ui.kit.Txt
import io.github.joynix28.idfmium.ui.kit.Ui
import io.github.joynix28.idfmium.ui.kit.line
import io.github.joynix28.idfmium.ui.kit.vehicle

/** Le nom de l'application en deux couleurs : IDFM à l'encre, ium dans le bleu des plaques. */
private fun name(a: Color, b: Color): AnnotatedString = buildAnnotatedString { withStyle(SpanStyle(a)) { append("IDFM") }; withStyle(SpanStyle(b)) { append("ium") } }
@Composable private fun second() = if (Ui.c.dark) Ui.c.accent else Color(0xFF1C63DE)

@Composable
fun Wordmark(modifier: Modifier = Modifier, style: TextStyle = Ui.t.hero) = Txt(name(Ui.c.ink, second()), modifier, style, lines = 1)

/**
 * L'ouverture : un véhicule traverse l'écran sur sa ligne, le nom apparaît derrière lui, et la ligne change de couleur
 * à la station du milieu. Un peu plus d'une seconde, pendant que l'accueil se remplit dessous. Un doigt posé la passe.
 * @param who le véhicule qui passe : jamais le même d'une fois sur l'autre. @param onReady tout est prêt : l'écran de démarrage peut partir.
 */
@Composable
fun Opening(who: Line, onReady: () -> Unit, onEnd: () -> Unit) { var t by remember { mutableFloatStateOf(0f) }; var hurry by remember { mutableStateOf(false) }
    // L'accueil et la carte se préparent d'abord, derrière l'écran de démarrage : le véhicule ne part que quand plus rien
    // ne l'arrête. Et une image en retard le ralentit, au lieu de le faire sauter.
    LaunchedEffect(Unit) { var last = withFrameNanos { it }; val first = last; var calm = 0
        while (calm < 3 && last - first < 1_300_000_000L) { val n = withFrameNanos { it }; calm = if (n - last < 45_000_000L) calm + 1 else 0; last = n }
        onReady(); val start = last; while (t < 1f) { val n = withFrameNanos { it }; val slow = n - start > 3_200_000_000L; t = (t + minOf(n - last, 34_000_000L) / 1e6f / if (hurry || slow) 170f else TIME).coerceAtMost(1f); last = n }
        onEnd() }
    OpeningFrame(t, who, Modifier.pointerInput(Unit) { detectTapGestures(onPress = { hurry = true }) }) }
private const val TIME = 1_400f

/** Celui qui passe cette fois : métro, RER, train, TGV, tram ou bus, à la couleur d'une vraie ligne. */
fun passerby(turn: Int): Line { val kinds = listOf(Mode.METRO, Mode.RER, Mode.BUS, Mode.TRAM, Mode.TGV, Mode.TRAIN); val m = kinds[Math.floorMod(turn, kinds.size)]
    return Book.famous.filter { it.mode == m }.ifEmpty { null }?.let { it[Math.floorMod(turn / kinds.size, it.size)] } ?: Line("", "", m, if (m == Mode.TGV) 0xFF9B2743.toInt() else 0xFF1C63DE.toInt(), -1) }

/** Un instant de l'ouverture. @param t de 0, rien, à 1, l'accueil. */
@Composable
fun OpeningFrame(t: Float, who: Line, modifier: Modifier = Modifier) { val c = Ui.c; val blue = second(); val style = Ui.t.giant.copy(fontSize = 54.sp, lineHeight = 60.sp, letterSpacing = (-1.6).sp); val m = rememberTextMeasurer(); val word = remember(c, style) { m.measure(name(c.ink, blue), style) }
    fun part(from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
    val gone = part(0.86f, 1f); val d = Drawings.of(who.mode); val paint = c.line(who.color)
    Canvas(modifier.fillMaxSize().graphicsLayer { alpha = 1f - gone }.background(c.bg).clearAndSetSemantics { }) {
        val w = word.size.width.toFloat(); val x0 = (size.width - w) / 2; val high = word.size.height.toFloat(); val top = size.height / 2 - high * 0.62f - 14.dp.toPx() * Motion.out.transform(gone); val base = top + word.getLineBaseline(0) + 15.dp.toPx(); val thick = 6.dp.toPx(); val mid = x0 + word.getBoundingBox(4).left
        // Un train a deux bouts : une motrice de chaque côté. Un bus et un tram se suffisent.
        val k = 1.46.dp.toPx(); val car = d.width * k; val twin = who.mode != Mode.BUS && who.mode != Mode.TRAM; val join = car - 3 * k; val long = if (twin) car + join else car
        val nose = (size.width + long) * part(0f, 0.66f); val tail = nose - long
        clipRect(0f, 0f, tail.coerceAtLeast(0f), base - thick / 2) { for (i in 0 until 7) { val b = word.getBoundingBox(i); val on = Motion.out.transform(((tail - x0 - b.left) / (high * 2.4f)).coerceIn(0f, 1f))
            clipRect(x0 + b.left - 1f, 0f, x0 + b.right + 1f, size.height) { translate(x0, top + (1 - on) * 11.dp.toPx()) { drawText(word) } } } }
        // La voie traverse l'écran sous le véhicule, puis se resserre sous le nom.
        val tight = Motion.out.transform(part(0.52f, 0.80f)); val from = x0 * tight - thick * (1 - tight); val to = minOf(nose, x0 + w + (size.width - x0 - w + thick) * (1 - tight))
        if (to > from) drawLine(c.ink, Offset(from, base), Offset(minOf(to, mid), base), thick, StrokeCap.Round); if (to > mid) drawLine(blue, Offset(mid, base), Offset(to, base), thick, StrokeCap.Round)
        val pop = Motion.out.transform(((tail - mid) / (high * 2.4f)).coerceIn(0f, 1f)); if (pop > 0f) { drawCircle(c.bg, thick * 1.75f * pop, Offset(mid, base)); drawCircle(c.ink, thick * 1.35f * pop, Offset(mid, base)); drawCircle(c.bg, thick * 0.62f * pop, Offset(mid, base)) }
        if (tail < size.width) { val y = base - thick / 2 - 39.6f * k
            // La nuit, ses phares éclairent la voie.
            if (c.dark) { val lamp = Offset(nose - 6 * k, base - 12 * k); drawPath(Path().apply { moveTo(lamp.x, lamp.y - 2 * k); lineTo(lamp.x + 78 * k, base - 26 * k); lineTo(lamp.x + 78 * k, base); lineTo(lamp.x, lamp.y + 3 * k); close() }, Brush.horizontalGradient(listOf(Color(0x59FFF2B8), Color(0x00FFF2B8)), lamp.x, lamp.x + 78 * k)) }
            if (twin) scale(-1f, 1f, Offset(tail + car / 2, 0f)) { vehicle(d, paint, c.dark, tail, y, k) }; vehicle(d, paint, c.dark, nose - car, y, k) }
    } }
