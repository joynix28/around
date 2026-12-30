// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

import java.text.Normalizer
import kotlin.math.abs

object Words {
    private val joint = Regex("(?<=\\p{L})-(?=\\p{L})")
    /** Un nom composé trop long se coupe après son trait d'union, jamais au milieu d'un mot : une espace sans largeur le permet. */
    fun soft(s: String) = if (s.length > 9 && '-' in s) s.replace(joint, "-\u200B") else s
    private val marks = Regex("\\p{Mn}+")
    private val seps = Regex("[^a-z0-9]+")
    private val short = mapOf("st" to "saint", "ste" to "sainte", "sts" to "saints", "pte" to "porte", "av" to "avenue", "ave" to "avenue", "bd" to "boulevard", "bld" to "boulevard", "blvd" to "boulevard", "pl" to "place", "rte" to "route", "chu" to "hopital", "hop" to "hopital", "univ" to "universite", "gal" to "general", "mal" to "marechal", "cdg" to "charles gaulle")
    private val small = setOf("de", "du", "des", "la", "le", "les", "l", "d", "et", "a", "au", "aux", "en", "sur", "sous")

    /** Minuscules, sans accents ni ponctuation. */
    /** Sans accents, tout le reste intact : majuscules, ponctuation, ordre. */
    fun fold(s: String): String = java.text.Normalizer.normalize(s.replace('’', '\'').replace("œ", "oe").replace("Œ", "OE"), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    fun plain(s: String): String { val out = StringBuilder(s.length); var gap = false
        for (c in s) { val x = if (c.code < letters.size) letters[c.code] else return slow(s); if (x.isEmpty()) gap = out.isNotEmpty() else { if (gap) { out.append(' '); gap = false }; out.append(x) } }
        return out.toString() }
    private fun slow(s: String): String = marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase().replace("œ", "oe").replace("æ", "ae").replace(seps, " ").trim()
    /** Ce que devient chaque lettre d'Europe de l'Ouest ; vide, elle sépare deux mots. Des dizaines de milliers de noms passent ici au démarrage. */
    private val letters = Array(0x180) { slow(it.toChar().toString()) }

    fun list(s: String): List<String> = plain(s).split(' ').filter { it.isNotEmpty() }.flatMap { (short[it] ?: it).split(' ') }.let { l -> l.filter { it !in small }.ifEmpty { l } }

    /** Combien chaque mot tapé se retrouve dans un nom, de 0 à 1. Collés ou non, ce sont les mêmes mots : « eleclerc » et « E.Leclerc », « mc do » et « McDonald's ». */
    fun found(q: List<String>, name: List<String>): FloatArray { val out = FloatArray(q.size) { i -> name.maxOfOrNull { match(q[i], it) } ?: 0f }
        for (n in 2..3) { for (i in q.indices) if (out[i] < 0.9f && q[i].length > 3) for (k in 0..name.size - n) match(q[i], name.subList(k, k + n).joinToString("")).let { if (it > 0.7f && it > out[i]) out[i] = it }
            for (k in 0..q.size - n) { val w = q.subList(k, k + n).joinToString(""); val m = if (w.length < 4) 0f else name.maxOfOrNull { match(w, it) } ?: 0f; if (m > 0.8f) for (i in k until k + n) if (m > out[i]) out[i] = m } }
        return out }

    /** Ce nom contient-il ces mots, entiers et à la suite ? « Gare Saint-Lazare » dit « saint lazare » ; « Cormeilles-en-Parisis » ne dit pas « paris ». */
    fun says(name: String, q: String) = " ${plain(q)} " in " ${plain(name)} "

    /** Combien de fautes de frappe séparent deux mots ; [max] + 1 au-delà. Deux lettres inversées n'en font qu'une. */
    fun typos(a: String, b: String, max: Int): Int {
        if (abs(a.length - b.length) > max) return max + 1
        var p2 = IntArray(b.length + 1); var p1 = IntArray(b.length + 1) { it }; var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i; var low = i
            for (j in 1..b.length) {
                var v = minOf(p1[j] + 1, cur[j - 1] + 1, p1[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, p2[j - 2] + 1)
                cur[j] = v; if (v < low) low = v
            }
            if (low > max) return max + 1
            val t = p2; p2 = p1; p1 = cur; cur = t
        }
        return p1[b.length]
    }

    /** À quel point le mot tapé [q] désigne le mot [w], de 0 à 1. Le mot tapé peut être inachevé. */
    fun match(q: String, w: String): Float {
        if (q == w) return 1f
        if (w.startsWith(q)) return if (q.length == 1) 0.55f else 0.80f + 0.18f * q.length / w.length
        if (q.length < 4 || q[0].isDigit() || w[0].isDigit()) return 0f
        val max = if (q.length >= 8) 2 else 1
        val whole = typos(q, w, max)
        if (whole <= max) return 0.84f - 0.12f * whole - if (q[0] != w[0]) 0.08f else 0f
        // Un début de mot tapé avec une faute : « nanntre » pour « nanterre-ville ».
        if (w.length > q.length) { val head = typos(q, w.substring(0, q.length), 1); if (head <= 1 && q[0] == w[0]) return 0.60f }
        if (q.length >= 5 && w.contains(q)) return 0.55f
        return 0f
    }

    /** Ressemblance de deux noms, de 0 à 1 : « Gare Saint-Lazare » et « Paris Saint-Lazare ». */
    fun alike(a: String, b: String): Double {
        val x = list(a).toSet(); val y = list(b).toSet(); if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val hit = x.sumOf { q -> y.maxOf { w -> match(q, w) }.toDouble() }
        return hit / maxOf(x.size, y.size).coerceAtMost(minOf(x.size, y.size) + 1)
    }

    private val entity = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val named = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "eacute" to "é", "egrave" to "è", "agrave" to "à", "ecirc" to "ê", "ccedil" to "ç", "ocirc" to "ô", "icirc" to "î", "ucirc" to "û", "acirc" to "â", "euml" to "ë", "rsquo" to "’", "laquo" to "«", "raquo" to "»", "ndash" to "–", "mdash" to "–", "hellip" to "…", "euro" to "€", "deg" to "°")

    private val arrows = Regex("[➔➘-➯➱-➾►▶▸]\\uFE0F?"); private val pictures = Regex("[[\\p{So}\\p{Cn}\\p{Cs}\\uFE0F\\u200D]&&[^°№©®™]]")
    /** Sans les petits dessins que des réseaux collent à leurs annonces : la couleur et l'icône du message disent déjà ce qu'il vaut. */
    fun bare(s: String) = s.replace(arrows, "→").replace(pictures, "")

    /** Le texte d'un message, sans ses balises, paragraphes gardés. */
    fun fromHtml(s: String): String {
        var t = s.replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</h\\d>|</tr>"), "\n").replace(Regex("(?i)<li[^>]*>"), "• ").replace(Regex("<[^>]+>"), "")
        repeat(2) { t = entity.replace(t) { m -> val k = m.groupValues[1]; if (k[0] == '#') (if (k.length > 1 && k[1] in "xX") k.substring(2).toIntOrNull(16) else k.substring(1).toIntOrNull())?.let { c -> if (c in 32..0xFFFF) c.toChar().toString() else " " } ?: " " else named[k] ?: m.value } }
        return bare(t).replace('\u00A0', ' ').replace(dash, " - ").lines().map { it.trim().replace(Regex("[ \\t]+"), " ") }.fold(ArrayList<String>()) { l, x -> if (x.isNotEmpty() || l.lastOrNull()?.isNotEmpty() == true) l += x; l }.joinToString("\n").trim()
    }

    /** « RER A- Travaux » : un tiret de titre, collé d'un seul côté. */
    private val dash = Regex("(?<=[\\p{L}\\d])- (?=\\p{Lu})| -(?=\\p{Lu}\\p{Ll})")

    /** « Nation (Paris) » → « Nation », « Paris ». */
    fun town(s: String?): Pair<String, String> { val m = Regex("^(.*) \\(([^()]*)\\)$").matchEntire(s.orEmpty().trim()); return if (m == null) s.orEmpty().trim() to "" else m.groupValues[1] to m.groupValues[2] }

    /** Ce que le français garde en capitales. */
    private val initials = setOf("sncf", "chu", "chru", "chr", "za", "zi", "zac", "rer", "tgv", "ter", "iut", "cfa", "cpam", "caf", "insa", "ehpad", "edf", "hlm", "rn", "rd", "ii", "iii", "iv", "vi", "vii", "viii", "ix", "xi", "xii", "xiii", "xiv", "xv", "xvi", "xx")
    private fun word(w: String, first: Boolean): String {
        if (w in initials) return w.uppercase(); if (!first && w in small) return w
        // « s.lucia » : une abréviation collée au nom.
        val dot = w.indexOf('.'); if (dot in 1..3 && dot < w.lastIndex) return cap(w.take(dot + 1)) + word(w.drop(dot + 1), true)
        // « l'église », « d'Orves » : la majuscule va au nom, pas à l'article.
        val i = w.indexOf('\''); if (i in 1..2 && i < w.lastIndex) return (if (first) cap(w.take(i)) else w.take(i)) + "'" + cap(w.drop(i + 1)); return cap(w)
    }
    /** « AVENUE DE LA GARE SNCF » → « Avenue de la Gare SNCF ». */
    fun title(s: String) = if (s.any { it.isLowerCase() }) s else s.lowercase().replace("' ", "'").split(' ').mapIndexed { i, w -> w.split('-').mapIndexed { k, p -> word(p, i == 0 && k == 0) }.joinToString("-") }.joinToString(" ")

    // « Hôtel De Ville » : des réseaux mettent une majuscule partout.
    private val linkWords = Regex("(?<=[\\p{L}\\d.] )(?:(?:De|Du|Des|Et|Sur|Sous|Da|Do|Dos|Das)(?!\\p{L})|D'|L'(?=\\p{Lu}))")
    private fun links(s: String) = linkWords.replace(elided.replace(s) { m -> (if (m.groupValues[1].isEmpty()) m.groupValues[2] else m.groupValues[1] + m.groupValues[2].lowercase()) + "'" }) { m -> m.value.lowercase() }
    /** « Villeneuve D Ascq » : l'apostrophe s'est perdue. */
    private val elided = Regex("(^| )([DL]) (?=[AEÉÈIOUYHaeéèiouyh]\\p{L})")
    /** « PR.FILIPA DE LENCASTRE » : l'abréviation colle au mot suivant. */
    private val glued = Regex("(?<=\\p{Lu}{2})\\.(?=\\p{Lu}{2})")
    private val townFirst = Regex("^([\\p{Lu}' .-]{3,}) - (?=.*\\p{Ll})(.+)$")
    /** Le nom d'un arrêt, et sa ville quand elle est écrite avec : « TARBES - Verdun », « PISCINE (HAUTMONT) ». */
    fun stop(raw: String): Pair<String, String> { val s = raw.trim().replace(Regex("\\s+"), " ").replace(glued, ". "); townFirst.matchEntire(s)?.let { return links(title(it.groupValues[2])) to title(it.groupValues[1].trim()) }; val (n, t) = town(s); return links(title(n)) to title(t) }
    /** Un nom dans peu de place : « Boissy-St-Léger », puis « Houilles » plutôt que « Houilles - Car… ». @param most en lettres. */
    fun brief(s: String, most: Int): String { if (s.length <= most) return s; val x = s.replace(saint, "S$1"); return if (x.length <= most) x else x.substringBefore(" - ").takeIf { it.length > 3 } ?: x }
    private val saint = Regex("\\bSain(te?)\\b")
    fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
    fun late(n: Int) = tr("retard $n min", "$n min late")
}
