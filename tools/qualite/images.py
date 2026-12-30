#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Ce qu'un changement a changé à l'écran : compare deux dossiers des mêmes pages, dessinées avant et après.

    images.py <avant> <après> <sortie>

Une différence n'est pas une faute : le résumé la montre, à qui relit de dire si elle était voulue. Une page disparue
ou vide en est une. Il faut Pillow.
"""
import os, sys
from PIL import Image, ImageChops, ImageDraw

# Le lissage du texte bouge d'un rien d'une machine à l'autre : en dessous, personne ne le verrait.
SEUIL, POUR_MILLE = 24, 0.4


def pages(d): return {f[:-4]: os.path.join(d, f) for f in sorted(os.listdir(d)) if f.endswith(".png")} if os.path.isdir(d) else {}
def vide(i): return max(b - a for a, b in i.convert("RGB").getextrema()) < 8


def ecart(a, b):
    """La part des points qui ont vraiment changé, pour mille, et leur masque."""
    if a.size != b.size: return 1000.0, None
    m = ImageChops.difference(a, b).convert("L").point(lambda v: 255 if v > SEUIL else 0); return 1000 * m.histogram()[255] / (m.width * m.height), m


def main(avant, apres, sortie):
    A, B = pages(avant), pages(apres); os.makedirs(sortie, exist_ok=True); fautes, changees = [], []
    if not B: sys.exit("aucune page dessinée")
    for n, f in B.items():
        b = Image.open(f).convert("RGB")
        if vide(b): fautes.append(f"« {n} » est vide")
        if n not in A: continue
        a = Image.open(A[n]).convert("RGB"); e, m = ecart(a, b)
        if e < POUR_MILLE: continue
        # Avant, après, et ce qui a bougé, en rouge.
        h = max(a.height, b.height); p = Image.new("RGB", (a.width + b.width * 2 + 40, h + 30), (60, 60, 70)); p.paste(a, (0, 30)); p.paste(b, (a.width + 20, 30)); g = b.point(lambda v: 160 + v // 3)
        if m: g.paste((220, 30, 30), mask=m)
        p.paste(g, (a.width + b.width + 40, 30)); ImageDraw.Draw(p).text((8, 8), f"{n} : {e:.1f} pour mille", fill="white"); p.save(os.path.join(sortie, n + ".png")); changees.append((e, n))
    fautes += [f"« {n} » n'est plus dessinée" for n in A if n not in B]
    t = [f"**{len(B)} écrans dessinés**, " + (f"{len(changees)} changés" if A else "aucun à quoi les comparer") + (f", {len(B.keys() - A.keys())} nouveaux" if A else "")]
    t += [f"- {n} : {e:.1f} ‰ des points" for e, n in sorted(changees, reverse=True)] + [f"- ❌ {x}" for x in fautes]; t = "\n".join(t); print(t)
    if os.environ.get("GITHUB_STEP_SUMMARY"): open(os.environ["GITHUB_STEP_SUMMARY"], "a").write(t + "\n")
    sys.exit(1 if fautes else 0)


if __name__ == "__main__": main(*sys.argv[1:4])
