#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Chaque phrase de l'application, dans les sept langues.

Le code écrit le français et l'anglais : tr("Partir", "Leave"). Les cinq autres sont dans app/src/main/assets/langues/*.tsv,
sous la phrase anglaise.

    langues.py             échoue s'il manque une traduction, ou un trou {1} dans l'une d'elles
    langues.py completer   lit « anglais|espagnol|italien|allemand|néerlandais|portugais » sur l'entrée, une phrase par ligne,
                           et range les tables : phrases nouvelles ajoutées, phrases disparues ôtées
"""
import glob, os, re, sys

RACINE = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..")); TABLES = os.path.join(RACINE, "app/src/main/assets/langues"); LANGUES = ["es", "it", "de", "nl", "pt"]
ENTETE = "# La phrase anglaise du code, une tabulation, sa traduction. {1} : ce qui change. ␣ : une espace au bord.\n"


def chaine(s, i):
    """Une chaîne de Kotlin qui commence en [i] : ses interpolations deviennent {1}, {2}… Rend le texte, et la place d'après."""
    out, n, i = "", 0, i + 1
    while s[i] != '"':
        if s[i] == "\\": out += {"n": "\\n"}.get(s[i + 1], s[i + 1]); i += 2
        elif s[i] == "$" and (s[i + 1] == "{" or s[i + 1].isalpha()):
            n += 1; out += "{%d}" % n
            if s[i + 1] == "{":
                fond, i = 1, i + 2
                while fond:
                    if s[i] == '"': _, i = chaine(s, i); continue
                    fond += (s[i] == "{") - (s[i] == "}"); i += 1
            else: i += 1 + re.match(r"\w+", s[i + 1:]).end()
        else: out += s[i]; i += 1
    return out, i + 1


def bords(s):
    """Une espace au bord d'une phrase se verrait mal dans une table."""
    return "␣" * (len(s) - len(s.lstrip(" "))) + s.strip(" ") + "␣" * (len(s) - len(s.rstrip(" "))) if s.strip(" ") else "␣" * len(s)


def phrases():
    """Les phrases anglaises du code, chacune avec la française."""
    P = {}
    for f in sorted(glob.glob(os.path.join(RACINE, "app/src/main/kotlin/**/*.kt"), recursive=True)):
        s = open(f, encoding="utf-8").read()
        for m in re.finditer(r"\b(?:tr\(\s*|count\([^\"]{0,60}?)(?=\")", s):
            i, L = m.end(), []
            while s[i] == '"':
                t, i = chaine(s, i); L.append(t); v = re.match(r"\s*,\s*(?=\")", s[i:])
                if not v: break
                i += v.end()
            if len(L) < 2: continue
            fr, en = L[:2]; paires = [(fr, en)]
            # count(n, "arrêt", "stop") sert aussi au pluriel, régulier ou donné.
            if m.group().startswith("count"): paires.append((L[2] if len(L) > 2 else fr + "s", L[3] if len(L) > 3 else en + "s"))
            for a, b in paires:
                # Ce qui n'a que des signes, des nombres ou une lettre ne se traduit pas.
                if re.search(r"[A-Za-z]{2}", re.sub(r"\{\d\}", "", b)): P.setdefault(bords(b), bords(a))
    return P


def table(l):
    with open(os.path.join(TABLES, l + ".tsv"), encoding="utf-8") as f: return dict(x.rstrip("\n").split("\t") for x in f if x[0] != "#")
def trous(s): return sorted(re.findall(r"\{\d\}", s))


def main():
    P = phrases(); T = {l: table(l) for l in LANGUES}
    if sys.argv[1:] == ["completer"]:
        for x in filter(str.strip, sys.stdin.read().splitlines()):
            k, *t = x.split("|"); k = k.strip(" "); a, b = k[:len(k) - len(k.lstrip("␣"))], k[len(k.rstrip("␣")):]
            for l, y in zip(LANGUES, t, strict=True): T[l][k] = a + y.strip(" ␣") + b
        for l in LANGUES:
            with open(os.path.join(TABLES, l + ".tsv"), "w", encoding="utf-8", newline="\n") as f: f.write(ENTETE + "".join(f"{k}\t{T[l].get(k, k)}\n" for k in P))
    manque = [f"{l} : « {k} » ({P[k]})" for l in LANGUES for k in P if k not in T[l]]; faux = [f"{l} : {k} → {T[l][k]}" for l in LANGUES for k in P if k in T[l] and trous(k) != trous(T[l][k])]
    for x in manque + faux: print("  ", x)
    print(f"{len(P)} phrases, {len(manque)} traductions manquantes, {len(faux)} aux trous mal placés"); sys.exit(1 if manque or faux else 0)


if __name__ == "__main__": main()
