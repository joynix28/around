// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.serialization.json.JsonElement
import java.time.LocalDate
import kotlin.math.abs

/**
 * Les trains de la SNCF en direct, gare par gare : voie, retard, suppression. C'est le flux ouvert de la SNCF
 * (transport.data.gouv.fr), relevé toutes les deux minutes et découpé par gare par Train Nomade. Sans clé.
 */
object Nomade {
    /** @param number le numéro du train, tel qu'il est affiché en gare. */
    class Row(val number: String, val plan: Long, val time: Long, val platform: String?, val cancelled: Boolean, val toward: String, val mode: Mode, val name: String) { val late get() = Math.round((time - plan) / 60_000.0).toInt() }

    suspend fun station(uic: String): List<Row> = read(parse(Http.get("https://api.trainnomade.fr/gare/$uic.json", ttl = 45_000, timeout = 9_000)), System.currentTimeMillis())

    fun read(r: JsonElement, now: Long): List<Row> {
        // Le service dit lui-même jusqu'à quand le croire.
        if ((Times.iso(r.str("perime_apres")) ?: 0) < now) return emptyList()
        val day = runCatching { LocalDate.parse(r.str("jour")) }.getOrNull() ?: return emptyList(); val zero = day.atStartOfDay(PARIS).toInstant().toEpochMilli(); val names = r["noms"]
        return r.all("passages").mapNotNull { e ->
            val plan = zero + (e.int("d") ?: return@mapNotNull null) * 1000L; val kind = e.str("pr").orEmpty(); if (e.str("de") == e.str("s")) return@mapNotNull null
            val (mode, name) = when (kind) { "highSpeedRail" -> Mode.TGV to "TGV"; "longDistance", "interregionalRail" -> Mode.TRAIN to "Intercités"; "tramTrain" -> Mode.TRAM to "Tram-train"; else -> Mode.TRAIN to "TER" }
            Row(e.str("n").orEmpty().substringBefore('/'), plan, plan + (e.int("rd") ?: 0) * 1000L, e.str("v"), e.int("an") == 1 || e.int("x") == 1, names.str(e.str("de").orEmpty()).orEmpty(), mode, name)
        }.filter { it.toward.isNotEmpty() }.sortedBy { it.time }
    }

    /** Ajoute aux passages du service ouvert ce que la SNCF sait de plus. Un train qu'il ignore encore est ajouté. */
    fun mix(l: List<Departure>, rows: List<Row>): List<Departure> {
        if (rows.isEmpty()) return l; val left = rows.toMutableList()
        val out = l.map { d -> if (!d.line.mode.heavy) return@map d
            val r = left.firstOrNull { it.number.isNotEmpty() && it.number == d.mission } ?: left.firstOrNull { abs(it.plan - (d.plan ?: d.time)) < 45_000 && Words.alike(it.toward, d.toward) > 0.6 } ?: return@map d
            left -= r; d.copy(time = r.time, plan = r.plan, live = true, cancelled = d.cancelled || r.cancelled, platform = r.platform ?: d.platform, mission = r.number.ifEmpty { d.mission }) }
        return (out + left.map { r -> val c = Tint.fallback(r.mode); Departure(Line("SNCF:${r.name}", r.name, r.mode, c, Tint.inkOn(c), "SNCF"), r.toward, r.time, r.plan, true, r.cancelled, r.platform, r.number) }).sortedBy { it.time }
    }
}
