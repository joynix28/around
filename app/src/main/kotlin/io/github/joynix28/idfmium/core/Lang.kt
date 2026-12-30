// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Le français et l'anglais sont écrits dans le code, côte à côte. Les autres langues sont des tables,
 * une par fichier : la phrase anglaise, puis sa traduction. Une phrase qui manque reste en anglais.
 */
object Lang {
    /** Les langues proposées, chacune sous son propre nom. L'ordre est celui des noms de villes et de pays. */
    val all = linkedMapOf("fr" to "Français", "en" to "English", "es" to "Español", "it" to "Italiano", "de" to "Deutsch", "nl" to "Nederlands", "pt" to "Português")
    private val home = mapOf("fr" to Locale.FRANCE, "en" to Locale.UK, "es" to Locale("es", "ES"), "it" to Locale.ITALY, "de" to Locale.GERMANY, "nl" to Locale("nl", "NL"), "pt" to Locale("pt", "PT"))
    /** null : la langue du téléphone. */
    @Volatile var forced: String? = null
    val code: String get() = (forced ?: Locale.getDefault().language).let { if (it in all) it else "en" }
    val rank: Int get() = all.keys.indexOf(code)
    val french: Boolean get() = code == "fr"
    /** Celle du téléphone quand c'est la même langue : un Belge et un Suisse entendent « septante ». */
    val locale: Locale get() = code.let { c -> Locale.getDefault().takeIf { it.language == c && it.country.isNotEmpty() } ?: home[c] ?: Locale.UK }

    /** Comment lire une table de l'application. */
    @Volatile var read: (String) -> Sequence<String> = { emptySequence() }
    private val books = ConcurrentHashMap<String, Book>()
    internal fun say(code: String, en: String): String = books.getOrPut(code) { Book(runCatching { read(code) }.getOrDefault(emptySequence())) }[en]

    /** Une langue. Une phrase à trous s'écrit « Leave in {1} min » ; les bords blancs, avec « ␣ ». */
    class Book(rows: Sequence<String>) {
        private class Form(val regex: Regex, val to: String, val size: Int)
        private val whole = HashMap<String, String>(1_400); private val forms = ArrayList<Form>(); private val found = ConcurrentHashMap<String, String>()
        init { for (r in rows) { if (r.isEmpty() || r[0] == '#') continue; val i = r.indexOf('\t'); if (i <= 0) continue; val a = r.substring(0, i).replace('␣', ' '); val b = r.substring(i + 1).replace('␣', ' '); if (b.isBlank() && a.isNotBlank()) continue
            if (HOLE.containsMatchIn(a)) forms += Form(Regex(buildString { append('^'); var at = 0; for (m in HOLE.findAll(a)) { append(Regex.escape(a.substring(at, m.range.first))); append("(.+?)"); at = m.range.last + 1 }; append(Regex.escape(a.substring(at))); append('$') }, RegexOption.DOT_MATCHES_ALL), b, HOLE.replace(a, "").length) else whole[a] = b }
            // « Get off in {1} stops » se cherche avant « {1} stops » : la phrase la plus précise d'abord.
            forms.sortByDescending { it.size } }
        val size get() = whole.size + forms.size
        operator fun get(en: String): String { whole[en]?.let { return it }; found[en]?.let { return it }; if (found.size > 3_000) found.clear()
            return (forms.firstNotNullOfOrNull { f -> f.regex.matchEntire(en)?.let { m -> HOLE.replace(f.to) { h -> m.groupValues.getOrElse(h.groupValues[1].toInt()) { "" } } } } ?: en).also { found[en] = it } }
        companion object { private val HOLE = Regex("\\{(\\d)\\}") }
    }
}

fun tr(fr: String, en: String): String = when (val c = Lang.code) { "fr" -> fr; "en" -> en; else -> Lang.say(c, en) }

/** « 1 arrêt », « 3 arrêts ». */
fun count(n: Int, fr: String, en: String, frs: String = fr + "s", ens: String = en + "s"): String =
    "$n " + if (Lang.french) (if (n < 2) fr else frs) else if (n == 1) tr(fr, en) else tr(frs, ens)
