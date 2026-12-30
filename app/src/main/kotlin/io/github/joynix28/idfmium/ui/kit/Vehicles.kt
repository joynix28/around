// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.core.Drawing
import io.github.joynix28.idfmium.core.Drawings
import io.github.joynix28.idfmium.core.Line
import io.github.joynix28.idfmium.core.Mode

private val paths = HashMap<String, Path>()
private fun path(d: String): Path = synchronized(paths) { paths.getOrPut(d) { PathParser().parsePathString(d).toPath() } }

/** Dessine un véhicule. @param k taille d'une unité du dessin, en pixels. */
fun DrawScope.vehicle(d: Drawing, line: Int, dark: Boolean, x: Float, y: Float, k: Float, alpha: Float = 1f) = translate(x, y) {
    scale(k, k, androidx.compose.ui.geometry.Offset.Zero) {
        for (s in d.shapes) drawPath(path(s.d), Color(Drawings.color(s.role, line, dark)), alpha, if (s.stroke > 0) Stroke(s.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round) else Fill)
    }
}

private val glyphs = HashMap<ImageVector, List<Path>>()
/** Une icône, dessinée au milieu d'un dessin. */
fun DrawScope.glyph(v: ImageVector, x: Float, y: Float, size: Float, color: Color) {
    val l = synchronized(glyphs) { glyphs.getOrPut(v) { v.root.filterIsInstance<VectorPath>().map { it.pathData.toPath() } } }
    translate(x, y) { scale(size / v.viewportWidth, size / v.viewportHeight, androidx.compose.ui.geometry.Offset.Zero) { for (p in l) drawPath(p, color) } }
}

@Composable
fun VehicleArt(mode: Mode, color: Int, modifier: Modifier = Modifier, height: Dp = 30.dp) {
    val d = Drawings.of(mode); val dark = Ui.c.dark
    Canvas(modifier.width(height * (d.width / d.height)).height(height).clipToBounds()) { vehicle(d, color, dark, 0f, 0f, size.height / d.height) }
}

@Composable fun VehicleArt(l: Line, modifier: Modifier = Modifier, height: Dp = 30.dp) = VehicleArt(l.mode, Ui.c.line(l.color), modifier, height)
