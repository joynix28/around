#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Par où l'on quitte chaque quai de train, pour dire où monter là où personne ne le publie.

OpenStreetMap dessine les quais, leurs escaliers, leurs ascenseurs et les chemins qui en partent. On en garde, pour
chaque quai, son axe, sa longueur et la place de ses issues le long de cet axe : app/src/main/assets/donnees/portes.tsv.
Le téléphone en déduit l'avant, le milieu ou l'arrière du train (data/OpenData.kt), et se tait quand la réponse dépend
de l'endroit où le train s'arrête, de sa longueur, ou du quai.

Mesuré le 30 décembre 2026 sur les RER A et B, dont la RATP publie la bonne voiture sortie par sortie, avec le code même
de l'application (essai DeckTest) : 68 conseils justes sur 70 quand la longueur du train est connue, 39 sur 39 quand elle
ne l'est pas, car il parle alors moins. Dans le métro de Paris, trop peu dessiné sous terre, la même méthode ne tombe
juste que trois fois sur quatre, et la meilleure essayée 89 fois sur 100 : elle ne sert donc à aucun métro.

Il faut osmium-tool et pyosmium. Les extraits viennent d'OpenStreetMap France, une fois par semaine.
"""
import collections, math, os, subprocess, sys, tempfile, urllib.request
import construire; construire.CACHE = None  # ses arguments ne sont pas les nôtres

ICI = os.path.dirname(os.path.abspath(__file__)); SORTIE = os.path.join(ICI, "../../app/src/main/assets/donnees/portes.tsv")
AGENT = {"User-Agent": "IDFMium-donnees/2.0 (+https://github.com/joynix28/idfmium; github-appdev@short-link.fr)"}
EXTRAITS = "https://download.openstreetmap.fr/extracts/europe/france/{}-latest.osm.pbf"
TERRITOIRES = ["ile_de_france", "rhone_alpes/rhone", "provence_alpes_cote_d_azur/bouches_du_rhone", "nord_pas_de_calais/nord", "midi_pyrenees/haute_garonne", "bretagne/ille_et_vilaine"]
GARDER = ["w/railway=platform", "r/railway=platform", "w/highway=steps,footway,corridor,path,pedestrian,elevator", "n/highway=elevator", "n/railway=train_station_entrance,buffer_stop"]
A_PIED = {"steps", "footway", "corridor", "path", "pedestrian", "elevator"}
LAT = math.pi / 180 * 6_371_000


def metres(a, b): return math.hypot((b[1] - a[1]) * LAT * math.cos(math.radians(a[0])), (b[0] - a[0]) * LAT)


def niveaux(v):
    out = set()
    for x in (v or "").replace(",", ";").split(";"):
        try: out.add(float(x))
        except ValueError: pass
    return out


def morceaux(v): return {x.strip().upper() for x in (v or "").replace(",", ";").replace("/", ";").split(";") if x.strip()}


class Quai:
    """Un quai mis à plat : son axe est la plus grande direction de son contour."""
    def __init__(q, tags, bords, noeuds):
        q.tags, q.noeuds, q.issues, q.fins = tags, noeuds, [], set(); tous = [p for b in bords for p in b]
        q.la = sum(p[0] for p in tous) / len(tous); q.lo = sum(p[1] for p in tous) / len(tous); q.boite = (min(p[0] for p in tous), min(p[1] for p in tous), max(p[0] for p in tous), max(p[1] for p in tous))
        q.bords = [[q.plat(p) for p in b] for b in bouts_a_bouts(bords)]; semis = []
        for b in q.bords:
            for (ax, ay), (bx, by) in zip(b, b[1:]):
                n = max(1, int(math.hypot(bx - ax, by - ay) / 2)); semis += [(ax + (bx - ax) * i / n, ay + (by - ay) * i / n) for i in range(n)]
        mx = sum(p[0] for p in semis) / len(semis); my = sum(p[1] for p in semis) / len(semis); xx = sum((p[0] - mx) ** 2 for p in semis); yy = sum((p[1] - my) ** 2 for p in semis); xy = sum((p[0] - mx) * (p[1] - my) for p in semis)
        a = 0.5 * math.atan2(2 * xy, xx - yy); u = (math.cos(a), math.sin(a)); u = u if u[0] > 0 or u[0] == 0 and u[1] > 0 else (-u[0], -u[1]); s = [(p[0] - mx) * u[0] + (p[1] - my) * u[1] for p in semis]
        # Le début du quai est son bout ouest : son cap va de 0 à 180 degrés.
        q.u, q.debut, q.long, q.m = u, min(s), max(s) - min(s), (mx, my); q.cap = math.degrees(math.atan2(u[0], u[1])) % 180; q.niveaux = niveaux(tags.get("level")); q.plein = all(b[0] == b[-1] and len(b) > 3 for b in q.bords)
    def plat(q, p): return (p[1] - q.lo) * LAT * math.cos(math.radians(q.la)), (p[0] - q.la) * LAT
    def place(q, p): x, y = q.plat(p); return (x - q.m[0]) * q.u[0] + (y - q.m[1]) * q.u[1] - q.debut
    def cote(q, p): x, y = q.plat(p); return abs(-(x - q.m[0]) * q.u[1] + (y - q.m[1]) * q.u[0])
    def centre(q): d = q.debut + q.long / 2; x, y = q.m[0] + d * q.u[0], q.m[1] + d * q.u[1]; return q.la + y / LAT, q.lo + x / LAT / math.cos(math.radians(q.la))
    def loin(q, p):
        """À combien de mètres du quai, zéro dessus."""
        x, y = q.plat(p); best = 9e9
        for b in q.bords:
            dedans = False
            for (ax, ay), (bx, by) in zip(b, b[1:]):
                if (ay > y) != (by > y) and x < (bx - ax) * (y - ay) / (by - ay) + ax: dedans = not dedans
                dx, dy = bx - ax, by - ay; n = dx * dx + dy * dy; t = 0 if n == 0 else max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / n)); best = min(best, math.hypot(x - ax - t * dx, y - ay - t * dy))
            if dedans and b[0] == b[-1]: return 0.0
        return best


def bouts_a_bouts(l):
    """Les bords d'une relation, remis à la suite les uns des autres."""
    l = [list(b) for b in l]; out = []
    while l:
        a = l.pop(0); suite = True
        while suite and a[0] != a[-1]:
            suite = False
            for i, b in enumerate(l):
                if b[0] == a[-1]: a += b[1:]
                elif b[-1] == a[-1]: a += b[::-1][1:]
                elif b[-1] == a[0]: a = b + a[1:]
                elif b[0] == a[0]: a = b[::-1] + a[1:]
                else: continue
                l.pop(i); suite = True; break
        out.append(a)
    return out


def lire(fichier):
    import osmium
    class Lecteur(osmium.SimpleHandler):
        def __init__(s): super().__init__(); s.quais, s.pied, s.noeuds, s.rel, s.traits = [], [], [], [], {}
        def node(s, n):
            if len(n.tags): s.noeuds.append((n.id, (n.location.lat, n.location.lon), dict(n.tags)))
        def way(s, w):
            g = [(n.ref, (n.location.lat, n.location.lon)) for n in w.nodes if n.location.valid()]; t = dict(w.tags)
            if len(g) < 2: return
            ids, pts = [x[0] for x in g], [x[1] for x in g]
            if t.get("railway") == "platform": s.quais.append((t, [pts], set(ids)))
            elif t.get("highway") in A_PIED: s.pied.append((t, pts, ids))
            else: s.traits[w.id] = (pts, ids)
            if t.get("railway") == "platform" or not t: s.traits[w.id] = (pts, ids)
        def relation(s, r):
            if r.tags.get("railway") == "platform": s.rel.append((dict(r.tags), [m.ref for m in r.members if m.type == "w" and m.role != "inner"]))
    h = Lecteur(); h.apply_file(fichier, locations=True)
    for t, refs in h.rel:
        l = [h.traits[x] for x in refs if x in h.traits]
        if l: h.quais.append((t, [x[0] for x in l], {i for x in l for i in x[1]}))
    return h


def ferme(t): return t.get("access") in ("no", "private", "permit") or t.get("foot") in ("no", "private")


def quais(h):
    out = []
    for t, bords, noeuds in h.quais:
        if ferme(t) or any(t.get(k) == "yes" for k in ("tram", "light_rail", "bus", "disused", "funicular")) or t.get("subway") == "yes" and t.get("train") != "yes": continue
        try: q = Quai(t, bords, noeuds)
        except ZeroDivisionError: continue
        if q.long >= 60: out.append(q)
    grille = collections.defaultdict(list)
    for q in out:
        a, b, c, d = q.boite
        for x in range(int((a - 0.0004) * 500), int((c + 0.0004) * 500) + 1):
            for y in range(int((b - 0.0006) * 330), int((d + 0.0006) * 330) + 1): grille[x, y].append(q)
    def pres(p): return grille.get((int(p[0] * 500), int(p[1] * 330)), ())
    def meme(n, q): return not n or not q.niveaux or bool(n & q.niveaux)
    for t, g, ids in h.pied:
        genre = t["highway"]; ici = {id(q): q for p in ((g[0], g[-1]) if genre == "steps" else g) for q in pres(p)}
        if not ici or ferme(t): continue
        n = niveaux(t.get("level"))
        for q in ici.values():
            if not meme(n, q): continue
            if genre == "steps":
                a, b = q.loin(g[0]), q.loin(g[-1])
                # Dessiné en entier sur le quai, l'escalier part de quelque part entre ses deux bouts.
                if min(a, b) <= 3: q.issues.append((q.place(g[0] if a <= b else g[-1]) if max(a, b) > 0.5 or not q.plein else (q.place(g[0]) + q.place(g[-1])) / 2, "S"))
            elif genre == "elevator":
                p = (sum(x[0] for x in g) / len(g), sum(x[1] for x in g) / len(g))
                if q.loin(p) <= 5: q.issues.append((q.place(p), "A"))
            else:
                # Un chemin de plain-pied : un point commun avec le bord du quai, et une suite au-dehors.
                for k, p in enumerate(g):
                    if ids[k] in q.noeuds and any(0 <= m < len(g) and q.loin(vers(p, g[m], 3)) > 1.2 for m in (k - 1, k + 1)): q.issues.append((q.place(p), "P"))
    for i, p, t in h.noeuds:
        n = niveaux(t.get("level"))
        if t.get("highway") == "elevator" and not ferme(t): [q.issues.append((q.place(p), "A")) for q in pres(p) if meme(n, q) and q.loin(p) <= 5]
        elif t.get("railway") == "train_station_entrance" and not ferme(t): [q.issues.append((q.place(p), "P")) for q in pres(p) if (n or {0.0}) & (q.niveaux or {0.0}) and q.loin(p) <= 3]
        elif t.get("railway") == "buffer_stop":
            # Un heurtoir au ras d'un bout du quai : la voie finit là.
            for q in pres(p):
                s = q.place(p)
                if q.cote(p) <= 14 and (-25 <= s <= 25 or q.long - 25 <= s <= q.long + 25): q.fins.add(0 if s < q.long / 2 else 1)
    # Un vrai terminus : au moins trois quais finissent du même côté, et le hall est là, au bout.
    for q in out:
        if len(q.fins) != 1: continue
        k = next(iter(q.fins)); c = q.centre(); freres = sum(1 for o in out if o.fins == {k} and abs((o.cap - q.cap + 90) % 180 - 90) < 25 and metres(o.centre(), c) < 180)
        if freres >= 3: q.issues.append((k * q.long, "H"))
    return out


def vers(a, b, d): k = min(1, d / max(0.1, metres(a, b))); return a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k


def ligne(q, gares):
    """Une ligne de la table. Un quai trop peu dessiné pour s'y fier y reste, sans issue : il fait taire l'application au lieu de la tromper."""
    places = []
    for s, g in sorted(q.issues):
        s = min(max(s, 0), q.long)
        if places and s - places[-1][0] < 6: places[-1][1].add(g)
        else: places.append((s, {g}))
    # Une seule issue, un simple chemin : le reste n'a sans doute pas été dessiné. Profond sous terre, c'est fréquent.
    if not places or len(places) == 1 and places[0][1] == {"P"} or q.niveaux and max(q.niveaux) <= -2: places = []
    la, lo = q.centre(); refs = morceaux(q.tags.get("ref:FR:STIF")); refs |= {"z" + gares[r] for r in refs if r in gares}; voies = morceaux(q.tags.get("ref") or q.tags.get("local_ref"))
    return "%.5f" % la, "%.5f" % lo, str(round(q.cap)), str(round(q.long)), ",".join(sorted(refs)), ",".join(sorted(v for v in voies if len(v) <= 4)), ",".join(str(round(s)) for s, _ in places), "<>"[next(iter(q.fins))] if len(q.fins) == 1 else ""


def extrait(nom, dossier):
    gros, petit = os.path.join(dossier, "gros.pbf"), os.path.join(dossier, "petit.pbf")
    with urllib.request.urlopen(urllib.request.Request(EXTRAITS.format(nom), headers=AGENT), timeout=300) as r, open(gros, "wb") as f:
        while b := r.read(1 << 20): f.write(b)
    subprocess.run(["osmium", "tags-filter", "-O", "-o", petit, gros, *GARDER], check=True); os.remove(gros); return petit


def principal(sources):
    # Tant qu'un train n'est pas suivi, on ne connaît que sa gare : « z » et le numéro de celle dont dépend chaque quai.
    lignes = set(); gares = {str(a["arrid"]): str(a["zdaid"]) for a in construire.jeu("arrets") if a.get("zdaid")}
    if len(gares) < 10_000: sys.exit("Arrêts d'Île-de-France incomplets : la table d'avant est gardée")
    with tempfile.TemporaryDirectory() as d:
        for nom in sources:
            h = lire(nom if os.path.exists(nom) else extrait(nom, d)); l = quais(h); r = {ligne(q, gares) for q in l}; lignes |= r; print(f"{nom} : {len(r)} quais, {sum(bool(x[6]) for x in r)} dont on connaît les issues", flush=True)
            if len(r) < 50: sys.exit(f"{nom} est presque vide : la table d'avant est gardée")
    avant = sum(1 for x in open(SORTIE, encoding="utf-8") if x[:1] not in "#\n" and x.split("\t")[6]) if os.path.exists(SORTIE) else 0
    apres = sum(bool(x[6]) for x in lignes)
    if apres < 0.7 * avant: sys.exit(f"{apres} quais au lieu de {avant} : la table d'avant est gardée")
    with open(SORTIE, "w", encoding="utf-8") as f:
        f.write("# quai de train : latitude, longitude, cap de son axe, longueur, numéros officiels (z : sa gare), voies, places de ses issues en mètres depuis son début, bout où la voie finit (< début, > fin). © OpenStreetMap, ODbL\n"); f.writelines("\t".join(x) + "\n" for x in sorted(lignes))
    print(len(lignes), "quais,", apres, "avec leurs issues")


if __name__ == "__main__": principal(sys.argv[1:] or TERRITOIRES)
