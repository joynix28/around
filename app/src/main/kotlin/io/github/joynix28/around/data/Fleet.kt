// SPDX-License-Identifier: MIT
package io.github.joynix28.around.data

import io.github.joynix28.around.core.*
import io.github.joynix28.around.net.Open

/** Ce que l'on choisit de voir rouler. */
enum class Kin(val modes: Set<Mode>) {
    METRO(setOf(Mode.METRO)), RER(setOf(Mode.RER)), TRAIN(setOf(Mode.TRAIN)), TGV(setOf(Mode.TGV)), TRAM(setOf(Mode.TRAM, Mode.CABLE, Mode.FUNI)), BUS(setOf(Mode.BUS, Mode.NIGHT, Mode.COACH));
    fun label() = when (this) { TRAIN -> tr("Trains", "Trains"); TRAM -> tr("Trams", "Trams"); else -> modes.first().label() }
    companion object { fun of(m: Mode) = entries.firstOrNull { m in it.modes } }
}

/**
 * Tout ce qui roule dans un morceau de carte. Chaque véhicule y est décrit entre deux arrêts : entre deux descriptions, il
 * est à quai, et il y reste jusqu'à son départ. Sa place se recalcule à chaque instant, sans rien redemander.
 */
class Fleet(hops: List<Open.Hop> = emptyList()) {
    private val trips = hops.groupBy { it.id }.map { (_, l) -> l.sortedBy { it.start } }
    fun at(now: Long): List<Vehicle> = trips.mapNotNull { l ->
        l.firstOrNull { now >= it.start && now < it.end }?.let { return@mapNotNull it.at(now) }
        val next = l.firstOrNull { it.start > now }; val last = l.lastOrNull { it.end <= now }
        // Parti de nulle part ou arrivé au bout : on ne le montre qu'autour de cette heure-là.
        if (next != null && (last != null || next.start - now < REST)) next.wait(false) else if (last != null && now - last.end < REST) last.wait(true) else null
    }
    private companion object { const val REST = 40_000L }
}

/** Le véhicule que l'on suit, à cet instant. @param calls ses arrêts à venir. */
class Follow(val v: Vehicle, val calls: List<Call>) {
    /** Ce qu'il fait, en une phrase. */
    fun words(now: Long): String { val t = v.nextTime ?: return v.next; val s = ((t - now) / 1000).coerceAtLeast(0); val left = if (s < 60) tr("$s s", "$s s") else Times.span(((s + 30) / 60).toInt())
        return if (v.halt) tr("À l'arrêt à ", "Stopped at ") + v.next + (if (s > 4) tr(", repart dans ", ", leaves in ") + left else "") else tr("Vers ", "To ") + v.next + if (s > 4) tr(", dans ", ", in ") + left else tr(", à l'approche", ", arriving") }
}
