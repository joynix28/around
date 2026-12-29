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

/** Ce que le verre laisse voir : la carte. */
class Backdrop(val layer: GraphicsLayer) { var at by mutableStateOf(Offset.Zero) }
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Garde une copie de ce qui est dessiné ici, pour que le verre posé dessus puisse le courber. */
fun Modifier.backdrop(b: Backdrop?) = if (b == null) this else onGloballyPositioned { b.at = it.positionInRoot() }.drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }

/** Une loupe douce : le bord dévie la lumière, le centre reste net. */
private const val LENS = """
uniform shader image; uniform float2 size; uniform float radius; uniform float depth;
float edge(float2 p, float2 b, float r) { float2 q = abs(p) - b + r; return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }
half4 main(float2 xy) {
  float2 c = size * 0.5; float2 p = xy - c; float d = edge(p, c, radius); float t = clamp(1.0 + d / depth, 0.0, 1.0); float k = t * t * t;
  float2 n = normalize(p + 0.0001); half4 col = image.eval(xy - n * k * depth * 0.55);
  float shine = smoothstep(0.86, 1.0, t) * (0.5 - 0.5 * n.y) * 0.22; return half4(col.rgb + shine, 1.0);
}"""

@RequiresApi(33) private fun lens(w: Float, h: Float, r: Float, depth: Float, blur: Float): RenderEffect { val s = RuntimeShader(LENS); s.setFloatUniform("size", w, h); s.setFloatUniform("radius", r); s.setFloatUniform("depth", depth); return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "image"), RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)) }

/** Du verre quand le téléphone sait le faire sans effort, une couleur pleine sinon. */
fun Modifier.glass(shape: Shape, tint: Color, radius: Dp): Modifier = composed {
    val b = LocalBackdrop.current; val on = Ui.feel.glass && b != null && Build.VERSION.SDK_INT >= 33
    if (!on) return@composed clip(shape).drawBehind { drawRect(tint.copy(alpha = 0.97f)) }
    val own = rememberGraphicsLayer(); var at by remember { mutableStateOf(Offset.Zero) }; val chart = Nav.chart; val dark = Ui.c.dark
    onGloballyPositioned { at = it.positionInRoot() }.clip(shape).drawBehind {
        chart.frame // tant que la carte bouge, le verre se redessine avec elle
        if (size.minDimension <= 1f) return@drawBehind
        own.record(size = size.toIntSize()) { translate(b!!.at.x - at.x, b.at.y - at.y) { drawLayer(b.layer) } }
        if (Build.VERSION.SDK_INT >= 33) own.renderEffect = lens(size.width, size.height, radius.toPx().coerceAtMost(size.minDimension / 2), 16.dp.toPx(), 5.dp.toPx()).asComposeRenderEffect()
        drawLayer(own); drawRect(tint.copy(alpha = if (dark) 0.62f else 0.68f))
        val o: Outline = shape.createOutline(size, layoutDirection, this); drawOutline(o, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.26f else 0.95f), Color.White.copy(alpha = if (dark) 0.05f else 0.25f))), style = Stroke(1.dp.toPx()))
    }
}

@Composable
fun GlassButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, turn: Float = 0f, tint: Color = Ui.c.ink, onClick: () -> Unit) = Glassy(modifier.size(50.dp).semantics { contentDescription = label }, label, onClick) { Icon(icon, null, Modifier.size(22.dp).rotate(turn), tint) }
@Composable
private fun Glassy(modifier: Modifier, label: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) = Box(modifier.shadow(7.dp, CircleShape, clip = false, ambientColor = Color(0x30000000), spotColor = Color(0x44000000)).glass(CircleShape, Ui.c.card, 25.dp).tap(label, onClick = onClick), Alignment.Center, content = content)
