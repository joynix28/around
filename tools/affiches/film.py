#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Monte le film du README : les images de « apercu film » dans leur téléphone, avec une phrase par scène.

    film.py <images> <sortie> <langue>
"""
import glob, os, sys, tempfile
from PIL import Image, ImageDraw
import affiches as a

IPS = 16; SCENES = (0, 2.3, 4.9, 8.6, 11.4, 13.6)
MOTS = {"fr": (("Choisissez.", "Un trajet se lit comme un plan de ligne."), ("Montez au bon endroit.", "La voiture qui s'arrête devant votre sortie."), ("Suivez la flèche.", "Virage par virage, à voix haute si vous voulez."), ("Attendez au bon endroit.", "La minute, la voie et la porte."), ("Descendez au bon arrêt.", "Même sans réseau, même sous terre.")),
        "en": (("Choose.", "Every trip is drawn like a line map."), ("Board in the right place.", "The car that stops in front of your exit."), ("Follow the arrow.", "Turn by turn, aloud if you like."), ("Wait in the right place.", "The minute, the platform and the door."), ("Get off at the right stop.", "Even offline, even underground."))}
LIGNES = (("M-30 640H560Q620 640 660 600L700 560Q740 520 800 520H1240", "#FFBE00", ((96, 640), (1170, 520))), ("M-30 80H590Q650 80 690 120L730 160Q770 200 830 200H1240", "#FF5A3C", ((96, 80), (1170, 200))))


def decor(large, l, scene, w, h, tel):
    """Le fond d'une scène, sans l'écran : le dessin, la phrase, le téléphone vide."""
    x, y, tw, th = tel; m = MOTS[l][scene]; traits = "".join(a.ligne(d, c, 15, g) for d, c, g in LIGNES) if large else a.ligne("M-30 60H640", "#FFBE00", 0)
    points = "".join(f'<i style="display:inline-block;width:{34 if i == scene else 12}px;height:12px;border-radius:6px;margin-right:10px;background:{"#FFBE00" if i == scene else "rgba(255,255,255,.34)"}"></i>' for i in range(5))
    texte = (f'<div style="position:absolute;left:70px;top:0;width:620px;height:{h}px;display:flex;flex-direction:column;justify-content:center;color:#fff"><div style="font-size:68px;line-height:1.02;font-weight:800;letter-spacing:-1.8px">{m[0]}</div><div style="font-size:33px;line-height:1.28;font-weight:400;margin-top:24px;opacity:.92">{m[1]}</div><div style="margin-top:40px">{points}</div></div>' if large
             else f'<div style="position:absolute;left:0;right:0;top:44px;text-align:center;color:#fff"><div style="font-size:49px;font-weight:800;letter-spacing:-1.2px">{m[0]}</div><div style="font-size:25.5px;font-weight:400;margin-top:9px;opacity:.92">{m[1]}</div><div style="margin-top:22px">{points}</div></div>')
    return f'<div class="fond" style="background:{a.EMAIL}"><svg viewBox="0 0 {w} {h}">{traits}</svg>{texte}<div class="tel" style="left:{x}px;top:{y}px;width:{tw}px;height:{th}px"><div class="vue"></div></div></div>'


def monter(images, sortie, l, large, qualite=62):
    w, h = (1200, 720) if large else (640, 1130); tw = 316 if large else 430; F = sorted(glob.glob(images + "/*.png")); k = Image.open(F[0]); iw = tw - 16; ih = round(iw * k.height / k.width); tel = ((800, (h - ih - 16) // 2, tw, ih + 16) if large else ((w - tw) // 2, 200, tw, ih + 16))
    a.HAUT = h; fonds = []
    with tempfile.TemporaryDirectory() as d:
        for s in range(5): p = os.path.join(d, f"{s}.webp"); a.rendre(decor(large, l, s, w, h, tel), p, w, h, k=1, qualite=96); fonds.append(Image.open(p).convert("RGBA"))
    ss = 4; m = Image.new("L", (iw * ss, ih * ss), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, iw * ss - 1, ih * ss - 1), 38 * ss, fill=255); m = m.resize((iw, ih), Image.LANCZOS); film = []
    for i, f in enumerate(F):
        t = i / IPS; s = max(j for j in range(5) if t >= SCENES[j]); u = t - SCENES[s]; b = fonds[s] if s == 0 or u > .3 else Image.blend(fonds[s - 1], fonds[s], u / .3)
        c = b.copy(); e = Image.open(f).convert("RGBA").resize((iw, ih), Image.LANCZOS); c.paste(e, (tel[0] + 8, tel[1] + 8), m); film.append(c)
    film[0].save(sortie, "WEBP", save_all=True, append_images=film[1:], duration=[1000 // IPS] * (len(film) - 1) + [900], loop=0, quality=qualite, method=4, minimize_size=False, allow_mixed=True)
    print(os.path.basename(sortie), len(film), "images", os.path.getsize(sortie) // 1024, "ko")


if __name__ == "__main__":
    os.makedirs(sys.argv[2], exist_ok=True)
    monter(sys.argv[1], os.path.join(sys.argv[2], "guidage.webp"), sys.argv[3], True); monter(sys.argv[1], os.path.join(sys.argv[2], "guidage-etroit.webp"), sys.argv[3], False)
