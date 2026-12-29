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
    private val compact = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /** « 20261229T202404 », l'heure de Paris. */
    fun navitia(s: String?): Long? = s?.takeIf { it.length >= 15 }?.let { runCatching { LocalDateTime.parse(it.take(15), compact).atZone(PARIS).toInstant().toEpochMilli() }.getOrNull() }
    fun toNavitia(t: Long): String = t.paris().format(compact)
    fun iso(s: String?): Long? = s?.takeIf { it.length > 10 }?.let { v -> runCatching { OffsetDateTime.parse(v).toInstant().toEpochMilli() }.getOrElse { runCatching { LocalDateTime.parse(v.take(19)).atZone(PARIS).toInstant().toEpochMilli() }.getOrNull() } }
    fun toIso(t: Long): String = Instant.ofEpochMilli(t / 1000 * 1000).toString()

    /** « 20:24 » */
    fun hm(t: Long): String = t.paris().let { "%d:%02d".format(it.hour, it.minute) }

    /** « 12 min », « 1 h 05 » */
    fun span(minutes: Int): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h" + if (minutes % 60 == 0) "" else " %02d".format(minutes % 60)

    /** Minutes entières restantes : comme les écrans, on ne compte pas la minute entamée. */
    fun left(t: Long, now: Long): Int = Math.floorDiv(t - now, 60_000L).toInt()

    fun day(t: Long): LocalDate = t.paris().toLocalDate()

    fun dayLabel(t: Long, now: Long = System.currentTimeMillis()): String {
        val d = day(t); val n = day(now)
        return when (d.toEpochDay() - n.toEpochDay()) {
            0L -> tr("aujourd'hui", "today"); 1L -> tr("demain", "tomorrow"); -1L -> tr("hier", "yesterday")
            else -> "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Lang.locale)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, Lang.locale)}"
        }
    }

    /** « il y a 20 s », « il y a 3 min ». L'âge d'une information se dit toujours. */
    fun ago(t: Long, now: Long): String {
        val s = ((now - t) / 1000).coerceAtLeast(0)
        return when { s < 10 -> tr("à l'instant", "just now"); s < 60 -> tr("il y a ${s / 10 * 10} s", "${s / 10 * 10} s ago"); s < 3600 -> tr("il y a ${s / 60} min", "${s / 60} min ago"); else -> tr("à ", "at ") + hm(t) }
    }
}
