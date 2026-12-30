// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.map

/**
 * La carte officielle de chaque pays, telle que son institut géographique la publie, ouverte et sans clé.
 * Là où il n'y en a pas, le plan d'IDFMium, dessiné sur OpenStreetMap, prend sa place.
 */
internal object Atlas {
    /** @param style un plan vectoriel complet ; sinon des images, [tiles]. @param sky ses photos aériennes. */
    class Sheet(val name: String, val credit: String, val style: String? = null, val tiles: String? = null, val font: String = "Noto Sans Bold", val sky: String? = null, val skyMax: Int = 19, val max: Int = 18)

    private const val IGN_ES = "https://www.ign.es/wmts/%s?layer=%s&style=default&tilematrixset=GoogleMapsCompatible&Service=WMTS&Request=GetTile&Version=1.0.0&Format=image/jpeg&TileMatrix={z}&TileCol={x}&TileRow={y}"
    private val sheets = mapOf(
        "CH" to Sheet("swisstopo", "© <a href=\"https://www.swisstopo.admin.ch/\">swisstopo</a>", style = "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.lightbasemap.vt/style.json", font = "Frutiger Neue Condensed Medium", sky = "https://wmts.geo.admin.ch/1.0.0/ch.swisstopo.swissimage/default/current/3857/{z}/{x}/{y}.jpeg"),
        "LI" to Sheet("swisstopo", "© <a href=\"https://www.swisstopo.admin.ch/\">swisstopo</a>", style = "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.lightbasemap.vt/style.json", font = "Frutiger Neue Condensed Medium", sky = "https://wmts.geo.admin.ch/1.0.0/ch.swisstopo.swissimage/default/current/3857/{z}/{x}/{y}.jpeg"),
        "DE" to Sheet("basemap.de", "© <a href=\"https://basemap.de/\">basemap.de</a> / BKG", style = "https://sgx.geodatenzentrum.de/gdz_basemapde_vektor/styles/bm_web_col.json"),
        "BE" to Sheet("IGN Belgique", "© <a href=\"https://www.ngi.be/\">IGN/NGI</a>", tiles = "https://cartoweb.wmts.ngi.be/1.0.0/topo/default/3857/{z}/{y}/{x}.png", max = 17),
        "NL" to Sheet("Kadaster", "© <a href=\"https://www.pdok.nl/\">Kadaster, PDOK</a>", tiles = "https://service.pdok.nl/brt/achtergrondkaart/wmts/v2_0/standaard/EPSG:3857/{z}/{x}/{y}.png", max = 19, sky = "https://service.pdok.nl/hwh/luchtfotorgb/wmts/v1_0/Actueel_orthoHR/EPSG:3857/{z}/{x}/{y}.jpeg"),
        "ES" to Sheet("IGN España", "© <a href=\"https://www.ign.es/\">IGN España</a>, CC BY 4.0", tiles = IGN_ES.format("ign-base", "IGNBaseTodo"), max = 19, sky = IGN_ES.format("pnoa-ma", "OI.OrthoimageCoverage")),
        "AT" to Sheet("basemap.at", "© <a href=\"https://basemap.at/\">basemap.at</a>, CC BY 4.0", tiles = "https://mapsneu.wien.gv.at/basemap/geolandbasemap/normal/google3857/{z}/{y}/{x}.png", max = 19, sky = "https://mapsneu.wien.gv.at/basemap/bmaporthofoto30cm/normal/google3857/{z}/{y}/{x}.jpeg"),
    )
    fun of(land: String?): Sheet? = sheets[land]

    /** Le ciel partout ailleurs : Sentinel-2, dix mètres par point. */
    const val SKY = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg"
    const val SKY_CREDIT = "Sentinel-2 cloudless, <a href=\"https://s2maps.eu\">EOX</a>, Copernicus 2016"
}

/** Le nom de la carte officielle d'un pays, s'il en publie une. */
fun official(land: String): String? = Atlas.of(land)?.name
