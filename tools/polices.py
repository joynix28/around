#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Tire de la police variable Archivo (OFL 1.1) les cinq graisses de l'application, réduites aux langues d'Europe.

    python3 tools/polices.py Archivo[wdth,wght].ttf      # écrit app/src/main/res/font/*.ttf
"""
import os, sys
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

SORTIE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "font")
COUPES = {"archivo_regular": (430, 100, 400), "archivo_medium": (560, 100, 500), "archivo_bold": (700, 100, 700), "archivo_black": (800, 100, 800), "archivo_narrow": (720, 84, 700)}
LETTRES = [*range(0x20, 0x7F), *range(0xA0, 0x180), 0x2BC, 0x2C6, 0x2DA, 0x2DC, *range(0x2010, 0x2016), *range(0x2018, 0x201F), 0x2020, 0x2022, 0x2026, 0x2030, 0x2032, 0x2033, 0x2039, 0x203A, 0x2044, 0x20AC, 0x2116, 0x2122, *range(0x2190, 0x219A), 0x2212, 0x2248, 0x2260, 0x2264, 0x2265]
for nom, (graisse, largeur, annonce) in COUPES.items():
    f = TTFont(sys.argv[1]); instancer.instantiateVariableFont(f, {"wght": graisse, "wdth": largeur}, inplace=True)
    o = subset.Options(); o.layout_features = ["kern", "mark", "mkmk", "ccmp", "locl", "liga", "tnum", "lnum", "case", "ordn", "sups", "zero"]; o.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]; o.hinting = False; o.notdef_outline = True
    s = subset.Subsetter(o); s.populate(unicodes=LETTRES); s.subset(f)
    # L'espace fine insécable des nombres français manque à la police : elle prend une espace étroite.
    for t in f["cmap"].tables:
        if t.isUnicode() and 0x20 in t.cmap: t.cmap[0x202F] = t.cmap.get(0xA0, t.cmap[0x20]); t.cmap[0x2009] = t.cmap[0x20]
    f["OS/2"].usWeightClass = annonce
    chemin = os.path.join(SORTIE, nom + ".ttf"); os.makedirs(SORTIE, exist_ok=True); f.save(chemin); print(nom, os.path.getsize(chemin) // 1024, "ko")
