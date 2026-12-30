// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    /** Le signe du direct, comme dans l'application. */
    fun live(c: Context, color: Int, size: Int = 11): Bitmap = keep("d$color$size") { draw(c, size.toFloat(), size.toFloat()) { waves(color.color()) } }
    /** Une voie, dans son cadre de quai. */
    fun platform(c: Context, name: String, color: Int, h: Int = 24): Bitmap = keep("q$name$color$h") { val d = density(c).density; val r = measure(c).measure(name, type.strong.copy(fontSize = (h * if (name.length > 2) 0.46f else 0.58f).sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, color = color.color()), maxLines = 1)
        draw(c, maxOf(h.toFloat(), r.size.width / d + h * 0.5f), h.toFloat()) { val p = 1.5.dp.toPx(); drawRoundRect(color.color(), Offset(p / 2, p / 2), Size(size.width - p, size.height - p), CornerRadius(size.height * 0.26f), style = Stroke(p)); drawText(r, topLeft = Offset((size.width - r.size.width) / 2, (size.height - r.size.height) / 2)) } }
    fun vehicle(c: Context, l: Line, h: Int, dark: Boolean = false): Bitmap = keep("v${l.mode}${l.color}$h$dark") { val d = Drawings.of(l.mode); draw(c, h * d.width / d.height, h.toFloat()) { vehicle(d, l.color, dark, 0f, 0f, size.height / d.height) } }
    /** Le véhicule posé sur la voie de sa ligne. */
    fun track(c: Context, l: Line, w: Int, h: Int, skin: Skin): Bitmap { val d = Drawings.of(l.mode); val color = skin.line(l.color); val dark = skin.dark; return draw(c, w.toFloat(), h.toFloat()) { val band = 7.dp.toPx(); val y = size.height - band; val k = minOf((size.height - band) / 40f, size.width * 0.72f / d.width); drawRoundRect(color.color(), Offset(0f, y), Size(size.width, band), CornerRadius(band / 2)); vehicle(d, color, dark, size.width - d.width * k - 10.dp.toPx(), y - 39.6f * k, k); for (i in 0..2) drawCircle(androidx.compose.ui.graphics.Color.White, band * 0.27f, Offset(band / 2 + 3.dp.toPx() + i * 22.dp.toPx(), y + band / 2)) } }
    fun strip(c: Context, j: Journey, w: Int, skin: Skin, art: Int = 26): Bitmap { val m = measure(c); return draw(c, w.toFloat(), stripHeight(art.dp, type).value) { strip(j, skin, type, m, art.dp) } }
    fun glyph(c: Context, v: androidx.compose.ui.graphics.vector.ImageVector, size: Int, color: Int): Bitmap = keep("g${v.name}${v.hashCode()}$size$color") { draw(c, size.toFloat(), size.toFloat()) { glyph(v, 0f, 0f, this.size.width, color.color()) } }
    /** Les plaques de plusieurs lignes, avec une marque sur celles qui ont un problème. L'image a la hauteur de ses rangées, pas plus. @param h au plus. */
    fun grid(c: Context, all: List<Pair<Line, Alert?>>, w: Int, h: Int, plate: Int, skin: Skin): Bitmap { val m = measure(c); val d = density(c).density; val ph = plate * d; val gap = 9 * d; val top = 5 * d; val rows = ArrayList<MutableList<Pair<Line, Alert?>>>(); var x = Float.MAX_VALUE
        for (p in all) { val need = maxOf(ph, if (p.first.round) ph else m.measure(p.first.name, type.badge).size.width * 1.25f + ph * 0.5f); if (x + need > w * d) { if (top + (rows.size + 1) * (ph + gap) - gap > h * d + 1) break; rows += ArrayList<Pair<Line, Alert?>>(); x = 0f }; rows.last() += p; x += need + gap }
        return draw(c, w.toFloat(), (top + rows.size * (ph + gap) - gap).coerceAtLeast(ph) / d + 1) { rows.forEachIndexed { i, l -> var at = 0f; for ((line, a) in l) { val y = top + i * (ph + gap); val real = plate(line, at, y, ph, type, m); if (a != null && a.level <= Level.WORKS) mark(a, skin, ph * 0.24f, Offset(at + real - ph * 0.084f, y + ph * 0.084f)); at += real + gap } } } }
    /** Un problème, en rond : un point d'exclamation, ou une croix quand plus rien ne roule. */
    private fun DrawScope.mark(a: Alert, skin: Skin, r: Float, o: Offset) { val white = androidx.compose.ui.graphics.Color.White; val stopped = a.level == Level.BLOCKED; drawCircle(skin.card, r * 1.28f, o); drawCircle(if (stopped) skin.bad else skin.late, r, o)
        if (stopped) glyph(Ic.Close, o.x - r * 0.6f, o.y - r * 0.6f, r * 1.2f, white) else { drawRoundRect(white, Offset(o.x - r * 0.14f, o.y - r * 0.6f), Size(r * 0.28f, r * 0.72f), CornerRadius(r * 0.14f)); drawCircle(white, r * 0.17f, Offset(o.x, o.y + r * 0.48f)) } }
}
