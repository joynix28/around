#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Monte l'animation du haut du README : les images de « apercu film-ouverture », quatre véhicules à la suite.

    ouverture.py <images> <dossier de sortie>
"""
import glob, os, sys
from PIL import Image

IMAGES, SORTIE = sys.argv[1:3]
for heure, nom in (("jour", "ouverture.webp"), ("nuit", "ouverture-nuit.webp")):
    F = sorted(glob.glob(f"{IMAGES}/{heure}-*.png")); film, temps = [], []
    for f in F:
        i = int(f[-6:-4]); film.append(Image.open(f).convert("RGB").resize((690, 174), Image.LANCZOS)); temps.append(1500 if i == 28 else 41)
    p = os.path.join(SORTIE, nom); film[0].save(p, "WEBP", save_all=True, append_images=film[1:], duration=temps, loop=0, quality=72, method=6, allow_mixed=True); print(nom, len(film), "images", os.path.getsize(p) // 1024, "ko")
