#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Dessine l'icône d'Around : un globe, un repère de carte, et un train qui en fait le tour.

    python3 tools/affiches/logo.py

Écrit l'icône d'Android (fond, dessin, version d'une seule couleur), Logo.kt pour l'application, et docs/images/icone.png.
Les terres viennent de Natural Earth, dans le domaine public.
"""
import json, math, os, subprocess, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "donnees"))
from commun import RACINE, lire, simplifier

RES = os.path.join(RACINE, "app", "src", "main", "res", "drawable")
KIT = os.path.join(RACINE, "app", "src", "main", "kotlin", "io", "github", "joynix28", "idfmium", "ui", "kit", "Logo.kt")
# Le globe : centre, rayon, et le point de la Terre que l'on voit de face. L'anneau : ses deux rayons, et son penchant.
CX, CY, R, NORD, EST = 54, 53.4, 23.8, math.radians(33), math.radians(10)
RX, RY, PENTE = 31.4, 11.4, math.radians(-19)
NUIT, BLANC = "#0B2C80", "#FFFFFF"


# --- Géométrie

def face(lon, lat):
    """Un lieu de la Terre, vu de l'espace : à droite, en haut, vers nous."""
    f, l = math.radians(lat), math.radians(lon) - EST
    return math.cos(f) * math.sin(l), math.cos(NORD) * math.sin(f) - math.sin(NORD) * math.cos(f) * math.cos(l), math.sin(NORD) * math.sin(f) + math.cos(NORD) * math.cos(f) * math.cos(l)


def lieu(lon, lat): x, y, _ = face(lon, lat); return CX + R * x, CY - R * y
def trace(p, ferme=False): return "M" + "L".join(f"{x:.2f},{y:.2f}" for x, y in p) + ("z" if ferme else "")
def rond(x, y, r): return f"M{x - r:.2f},{y:.2f}a{r:.2f},{r:.2f} 0 1,0 {2 * r:.2f},0a{r:.2f},{r:.2f} 0 1,0 {-2 * r:.2f},0z"


def terres():
    out = []
    for f in json.loads(lire("https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_110m_land.geojson"))["features"]:
        g = f["geometry"]
        for poly in (g["coordinates"] if g["type"] == "MultiPolygon" else [g["coordinates"]]):
            a = poly[0]; fin = [(x + (u - x) * k / n, y + (v - y) * k / n) for (x, y), (u, v) in zip(a, a[1:]) for n in [max(1, int(max(abs(u - x), abs(v - y)) / 3))] for k in range(n)]
            q = [face(*p) for p in fin]
            if all(z < 0 for _, _, z in q): continue
            # Ce qui passe derrière le globe s'arrête à son bord.
            s = [(x / m, y / m) for x, y, z in q for m in [math.hypot(x, y) if z < 0 else 1]]
            # simplifier compte en mètres, sur des degrés : l'unité du dessin y tient lieu de degré.
            s = simplifier([(y * R, x * R) for x, y in s], 0.22 * 111_000, ferme=True); s = [(CX + x, CY - y) for y, x in s]
            aire = abs(sum(p[0] * r[1] - r[0] * p[1] for p, r in zip(s, s[1:] + s[:1]))) / 2
            if aire > 1 and len(s) > 2: out.append((aire, s))
    return "".join(trace(s, True) for _, s in sorted(out, key=lambda x: -x[0]))


def meridiens():
    out = []
    for ligne in [[(lo, la) for la in range(-80, 81, 5)] for lo in range(-180, 180, 30)] + [[(lo, la) for lo in range(-180, 181, 5)] for la in range(-60, 61, 30)]:
        vu = []
        for p in ligne + [None]:
            if p and face(*p)[2] > 0: vu.append(lieu(*p))
            else: out += [vu] if len(vu) > 1 else []; vu = []
    return "".join(trace(p) for p in out)


def rail(t, ecart=0.0):
    """Un point de l'anneau, à [t] degrés. @param ecart au-dessus de la voie."""
    def e(t): x, y = RX * math.cos(math.radians(t)), RY * math.sin(math.radians(t)); return CX + x * math.cos(PENTE) - y * math.sin(PENTE), CY + x * math.sin(PENTE) + y * math.cos(PENTE)
    (x, y), (u, v) = e(t), e(t - 0.4); q = math.hypot(u - x, v - y); return x + (v - y) / q * ecart, y - (u - x) / q * ecart


def arc(a, b, ecart=0.0, n=36): return [rail(a + (b - a) * k / n, ecart) for k in range(n + 1)]


def gelule(a, b, demi, ecart=0.0):
    """Une gélule pleine, couchée sur la voie : la caisse d'un train, ou une de ses fenêtres."""
    def bout(t):
        x, y = rail(t, ecart); u, v = rail(t, ecart + demi); w = math.atan2(v - y, u - x); return [(x + demi * math.cos(w + math.pi * k / 10), y + demi * math.sin(w + math.pi * k / 10)) for k in range(1, 10)]
    (x, y), nez, dos = rail(a, ecart), bout(b), bout(a)
    return arc(a, b, ecart + demi) + nez + arc(b, a, ecart - demi) + [(2 * x - u, 2 * y - v) for u, v in dos]


# --- Le dessin, morceau par morceau : chemin, puis fond, trait, épaisseur, transparence

def degrade(sorte, a, b, *couleurs): return dict(sorte=sorte, a=a, b=b, couleurs=couleurs)
TETE, QUEUE, FENETRES = 55, 128, (121.5, 108.5, 95.5, 82.5)
MER = degrade("rond", (CX - 0.32 * R, CY - 0.48 * R), 1.7 * R, (0, "#B5E3FF"), (0.5, "#4FA0F7"), (1, "#1A5ACB"))
TERRE = degrade("droit", (CX - 0.6 * R, CY - R), (CX + 0.6 * R, CY + R), (0, "#C4F2B4"), (1, "#57C98A"))
GLOBE = [dict(d=rond(CX, CY, R), fond=MER), dict(d=meridiens(), trait=BLANC, large=0.5, voile=0.3), dict(d=terres(), fond=TERRE)]
BORD = [dict(d=rond(CX, CY, R - 0.35), trait=BLANC, large=0.7, voile=0.45)]
px, py = lieu(2.3, 48.8); EPINGLE = lambda k: f"M{px:.2f},{py:.2f}" + "c{:.2f},{:.2f} {:.2f},{:.2f} {:.2f},{:.2f}".format(*(k * v for v in (-1.6, -3.6, -7.4, -7.6, -7.4, -13.4))) + "a{0:.2f},{0:.2f} 0 1,1 {1:.2f},0".format(k * 7.4, k * 14.8) + "c{:.2f},{:.2f} {:.2f},{:.2f} {:.2f},{:.2f}z".format(*(k * v for v in (0, 5.8, -5.8, 9.8, -7.4, 13.4)))
TRAIN = [dict(d=trace(arc(QUEUE, TETE)), trait=NUIT, large=10.8), dict(d=trace(arc(QUEUE, TETE)), trait=BLANC, large=8.4), dict(d=trace(arc(QUEUE, TETE + 3, -2.6)), trait=NUIT, large=1, voile=0.9)] + [dict(d=trace(arc(t + 1.7, t - 1.7, 1, 6)), trait="#1F66E0", large=3.5) for t in FENETRES] + [dict(d=trace(arc(66, 57.6, 1, 10)), trait=NUIT, large=4)]
DESSIN = [dict(d=trace(arc(180, 360)), trait="#C48A10", large=4.2)] + GLOBE + [dict(d=trace(arc(0, 180, -1.6)), trait=NUIT, large=7, voile=0.25, coupe=True), dict(d=trace(arc(QUEUE, TETE, -1.9)), trait=NUIT, large=11, voile=0.25, coupe=True)] + BORD \
    + [dict(d=trace(arc(-1, 181)), trait="#FFC83A", large=4.2)] + [dict(d=rond(*rail(t), 3.2), fond=BLANC, trait=NUIT, large=1.7) for t in (176, 14)] + [dict(d=EPINGLE(0.62), fond="#EB3B52", trait=BLANC, large=1.2), dict(d=rond(px, py - 8.25, 1.8), fond=BLANC)] + TRAIN
FOND = [dict(d="M0,0h108v108h-108z", fond=degrade("droit", (13, 0), (95, 108), (0, "#3D8BFF"), (1, "#0A2C86"))), dict(d=rond(CX, CY, 1.5 * R), fond=degrade("rond", (CX, CY), 1.5 * R, (0.5, "#8C8CC4FF"), (1, "#008CC4FF")))]
# D'une seule couleur, le train et le repère se détachent par des vides.
DERRIERE = [[rail(t) for t in range(180, 361, 2) if math.dist(rail(t), (CX, CY)) > R + 2 and (t < 270) == gauche] for gauche in (True, False)]
SEUL = [dict(d=trace(p), trait=BLANC, large=3.4, voile=0.55) for p in DERRIERE] + [dict(d=rond(CX, CY, R), fond=BLANC, voile=0.28), dict(d=next(p["d"] for p in GLOBE if p.get("fond") is TERRE), fond=BLANC, voile=0.35), dict(d=trace(arc(-1, 42)), trait=BLANC, large=3.4), dict(d=trace(arc(141, 181)), trait=BLANC, large=3.4),
        dict(d=trace(gelule(QUEUE, TETE, 4.8), True) + "".join(trace(gelule(t + 1.7, t - 1.7, 1.7, 0.8), True) for t in FENETRES) + trace(gelule(66, 58, 1.9, 0.8), True), fond=BLANC, trous=True), dict(d=EPINGLE(0.62) + rond(px, py - 8.25, 2), fond=BLANC, trous=True)]

# Dans la barre d'état, seize points de haut : le globe, le train, et rien d'autre.
NOTE = [dict(d="M0,0h108v108h-108z" + trace(gelule(QUEUE, TETE, 8), True), fond=BLANC, trous=True, coupe=True), dict(d=trace(gelule(QUEUE, TETE, 5.6), True) + "".join(trace(gelule(t + 2.6, t - 2.6, 2.1, 0.5), True) for t in (116, 98, 80)), fond=BLANC, trous=True), dict(d=trace(arc(-1, 40)), trait=BLANC, large=4.6), dict(d=trace(arc(143, 181)), trait=BLANC, large=4.6)] + [dict(d=trace(p), trait=BLANC, large=4.6) for p in DERRIERE]


# --- Écrire

def svg(morceaux, cadre=(0, 0, 108, 108)):
    defs, out = "", ""
    for i, m in enumerate(morceaux):
        f = m.get("fond", "none")
        if isinstance(f, dict):
            stops = "".join('<stop offset="{}" stop-color="#{}" stop-opacity="{:.2f}"/>'.format(o, c[-6:], int(c[1:3], 16) / 255 if len(c) == 9 else 1) for o, c in f["couleurs"])
            defs += (f'<radialGradient id="g{i}" gradientUnits="userSpaceOnUse" cx="{f["a"][0]:.2f}" cy="{f["a"][1]:.2f}" r="{f["b"]:.2f}">{stops}</radialGradient>' if f["sorte"] == "rond" else f'<linearGradient id="g{i}" gradientUnits="userSpaceOnUse" x1="{f["a"][0]:.2f}" y1="{f["a"][1]:.2f}" x2="{f["b"][0]:.2f}" y2="{f["b"][1]:.2f}">{stops}</linearGradient>'); f = f"url(#g{i})"
        out += f'<path d="{m["d"]}" fill="{f}" fill-rule="{"evenodd" if m.get("trous") else "nonzero"}" stroke="{m.get("trait", "none")}" stroke-width="{m.get("large", 0)}" stroke-linecap="round" stroke-linejoin="round" opacity="{m.get("voile", 1)}"' + (' clip-path="url(#rond)"' if m.get("coupe") else "") + "/>"
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{" ".join(map(str, cadre))}"><defs><clipPath id="rond"><circle cx="{CX}" cy="{CY}" r="{R}"/></clipPath>{defs}</defs>{out}</svg>'


def android(nom, quoi, morceaux, cadre=None):
    """@param cadre la partie du dessin que l'on garde : coin et côté."""
    out = ""
    for m in morceaux:
        f = m.get("fond"); a = f'android:pathData="{m["d"]}"' + (f' android:fillAlpha="{m["voile"]}"' if f and "voile" in m else "") + (' android:fillType="evenOdd"' if m.get("trous") else "") + (f' android:strokeColor="{m["trait"]}" android:strokeWidth="{m["large"]}" android:strokeLineCap="round" android:strokeLineJoin="round"' + (f' android:strokeAlpha="{m["voile"]}"' if "voile" in m else "") if "trait" in m else "")
        if isinstance(f, dict):
            ou = f'android:type="radial" android:centerX="{f["a"][0]:.2f}" android:centerY="{f["a"][1]:.2f}" android:gradientRadius="{f["b"]:.2f}"' if f["sorte"] == "rond" else f'android:type="linear" android:startX="{f["a"][0]:.2f}" android:startY="{f["a"][1]:.2f}" android:endX="{f["b"][0]:.2f}" android:endY="{f["b"][1]:.2f}"'
            p = f'<path {a}><aapt:attr name="android:fillColor"><gradient {ou}>' + "".join(f'<item android:offset="{o}" android:color="{c}" />' for o, c in f["couleurs"]) + "</gradient></aapt:attr></path>"
        else: p = f"<path {a}" + (f' android:fillColor="{f}"' if f else "") + " />"
        out += "    " + (f'<group><clip-path android:pathData="{rond(CX, CY, R)}" />{p}</group>' if m.get("coupe") else p) + "\n"
    taille, cote = (108, 108) if cadre is None else (24, cadre[2])
    if cadre: out = f'    <group android:translateX="{-cadre[0]:.2f}" android:translateY="{-cadre[1]:.2f}">\n{out}    </group>\n'
    with open(os.path.join(RES, nom), "w", encoding="utf-8", newline="\n") as f: f.write(f'<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="{taille}dp" android:height="{taille}dp" android:viewportWidth="{cote:.2f}" android:viewportHeight="{cote:.2f}"' + (' android:tint="#FFFFFF"' if cadre else "") + f'>\n    <!-- {quoi} Écrit par tools/affiches/logo.py. -->\n{out}</vector>\n')


def kotlin(morceaux):
    """Les mêmes morceaux, en instructions pour Compose."""
    c = lambda s: "Color(0x{}{})".format("FF" if len(s) == 7 else "", s[1:]); out = ""
    def pinceau(f):
        if not isinstance(f, dict): return f"SolidColor({c(f)})"
        s = ", ".join(f"{o}f to {c(k)}" for o, k in f["couleurs"]); return f"Brush.radialGradient({s}, center = Offset({f['a'][0]:.2f}f, {f['a'][1]:.2f}f), radius = {f['b']:.2f}f)" if f["sorte"] == "rond" else f"Brush.linearGradient({s}, start = Offset({f['a'][0]:.2f}f, {f['a'][1]:.2f}f), end = Offset({f['b'][0]:.2f}f, {f['b'][1]:.2f}f))"
    for m in morceaux:
        if isinstance(m, str): out += f"        {m}\n"; continue
        plein = f"fill = {pinceau(m['fond'])}" if "fond" in m else "fill = null"; trait = f"line = {c(m['trait'])}, wide = {m['large']}f" if "trait" in m else ""; voile = f"alpha = {m['voile']}f" if "voile" in m else ""
        out += "        draw(" + ", ".join(x for x in (f'"{m["d"]}"', plein, trait, voile, "inside = true" if m.get("coupe") else "") if x) + ")\n"
    return out


def vecteur(corps, cadre): x0, y0, w, h = cadre; return f"ImageVector.Builder(defaultWidth = 96.dp, defaultHeight = {96 * h / w:.1f}.dp, viewportWidth = {w:.2f}f, viewportHeight = {h:.2f}f).apply {{ addGroup(translationX = {-x0:.2f}f, translationY = {-y0:.2f}f)\n{kotlin(corps)}        clearGroup() }}.build()"


if __name__ == "__main__":
    android("ic_launcher_background.xml", "Le ciel autour du globe.", FOND); android("ic_launcher_foreground.xml", "Le globe, un repère, et un train qui en fait le tour.", DESSIN); android("ic_launcher_mono.xml", "La même, d'une seule couleur, pour les icônes à thème.", SEUL)
    android("ic_note.xml", "Dans la barre d'état.", NOTE, (CX - RX - 3, CY - RX - 3, 2 * (RX + 3)))
    m = 6; tout = (CX - RX - m, CY - R - m, 2 * (RX + m), 2 * (R + m) - 2)
    with open(KIT, "w", encoding="utf-8", newline="\n") as f:
        f.write("// SPDX-License-Identifier: MIT\n// Écrit par tools/affiches/logo.py. Ne pas modifier à la main.\npackage io.github.joynix28.idfmium.ui.kit\n\n" + "".join(f"import androidx.compose.ui.{x}\n" for x in ("geometry.Offset", "graphics.Brush", "graphics.Color", "graphics.SolidColor", "graphics.StrokeCap", "graphics.StrokeJoin", "graphics.vector.ImageVector", "graphics.vector.addPathNodes", "unit.dp")))
        f.write("\nobject Logo {\n    private const val DISC = \"" + rond(CX, CY, R) + """\"
    /** @param inside coupé au bord du globe. */
    private fun ImageVector.Builder.draw(d: String, fill: Brush?, line: Color? = null, wide: Float = 0f, alpha: Float = 1f, inside: Boolean = false) { if (inside) addGroup(clipPathData = addPathNodes(DISC)); addPath(addPathNodes(d), fill = fill, fillAlpha = alpha, stroke = line?.let(::SolidColor), strokeAlpha = alpha, strokeLineWidth = wide, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round); if (inside) clearGroup() }
""")
        f.write("    private fun ImageVector.Builder.globe() {\n" + kotlin(GLOBE) + "    }\n    private fun ImageVector.Builder.rim() {\n" + kotlin(BORD) + "    }\n")
        i, j = DESSIN.index(GLOBE[0]), DESSIN.index(BORD[0]); suite = DESSIN[:i] + ["globe()"] + DESSIN[i + len(GLOBE):j] + ["rim()"] + DESSIN[j + 1:]
        f.write("    /** Le globe, son repère, et le train qui en fait le tour. */\n    val around: ImageVector by lazy { " + vecteur(suite, tout) + " }\n    /** Le globe seul : le « o » du nom. */\n    val world: ImageVector by lazy { " + vecteur(["globe()", "rim()"], (CX - R, CY - R, 2 * R, 2 * R)) + " }\n}\n")
    # L'image du README : l'icône comme un téléphone la montre, coins arrondis.
    s = svg(FOND + DESSIN, (18, 18, 72, 72)).replace("</defs>", '<clipPath id="coins"><rect x="18" y="18" width="72" height="72" rx="17"/></clipPath></defs><g clip-path="url(#coins)">', 1).replace("</svg>", "</g></svg>")
    for t, nom in ((512, os.path.join(RACINE, "docs", "images", "icone.png")),): subprocess.run(["rsvg-convert", "-w", str(t), "-h", str(t), "-o", nom], input=s.encode(), check=True); print(nom, os.path.getsize(nom) // 1024, "ko")
