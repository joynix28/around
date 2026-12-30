// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/**
 * Ce que la personne demande, compris sur le téléphone quand c'est dit simplement : la réponse est alors
 * immédiate, sans clé, et la question ne va nulle part. Au moindre doute, null : une IA fera mieux.
 */
sealed interface Want {
    /** Un trajet, avec ce qu'il faut éviter. */
    class Go(val trip: Phrase, val avoid: Set<Mode>, val lessWalk: Boolean, val localBus: Boolean) : Want
    /** Les prochains passages à un arrêt. @param stop vide : le plus proche. */
    class Next(val stop: String, val line: String?) : Want
    /** L'état d'une ligne. */
    class State(val line: String) : Want

    companion object {
        // Les motifs sont sans accents : la phrase perd les siens avant d'être lue, et se lit pareil sur tous les téléphones.
        private val modes = listOf("bus" to Mode.BUS, "metros?" to Mode.METRO, "rer" to Mode.RER, "trains?" to Mode.TRAIN, "trams?|tramway" to Mode.TRAM)
        private val less = Regex("(?i)[, ]*\\b(?:(?:avec |en )?(?:le )?moins (?:de|possible de) marche|en marchant (?:le )?moins(?: possible)?|sans (?:trop )?marcher|(?:with )?less walking|without walking)\\b")
        /** « sans les grands bus », « bus de quartier seulement », « pas de car ». */
        private val near = Regex("(?i)[, ]*\\b(?:(?:sans|pas de|en evitant|no|without)\\s+(?:prendre\\s+)?(?:(?:les|de|des|un|the|any)\\s+)?(?:(?:grands?|gros|longs?|big|long)\\s+bus(?:es)?|cars?|autocars?|coach(?:es)?)|(?:(?:avec|que|juste|only|with)\\s+)?(?:(?:les?|des|un|the)\\s+)?(?:petits?\\s+bus|bus de quartier|local bus(?:es)?)(?:\\s+(?:seulement|uniquement|only))?)\\b")
        private val polite = Regex("(?i)[, ]*\\b(?:s'il (?:te|vous) plait|stp|svp|please|merci|bonjour|salut|hello|hey)\\b[, ]*")
        private val must = Regex("(?i)\\b(?:dois|doit|devons|faut(?: que je sois)?|need to|have to|must|got to)\\b.*\\b(?:etre|arriver|sois|be|arrive)\\b|\\betre (?:à|a|au|aux) ")
        private val intro = Regex("(?i)^(?:il faut que je (?:sois|aille)|je (?:dois|voudrais|veux|souhaite|peux|vais) (?:etre|arriver|aller|me rendre)|on (?:doit|va|veut)(?: etre| aller)?|comment (?:aller|je vais|on va|me rendre)|(?:donne|trouve|cherche)[- ]moi (?:un|le) (?:trajet|itineraire)|(?:un |le )?(?:trajet|itineraire)(?: pour)?|i (?:need|have|want) to (?:be|go|get)|how (?:do i|to|can i) (?:get|go)|take me|get me)\\s+")
        /** Des mots qui ne sont dans aucun nom d'arrêt : la phrase dit plus que ce que l'on sait lire ici. */
        private val beyond = Regex("(?i)\\b(?:quand|combien|pourquoi|est-ce|quel(?:le)?s?|avec|mais|puis|ensuite|prefere|evite|passe|passer|si je|et je|je|moi|when|why|which|what|but|then|prefer|avoid)\\b")
        private val soon = Regex("(?i)\\b(?:prochains?|prochaines?|quand (?:passe|passent|part|arrive)|a quelle heure (?:passe|part|arrive)|next|when(?:'s| is| does))\\b")
        private val kind = Regex("(?i)\\b(?:trains?|bus|metros?|rer|trams?|transiliens?|departs?|passages?|noctiliens?|departures?|subway)\\b")
        private val named = Regex("(?i)\\b(?:(rer|metro|ligne|line|tram|tramway|bus|transilien|noctilien|train)\\s+(?:ligne\\s+)?([a-z]|\\d{1,4}[a-z]?(?:\\s?bis)?|t\\d{1,2}[ab]?|n\\d{2,3}))\\b|\\b(t\\d{1,2}[ab]?)\\b")
        private val health = Regex("(?i)\\b(?:roule|roulent|fonctionne|marche|trafic|perturb\\p{L}*|etat|problemes?|incidents?|retards?|greve|coupee?|interrompue?|status|traffic|running|disrupt\\p{L}*|delays?|closed|ok)\\b")

        private fun line(m: MatchResult): String = m.groupValues[3].ifEmpty { Words.plain(m.groupValues[1]).let { k -> if (k == "ligne" || k == "line" || k == "train") "" else "$k " } + m.groupValues[2] }.trim()

        fun read(text: String, now: Long): Want? {
            var t = Words.fold(Regex("(?<=\\s)[àÀ](?=\\s)").replace(Tongue.french(text).replace('’', '\''), "@")).trim().replace(polite, " ").replace(Regex("\\s+"), " ").trim(); if (t.length !in 4..160) return null
            // « Quand passe le prochain RER A à Nation ? »
            if (soon.containsMatchIn(t) && kind.containsMatchIn(t)) {
                val l = named.find(t); val rest = (if (l != null) t.removeRange(l.range) else t).trim(' ', '?', '.', '!'); val at = Regex("(?i).*(?:@|\\b(?:a|au|aux|depuis|at|from|station|gare|arret))\\s+(.+)$").matchEntire(rest)?.groupValues?.get(1)?.trim(' ', '?', '.', '!').orEmpty()
                if (at.length > 45 || beyond.containsMatchIn(at)) return null
                if (Regex("(?i)\\b(?:vers|pour|direction|to|towards)\\b").containsMatchIn(rest)) return null
                return Next(at.takeUnless { Words.plain(it) in setOf("moi", "proximite", "cote", "cote de moi", "l arret", "l'arret", "nearby") }.orEmpty(), l?.let(::line)) }
            // « Le RER A roule bien ? »
            if (health.containsMatchIn(t)) { val l = named.find(t); if (l != null && !Regex("(?i)\\b(?:vers|aller|jusqu|to)\\b").containsMatchIn(t) && t.length < 70) return State(line(l)) }
            // Un trajet, moins ce qu'il faut éviter.
            t = t.replace('@', 'à')
            val local = near.containsMatchIn(t); t = t.replace(near, ""); val avoid = HashSet<Mode>(); Regex("(?i)[, ]*\\b(?:sans|no|without|pas de)\\s+(?:prendre\\s+)?(?:(?:le|de|du|the|any)\\s+)?((?:bus|metros?|rer|trains?|trams?|tramway)(?:\\s*(?:,|et|ni|ou|or|and)\\s*(?:(?:le|de)\\s+)?(?:bus|metros?|rer|trains?|trams?|tramway))*)\\b").findAll(t).toList().asReversed().forEach { m -> val w = Words.plain(m.groupValues[1]); for ((r, k) in modes) if (Regex("\\b(?:$r)\\b").containsMatchIn(w)) avoid += k; t = t.removeRange(m.range) }
            if (Mode.BUS in avoid) avoid += Mode.NIGHT; val walk = less.containsMatchIn(t); t = t.replace(less, "").trim(' ', ',', '.', '?', '!'); val due = must.containsMatchIn(t); val cut = intro.replace(t, "")
            val prep = Regex("(?i)^(?:à|a|au|aux|chez|to|at)\\s+"); val bare = cut != t || avoid.isNotEmpty() || walk || local
            val p = (if (prep.containsMatchIn(cut)) Phrase.parse("vers " + prep.replace(cut, ""), now) else Phrase.parse(cut, now) ?: if (bare) Phrase.parse("vers $cut", now) else null) ?: return null
            if (listOfNotNull(p.from, p.to).any { it.length > 45 || beyond.containsMatchIn(it) }) return null
            return Go(Phrase(p.from, p.to, p.at, p.arrive || due && p.at != null), avoid, walk, local)
        }
    }
}
