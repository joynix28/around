// SPDX-License-Identifier: MIT
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.io.File

fun res(n: String) = object {}.javaClass.getResourceAsStream("/$n")!!.bufferedReader().readLines().asSequence()

/** Les essais passent par curl, l'outil de tous les jours pour interroger une API. La clé lui est donnée hors de sa ligne de commande. */
val curl: suspend (String, Map<String, String>, String?) -> Pair<Int, String> = { url, headers, body ->
    val p = ProcessBuilder("curl", "-s", "-L", "--proto-redir", "=https", "-m", "40", "--compressed", "-w", "\n%{http_code}", "-K", "-").redirectErrorStream(false).start()
    fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    p.outputStream.bufferedWriter().use { w -> w.write("url = \"${esc(url)}\"\n"); headers.forEach { (k, v) -> w.write("header = \"${esc("$k: $v")}\"\n") }; if (headers.keys.none { it == "User-Agent" }) w.write("user-agent = \"IDFMium/essais (+https://github.com/joynix28/idfmium)\"\n"); if (body != null) { if ("Content-Type" !in headers) w.write("header = \"Content-Type: application/json\"\n"); w.write("data-binary = \"${esc(body)}\"\n") } }
    val raw = p.inputStream.readBytes(); val out = String(raw, if ("situation-exchange" in url || Direct.table().any { url.startsWith(it.url.substringBefore("{")) && !it.kind.single } || Local.table().any { it.live == url }) Charsets.ISO_8859_1 else Charsets.UTF_8); p.waitFor(); val i = out.lastIndexOf('\n'); (out.substring(i + 1).trim().toIntOrNull() ?: 0) to out.substring(0, i.coerceAtLeast(0))
}

/** Ce que l'application sait des réseaux, branché comme à son démarrage. */
private fun plug() = Cover { res("donnees/$it") }.also { c -> Lands.read = { res("monde/$it") }; Direct.table = { c.direct }; Open.doubles = { c.doubles }; Open.named = { c.name(it) } }
/** Sans aucune clé, comme une version publique qui vient d'être installée. */
fun bare() = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null) { cities }
val cities by lazy { io.github.joynix28.idfmium.data.Towns(res("monde/communes.tsv"), io.github.joynix28.idfmium.data.Cover { res("donnees/$it") }.cities) }

/** Des villes où essayer : d'où l'on part, où l'on va. */
private val TOWNS = listOf(
    Triple("Montpellier", Pt(43.6045, 3.8806), Pt(43.6370, 3.8490)), Triple("Clermont-Ferrand", Pt(45.7772, 3.0820), Pt(45.7790, 3.1000)), Triple("Saint-Étienne", Pt(45.4397, 4.3872), Pt(45.4433, 4.3995)),
    Triple("Le Mans", Pt(48.0061, 0.1996), Pt(47.9955, 0.1920)), Triple("Grenoble", Pt(45.1907, 5.7147), Pt(45.1930, 5.7680)), Triple("Bordeaux", Pt(44.8448, -0.5741), Pt(44.8257, -0.5567)),
    Triple("Marseille", Pt(43.2954, 5.3746), Pt(43.3026, 5.3806)), Triple("Niort", Pt(46.3230, -0.4590), Pt(46.3180, -0.4890)), Triple("Menton", Pt(43.7747, 7.4975), Pt(43.7900, 7.4900)),
    Triple("Auxerre", Pt(47.7980, 3.5700), Pt(47.8020, 3.5850)), Triple("Lille", Pt(50.6365, 3.0635), Pt(50.6240, 3.1290)), Triple("Lisbonne trains", Pt(38.7440, -9.1580), Pt(38.7990, -9.3860)),
    Triple("Cascais", Pt(38.7004, -9.4180), Pt(38.7260, -9.4010)), Triple("Funchal", Pt(32.6480, -16.9080), Pt(32.6560, -16.9400)), Triple("Chaves", Pt(41.7400, -7.4700), Pt(41.7550, -7.4600)),
    Triple("Porto", Pt(41.1496, -8.6110), Pt(41.1579, -8.6750)), Triple("Porto Boavista", Pt(41.1579, -8.6291), Pt(41.1409, -8.6410)), Triple("Coimbra", Pt(40.2090, -8.4290), Pt(40.1870, -8.4160)),
    Triple("Aveiro", Pt(40.6430, -8.6410), Pt(40.6300, -8.6570)), Triple("Leiria", Pt(39.7440, -8.8070), Pt(39.7370, -8.8210)), Triple("Guimarães", Pt(41.4425, -8.2918), Pt(41.4530, -8.2870)),
    Triple("Barcelos", Pt(41.5317, -8.6151), Pt(41.5370, -8.6270)), Triple("Famalicão", Pt(41.4076, -8.5198), Pt(41.3430, -8.4770)), Triple("Bragance", Pt(41.8080, -6.7600), Pt(41.4850, -7.1820)),
    Triple("Courchevel", Pt(45.4150, 6.6340), Pt(45.4300, 6.6280)), Triple("Cahors", Pt(44.4475, 1.4410), Pt(44.4560, 1.4330)), Triple("Morlaix", Pt(48.5775, -3.8300), Pt(48.5880, -3.8290)),
    Triple("Bastia", Pt(42.7000, 9.4530), Pt(43.3050, 5.3650)), Triple("Antibes", Pt(43.5860, 7.1190), Pt(43.6160, 7.0560)), Triple("Paris", Pt(48.8676, 2.3636), Pt(48.8322, 2.3561)),
    Triple("Paris bus", Pt(48.8606, 2.3376), Pt(48.8462, 2.3717)), Triple("Houilles", Pt(48.9225, 2.1890), Pt(48.8484, 2.3959)), Triple("Lisbonne", Pt(38.7139, -9.1394), Pt(38.6970, -9.2030)),
    Triple("Zurich", Pt(47.3779, 8.5403), Pt(47.4108, 8.5441)))
/** Celles demandées sur la ligne de commande, sinon toutes celles de cet essai. */
private fun towns(a: Array<String>, vararg all: String) = a.drop(1).let { l -> TOWNS.filter { (n) -> if (l.isEmpty()) n in all else l.any { n.startsWith(it) } } }
/** Ce que la recherche trouve pour ces mots, et le premier. */
private suspend fun Repo.find(x: String, near: Pt? = null): Place? { var h: Repo.Hits? = null; search(x, near, emptyList()).collect { h = it }; println("  « $x » → " + (h!!.stops.take(4) + h!!.places.take(3)).joinToString(" | ") { p -> "${p.name} (${p.detail}) ${p.modes.joinToString("/")} ${p.clock ?: ""} ${p.id?.take(26)}" }); return h!!.stops.firstOrNull() ?: h!!.places.firstOrNull() }

/** Interroge les vrais services avec les clés de PRIVE (un fichier cles.json hors du dépôt), et montre ce qui revient. */
fun main(a: Array<String>) = runBlocking {
    Lang.forced = "fr"; Http.version = "essais"; Http.carrier = curl
    val t0 = System.nanoTime(); Book.load(res("donnees/lignes.tsv")); val idx = StopIndex(res("donnees/arrets.tsv")); val st = Stations(res("donnees/gares.tsv")); val rails = Rails(res("donnees/rails.tsv")); println("données lues en ${(System.nanoTime() - t0) / 1_000_000} ms, ${idx.rows.size} arrêts, ${Book.lines.size} lignes")
    val me = Pt(48.9197, 2.1856)
    for (q in listOf("houilles", "houille cariere", "nation", "gare de houilles", "chatlet", "bone nouvelle", "saint lazar", "st germain", "la def", "nanntere", "96", "montparnase", "gare de lyon", "cdg", "versaille chantier", "republique")) {
        val t = System.nanoTime(); val r = idx.search(q, me, 5); val ms = (System.nanoTime() - t) / 1_000_000
        println("« $q » ($ms ms) → " + r.joinToString(" | ") { h -> "${h.row.name} (${h.row.town}) ${"%.2f".format(h.score)} [${idx.lines(h.row).take(4).joinToString(",") { it.name }}]" })
    }
    for (q in listOf("rer a", "ligne j", "96", "t3a", "m14", "noctilien 151", "metro 3bis")) println("ligne « $q » → " + Book.search(q).joinToString { "${it.mode} ${it.name}" })
    for (q in listOf("nantes", "lyon part dieu", "rouen")) println("gare « $q » → " + st.search(q).joinToString { "${it.first.name} ${"%.2f".format(it.second)}" })
    if ("trajets" in a) {
        val repo = Repo(OpenData { res("donnees/$it") }, { Real.keys }, null); val now = System.currentTimeMillis()
        fun show(j: Journey) = println("     ${Times.hm(j.start)} → ${Times.hm(j.end)} ${Times.span(j.minutes)} marche ${j.walk} min, ${j.source} : " + j.legs.joinToString(" › ") { l -> if (l.ride) "${l.line!!.name}[${Times.hm(l.start)}-${Times.hm(l.end)}${if (l.live) " direct" else ""}${if (l.late != 0) " ${l.late} min" else ""} ${l.toward} ${l.mission} voie ${l.from.platform} tracé ${l.path.size} ${l.board?.let { b -> "${b.words()} ${b.car}/${b.of}" } ?: ""} ${l.exit?.words() ?: ""}]" else "${l.minutes} min à pied" })
        suspend fun go(a: Place, b: Place, w: Wishes) { println("== ${a.name} → ${b.name}"); val t = System.nanoTime(); attempt { repo.plan(a, b, w) }.onSuccess { f -> println("   ${(System.nanoTime() - t) / 1_000_000} ms, ${f.sources}, ${f.why}"); f.options.forEach { o -> println("   • ${o.tags} ensuite ${o.journeys.drop(1).map { Times.hm(it.start) }}"); show(o.first) } }.onFailure { println("   ERREUR ${it.say}") } }
        val s = repo.open.stops; fun st(z: String) = s.place(s.find(z)!!)
        go(st("64741"), st("71673"), Wishes()); go(st("64741"), Place("12 Rue de la Paix", "Paris", 48.8692, 2.3312, Kind.ADDRESS), Wishes()); go(Place("Nantes", "", 47.2173, -1.5421, Kind.ADDRESS), st("71370"), Wishes(at = now + 40_000_000))
        println("quotas : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    // Où monter, sur de vrais trajets en train : ce que l'application conseille, et par qui.
    if ("monter" in a) { val repo = bare(); val l = listOf("Versailles Chantiers" to Pt(48.7957, 2.1357) to ("Montparnasse" to Pt(48.8412, 2.3208)), "Gisors" to Pt(49.2836, 1.7850) to ("place de Budapest" to Pt(48.8780, 2.3270)), "Pontoise" to Pt(49.0466, 2.0959) to ("cour de Rome" to Pt(48.8757, 2.3255)), "Argenteuil" to Pt(48.9468, 2.2575) to ("rue Saint-Lazare" to Pt(48.8760, 2.3290)), "Sarcelles" to Pt(49.0010, 2.3830) to ("rue de Dunkerque" to Pt(48.8800, 2.3551)), "Chelles" to Pt(48.8744, 2.5830) to ("rue de Metz" to Pt(48.8712, 2.3560)), "Meaux" to Pt(48.9560, 2.8740) to ("place du 11 novembre" to Pt(48.8765, 2.3585)), "Melun" to Pt(48.5275, 2.6550) to ("rue de Lyon" to Pt(48.8462, 2.3720)), "Étampes" to Pt(48.4365, 2.1590) to ("quai d'Austerlitz" to Pt(48.8420, 2.3690)), "Paris Nord" to Pt(48.8809, 2.3553) to ("Ermont centre" to Pt(48.9885, 2.2600)), "Paris Saint-Lazare" to Pt(48.8763, 2.3253) to ("Bois-Colombes centre" to Pt(48.9155, 2.2720)), "Paris Est" to Pt(48.8768, 2.3592) to ("Noisy-le-Sec centre" to Pt(48.8920, 2.4550)), "Paris Lyon" to Pt(48.8443, 2.3743) to ("Villeneuve centre" to Pt(48.7440, 2.4490)), "Paris Montparnasse" to Pt(48.8412, 2.3208) to ("Rambouillet château" to Pt(48.6460, 1.8190)), "Paris Austerlitz" to Pt(48.8420, 2.3650) to ("Juvisy centre" to Pt(48.6890, 2.3780)), "Bastille" to Pt(48.8530, 2.3690) to ("Pantin canal" to Pt(48.8930, 2.4030)),
            "Arras" to Pt(50.2867, 2.7816) to ("Lille Grand-Place" to Pt(50.6370, 3.0630)), "Aubagne" to Pt(43.2927, 5.5660) to ("Marseille Belsunce" to Pt(43.2990, 5.3760)), "Villefranche-sur-Saône" to Pt(45.9845, 4.7205) to ("Lyon Bellecour" to Pt(45.7578, 4.8320)), "Saint-Malo" to Pt(48.6470, -2.0040) to ("Rennes place de Bretagne" to Pt(48.1090, -1.6840)), "Muret" to Pt(43.4640, 1.3330) to ("Toulouse Bonnefoy" to Pt(43.6220, 1.4560)))
        for ((f, t) in l) { val r = attempt { repo.plan(Place(f.first, "", f.second.lat, f.second.lon, Kind.ADDRESS), Place(t.first, "", t.second.lat, t.second.lon, Kind.ADDRESS), Wishes()) }; println("== ${f.first} → ${t.first} ${r.exceptionOrNull() ?: ""}"); val seen = HashSet<String>()
            for (o in r.getOrNull()?.options.orEmpty()) for (x in o.first.rides) if (x.mode.heavy && seen.add(x.line!!.name + x.to.name + x.board?.zone + x.to.platform)) println("     ${x.line!!.name.padEnd(5)} ${x.from.name.take(24)} → ${x.to.name.take(28)} quai ${x.to.quay} voie ${x.to.platform} long ${x.long} : " + (x.board?.let { b -> b.words() + (if (b.of > 0) " (voiture ${b.car} sur ${b.of}, RATP)" else "") + ", " + b.goal } ?: "rien")) }; return@runBlocking }
    if ("lignes" in a) {
        // Le trafic, les parcours et les véhicules, sans aucune clé.
        val repo = bare(); val now = System.currentTimeMillis(); var t0 = System.nanoTime(); fun ms() = ((System.nanoTime() - t0) / 1_000_000).also { t0 = System.nanoTime() }
        val t = repo.traffic(); println("trafic en ${ms()} ms, ${t.by.size} lignes entendues ; muettes : " + Book.famous.filter { it.id !in t.by }.joinToString { it.name })
        for (l in Book.famous) t.by[l.id].orEmpty().filter { it.active(now) }.take(3).forEach { println("  ${l.name.padEnd(4)} ${it.level} ${if (it.whole) "ligne" else "arrêts"} ${it.title.take(110)}") }
        for (n in listOf("C01371", "C01742", "C01391", "C01127")) { val l = Book[n]!!; ms(); val w = runCatching { repo.ways(l) }.getOrElse { println("  ${l.name} : $it"); emptyList() }; println("${l.words()} : parcours en ${ms()} ms " + w.joinToString { "${it.first} (${it.second.size})" })
            val s = repo.open.stops.on(l); val at = now.paris().toLocalDate().atTime(8, 30).atZone(PARIS).toInstant().toEpochMilli(); val (z, fine) = repo.mesh(l); ms()
            val h = runCatching { Open.hops(Pt(s.minOf { it.lat }.toDouble(), s.minOf { it.lon }.toDouble()), Pt(s.maxOf { it.lat }.toDouble(), s.maxOf { it.lon }.toDouble()), z, at, fine) }.getOrElse { println("  $it"); emptyList() }; val mine = h.filter { it.line.id == l.id }; println("   véhicules à 8 h 30 en ${ms()} ms : ${mine.mapNotNull { it.at(at) }.distinctBy { it.id }.size} de la ligne, ${h.size} en tout") }
        println(repo.traffic(only = listOf(Book["C01127"]!!)).by.mapValues { it.value.map { a -> a.title.take(80) } }); return@runBlocking
    }
    if ("direct" in a) {
        // Le temps réel lu chez les réseaux que Transitous ne relaie pas : combien de passages en direct, sans doublon, et des trajets.
        val cover = plug(); val repo = bare(); val now = System.currentTimeMillis()
        println("${cover.direct.size} sources")
        for ((n, p, q) in towns(a, "Montpellier", "Clermont-Ferrand", "Saint-Étienne", "Le Mans", "Grenoble", "Bordeaux", "Marseille", "Niort", "Menton", "Auxerre", "Lille", "Lisbonne trains", "Cascais", "Funchal", "Chaves")) { val x = Place(n, "", p.lat, p.lon, Kind.ADDRESS); val t = System.nanoTime()
            attempt { Open.departures(x, 350) }.onSuccess { d -> val road = d.filter { !it.line.mode.heavy }; println("== $n : ${d.size} passages en ${(System.nanoTime() - t) / 1_000_000} ms, ${road.count { it.live }}/${road.size} en direct (bus, trams, métros), premiers : " + road.sortedBy { it.time }.take(7).joinToString(" | ") { "${it.line.name} ${it.toward.take(18)} ${it.hm}${if (it.live) " direct ${it.late}" else ""}" })
                val g = road.groupBy { Triple(it.line.name, it.toward, it.time / 60_000) }.count { it.value.size > 1 }; val f = road.groupBy { it.line.name }.filter { (_, v) -> v.map { it.line.id.substringBefore('_') }.distinct().size > 1 }.keys; println("     minutes en double $g, lignes de deux sources : $f")
                road.firstOrNull { it.live && it.trip != null }?.let { v -> attempt { Open.run(v.trip!!, p, v.plan ?: v.time) }.onSuccess { r -> println("     course ${r?.line?.name} direct=${r?.live} " + r?.calls.orEmpty().drop(r?.next?.coerceAtLeast(0) ?: 0).take(4).joinToString { c -> "${c.name.take(16)} ${Times.hm(c.dep ?: c.arr ?: 0)} (prévu ${Times.hm(c.depPlan ?: c.arrPlan ?: 0)})" }) }.onFailure { println("     course ERREUR $it") } }
            }.onFailure { println("== $n ERREUR $it") }
            attempt { Open.plan(x, Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes()) }.onSuccess { l -> println("     trajets : " + l.take(4).joinToString(" | ") { j -> "${Times.hm(j.start)}→${Times.hm(j.end)}${if (j.broken) " CASSÉ" else ""} " + j.rides.joinToString("+") { "${it.line!!.name}${if (it.live) "*" else ""}" } }) }.onFailure { println("     trajets ERREUR $it") }
            attempt { Open.around(p, 400) }.onSuccess { l -> println("     autour : " + l.take(4).joinToString(" | ") { s -> "${s.place.name.take(20)} ${s.departures.count { it.live }}/${s.departures.size}" }) }.onFailure { println("     autour ERREUR $it") }
        }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    val known = plug()
    val shipped = Local.entries(res("donnees/carnets.tsv")); Local.table = { shipped }; Local.load = { e -> java.io.File("../../donnees/carnets/${e.file}.gz").readBytes() }
    if ("carnet" in a) {
        // Les réseaux que le téléphone lit lui-même : ce qui passe, où l'on va, la course, la fiche, les lignes, la recherche.
        Direct.table = { emptyList() }
        for ((n, p, q) in towns(a, "Porto", "Porto Boavista", "Coimbra", "Aveiro", "Leiria", "Guimarães", "Barcelos", "Famalicão", "Bragance", "Courchevel", "Cahors", "Morlaix", "Bastia", "Antibes")) { val now = System.currentTimeMillis(); var t = System.nanoTime(); fun ms() = ((System.nanoTime() - t) / 1_000_000).also { t = System.nanoTime() }
            val d = Local.departures(p, 400, now, 90); println("== $n : ${d.size} passages en ${ms()} ms (lecture comprise)"); val e = Open.departures(Place(n, "", p.lat, p.lon, Kind.ADDRESS), 400); println("   avec Transitous ${e.size} en ${ms()} ms : " + e.filter { it.line.id.startsWith("carnet") }.take(6).joinToString(" | ") { "${it.line.name} → ${it.toward.take(20)} ${it.hm}" })
            val j = Local.plan(p, q, now, false, 1380.0, 1.15, 3).mapNotNull { Open.journey(it, null, null) }; println("   trajets en ${ms()} ms :"); for (x in j) println("     ${x.leaves} → ${x.reaches} ${x.minutes} min : " + x.legs.joinToString(" › ") { l -> if (l.ride) "${l.line!!.name} ${l.from.name.take(16)} ${l.leaves} › ${l.to.name.take(16)} ${l.reaches} (${l.hops} arrêts, ${l.path.size} pts)" else "${l.minutes}' à pied ${l.meters} m" })
            val b = Local.plan(p, q, now + 4 * 3_600_000, true, 1380.0, 1.15, 3).mapNotNull { Open.journey(it, null, null) }; println("   arriver avant ${Times.hm(now + 4 * 3_600_000)}, en ${ms()} ms : " + b.joinToString(" | ") { "${it.leaves}→${it.reaches} " + it.rides.joinToString("+") { r -> r.line!!.name } })
            d.firstOrNull()?.let { x -> val r = Open.run(x.str("tripId")!!, p); println("   course ${r?.line?.name} ${r?.toward} ${r?.calls?.size} arrêts, tracé ${r?.path?.size} points : " + r?.calls?.take(3)?.joinToString { c -> "${c.name} ${Times.hm(c.dep ?: 0, c.clock)}" }); val s = Open.sheet(x["place"].str("stopId")!!, p, java.time.LocalDate.now(), "Europe/Lisbon"); println("   fiche du quai : ${s.size} passages, de ${s.firstOrNull()?.hm} à ${s.lastOrNull()?.hm}") }
            val road = e.filter { it.line.id.startsWith("carnet") }; println("   en direct ${road.count { it.live }}/${road.size} : " + road.filter { it.live }.take(9).joinToString(" | ") { "${it.line.name} ${it.hm} ${if (it.late > 0) "+" else ""}${it.late}" })
            road.firstOrNull { it.live }?.let { x -> val w = Open.run(x.trip!!, p, x.plan); println("   course en direct ${w?.line?.name} : prochain arrêt n° ${w?.next} ${w?.calls?.getOrNull(w.next)?.name}, " + w?.calls?.drop(maxOf(0, (w.next) - 2))?.take(6)?.joinToString { c -> "${c.name.take(14)} ${Times.hm(c.dep ?: c.arr ?: 0, c.clock)} (${Times.hm(c.depPlan ?: c.arrPlan ?: 0, c.clock)})" }) }
            ms(); val h = Open.hops(Pt(p.lat - 0.02, p.lon - 0.03), Pt(p.lat + 0.02, p.lon + 0.03), 14.0, now); println("   sur la carte en ${ms()} ms : ${h.count { it.line.id.startsWith("carnet") }} véhicules de ces réseaux, ${h.size} en tout ; " + h.filter { it.line.id.startsWith("carnet") }.take(4).joinToString(" | ") { v -> v.at(now).let { x -> "${v.line.name} vers ${v.to.name.take(16)} ${x?.pt?.lat?.toString()?.take(8)}" } })
            println("   lignes : " + Open.lines(p, 400).filter { it.id.startsWith("carnet") }.joinToString { it.name }.take(200)); d.firstOrNull()?.let { x -> val w = x["place"].str("name")!!; println("   recherche « $w » : " + Open.search(w, p).take(4).joinToString(" | ") { "${it.name} (${it.detail}) ${it.id?.take(28)}" }) } }
        return@runBlocking
    }
    // Ce qui passe dans une ville, en direct ou non, et la course de quelques véhicules : ville <lat> <lon> <nom> …
    // Ce que la SNCF écrit sur ses trains, tel que l'application le montre. « sncf en » : dans une autre langue.
    if ("sncf" in a) { val lang = a.getOrNull(a.indexOf("sncf") + 1) ?: "fr"; val l = io.github.joynix28.idfmium.net.Sncf.read(io.github.joynix28.idfmium.net.Http.bytes("https://proxy.transport.data.gouv.fr/resource/sncf-siri-lite-situation-exchange", timeout = 30_000), lang); println("${l.size} messages, ${l.flatMap { it.trains }.distinct().size} trains"); l.distinctBy { it.title }.forEach { n -> println("• ${io.github.joynix28.idfmium.net.Sncf.alert(n).level} [${n.trains.take(2).joinToString(" ")}] ${n.title}" + if (n.text != n.title) "\n      ${n.text.take(170)}" else "") }; return@runBlocking }
    // Ce que la recherche répond, d'où que l'on soit : chercher 50.8456 4.3571 "lille flandres"
    if ("chercher" in a) { val repo = bare(); for (x in a.drop(a.indexOf("chercher") + 1).chunked(3)) { var h: Repo.Hits? = null; val t = System.currentTimeMillis(); repo.search(x[2].replace('_', ' '), Pt(x[0].toDouble(), x[1].toDouble()), emptyList()).collect { h = it }
            println("== ${x[2].replace('_', ' ')}, depuis ${x[0]} ${x[1]} : ${System.currentTimeMillis() - t} ms ${h?.failed.orEmpty()}"); (h!!.towns.map { (if (h!!.far) "VILLE " else "ville ") to it } + h!!.stops.take(6).map { "arrêt " to it } + h!!.places.take(5).map { (if (h!!.shop) "LIEU  " else "lieu  ") to it }).forEach { (k, it) -> println("     $k${it.name} | ${it.detail} | ${it.modes.joinToString(" ")} ${it.land.orEmpty()}") } }; return@runBlocking }
    if ("ville" in a) { for (x in a.drop(a.indexOf("ville") + 1).filter { it != "tout" }.chunked(3)) { val p = Place(x[2], "", x[0].toDouble(), x[1].toDouble(), Kind.ADDRESS); val t = System.currentTimeMillis(); val l = attempt { Open.departures(p, 400) }.onFailure { println("ERREUR $it") }.getOrDefault(emptyList()); println("== ${x[2]} : ${l.count { it.live }}/${l.size} en direct, en ${System.currentTimeMillis() - t} ms")
            if ("tout" in a) l.filter { it.line.mode != Mode.TRAIN }.take(80).forEach { println("       ${it.line.name} ${it.toward.take(20)} ${it.hm} ${it.plan?.let { x -> Times.hm(x, it.clock) }} ${it.live} ${it.trip?.takeLast(12)} ${it.quay?.takeLast(8)}") }
            for ((f, g) in l.groupBy { it.line.id.substringBefore('_') }) println("     $f ${g.count { it.live }}/${g.size}"); println("   " + l.filter { it.live }.take(8).joinToString(" | ") { "${it.line.name} ${it.toward.take(14)} ${it.hm} ${if (it.late > 0) "+" else ""}${it.late}" })
            for (d in l.filter { it.live }.distinctBy { it.line.id }.take(3)) { val r = attempt { Open.run(d.trip!!, p.pt, d.plan ?: d.time) }.getOrNull(); println("   course ${d.line.name} ${d.toward.take(18)} direct ${r?.live}, prochain ${r?.next} : " + r?.calls?.let { c -> val i = c.indexOfFirst { Geo.meters(it.pt, p.pt) < 450 }.coerceAtLeast(0); c.drop(maxOf(0, i - 2)).take(6).joinToString { y -> "${y.name.take(14)} ${Times.hm(y.dep ?: y.arr ?: 0, y.clock)} (${Times.hm(y.depPlan ?: y.arrPlan ?: 0, y.clock)})" } }) } }
        return@runBlocking }
    // Un flux, lu comme le fait l'application : ce qu'il pèse, et combien de courses il annonce.
    if ("flux" in a) { Direct.table = { a.drop(a.indexOf("flux") + 1).map { Direct.Source("", "", Direct.Kind.RT, it, me) } }; for (u in a.drop(a.indexOf("flux") + 1)) { val t = System.currentTimeMillis(); val b = attempt { Http.bytes(u) }; println("$u : ${b.getOrNull()?.size} octets en ${System.currentTimeMillis() - t} ms ${b.exceptionOrNull() ?: ""}"); b.getOrNull()?.let { x -> val f = Direct.gtfs(x, t); println("   ${f.trips.size} courses, ${f.trips.count { it.stops.any { s -> s.late != null } }} avec un retard ; " + f.trips.take(2).joinToString { y -> "${y.id} ${y.line} ${y.day} ${y.stops.take(2).map { s -> "${s.rank}:${s.id} ${s.time} ${s.late}" }}" }) } }; return@runBlocking }
    // Un bus que seul le téléphone connaît, puis un train ou un métro.
    if ("mixte" in a) { val l = listOf(listOf("Porto Foz", 41.1500, -8.6745, "gare d'Espinho", 41.0057, -8.6415), listOf("Porto Cedofeita", 41.1530, -8.6215, "Braga", 41.5478, -8.4344), listOf("Coimbra université", 40.2073, -8.4265, "Lisbonne Oriente", 38.7678, -9.0990), listOf("Aveiro plage de Barra", 40.6436, -8.7475, "Porto São Bento", 41.1456, -8.6107), listOf("Porto São Bento", 41.1456, -8.6107, "Coimbra université", 40.2073, -8.4265),
            listOf("Courchevel 1850", 45.4153, 6.6347, "Paris Gare de Lyon", 48.8443, 2.3744), listOf("Cahors nord", 44.4730, 1.4390, "Toulouse", 43.6112, 1.4537), listOf("Morlaix Saint-Martin", 48.5800, -3.8420, "Brest", 48.3880, -4.4780), listOf("Lisbonne", 38.7139, -9.1394, "Sintra", 38.7990, -9.3860))
        val only = a.drop(a.indexOf("mixte") + 1); for (x in l) { val n = x[0] as String; val m = x[3] as String; if (only.isNotEmpty() && only.none { it in n || it in m }) continue; val p = Place(n, "", x[1] as Double, x[2] as Double, Kind.ADDRESS); val q = Place(m, "", x[4] as Double, x[5] as Double, Kind.ADDRESS); val t = System.currentTimeMillis()
            val r = attempt { Open.plan(p, q, Wishes()) }; println("== $n → $m en ${System.currentTimeMillis() - t} ms, ${r.getOrNull()?.size} trajets ${r.exceptionOrNull() ?: ""}"); val best = r.getOrDefault(emptyList()).sortedBy { it.end }
            fun show(j: Journey) = println("     ${j.leaves} → ${j.reaches} ${Times.span(j.minutes)}${if (j.ref.orEmpty().startsWith("mixte")) " (mixte)" else ""} marche ${j.walk}' : " + j.legs.joinToString(" › ") { y -> if (y.ride) "${y.line!!.name} ${y.from.name.take(18)} ${y.leaves}${if (y.live) "*" else ""} (${y.line!!.id.substringBefore('_').take(14)}) ${y.to.name.take(18)} ${y.reaches}" else "${(y.end - y.start) / 60_000}' ${y.from.name.take(12)}→${y.to.name.take(12)}" }.take(560) + if (j.broken) "  ROMPU" else "")
            best.take(6).forEach(::show); best.firstOrNull { it.ref.orEmpty().startsWith("mixte") }?.let { j -> val y = attempt { Open.renew(j) }; println("   relu : ${y.exceptionOrNull() ?: ""}"); y.getOrNull()?.let(::show) } }
        return@runBlocking }
    // Les heures annoncées en direct sont-elles tenues ? On les note, on attend, puis on regarde quand chaque véhicule est vraiment passé.
    if ("tenu" in a) { val x = a.dropWhile { it != "tenu" }.drop(1); val p = Pt(x[0].toDouble(), x[1].toDouble()); val wait = x.getOrNull(2)?.toInt() ?: 8; val t0 = System.currentTimeMillis()
        val ids = Open.hops(Pt(p.lat - 0.03, p.lon - 0.045), Pt(p.lat + 0.03, p.lon + 0.045), 14.0, t0).filter { h -> x.getOrNull(3)?.let { it in h.line.id } != false }.map { it.id }.distinct(); val before = ids.shuffled().take(110).mapNotNull { id -> attempt { Open.run(id, null) }.getOrNull()?.takeIf { it.live }?.let { id to it } }.toMap(); println("${ids.size} véhicules, ${before.size} suivis en direct parmi ceux regardés (${before.values.map { it.line.id.substringBefore('_') }.groupingBy { it }.eachCount()}) ; on attend $wait min"); kotlinx.coroutines.delay(wait * 60_000L)
        val t1 = System.currentTimeMillis(); val gaps = ArrayList<Pair<Int, Int>>(); var lost = 0; for ((id, r) in before) { val n = attempt { Open.run(id, null) }.getOrNull(); if (n == null || !n.live) { lost++; continue }; val done = if (n.next < 0) n.calls.size else n.next; r.calls.forEachIndexed { k, c -> val said = c.time ?: return@forEachIndexed; val real = n.calls.getOrNull(k)?.time ?: return@forEachIndexed; if (said > t0 + 60_000 && k < done && real < t1) gaps += ((said - t0) / 60_000).toInt() to ((real - said) / 1000).toInt() } }
        println("$lost courses finies ou perdues"); for ((name, r) in listOf("1 à 3 min" to 1..2, "3 à 6 min" to 3..5, "6 à 10 min" to 6..9)) { val l = gaps.filter { it.first in r }.map { it.second }.sorted(); if (l.isNotEmpty()) println("  annoncé $name avant : ${l.size} passages, écart médian ${l[l.size / 2]} s, à moins d'une minute ${l.count { kotlin.math.abs(it) <= 60 } * 100 / l.size} %, à moins de deux ${l.count { kotlin.math.abs(it) <= 120 } * 100 / l.size} %, de ${l[l.size / 20]} à ${l[l.size * 19 / 20]} s") }
        return@runBlocking }
    if ("ligne" in a) {
        // Une ligne à un endroit : chaque passage, prévu et réel. essai.sh ligne 44.8448 -0.5741 D
        val cover = plug()
        val (la, lo, name) = a.drop(1); val d = Open.departures(Place("ici", "", la.toDouble(), lo.toDouble(), Kind.ADDRESS), 350); for (x in d.filter { it.line.name == name }.sortedBy { it.time }.take(24)) println("  ${x.hm} (prévu ${Times.hm(x.plan ?: 0)}) ${if (x.live) "direct ${x.late}" else "prévu"} → ${x.toward} ${if (x.cancelled) "SUPPRIMÉ" else ""} ${x.trip} quai ${x.quay}"); return@runBlocking
    }
    if ("approche" in a) {
        // Le guidage, sans aucune clé : où en est le véhicule que l'on attend, et la suite refaite depuis l'arrêt où l'on descend.
        val cover = plug(); val repo = bare()
        for ((n, p, q) in towns(a, "Paris", "Paris bus", "Houilles", "Lille", "Bordeaux", "Montpellier", "Grenoble", "Lisbonne", "Porto", "Zurich")) { val now = System.currentTimeMillis(); println("== $n")
            val l = attempt { repo.plan(Place(n, "", p.lat, p.lon, Kind.ADDRESS), Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes()) }.onFailure { println("     trajets ERREUR $it") }.getOrNull()?.options.orEmpty()
            for (o in l.take(3)) { val j = o.first; val r = j.rides.firstOrNull() ?: continue; val c = attempt { repo.coming(r) }.onFailure { println("     ERREUR $it") }.getOrNull()
                println("   ${j.leaves}→${j.reaches} : ${r.line!!.name} ${r.toward.take(22)} à ${r.leaves}${if (r.live) " direct +${r.late}" else ""}, " + if (c == null) "course inconnue" else "${c.first.calls.size} arrêts, direct=${c.first.live} : ${c.second?.words(now) ?: "rien à dire"}" + (c.second?.let { " (place ${"%.1f".format(it.place(now))} sur ${it.calls.lastIndex})" } ?: ""))
                val e = attempt { repo.plan(r.to.place(), Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes(at = r.end)) }.getOrNull()?.options?.firstOrNull()?.first; if (e != null) { val k = j.copy(legs = listOf(r) + e.legs, kept = 1, ref = e.ref, source = e.source).settled(); val m = attempt { repo.renew(k) }.getOrNull(); println("      à bord, la suite : " + k.legs.joinToString(" › ") { x -> if (x.ride) "${x.line!!.name}[${x.leaves}-${x.reaches}]" else "${x.minutes}'" } + " ; revérifiée : " + (m?.legs?.joinToString(" › ") { x -> if (x.ride) "${x.line!!.name}[${x.leaves}-${x.reaches}]${if (x.live) "*" else ""}" else "${x.minutes}'" } ?: "échec")) } } }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("ailleurs" in a) {
        // Le reste de la France, sans aucune clé : chercher, voir ce qui passe, y aller, suivre un véhicule.
        val repo = bare(); val now = System.currentTimeMillis()
        for ((town, q, goal) in listOf(Triple("Lille", "lille flandres", "Villeneuve d'Ascq Hôtel de Ville"), Triple("Hautmont", "gare hautmont", "Maubeuge gare"), Triple("Tarbes", "tarbes verdun", "Tarbes gare"), Triple("Mont-de-Marsan", "mont de marsan gare", "Mont-de-Marsan hopital"), Triple("Rennes", "rennes republique", "rennes villejean universite"), Triple("Guéret", "gueret gare", "gueret mairie"))) {
            println("== $town");
            val x = repo.find(q) ?: continue; val y = repo.find(goal, x.pt)
            attempt { repo.nearby(x.pt) }.onSuccess { l -> println("  autour : " + l.take(5).joinToString(" | ") { s -> "${s.place.name} ${s.meters} m [${s.table?.departures?.map { it.line.name }?.distinct()?.take(5)}]" }) }.onFailure { println("  autour ERREUR $it") }
            attempt { repo.departures(x) }.onSuccess { t -> println("  passages ${t.departures.size} : " + t.departures.take(5).joinToString(" | ") { "${it.line.mode} ${it.line.name} → ${it.toward} ${Times.hm(it.time)} ${it.mission} ${if (it.live) "direct" else ""} ${it.platform ?: ""}" }); t.departures.firstOrNull()?.let { d -> attempt { repo.run(x, d) }.onSuccess { r -> println("  course : ${r?.calls?.size} arrêts, tracé ${r?.path?.size}, ${r?.calls?.firstOrNull()?.name} → ${r?.calls?.lastOrNull()?.name}") }.onFailure { println("  course ERREUR $it") } } }.onFailure { println("  passages ERREUR $it") }
            if (y != null) for (w in listOf(Wishes(), Wishes(at = now + 36_000_000))) attempt { repo.plan(x, y, w) }.onSuccess { f -> println("  trajets vers ${y.name} (${if (w.at == null) "maintenant" else "demain"}) : " + f.options.take(5).joinToString(" | ") { o -> "${Times.hm(o.first.start)}→${Times.hm(o.first.end)} ${o.first.legs.joinToString("+") { l -> l.line?.name ?: "${l.minutes}'" }}" }); f.options.firstOrNull { it.first.rides.isNotEmpty() }?.first?.let { j -> val n = repo.renew(j); println("  renouvelé : ${Times.hm(n.start)}→${Times.hm(n.end)}, ${n.legs.size} étapes, fait ${n.made - j.made} ms après") } }.onFailure { println("  trajets ERREUR ${it.say}") }
        }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("monde" in a) {
        // D'autres pays, d'autres horloges : les noms des lignes, la fiche d'un quai, les trajets d'un pays à l'autre.
        Lands.read = { n -> res("monde/$n") }; val repo = bare(); val now = System.currentTimeMillis(); val soon = Open.busy(9)
        for ((n, p) in listOf("Bruxelles-Midi" to Pt(50.8357, 4.3355), "Genève" to Pt(46.2102, 6.1424), "Rome Termini" to Pt(41.9010, 12.5020), "Francfort" to Pt(50.1070, 8.6632), "Lisbonne Oriente" to Pt(38.7678, -9.0990), "Londres" to Pt(51.5308, -0.1261), "Tarbes" to Pt(43.2329, 0.0781), "Saint-Denis de la Réunion" to Pt(-20.8789, 55.4481))) {
            println("== $n, pays ${Lands.at(p)}, région ${Lands.region(p)?.name}"); val x = Place(n, "", p.lat, p.lon, Kind.ADDRESS)
            attempt { Open.lines(p, 500) }.onSuccess { l -> println("  lignes ${l.size} : " + l.take(26).joinToString { "${it.name}[${it.mode}${if (it.route.isEmpty()) "" else " " + it.route.take(22)}]" }) }.onFailure { println("  $it") }
            attempt { Open.hour(x, 300, soon) }.onSuccess { d -> val u = Open.once(d.sortedBy { it.time }); println("  passages ${d.size}, sans doublon ${u.size} : " + u.filter { it.line.mode.heavy }.distinctBy { it.line.name }.take(14).joinToString(" | ") { "${it.line.name} ${it.mission} → ${it.toward} ${it.hm} ${it.platform ?: ""} ${it.clock ?: ""}" })
                u.firstOrNull { it.line.mode == Mode.BUS || it.line.mode == Mode.METRO || it.line.mode == Mode.TRAM }?.let { b -> val q = repo.quays(x, b.line); println("  fiche ${b.line.words()} : " + q.joinToString { "${it.words} (${it.way})" }); q.firstOrNull()?.let { k -> val s = repo.sheet(x, b.line, k, Times.day(soon)); println("    ${s.size} passages, ${s.firstOrNull()?.hm} → ${s.lastOrNull()?.hm}") } } }.onFailure { println("  $it") } }
        val here = Pt(48.8566, 2.3522); val bxl = repo.find("grand place bruxelles", here); val lil = repo.find("lille flandres", here); repo.find("bruxelles midi", here); repo.find("genève cornavin", here); repo.find("lisboa oriente", here); repo.find("nice ville", here); repo.find("rue de la paix", here); repo.find("lyon part dieu", here)
        for ((x, y) in listOf(lil to bxl, repo.find("strasbourg", here) to repo.find("freiburg hauptbahnhof", here), Place("Paris Nord", "", 48.8809, 2.3553, Kind.ADDRESS) to Place("St Pancras", "", 51.5308, -0.1261, Kind.ADDRESS))) if (x != null && y != null) attempt { repo.plan(x, y, Wishes(at = soon)) }.onSuccess { f -> println("== ${x.name} → ${y.name}"); f.options.take(4).forEach { o -> println("   " + o.first.leaves + " → " + o.first.reaches + "  " + o.first.legs.joinToString(" + ") { l -> l.line?.let { "${it.name} ${l.mission}" } ?: "${l.minutes}'" }) } }.onFailure { println("  ERREUR ${it.say}") }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("positions" in a) {
        // Ce que le calculateur officiel dit de la voiture où monter, réponse brute.
        val key = Real.keys.first { it.of == "PRIM" }.secret; val base = "https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia"
        for (p in a.dropWhile { it != "positions" }.drop(1)) {
            val (x, y) = p.split('-'); println("== $x → $y")
            attempt { parse(Http.get("$base/journeys?" + Http.q("from" to "stop_area:IDFM:$x", "to" to "stop_area:IDFM:$y", "datetime" to "20261230T083000", "count" to 5), mapOf("apikey" to key), 0, 30_000)) }.onFailure { println("  ERREUR $it") }.onSuccess { r ->
                for (j in r.all("journeys")) println("  " + j.all("sections").joinToString(" › ") { s -> val i = s["display_informations"]; val b = s.all("best_boarding_positions").mapNotNull { it.text() }; (if (s.str("type") == "public_transport") i.str("commercial_mode") + " " + i.str("code") + " vers " + i.str("direction")?.take(22) + " [" + s["from"]["stop_point"].str("id")?.substringAfterLast(':') + "→" + s["to"]["stop_point"].str("id")?.substringAfterLast(':') + "]" else s.str("type")?.take(9)) + (if (b.isEmpty()) "" else " " + b) })
            }
        }
        return@runBlocking
    }
    if ("annonces" in a) {
        // Les annonces d'un fichier (celles du relais, telles quelles) dont le titre ou le texte nomme un jour : ce que cela retarde.
        val l = Json.parseToJsonElement(File(a.last()).readText()) as JsonArray
        for (d in l) { val title = Words.fromHtml(d.str("headerText").orEmpty()); val text = Words.fromHtml(d.str("descriptionText").orEmpty()); val given = d.all("impactPeriod").map { listOf(Times.iso(it.str("start")) ?: 0L, Times.iso(it.str("end")) ?: Long.MAX_VALUE) }
            given.zip(Dated.periods(title, text, given)).filter { (x, y) -> x != y }.take(1).forEach { (x, y) -> println("${Times.toNavitia(x[0])} → ${Times.toNavitia(y[0])} (fin ${Times.toNavitia(x[1].coerceAtMost(4_000_000_000_000))}) | $title | ${text.replace('\n', ' ').take(260)}") } }
        println("${l.size} annonces"); return@runBlocking
    }
    if ("reseau" !in a) return@runBlocking
    val ring = Ring { Real.keys.filter { it.of == "PRIM" }.map { it.secret } }; val prim = Prim(ring); val nav = idfm(ring)
    val from = idx.place(idx.find("64741")!!); val to = idx.place(idx.find("71673")!!)
    fun show(j: Journey) = println("  ${Times.hm(j.start)} → ${Times.hm(j.end)} ${Times.span(j.minutes)} marche ${j.walk} min ${j.walkMeters} m, ${j.cents} c, ${j.grams} g : " + j.legs.joinToString(" › ") { l -> if (l.ride) "${l.line!!.name}[${Times.hm(l.start)}-${Times.hm(l.end)} ${l.toward} ${l.mission} live=${l.live} calls=${l.calls.size} path=${l.path.size} ${l.board?.words() ?: ""}]" else "${l.mode} ${l.minutes} min" } + " alertes=" + j.alerts().map { "${it.level}:${it.title.take(50)}" })
    println("== trajets PRIM"); attempt { nav.plan(from, to, Wishes()) }.onSuccess { it.forEach(::show) }.onFailure { println("  ERREUR $it") }
    println("== trajets PRIM sans bus, moins de marche"); attempt { nav.plan(from, to, Wishes(avoid = setOf(Mode.METRO), lessWalk = true, pace = Pace.SLOW)) }.onSuccess { it.forEach(::show) }.onFailure { println("  ERREUR $it") }
    println("== trajets Transitous"); attempt { Open.plan(from, to, Wishes()) }.onSuccess { it.forEach(::show) }.onFailure { println("  ERREUR $it") }
    println("== passages"); for (z in listOf("64741", "71370", "71673")) attempt { prim.departures(z) }.onSuccess { l -> println("  $z : ${l.size}"); l.take(6).forEach { println("    ${it.line.name} → ${it.toward} ${Times.hm(it.time)} (${it.late}) voie ${it.platform} ${it.mission} long=${it.long} quai=${it.atStop} ${it.trip}") } }.onFailure { println("  $z ERREUR $it") }
    println("== véhicules"); for (l in listOf("C01739", "C01371", "C01379")) attempt { prim.runs(l, idx::find) }.onSuccess { r -> println("  $l : ${r.size} courses, ${r.count { it.next >= 0 }} en route"); r.filter { it.next >= 0 }.take(3).forEach { x -> println("    ${x.number} ${x.mission} → ${x.toward}, prochain ${x.calls[x.next].name} ${Times.hm(x.calls[x.next].time ?: 0)} ; ${x.calls.size} arrêts") } }.onFailure { println("  $l ERREUR $it") }
    println("== trafic"); attempt { prim.traffic() }.onSuccess { t -> val now = System.currentTimeMillis(); println("  ${t.by.size} lignes"); for (l in Book.famous) { val x = t.by[l.id].orEmpty().filter { it.active(now) }; if (x.isNotEmpty()) println("    ${l.words()} : " + x.take(3).joinToString(" | ") { "${it.level}${if (it.whole) "" else "(local)"} ${it.title.take(70)}" }) } }.onFailure { println("  ERREUR $it") }
    println("== tracé"); for ((line, s) in listOf("C01742" to listOf("71517", "71347", "71370", "474151", "73626", "71673"), "C01739" to listOf("64741", "71370"))) { val pts = s.mapNotNull { idx.find(it)?.pt }; val p = rails.along(line, pts); println("  $line ${pts.size} arrêts → ${p?.size} points, ${p?.let { Track(it).length.toInt() }} m") }
    println("== marche"); attempt { Places.walk(me, Pt(48.9227, 2.1887), "Gare", Pace.NORMAL, System.currentTimeMillis()) }.onSuccess { w -> println("  ${w.meters} m ${w.minutes} min, ${w.steps.size} consignes : " + w.steps.take(6).joinToString { "${it.turn} ${it.street} ${it.meters}" }) }.onFailure { println("  ERREUR $it") }
    println("== lignes, arrêts dans l'ordre"); attempt { nav.ways("C01379", System.currentTimeMillis()) }.onSuccess { it.forEach { w -> println("  ${w.toward} ${w.calls.size}") } }.onFailure { println("  ERREUR $it") }
    println("== adresses"); attempt { Places.addresses("12 rue de la paix paris", me) }.onSuccess { println("  " + it.map { p -> p.name + ", " + p.detail }) }.onFailure { println("  ERREUR $it") }
    println("quotas : " + Http.used.value.map { "${it.key} ${it.value.asked} (reste ${it.value.left})" })
}
