#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Assemble les images du README à partir des photos du téléphone simulé et des écrans dessinés sur ordinateur.

    planches.py <photos de tools/appareil/visiter.py> <images de tools/apercu>
"""
import glob, os, sys
from PIL import Image, ImageDraw

PHOTOS, DESSINS = sys.argv[1], sys.argv[2]; SORTIE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "docs", "images"); L, H, ECART = 520, 1155, 34

def ecran(nom):
    f = sorted(glob.glob(f"{PHOTOS}/*-{nom}.png")) or [f"{DESSINS}/{nom}.png"]; i = Image.open(f[0]).convert("RGB"); h = round(i.width * H / L)
    return i.crop((0, 0, i.width, min(h, i.height))).resize((L, H), Image.LANCZOS)
def cadre(i, r=46):
    k = 3; m = Image.new("L", (i.width * k, i.height * k), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, i.width * k - 1, i.height * k - 1), r * k, fill=255); o = i.convert("RGBA"); o.putalpha(m.resize(i.size, Image.LANCZOS))
    b = Image.new("RGBA", (i.width * k, i.height * k), (0, 0, 0, 0)); ImageDraw.Draw(b).rounded_rectangle((k, k, i.width * k - k, i.height * k - k), r * k, outline=(120, 134, 154, 150), width=2 * k); return Image.alpha_composite(o, b.resize(i.size, Image.LANCZOS))
def planche(nom, *ecrans):
    l = [cadre(ecran(e)) for e in ecrans]; p = Image.new("RGBA", (len(l) * L + (len(l) - 1) * ECART, H), (0, 0, 0, 0))
    for n, i in enumerate(l): p.paste(i, (n * (L + ECART), 0), i)
    f = os.path.join(SORTIE, nom + ".webp"); p.save(f, quality=90, method=6); print(nom, p.size, os.path.getsize(f))
os.makedirs(SORTIE, exist_ok=True)
planche("heros", "carte", "resultats", "trajet", "guidage"); planche("reseau", "arret", "ecran", "trafic", "ligne-direct")
