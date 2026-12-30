#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Les tables que l'application emporte ou relit, et les outils qui les font : bien formés, complets, sans lien cassé.

Une table abîmée ne se verrait qu'au téléphone. Un robot les refait chaque nuit et chaque semaine : ce contrôle passe avant lui.
"""
import ast, datetime, glob, gzip, os, re, sys, zlib

RACINE = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..")); DONNEES = os.path.join(RACINE, "app/src/main/assets/donnees"); CARNETS = os.path.join(RACINE, "donnees/carnets")
# table : (colonnes admises, lignes au moins, rang de la clé unique, rang de la latitude)
TABLES = {"affluence": ({4}, 500, 0, None), "arrets": ({8}, 14_000, 0, 3), "carnets": ({13, 14, 15}, 30, 0, 3), "confort": ({4}, 100, None, 1), "direct": ({7, 8}, 90, None, 4), "doubles": ({4}, 5, None, None), "gares": ({5}, 3_500, 0, 2),
          "lignes": ({10}, 1_900, 0, None), "portes": ({8}, 1_500, None, 0), "quais": ({3}, 50, 0, None), "rails": ({2}, 1_200, None, None), "reseaux": ({14}, 380, None, 4), "sorties": ({5}, 900, 0, 3), "villes": ({10}, 600, None, 3), "voitures": ({5}, 4_000, None, None)}
faux = []


def lire(nom):
    with open(os.path.join(DONNEES, nom + ".tsv"), encoding="utf-8") as f: return [l.rstrip("\n").split("\t") for l in f if l[0] != "#"]


def tables():
    for nom, (colonnes, assez, cle, lat) in TABLES.items():
        L = lire(nom); vus = set()
        if len(L) < assez: faux.append(f"{nom} : {len(L)} lignes, il en faut au moins {assez}")
        for i, c in enumerate(L, 1):
            if len(c) not in colonnes: faux.append(f"{nom}, ligne {i} : {len(c)} colonnes")
            elif lat is not None and not (-90 <= float(c[lat]) <= 90 and -180 <= float(c[lat + 1]) <= 180): faux.append(f"{nom}, ligne {i} : hors du monde")
            elif cle is not None and c[cle] in vus: faux.append(f"{nom} : {c[cle]} deux fois")
            if cle is not None: vus.add(c[cle])
    print(len(TABLES), "tables")


def carnets():
    """Chaque réseau que le téléphone lit lui-même a son fichier, tel que la liste l'annonce."""
    L = {c[0]: c for c in lire("carnets")}; ici = {os.path.basename(f)[:-3] for f in glob.glob(CARNETS + "/*.gz")}
    for f in sorted(set(L) ^ ici): faux.append(f"carnet {f} : " + ("sans fichier" if f in L else "absent de la liste"))
    for f in sorted(set(L) & ici):
        b = open(os.path.join(CARNETS, f + ".gz"), "rb").read(); c = L[f]
        if len(b) != int(c[9]) or f"{zlib.crc32(b):08x}" != c[12]: faux.append(f"carnet {f} : ce n'est pas le fichier annoncé")
        t = gzip.decompress(b).decode().split("\n"); genres = {x.split("\t", 1)[0] for x in t}
        if t[0] != "V\t1" or not {"N", "S", "L", "P", "T", "C", "R"} <= genres: faux.append(f"carnet {f} : incomplet, {sorted(genres)}")
        if not c[7] <= c[8]: faux.append(f"carnet {f} : finit avant de commencer")
        if len(c) > 14 and not c[8] < c[14]: faux.append(f"carnet {f} : reconduit avant d'être fini")
        datetime.date.fromisoformat(c[8])
    print(len(L), "carnets")


# Mecatran ouvre ses flux avec un mot de passe public dans l'adresse : le Point d'accès national la publie telle quelle.
OUVERTES = re.compile(r"^https://\w+\.mecatran\.com/utw/ws/gtfsfeed/")


def adresses():
    """Rien ne se lit en clair, et nulle part une clé qui ne serait pas publique."""
    for nom, k in (("direct", 3), ("carnets", 13)):
        for c in lire(nom):
            if len(c) > k and c[k] and not c[k].startswith("https://"): faux.append(f"{nom} : {c[0]} n'est pas en https")
            if len(c) > k and not OUVERTES.match(c[k]) and re.search(r"(?i)(api|subscription)[-_]?key=[^&{]{8}|token=[^&{]{8}", c[k]): faux.append(f"{nom} : {c[0]} porte une clé dans son adresse")


def trop_tot(arbre):
    """Un nom du fichier, repris plus bas dans une fonction pour autre chose, y est inconnu avant : Python ne le dit qu'en courant."""
    dehors = {a.asname or a.name for n in arbre.body if isinstance(n, (ast.Import, ast.ImportFrom)) for a in n.names} | {n.name for n in arbre.body if isinstance(n, ast.FunctionDef)}
    for f in [n for n in ast.walk(arbre) if isinstance(n, ast.FunctionDef)]:
        poses = {}
        for n in ast.walk(f):
            nom = n.name if isinstance(n, ast.FunctionDef) and n is not f else n.id if isinstance(n, ast.Name) and isinstance(n.ctx, ast.Store) else None
            if nom in dehors: poses[nom] = min(poses.get(nom, n.lineno), n.lineno)
        yield from (f"{n.id} sert ligne {n.lineno}, avant d'être posé ligne {poses[n.id]}" for n in ast.walk(f) if isinstance(n, ast.Name) and isinstance(n.ctx, ast.Load) and n.lineno < poses.get(n.id, 0))


def outils():
    P = [f for f in glob.glob(RACINE + "/tools/**/*.py", recursive=True)]
    for f in P:
        court = os.path.relpath(f, RACINE)
        try: faux.extend(f"{court} : {x}" for x in trop_tot(ast.parse(open(f, encoding="utf-8").read(), f)))
        except SyntaxError as e: faux.append(f"{court} : {e}")
    print(len(P), "outils")
    try: import yaml
    except ImportError: return
    for f in glob.glob(RACINE + "/.github/**/*.yml", recursive=True):
        d = yaml.safe_load(open(f, encoding="utf-8"))
        # Une étape qui dépend d'une étape disparue ne partirait jamais.
        for nom, j in (d.get("jobs") or {}).items():
            n = j.get("needs") or []
            for x in [n] if isinstance(n, str) else n:
                if x not in d["jobs"]: faux.append(f"{os.path.relpath(f, RACINE)} : {nom} attend « {x} », qui n'existe pas")


def liens():
    """Les images et les pages que citent les README existent."""
    for f in ("README.md", "README.en.md", "NOTICE.md", "docs/temps-reel.md"):
        s = open(os.path.join(RACINE, f), encoding="utf-8").read(); base = os.path.dirname(os.path.join(RACINE, f))
        for x in re.findall(r"\]\((?!https?:|mailto:|#)([^)#\s]+)|(?:src|srcset|href)=\"(?!https?:|mailto:|#)([^\"#]+)", s):
            x = (x[0] or x[1]).split()[0]
            if not os.path.exists(os.path.join(base, x)): faux.append(f"{f} : {x} n'existe pas")


if __name__ == "__main__":
    tables(); carnets(); adresses(); outils(); liens()
    for x in faux: print("  ", x)
    print("tout est en ordre" if not faux else f"{len(faux)} à corriger"); sys.exit(1 if faux else 0)
