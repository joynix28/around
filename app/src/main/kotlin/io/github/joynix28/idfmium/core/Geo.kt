// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Serializable
data class Pt(val lat: Double, val lon: Double) {
    val valid get() = lat != 0.0 || lon != 0.0
}

/** Un morceau de carte, d'un coin à l'autre, dans n'importe quel ordre. */
class Area(a: Pt, b: Pt) {
    val low = Pt(minOf(a.lat, b.lat), minOf(a.lon, b.lon)); val high = Pt(maxOf(a.lat, b.lat), maxOf(a.lon, b.lon)); val mid = Pt((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)
    operator fun contains(p: Pt) = p.lat in low.lat..high.lat && p.lon in low.lon..high.lon
}

object Geo {
    private const val R = 6_371_008.8

    /** À vol d'oiseau, en mètres. Projection locale : juste à mieux d'un pour mille à l'échelle de la France. */
    fun meters(a: Pt, b: Pt): Double {
        val x = Math.toRadians(b.lon - a.lon) * cos(Math.toRadians((a.lat + b.lat) / 2))
        return hypot(x, Math.toRadians(b.lat - a.lat)) * R
    }

    /** Cap de [a] vers [b], en degrés depuis le nord. */
    fun bearing(a: Pt, b: Pt): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat); val dl = Math.toRadians(b.lon - a.lon)
        return (Math.toDegrees(atan2(sin(dl) * cos(p2), cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl))) + 360) % 360
    }

    fun move(p: Pt, bearing: Double, meters: Double): Pt {
        val d = meters / R; val t = Math.toRadians(bearing); val la = Math.toRadians(p.lat)
        val la2 = asin(sin(la) * cos(d) + cos(la) * sin(d) * cos(t))
        return Pt(Math.toDegrees(la2), p.lon + Math.toDegrees(atan2(sin(t) * sin(d) * cos(la), cos(d) - sin(la) * sin(la2))))
    }

    /** Plus petit écart entre deux caps, de 0 à 180. */
    fun turn(a: Double, b: Double): Double = abs((b - a + 540) % 360 - 180)

    fun inIdf(p: Pt) = p.lat in 48.05..49.32 && p.lon in 1.35..3.65
    fun inFrance(p: Pt) = p.lat in 41.2..51.3 && p.lon in -5.6..9.8

    /** Polyligne de Google. */
    /** La même ligne, sans les points qui s'écartent de moins de [meters] mètres du trait droit. */
    fun simplify(l: List<Pt>, meters: Double): List<Pt> { if (l.size < 3) return l; val a = l.first(); val b = l.last(); val k = cos(Math.toRadians(a.lat)) * 111_320; val x = (b.lon - a.lon) * k; val y = (b.lat - a.lat) * 110_540; val n = hypot(x, y)
        fun off(p: Pt): Double { val u = (p.lon - a.lon) * k; val v = (p.lat - a.lat) * 110_540; if (n < 0.01) return hypot(u, v); val t = ((u * x + v * y) / (n * n)).coerceIn(0.0, 1.0); return hypot(u - t * x, v - t * y) }
        val i = (1 until l.lastIndex).maxBy { off(l[it]) }; return if (off(l[i]) < meters) listOf(a, b) else simplify(l.subList(0, i + 1), meters).dropLast(1) + simplify(l.subList(i, l.size), meters) }

    fun decode(s: String, precision: Int = 5): List<Pt> {
        val out = ArrayList<Pt>(s.length / 4); val f = Math.pow(10.0, precision.toDouble())
        var i = 0; var la = 0L; var lo = 0L
        fun next(): Long { var r = 0L; var shift = 0; while (i < s.length) { val b = s[i++].code - 63; r = r or ((b and 0x1F).toLong() shl shift); shift += 5; if (b < 0x20) break }; return if (r and 1L != 0L) (r shr 1).inv() else r shr 1 }
        while (i < s.length) { la += next(); lo += next(); out += Pt(la / f, lo / f) }
        return out
    }

    /** « 350 m », « 1,2 km ». Arrondi à ce que l'on peut vraiment mesurer. */
    fun words(meters: Int): String = when {
        meters < 100 -> "${(meters + 5) / 10 * 10} m"
        meters < 1000 -> "${(meters + 25) / 50 * 50} m"
        else -> String.format(Lang.locale, if (meters < 10_000) "%.1f km" else "%.0f km", meters / 1000.0)
    }
}

/** Une ligne brisée que l'on peut parcourir au mètre près. */
class Track(val pts: List<Pt>) {
    private val cum = DoubleArray(pts.size).also { c -> for (i in 1 until pts.size) c[i] = c[i - 1] + Geo.meters(pts[i - 1], pts[i]) }
    val length: Double get() = if (cum.isEmpty()) 0.0 else cum.last()

    /** Le point du tracé le plus proche. @param along mètres depuis le début. @param off mètres d'écart. */
    class Snap(val pt: Pt, val along: Double, val off: Double)

    fun snap(p: Pt, from: Double = 0.0, to: Double = Double.MAX_VALUE): Snap? {
        if (pts.isEmpty()) return null
        if (pts.size == 1) return Snap(pts[0], 0.0, Geo.meters(p, pts[0]))
        val k = cos(Math.toRadians(p.lat)); var best: Snap? = null
        for (i in 1 until pts.size) {
            if (cum[i] < from || cum[i - 1] > to) continue
            val a = pts[i - 1]; val b = pts[i]; val dx = (b.lon - a.lon) * k; val dy = b.lat - a.lat; val n = dx * dx + dy * dy; val span = cum[i] - cum[i - 1]
            var t = if (n == 0.0) 0.0 else (((p.lon - a.lon) * k * dx + (p.lat - a.lat) * dy) / n).coerceIn(0.0, 1.0)
            if (span > 0) t = t.coerceIn(((from - cum[i - 1]) / span).coerceIn(0.0, 1.0), ((to - cum[i - 1]) / span).coerceIn(0.0, 1.0))
            val q = Pt(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t); val d = Geo.meters(p, q)
            if (best == null || d < best.off) best = Snap(q, cum[i - 1] + span * t, d)
        }
        return best
    }

    private fun seg(m: Double): Int { var i = cum.binarySearch(m); if (i < 0) i = -i - 1; return i.coerceIn(1, pts.lastIndex) }

    fun at(m: Double): Pt {
        if (pts.size < 2) return pts.firstOrNull() ?: Pt(0.0, 0.0)
        val i = seg(m.coerceIn(0.0, length)); val span = cum[i] - cum[i - 1]; val t = if (span == 0.0) 0.0 else ((m - cum[i - 1]) / span).coerceIn(0.0, 1.0)
        return Pt(pts[i - 1].lat + (pts[i].lat - pts[i - 1].lat) * t, pts[i - 1].lon + (pts[i].lon - pts[i - 1].lon) * t)
    }

    /** Vers où l'on va à cet endroit du tracé. */
    fun heading(m: Double, ahead: Double = 12.0): Double = Geo.bearing(at((m - 2).coerceAtLeast(0.0)), at((m + ahead).coerceAtMost(length)))

    fun slice(a: Double, b: Double): List<Pt> {
        if (pts.size < 2) return pts
        val lo = minOf(a, b).coerceIn(0.0, length); val hi = maxOf(a, b).coerceIn(0.0, length)
        val out = ArrayList<Pt>(); out += at(lo); for (i in pts.indices) if (cum[i] > lo && cum[i] < hi) out += pts[i]; out += at(hi)
        return if (a <= b) out else out.asReversed()
    }

    /** Le dessin d'un virage, à [at] mètres du début : ce qui l'entoure, sans les zigzags du relevé, les angles arrondis. */
    fun bend(at: Double, before: Double = 18.0, after: Double = 20.0): List<Pt> { var l = Geo.simplify(slice((at - before).coerceAtLeast(0.0), (at + after).coerceAtMost(length)), 4.5)
        fun mix(a: Pt, b: Pt, k: Double) = Pt(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k)
        repeat(2) { val o = l; if (o.size > 2) l = buildList { add(o.first()); for (i in 0 until o.lastIndex) { if (i > 0) add(mix(o[i], o[i + 1], 0.25)); if (i < o.lastIndex - 1) add(mix(o[i], o[i + 1], 0.75)) }; add(o.last()) } }
        return l }
}
