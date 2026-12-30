// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/**
 * Ce que la SNCF écrit sur chaque train : pourquoi il est en retard, où monter quand un quai est trop court ou quand la
 * rame se coupe en deux, lequel prendre à la place d'un train supprimé. Son flux ouvert, sans clé (transport.data.gouv.fr).
 * Chaque message y est écrit en plusieurs langues : on prend celle de l'application, sinon le français.
 */
object Sncf {
    private const val URL = "https://proxy.transport.data.gouv.fr/resource/sncf-siri-lite-situation-exchange"
    private const val TAG = "sncf:"

    /** @param french le même message en français, pour le comprendre. */
    class Note(val id: String, val trains: Set<String>, val from: Long, val to: Long, val title: String, val text: String, val french: String)

    @Volatile private var kept: Map<String, List<Note>> = emptyMap(); @Volatile private var asked = 0L; @Volatile private var good = 0L; @Volatile private var job: Job? = null; private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Les messages du moment, train par train, relus toutes les trois minutes tant qu'un train français est à l'écran. On ne les attend pas plus de [wait] millisecondes : ils serviront au passage suivant. */
    suspend fun load(wait: Long = 1_500): Map<String, List<Note>> { val now = System.currentTimeMillis()
        if (now - asked > if (Http.metered()) 420_000 else 180_000) { asked = now; job = work.launch { attempt { read(Http.bytes(URL, timeout = 15_000), Lang.code) }.onSuccess { l -> kept = HashMap<String, MutableList<Note>>().also { m -> for (n in l) for (t in n.trains) m.getOrPut(t) { ArrayList(1) } += n }; good = System.currentTimeMillis() } } }
        job?.let { withTimeoutOrNull(wait) { it.join() } }; return if (now - good > 1_800_000 && good > 0) emptyMap() else kept }

    fun read(b: ByteArray, lang: String): List<Note> { val out = ArrayList<Note>()
        val h = object : DefaultHandler() { val text = StringBuilder(); var id = ""; var live = true; var trains = HashSet<String>(); var from = Long.MAX_VALUE; var to = 0L; var said = HashMap<String, String>(); var where = ""
            override fun resolveEntity(a: String?, b: String?) = InputSource(java.io.StringReader(""))
            override fun characters(c: CharArray, s: Int, n: Int) { text.append(c, s, n) }
            override fun startElement(u: String?, l: String?, q: String, a: Attributes?) { text.setLength(0); where = a?.getValue("xml:lang")?.lowercase().orEmpty(); if (q.substringAfterLast(':') == "PtSituationElement") { id = ""; live = true; trains = HashSet(); from = Long.MAX_VALUE; to = 0; said = HashMap() } }
            override fun endElement(u: String?, l: String?, q: String) { val t = text.toString(); text.setLength(0)
                when (val n = q.substringAfterLast(':')) { "SituationNumber" -> id = t.trim(); "Progress" -> live = t.trim() != "closed"; "TrainNumberRef" -> trains += t.trim().substringBefore('/'); "StartTime" -> Times.iso(t.trim())?.let { from = minOf(from, it) }; "EndTime" -> Times.iso(t.trim())?.let { to = maxOf(to, it) }
                    "Summary", "Description", "Detail" -> if (where == lang || where == "fr") said["$where.$n"] = clean(t)
                    "PtSituationElement" -> if (live && trains.isNotEmpty() && to > 0) note()?.takeUnless(::idle)?.let { out += it } } }
            fun of(w: String) = listOf("Summary", "Description", "Detail").map { said["$w.$it"].orEmpty() }
            fun note(): Note? { val french = of("fr"); val mine = of(lang).takeIf { it.any(String::isNotEmpty) } ?: french; val body = mine[2].ifEmpty { mine[1] }.ifEmpty { mine[0] }; if (body.isEmpty()) return null
                return Note(id, trains, from, to, title(mine[0], mine[1], body).let { t -> if (mine == french) t else t.replace(" : ", ": ") }, body, french.joinToString(". ")) } }
        javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(b.inputStream(), h); return out }

    /** Des travaux annoncés pour un autre mois, un conseil de voyage : rien sur ce train-là. */
    private fun idle(n: Note): Boolean { val x = n.french.lowercase(); return "bagages" in x && "oublie" in x || ("travaux" in x || "opérations programmées" in x) && ("prévu" in x || "programmé" in x) && "en cours" !in x }

    private val tags = Regex("<[^>]*>"); private val names = Regex("&(nbsp|amp|lt|gt|quot|#39|rsquo);"); private val odd = Regex("[\\p{So}\\p{Cn}\\p{Cs}\\uFE0F]"); private val gaps = Regex("[\\s\\u00a0]+"); private val hole = Regex(" (?=[.,])")
    /** Une gare criée en majuscules. */ private val loud = Regex("(?<![\\p{L}\\d])\\p{Lu}[\\p{Lu}'’]{3,}(?:[ -]\\p{Lu}[\\p{Lu}'’]*)*(?![\\p{L}\\d])"); private val marks = setOf("SNCF", "INOUI", "OUIGO", "REMI", "CONNECT", "SNCF CONNECT", "REGIO", "TRAIN", "TERZOU", "INFO")
    private fun clean(s: String) = s.replace(names) { when (it.groupValues[1]) { "nbsp" -> " "; "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; else -> "'" } }.replace(tags, " ").replace(odd, "").replace(gaps, " ").replace(hole, "").replace(loud) { if (it.value in marks) it.value else Words.title(it.value) }.trim(' ', ':', '-')
    private val cause = Regex("(?:Cause|Motif|Motivo|Causa|Grund|Ursache|Oorzaak|Reden|Reason)\\s*:\\s*([^.]{6,140}?)(?=\\.| Pour |$)"); private val empty = Regex("info|données supplémentaires|Weitere|Mehr|More|Más|Maggiori|Meer|Plus de", RegexOption.IGNORE_CASE)
    /** Une ligne qui dit l'essentiel. « Plus d'information » n'apprend rien : la première phrase du message, ou la cause, prend sa place. */
    private fun title(summary: String, short: String, body: String): String = say(summary, short, body).replace(polite, "")
    private val polite = Regex("(?<=: )nous vous informons que |^Nous vous informons que ")
    private fun say(summary: String, short: String, body: String): String { val why = cause.find(body)?.groupValues?.get(1)?.trim() ?: cause.find(short)?.groupValues?.get(1)?.trim(); val first = body.substringBefore(". ").removeSuffix(".").let { if (it.length > 150) it.take(147).substringBeforeLast(' ') + "…" else it }
        val head = summary.removeSuffix(".").let { if (it.length > 8 && it == it.uppercase()) Words.cap(it.lowercase()) else it }
        return when { why != null && head.isNotEmpty() && !(empty.containsMatchIn(head) && head.length < 40) -> "$head : $why"; why != null -> Words.cap(why); head.length < 6 || empty.containsMatchIn(head) && head.length < 40 -> first; head.length < 24 && first.length > head.length -> "$head : " + first.replaceFirstChar { it.lowercase() }; else -> head } }

    /** Un train numéroté, en France : la SNCF peut en parler. */
    fun mine(l: Leg) = l.ride && l.mode.heavy && number(l.mission) != null && l.from.lat in 41.2..51.3 && l.from.lon in -5.4..9.8
    private fun number(s: String) = s.substringBefore('/').takeIf { it.length in 3..6 && it.all(Char::isDigit) }
    private val dated = Regex("\\bdu (\\d{1,2})/(\\d{1,2})\\b")
    /** Les messages d'un train, le jour où il roule. Le même train de demain peut avoir le sien. */
    fun about(mission: String, at: Long, all: Map<String, List<Note>>): List<Note> { val d = Times.day(at, null); return all[number(mission) ?: return emptyList()].orEmpty().filter { n -> at >= n.from - 7_200_000 && at <= n.to + 7_200_000 && dated.findAll(n.french).toList().let { l -> l.isEmpty() || l.any { it.groupValues[1].toInt() == d.dayOfMonth && it.groupValues[2].toInt() == d.monthValue } } } }
    fun alert(n: Note): Alert = Alert(TAG + n.id, n.title, if (n.text == n.title) "" else n.text, when { "supprim" in n.french || "retard" in n.french || "ause :" in n.french || "perturb" in n.french || "ralenti" in n.french -> Level.DISTURBED; "travaux" in n.french.lowercase() -> Level.WORKS; else -> Level.INFO }, listOf(listOf(n.from, n.to)), updated = n.from)

    /** Un train, avec ce que la SNCF en dit : ses messages, et la voiture où monter quand elle le précise. */
    fun tell(l: Leg, all: Map<String, List<Note>>): Leg { if (!mine(l)) return l; val n = about(l.mission, l.planStart, all); val old = l.alerts.filterNot { it.id.startsWith(TAG) }; return if (n.isEmpty()) { if (old.size == l.alerts.size) l else l.copy(alerts = old) } else l.copy(alerts = n.map(::alert) + old, board = seat(l, n) ?: l.board) }

    private fun saint(s: String) = Words.plain(s).replace(Regex("\\bste\\b"), "sainte").replace(Regex("\\bst\\b"), "saint")
    /** « Montez à l'avant pour Miramas » : le quai est trop court. « La rame du 859273 est en queue » : le train se coupe en deux. « Queue fermée » : personne n'y monte. */
    fun seat(l: Leg, notes: List<Note>): Board? { val to = " ${saint(l.to.name)} "; val me = number(l.mission)
        for (n in notes) for (s in n.french.split(". ")) { val x = s.lowercase().replace('’', '\''); if ("fermée" in x && ("arrière" in x || "queue" in x)) return Board(zone = Board.Zone.FRONT, goal = tr("l'arrière de ce train est fermé", "the back of this train is closed"))
            val front = "à l'avant" in x || "vers l'avant" in x || "en tête" in x; val back = "en queue" in x || "à l'arrière" in x || "vers l'arrière" in x; if (front == back) continue; val zone = if (front) Board.Zone.FRONT else Board.Zone.BACK
            if (me != null && me in s && "rame" in x) return Board(zone = zone, goal = tr("cette partie du train va à ", "this part of the train goes to ") + l.toward)
            if (to in " ${saint(n.french)} ") return Board(zone = zone, goal = tr("pour descendre à ", "to get off at ") + l.to.name) }
        return null }
}
