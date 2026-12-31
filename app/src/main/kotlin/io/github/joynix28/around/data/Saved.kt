// SPDX-License-Identifier: MIT
package io.github.joynix28.around.data

import io.github.joynix28.around.core.*
import kotlinx.serialization.Serializable

/** Un trajet gardé. @param from null : là où l'on se trouve. */
@Serializable
data class Trip(val id: String, val name: String, val from: Place?, val to: Place, val wishes: Wishes = Wishes()) { val title get() = name.ifEmpty { to.name } }

/** Un arrêt suivi, avec éventuellement une seule ligne, une seule direction, un seul genre de véhicule, une seule voie. */
@Serializable
data class Watch(val id: String, val stop: Place, val line: String? = null, val toward: String? = null, val kind: Show? = null, val platform: String? = null)

/**
 * Une surveillance : à certaines heures, certains jours, l'application cherche le trajet et prévient.
 * @param days 1 lundi à 7 dimanche. @param minute de la journée. @param every heures entre deux contrôles avant le départ, 0 : seulement à l'heure dite. @param quiet ne prévenir qu'en cas de problème.
 */
@Serializable
data class Alarm(val id: String, val trip: Trip, val days: Set<Int>, val minute: Int, val arrive: Boolean = false, val lead: Int = 20, val every: Int = 2, val quiet: Boolean = false, val on: Boolean = true)

enum class Look { AUTO, DAY, NIGHT, BLACK }
enum class Colors { AROUND, WALLPAPER }
/** Les fonds de carte. CARTO : le plan clair de l'IGN, sous le nom gardé par les anciens réglages. PAST : les photos aériennes de 1950. OLD : la carte d'état-major du XIXe siècle. */
/** Les fonds de carte. LIGHT : le plan clair de l'IGN. CARTO et POSITRON : ceux de Carto, en couleurs ou presque blanc ; la nuit, sa carte noire. */
enum class MapStyle { PLAN, COLOR, SATELLITE, IGN, CARTO, PAST, OLD, LIGHT, POSITRON; val carto get() = this == CARTO || this == POSITRON }

@Serializable
data class Prefs(
    val look: Look = Look.AUTO, val colors: Colors = Colors.AROUND, val big: Float = 1f, val strong: Boolean = false, val calm: Boolean = false, val simple: Boolean = false, val glass: Boolean = true,
    val map: MapStyle = MapStyle.PLAN, val map3d: Boolean = true, val mapLines: Boolean = true, val mapVehicles: Boolean = true, /** Ce que montre la page des véhicules en direct. */ val fleet: Set<Kin> = Kin.entries.toSet(), /** En guidage à pied, le nord reste en haut. */ val northUp: Boolean = false,
    val voice: Boolean = true, /** La voix choisie, sinon la plus naturelle de ce téléphone. */ val speaker: String? = null, /** Son allure. */ val pace: Float = 1f, val buzz: Boolean = true, val wakeScreen: Boolean = true, /** En quittant l'application, le guidage reste dans une petite fenêtre. */ val small: Boolean = true, /** Un trajet qui ne peut plus aboutir est remplacé tout seul. */ val auto: Boolean = true, /** Le guidage se voit sans déverrouiller le téléphone. */ val locked: Boolean = true, val ai: Boolean = true, val alerts: Boolean = true, val language: String? = null, /** Une nouvelle version se cherche toute seule, une fois par jour. */ val updates: Boolean = true, val welcomed: Boolean = false, val hinted: Int = 0,
) {
    /** Le mode simple change plusieurs réglages d'un coup ; le quitter les remet comme au premier jour. */
    fun simpler(on: Boolean) = if (on) copy(simple = true, big = 1.3f, strong = true, calm = true) else copy(simple = false, big = 1f, strong = false, calm = false)
}

/** Tout ce qui appartient à la personne. Reste sur le téléphone. */
@Serializable
data class Mine(val home: Place? = null, val work: Place? = null, val places: List<Place> = emptyList(), val recents: List<Place> = emptyList(), val trips: List<Trip> = emptyList(), val watches: List<Watch> = emptyList(), val lines: List<String> = emptyList(), val alarms: List<Alarm> = emptyList(), val wishes: Wishes = Wishes()) {
    val known get() = listOfNotNull(home, work) + places + watches.map { it.stop } + recents
}
