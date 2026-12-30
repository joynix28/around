// SPDX-License-Identifier: MIT
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import java.io.File

/** De vraies réponses, prises une fois puis relues : les images montrent ce que l'application montrera, sans user le quota. */
object Real {
    private val dir = File(System.getenv("ECHANTILLONS") ?: "build/echantillons").apply { mkdirs() }
    val open by lazy { OpenData { res("donnees/$it") } }
    /** Les clés du fichier nommé par PRIVE, hors du dépôt : le texte peut avoir n'importe quelle forme. */
    val keys: List<Key> by lazy { System.getenv("PRIVE")?.let { f -> Services.find(File(f).readText()).mapIndexed { i, h -> Key("k$i", h.service.id, h.secret) } }.orEmpty() }
    val repo by lazy { Http.carrier = kept; Repo(open, { keys }, null) }
    /** L'instant des réponses gardées : les écrans sont dessinés à cette heure-là. */
    val now: Long by lazy { File(dir, "instant").let { f -> if (!f.exists()) f.writeText(System.currentTimeMillis().toString()); f.readText().trim().toLong() } }

    private val kept: suspend (String, Map<String, String>, String?) -> Pair<Int, String> = { url, h, b ->
        val f = File(dir, (url.replace(Regex("datetime=[^&]*|time=[^&]*|startTime=[^&]*|endTime=[^&]*"), "") + b.orEmpty()).hashCode().toUInt().toString(16) + ".txt")
        if (f.exists()) 200 to f.readText() else curl(url, h, b).also { (c, t) -> if (c == 200) f.writeText(t); println("  réseau $c ${url.take(110)}") }
    }
    fun stop(z: String) = open.stops.place(open.stops.find(z)!!)
    val houilles by lazy { stop("64741") }; val nation by lazy { stop("71673") }; val republique by lazy { stop("71311") }
    fun table(p: Place) = runBlocking { repo.departures(p) }
    val traffic by lazy { runBlocking { runCatching { repo.traffic() }.getOrElse { Prim.Traffic(now, emptyMap()) } } }
    val line by lazy { Book["C01739"]!! }
    // Sans clé officielle, ces écrans se dessinent quand même, avec ce que le service ouvert sait.
    fun ways(l: String) = runBlocking { runCatching { repo.nav.ways(l, now).map { it.toward to it.calls } }.getOrDefault(emptyList()) }
    fun runs(l: String) = runBlocking { runCatching { repo.runs(l) }.getOrDefault(emptyList()) }
    fun vehicles(l: String) = runBlocking { runCatching { repo.vehicles(l) }.getOrDefault(emptyList()) }
    private fun trip(a: Place, b: Place): Found { val at = Times.day(now).plusDays(1).atTime(9, 0).atZone(PARIS).toInstant().toEpochMilli(); return runBlocking { runCatching { repo.plan(a, b, Wishes(at = at)) }.getOrElse { println(it); throw it } } }
    /** Un trajet du lendemain matin : à toute heure du jour ou de la nuit, il a des trains à montrer. */
    val found by lazy { trip(houilles, nation) }
    /** Le même, porte à porte, pour les écrans qui montrent la marche. */
    val door by lazy { trip(Place("Mairie de Houilles", "Houilles", 48.92270, 2.18870, Kind.POI), Place("Place de la Nation", "Paris", 48.84840, 2.39590, Kind.ADDRESS)) }
    // --- Les images du README : une vraie matinée, de vrais horaires, dans des lieux que tout le monde connaît.
    /** Demain à huit heures et demie : l'heure où l'on se sert de l'application. */
    val rush: Long by lazy { Times.day(now).let { if (now.paris().hour >= 8) it.plusDays(1) else it }.atTime(8, 30).atZone(PARIS).toInstant().toEpochMilli() }
    fun morning(a: Place, b: Place, w: Wishes = Wishes()): Found = runBlocking { repo.plan(a, b, w.copy(at = rush)) }
    fun board(p: Place): Table = runBlocking { Table(io.github.joynix28.idfmium.net.Open.departures(p, at = rush).filter { it.time >= rush }.sortedBy { it.time }, Source.OPEN, rush - 8_000) }
    /** Porte à porte, avec le chemin à pied rue par rue. */
    val story: Journey by lazy { val a = Place("Place des Vosges", "Paris", 48.85472, 2.36553, Kind.POI); val b = Place("Arc de Triomphe", "Paris", 48.87379, 2.29504, Kind.POI)
        val j = morning(a, b).options.map { it.first }.filter { it.rides.size == 1 && it.rides[0].line!!.id == "C01371" }.minBy { it.walk }
        runBlocking { j.copy(legs = j.legs.map { l -> if (l.ride || l.meters < 60) l else runCatching { io.github.joynix28.idfmium.net.Places.walk(l.from.pt, l.to.pt, l.to.name, Pace.NORMAL, l.start) }.getOrNull()?.let { l.copy(path = it.path, steps = it.steps, meters = it.meters) } ?: l }) } }
    /** Un moment avant ce départ. */
    val then by lazy { found.options.first().first.start - 9 * 60_000 }
}
