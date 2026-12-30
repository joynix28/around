# SPDX-License-Identifier: MIT
"""Ce que partagent les outils de ce dossier : prendre une adresse, remettre un texte au propre, lire et écrire une table,
alléger un tracé et le coder comme le lit le téléphone."""
import datetime, gzip, math, os, time, unicodedata, urllib.request, zlib

ICI = os.path.dirname(os.path.abspath(__file__)); RACINE = os.path.join(ICI, "..", ".."); ASSETS = os.path.join(RACINE, "app", "src", "main", "assets"); DONNEES = os.path.join(ASSETS, "donnees")
AGENT = {"User-Agent": "Around-donnees/2.0 (+https://github.com/joynix28/around; github-appdev@short-link.fr)"}


def lire(url, attente=120, essais=1, corps=None, **entetes):
    """Le contenu d'une adresse, décompressé. @param essais un serveur public peut être occupé : on y revient, de plus en plus tard."""
    for i in range(essais):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, data=corps, headers={**AGENT, **{k.replace("_", "-"): v for k, v in entetes.items()}}), timeout=attente) as r: b = r.read()
            return gzip.decompress(b) if b[:2] == b"\x1f\x8b" else b  # certains serveurs compressent sans qu'on le demande
        except Exception as e:
            if i == essais - 1: raise
            print("  nouvel essai :", str(e)[:90], flush=True); time.sleep(5 * (i + 1))


# --- Textes et tables

def propre(s): return " ".join(str("" if s is None else s).replace("\t", " ").split())
def simple(s): return unicodedata.normalize("NFD", s or "").encode("ascii", "ignore").decode().lower()


def table(chemin):
    """Les rangs d'une table déjà écrite ; aucun si elle n'existe pas encore."""
    if not os.path.exists(chemin): return []
    with open(chemin, encoding="utf-8") as f: return [l.rstrip("\n").split("\t") for l in f if not l.startswith("#")]


def ecrire(chemin, titre, lignes, garde=True):
    """@param garde un jeu publié à moitié ne doit jamais remplacer le bon : tout s'arrête, l'ancien reste."""
    os.makedirs(os.path.dirname(chemin), exist_ok=True); avant = len(table(chemin)); nom = os.path.basename(chemin)
    if garde and len(lignes) < avant * 0.8: raise SystemExit(f"{nom} : {len(lignes)} lignes au lieu de {avant}, rien n'est écrit")
    with open(chemin, "w", encoding="utf-8", newline="\n") as f:
        f.write("# " + titre + "\n")
        for l in lignes: f.write("\t".join(propre(c) for c in l) + "\n")
    print(f"  → {nom} : {len(lignes)} lignes, {os.path.getsize(chemin) // 1024} ko", flush=True)


# --- Tracés : des points (latitude, longitude)

def encoder(points, finesse=100_000):
    """Polyligne de Google. Cinq décimales, un mètre ; ou trois, la centaine de mètres, qui suffit à un contour."""
    s, pa, po = [], 0, 0
    for la, lo in points:
        a, o = round(la * finesse), round(lo * finesse)
        for d in (a - pa, o - po):
            d = ~(d << 1) if d < 0 else d << 1
            while d >= 0x20: s.append(chr((0x20 | (d & 0x1F)) + 63)); d >>= 5
            s.append(chr(d + 63))
        pa, po = a, o
    return "".join(s)


def simplifier(pts, tol, ferme=False):
    """Douglas-Peucker : moins de points, le même tracé à [tol] mètres près. @param ferme un contour : il se coupe en deux au point le plus loin, sinon tout s'aplatit."""
    if len(pts) < (4 if ferme else 3): return pts
    k = math.cos(math.radians(pts[0][0])) * 111320; xy = [(p[1] * k, p[0] * 110540) for p in pts]; bouts = [0, len(pts) - 1]
    if ferme: bouts.insert(1, max(range(len(xy)), key=lambda i: math.hypot(xy[i][0] - xy[0][0], xy[i][1] - xy[0][1])))
    garder = set(bouts); pile = list(zip(bouts, bouts[1:]))
    while pile:
        a, b = pile.pop(); (ax, ay), (bx, by) = xy[a], xy[b]; dx, dy = bx - ax, by - ay; n = dx * dx + dy * dy; pire, qui = tol, -1
        for i in range(a + 1, b):
            x, y = xy[i]; t = 0 if n == 0 else max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / n)); d = math.hypot(x - ax - t * dx, y - ay - t * dy)
            if d > pire: pire, qui = d, i
        if qui > 0: garder.add(qui); pile += [(a, qui), (qui, b)]
    return [pts[i] for i in sorted(garder)]


def defaut(c, b):
    """Ce qui empêche de donner aux téléphones ce carnet, ou rien. @param c sa ligne de la liste ; @param b son fichier."""
    if len(b) != int(c[9]) or f"{zlib.crc32(b):08x}" != c[12]: return "ce n'est pas le fichier annoncé"
    t = gzip.decompress(b).decode().split("\n"); genres = {x.split("\t", 1)[0] for x in t}
    if t[0] != "V\t1" or not {"N", "S", "L", "P", "T", "C", "R"} <= genres: return f"incomplet, {sorted(genres)}"
    # Le dernier jour publié, puis celui jusqu'où l'on reconduit : un réseau en retard sur sa fiche peut n'avoir plus que des jours reconduits.
    for x in (c[7], c[8], *c[14:]): datetime.date.fromisoformat(x)
    if not c[7] <= max([c[8], *c[14:]]): return "finit avant de commencer"
    if len(c) > 14 and not c[8] < c[14]: return "reconduit avant d'être fini"
