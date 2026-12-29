#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Écrit les fonds de carte d'Idfmium, dessinés pour les transports : tout ce qui n'aide pas à se repérer reste pâle.

    python3 tools/carte/construire.py [phosphor/assets]

Les tuiles sont celles d'OpenFreeMap (données OpenStreetMap), sans clé. Avec le dossier de Phosphor Icons, refait aussi la planche d'icônes des lieux.
"""
import json, os, sys

ICI = os.path.dirname(os.path.abspath(__file__))
SORTIE = os.path.join(ICI, "..", "..", "app", "src", "main", "assets", "carte")

JOUR = dict(
    fond="#F3F4F1", ville="#EDEFEE", eau="#A6D4EF", eau_texte="#3B7FAE", parc="#CDE7C4", bois="#BEDDB5", sable="#F2E9CF", sport="#BFE2BF", ecole="#F1EBDB", soin="#F6E3E3", commerce="#F7EDDD", industrie="#E8E9EC", cimetiere="#D3E3CC", piste="#DADDE3",
    bati="#E2E5E9", bati_bord="#D3D7DD", rue="#FFFFFF", rue_bord="#D9DDE3", grande="#FFF1C9", grande_bord="#E8D49A", auto="#FFDF9B", auto_bord="#E3BC68", sentier="#C9BFAE", voie="#C4CBD5", tunnel="#EDEFF1",
    nom="#1E2D42", nom2="#4A5A70", rue_nom="#5C6A7E", halo="#FFFFFF", parc_nom="#39763F", limite="#B9C0CC", poi="#53627A")
NUIT = dict(
    fond="#121922", ville="#151D27", eau="#0D2C47", eau_texte="#5C9CC8", parc="#15301F", bois="#132B1B", sable="#2A2719", sport="#17352A", ecole="#1F2028", soin="#2A1D23", commerce="#221F1D", industrie="#18202A", cimetiere="#182A20", piste="#26303D",
    bati="#1D2733", bati_bord="#283443", rue="#2B3746", rue_bord="#0F151D", grande="#3D4656", grande_bord="#10161E", auto="#5A5140", auto_bord="#12171E", sentier="#3A4452", voie="#37424F", tunnel="#1C2530",
    nom="#E4EAF3", nom2="#AEBBCC", rue_nom="#8D9BAE", halo="#0C1219", parc_nom="#7FC08A", limite="#3A4656", poi="#A9B6C8")

# classe : (icône, graisse, couleur, rang)
LIEUX = {
    "courses": ("shopping-cart-simple", "fill", "#D98200"), "magasin": ("bag", "fill", "#D98200"), "table": ("fork-knife", "fill", "#DB5B28"), "cafe": ("coffee", "fill", "#A96A34"), "verre": ("wine", "fill", "#A96A34"),
    "ecole": ("graduation-cap", "fill", "#4F69B8"), "livres": ("books", "fill", "#4F69B8"), "soin": ("first-aid", "fill", "#D33B48"), "pharmacie": ("pill", "fill", "#179053"), "parc": ("tree", "fill", "#36904A"), "sport": ("soccer-ball", "fill", "#1E8E86"),
    "musee": ("bank", "fill", "#8A55B4"), "scene": ("mask-happy", "fill", "#8A55B4"), "hotel": ("bed", "fill", "#5577BF"), "mairie": ("flag", "fill", "#66758B"), "poste": ("envelope-simple", "fill", "#66758B"), "culte": ("church", "fill", "#7F7468"), "toilettes": ("toilet", "fill", "#66758B"), "vue": ("camera", "fill", "#8A55B4"), "avion": ("airplane-tilt", "fill", "#4F69B8"),
}
CLASSES = [
    ("courses", ["grocery", "supermarket"], None), ("magasin", ["shop", "clothing_store", "department_store", "mall"], None), ("table", ["restaurant", "fast_food"], None), ("cafe", ["cafe", "bakery", "ice_cream"], None), ("verre", ["bar", "beer"], None),
    ("ecole", ["school", "college"], None), ("livres", ["library"], None), ("soin", ["hospital", "doctors"], None), ("pharmacie", ["pharmacy"], None), ("parc", ["park", "garden", "zoo"], None), ("sport", ["stadium", "swimming", "pitch", "golf"], None),
    ("musee", ["museum", "art_gallery", "castle", "monument"], None), ("scene", ["theatre", "cinema", "music"], None), ("hotel", ["lodging"], None), ("mairie", ["town_hall"], None), ("poste", ["post"], None), ("culte", ["place_of_worship"], None), ("vue", ["attraction", "aquarium", "amusement_park"], None),
]

def z(*p, base=1.0): return ["interpolate", ["exponential", base], ["zoom"], *p]
NOM = ["coalesce", ["get", "name:fr"], ["get", "name"]]
TUILES = "https://tiles.openfreemap.org"

def fond(c, relief=True):
    def f(i, couche, couleur, filtre=None, mini=None, **p): d = {"id": i, "type": "fill", "source": "monde", "source-layer": couche, "paint": {"fill-color": couleur, "fill-antialias": True, **p}}; d.update({"filter": filtre} if filtre else {}); d.update({"minzoom": mini} if mini else {}); return d
    def l(i, couche, couleur, large, filtre=None, mini=None, maxi=None, cap="round", **p): d = {"id": i, "type": "line", "source": "monde", "source-layer": couche, "layout": {"line-cap": cap, "line-join": "round"}, "paint": {"line-color": couleur, "line-width": large, **p}}; d.update({"filter": filtre} if filtre else {}); d.update({"minzoom": mini} if mini else {}); d.update({"maxzoom": maxi} if maxi else {}); return d
    def dans(champ, *v): return ["in", ["get", champ], ["literal", list(v)]]
    def pas_tunnel(*g): return ["all", ["!=", ["get", "brunnel"], "tunnel"], *g]
    rues = ("minor", "service", "track"); moyennes = ("tertiary", "secondary"); grandes = ("primary", "trunk")
    out = [
        {"id": "fond", "type": "background", "paint": {"background-color": c["fond"]}},
        f("ville", "landuse", c["ville"], dans("class", "residential", "suburb", "neighbourhood"), **{"fill-opacity": z(8, 0.4, 12, 1)}),
        f("herbe", "landcover", c["parc"], dans("class", "grass", "farmland"), **{"fill-opacity": z(8, 0.25, 13, ["match", ["get", "class"], "grass", 0.8, 0.22])}),
        f("bois", "landcover", c["bois"], dans("class", "wood"), **{"fill-opacity": z(7, 0.5, 12, 0.85)}),
        f("sable", "landcover", c["sable"], dans("class", "sand")),
        f("parc", "park", c["parc"], ["!=", ["get", "class"], "regional_park"], **{"fill-opacity": z(8, 0.35, 12, 0.8)}),
        f("ecole", "landuse", c["ecole"], dans("class", "school", "university", "college", "kindergarten"), 12), f("soin", "landuse", c["soin"], dans("class", "hospital"), 12), f("commerce", "landuse", c["commerce"], dans("class", "commercial", "retail"), 12), f("industrie", "landuse", c["industrie"], dans("class", "industrial", "railway"), 11), f("cimetiere", "landuse", c["cimetiere"], dans("class", "cemetery"), 11), f("sport", "landuse", c["sport"], dans("class", "stadium", "pitch", "playground", "track"), 13),
        f("eau", "water", c["eau"], ["!=", ["get", "brunnel"], "tunnel"]),
        l("ruisseau", "waterway", c["eau"], z(9, 0.6, 14, 2, 18, 9, base=1.4), ["!=", ["get", "brunnel"], "tunnel"], 9),
        f("aeroport", "aeroway", c["industrie"], ["==", ["geometry-type"], "Polygon"], 11), l("piste", "aeroway", c["piste"], z(11, 2, 14, 14, 17, 60, base=1.5), dans("class", "runway"), 10, cap="butt"), l("taxi", "aeroway", c["piste"], z(12, 1, 17, 16, base=1.5), dans("class", "taxiway"), 12, cap="butt"),
        f("bati", "building", c["bati"], None, 13.5, **{"fill-outline-color": c["bati_bord"], "fill-opacity": z(13.5, 0, 15, 1)}),
        # Tunnels, à peine visibles
        l("tunnel", "transportation", c["tunnel"], z(12, 1.5, 15, 6, 18, 22, base=1.5), ["all", ["==", ["get", "brunnel"], "tunnel"], dans("class", "motorway", "trunk", "primary", "secondary", "tertiary", "minor")], 12),
        # Chemins
        l("sentier", "transportation", c["sentier"], z(14.5, 0.8, 17, 2, 20, 5), pas_tunnel(dans("class", "path", "pedestrian"), ["!=", ["geometry-type"], "Polygon"], ["!=", ["get", "subclass"], "steps"]), 14.5, **{"line-dasharray": [2.4, 1.6], "line-opacity": 0.85}),
        l("escalier", "transportation", c["sentier"], z(15, 2.5, 18, 7), pas_tunnel(["==", ["get", "subclass"], "steps"]), 15.5, cap="butt", **{"line-dasharray": [0.35, 0.3]}),
        f("place", "transportation", c["rue"], ["all", ["==", ["geometry-type"], "Polygon"], dans("class", "pedestrian", "path")], 13, **{"fill-opacity": 0.8}),
        # Contours, puis remplissages
        l("rue-b", "transportation", c["rue_bord"], z(13, 0.8, 15, 5.5, 18, 21, base=1.5), pas_tunnel(dans("class", "minor", "service")), 13, **{"line-opacity": z(13, 0.3, 14, 1)}),
        l("moyenne-b", "transportation", c["rue_bord"], z(10, 0.8, 13, 3.6, 15, 9.5, 18, 27, base=1.5), pas_tunnel(dans("class", *moyennes)), 10),
        l("grande-b", "transportation", c["grande_bord"], z(8, 0.8, 12, 3.6, 15, 12, 18, 32, base=1.5), pas_tunnel(dans("class", *grandes), ["!=", ["get", "ramp"], 1]), 8),
        l("auto-b", "transportation", c["auto_bord"], z(6, 1, 10, 3.4, 13, 7, 16, 18, 18, 36, base=1.5), pas_tunnel(dans("class", "motorway"), ["!=", ["get", "ramp"], 1]), 6),
        l("bretelle-b", "transportation", c["rue_bord"], z(12, 1.4, 15, 6.5, 18, 20, base=1.5), pas_tunnel(["==", ["get", "ramp"], 1]), 12),
        l("rue", "transportation", c["rue"], z(12, 0.5, 13, 0.9, 15, 4, 18, 18.5, base=1.5), pas_tunnel(dans("class", "minor", "service")), 12.5),
        l("moyenne", "transportation", c["rue"], z(10, 0.4, 13, 2.4, 15, 7.6, 18, 24, base=1.5), pas_tunnel(dans("class", *moyennes)), 10),
        l("bretelle", "transportation", c["grande"], z(12, 0.8, 15, 4.8, 18, 17, base=1.5), pas_tunnel(["==", ["get", "ramp"], 1]), 12),
        l("grande", "transportation", c["grande"], z(8, 0.3, 12, 2.2, 15, 9.8, 18, 28.5, base=1.5), pas_tunnel(dans("class", *grandes), ["!=", ["get", "ramp"], 1]), 8),
        l("auto", "transportation", c["auto"], z(6, 0.4, 10, 2, 13, 5, 16, 15, 18, 32, base=1.5), pas_tunnel(dans("class", "motorway"), ["!=", ["get", "ramp"], 1]), 6),
        l("rail", "transportation", c["voie"], z(11, 0.5, 15, 1.4, 18, 3), pas_tunnel(dans("class", "rail")), 11, cap="butt"),
        l("rail-t", "transportation", c["voie"], z(15, 4, 18, 9), pas_tunnel(dans("class", "rail")), 15, cap="butt", **{"line-dasharray": [0.12, 0.9]}),
        l("limite", "boundary", c["limite"], z(5, 0.6, 12, 1.6), ["all", ["<=", ["get", "admin_level"], 6], ["!=", ["get", "maritime"], 1]], 5, **{"line-dasharray": [3, 2], "line-opacity": 0.55}),
    ]
    if relief: out.append({"id": "bati3d", "type": "fill-extrusion", "source": "monde", "source-layer": "building", "minzoom": 15, "filter": ["!=", ["get", "hide_3d"], True], "paint": {"fill-extrusion-color": c["bati"], "fill-extrusion-height": z(15, 0, 15.6, ["coalesce", ["get", "render_height"], 6]), "fill-extrusion-base": z(15, 0, 15.6, ["coalesce", ["get", "render_min_height"], 0]), "fill-extrusion-opacity": 0.72, "fill-extrusion-vertical-gradient": False}})
    return out

def noms(c, lieux=True):
    def s(i, couche, taille, couleur, police="Noto Sans Regular", filtre=None, mini=None, maxi=None, texte=NOM, layout=None, **p): d = {"id": i, "type": "symbol", "source": "monde", "source-layer": couche, "layout": {"text-field": texte, "text-font": [police], "text-size": taille, "text-max-width": 8, **(layout or {})}, "paint": {"text-color": couleur, "text-halo-color": c["halo"], "text-halo-width": 1.3, "text-halo-blur": 0.2, **p}}; d.update({"filter": filtre} if filtre else {}); d.update({"minzoom": mini} if mini else {}); d.update({"maxzoom": maxi} if maxi else {}); return d
    ligne = {"symbol-placement": "line", "text-max-angle": 30, "text-padding": 6}
    out = [
        s("eau-nom", "water_name", z(10, 11, 16, 14), c["eau_texte"], "Noto Sans Italic", ["==", ["geometry-type"], "Point"], 11), s("eau-ligne", "waterway", 12, c["eau_texte"], "Noto Sans Italic", None, 13, layout={**ligne, "text-letter-spacing": 0.12, "symbol-spacing": 420}), s("lac-ligne", "water_name", 12, c["eau_texte"], "Noto Sans Italic", ["==", ["geometry-type"], "LineString"], 12, layout={**ligne, "text-letter-spacing": 0.12, "symbol-spacing": 420}),
        s("rue-nom", "transportation_name", z(14.5, 10, 18, 13.5), c["rue_nom"], filtre=["in", ["get", "class"], ["literal", ["minor", "service", "path", "pedestrian"]]], mini=15.2, layout={**ligne, "symbol-spacing": 320}),
        s("moyenne-nom", "transportation_name", z(12.5, 10, 18, 14), c["rue_nom"], filtre=["in", ["get", "class"], ["literal", ["tertiary", "secondary", "primary", "trunk"]]], mini=13.4, layout={**ligne, "symbol-spacing": 380}),
        s("numero", "housenumber", 10, c["nom2"], mini=17.6, texte=["get", "housenumber"], **{"text-opacity": 0.8}),
    ]
    if lieux:
        cas = ["match", ["get", "class"]]
        for n, cl, _ in CLASSES: cas += [cl, n]
        cas.append(""); connus = [k for _, cl, _ in CLASSES for k in cl]; couleurs = ["match", ["get", "class"]]
        for n, cl, _ in CLASSES: couleurs += [cl, LIEUX[n][2]]
        couleurs.append(c["poi"])
        for i, (rang, mini) in enumerate([(12, 14.6), (40, 16), (999, 17)]):
            bas = [-1, 12, 40][i]
            d = s("lieu%d" % i, "poi", 11, c["poi"] if c is NUIT else couleurs, "Noto Sans Regular", ["all", ["in", ["get", "class"], ["literal", connus]], [">", ["get", "rank"], bas], ["<=", ["get", "rank"], rang], ["has", "name"]], mini, layout={"icon-image": cas, "icon-size": 0.86, "text-anchor": "left", "text-offset": [0.95, 0], "text-max-width": 9, "text-optional": True, "text-justify": "left", "symbol-sort-key": ["get", "rank"], "icon-padding": 3, "text-padding": 3})
            out.append(d)
    out += [
        s("parc-nom", "park", 11.5, c["parc_nom"], "Noto Sans Italic", ["has", "name"], 13.5), s("avion", "aerodrome_label", 12.5, "#4F69B8" if c is JOUR else "#A8BBF2", "Noto Sans Bold", ["has", "iata"], 9.5, layout={"icon-image": "avion", "text-anchor": "top", "text-offset": [0, 0.8]}),
        s("quartier", "place", z(12, 10.5, 16, 14), c["nom2"], "Noto Sans Bold", ["in", ["get", "class"], ["literal", ["suburb", "neighbourhood", "quarter", "hamlet", "isolated_dwelling"]]], 12.2, 16.5, layout={"text-letter-spacing": 0.06, "text-max-width": 7}, **{"text-opacity": 0.85}),
        s("village", "place", z(9, 10, 13, 13.5, 16, 17), c["nom2"], "Noto Sans Bold", ["==", ["get", "class"], "village"], 10.2), s("bourg", "place", z(8, 10.5, 12, 14, 16, 19), c["nom"], "Noto Sans Bold", ["==", ["get", "class"], "town"], 8.6, 16.5), s("grande-ville", "place", z(4, 11, 8, 15, 12, 20, 15, 25), c["nom"], "Noto Sans Bold", ["==", ["get", "class"], "city"], 4, 14.5),
        s("pays", "place", z(3, 11, 7, 16), c["nom"], "Noto Sans Bold", ["==", ["get", "class"], "country"], 2, 7),
    ]
    return out

OSM = '<a href="https://openfreemap.org">OpenFreeMap</a> © <a href="https://www.openmaptiles.org/">OpenMapTiles</a> <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
def style(nom, sources, couches): return {"version": 8, "name": "Idfmium " + nom, "sources": sources, "sprite": "asset://carte/lieux", "glyphs": TUILES + "/fonts/{fontstack}/{range}.pbf", "transition": {"duration": 220, "delay": 0}, "light": {"anchor": "viewport", "color": "#ffffff", "intensity": 0.18, "position": [1.2, 210, 35]}, "layers": couches}
MONDE = {"monde": {"type": "vector", "url": TUILES + "/planet", "attribution": OSM}}
def image(url, attribution, maxi=19, taille=256): return {"image": {"type": "raster", "tiles": [url] if isinstance(url, str) else url, "tileSize": taille, "maxzoom": maxi, "attribution": attribution}}
def ign(couche, fmt, maxi): return "https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=%s&STYLE=normal&FORMAT=image/%s&TILEMATRIXSET=PM&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}" % (couche, fmt)
IGN = '© <a href="https://geoservices.ign.fr/">IGN</a>'; CARTO = '© <a href="https://carto.com/attributions">CARTO</a> © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
PHOTO = dict(NUIT, nom="#FFFFFF", nom2="#F1F5FA", rue_nom="#FFFFFF", halo="#1A2430CC", parc_nom="#D6F2D2", eau_texte="#D3ECFF", poi="#FFFFFF")
raster = [{"id": "fond", "type": "background", "paint": {"background-color": "#DDE2DD"}}, {"id": "image", "type": "raster", "source": "image", "paint": {"raster-fade-duration": 150}}]
nuit_raster = [{"id": "fond", "type": "background", "paint": {"background-color": "#121922"}}, raster[1]]
routes = [{"id": "photo-rues", "type": "line", "source": "monde", "source-layer": "transportation", "minzoom": 13, "filter": ["in", ["get", "class"], ["literal", ["minor", "tertiary", "secondary", "primary", "trunk", "motorway"]]], "layout": {"line-cap": "round", "line-join": "round"}, "paint": {"line-color": "#FFFFFF", "line-opacity": 0.32, "line-width": z(13, 1, 16, 5, 19, 20, base=1.5)}}]
STYLES = {
    "plan-jour": style("Jour", MONDE, fond(JOUR) + noms(JOUR)), "plan-nuit": style("Nuit", MONDE, fond(NUIT) + noms(NUIT)),
    "satellite": style("Satellite", {**image(ign("ORTHOIMAGERY.ORTHOPHOTOS", "jpeg", 19), IGN), **MONDE}, raster + routes + noms(PHOTO, False)),
    "ign": style("Plan IGN", image(ign("GEOGRAPHICALGRIDSYSTEMS.PLANIGNV2", "png", 19), IGN), raster),
    "carto-jour": style("CARTO", image(["https://%s.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}@2x.png" % s for s in "abc"], CARTO, 20, 256), raster), "carto-nuit": style("CARTO nuit", image(["https://%s.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}@2x.png" % s for s in "abc"], CARTO, 20, 256), nuit_raster),
}

def icones(source):
    """La planche des lieux : un rond de couleur, un dessin blanc. Dessinée par Chrome."""
    from playwright.sync_api import sync_playwright
    for echelle, suffixe in ((1, ""), (2, "@2x")):
        page = "<style>*{margin:0}body{width:%dpx;background:transparent}div{position:absolute;width:22px;height:22px}</style>" % (23 * len(LIEUX)); index = {}
        for i, (n, (ic, g, coul)) in enumerate(LIEUX.items()):
            svg = open(os.path.join(source, g, "%s-%s.svg" % (ic, g)), encoding="utf-8").read(); corps = svg[svg.index(">") + 1:svg.rindex("</svg>")]
            page += '<div style="left:%dpx;top:0"><svg width="22" height="22" viewBox="0 0 22 22"><circle cx="11" cy="11" r="10.4" fill="#fff"/><circle cx="11" cy="11" r="9.2" fill="%s"/><g transform="translate(4.6 4.6) scale(.05)" fill="#fff">%s</g></svg></div>' % (i * 23, coul, corps)
            index[n] = {"x": i * 23 * echelle, "y": 0, "width": 22 * echelle, "height": 22 * echelle, "pixelRatio": echelle}
        with sync_playwright() as p:
            b = p.chromium.launch(executable_path=os.environ.get("CHROME", "/usr/bin/google-chrome"), args=["--no-sandbox"]); pg = b.new_page(viewport={"width": 23 * len(LIEUX), "height": 22}, device_scale_factor=echelle); pg.set_content(page); pg.screenshot(path=os.path.join(SORTIE, "lieux%s.png" % suffixe), omit_background=True); b.close()
        json.dump(index, open(os.path.join(SORTIE, "lieux%s.json" % suffixe), "w"), separators=(",", ":"))

if __name__ == "__main__":
    os.makedirs(SORTIE, exist_ok=True)
    for n, s in STYLES.items(): json.dump(s, open(os.path.join(SORTIE, n + ".json"), "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    if len(sys.argv) > 1: icones(sys.argv[1])
    print({f: os.path.getsize(os.path.join(SORTIE, f)) for f in sorted(os.listdir(SORTIE))})
