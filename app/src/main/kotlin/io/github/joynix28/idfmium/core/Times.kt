// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

val PARIS: ZoneId = ZoneId.of("Europe/Paris")
fun Long.paris(): ZonedDateTime = Instant.ofEpochMilli(this).atZone(PARIS)

object Times {
    private val zones = java.util.concurrent.ConcurrentHashMap<String, ZoneId>(); private val same = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    fun zone(clock: String?): ZoneId = if (clock == null) PARIS else zones.getOrPut(clock) { runCatching { ZoneId.of(clock) }.getOrDefault(PARIS) }
    /** La montre d'un endroit, seulement si elle ne dit pas la même heure que celle de Paris : Lisbonne, Londres, La Réunion. */
    fun clock(tz: String?): String? = tz?.takeIf { z -> z != "Europe/Paris" && !same.getOrPut(z) { val n = Instant.now(); listOf(n, n.plusSeconds(183 * 86_400L)).all { zone(z).rules.getOffset(it) == PARIS.rules.getOffset(it) } } }

    private val compact = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /** « 20261229T202404 », l'heure de Paris. */
    fun navitia(s: String?): Long? = s?.takeIf { it.length >= 15 }?.let { runCatching { LocalDateTime.parse(it.take(15), compact).atZone(PARIS).toInstant().toEpochMilli() }.getOrNull() }
    fun toNavitia(t: Long): String = t.paris().format(compact)
    fun iso(s: String?): Long? = s?.takeIf { it.length > 10 }?.let { v -> runCatching { OffsetDateTime.parse(v).toInstant().toEpochMilli() }.getOrElse { runCatching { LocalDateTime.parse(v.take(19)).atZone(PARIS).toInstant().toEpochMilli() }.getOrNull() } }
    fun toIso(t: Long): String = Instant.ofEpochMilli(t / 1000 * 1000).toString()

    /** « 20:24 », toujours à l'heure de l'endroit. */
    fun hm(t: Long, clock: String? = null): String = Instant.ofEpochMilli(t).atZone(zone(clock)).let { "%d:%02d".format(it.hour, it.minute) }

    /** « 12 min », « 1 h 05 » */
    fun span(minutes: Int): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h" + if (minutes % 60 == 0) "" else " %02d".format(minutes % 60)

    /** Minutes entières restantes : comme les écrans, on ne compte pas la minute entamée. */
    fun left(t: Long, now: Long): Int = Math.floorDiv(t - now, 60_000L).toInt()

    fun day(t: Long, clock: String? = null): LocalDate = Instant.ofEpochMilli(t).atZone(zone(clock)).toLocalDate()

    fun dayLabel(t: Long, now: Long = System.currentTimeMillis(), clock: String? = null): String {
        val d = day(t, clock); val n = day(now, clock)
        return when (d.toEpochDay() - n.toEpochDay()) {
            0L -> tr("aujourd'hui", "today"); 1L -> tr("demain", "tomorrow"); -1L -> tr("hier", "yesterday")
            else -> "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Lang.locale)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Lang.locale)}"
        }
    }

    /** « 31 décembre 2026 », « 31 December 2026 » : un jour, en entier. */
    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG).withLocale(Lang.locale))

    /** « 14:00 », « demain 14:00 », « ven. 2 janv. 14:00 » : le jour ne s'écrit que s'il n'est pas celui d'aujourd'hui. */
    fun point(t: Long, now: Long, clock: String? = null): String = (if (day(t, clock) == day(now, clock)) "" else dayLabel(t, now, clock) + " ") + hm(t, clock)
    fun until(t: Long, now: Long, clock: String? = null): String = (if (Lang.french && day(t, clock).toEpochDay() - day(now, clock).toEpochDay() > 1) "Jusqu'au " else tr("Jusqu'à ", "Until ")) + point(t, now, clock)

    /** « il y a 20 s », « il y a 3 min ». L'âge d'une information se dit toujours. */
    fun ago(t: Long, now: Long): String {
        val s = ((now - t) / 1000).coerceAtLeast(0)
        return when { s < 10 -> tr("à l'instant", "just now"); s < 60 -> tr("il y a ${s / 10 * 10} s", "${s / 10 * 10} s ago"); s < 3600 -> tr("il y a ${s / 60} min", "${s / 60} min ago"); else -> tr("à ", "at ") + hm(t) }
    }
}
