// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.util.PriorityQueue

/**
 * Le vrai tracé des voies. Les services d'itinéraire relient les gares par des lignes droites ; ici un
 * trajet suit les courbes du métro, du RER, du train et du tram.
 */
class Rails(tsv: Sequence<String>) {
    private val raw: Map<String, List<String>> = tsv.filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }.filter { it.size == 2 }.groupBy({ it[0] }, { it[1] })
    private val nets = HashMap<String, Net>()

    fun has(line: String) = line in raw
    val lines get() = raw.keys
    fun segments(line: String): List<List<Pt>> = raw[line].orEmpty().map { Geo.decode(it) }

    private class Edge(val a: Int, val b: Int, val track: Track)
    private class Net(segs: List<List<Pt>>) {
        val nodes = ArrayList<Pt>(); val edges = ArrayList<Edge>(); val out = ArrayList<MutableList<Int>>()
        // Deux bouts de voie à moins de 45 m l'un de l'autre se touchent.
        private fun node(p: Pt): Int { val i = nodes.indexOfFirst { Geo.meters(it, p) < 45 }; if (i >= 0) return i; nodes += p; out += ArrayList<Int>(); return nodes.lastIndex }
        init { for (s in segs) { val t = Track(s); val a = node(s.first()); val b = node(s.last()); out[a].add(edges.size); if (b != a) out[b].add(edges.size); edges += Edge(a, b, t) } }

        inner class Spot(val edge: Int, val at: Double, val off: Double)
        fun spot(p: Pt): Spot? = edges.indices.mapNotNull { i -> edges[i].track.snap(p)?.let { Spot(i, it.along, it.off) } }.minByOrNull { it.off }
        fun spots(p: Pt): List<Spot> { val l = edges.indices.mapNotNull { i -> edges[i].track.snap(p)?.let { Spot(i, it.along, it.off) } }; val best = l.minOfOrNull { it.off } ?: return emptyList(); return l.filter { it.off < best + 60 }.sortedBy { it.off }.take(5) }

        fun way(s: Spot, t: Spot): Pair<List<Pt>, Double>? {
            if (s.edge == t.edge) return edges[s.edge].track.slice(s.at, t.at) to Math.abs(s.at - t.at)
            val dist = DoubleArray(nodes.size) { Double.MAX_VALUE }; val from = IntArray(nodes.size) { -1 }; val q = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
            fun push(n: Int, d: Double, e: Int) { if (d < dist[n]) { dist[n] = d; from[n] = e; q += d to n } }
            val e0 = edges[s.edge]; push(e0.a, s.at, -2); push(e0.b, e0.track.length - s.at, -3)
            while (q.isNotEmpty()) { val (d, n) = q.poll()!!; if (d > dist[n]) continue; for (e in out[n]) if (e != s.edge) { val x = edges[e]; push(if (x.a == n) x.b else x.a, d + x.track.length, e) } }
            val e1 = edges[t.edge]; val viaA = dist[e1.a] + t.at; val viaB = dist[e1.b] + e1.track.length - t.at; val total = minOf(viaA, viaB); if (total >= 1e9) return null
            var n = if (viaA <= viaB) e1.a else e1.b; val parts = ArrayList<List<Pt>>(); parts += if (viaA <= viaB) e1.track.slice(0.0, t.at) else e1.track.slice(e1.track.length, t.at)
            var guard = 0
            while (from[n] >= 0 && guard++ < 400) { val x = edges[from[n]]; if (x.b == n) { parts += x.track.pts; n = x.a } else { parts += x.track.pts.asReversed(); n = x.b } }
            parts += if (from[n] == -2) e0.track.slice(s.at, 0.0) else e0.track.slice(s.at, e0.track.length)
            return parts.asReversed().flatten() to total
        }
    }

    private fun net(line: String): Net? = synchronized(nets) { nets.getOrPut(line) { Net(segments(line).ifEmpty { return null }) } }

    /** Le tracé de la ligne par ces arrêts, ou null si la ligne n'est pas connue. */
    fun along(line: String, stops: List<Pt>): List<Pt>? {
        val n = net(line) ?: return null; if (stops.size < 2) return null
        val out = ArrayList<Pt>(); var good = 0
        for ((a, b) in stops.zipWithNext()) {
            val direct = Geo.meters(a, b)
            val best = n.spots(a).flatMap { s -> n.spots(b).mapNotNull { t -> if (s.off > 700 || t.off > 700) null else n.way(s, t)?.let { it.first to it.second + s.off + t.off } } }.minByOrNull { it.second }
            val part = if (best != null && best.second <= direct * 2.4 + 900) { good++; best.first } else listOf(a, b)
            for (p in part) if (out.isEmpty() || Geo.meters(out.last(), p) > 1.0) out += p
        }
        return if (good == 0) null else out
    }

    /** Un point de la voie, [meters] avant l'arrêt [at], quand on se dirige ensuite vers [next]. */
    fun before(line: String, at: Pt, next: Pt?, meters: Double): Pair<Pt, Double>? {
        val n = net(line) ?: return null; val s = n.spot(at) ?: return null; if (s.off > 600) return null
        val forward = next?.let { x -> n.spot(x)?.let { n.way(s, it) }?.first }?.takeIf { it.size > 1 }
        val ahead = forward?.let { Track(it) }?.let { t -> Geo.bearing(t.at(0.0), t.at(minOf(120.0, t.length))) }
        // On remonte la voie du côté opposé à celui où l'on va.
        val e = n.edges[s.edge]; val sides = listOf(e.track.slice(s.at, 0.0), e.track.slice(s.at, e.track.length)).filter { Track(it).length > 5 }.toMutableList()
        val node = if (s.at < 60) e.a else if (e.track.length - s.at < 60) e.b else -1
        if (node >= 0) for (k in n.out[node]) if (k != s.edge) { val x = n.edges[k]; sides += if (x.a == node) x.track.pts else x.track.pts.asReversed() }
        val back = sides.maxByOrNull { p -> val t = Track(p); val b = Geo.bearing(t.at(0.0), t.at(minOf(120.0, t.length))); if (ahead == null) 0.0 else Geo.turn(ahead, b) } ?: return null
        val t = Track(back); val m = meters.coerceAtMost(t.length)
        return t.at(m) to (t.heading((m - 1).coerceAtLeast(0.0)) + 180) % 360
    }
}
