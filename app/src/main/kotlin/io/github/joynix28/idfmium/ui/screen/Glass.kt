// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.map.night

/** Ce que le verre laisse voir : la carte, ou la page. @param frame change à chaque mouvement : le verre se redessine alors. */
class Backdrop(val layer: GraphicsLayer) { var at by mutableStateOf(Offset.Zero); var frame by mutableIntStateOf(0) }
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Garde une copie de ce qui est dessiné ici, pour que le verre posé dessus puisse le courber. */
fun Modifier.backdrop(b: Backdrop?) = if (b == null) this else onGloballyPositioned { b.at = it.positionInRoot() }.drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }

/**
 * Un verre dépoli et doux. Le flou d'abord, puis un bord bombé qui dévie à peine la lumière, des couleurs un peu
 * ravivées, et un reflet en haut : on devine ce qu'il y a derrière sans jamais gêner ce qui est écrit dessus.
 */
private const val LENS = """
uniform shader image; uniform float2 size; uniform float radius; uniform float depth; uniform float vivid;
float edge(float2 p, float2 b, float r) { float2 q = abs(p) - b + r; return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }
half4 main(float2 xy) {
  float2 c = size * 0.5; float2 p = xy - c; float d = edge(p, c, radius); float t = clamp(1.0 + d / depth, 0.0, 1.0); float k = t * t * (3.0 - 2.0 * t);
  float2 n = normalize(p + 0.0001); half4 col = image.eval(xy - n * k * k * depth * 0.42);
  half g = dot(col.rgb, half3(0.2126, 0.7152, 0.0722)); col.rgb = mix(half3(g), col.rgb, half(vivid));
  float shine = smoothstep(0.80, 1.0, t) * (0.5 - 0.5 * n.y) * 0.14; return half4(clamp(col.rgb + half(shine), 0.0, 1.0), 1.0);
}"""

@RequiresApi(33) private fun lens(w: Float, h: Float, r: Float, depth: Float, blur: Float): RenderEffect { val s = RuntimeShader(LENS); s.setFloatUniform("size", w, h); s.setFloatUniform("radius", r); s.setFloatUniform("depth", depth); s.setFloatUniform("vivid", 1.35f); return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "image"), RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)) }
/** Android 12 sait flouter, sans la loupe. */
@RequiresApi(31) private fun frost(blur: Float): RenderEffect = RenderEffect.createChainEffect(RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.35f) })), RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))

/** Du verre quand le téléphone sait le faire sans effort, une couleur pleine sinon. @param over ce qu'il y a derrière, du plus loin au plus près. */
fun Modifier.glass(shape: Shape, tint: Color, radius: Dp, over: List<Backdrop>? = null, blur: Dp = 10.dp, veil: Float? = null): Modifier = composed {
    val b = over ?: listOfNotNull(LocalBackdrop.current); val on = Ui.feel.glass && b.isNotEmpty() && Build.VERSION.SDK_INT >= 31; val rule = Ui.c.rule; val dark = Ui.c.dark
    if (!on) return@composed clip(shape).drawBehind { drawRect(tint.copy(alpha = 0.97f)); drawOutline(shape.createOutline(size, layoutDirection, this), rule, style = Stroke(1.2.dp.toPx())) }
    val own = rememberGraphicsLayer(); var at by remember { mutableStateOf(Offset.Zero) }; val chart = Nav.chart
    onGloballyPositioned { at = it.positionInRoot() }.clip(shape).drawBehind {
        chart.frame; b.forEach { it.frame } // tant que ce qui est derrière bouge, le verre se redessine avec
        if (size.minDimension <= 1f) return@drawBehind
        own.record(size = size.toIntSize()) { drawRect(tint); b.forEach { x -> translate(x.at.x - at.x, x.at.y - at.y) { drawLayer(x.layer) } } }
        if (Build.VERSION.SDK_INT >= 33) own.renderEffect = lens(size.width, size.height, radius.toPx().coerceAtMost(size.minDimension / 2), 20.dp.toPx(), blur.toPx()).asComposeRenderEffect() else if (Build.VERSION.SDK_INT >= 31) own.renderEffect = frost(blur.toPx()).asComposeRenderEffect()
        drawLayer(own); drawRect(tint.copy(alpha = veil ?: if (dark) 0.56f else 0.60f)); drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.07f else 0.30f), 0.5f to Color.White.copy(alpha = 0f)))
        val o: Outline = shape.createOutline(size, layoutDirection, this); drawOutline(o, Color.Black.copy(alpha = if (dark) 0.35f else 0.07f), style = Stroke(1.4.dp.toPx())); drawOutline(o, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.24f else 0.90f), Color.White.copy(alpha = if (dark) 0.05f else 0.30f))), style = Stroke(1.2.dp.toPx()))
    }
}

@Composable
fun GlassButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, turn: Float = 0f, tint: Color = Ui.c.ink, onClick: () -> Unit) = Glassy(modifier.size(50.dp).semantics { contentDescription = label }, label, onClick) { Icon(icon, null, Modifier.size(22.dp).rotate(turn), tint) }
@Composable
private fun Glassy(modifier: Modifier, label: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) { val p by io.github.joynix28.idfmium.Graph.store.prefs.collectAsState()
    // Sur une photo, un verre clair virerait au gris : il se voile davantage.
    val murky = !Ui.c.dark && p.map.night(false, Nav.chart.land); Box(modifier.shadow(7.dp, CircleShape, clip = false, ambientColor = Color(0x30000000), spotColor = Color(0x44000000)).glass(CircleShape, Ui.c.card, 25.dp, veil = if (murky) 0.88f else null).tap(label, onClick = onClick), Alignment.Center, content = content) }
