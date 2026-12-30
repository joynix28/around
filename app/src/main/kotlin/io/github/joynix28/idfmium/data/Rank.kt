// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.data

import io.github.joynix28.idfmium.core.*

/** Range les trajets : les meilleurs d'abord, les doublons fondus, ce qui ne sert à rien écarté. */
object Rank {
    /** En minutes « ressenties » : marcher et changer coûtent plus que rester assis. */
    fun cost(j: Journey, w: Wishes, now: Long): Double {
        val from = w.at ?: now; val whole = if (w.arrive) (from - j.start) / 60_000.0 else (j.end - from) / 60_000.0
        var c = whole + j.minutes * 0.25 + j.walk * (if (w.lessWalk) 2.2 else 0.55) + j.changes * (if (w.fewChanges) 14.0 else 4.5)
        for (r in j.rides) { if (w.taste == Taste.RAIL && r.mode.road) c += 5 + r.minutes * 0.35; if (w.taste == Taste.BUS && r.mode.rail) c += 5 + r.minutes * 0.35; if (r.mode in w.avoid) c += 60 }
        if (j.cancelled) c += 240; if (j.broken) c += 180; if (j.tight != null) c += 60; if (j.alerts().any { it.level == Level.BLOCKED }) c += 25
        // Un véhicule se guette et peut manquer : à quelques instants près, autant y aller à pied.
        if (j.rides.isNotEmpty()) c += 3 else if (j.minutes > 25) c += 12
        return c
    }

    private fun lines(j: Journey) = Option(listOf(j)).key

    fun options(all: List<Journey>, w: Wishes, now: Long): List<Option> {
        val fresh = all.filter { it.legs.isNotEmpty() && (w.at != null || it.start > now - 90_000) }
        // Le même véhicule annoncé par deux services n'est montré qu'une fois ; on garde le mieux renseigné.
        val unique = fresh.groupBy { j -> lines(j) + "#" + (j.rides.firstOrNull()?.planStart ?: j.start) / 120_000 }.values.map { g -> g.maxWith(compareBy({ !it.cancelled }, { it.rides.count { r -> r.live } }, { if (it.source == Source.PRIM) 1 else 0 }, { -it.minutes })) }
        val kept = unique.filter { j -> j.cancelled || unique.none { o -> o !== j && !o.cancelled && !o.broken && better(o, j) } }
        // La nuit, marcher est plus rapide que d'attendre cinq heures : ce n'est pas une raison de cacher le premier bus.
        val fit = kept.filter { !it.cancelled && !it.broken }; val best = fit.filter { it.rides.isNotEmpty() }.ifEmpty { fit }.minOfOrNull { cost(it, w, now) } ?: 0.0
        val limit = maxOf(45.0, (kept.filter { !it.cancelled }.minOfOrNull { it.minutes } ?: 0) * 0.6); val few = kept.filter { !it.cancelled && !it.broken }.sortedBy { cost(it, w, now) }.distinctBy(::lines).take(3).mapTo(HashSet(), ::lines)
        val groups = kept.filter { val c = cost(it, w, now); c < best + limit || it.cancelled || lines(it) in few && c < best + 120 }.groupBy(::lines).values.map { g -> Option(g.sortedBy { it.start }.let { l -> val ok = l.filter { !it.cancelled && !it.broken }; ok + (l - ok.toSet()) }) }.sortedBy { cost(it.first, w, now) }.take(9)
        val good = groups.filter { !it.first.cancelled && !it.first.broken && it.first.rides.isNotEmpty() }; if (good.size < 2) return groups
        val fast = good.minBy { it.first.minutes }; val walk = good.minBy { it.first.walk }; val easy = good.minBy { it.first.changes }; val soon = good.minBy { it.first.end }
        // À pied, on y est aussi vite : le véhicule n'arrive pas « en premier ».
        val foot = groups.firstOrNull { it.first.rides.isEmpty() }?.first; val slower = foot == null || foot.end > soon.first.end + 60_000; val longer = foot == null || foot.minutes > fast.first.minutes + 1
        return groups.map { o -> o.copy(tags = buildSet { if (o === soon && !w.arrive && slower) add(Tag.FIRST); if (o === fast && longer) add(Tag.FAST); if (o === walk && walk.first.walk + 3 <= good.maxOf { it.first.walk }) add(Tag.WALK); if (o === easy && easy.first.changes < good.maxOf { it.first.changes }) add(Tag.DIRECT) }) }
    }

    /** [a] fait au moins aussi bien partout, et nettement mieux quelque part : [b] n'a rien pour lui. */
    private fun better(a: Journey, b: Journey): Boolean {
        if (a.rides.isEmpty() != b.rides.isEmpty()) return false
        val later = a.start >= b.start; val sooner = a.end <= b.end
        return later && sooner && a.changes <= b.changes && a.walk <= b.walk + 2 && (a.start > b.start + 60_000 || a.end < b.end - 60_000 || a.changes < b.changes || a.walk < b.walk - 1 || a.minutes == b.minutes && a.source == Source.PRIM && b.source != Source.PRIM && lines(a) == lines(b))
    }
}
