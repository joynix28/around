// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import io.github.joynix28.idfmium.core.Pt
import io.github.joynix28.idfmium.core.tr

/**
 * Les plans officiels d'Île-de-France Mobilités. La liste vient de leur catalogue, chaque fois : un plan
 * nouveau ou mis à jour apparaît sans que l'application change.
 */
object Papers {
    /** @param day année et mois de publication. @param mega taille du document, en mégaoctets. */
    class Paper(val name: String, val url: String, val day: String = "", val mega: Double = 0.0, val thumb: String? = null)

    private const val ROOT = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/"
    private fun thumb(set: String, id: String?) = id?.let { "https://data.iledefrance-mobilites.fr/explore/dataset/$set/files/$it/300/" }

    /** Les plans de toute la région : métro, réseau entier, nuit, fauteuil roulant… dans l'ordre officiel. */
    suspend fun region(): List<Paper> = parse(Http.get(ROOT + "plans-region/records?" + Http.q("select" to "nom_plan,url,poids,date_publication,vignette", "order_by" to "ordre_affichage", "limit" to 100), ttl = 43_200_000)).all("results").mapNotNull { e ->
        Paper(e.str("nom_plan") ?: return@mapNotNull null, safe(e.str("url")) ?: return@mapNotNull null, e.str("date_publication").orEmpty(), e.num("poids") ?: 0.0, thumb("plans-region", e["vignette"].str("id"))) }

    /** Les plans de quartier où se trouve ce point, le plus récent d'abord : bus, trams et gares, rue par rue. */
    suspend fun around(p: Pt): List<Paper> = parse(Http.get(ROOT + "emprises-des-plans-de-secteur/records?" + Http.q("where" to "intersects(geo_shape, geom'POINT(${"%.4f".format(java.util.Locale.ROOT, p.lon)} ${"%.4f".format(java.util.Locale.ROOT, p.lat)})')", "select" to "nom_sect_1,url,date,numero", "order_by" to "date desc", "limit" to 8), ttl = 43_200_000)).all("results").mapNotNull { e ->
        Paper(e.str("nom_sect_1") ?: return@mapNotNull null, safe(e.str("url")) ?: return@mapNotNull null, e.str("date").orEmpty()) }

    private fun safe(u: String?) = u?.takeIf { it.startsWith("https://") }

    /** « 2027-01 » : janvier 2027. */
    fun month(d: String): String { val y = d.take(4).toIntOrNull() ?: return ""; val m = d.drop(5).take(2).toIntOrNull() ?: return "$y"
        return (listOf(tr("janvier", "January"), tr("février", "February"), tr("mars", "March"), tr("avril", "April"), tr("mai", "May"), tr("juin", "June"), tr("juillet", "July"), tr("août", "August"), tr("septembre", "September"), tr("octobre", "October"), tr("novembre", "November"), tr("décembre", "December")).getOrNull(m - 1) ?: return "$y") + " $y" }
}
