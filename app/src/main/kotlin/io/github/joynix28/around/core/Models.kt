// SPDX-License-Identifier: MIT
package io.github.joynix28.around.core

import kotlinx.serialization.Serializable

enum class Mode {
    METRO, RER, TRAIN, TGV, TRAM, BUS, NIGHT, COACH, CABLE, FUNI, BOAT, BIKE, WALK, OTHER;

    val rail get() = this == METRO || this == RER || this == TRAIN || this == TGV || this == TRAM
    val heavy get() = this == RER || this == TRAIN || this == TGV
    val road get() = this == BUS || this == NIGHT || this == COACH

    fun label(): String = when (this) {
        METRO -> tr("Métro", "Metro"); RER -> "RER"; TRAIN -> tr("Train", "Train"); TGV -> "TGV"; TRAM -> tr("Tram", "Tram"); BUS -> tr("Bus", "Bus"); NIGHT -> "Noctilien"; COACH -> tr("Car", "Coach")
        CABLE -> tr("Câble", "Cable car"); FUNI -> tr("Funiculaire", "Funicular"); BOAT -> tr("Bateau", "Boat"); BIKE -> tr("Vélo", "Bike"); WALK -> tr("À pied", "Walk"); OTHER -> tr("Transport", "Transport")
    }
}

/** @param id « C01742 » en Île-de-France. Couleurs en ARGB. */
@Serializable
data class Line(val id: String, val name: String, val mode: Mode, val color: Int, val ink: Int, val network: String = "", /** D'où à où elle va, quand le réseau le dit. */ val route: String = "") {
    /** « RER A », « bus 96 », « métro 9 ». */
    fun words(): String = when (mode) {
        Mode.METRO -> tr("métro ", "metro ") + name; Mode.RER -> "RER $name"; Mode.TRAIN -> if (name == "TER") "TER" else tr("train ", "train ") + name; Mode.TGV -> name
        Mode.TRAM -> tr("tram ", "tram ") + name.removePrefix("T"); Mode.BUS -> tr("bus ", "bus ") + name; Mode.NIGHT -> "Noctilien $name"; Mode.COACH -> tr("car ", "coach ") + name; Mode.CABLE -> tr("câble ", "cable car ") + name; Mode.FUNI -> tr("funiculaire", "funicular"); else -> name
    }
}

/** « 14 » tient dans un rond ; « Verde » ou « Hammersmith » demandent une plaque arrondie. */
val Line.round get() = mode == Mode.METRO && name.length <= 3

enum class Kind { STOP, ADDRESS, POI, HERE, /** Une ville entière : on vise son centre. */ TOWN }

/** Un endroit où aller. @param id « IDFM:71673 », « SNCF:87384008 », ou celui d'un autre réseau. @param clock son fuseau, quand l'heure n'y est pas celle de Paris. */
@Serializable
data class Place(val name: String, val detail: String, val lat: Double, val lon: Double, val kind: Kind, val id: String? = null, val lines: List<String> = emptyList(), val modes: List<Mode> = emptyList(), val via: String = "", val clock: String? = null, /** Son pays, hors de France. */ val land: String? = null) {
    val pt get() = Pt(lat, lon)
    val key get() = id ?: "%.5f,%.5f".format(java.util.Locale.ROOT, lat, lon)
    /** Le numéro d'arrêt d'Île-de-France, sans son préfixe. */
    val zone get() = id?.takeIf { it.startsWith("IDFM:") }?.substring(5)
    /** Son numéro chez Transitous, partout ailleurs en France. */
    val open get() = id?.takeIf { it.startsWith("MOTIS:") }?.substring(6)
    /** Le code de la gare, connu de tous les chemins de fer. */
    val uic get() = id?.takeIf { it.startsWith("SNCF:") }?.substring(5)
}

enum class Source(val label: String) { PRIM("Île-de-France Mobilités"), SNCF("SNCF"), OPEN("Transitous") }

/** Un passage à un arrêt. Les heures « Plan » sont celles de la fiche horaire. */
@Serializable
data class Call(
    val name: String, val lat: Double, val lon: Double, val zone: String? = null, val quay: String? = null, val arr: Long? = null, val dep: Long? = null, val arrPlan: Long? = null, val depPlan: Long? = null,
    val platform: String? = null, val skipped: Boolean = false, val town: String = "", val clock: String? = null,
) {
    val pt get() = Pt(lat, lon)
    val time get() = arr ?: dep
    /** Le même arrêt, [ms] millisecondes plus tard. */
    fun later(ms: Long) = copy(arr = arr?.plus(ms), dep = dep?.plus(ms), arrPlan = arrPlan?.plus(ms), depPlan = depPlan?.plus(ms))
}

enum class Turn { STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, UTURN, STAIRS, LIFT, ARRIVE }

/** Une consigne à pied. @param at mètres depuis le début de la marche. */
@Serializable
data class Step(val turn: Turn, val street: String, val meters: Int, val at: Int = 0)

/** Où monter. @param car la voiture, sur [of] ; 0 quand seule la zone est connue. @param half de l'avant ou de l'arrière jusqu'au milieu : on n'en sait pas plus. @param goal pourquoi là. */
@Serializable
data class Board(val car: Int = 0, val of: Int = 0, val zone: Zone, val by: String = "", val goal: String = "", val half: Boolean = false) {
    enum class Zone { FRONT, MIDDLE, BACK }
    /** Vrai pour chaque partie du train où monter. */
    operator fun contains(z: Zone) = z == zone || half && z == Zone.MIDDLE
    fun words(): String = when (zone) { Zone.FRONT -> if (half) tr("dans la moitié avant", "in the front half") else tr("à l'avant", "at the front"); Zone.MIDDLE -> tr("au milieu", "in the middle"); Zone.BACK -> if (half) tr("dans la moitié arrière", "in the back half") else tr("à l'arrière", "at the back") }
}

/** @param id son numéro au référentiel d'Île-de-France. */
@Serializable
data class Exit(val number: String, val name: String, val lat: Double, val lon: Double, val id: String = "") {
    fun words(): String = listOf(number, name).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** @param call il ne vient que si on l'appelle ; sinon la place se réserve, mais il roule de toute façon. @param site celui du réseau. */
@Serializable
data class Book2(val call: Boolean, val site: String = "") { fun words(): String = if (call) tr("À la demande : il ne vient que si vous le réservez avant", "On demand: it only comes if you book it first") else tr("Réservation obligatoire", "Booking required") }

enum class Level {
    /** Du plus grave au moins grave. */
    BLOCKED, DISTURBED, WORKS, INFO, LIFT;
    fun label(): String = when (this) { BLOCKED -> tr("Interrompu", "Suspended"); DISTURBED -> tr("Perturbé", "Disrupted"); WORKS -> tr("Travaux", "Works"); INFO -> tr("Information", "Notice"); LIFT -> tr("Ascenseur", "Lift") }
}

/** @param periods paires début, fin. @param whole toute la ligne, et pas seulement un arrêt. */
@Serializable
data class Alert(val id: String, val title: String, val text: String, val level: Level, val periods: List<List<Long>> = emptyList(), val lines: List<String> = emptyList(), val whole: Boolean = true, val stops: List<String> = emptyList(), val updated: Long = 0) {
    /** Elle porte sur les horaires eux-mêmes : ceux que l'on montre peuvent être faux. */
    val unsure get() = id.startsWith(UNSURE)
    fun active(now: Long) = periods.isEmpty() || periods.any { now >= it[0] && now <= it[1] }
    /** Une annonce qui touche un trajet : elle court pendant qu'il roule, ou elle court maintenant et il part bientôt, car un réseau prolonge souvent la sienne. */
    fun during(start: Long, end: Long, now: Long) = active(start) || active(end) || active(now) && now in start - 7_200_000..end
    /** Le prochain début, s'il n'est pas encore passé. */
    fun next(now: Long): Long? = periods.map { it[0] }.filter { it > now }.minOrNull()
    companion object { const val UNSURE = "horaires-" }
}
/** Une tempête touche dix lignes, et chacune l'annonce : elle ne se lit qu'une fois, avec toutes ses lignes. */
fun List<Pair<Line, Alert>>.shared(): List<Pair<List<Line>, Alert>> = groupBy { it.second.title to it.second.level }.values.map { g -> g.map { it.first } to g.first().second }

@Serializable
data class Leg(
    val mode: Mode, val from: Call, val to: Call, val start: Long, val end: Long, val planStart: Long = start, val planEnd: Long = end,
    val line: Line? = null, val toward: String = "", val mission: String = "", val trip: String? = null, val live: Boolean = false, val cancelled: Boolean = false,
    /** Tous les arrêts, le premier et le dernier compris. */
    val calls: List<Call> = emptyList(),
    val path: List<Pt> = emptyList(), val meters: Int = 0, val steps: List<Step> = emptyList(), val board: Board? = null, val exit: Exit? = null, val long: Boolean? = null, val alerts: List<Alert> = emptyList(), /** Sur réservation ou à la demande, et où s'adresser. */ val book: Book2? = null,
) {
    val ride get() = line != null
    val minutes get() = Math.round((end - start) / 60_000.0).toInt()
    /** Retard au départ, en minutes. */
    val late get() = if (!live) 0 else Math.round((start - planStart) / 60_000.0).toInt()
    val was get() = if (live && !cancelled) before(start, planStart, from.clock) else null
    /** L'heure de départ et celle d'arrivée, chacune à la montre de l'endroit. */
    val leaves get() = Times.hm(start, from.clock)
    val reaches get() = Times.hm(end, to.clock)
    /** Un TGV, un train qui se réserve, un car qui traverse le pays : il ferme ses portes avant l'heure et n'attend personne. */
    val sharp get() = ride && (mode == Mode.TGV || book?.call == false || mode == Mode.COACH && Geo.meters(from.pt, to.pt) > 60_000)
    /** Un car, un express qui saute des communes, ou plus d'une demi-heure de bus. Pas le bus de quartier, qui mène à la gare. */
    val bigBus get() = ride && (mode == Mode.COACH || (mode == Mode.BUS || mode == Mode.NIGHT) && (minutes > 30 || Geo.meters(from.pt, to.pt).let { it > 12_000 || it / hops > 4_000 }))
    /** Arrêts à franchir jusqu'à la descente. */
    val hops get() = (calls.size - 1).coerceAtLeast(1)
    /** Le même véhicule, avec ce retard sur ce qui était prévu, à tous ses arrêts. */
    fun moved(shift: Long, live: Boolean) = copy(start = planStart + shift, end = planEnd + shift, live = live, from = from.copy(dep = planStart + shift), to = to.copy(arr = planEnd + shift), calls = calls.map { c -> if (c.arrPlan == null && c.depPlan == null) c else c.copy(arr = c.arrPlan?.plus(shift), dep = c.depPlan?.plus(shift)) })
    /** Ce véhicule, comme un passage à l'arrêt où l'on monte. */
    fun departure() = Departure(line!!, toward, start, planStart, live, cancelled, from.platform, mission, quay = from.quay, trip = trip, zone = from.zone, clock = from.clock)
}

@Serializable
data class Journey(val legs: List<Leg>, val source: Source, val made: Long, val cents: Int? = null, val grams: Int? = null, val ref: String? = null, /** Les étapes déjà en cours, gardées devant un nouveau trajet : [ref] ne les connaît pas. */ val kept: Int = 0) {
    val start get() = legs.first().start
    val end get() = legs.last().end
    val leaves get() = legs.first().leaves
    val reaches get() = legs.last().reaches
    /** Le fuseau du départ. */
    val clock get() = legs.first().from.clock
    val minutes get() = Math.round((end - start) / 60_000.0).toInt()
    val rides get() = legs.filter { it.ride }
    val walk get() = legs.filter { it.mode == Mode.WALK }.sumOf { it.end - it.start }.let { Math.round(it / 60_000.0).toInt() }
    val walkMeters get() = legs.filter { it.mode == Mode.WALK }.sumOf { it.meters }
    val changes get() = (rides.size - 1).coerceAtLeast(0)
    val live get() = rides.any { it.live }
    /** Un véhicule supprimé. Une marche ne l'est jamais, même quand le calculateur l'écrit : il parle alors du train qui ne repart pas de son terminus. */
    val cancelled get() = legs.any { it.ride && it.cancelled }
    /** Une correspondance que les retards rendent impossible. */
    val broken get() = legs.zipWithNext().any { (a, b) -> b.ride && a.end > b.start + 30_000 }
    /** Le train qui n'attend pas et pour lequel il resterait le moins de temps, une fois sur son quai, avec ces minutes. On compte seulement ceux où un autre véhicule nous mène : lui peut avoir du retard. */
    val tight: Pair<Leg, Int>? get() = (1..legs.lastIndex).filter { i -> legs[i].sharp && legs.take(i).any { it.ride } }.map { i -> legs[i] to Math.floorDiv(legs[i].start - legs[i - 1].end, 60_000L).toInt() }.filter { it.second < AHEAD }.minByOrNull { it.second }
    /** Le jour de l'arrivée, quand ce n'est plus celui du départ : « ven. ». */
    val nextDay: String? get() { val b = Times.day(end, legs.last().to.clock); return if (b == Times.day(start, clock)) null else b.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Lang.locale) }
    /** L'heure d'arrivée, avec son jour quand c'est un autre. */
    val lands get() = nextDay?.let { "$it $reaches" } ?: reaches
    /** Les mêmes véhicules : la même proposition, même si ses heures ont bougé. */
    val key get() = legs.joinToString("|") { if (it.ride) "${it.line!!.id}@${it.planStart / 60_000}" else it.mode.name } + "|" + (rides.firstOrNull()?.planStart ?: (start / 60_000))
    fun alerts() = legs.flatMap { it.alerts }.distinctBy { it.title + it.text }
    /** Les marches se recalent sur les véhicules qui les entourent. Celle qui mène à un train qui n'attend pas y arrive en avance. */
    fun settled(): Journey { val l = legs.toMutableList()
        for (i in l.indices) if (!l[i].ride) { val w = l[i]; val long = w.end - w.start; val before = l.getOrNull(i - 1); val after = l.getOrNull(i + 1); val s = if (before != null) before.end else if (after != null) after.start - long - (if (after.sharp) AHEAD * 60_000L else 0L) else w.start; l[i] = w.copy(start = s, end = s + long) }
        return copy(legs = l) }

    companion object { /** Minutes à garder devant un train qui n'attend pas, marche faite. Avec les deux de tout changement, on est sur le quai dix minutes avant. */ const val AHEAD = 8 }
}

/** @param long rame longue ou courte, quand le réseau le dit. */
@Serializable
data class Departure(
    val line: Line, val toward: String, val time: Long, val plan: Long?, val live: Boolean, val cancelled: Boolean = false, val platform: String? = null, val mission: String = "", val atStop: Boolean = false, val long: Boolean? = null,
    val quay: String? = null, val trip: String? = null, val zone: String? = null, val via: List<String> = emptyList(), val clock: String? = null, /** Aller ou retour, quand le réseau le dit. */ val way: String? = null,
) {
    /** Son heure, à la montre de l'arrêt. */
    val hm get() = Times.hm(time, clock)
    /** Minutes de retard, négatives en avance. */
    val late get() = if (plan == null || !live) 0 else Math.round((time - plan) / 60_000.0).toInt()
    val was get() = if (live && !cancelled) before(time, plan, clock) else null
}
/** L'heure prévue, quand la vraie en diffère d'une minute ou plus. Elle s'écrit barrée à côté : « 18:28, + 11 min » laisserait croire qu'il faut encore les ajouter. */
fun before(time: Long, plan: Long?, clock: String?): String? = plan?.takeIf { kotlin.math.abs(time - it) >= 60_000 }?.let { Times.hm(it, clock) }

/** De 0 à 1 comme on roule d'un arrêt au suivant : on démarre, on file, on freine. */
fun glide(t: Double) = t.coerceIn(0.0, 1.0).let { 0.45 * it + 0.55 * it * it * (3 - 2 * it) }

/** Un véhicule en circulation, là où ses horaires le placent. @param live ils viennent du direct. @param halt il est à quai à [next], et en repart à [nextTime]. */
data class Vehicle(val id: String, val line: Line, val pt: Pt, val heading: Double, val toward: String, val mission: String, val next: String, val nextTime: Long?, val late: Int, val calls: List<Call> = emptyList(), val live: Boolean = true, val halt: Boolean = false)

/** « voie 3 » pour un train, « quai C » pour un bus ou un tram. */
fun quay(l: Line?, p: String): String = if (l?.mode?.heavy != false) tr("voie ", "platform ") + p else tr("quai ", "bay ") + p

enum class Pace(val ms: Double) { SLOW(0.8), NORMAL(1.15), FAST(1.55) }
enum class Taste { ANY, RAIL, BUS }

/** Ce que l'on accepte d'un trajet. @param at null : maintenant. */
@Serializable
data class Wishes(val at: Long? = null, val arrive: Boolean = false, val avoid: Set<Mode> = emptySet(), val taste: Taste = Taste.ANY, val lessWalk: Boolean = false, val maxWalk: Int = 20, val pace: Pace = Pace.NORMAL, val wheelchair: Boolean = false, val fewChanges: Boolean = false, /** Le bus de quartier, oui ; les cars et les express, non. */ val localBus: Boolean = false) {
    val changed get() = avoid.size + (if (localBus) 1 else 0) + (if (taste != Taste.ANY) 1 else 0) + (if (lessWalk) 1 else 0) + (if (wheelchair) 1 else 0) + (if (fewChanges) 1 else 0) + (if (pace != Pace.NORMAL) 1 else 0)
}
