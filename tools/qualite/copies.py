#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Cherche le code recopié : la même suite de mots à deux endroits, qu'une fonction commune éviterait.

    copies.py          échoue s'il y en a plus qu'admis
    copies.py 40       cherche plus court, pour un grand ménage : montre tout, n'échoue pas

Les noms comptent, les espaces, les commentaires et les imports non.
"""
import collections, os, re, sys

RACINE = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
OU = {"kt": ["app/src/main/kotlin", "tools/apercu/src"], "py": ["tools"]}
# En dessous, deux passages qui se ressemblent sont une coïncidence plus souvent qu'une copie.
ASSEZ = 60
# Celles qui restent à réunir. Ce nombre ne peut que baisser.
ADMISES = 29
MOTS = {"kt": r'"""(?:.|\n)*?"""|"(?:\\.|\$\{(?:[^{}"]|"(?:\\.|[^"\\])*"|\{[^{}]*\})*\}|[^"\\])*"|\'(?:\\.|[^\'\\])+\'|//[^\n]*|/\*(?:.|\n)*?\*/|[A-Za-z_]\w*|\d[\w.]*|\S',
        "py": r'"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'|#[^\n]*|[A-Za-z_]\w*|\d[\w.]*|\S'}


def mots(chemin, genre):
    """Les mots d'un fichier, et la ligne de chacun."""
    s = open(chemin, encoding="utf-8").read(); out = []; ligne = 1; ou = 0
    s = re.sub(r"(?m)^(?:package|import|from) .*$", "", s)
    for m in re.finditer(MOTS[genre], s):
        ligne += s.count("\n", ou, m.start()); ou = m.start(); x = m.group()
        if not x.startswith(("//", "/*", "#")): out.append((x, ligne))
    return out


def copies(assez):
    F = []
    for genre, dossiers in OU.items():
        for d in dossiers:
            for base, _, noms in os.walk(os.path.join(RACINE, d)):
                for n in sorted(noms):
                    if n.endswith("." + genre): c = os.path.join(base, n); F.append((os.path.relpath(c, RACINE), mots(c, genre)))
    # Chaque suite de « assez » mots, et les endroits où elle est.
    vus = collections.defaultdict(list)
    for f, (_, M) in enumerate(F):
        for i in range(len(M) - assez + 1): vus[hash(tuple(x[0] for x in M[i:i + assez]))].append((f, i))
    trouve, pris = [], set()
    for l in vus.values():
        for k, (f, i) in enumerate(l):
            for g, j in l[k + 1:]:
                if (f, i, g, j) in pris: continue
                A, B = F[f][1], F[g][1]; n = 0
                while i + n < len(A) and j + n < len(B) and A[i + n][0] == B[j + n][0] and (f != g or i + n < j): pris.add((f, i + n, g, j + n)); n += 1
                if n >= assez and not (i and j and A[i - 1][0] == B[j - 1][0]): trouve.append((n, F[f][0], A[i][1], F[g][0], B[j][1], " ".join(x[0] for x in A[i:i + 18])))
    return sorted(trouve, reverse=True)


if __name__ == "__main__":
    assez = int(sys.argv[1]) if len(sys.argv) > 1 else ASSEZ; L = copies(assez)
    for n, f, a, g, b, t in L: print(f"{n} mots : {f}:{a} et {g}:{b}\n    {t}…")
    print(f"{len(L)} copie(s) d'au moins {assez} mots"); sys.exit(1 if len(L) > ADMISES and assez == ASSEZ else 0)
