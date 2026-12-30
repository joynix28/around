#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Où l'application marche, vérifié : les réseaux de France, et ce qui part vraiment de chaque grande ville.

    python3 tools/donnees/monde.py            chaque semaine : reseaux.tsv et villes.tsv, embarqués
    python3 tools/donnees/monde.py --fond     rarement : contours des pays et des régions, liste des villes

Rien n'est affirmé d'après une liste : une ville où aucun véhicule ne passe disparaît de la carte.
Sources et licences : voir NOTICE.md.
"""
import collections, concurrent.futures, csv, datetime, gzip, io, json, math, os, re, sys, time, unicodedata, urllib.parse, urllib.request, zipfile

ICI = os.path.dirname(os.path.abspath(__file__)); RACINE = os.path.join(ICI, "..", ".."); ASSETS = os.path.join(RACINE, "app", "src", "main", "assets")
AGENT = {"User-Agent": "Idfmium-donnees/2.0 (+https://github.com/joynix28/idfmium; github-appdev@short-link.fr)", "Accept-Encoding": "gzip"}
LANGUES = ("FR", "EN", "ES", "IT", "DE", "NL", "PT")
# Combien de villes par pays : les voisins d'abord, puis le reste de l'Europe.
PAYS = dict(BE=22, CH=22, LU=3, DE=42, NL=20, IT=48, ES=48, PT=18, GB=40, IE=5, AT=10, DK=6, SE=8, NO=6, FI=6, PL=15, CZ=8, SK=4, HU=6, SI=3, HR=5, RO=6, BG=4, RS=3, GR=3, EE=2, LV=2, LT=3, IS=1, MC=1, AD=1)
AILLEURS = {"CA": ("Montréal", "Québec", "Toronto", "Ottawa", "Vancouver"), "US": ("New York City", "Boston", "Chicago", "San Francisco", "Washington"), "JP": ("Tokyo", "Osaka", "Kyoto"), "AU": ("Sydney", "Melbourne", "Brisbane"), "NZ": ("Auckland", "Wellington"), "BR": ("São Paulo", "Rio de Janeiro")}
# Transitous nomme ses flux comme il veut ; sa licence dit de quel jeu de données chacun vient. Ceux-ci ne le disent pas.
SANS_LIEN = {"lyon-tcl": "horaires-theoriques-du-reseau-transports-en-commun-lyonnais", "transports-faure-28bi": "horaires-theoriques-du-reseau-transports-en-commun-lyonnais", "cars-faure-tcl": "horaires-theoriques-du-reseau-transports-en-commun-lyonnais"}
# Servis par un autre jeu que le leur.
AUTRES = {"horaires-des-lignes-transilien-1", "flixbus-horaires-theoriques-du-reseau-europeen-1", "blablacar-bus-horaires-theoriques-et-temps-reel-du-reseau-europeen", "offre-de-transport-du-reseau-tango-de-nimes-metropole-gtfs-gtfs-rt", "offre-de-transport-du-reseau-fluo-grand-est-moselle-57", "donnees-tac-reseau-de-transport-de-grand-chatellerault-2025", "offre-du-reseau-de-transport-interurbain-fluo-grand-est"}


def lire(url, essais=4, attente=60):
    for i in range(essais):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=attente) as r:
                b = r.read(); return gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b
        except Exception as e:
            if i == essais - 1: raise
            print("  nouvel essai :", str(e)[:90], flush=True); time.sleep(4 * (i + 1))


def propre(s): return " ".join(str("" if s is None else s).replace("\t", " ").split())
def simple(s): return unicodedata.normalize("NFD", s or "").encode("ascii", "ignore").decode().lower()


def ecrire(chemin, titre, lignes, garde=True):
    os.makedirs(os.path.dirname(chemin), exist_ok=True)
    avant = sum(1 for l in open(chemin, encoding="utf-8") if not l.startswith("#")) if os.path.exists(chemin) else 0
    if garde and len(lignes) < avant * 0.8: raise SystemExit(f"{chemin} : {len(lignes)} lignes au lieu de {avant}, rien n'est écrit")
    with open(chemin, "w", encoding="utf-8", newline="\n") as f:
        f.write("# " + titre + "\n")
        for l in lignes: f.write("\t".join(propre(c) for c in l) + "\n")
    print(f"  → {os.path.basename(chemin)} : {len(lignes)} lignes, {os.path.getsize(chemin) // 1024} ko", flush=True)


# --- Le fond : contours et liste des villes

def encoder(points, f=1000):
    """Polyligne de Google, trois décimales : la centaine de mètres suffit à un contour."""
    s, pa, po = [], 0, 0
    for lo, la in points:
        a, o = round(la * f), round(lo * f)
        for d in (a - pa, o - po):
            d = ~(d << 1) if d < 0 else d << 1
            while d >= 0x20: s.append(chr((0x20 | (d & 0x1F)) + 63)); d >>= 5
            s.append(chr(d + 63))
        pa, po = a, o
    return "".join(s)


def simplifier(pts, tol):
    if len(pts) < 4: return pts
    k = math.cos(math.radians(pts[0][1])) * 111320; xy = [(p[0] * k, p[1] * 110540) for p in pts]
    # Un contour fermé se coupe en deux au point le plus loin, sinon tout s'aplatit.
    loin = max(range(len(xy)), key=lambda i: math.hypot(xy[i][0] - xy[0][0], xy[i][1] - xy[0][1]))
    garder = [False] * len(pts); garder[0] = garder[-1] = garder[loin] = True; pile = [(0, loin), (loin, len(pts) - 1)]
    while pile:
        a, b = pile.pop(); (ax, ay), (bx, by) = xy[a], xy[b]; dx, dy = bx - ax, by - ay; n = dx * dx + dy * dy; pire, qui = tol, -1
        for i in range(a + 1, b):
            x, y = xy[i]; t = 0 if n == 0 else max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / n)); d = math.hypot(x - ax - t * dx, y - ay - t * dy)
            if d > pire: pire, qui = d, i
        if qui > 0: garder[qui] = True; pile += [(a, qui), (qui, b)]
    return [p for p, g in zip(pts, garder) if g]


def aire(p):
    k = math.cos(math.radians(p[0][1])); return abs(sum((a[0] * b[1] - b[0] * a[1]) for a, b in zip(p, p[1:] + p[:1]))) / 2 * k * 111.3 * 110.5


def anneaux(g, tol, mini, cadre=None):
    out = []
    for poly in (g["coordinates"] if g["type"] == "MultiPolygon" else [g["coordinates"]]):
        a = [(p[0], p[1]) for p in poly[0]]
        if aire(a) < mini or cadre and not any(cadre[0] < x < cadre[2] and cadre[1] < y < cadre[3] for x, y in a): continue
        s = simplifier(a, tol)
        if len(s) > 3: out.append((aire(a), s))
    return [s for _, s in sorted(out, key=lambda x: -x[0])]


def fond():
    monde = json.loads(lire("https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_10m_admin_0_countries.geojson", attente=240)); L = []
    vus = set()
    for f in sorted(monde["features"], key=lambda f: -aire([(p[0], p[1]) for p in (f["geometry"]["coordinates"][0][0] if f["geometry"]["type"] == "MultiPolygon" else f["geometry"]["coordinates"][0])])):
        p = f["properties"]; c = p["ISO_A2_EH"]
        if c in vus or c == "-99" or not (c in PAYS or c in ("FR", "LI", "SM", "BA", "ME", "MK", "AL", "XK", "BY", "UA", "MD") or c in AILLEURS): continue
        vus.add(c)
        petit = c in ("LU", "MC", "AD", "LI", "SM"); r = [] if c in AILLEURS else anneaux(f["geometry"], 250 if petit else 1600, 1 if petit else 90, (-25.5, 27.0, 45, 72))
        if r: L.append([c] + [encoder(x) for x in r])
    ecrire(os.path.join(ASSETS, "monde", "pays.tsv"), "Pays : code, contours (polylignes, trois décimales). Natural Earth, domaine public.", sorted(L), False)
    R = json.loads(lire("https://data.geopf.fr/wfs/ows?service=WFS&version=2.0.0&request=GetFeature&typename=ADMINEXPRESS-COG-CARTO.LATEST:region&outputFormat=application/json", attente=240)); L = []
    for f in R["features"]:
        p = f["properties"]; L.append([p["code_insee"], p["nom_officiel"]] + [encoder(x) for x in anneaux(f["geometry"], 700, 12)])
    ecrire(os.path.join(ASSETS, "monde", "regions.tsv"), "Régions de France : code, nom, contours (polylignes, trois décimales). IGN, Admin Express, Licence Ouverte.", sorted(L), False)
    # Les villes : pour la France, la plus grande de chaque agglomération ; ailleurs, les plus peuplées.
    com = json.loads(lire("https://geo.api.gouv.fr/communes?fields=nom,code,mairie,centre,population,codeRegion,codeEpci&format=json", attente=240)); epci = {x["code"]: x for x in json.loads(lire("https://geo.api.gouv.fr/epcis?fields=code,type"))}
    P = lambda x: x.get("population") or 0; tete = {}
    for x in com:
        k = x.get("codeEpci") or x["code"]
        if k not in tete or P(x) > P(tete[k]): tete[k] = x
    choix = [x for k, x in tete.items() if (k in epci and epci[k].get("type") in ("CA", "CU", "METRO", "MET69") or P(x) >= 11000) and x.get("codeRegion") not in ("987", "978", None)]; codes = {x["code"] for x in choix}
    choix += [x for x in com if P(x) >= 40000 and x["code"] not in codes and x.get("codeRegion") != "11"]; V = []
    for x in sorted(choix, key=lambda x: -P(x)): c = (x.get("mairie") or x["centre"])["coordinates"]; V.append(["FR", x["codeRegion"], x["nom"], f"{c[1]:.4f}", f"{c[0]:.4f}", P(x) // 1000])
    lieux = {}
    for f in json.loads(lire("https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_10m_populated_places.geojson", attente=240))["features"]: lieux[str(f["properties"].get("GEONAMESID"))] = f["properties"]
    z = zipfile.ZipFile(io.BytesIO(lire("https://download.geonames.org/export/dump/cities15000.zip", attente=240))); T = [l.split("\t") for l in z.read("cities15000.txt").decode().splitlines()]
    for c, n in list(PAYS.items()) + [(c, None) for c in AILLEURS]:
        l = sorted((t for t in T if t[8] == c and t[7] not in ("PPLX", "PPLQ", "PPLH")), key=lambda t: -int(t[14] or 0)); l = l[:n] if n else [t for t in l if t[1] in AILLEURS[c]]
        for t in l:
            q = lieux.get(t[0]) or {}; noms = [q.get("NAME_" + g) or t[1] for g in LANGUES]; V.append([c, "", noms[0] if len(set(noms)) == 1 else "|".join(noms), f"{float(t[4]):.4f}", f"{float(t[5]):.4f}", int(t[14] or 0) // 1000])
    ecrire(os.path.join(ICI, "villes.tsv"), "Villes interrogées chaque semaine : pays, région, nom (ou noms en sept langues), latitude, longitude, milliers d'habitants. geo.api.gouv.fr, GeoNames (CC BY 4.0), Natural Earth.", V, False)


# --- Chaque semaine : les réseaux de France

GENRES = (("vol", None), ("agregat", None), ("maritime", "B"), ("bac", "B"), ("navette a la voile", "B"), ("cable", "C"), ("telepherique", "C"), ("funiculaire", "C"), ("aeroport", "N"), ("saison", "S"), ("estival", "S"), ("hiver", "S"), ("skibus", "S"), ("tad", "D"), ("demande", "D"), ("trains regionaux", "T"), ("sncf", "T"), ("chemins de fer", "T"), ("europeen", "E"), ("national", "E"), ("scolaire", "K"), ("interurbain", "I"), ("cars ", "I"))


def genre(titre, sous):
    t = simple(titre)
    for m, g in GENRES:
        if m == "scolaire" and ("urbain" in t or "interurbain" in t): continue
        if m in t: return g
    return "U" if not sous or "urban" in sous else "I" if "intercity" in sous else "S" if "seasonal" in sous else "U"


def nom(titre):
    t = re.sub(r"^(Réseaux?|Trains) (?:(?:urbains?|périurbains?|interurbains?|scolaires?|maritimes?|européen|national|régionaux|saisonnier|et|TAD zonal|zonal)\b[ ,]*)*(?:de la |de l'|du |des |de |d')?", "", titre).strip(" -–")
    m = re.match(r"^(.+?) \((\d[\dAB]{1,2})\)$", t)
    if t in ("Corse", "Martinique", "Guadeloupe", "Guyane", "Mayotte"): return ("Bateaux de " if "maritime" in titre else "Cars de ") + t
    t = re.sub(r"^(bus|zone|navettes?|lignes?) ", lambda x: x[0].capitalize(), t)
    return f"Cars {t}" if m and "interurbain" in titre else (t or titre)


def reseaux():
    D = json.loads(lire("https://transport.data.gouv.fr/api/datasets", attente=240)); F = json.loads(lire("https://raw.githubusercontent.com/public-transport/transitous/main/feeds/fr.json"))["sources"]
    base = lambda s: re.sub(r"--\d+$", "", s["name"]); numeros = {n: d["slug"] for d in D for n in (d.get("datagouv_id"), d.get("id")) if n}
    jeu = lambda s: numeros.get(s.get("x-data-gov-fr-dataset-id")) or (s.get("license") or {}).get("url", "").rpartition("/datasets/")[2] or SANS_LIEN.get(base(s)) or base(s)
    ok = [s for s in F if not s.get("skip")]; flux = collections.defaultdict(set); vif = {jeu(s) for s in ok if s.get("spec") in ("gtfs-rt", "siri")}; liens = json.dumps(ok)
    for s in ok:
        if s.get("spec", "gtfs") in ("gtfs", "netex"): flux[jeu(s)].add(base(s))
    porte = set(flux) | AUTRES
    com = json.loads(lire("https://geo.api.gouv.fr/communes?fields=code,centre,population,codeRegion,codeDepartement,codeEpci&format=json", attente=240)); par = collections.defaultdict(list)
    for x in com:
        c = x["centre"]["coordinates"]; v = (c[1], c[0], (x.get("population") or 0) + 1, x.get("codeRegion") or "")
        for k in ("c" + x["code"], "e" + str(x.get("codeEpci")), "d" + str(x.get("codeDepartement")), "r" + str(x.get("codeRegion")), "p"): par[k].append(v)
    hier = datetime.date.today().isoformat(); L = []
    for d in D:
        if d.get("type") != "public-transit": continue
        g = genre(d["title"], d.get("sub_types") or []); R = [r for r in d["resources"] if r["format"] in ("GTFS", "NeTEx") and r.get("type") != "community"]
        if g is None or not R: continue
        M = [r.get("metadata") or {} for r in R]; fin = max((m["end_date"] for m in M if m.get("end_date")), default=""); zone = [y for a in d["covered_area"] for y in par.get({"commune": "c", "epci": "e", "departement": "d", "region": "r", "pays": "p"}[a["type"]] + (a["insee"] if a["type"] != "pays" else ""), [])]
        if not zone or fin and fin < hier and d["slug"] not in porte: continue
        w = sum(z[2] for z in zone); la = sum(z[0] * z[2] for z in zone) / w; lo = sum(z[1] * z[2] for z in zone) / w; reg = collections.Counter()
        for z in zone: reg[z[3]] += z[2]
        pays = any(a["type"] == "pays" for a in d["covered_area"]) and not any("Monaco" in a["nom"] for a in d["covered_area"])
        if any("Monaco" in a["nom"] for a in d["covered_area"]): la, lo, reg = 43.738, 7.424, collections.Counter({"93": w})
        st = [m.get("stats") or {} for m in M]; ici = d["slug"] in porte or any(r["url"] in liens or r["original_url"] in liens for r in R)
        rt = any(r["format"] in ("gtfs-rt", "SIRI", "SIRI Lite") for r in d["resources"]); modes = "".join(sorted({{"tramway": "T", "subway": "M", "metro": "M", "rail": "R", "ferry": "F", "gondola": "G", "cable_car": "G", "funicular": "G", "coach": "C"}.get(m, "B") for r in R for m in (r.get("modes") or [])}))
        L.append([nom(d["title"]), g, "" if pays else ",".join(r for r, n in reg.most_common(3) if n > w * 0.12 and r), "France" if pays else ", ".join(re.sub(r"^(CA|CC|CU|Métropole) (de |d'|du |des |de la |de l')?", "", a["nom"]) for a in d["covered_area"][:3]), f"{la:.3f}", f"{lo:.3f}", modes, max((s.get("routes_count") or 0 for s in st), default=0), max((s.get("stops_count") or 0 for s in st), default=0), fin, 2 if rt and d["slug"] in vif else 1 if rt else 0, 1 if ici else 0, min(flux.get(d["slug"], ()), default=d["slug"]), ",".join(sorted(flux.get(d["slug"], ())))])
    L.sort(key=lambda l: (-int(l[8]), l[0])); vus = set(); L = [l for l in L if not ((simple(l[0]), l[2], l[1]) in vus or vus.add((simple(l[0]), l[2], l[1])))]
    ecrire(os.path.join(ASSETS, "donnees", "reseaux.tsv"), "Réseaux de France : nom, genre, régions, territoire, latitude, longitude, modes, lignes, arrêts, horaires jusqu'au, temps réel (2 : servi ici), servi ici, son flux chez Transitous, tous ses flux. Point d'accès national transport.data.gouv.fr.", L)
    return {f: l[0] for l in L for f in l[13].split(",") if f}


# --- Chaque semaine : ce qui part de chaque ville

TITRES = re.compile(r"(?i)[ ,]+(s\.?\s?p\.?\s?a\.?|s\.?r\.?l\.?|gmbh( & co\.? kg)?|ag|s\.?a\.?u?\.?|s\.?l\.?u?\.?|a\.s\.|e\.p\.e\.|b\.v\.|n\.v\.|ltd|plc|sp\. z o\.o\.)$")


def propres(a):
    a = re.sub(r"\s*\((?:Data from|TfL).*\)$", "", a.split(" · ")[0]); a = re.sub(r"[_]+", " ", a)
    for _ in range(2): a = TITRES.sub("", a.strip())
    return {"NMBS/SNCB": "SNCB", "LETEC": "TEC", "Schweizerische Bundesbahnen SBB": "CFF", "Schweizerische Bundesbahnen": "CFF", "TRENITALIA": "Trenitalia", "RENFE OPERADORA": "Renfe", "FlixBus-eu": "FlixBus", "CP - Comboios de Portugal": "CP", "SNCF VOYAGEURS": "SNCF", "SNCF Voyageurs": "SNCF"}.get(a, a)[:44]


MODE = {"BUS": "B", "TRAM": "T", "SUBWAY": "M", "COACH": "C", "FERRY": "F", "FUNICULAR": "G", "AERIAL_LIFT": "G"}


def ville(v, vif, titres):
    # Partout la même heure du matin : à Tokyo ou à Fort-de-France, elle ne vient pas au même moment.
    c, reg, n, la, lo, pop = v; ecart = round(float(lo) / 15); quand = QUAND if -2 <= ecart <= 3 else (datetime.datetime.fromisoformat(QUAND.replace("Z", "+00:00")) - datetime.timedelta(hours=ecart)).strftime("%Y-%m-%dT%H:%M:%SZ")
    q = dict(center=f"{la},{lo}", radius=1500, exactRadius="true", n=220, window=3600, time=quand, withAlerts="false", language="fr")
    try: S = json.loads(lire("https://api.transitous.org/api/v6/stoptimes?" + urllib.parse.urlencode(q), 3)).get("stopTimes", [])
    except Exception as e: print("  sans réponse :", n, str(e)[:60]); return None
    if len(S) < 8: return None
    lignes, noms, modes, live = set(), collections.Counter(), collections.Counter(), False
    for s in S:
        flux = (s.get("routeId") or "").split("_")[0]; slug = re.sub(r"--\d+$", "", flux.partition("-")[2]); m = MODE.get(s["mode"], "R" if "RAIL" in s["mode"] or s["mode"] in ("SUBURBAN", "LONG_DISTANCE") else "B"); lignes.add((s.get("routeShortName") if m != "R" else s.get("agencyName"), s.get("agencyName"))); modes[m] += 1; live |= bool(s.get("realTime")) or (flux.partition("-")[0], slug) in vif
        noms[titres.get(slug) or propres(s.get("agencyName") or "")] += 1
    return [c, reg, n, la, lo, pop, len(lignes), "".join(m for m, _ in modes.most_common()), 1 if live else 0, " · ".join(x for x, _ in noms.most_common(7) if x)]


def prochain():
    """Le prochain mardi hors vacances évidentes, à huit heures et demie : l'heure où tout roule."""
    d = datetime.date.today() + datetime.timedelta(days=1)
    while d.weekday() != 1: d += datetime.timedelta(days=1)
    return d.isoformat() + "T07:30:00Z"


def villes(titres):
    V = [l.rstrip("\n").split("\t") for l in open(os.path.join(ICI, "villes.tsv"), encoding="utf-8") if not l.startswith("#")]; vif = set()
    for c in sorted({v[0] for v in V}):
        try: vif |= {(c.lower(), re.sub(r"--\d+$", "", s["name"])) for s in json.loads(lire(f"https://raw.githubusercontent.com/public-transport/transitous/main/feeds/{c.lower()}.json", 2))["sources"] if not s.get("skip") and s.get("spec") in ("gtfs-rt", "siri")}
        except Exception: print("  pas de liste pour", c)
    # Trois demandes à la fois, une fois par semaine : ce service est tenu par des bénévoles.
    with concurrent.futures.ThreadPoolExecutor(3) as ex: L = [l for l in ex.map(lambda v: ville(v, vif, titres), V) if l]
    ecrire(os.path.join(ASSETS, "donnees", "villes.tsv"), "Villes où des véhicules passent, vérifié : pays, région, nom, latitude, longitude, milliers d'habitants, lignes, modes, temps réel publié, réseaux. Transitous.", L)


if __name__ == "__main__":
    QUAND = os.environ.get("QUAND") or prochain()
    if "--fond" in sys.argv: fond()
    elif "--reseaux" in sys.argv: reseaux()
    else: print("heure demandée :", QUAND); villes(reseaux())
