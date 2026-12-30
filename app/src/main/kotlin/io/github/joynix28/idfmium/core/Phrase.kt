// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Un trajet écrit d'un trait : « Houilles vers Nation », « Tarbes Verdun -> Gare », « de Lille à Paris demain
 * 8 h 30 », « Nation avant 9 h ». Compris sur le téléphone, sans IA ni réseau.
 * @param from null : là où l'on est.
 */
class Phrase(val from: String?, val to: String, val at: Long?, val arrive: Boolean) {
    companion object {
        private val arrow = Regex("\\s*(?:-+>|=+>|→|➔|➜|>|»)\\s*")
        private val word = Regex("(?i)\\s+(?:vers|jusqu['’ ]?(?:à|a|au|aux)|direction|pour aller (?:à|a|au|aux)|to)\\s+")
        private val fromTo = Regex("(?i)^(?:(?:je (?:vais|veux aller|pars)|aller|partir|trajet|itin[ée]raire)\\s+)?(?:de|du|des|d['’]|depuis|from)\\s*(.+?)\\s+(?:à|a|au|aux|jusqu['’ ]?(?:à|a|au|aux)|vers|to)\\s+(.+)$")
        private val only = Regex("(?i)^(?:(?:je (?:vais|veux aller|dois aller|dois être|pars)|aller|emm[eè]ne[- ]moi|va|go|take me)\\s+)?(?:vers|jusqu['’ ]?(?:à|a|au|aux)|to)\\s+(.+)$|^(?:je (?:vais|veux aller|dois aller|dois être)|aller|emm[eè]ne[- ]moi)\\s+(?:à|a|au|aux|chez)?\\s*(.+)$")
        private val clock = Regex("(?i)(?:(?<![\\p{L}\\d])(?:(avant|pour|arriver|arriv[ée]e?|by|arrive)\\s+(?:à|a|at|vers)?\\s*|(?:à|a|at|vers|partir (?:à|a)|d[ée]part)\\s+))?\\b([01]?\\d|2[0-3])\\s?(?:h|:|heures?)\\s?([0-5]\\d)?\\b(?:\\s*(du matin|du soir|am|pm))?")
        private val days = listOf("lundi" to DayOfWeek.MONDAY, "mardi" to DayOfWeek.TUESDAY, "mercredi" to DayOfWeek.WEDNESDAY, "jeudi" to DayOfWeek.THURSDAY, "vendredi" to DayOfWeek.FRIDAY, "samedi" to DayOfWeek.SATURDAY, "dimanche" to DayOfWeek.SUNDAY)

        fun read(text: String, now: Long): Phrase? = parse(Tongue.french(text), now)

        /** Une phrase déjà en français, ou presque. */
        internal fun parse(text: String, now: Long): Phrase? {
            var t = text.trim().replace(Regex("\\s+"), " "); if (t.length < 4) return null
            // L'heure et le jour d'abord : le reste, ce sont des lieux.
            var time: LocalTime? = null; var arrive = false; var day = now.paris().toLocalDate(); var said = false
            clock.find(t)?.let { m -> var h = m.groupValues[2].toInt(); val part = m.groupValues[4].lowercase(); if ((part == "du soir" || part == "pm") && h < 12) h += 12; time = LocalTime.of(h, m.groupValues[3].toIntOrNull() ?: 0); arrive = m.groupValues[1].isNotEmpty(); t = t.removeRange(m.range) }
            Regex("(?i)\\b(apr[èe]s[- ]demain|demain matin|demain soir|demain|ce soir|ce matin|aujourd'hui|maintenant|tomorrow|tonight|today|now)\\b").find(t)?.let { m -> val w = Words.plain(m.value); said = true; if (w.startsWith("apres")) day = day.plusDays(2) else if (w.startsWith("demain") || w == "tomorrow") day = day.plusDays(1) else said = false
                if (time == null) time = if ("matin" in w) LocalTime.of(8, 0) else if ("soir" in w || w == "tonight") LocalTime.of(19, 0) else if (w.startsWith("demain") || w.startsWith("apres") || w == "tomorrow") LocalTime.of(8, 0) else null; t = t.removeRange(m.range) }
            for ((n, d) in days) Regex("(?i)\\b$n(?: prochain)?\\b").find(t)?.takeIf { it.range.last >= t.length - 2 || it.range.first == 0 }?.let { m -> var x = day; do x = x.plusDays(1) while (x.dayOfWeek != d); day = x; said = true; if (time == null) time = LocalTime.of(8, 0); t = t.removeRange(m.range) }
            t = t.trim(' ', ',', '.', '?', '!').replace(Regex("\\s+"), " ")
            val at = time?.let { h -> day.atTime(h).atZone(PARIS).toInstant().toEpochMilli().let { if (!said && it < now - 900_000) it + 86_400_000 else it } }
            fun two(a: String, b: String): Phrase? { val x = clean(a); val y = clean(b); return if (y.length < 2) null else if (x.isEmpty() || Words.plain(x).let { it == "ici" || it == "ma position" || it == "here" }) Phrase(null, y, at, arrive) else if (x.length < 2) null else Phrase(x, y, at, arrive) }
            arrow.split(t).takeIf { it.size == 2 }?.let { two(it[0], it[1])?.let { p -> return p } }
            fromTo.matchEntire(t)?.let { m -> two(m.groupValues[1], m.groupValues[2])?.let { return it } }
            word.split(t).takeIf { it.size == 2 }?.let { two(it[0], it[1])?.let { p -> return p } }
            only.matchEntire(t)?.let { m -> val y = clean(m.groupValues[1].ifEmpty { m.groupValues[2] }); if (y.length >= 2) return Phrase(null, y, at, arrive) }
            // Un lieu et une heure, c'est déjà un trajet.
            return if (at != null && t.length >= 3 && t.any(Char::isLetter)) Phrase(null, clean(t), at, arrive) else null
        }
        private fun clean(s: String) = s.trim(' ', ',', '.', '"', '«', '»').replace(Regex("(?i)^(?:de |du |d['’]|depuis |la |le )(?=\\p{L}{3})"), "").replace(Regex("(?i)\\s+(?:à|a|at|vers|pour)$"), "").trim()
        /** Un nom qui n'en est pas un : la gare, la plus proche du départ. */
        fun bare(s: String) = Words.plain(s) in setOf("gare", "la gare", "gare sncf", "la gare sncf", "station")
    }
}
