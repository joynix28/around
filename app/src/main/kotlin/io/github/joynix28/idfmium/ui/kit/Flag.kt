// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Les drapeaux, dessinés : un pays se reconnaît avant de se lire. Une lettre dit la forme, puis viennent ses couleurs. */
private val FLAGS = mapOf(
    "FR" to "V 0055A4 FFFFFF EF4135", "BE" to "V 1A1A1A FAE042 ED2939", "IT" to "V 009246 FFFFFF CE2B37", "IE" to "V 169B62 FFFFFF FF883E", "RO" to "V 002B7F FCD116 CE1126", "AD" to "V 10069F FEDD00 D50032",
    "DE" to "H 1A1A1A DD0000 FFCE00", "NL" to "H AE1C28 FFFFFF 21468B", "LU" to "H ED2939 FFFFFF 00A1DE", "AT" to "H ED2939 FFFFFF ED2939", "HU" to "H CE2939 FFFFFF 477050", "BG" to "H FFFFFF 00966E D62612", "EE" to "H 0072CE 1A1A1A FFFFFF", "LT" to "H FDB913 006A44 C1272D", "RS" to "H C6363C 0C4076 FFFFFF", "SK" to "H FFFFFF 0B4EA2 EE1C25", "SI" to "H FFFFFF 005DA4 ED1C24", "HR" to "H FF0000 FFFFFF 171796", "PL" to "H FFFFFF DC143C", "MC" to "H CE1126 FFFFFF", "UA" to "H 005BBB FFD500", "LI" to "H 002B7F CE1126", "SM" to "H FFFFFF 5EB6E4", "RU" to "H FFFFFF 0039A6 D52B1E",
    "ES" to "B AA151B F1BF00 AA151B", "LV" to "L 9E3039 FFFFFF 9E3039", "CA" to "W FF0000 FFFFFF FF0000", "PT" to "P 046A38 DA291C FFE900", "CH" to "C DA291C FFFFFF", "DK" to "N C8102E FFFFFF FFFFFF", "SE" to "N 006AA7 FECC02 FECC02", "NO" to "N BA0C2F FFFFFF 00205B", "FI" to "N FFFFFF 003580 003580", "IS" to "N 02529C FFFFFF DC1E35",
    "GB" to "U 012169 FFFFFF C8102E", "CZ" to "T FFFFFF D7141A 11457E", "GR" to "G 0D5EAF FFFFFF", "US" to "S B22234 FFFFFF 3C3B6E", "JP" to "D FFFFFF BC002D", "BR" to "R 009C3B FFDF00 002776", "AU" to "O 012169 FFFFFF C8102E", "NZ" to "O 012169 FFFFFF C8102E",
)

private fun DrawScope.cross(c: Color, x: Float, y: Float, w: Float) { drawRect(c, Offset(0f, y - w / 2), Size(size.width, w)); drawRect(c, Offset(x - w / 2, 0f), Size(w, size.height)) }
private fun DrawScope.jack(white: Color, red: Color, w: Float, h: Float) { val s = h / 5f; for ((c, k) in listOf(white to s, red to s * 0.4f)) { drawLine(c, Offset(0f, 0f), Offset(w, h), k); drawLine(c, Offset(w, 0f), Offset(0f, h), k) }; for ((c, k) in listOf(white to s * 1.6f, red to s)) { drawRect(c, Offset(0f, h / 2 - k / 2), Size(w, k)); drawRect(c, Offset(w / 2 - k / 2, 0f), Size(k, h)) } }

@Composable
fun Flag(land: String, modifier: Modifier = Modifier, height: Dp = 14.dp) { val spec = FLAGS[land] ?: return; val rim = Ui.c.rule
    Canvas(modifier.size(height * 1.42f, height).clip(RoundedCornerShape(height * 0.2f))) { val p = spec.split(' '); val c = p.drop(1).map { Color(0xFF000000 or it.toLong(16)) }; val w = size.width; val h = size.height
        fun bars(l: List<Pair<Color, Float>>, flat: Boolean) { val all = l.sumOf { it.second.toDouble() }.toFloat(); var at = 0f; for ((k, n) in l) { if (flat) drawRect(k, Offset(0f, at / all * h), Size(w, n / all * h + 0.6f)) else drawRect(k, Offset(at / all * w, 0f), Size(n / all * w + 0.6f, h)); at += n } }
        when (p[0]) {
            "V" -> bars(c.map { it to 1f }, false); "H" -> bars(c.map { it to 1f }, true); "B" -> bars(listOf(c[0] to 1f, c[1] to 2f, c[2] to 1f), true); "L" -> bars(listOf(c[0] to 2f, c[1] to 1f, c[2] to 2f), true)
            "W" -> { bars(listOf(c[0] to 1f, c[1] to 2f, c[2] to 1f), false); val m = Path().apply { val x = w / 2; val y = h / 2; val s = h * 0.33f; moveTo(x, y - s); lineTo(x + s * 0.3f, y - s * 0.35f); lineTo(x + s * 0.95f, y - s * 0.3f); lineTo(x + s * 0.5f, y + s * 0.45f); lineTo(x + s * 0.12f, y + s * 0.4f); lineTo(x + s * 0.12f, y + s); lineTo(x - s * 0.12f, y + s); lineTo(x - s * 0.12f, y + s * 0.4f); lineTo(x - s * 0.5f, y + s * 0.45f); lineTo(x - s * 0.95f, y - s * 0.3f); lineTo(x - s * 0.3f, y - s * 0.35f); close() }; drawPath(m, c[0]) }
            "P" -> { bars(listOf(c[0] to 2f, c[1] to 3f), false); drawCircle(c[2], h * 0.21f, Offset(w * 0.4f, h / 2)); drawCircle(c[1], h * 0.1f, Offset(w * 0.4f, h / 2)) }
            "C" -> { drawRect(c[0]); val k = h * 0.2f; val l = h * 0.62f; drawRect(c[1], Offset(w / 2 - k / 2, h / 2 - l / 2), Size(k, l)); drawRect(c[1], Offset(w / 2 - l / 2, h / 2 - k / 2), Size(l, k)) }
            "N" -> { drawRect(c[0]); cross(c[1], w * 0.36f, h / 2, h * 0.24f); if (c[2] != c[1]) cross(c[2], w * 0.36f, h / 2, h * 0.12f) }
            "U" -> { drawRect(c[0]); jack(c[1], c[2], w, h) }
            "T" -> { bars(listOf(c[0] to 1f, c[1] to 1f), true); drawPath(Path().apply { moveTo(0f, 0f); lineTo(w / 2, h / 2); lineTo(0f, h); close() }, c[2]) }
            "G" -> { for (i in 0 until 9) drawRect(c[i % 2], Offset(0f, i * h / 9), Size(w, h / 9 + 0.6f)); val s = h * 5 / 9; drawRect(c[0], Offset.Zero, Size(s, s)); drawRect(c[1], Offset(0f, s * 0.4f), Size(s, s * 0.2f)); drawRect(c[1], Offset(s * 0.4f, 0f), Size(s * 0.2f, s)) }
            "S" -> { for (i in 0 until 7) drawRect(c[i % 2], Offset(0f, i * h / 7), Size(w, h / 7 + 0.6f)); drawRect(c[2], Offset.Zero, Size(w * 0.44f, h * 4 / 7)); for (a in 0..2) for (b in 0..1) drawCircle(c[1], h * 0.04f, Offset(w * (0.09f + a * 0.13f), h * (0.17f + b * 0.23f))) }
            "D" -> { drawRect(c[0]); drawCircle(c[1], h * 0.3f, Offset(w / 2, h / 2)) }
            "R" -> { drawRect(c[0]); drawPath(Path().apply { moveTo(w / 2, h * 0.1f); lineTo(w * 0.92f, h / 2); lineTo(w / 2, h * 0.9f); lineTo(w * 0.08f, h / 2); close() }, c[1]); drawCircle(c[2], h * 0.22f, Offset(w / 2, h / 2)) }
            "O" -> { drawRect(c[0]); jack(c[1], c[2], w / 2, h / 2); for ((x, y) in listOf(0.75f to 0.2f, 0.88f to 0.42f, 0.63f to 0.46f, 0.75f to 0.8f)) drawCircle(c[1], h * 0.055f, Offset(w * x, h * y)) }
        }
        drawRoundRect(rim, cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.2f), style = Stroke(1f)) } }

fun hasFlag(land: String) = land in FLAGS
