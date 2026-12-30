// SPDX-License-Identifier: MIT
package io.github.joynix28.around.data

import io.github.joynix28.around.core.Wishes
import io.github.joynix28.around.core.count
import io.github.joynix28.around.core.tr
import kotlinx.serialization.Serializable

/** Ce que l'ancienne application a confié, compté. @param lost les clés que ce téléphone n'a pas pu ranger. */
@Serializable
data class Moved(val places: Int = 0, val trips: Int = 0, val stops: Int = 0, val alarms: Int = 0, val keys: Int = 0, val lost: Int = 0) {
    constructor(m: Mine, keys: Int, lost: Int) : this(listOfNotNull(m.home, m.work).size + m.places.size, m.trips.size, m.watches.size, m.alarms.size, keys, lost)
    /** Une ligne par genre de choses ; ce qu'il n'y avait pas n'est pas nommé. */
    fun words(): List<String> = listOfNotNull(places.takeIf { it > 0 }?.let { count(it, "lieu", "place", "lieux") }, trips.takeIf { it > 0 }?.let { count(it, "trajet", "trip") }, stops.takeIf { it > 0 }?.let { count(it, "arrêt suivi", "followed stop", "arrêts suivis") },
        alarms.takeIf { it > 0 }?.let { count(it, "trajet surveillé", "watched trip", "trajets surveillés") }, keys.takeIf { it > 0 }?.let { count(it, "clé d'accès", "access key", "clés d'accès") }, tr("Vos réglages", "Your settings"))
}

/** Réunit ce qui est ici et ce qui vient d'ailleurs, sans rien perdre. En cas de doublon, ce qui est ici l'emporte. */
fun Mine.with(o: Mine) = Mine(home ?: o.home, work ?: o.work, (places + o.places).distinctBy { it.key }, (recents + o.recents).distinctBy { it.key }.take(30), (trips + o.trips).distinctBy { it.id }, (watches + o.watches).distinctBy { it.id }, (lines + o.lines).distinct(), (alarms + o.alarms).distinctBy { it.id }, if (wishes == Wishes()) o.wishes else wishes)
