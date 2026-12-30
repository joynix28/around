// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.R
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.ui.kit.*

/** Les dessins de l'application, pour ce qu'Android affiche à sa place : widgets, notifications, carte. */
object Ink {
    val fonts = Fonts(FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_medium, FontWeight.Medium), Font(R.font.archivo_bold, FontWeight.Bold), Font(R.font.archivo_black, FontWeight.ExtraBold)), FontFamily(Font(R.font.archivo_narrow, FontWeight.Bold)))
    val type by lazy { Type(fonts) }
    @Volatile private var measurer: TextMeasurer? = null
    private fun density(c: Context) = Density(c.resources.displayMetrics.density.coerceAtMost(3f), 1f)
    fun measure(c: Context): TextMeasurer = measurer ?: TextMeasurer(createFontFamilyResolver(c.applicationContext), density(c), LayoutDirection.Ltr, 64).also { measurer = it }

    fun draw(c: Context, w: Float, h: Float, f: DrawScope.() -> Unit): Bitmap { val d = density(c); val b = Bitmap.createBitmap((w * d.density).toInt().coerceIn(1, 2400), (h * d.density).toInt().coerceIn(1, 1600), Bitmap.Config.ARGB_8888); b.density = (d.density * 160).toInt()
        CanvasDrawScope().draw(d, LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(b.width.toFloat(), b.height.toFloat()), f); return b }

    private val kept = object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap>?) = size > 160 }
    private inline fun keep(k: String, f: () -> Bitmap): Bitmap = synchronized(kept) { kept[k] } ?: f().also { synchronized(kept) { kept[k] = it } }

    fun badge(c: Context, l: Line, h: Int): Bitmap = keep("b${l.id}${l.name}$h") { val m = measure(c); val d = density(c).density; var w = 0f; draw(c, 1f, 1f) { w = plate(l, 0f, 0f, h * d, type, m) }; draw(c, w / d + 0.5f, h.toFloat()) { plate(l, 0f, 0f, h.dp.toPx(), type, m) } }
    fun vehicle(c: Context, l: Line, h: Int, dark: Boolean = false): Bitmap = keep("v${l.mode}${l.color}$h$dark") { val d = Drawings.of(l.mode); draw(c, h * d.width / d.height, h.toFloat()) { vehicle(d, l.color, dark, 0f, 0f, size.height / d.height) } }
    /** Le véhicule posé sur la voie de sa ligne. */
    fun track(c: Context, l: Line, w: Int, h: Int, skin: Skin): Bitmap { val d = Drawings.of(l.mode); val color = skin.line(l.color); val dark = skin.dark; return draw(c, w.toFloat(), h.toFloat()) { val band = 7.dp.toPx(); val y = size.height - band; val k = minOf((size.height - band) / 40f, size.width * 0.72f / d.width); drawRoundRect(color.color(), androidx.compose.ui.geometry.Offset(0f, y), Size(size.width, band), androidx.compose.ui.geometry.CornerRadius(band / 2)); vehicle(d, color, dark, size.width - d.width * k - 10.dp.toPx(), y - 39.6f * k, k); for (i in 0..2) drawCircle(androidx.compose.ui.graphics.Color.White, band * 0.27f, androidx.compose.ui.geometry.Offset(band / 2 + 3.dp.toPx() + i * 22.dp.toPx(), y + band / 2)) } }
    fun strip(c: Context, j: Journey, w: Int, skin: Skin, art: Int = 26): Bitmap { val m = measure(c); return draw(c, w.toFloat(), stripHeight(art.dp, type).value) { strip(j, skin, type, m, art.dp) } }
    fun glyph(c: Context, v: androidx.compose.ui.graphics.vector.ImageVector, size: Int, color: Int): Bitmap = keep("g${v.name}${v.hashCode()}$size$color") { draw(c, size.toFloat(), size.toFloat()) { glyph(v, 0f, 0f, this.size.width, color.color()) } }
    /** Les plaques de plusieurs lignes, avec une marque sur celles qui ont un problème. */
    fun grid(c: Context, all: List<Pair<Line, Alert?>>, w: Int, h: Int, plate: Int, skin: Skin): Bitmap { val m = measure(c); return draw(c, w.toFloat(), h.toFloat()) { var x = 0f; var y = 5.dp.toPx(); val gap = 9.dp.toPx(); val ph = plate.dp.toPx()
        for ((l, a) in all) { val need = m.measure(l.name, type.badge).size.width * 1.25f + ph * 0.5f; val pw = maxOf(ph, if (l.round) ph else need); if (x + pw > size.width) { x = 0f; y += ph + gap }; if (y + ph > size.height + 1) break; val real = plate(l, x, y, ph, type, m)
            if (a != null && a.level <= Level.WORKS) { val r = ph * 0.24f; val o = androidx.compose.ui.geometry.Offset(x + real - r * 0.35f, y + r * 0.35f); drawCircle(skin.card, r * 1.28f, o); drawCircle(if (a.level == Level.BLOCKED) skin.bad else skin.late, r, o); val white = androidx.compose.ui.graphics.Color.White; if (a.level == Level.BLOCKED) { val s = r * 1.2f; glyph(Ic.Close, o.x - s / 2, o.y - s / 2, s, white) } else { drawRoundRect(white, androidx.compose.ui.geometry.Offset(o.x - r * 0.14f, o.y - r * 0.6f), Size(r * 0.28f, r * 0.72f), androidx.compose.ui.geometry.CornerRadius(r * 0.14f)); drawCircle(white, r * 0.17f, androidx.compose.ui.geometry.Offset(o.x, o.y + r * 0.48f)) } }
            x += real + gap } } }
}
