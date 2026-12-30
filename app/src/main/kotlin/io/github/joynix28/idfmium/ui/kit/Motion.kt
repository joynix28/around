// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * Les mouvements de l'application, tous au même endroit : mêmes courbes, mêmes durées. Chacun dit quelque
 * chose (un chiffre a changé, une carte arrive, une chose est faite), et se tait en mode « moins d'animations ».
 */
object Motion {
    /** Entre vite, se pose doucement. */
    val out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val QUICK = 160; const val CALM = 320; const val SLOW = 520
}

/** Un nombre qui change : seuls les chiffres différents roulent, vers le bas quand il diminue, comme sur un panneau de quai. */
@Composable
fun Rolling(text: String, style: TextStyle, color: Color = Ui.c.ink, modifier: Modifier = Modifier) {
    if (Ui.feel.calm) { Txt(text, modifier, style, color, 1); return }
    Row(modifier.clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) {
        // Compté depuis la droite : « 10 min » devient « 9 min » sans que l'unité bouge.
        text.forEachIndexed { i, ch -> val slot = text.length - i
            androidx.compose.runtime.key(slot) { AnimatedContent(ch, transitionSpec = { roll(targetState > initialState) }, label = "chiffre") { x -> Txt(x.toString(), style = style, color = color, lines = 1) } } }
    }
}
private fun roll(up: Boolean) = ContentTransform(slideInVertically(tween(Motion.CALM, easing = Motion.out)) { if (up) it else -it } + fadeIn(tween(Motion.QUICK)), slideOutVertically(tween(Motion.CALM, easing = Motion.out)) { if (up) -it else it } + fadeOut(tween(Motion.QUICK)), sizeTransform = SizeTransform(clip = true))

/** Une phrase où seuls les nombres roulent : « Partez dans 12 min » devient « Partez dans 11 min ». */
@Composable
fun Counted(text: String, style: TextStyle, color: Color = Ui.c.ink, modifier: Modifier = Modifier) {
    val parts = remember(text) { Regex("\\d+|\\D+").findAll(text).map { it.value }.toList() }
    if (Ui.feel.calm || parts.none { it[0].isDigit() }) { Txt(text, modifier, style, color, 2); return }
    Row(modifier.clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) { parts.forEach { if (it[0].isDigit()) Rolling(it, style, color) else Txt(it, style = style, color = color, lines = 1) } }
}

/** Un élément partagé par deux écrans : il se déplace et se déforme de l'un à l'autre au lieu de disparaître. */
class Shared(val scope: androidx.compose.animation.SharedTransitionScope, val page: androidx.compose.animation.AnimatedVisibilityScope)
val LocalShared = androidx.compose.runtime.staticCompositionLocalOf<Shared?> { null }
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.shared(key: String): Modifier { val s = LocalShared.current; if (s == null || Ui.feel.calm) return this
    return with(s.scope) { this@shared.sharedBounds(rememberSharedContentState(key), s.page, enter = fadeIn(tween(Motion.QUICK)), exit = fadeOut(tween(Motion.QUICK)), boundsTransform = { _, _ -> spring(dampingRatio = 0.86f, stiffness = 420f) }) } }

/** Un élément de liste arrive : il monte de quelques points, l'un après l'autre. Une seule fois. */
fun Modifier.arrive(rank: Int = 0, key: Any? = Unit): Modifier = composed {
    if (Ui.feel.calm) return@composed this
    // Sorti de l'écran puis revenu, il est déjà arrivé : il ne recommence pas.
    var here by androidx.compose.runtime.saveable.rememberSaveable(key) { androidx.compose.runtime.mutableStateOf(false) }; val t = remember(key) { Animatable(if (here) 1f else 0f) }
    LaunchedEffect(key) { if (!here) { delay(rank.coerceAtMost(8) * 45L); t.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)); here = true } }
    graphicsLayer { alpha = t.value.coerceIn(0f, 1f); translationY = (1 - t.value) * 26.dp.toPx(); val s = 0.97f + 0.03f * t.value; scaleX = s; scaleY = s }
}

/** Un reflet qui passe une fois : quelque chose vient d'arriver ici. */
fun Modifier.gleam(key: Any?, color: Color = Color.White): Modifier = composed {
    if (Ui.feel.calm) return@composed this
    val t = remember(key) { Animatable(0f) }; LaunchedEffect(key) { t.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    drawWithContent { drawContent(); val p = t.value; if (p > 0f && p < 1f) { val w = size.width * 0.45f; val x = -w + (size.width + 2 * w) * p; drawRect(Brush.linearGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = 0.22f), color.copy(alpha = 0f)), Offset(x - w / 2, 0f), Offset(x + w / 2, size.height))) } }
}

/** Fait : la coche se dessine, un cercle de lumière s'ouvre autour. */
@Composable
fun Done(modifier: Modifier = Modifier, size: Dp = 50.dp, color: Color = Color.White) {
    val calm = Ui.feel.calm; val t = remember { Animatable(if (calm) 1f else 0f) }; LaunchedEffect(Unit) { t.animateTo(1f, tween(900, easing = Motion.out)) }
    Canvas(modifier.size(size)) { val s = this.size.minDimension; val o = Offset(s / 2, s / 2); val p = t.value
        drawCircle(color.copy(alpha = 0.28f * (1 - p)), s * (0.42f + 0.36f * p), o); drawCircle(color.copy(alpha = 0.18f), s * 0.46f * p.coerceAtMost(1f), o); drawArc(color, -90f, 360f * p, false, Offset(s * 0.06f, s * 0.06f), androidx.compose.ui.geometry.Size(s * 0.88f, s * 0.88f), style = Stroke(s * 0.055f, cap = StrokeCap.Round))
        val tick = Path().apply { moveTo(s * 0.30f, s * 0.52f); lineTo(s * 0.44f, s * 0.66f); lineTo(s * 0.71f, s * 0.36f) }; val m = PathMeasure().apply { setPath(tick, false) }; val part = Path(); m.getSegment(0f, m.length * ((p - 0.25f) / 0.6f).coerceIn(0f, 1f), part, true); drawPath(part, color, style = Stroke(s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
}

/** Une lueur qui respire derrière ce qui demande l'attention. */
@Composable
fun breath(ms: Int = 1400, low: Float = 0f, high: Float = 1f): Float { if (Ui.feel.calm) return high; val t by rememberInfiniteTransition(label = "souffle").animateFloat(low, high, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "souffle"); return t }

/** Avance sans fin de 0 à 1. */
@Composable
fun turning(ms: Int = 2400): Float { if (Ui.feel.calm) return 0f; val t by rememberInfiniteTransition(label = "boucle").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = "boucle"); return t }

/** Les pages et les panneaux : rien ne bouge en mode calme. */
fun quiet(): ContentTransform = EnterTransition.None togetherWith ExitTransition.None
