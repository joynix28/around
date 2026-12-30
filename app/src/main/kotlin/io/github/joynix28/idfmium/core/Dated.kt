// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Le jour dont parle une annonce. Un réseau publie souvent dès la veille ce qui n'arrivera que plus tard : « Étoile non
 * desservie le 31/12 à partir de 14 h » paraît le 30, avec une période qui commence le 30. Un trajet du 30 n'est pas
 * perturbé pour autant. Quand l'annonce nomme son jour, et qu'il tombe dans la période donnée, c'est lui qui compte.
 */
object Dated {
    private const val WEEK = "(?:(?:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)\\s+)?"
    private val months = listOf("janv", "f[ée]vr", "mars", "avr", "mai", "juin", "juil", "ao[uû]t", "sept", "oct", "nov", "d[ée]c")
    /** « du 18 au 28/01 », « les 22, 29 janvier », « lundi 4 janvier 2027 » : le premier jour, le dernier de la même liste, le mois, l'année. */
    private val date = Regex("(?i)(\\b(?:le|les|du|d[èe]s|dates?\\s*:)\\s+)?\\b$WEEK(\\d{1,2})(?:er)?((?:\\s*(?:,|-|et|(?:au\\s+)*au)\\s*$WEEK\\d{1,2}(?:er)?)*)(?:/(\\d{2})(?:/(\\d{4}|\\d{2}))?(?![\\d/])|\\s+(${months.joinToString("|") { "$it[a-zé]*" }})\\b\\.?(?:\\s+(\\d{4}))?)")
    /** L'annonce parle d'une fin, d'un report, ou de ce qui a déjà commencé : le jour cité n'est pas un début. */
    private val going = Regex("(?i)jusqu|repris|repren|r[ée]?ouv|report|prolong|retour |r[ée]tabli|avant le|fin (?:le|pr[ée]vue|estim)|depuis|aujourd|actuel|en cours|ce (?:jour|matin|midi|soir)|cet apr")
    private val hour = Regex("(?i)(?:partir\\s+de|d[èe]s)\\s+(\\d{1,2})\\s*h\\s*(\\d{2})?")
    private val label = Regex("(?im)^\\s*dates?\\s*:.*$")

    /** Quand commence vraiment ce dont parle l'annonce, si elle le dit. @param near un instant proche : une date écrite sans son année est la plus proche de lui. */
    fun start(title: String, body: String, near: Long, zone: ZoneId = PARIS): Long? {
        val day0 = java.time.Instant.ofEpochMilli(near).atZone(zone).toLocalDate()
        for (said in listOf(title, label.find(body)?.value.orEmpty(), body.lineSequence().firstOrNull { it.isNotBlank() && it.trim() != title }.orEmpty().substringBefore(". "))) {
            if (going.containsMatchIn(said)) return null
            // Un nombre barré d'un autre n'est une date que précédé d'un mot qui l'annonce : « lignes 10/12 » n'en est pas une.
            val m = date.findAll(said).firstOrNull { it.groupValues[6].isNotEmpty() || it.groupValues[1].isNotEmpty() } ?: continue
            val first = m.groupValues[2].toInt(); val last = Regex("\\d+").findAll(m.groupValues[3]).lastOrNull()?.value?.toInt() ?: first
            val month = m.groupValues[4].toIntOrNull() ?: (months.indexOfFirst { Regex("(?i)$it.*").matches(m.groupValues[6]) } + 1); val year = (m.groupValues[5] + m.groupValues[7]).toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            fun at(y: Int) = runCatching { LocalDate.of(y, month, last).let { if (first > last) it.minusMonths(1) else it }.withDayOfMonth(first) }.getOrNull()
            val day = (if (year != null) at(year) else (-1..1).mapNotNull { at(day0.year + it) }.minByOrNull { abs(it.toEpochDay() - day0.toEpochDay()) }) ?: return null
            val h = hour.find(said) ?: hour.find(body.take(160)); val clock = h?.let { runCatching { java.time.LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toIntOrNull() ?: 0) }.getOrNull() } ?: java.time.LocalTime.MIDNIGHT
            return day.atTime(clock).atZone(zone).toInstant().toEpochMilli()
        }
        return null
    }

    /** Les périodes d'une annonce, qui ne commencent pas avant le jour qu'elle nomme. */
    fun periods(title: String, body: String, given: List<List<Long>>): List<List<Long>> = given.map { p -> val t = if (p[0] > 0) start(title, body, p[0]) else null; if (t != null && t > p[0] && t < p[1]) listOf(t, p[1]) else p }
}
