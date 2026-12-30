// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import kotlin.math.pow

/** Couleurs en ARGB, sans dépendance à l'affichage : servent à l'écran, aux widgets et à la carte. */
object Tint {
    const val WHITE = -1
    const val INK = 0xFF0C1A2B.toInt()

    fun hex(s: String?): Int? = s?.trim()?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or (0xFF shl 24) }
    fun css(c: Int) = "#%06X".format(c and 0xFFFFFF)

    private fun lin(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    fun light(c: Int) = 0.2126 * lin(c shr 16 and 255) + 0.7152 * lin(c shr 8 and 255) + 0.0722 * lin(c and 255)
    fun contrast(a: Int, b: Int): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

    /** Noir ou blanc : le plus lisible sur ce fond. */
    fun inkOn(c: Int) = if (contrast(WHITE, c) >= 3.6 || contrast(WHITE, c) >= contrast(INK, c)) WHITE else INK

    fun mix(a: Int, b: Int, t: Double): Int {
        fun ch(s: Int): Int { val x = a shr s and 255; val y = b shr s and 255; return (x + (y - x) * t).toInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** La couleur de la ligne, assombrie ou éclaircie juste ce qu'il faut pour écrire avec sur ce fond. */
    fun readable(c: Int, on: Int, want: Double = 4.5): Int {
        val goal = if (light(on) > 0.4) INK else WHITE; var t = 0.0
        while (t < 1.0) { val m = mix(c, goal, t); if (contrast(m, on) >= want) return m; t += 0.06 }
        return goal
    }

    /** La couleur officielle, sauf si elle se confond avec ce fond : le bleu nuit d'un Noctilien s'éclaircit sur un écran sombre. */
    fun on(c: Int, ground: Int): Int { val pale = light(ground) > 0.4; return if (contrast(c, ground) >= if (pale) 1.18 else 1.5) c else readable(c, ground, if (pale) 1.5 else 2.1) }

    fun fallback(m: Mode) = when (m) { Mode.METRO -> 0xFF0055C8.toInt(); Mode.RER -> 0xFFD0202E.toInt(); Mode.TRAIN -> 0xFF3A5A9A.toInt(); Mode.TGV -> 0xFF8C1D40.toInt(); Mode.TRAM -> 0xFF00814F.toInt(); Mode.BUS -> 0xFF0A7D8C.toInt(); Mode.NIGHT -> 0xFF27348B.toInt(); Mode.COACH -> 0xFF6A4C93.toInt(); else -> 0xFF55657A.toInt() }
}
