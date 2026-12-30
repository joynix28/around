#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Compose les images du README à partir des écrans dessinés par tools/apercu.

    affiches.py <écrans> <sortie> <langue> [partout]    « partout » : seulement l'image de la mappemonde
    affiches.py widgets <sortie> <photos> [préfixe]

<écrans> contient les images de « apercu vitrine voyages fiche partout », dans cette langue. Demande Chrome.
"""
import base64, io, os, re, subprocess, sys, tempfile
from PIL import Image, ImageDraw

ICI = os.path.dirname(os.path.abspath(__file__)); RES = os.path.join(ICI, "..", "..", "app", "src", "main", "res", "font")
CHROME = os.environ.get("CHROME", "google-chrome")

CSS = """
%s
* { box-sizing: border-box; margin: 0; padding: 0 }
body { width: %dpx; height: %dpx; font-family: Archivo, sans-serif; background: transparent; -webkit-font-smoothing: antialiased }
.fond { position: relative; width: 100%%; height: 100%%; border-radius: 44px; overflow: hidden }
.fond > svg { position: absolute; inset: 0; width: 100%%; height: 100%% }
.tel { position: absolute; background: #0A0F17; border-radius: 46px; padding: 8px; box-shadow: 0 34px 70px rgba(0,0,0,.42), 0 6px 16px rgba(0,0,0,.28), inset 0 0 0 1.2px rgba(255,255,255,.22) }
.tel .vue { position: relative; width: 100%%; height: 100%%; border-radius: 38px; overflow: hidden; background: #fff }
.tel img { display: block; width: 100%% }
.tel .haut { position: absolute; left: 0; right: 0; top: 0; padding: 9px 20px 0 24px; display: flex; justify-content: space-between; font-weight: 700; font-size: 11.5px; letter-spacing: .1px }
.tel .haut svg { height: 10.5px }
.mot { position: absolute; color: #fff; font-weight: 700; font-size: 27px; letter-spacing: -.3px; text-align: center }
.mot small { display: block; font-weight: 400; font-size: 17px; opacity: .86; letter-spacing: 0; margin-top: 3px }
"""
ETAT = '<svg viewBox="0 0 58 14" fill="{c}"><path d="M1 13h2.6V9.4H1zM5.4 13H8V6.8H5.4zM9.8 13h2.6V4H9.8zM14.2 13h2.6V1h-2.6z"/><path d="M27.5 2.2c-3 0-5.8 1.1-7.9 3l1.5 1.7a9.6 9.6 0 0 1 12.8 0l1.5-1.7a11.8 11.8 0 0 0-7.9-3zm0 4.4c-1.8 0-3.5.7-4.8 1.8l1.5 1.7a5 5 0 0 1 6.6 0l1.5-1.7a7.300 7.300 0 0 0-4.800-1.800zm0 4.200a2.600 2.600 0 0 0-1.700.700l1.700 1.900 1.700-1.900a2.600 2.600 0 0 0-1.700-.700z"/><path d="M42.500 2.200h10.400a2.200 2.200 0 0 1 2.200 2.200v5.200a2.200 2.200 0 0 1-2.200 2.200H42.500a2.200 2.200 0 0 1-2.200-2.200V4.400a2.200 2.200 0 0 1 2.200-2.200zm13.600 3.300h.500a.900.900 0 0 1 .900.900v1.200a.900.900 0 0 1-.900.900h-.500z"/></svg>'


def police():
    """Les caractères de l'application, dans leurs quatre graisses."""
    return "\n".join(f"@font-face {{ font-family: Archivo; font-weight: {g}; src: url(data:font/ttf;base64,{base64.b64encode(open(os.path.join(RES, f'archivo_{n}.ttf'), 'rb').read()).decode()}) }}" for n, g in (("regular", 400), ("medium", 500), ("bold", 700), ("black", 800)))


def telephone(image, x, y, large, clair=True, tourne=0, haut=None, heure="8:30"):
    """Un écran dans son téléphone. @param haut la hauteur montrée, si ce n'est pas tout l'écran."""
    i = Image.open(image); h = haut or round((large - 16) * i.height / i.width) + 16; b = base64.b64encode(open(image, "rb").read()).decode(); c = "#0C1A2B" if clair else "#FFFFFF"
    barre = f'<div class="haut" style="color:{c}"><span>{heure}</span>{ETAT.format(c=c)}</div>' if heure else ""
    return f'<div class="tel" style="left:{x}px;top:{y}px;width:{large}px;height:{h}px;transform:rotate({tourne}deg)"><div class="vue"><img src="data:image/png;base64,{b}">{barre}</div></div>'


def ligne(d, couleur, w=15, gares=()):
    """Une ligne du plan, derrière les téléphones, avec ses gares."""
    return f'<path d="{d}" fill="none" stroke="{couleur}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="{w * .78}" fill="#fff" stroke="{couleur}" stroke-width="{w * .42}"/>' for x, y in gares)


def rendre(html, sortie, w, h, k=2, qualite=88):
    with tempfile.TemporaryDirectory() as d:
        p = os.path.join(d, "a.html"); q = os.path.join(d, "a.png"); open(p, "w", encoding="utf-8").write(f"<!doctype html><meta charset=utf-8><style>{CSS % (police(), w, h)}</style><body>{html}</body>")
        subprocess.run([CHROME, "--headless=new", "--no-sandbox", "--disable-gpu", "--hide-scrollbars", f"--force-device-scale-factor={k}", f"--window-size={w},{h}", "--default-background-color=00000000", "--virtual-time-budget=6000", "--run-all-compositor-stages-before-draw", f"--screenshot={q}", "file://" + p], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        Image.open(q).convert("RGBA").crop((0, 0, w * k, h * k)).save(sortie, "WEBP", quality=qualite, method=6)
    print(os.path.basename(sortie), os.path.getsize(sortie) // 1024, "ko")


def fond(contenu, couleurs, dessin=""): return f'<div class="fond" style="background:{couleurs}"><svg viewBox="0 0 1200 {HAUT}" preserveAspectRatio="none">{dessin}</svg>{contenu}</div>'


HAUT = 660
EMAIL = "linear-gradient(158deg,#1E5BD0 0%,#12429B 46%,#0A2A68 100%)"; NUIT = "linear-gradient(158deg,#16305F 0%,#0B1A38 55%,#060D1F 100%)"; VIOLET = "linear-gradient(158deg,#8B2FA8 0%,#5B1585 50%,#33095A 100%)"; VERT = "linear-gradient(158deg,#0E9A63 0%,#06704A 48%,#03442F 100%)"


def partout(e, s, l):
    """Où ça marche : la mappemonde, la France, et un pays lointain, la nuit."""
    f = lambda n: os.path.join(e, n + ".png")
    rendre(fond(telephone(f("partout-monde"), 90, 44, 346) + telephone(f("partout-france"), 427, 44, 346) + telephone(f("partout-japon"), 764, 44, 346, clair=False), EMAIL, ligne("M-30 560H1240", "#FFBE00", 15)), os.path.join(s, "partout.webp"), 1200, HAUT)


def tout(e, s, l):
    fr = l == "fr"; f = lambda n: os.path.join(e, n + ".png")
    # L'accueil : choisir, savoir où monter, attendre.
    rendre(fond(telephone(f("voyages-paris"), 58, 86, 330, tourne=-3.2) + telephone(f("vitrine-ecran"), 812, 86, 330, clair=False, tourne=3.2) + telephone(f("vitrine-detail"), 420, 40, 360), EMAIL,
        ligne("M-30 150H150Q210 150 250 190L330 270Q370 310 430 310H820Q880 310 920 350L1010 440Q1050 480 1110 480H1240", "#FFBE00", gares=[(95, 150), (1150, 480)]) + ligne("M-30 560H210Q270 560 310 520L470 360Q510 320 510 260V-30", "#FF5A3C", gares=[(28, 560)]) + ligne("M1240 90H1010Q950 90 910 130L700 340Q660 380 660 440V700", "#7BC8F0", gares=[(1168, 90)]) + ligne("M-30 330H60Q110 330 150 370L330 550Q370 590 430 590H1240", "#6ECA97", gares=[(28, 330), (1172, 590)])), os.path.join(s, "accueil.webp"), 1200, HAUT)
    # La gare : l'écran, l'arrêt, la fiche horaire.
    rendre(fond(telephone(f("vitrine-arret"), 58, 74, 334) + telephone(f("vitrine-ecran"), 433, 40, 334, clair=False) + telephone(f("fiche-metro"), 808, 74, 334), NUIT, ligne("M-30 600H1240", "#62259D", 20, gares=[(24, 600), (412, 600), (788, 600), (1176, 600)])), os.path.join(s, "gare.webp"), 1200, HAUT)
    # Ailleurs : la même application, d'une ville à l'autre.
    villes = [("voyages-lyon", "Lyon", "France"), ("voyages-bruxelles", "Bruxelles" if fr else "Brussels", "Belgique" if fr else "Belgium"), ("voyages-geneve", "Genève" if fr else "Geneva", "Suisse" if fr else "Switzerland"), ("voyages-lisbonne", "Lisbonne" if fr else "Lisbon", "Portugal")]
    rendre(fond("".join(telephone(f(n), 32 + 290 * i, 118, 266, heure="7:30" if "lisbonne" in n else "8:30") + f'<div class="mot" style="left:{32 + 290 * i}px;top:34px;width:266px">{v}<small>{p}</small></div>' for i, (n, v, p) in enumerate(villes)), VERT, ligne("M-30 640H1240", "#FFFFFF", 6)), os.path.join(s, "villes.webp"), 1200, HAUT)
    partout(e, s, l)

    # Sept langues, le même trajet. Les écrans des autres langues sont à côté, un dossier par langue.
    noms = [("nl", "Nederlands"), ("it", "Italiano"), ("en", "English"), ("fr", "Français"), ("es", "Español"), ("de", "Deutsch"), ("pt", "Português")]; ordre = [0, 6, 1, 5, 2, 4, 3]; places = {}
    if not fr: noms[2], noms[3] = noms[3], noms[2]
    for r, i in enumerate(ordre):
        c, n = noms[i]; loin = abs(i - 3); w = 300 - 22 * loin; x = 600 + (i - 3) * 150 - w / 2; y = 96 + 30 * loin; places[i] = telephone(os.path.join(e, "..", c, "vitrine-detail.png"), round(x), y, w) + f'<div class="mot" style="left:{round(x)}px;top:{y - 42}px;width:{w}px;font-size:{21 - loin}px">{n}</div>'
    rendre(fond("".join(places[i] for i in ordre), VIOLET), os.path.join(s, "langues.webp"), 1200, HAUT)

# --- Les widgets, découpés dans les photos d'un vrai téléphone (tools/appareil), qui a 2,625 points par dp.

HAUT_CARTE = 29
TAILLES = dict(trajet=(320, 190), compte=(158, 158), passages=(320, 190), gare=(320, 190), ligne=(320, 110), trafic=(320, 130), recherche=(320, 76), lieux=(320, 110))


def widget(photo, famille, rang=0, reglage=False):
    """Une carte découpée au ras de ses bords. @param rang son habillage, de haut en bas de la page. @param reglage la carte de la page de réglage."""
    d = 2.625; w, h = (round(v * d) for v in TAILLES[famille]); y = 353; i = Image.open(photo).convert("RGB"); px = i.load()
    # Le fond dégradé commence plus ou moins bas, selon la longueur du texte au-dessus ; la carte est toujours à la même distance.
    if not reglage: page = px[540, 555]; y = HAUT_CARTE + next(y for y in range(560, 900) if all(sum(abs(a - b) for a, b in zip(px[60, y + k], page)) > 60 for k in (0, 8)))
    if not reglage: y += rang * (h + 198)
    r = round(28 * d); ss = 4; m = Image.new("L", (w * ss, h * ss), 0); ImageDraw.Draw(m).rounded_rectangle((ss, ss, w * ss - ss, h * ss - ss), r * ss, fill=255); c = i.crop(((1080 - w) // 2, y, (1080 - w) // 2 + w, y + h)).convert("RGBA"); c.putalpha(m.resize((w, h), Image.LANCZOS)); return c


def widgets(photos, sortie, prefixe="widgets-"):
    """Huit familles, plusieurs habillages. @param photos le dossier des photos de visiter.py."""
    f = lambda n: next(os.path.join(photos, x) for x in sorted(os.listdir(photos)) if re.fullmatch(r"\d+-" + re.escape(prefixe + n) + r"\.png", x))
    # La page de réglage montre aussi un habillage choisi : d'abord un trajet, puis des passages, la nuit.
    regle = [os.path.join(photos, x) for x in sorted(os.listdir(photos)) if x.endswith("widget-reglage.png")]
    poses = [("trajet", 0, 44, 48, 404), ("compte", 0, 474, 48, 252), ("gare", 0, 752, 48, 404), ("passages", -1, 44, 312, 404), ("trafic", 1, 474, 326, 404), ("recherche", 3, 474, 516, 404), ("compte", 2, 904, 312, 252), ("ligne", 0, 44, 576, 404), ("lieux", 1, 904, 590, 404)]; html = ""
    for n, rang, x, y, w in poses:
        c = widget(regle[1], n, reglage=True) if rang < 0 else widget(f(n), n, rang); b = io.BytesIO(); c.save(b, "PNG"); html += f'<img src="data:image/png;base64,{base64.b64encode(b.getvalue()).decode()}" style="position:absolute;left:{x}px;top:{y}px;width:{w}px;filter:drop-shadow(0 16px 26px rgba(20,0,50,.42))">'
    rendre(fond(html, VIOLET), os.path.join(sortie, "widgets.webp"), 1200, HAUT)


if __name__ == "__main__":
    os.makedirs(sys.argv[2], exist_ok=True)
    if sys.argv[1] == "widgets": widgets(sys.argv[3], sys.argv[2], *sys.argv[4:])
    else: (partout if sys.argv[4:] == ["partout"] else tout)(sys.argv[1], sys.argv[2], sys.argv[3])
