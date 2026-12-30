// SPDX-License-Identifier: MIT
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.net.*
import kotlinx.coroutines.runBlocking
import java.io.File

fun res(n: String) = object {}.javaClass.getResourceAsStream("/$n")!!.bufferedReader().readLines().asSequence()

/** Les essais passent par curl, l'outil de tous les jours pour interroger une API. La clé lui est donnée hors de sa ligne de commande. */
val curl: suspend (String, Map<String, String>, String?) -> Pair<Int, String> = { url, headers, body ->
    val p = ProcessBuilder("curl", "-s", "-m", "40", "--compressed", "-w", "\n%{http_code}", "-K", "-").redirectErrorStream(false).start()
    fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    p.outputStream.bufferedWriter().use { w -> w.write("url = \"${esc(url)}\"\n"); headers.forEach { (k, v) -> w.write("header = \"${esc("$k: $v")}\"\n") }; if (headers.keys.none { it == "User-Agent" }) w.write("user-agent = \"Idfmium/essais (+https://github.com/joynix28/idfmium)\"\n"); if (body != null) { if ("Content-Type" !in headers) w.write("header = \"Content-Type: application/json\"\n"); w.write("data-binary = \"${esc(body)}\"\n") } }
    val raw = p.inputStream.readBytes(); val out = String(raw, if (Direct.table().any { url.startsWith(it.url.substringBefore("{")) && !it.kind.single }) Charsets.ISO_8859_1 else Charsets.UTF_8); p.waitFor(); val i = out.lastIndexOf('\n'); (out.substring(i + 1).trim().toIntOrNull() ?: 0) to out.substring(0, i.coerceAtLeast(0))
}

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
    if ("lignes" in a) {
        // Le trafic, les parcours et les véhicules, sans aucune clé.
        val repo = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null); val now = System.currentTimeMillis(); var t0 = System.nanoTime(); fun ms() = ((System.nanoTime() - t0) / 1_000_000).also { t0 = System.nanoTime() }
        val t = repo.traffic(); println("trafic en ${ms()} ms, ${t.by.size} lignes entendues ; muettes : " + Book.famous.filter { it.id !in t.by }.joinToString { it.name })
        for (l in Book.famous) t.by[l.id].orEmpty().filter { it.active(now) }.take(3).forEach { println("  ${l.name.padEnd(4)} ${it.level} ${if (it.whole) "ligne" else "arrêts"} ${it.title.take(110)}") }
        for (n in listOf("C01371", "C01742", "C01391", "C01127")) { val l = Book[n]!!; ms(); val w = runCatching { repo.ways(l) }.getOrElse { println("  ${l.name} : $it"); emptyList() }; println("${l.words()} : parcours en ${ms()} ms " + w.joinToString { "${it.first} (${it.second.size})" })
            val s = repo.open.stops.on(l); val at = now.paris().toLocalDate().atTime(8, 30).atZone(PARIS).toInstant().toEpochMilli(); val (z, fine) = if (l.mode.heavy) 8.0 to 3 else if (l.mode == Mode.METRO || l.mode == Mode.TRAM) 9.0 to 3 else 14.0 to 4; ms()
            val h = runCatching { Open.hops(Pt(s.minOf { it.lat }.toDouble(), s.minOf { it.lon }.toDouble()), Pt(s.maxOf { it.lat }.toDouble(), s.maxOf { it.lon }.toDouble()), z, at, fine) }.getOrElse { println("  $it"); emptyList() }; val mine = h.filter { it.line.id == l.id }; println("   véhicules à 8 h 30 en ${ms()} ms : ${mine.mapNotNull { it.at(at) }.distinctBy { it.id }.size} de la ligne, ${h.size} en tout") }
        println(repo.traffic(only = listOf(Book["C01127"]!!)).by.mapValues { it.value.map { a -> a.title.take(80) } }); return@runBlocking
    }
    if ("direct" in a) {
        // Le temps réel lu chez les réseaux que Transitous ne relaie pas : combien de passages en direct, sans doublon, et des trajets.
        val cover = Cover { n -> res("donnees/$n") }; Direct.table = { cover.direct }; Open.doubles = { cover.doubles }; Open.named = { cover.name(it) }; val repo = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null); val now = System.currentTimeMillis()
        println("${cover.direct.size} sources")
        val all = listOf(Triple("Montpellier", Pt(43.6045, 3.8806), Pt(43.6370, 3.8490)), Triple("Clermont-Ferrand", Pt(45.7772, 3.0820), Pt(45.7790, 3.1000)), Triple("Saint-Étienne", Pt(45.4397, 4.3872), Pt(45.4433, 4.3995)), Triple("Le Mans", Pt(48.0061, 0.1996), Pt(47.9955, 0.1920)), Triple("Grenoble", Pt(45.1907, 5.7147), Pt(45.1930, 5.7680)), Triple("Bordeaux", Pt(44.8448, -0.5741), Pt(44.8257, -0.5567)), Triple("Marseille", Pt(43.2954, 5.3746), Pt(43.3026, 5.3806)), Triple("Niort", Pt(46.3230, -0.4590), Pt(46.3180, -0.4890)), Triple("Menton", Pt(43.7747, 7.4975), Pt(43.7900, 7.4900)), Triple("Auxerre", Pt(47.7980, 3.5700), Pt(47.8020, 3.5850)), Triple("Lille", Pt(50.6365, 3.0635), Pt(50.6240, 3.1290)), Triple("Lisbonne trains", Pt(38.7440, -9.1580), Pt(38.7990, -9.3860)), Triple("Cascais", Pt(38.7004, -9.4180), Pt(38.7260, -9.4010)), Triple("Funchal", Pt(32.6480, -16.9080), Pt(32.6560, -16.9400)), Triple("Chaves", Pt(41.7400, -7.4700), Pt(41.7550, -7.4600)))
        for ((n, p, q) in all.filter { x -> a.size < 2 || a.drop(1).any { x.first.startsWith(it) } }) { val x = Place(n, "", p.lat, p.lon, Kind.ADDRESS); val t = System.nanoTime()
            attempt { Open.departures(x, 350) }.onSuccess { d -> val road = d.filter { !it.line.mode.heavy }; println("== $n : ${d.size} passages en ${(System.nanoTime() - t) / 1_000_000} ms, ${road.count { it.live }}/${road.size} en direct (bus, trams, métros), premiers : " + road.sortedBy { it.time }.take(7).joinToString(" | ") { "${it.line.name} ${it.toward.take(18)} ${it.hm}${if (it.live) " direct ${it.late}" else ""}" })
                val g = road.groupBy { Triple(it.line.name, it.toward, it.time / 60_000) }.count { it.value.size > 1 }; val f = road.groupBy { it.line.name }.filter { (_, v) -> v.map { it.line.id.substringBefore('_') }.distinct().size > 1 }.keys; println("     minutes en double $g, lignes de deux sources : $f")
                road.firstOrNull { it.live && it.trip != null }?.let { v -> attempt { Open.run(v.trip!!, p, v.plan ?: v.time) }.onSuccess { r -> println("     course ${r?.line?.name} direct=${r?.live} " + r?.calls.orEmpty().drop(r?.next?.coerceAtLeast(0) ?: 0).take(4).joinToString { c -> "${c.name.take(16)} ${Times.hm(c.dep ?: c.arr ?: 0)} (prévu ${Times.hm(c.depPlan ?: c.arrPlan ?: 0)})" }) }.onFailure { println("     course ERREUR $it") } }
            }.onFailure { println("== $n ERREUR $it") }
            attempt { Open.plan(x, Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes()) }.onSuccess { l -> println("     trajets : " + l.take(4).joinToString(" | ") { j -> "${Times.hm(j.start)}→${Times.hm(j.end)}${if (j.broken) " CASSÉ" else ""} " + j.rides.joinToString("+") { "${it.line!!.name}${if (it.live) "*" else ""}" } }) }.onFailure { println("     trajets ERREUR $it") }
            attempt { Open.around(p, 400) }.onSuccess { l -> println("     autour : " + l.take(4).joinToString(" | ") { s -> "${s.place.name.take(20)} ${s.departures.count { it.live }}/${s.departures.size}" }) }.onFailure { println("     autour ERREUR $it") }
        }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("ligne" in a) {
        // Une ligne à un endroit : chaque passage, prévu et réel. essai.sh ligne 44.8448 -0.5741 D
        val cover = Cover { n -> res("donnees/$n") }; Direct.table = { cover.direct }; Open.doubles = { cover.doubles }; Open.named = { cover.name(it) }
        val (la, lo, name) = a.drop(1); val d = Open.departures(Place("ici", "", la.toDouble(), lo.toDouble(), Kind.ADDRESS), 350); for (x in d.filter { it.line.name == name }.sortedBy { it.time }.take(24)) println("  ${x.hm} (prévu ${Times.hm(x.plan ?: 0)}) ${if (x.live) "direct ${x.late}" else "prévu"} → ${x.toward} ${if (x.cancelled) "SUPPRIMÉ" else ""} ${x.trip} quai ${x.quay}"); return@runBlocking
    }
    if ("approche" in a) {
        // Le guidage, sans aucune clé : où en est le véhicule que l'on attend, et la suite refaite depuis l'arrêt où l'on descend.
        val cover = Cover { n -> res("donnees/$n") }; Direct.table = { cover.direct }; Open.doubles = { cover.doubles }; Open.named = { cover.name(it) }; val repo = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null)
        val all = listOf(Triple("Paris", Pt(48.8676, 2.3636), Pt(48.8322, 2.3561)), Triple("Paris bus", Pt(48.8606, 2.3376), Pt(48.8462, 2.3717)), Triple("Houilles", Pt(48.9225, 2.1890), Pt(48.8484, 2.3959)), Triple("Lille", Pt(50.6365, 3.0635), Pt(50.6240, 3.1290)), Triple("Bordeaux", Pt(44.8448, -0.5741), Pt(44.8257, -0.5567)), Triple("Montpellier", Pt(43.6045, 3.8806), Pt(43.6370, 3.8490)), Triple("Grenoble", Pt(45.1907, 5.7147), Pt(45.1930, 5.7680)), Triple("Lisbonne", Pt(38.7139, -9.1394), Pt(38.6970, -9.2030)), Triple("Porto", Pt(41.1496, -8.6110), Pt(41.1579, -8.6291)), Triple("Zurich", Pt(47.3779, 8.5403), Pt(47.4108, 8.5441)))
        for ((n, p, q) in all.filter { x -> a.size < 2 || a.drop(1).any { x.first.startsWith(it) } }) { val now = System.currentTimeMillis(); println("== $n")
            val l = attempt { repo.plan(Place(n, "", p.lat, p.lon, Kind.ADDRESS), Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes()) }.onFailure { println("     trajets ERREUR $it") }.getOrNull()?.options.orEmpty()
            for (o in l.take(3)) { val j = o.first; val r = j.rides.firstOrNull() ?: continue; val c = attempt { repo.coming(r) }.onFailure { println("     ERREUR $it") }.getOrNull()
                println("   ${j.leaves}→${j.reaches} : ${r.line!!.name} ${r.toward.take(22)} à ${r.leaves}${if (r.live) " direct +${r.late}" else ""}, " + if (c == null) "course inconnue" else "${c.first.calls.size} arrêts, direct=${c.first.live} : ${c.second?.words(now) ?: "rien à dire"}" + (c.second?.let { " (place ${"%.1f".format(it.place(now))} sur ${it.calls.lastIndex})" } ?: ""))
                val e = attempt { repo.plan(r.to.place(), Place("but", "", q.lat, q.lon, Kind.ADDRESS), Wishes(at = r.end)) }.getOrNull()?.options?.firstOrNull()?.first; if (e != null) { val k = j.copy(legs = listOf(r) + e.legs, kept = 1, ref = e.ref, source = e.source).settled(); val m = attempt { repo.renew(k) }.getOrNull(); println("      à bord, la suite : " + k.legs.joinToString(" › ") { x -> if (x.ride) "${x.line!!.name}[${x.leaves}-${x.reaches}]" else "${x.minutes}'" } + " ; revérifiée : " + (m?.legs?.joinToString(" › ") { x -> if (x.ride) "${x.line!!.name}[${x.leaves}-${x.reaches}]${if (x.live) "*" else ""}" else "${x.minutes}'" } ?: "échec")) } } }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("ailleurs" in a) {
        // Le reste de la France, sans aucune clé : chercher, voir ce qui passe, y aller, suivre un véhicule.
        val repo = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null); val now = System.currentTimeMillis()
        for ((town, q, goal) in listOf(Triple("Lille", "lille flandres", "Villeneuve d'Ascq Hôtel de Ville"), Triple("Hautmont", "gare hautmont", "Maubeuge gare"), Triple("Tarbes", "tarbes verdun", "Tarbes gare"), Triple("Mont-de-Marsan", "mont de marsan gare", "Mont-de-Marsan hopital"), Triple("Rennes", "rennes republique", "rennes villejean universite"), Triple("Guéret", "gueret gare", "gueret mairie"))) {
            println("== $town"); suspend fun best(x: String, near: Pt?): Place? { var h: Repo.Hits? = null; repo.search(x, near, emptyList()).collect { h = it }; println("  « $x » → " + (h!!.stops.take(4) + h!!.places.take(2)).joinToString(" | ") { p -> "${p.name} (${p.detail}) ${p.modes.joinToString("/")} ${p.id?.take(26)}" }); return h!!.stops.firstOrNull() ?: h!!.places.firstOrNull() }
            val x = best(q, null) ?: continue; val y = best(goal, x.pt)
            attempt { repo.nearby(x.pt) }.onSuccess { l -> println("  autour : " + l.take(5).joinToString(" | ") { s -> "${s.place.name} ${s.meters} m [${s.table?.departures?.map { it.line.name }?.distinct()?.take(5)}]" }) }.onFailure { println("  autour ERREUR $it") }
            attempt { repo.departures(x) }.onSuccess { t -> println("  passages ${t.departures.size} : " + t.departures.take(5).joinToString(" | ") { "${it.line.mode} ${it.line.name} → ${it.toward} ${Times.hm(it.time)} ${it.mission} ${if (it.live) "direct" else ""} ${it.platform ?: ""}" }); t.departures.firstOrNull()?.let { d -> attempt { repo.run(x, d) }.onSuccess { r -> println("  course : ${r?.calls?.size} arrêts, tracé ${r?.path?.size}, ${r?.calls?.firstOrNull()?.name} → ${r?.calls?.lastOrNull()?.name}") }.onFailure { println("  course ERREUR $it") } } }.onFailure { println("  passages ERREUR $it") }
            if (y != null) for (w in listOf(Wishes(), Wishes(at = now + 36_000_000))) attempt { repo.plan(x, y, w) }.onSuccess { f -> println("  trajets vers ${y.name} (${if (w.at == null) "maintenant" else "demain"}) : " + f.options.take(5).joinToString(" | ") { o -> "${Times.hm(o.first.start)}→${Times.hm(o.first.end)} ${o.first.legs.joinToString("+") { l -> l.line?.name ?: "${l.minutes}'" }}" }); f.options.firstOrNull { it.first.rides.isNotEmpty() }?.first?.let { j -> val n = repo.renew(j); println("  renouvelé : ${Times.hm(n.start)}→${Times.hm(n.end)}, ${n.legs.size} étapes, fait ${n.made - j.made} ms après") } }.onFailure { println("  trajets ERREUR ${it.say}") }
        }
        println("demandes : " + Http.used.value.map { "${it.key} ${it.value.asked}" }); return@runBlocking
    }
    if ("monde" in a) {
        // D'autres pays, d'autres horloges : les noms des lignes, la fiche d'un quai, les trajets d'un pays à l'autre.
        Lands.read = { n -> res("monde/$n") }; val repo = Repo(OpenData { res("donnees/$it") }, { emptyList() }, null); val now = System.currentTimeMillis(); val soon = Open.busy(9)
        suspend fun find(x: String, near: Pt? = null): Place? { var h: Repo.Hits? = null; repo.search(x, near, emptyList()).collect { h = it }; println("  « $x » → " + (h!!.stops.take(3) + h!!.places.take(3)).joinToString(" | ") { p -> "${p.name} (${p.detail}) ${p.modes.joinToString("/")} ${p.clock ?: ""}" }); return h!!.stops.firstOrNull() ?: h!!.places.firstOrNull() }
        for ((n, p) in listOf("Bruxelles-Midi" to Pt(50.8357, 4.3355), "Genève" to Pt(46.2102, 6.1424), "Rome Termini" to Pt(41.9010, 12.5020), "Francfort" to Pt(50.1070, 8.6632), "Lisbonne Oriente" to Pt(38.7678, -9.0990), "Londres" to Pt(51.5308, -0.1261), "Tarbes" to Pt(43.2329, 0.0781), "Saint-Denis de la Réunion" to Pt(-20.8789, 55.4481))) {
            println("== $n, pays ${Lands.at(p)}, région ${Lands.region(p)?.name}"); val x = Place(n, "", p.lat, p.lon, Kind.ADDRESS)
            attempt { Open.lines(p, 500) }.onSuccess { l -> println("  lignes ${l.size} : " + l.take(26).joinToString { "${it.name}[${it.mode}${if (it.route.isEmpty()) "" else " " + it.route.take(22)}]" }) }.onFailure { println("  $it") }
            attempt { Open.hour(x, 300, soon) }.onSuccess { d -> val u = Open.once(d.sortedBy { it.time }); println("  passages ${d.size}, sans doublon ${u.size} : " + u.filter { it.line.mode.heavy }.distinctBy { it.line.name }.take(14).joinToString(" | ") { "${it.line.name} ${it.mission} → ${it.toward} ${it.hm} ${it.platform ?: ""} ${it.clock ?: ""}" })
                u.firstOrNull { it.line.mode == Mode.BUS || it.line.mode == Mode.METRO || it.line.mode == Mode.TRAM }?.let { b -> val q = repo.quays(x, b.line); println("  fiche ${b.line.words()} : " + q.joinToString { "${it.words} (${it.way})" }); q.firstOrNull()?.let { k -> val s = repo.sheet(x, b.line, k, Times.day(soon)); println("    ${s.size} passages, ${s.firstOrNull()?.hm} → ${s.lastOrNull()?.hm}") } } }.onFailure { println("  $it") } }
        val here = Pt(48.8566, 2.3522); val bxl = find("grand place bruxelles", here); val lil = find("lille flandres", here); find("bruxelles midi", here); find("genève cornavin", here); find("lisboa oriente", here); find("nice ville", here); find("rue de la paix", here); find("lyon part dieu", here)
        for ((x, y) in listOf(lil to bxl, find("strasbourg", here) to find("freiburg hauptbahnhof", here), Place("Paris Nord", "", 48.8809, 2.3553, Kind.ADDRESS) to Place("St Pancras", "", 51.5308, -0.1261, Kind.ADDRESS))) if (x != null && y != null) attempt { repo.plan(x, y, Wishes(at = soon)) }.onSuccess { f -> println("== ${x.name} → ${y.name}"); f.options.take(4).forEach { o -> println("   " + o.first.leaves + " → " + o.first.reaches + "  " + o.first.legs.joinToString(" + ") { l -> l.line?.let { "${it.name} ${l.mission}" } ?: "${l.minutes}'" }) } }.onFailure { println("  ERREUR ${it.say}") }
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
