#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Prépare les données ouvertes embarquées dans l'application (recherche d'arrêts et tracés sans réseau).

    python3 tools/donnees/construire.py [dossier_cache]

Écrit app/src/main/assets/donnees/*.tsv. Sources et licences : voir NOTICE.md.
"""
import collections, csv, datetime, io, json, math, os, sys, time, urllib.parse, urllib.request

RACINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
SORTIE = os.path.join(RACINE, "app", "src", "main", "assets", "donnees")
CACHE = sys.argv[1] if len(sys.argv) > 1 else None
IDFM = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/{}/exports/json"
AGENT = {"User-Agent": "Idfmium-donnees/2.0 (+https://github.com/joynix28/idfmium)", "Accept": "application/json"}


def lire(url, essais=4):
    for i in range(essais):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=240) as r:
                return r.read()
        except Exception as e:  # un serveur public peut être occupé
            if i == essais - 1: raise
            print("  nouvel essai :", e, flush=True); time.sleep(5 * (i + 1))


def jeu(nom, **q):
    chemin = CACHE and os.path.join(CACHE, nom + ".json")
    if chemin and os.path.exists(chemin):
        lignes = json.load(open(chemin, encoding="utf-8"))
    else:
        lignes = json.loads(lire(IDFM.format(nom) + ("?" + urllib.parse.urlencode(q) if q else "")))
        if chemin: json.dump(lignes, open(chemin, "w", encoding="utf-8"))
    print(f"{nom} : {len(lignes)} enregistrements", flush=True)
    return lignes


def propre(s): return " ".join(str("" if s is None else s).replace("\t", " ").split())


def ecrire(nom, titre, lignes):
    os.makedirs(SORTIE, exist_ok=True); chemin = os.path.join(SORTIE, nom)
    with open(chemin, "w", encoding="utf-8", newline="\n") as f:
        f.write("# " + titre + "\n")
        for l in lignes: f.write("\t".join(propre(c) for c in l) + "\n")
    print(f"  → {nom} : {len(lignes)} lignes, {os.path.getsize(chemin) // 1024} ko", flush=True)


# --- Géométrie

def encoder(points):
    """Polyligne de Google, précision 5 (un mètre)."""
    s, pa, po = [], 0, 0
    for la, lo in points:
        a, o = round(la * 1e5), round(lo * 1e5)
        for d in (a - pa, o - po):
            d = ~(d << 1) if d < 0 else d << 1
            while d >= 0x20: s.append(chr((0x20 | (d & 0x1F)) + 63)); d >>= 5
            s.append(chr(d + 63))
        pa, po = a, o
    return "".join(s)


def simplifier(pts, tol):
    """Douglas-Peucker, tolérance en mètres."""
    if len(pts) < 3: return pts
    k = math.cos(math.radians(pts[0][0])) * 111320; xy = [(p[1] * k, p[0] * 110540) for p in pts]
    garder = [False] * len(pts); garder[0] = garder[-1] = True; pile = [(0, len(pts) - 1)]
    while pile:
        a, b = pile.pop(); (ax, ay), (bx, by) = xy[a], xy[b]; dx, dy = bx - ax, by - ay; n = dx * dx + dy * dy; pire, qui = tol, -1
        for i in range(a + 1, b):
            x, y = xy[i]; t = 0 if n == 0 else max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / n)); d = math.hypot(x - ax - t * dx, y - ay - t * dy)
            if d > pire: pire, qui = d, i
        if qui > 0: garder[qui] = True; pile += [(a, qui), (qui, b)]
    return [p for p, g in zip(pts, garder) if g]


# --- Lignes

FERRE = {"metro": "METRO", "tram": "TRAM", "funicular": "FUNI", "cableway": "CABLE"}


def mode(l):
    m, s, n = l.get("transportmode"), l.get("transportsubmode"), propre(l.get("shortname_line"))
    if m in FERRE: return FERRE[m]
    if m == "rail": return "RER" if n in ("A", "B", "C", "D", "E") else "TRAIN"
    if s == "nightBus" or n.startswith("N") and n[1:].isdigit(): return "NIGHT"
    return "BUS"


def lignes():
    out = []
    for l in jeu("referentiel-des-lignes"):
        if l.get("status") not in (None, "active", "prochainement active"): continue
        reseau = l.get("networkname") or l.get("operatorname") or ""
        out.append((l["id_line"], l.get("shortname_line") or l.get("name_line"), mode(l), (l.get("colourweb_hexa") or "").lower(), (l.get("textcolourweb_hexa") or "").lower(), reseau, "" if l.get("status") != "prochainement active" else "1"))
    out.sort(); ecrire("lignes.tsv", "ligne, nom, mode, couleur, encre, réseau, 1 si pas encore ouverte", out)
    return {l[0]: l for l in out}


def rails(connues):
    """Le tracé réel des voies, tronçon par tronçon, pour dessiner le réseau et les trajets."""
    out = []
    for t in jeu("traces-du-reseau-ferre-idf"):
        i = propre(t.get("idrefligc"))
        if i not in connues: continue
        pts = [(c[1], c[0]) for c in t["geo_shape"]["geometry"]["coordinates"]]
        if len(pts) > 1: out.append((i, encoder(simplifier(pts, 3.0))))
    out.sort(); ecrire("rails.tsv", "ligne, tracé d'un tronçon (polyligne, précision 5)", out)


# --- Arrêts

def arrets():
    """Tous les arrêts desservis : le numéro que tous les services connaissent, les autres noms, les lignes."""
    zda = {str(a["arrid"]): str(a["zdaid"]) for a in jeu("arrets", select="arrid,zdaid") if a.get("zdaid")}
    zdc = {str(a["zdaid"]): str(a["zdcid"]) for a in jeu("zones-d-arrets") if a.get("zdcid")}
    fiche = {str(z["zdcid"]): z for z in jeu("zones-de-correspondance")}
    quais = collections.defaultdict(set)
    for a, z in zda.items():
        if z in zdc: quais[zdc[z]].update((a, z))
    vus = {}
    for r in jeu("arrets-lignes", select="id,stop_id,stop_name,stop_lon,stop_lat,nom_commune"):
        n = str(r["stop_id"]).split(":")[-1]
        zone = zdc.get(n if "monomodal" in r["stop_id"] else zda.get(n, ""))
        if not zone or not r.get("stop_lat"): continue
        a = vus.setdefault(zone, {"lignes": set(), "pts": {}, "noms": collections.Counter(), "ville": propre(r.get("nom_commune"))})
        a["lignes"].add(r["id"].split(":")[-1].lstrip("C").lstrip("0")); a["pts"][n] = (float(r["stop_lat"]), float(r["stop_lon"])); a["noms"][propre(r["stop_name"])] += 1
    out = []
    for zone, a in vus.items():
        z = fiche.get(zone, {}); nom = propre(z.get("zdcname")) or a["noms"].most_common(1)[0][0]; ville = propre(z.get("zdctown")) or a["ville"]; insee = propre(z.get("zdcpostalregion"))
        if insee.startswith("751") and len(insee) == 5: q = int(insee[3:]); ville = "Paris " + ("1er" if q == 1 else f"{q}e")
        autres = [k for k, _ in a["noms"].most_common() if k.lower() != nom.lower()][:4]
        la = sum(p[0] for p in a["pts"].values()) / len(a["pts"]); lo = sum(p[1] for p in a["pts"].values()) / len(a["pts"])
        out.append((zone, nom, ville, "%.5f" % la, "%.5f" % lo, ",".join(sorted(a["lignes"], key=lambda x: (len(x), x))), "|".join(autres), ",".join(sorted(quais[zone] - {zone}, key=int))))
    out.sort(key=lambda r: int(r[0])); ecrire("arrets.tsv", "arrêt, nom, ville, latitude, longitude, lignes (sans le C ni les zéros), autres noms, numéros de ses quais", out)
    return out


def gares(idf):
    """Les gares du reste de la France. Trainline, ODbL : https://github.com/trainline-eu/stations"""
    chemin = CACHE and os.path.join(CACHE, "stations.csv")
    brut = open(chemin, "rb").read() if chemin and os.path.exists(chemin) else lire("https://raw.githubusercontent.com/trainline-eu/stations/master/stations.csv")
    if chemin: open(chemin, "wb").write(brut)
    pres = collections.defaultdict(list)
    for r in idf: pres[(round(float(r[3]), 2), round(float(r[4]), 2))].append((float(r[3]), float(r[4])))
    out = []
    for s in csv.DictReader(io.StringIO(brut.decode("utf-8")), delimiter=";"):
        if s.get("country") != "FR" or not s.get("latitude") or s.get("is_suggestable") != "t" or s.get("sncf_is_enabled") != "t": continue
        la, lo = float(s["latitude"]), float(s["longitude"]); uic = s.get("uic8_sncf") or s.get("uic")
        voisins = [p for i in (-1, 0, 1) for j in (-1, 0, 1) for p in pres.get((round(la + i / 100, 2), round(lo + j / 100, 2)), [])]
        if not uic or any(math.hypot((p[0] - la) * 111, (p[1] - lo) * 73) < 0.45 for p in voisins): continue
        out.append((uic, s["name"], "%.5f" % la, "%.5f" % lo, "1" if s.get("is_main_station") == "t" or s.get("is_city") == "t" else ""))
    out.sort(); ecrire("gares.tsv", "code UIC, nom, latitude, longitude, 1 si grande gare", out)


# --- Dans la gare

def voitures():
    """Où monter pour descendre devant la correspondance ou la sortie (données RATP)."""
    genre = {"Ascenseur": "A", "Escalator": "E", "Escalier": "S"}; rangs, sorties = set(), {}
    for r in jeu("positionnement-dans-la-rame"):
        ou, sur = r.get("position"), r.get("position_max")
        if not ou or not sur or r.get("from_type") != "stop_point": continue
        quai = r["to_type"] == "stop_point"
        rangs.add((str(r["from_id"]), ("s" if quai else "a") + str(r["to_id"]), str(ou), str(sur), genre.get(r.get("equipment_type"), "")))
        if not quai: sorties[str(r["to_id"])] = propre(r.get("to_name"))
    ecrire("voitures.tsv", "quai d'arrivée, s=quai ou a=sortie, voiture, nombre de voitures, A ascenseur E escalator S escalier", sorted(rangs))
    out = []
    for a in jeu("acces"):
        i = str(a["accid"]); g = a.get("accgeopoint")
        if i not in sorties or not g or a.get("accisexit") == "false": continue
        n = propre(a.get("accshortname")); nom = sorties[i] or propre(a.get("accname"))
        out.append((i, n if n != "0" else "", nom, "%.5f" % g["lat"], "%.5f" % g["lon"]))
    ecrire("sorties.tsv", "sortie, numéro, nom, latitude, longitude", sorted(out))


def confort():
    out = []
    for t in jeu("sanitaires-reseau-ratp"):
        g = t.get("coord_geo")
        if g and t.get("accessible_au_public") != "non":
            out.append(("T", "%.5f" % g["lat"], "%.5f" % g["lon"], ("Gratuites" if t.get("tarif_gratuit_payant") == "gratuit" else "Payantes") + (", accessibles en fauteuil" if t.get("accessibilite_pmr") == "oui" else "") + ". " + propre(t.get("localisation"))))
    for f in jeu("fontaines-arrets-de-transport-en-commun-didf"):
        g = f.get("pointgeo")
        if g: out.append(("E", "%.5f" % g["lat"], "%.5f" % g["lon"], propre(f.get("type_fontaine"))))
    ecrire("confort.tsv", "T toilettes E eau, latitude, longitude, précision", sorted(out))


def affluence(idf):
    """À quelle heure entre-t-on dans chaque gare, d'habitude. Trois jours types, vingt-quatre heures, de 0 à 99."""
    connus = {r[0] for r in idf}; jours = {"JOHV": 0, "SAHV": 1, "DIJFP": 2}; tout = {}
    for r in jeu("validations-reseau-ferre-profils-horaires-par-jour-type-1er-trimestre"):
        j = jours.get(r.get("cat_jour")); h = propre(r.get("trnc_horr_60")).split("H")[0]
        if j is None or not h.isdigit() or r.get("ida") is None: continue
        z = str(int(r["ida"]))
        if z in connus: tout.setdefault(z, [[0.0] * 24 for _ in range(3)])[j][int(h)] += float(r.get("pourcentage_validations") or 0)
    out = []
    for z, js in tout.items():
        m = max(max(j) for j in js)
        if m > 0: out.append((z, *["".join("%02d" % min(99, round(v / m * 99)) for v in j) for j in js]))
    out.sort(key=lambda r: int(r[0])); ecrire("affluence.tsv", "arrêt, jour ouvré, samedi, dimanche : 24 valeurs de 00 à 99", out)


if __name__ == "__main__":
    connues = lignes(); rails(connues); idf = arrets(); gares(idf); voitures(); confort(); affluence(idf)
    ecrire("date.tsv", "jour des données", [(datetime.date.today().isoformat(),)])
