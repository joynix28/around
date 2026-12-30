#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Où l'application marche, vérifié : les réseaux de France, et ce qui part vraiment de chaque grande ville.

    python3 tools/donnees/monde.py            chaque semaine, le matin : direct.tsv, reseaux.tsv et villes.tsv, embarqués
    python3 tools/donnees/monde.py --reseaux  sans les villes
    python3 tools/donnees/monde.py --fond     rarement : contours des pays et des régions, liste des villes

Rien n'est affirmé d'après une liste : une ville où aucun véhicule ne passe disparaît de la carte.
Sources et licences : voir NOTICE.md.
"""
import collections, concurrent.futures, csv, datetime, gzip, io, json, math, os, re, sys, time, unicodedata, urllib.parse, urllib.request, zipfile
import xml.etree.ElementTree as ET

ICI = os.path.dirname(os.path.abspath(__file__)); RACINE = os.path.join(ICI, "..", ".."); ASSETS = os.path.join(RACINE, "app", "src", "main", "assets")
AGENT = {"User-Agent": "IDFMium-donnees/2.0 (+https://github.com/joynix28/idfmium; github-appdev@short-link.fr)", "Accept-Encoding": "gzip"}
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


# --- Chaque semaine : ce qui est vraiment en direct, là, maintenant

VRAI = re.compile(r"^[^:]*:(?:Service|Vehicle)Journey:(.+?)(?::LOC)?$")


def coeur(t):
    """« CA_TULLE:VehicleJourney:155 » et « CA_TULLE:ServiceJourney:155:LOC » sont la même course. Comme Direct.core, dans l'application."""
    t = re.sub(r"^\[\w+\]\[\w+\]|^op\d_", "", t); m = VRAI.match(t) or re.match(r"(\d{1,6})_20\d{6}$", t); return (m.group(1) if m else t).replace(":", "-")


def coupe(t, bout):
    """Ce qui se compare d'un numéro de course quand son habillage change d'un fichier à l'autre : les chiffres d'un bout, ou, à la SNCB, tout sauf le tampon « :T3992197117 »."""
    if bout == "partiel": return coeur(re.sub(r":T\d+$", "", t))
    c = re.match(r"\d+", t) if bout == "debut" else re.search(r"\d+$", t) if bout == "fin" else None; return c.group() if c else coeur(t)


def flux_de(route): return re.sub(r"--\d+$", "", (route or "").split("_")[0].partition("-")[2])


def observer(V):
    """Une heure de passages autour de chaque ville de France : par flux, combien sont en direct, et quelles courses."""
    def une(v):
        # Au centre des plus grandes villes, une heure entière est trop pour ce service : on regarde alors plus près, moins longtemps.
        for rayon, duree in ((2500, 3600), (900, 1800)):
            q = dict(center=f"{v[3]},{v[4]}", radius=rayon, exactRadius="true", n=250, window=duree, withAlerts="false")
            try: return json.loads(lire("https://api.transitous.org/api/v6/stoptimes?" + urllib.parse.urlencode(q), 1)).get("stopTimes", [])
            except Exception as e: print("  sans réponse :", v[2], rayon, str(e)[:60], flush=True); time.sleep(3)
        return []
    vus = collections.defaultdict(lambda: dict(direct=0, passages=[])); T = "reseaux.tsv"
    loin = [l.rstrip("\n").split("\t") for l in open(os.path.join(ASSETS, "donnees", T), encoding="utf-8") if not l.startswith("#")] if os.path.exists(os.path.join(ASSETS, "donnees", T)) else []
    def tout():
        with concurrent.futures.ThreadPoolExecutor(3) as ex:
            yield from ex.map(une, V)
            # Les petits réseaux loin de ces villes sont regardés au milieu de leur territoire.
            yield from ex.map(une, [["FR", "", l[0], l[4], l[5]] for l in loin if l[10] != "0" and len(l) > 13 and l[13] and not any(f in vus for f in l[13].split(","))])
    if True:
        for S in tout():
            for x in S:
                tag = (x.get("routeId") or "").split("_")[0]
                if not tag.startswith("fr-") or not x["tripId"].startswith(tag + "_", 15): continue
                f = vus[flux_de(tag)]; f["direct"] += bool(x.get("realTime")); prevu = x["place"].get("scheduledDeparture") or x["place"].get("scheduledArrival")
                f["passages"].append([x["tripId"][16 + len(tag):], x["routeId"][len(tag) + 1:], (x["place"].get("stopId") or "")[len(tag) + 1:], int(datetime.datetime.fromisoformat(prevu.replace("Z", "+00:00")).timestamp()) if prevu else 0, x["place"].get("lat") or 0, x["place"].get("lon") or 0, bool(x.get("realTime")), (x.get("routeShortName") or "").lower(), ((x.get("tripTo") or {}).get("stopId") or "")[len(tag) + 1:], x.get("directionId") or "", x["tripId"]])
    return dict(vus)


def proto(b):
    i, n = 0, len(b)
    def v():
        nonlocal i; r = s = 0
        while True:
            x = b[i]; i += 1; r |= (x & 127) << s; s += 7
            if x < 128: return r
    while i < n:
        k = v(); w = k & 7
        if w == 0: yield k >> 3, v()
        elif w == 2: l = v(); yield k >> 3, b[i:i + l]; i += l
        elif w in (1, 5): i += 8 if w == 1 else 4
        else: raise ValueError("format inconnu")


def signe(x): return x - (1 << 64) if x >> 63 else x


def lire_gtfs_rt(b):
    """Les courses annoncées : leur numéro, et l'heure et le retard à chaque arrêt ; puis (ligne, arrêt, minute prévue) quand le retard est donné."""
    courses, prevus = {}, set()
    for f, x in proto(b):
        if f != 2: continue
        for g, y in proto(x):
            if g != 3: continue
            ligne, course, A = "", "", {}
            for h, z in proto(y):
                if h == 1:
                    for k, w in proto(z):
                        if k == 1: course = w.decode()
                        if k == 5: ligne = w.decode().removesuffix(":LOC")
                if h == 2:
                    q = dict(proto(z)); e = dict(proto(q[3] if 3 in q else q.get(2, b"")))
                    if 4 in q: A[q[4].decode()] = (signe(e[2]) if 2 in e else None, signe(e[1]) if 1 in e else None)
            if course: courses[course] = A
            for arret, (t, d) in A.items():
                if t and d is not None: prevus.add((ligne, arret, (t - d) // 60))
    return courses, prevus


def reconnaitre(courses, prevus, P, entiers):
    """Combien de ces passages sont vraiment annoncés, et par quel bout de leur numéro. L'heure de la fiche, recopiée à la seconde
    près sans un mot de retard, n'est pas du direct : l'application ne la montre pas comme telle, et elle ne compte pas ici.
    Dès qu'une seule course se reconnaît à son numéro entier, on ne le coupe pas : « 648:3 » et « 648:4 » sont deux départs."""
    mieux = 0, ""; exacts = {coeur(p[0]) for p in P}; entiers = entiers or any(coeur(t) in exacts for t in courses)
    for bout in ("",) if entiers else ("", "partiel", "debut", "fin"):
        C = {coupe(t, bout): A for t, A in courses.items()}; ici = {coupe(p[0], bout) for p in P}
        if bout and (len(C) < len(courses) or len(ici) < len({p[0] for p in P}) or not ici or min(map(len, ici)) < 4): continue
        # Ligne par ligne, comme l'application : certains services numérotent autrement les courses d'une partie de leurs lignes.
        ids = {p[1] for p in P if coupe(p[0], bout) in C}
        def vrai(p): A = C.get(coupe(p[0], bout)); return A.get(p[2]) != (p[3], None) if A is not None else p[1] not in ids and (p[1].removesuffix(":LOC"), p[2], p[3] // 60) in prevus
        n = sum(map(vrai, P))
        if n > mieux[0]: mieux = n, bout
        if mieux[0] >= 3: break
    return mieux


def lire_siri(b):
    courses, prevus = set(), set(); nu = lambda x: x.tag.rpartition("}")[2]
    for j in ET.fromstring(b).iter():
        if nu(j) != "EstimatedVehicleJourney": continue
        ligne = next((x.text or "" for x in j if nu(x) == "LineRef"), "").removesuffix(":LOC"); courses |= {coeur(x.text) for x in j if nu(x) == "DatedVehicleJourneyRef" and x.text}
        for c in j.iter():
            if nu(c) not in ("EstimatedCall", "RecordedCall"): continue
            d = {nu(x): x.text for x in c}; t = d.get("AimedDepartureTime") or d.get("AimedArrivalTime")
            if t and d.get("StopPointRef"): prevus.add((ligne, d["StopPointRef"], int(datetime.datetime.fromisoformat(t).timestamp()) // 60))
    return courses, prevus


SIRI = """<S:Envelope xmlns:S="http://schemas.xmlsoap.org/soap/envelope/"><S:Body><sw:GetEstimatedTimetable xmlns:sw="http://wsdl.siri.org.uk" xmlns:siri="http://www.siri.org.uk/siri"><ServiceRequestInfo><siri:RequestTimestamp>{0}</siri:RequestTimestamp><siri:RequestorRef>open-data</siri:RequestorRef><siri:MessageIdentifier>IDFMium::1</siri:MessageIdentifier></ServiceRequestInfo><Request version="2.0:FR-IDF-2.4"><siri:RequestTimestamp>{0}</siri:RequestTimestamp><siri:MessageIdentifier>IDFMium::1</siri:MessageIdentifier></Request><RequestExtension/></sw:GetEstimatedTimetable></S:Body></S:Envelope>"""
# Ceux-là répondent arrêt par arrêt. M réso demande un en-tête Origin, que l'application envoie ; à Marseille, API Mobilité
# RTM (réutilisation déclarée sur data.gouv.fr, tenue par un bénévole) relit le SIRI de la Métropole.
ARRET_PAR_ARRET = {"horaires-theoriques-du-reseau-tag": ("", "OTP", "https://data.mobilites-m.fr/api/routers/default/index/stops/SEM:{}/stoptimes"),
                   "reseaux-de-transports-en-commun-de-la-metropole-daix-marseille-provence-et-des-bouches-du-rhone": ("RTM-", "RTM", "https://api-mobilite.rbgl.fr/api/v1/RTM/getStopMonitoring?stop_id={}"),
                   # Le métro de Rennes : les données ouvertes de STAR (ODbL) donnent l'heure réelle des deux prochaines rames de chaque quai.
                   "reseau-urbain-STAR": ("", "STAR", "https://data.explore.star.fr/api/explore/v2.1/catalog/datasets/tco-metro-circulation-passages-tr/records?limit=100&select=nomcourtligne%2Cdestination%2Cidarret%2Cdepart&order_by=depart&where=precision%3D%22Temps%20r%C3%A9el%22%20and%20idarret%20in%20({})")}
DIRECT = os.path.join(ASSETS, "donnees", "direct.tsv")


def essayer(genre, url, P, entiers=False):
    """Combien de ces passages ce service sait-il reconnaître, et par quel bout de leur numéro ? Par numéro de course, sinon par ligne, arrêt et minute prévue."""
    if genre in ("OTP", "RTM"):
        n = 0
        for a in [a for a, _ in collections.Counter(p[2] for p in P).most_common(6)]:
            r = json.loads(urllib.request.urlopen(urllib.request.Request(url.replace("{}", a), headers={"User-Agent": AGENT["User-Agent"], "Origin": "https://github.com/joynix28/idfmium"}), timeout=30).read() or b"[]"); time.sleep(1)
            if genre == "OTP": c = {coeur(t["tripId"].partition(":")[2]) for m in r if isinstance(m, dict) for t in m.get("times", []) if t.get("realtime")}; n += sum(coeur(p[0]) in c for p in P if p[2] == a)
            else: c = {(d["route_id"], int(datetime.datetime.fromisoformat(d["AimedDepartureTime"]).timestamp()) // 60) for d in r.get("departures", []) if d.get("ExpectedDepartureTime") and d.get("AimedDepartureTime")}; n += sum((p[1], p[3] // 60) in c for p in P if p[2] == a)
        return n, ""
    if genre == "STIB":
        r = json.loads(lire(url.replace("{}", ",".join(f"%22{a}%22" for a in sorted({p[2] for p in P})[:40]))))["results"]; c = {(x["pointid"], x["lineid"]) for x in r}; return sum((p[2], p[6]) in c for p in P), ""
    if genre == "STAR":
        c = {(x["idarret"], x["nomcourtligne"]) for x in json.loads(lire(url.replace("{}", ",".join(f"%22{a}%22" for a in sorted({p[2].split("-")[-1] for p in P if len(p[7]) == 1})[:40]))))["results"] if x["depart"]}; return sum((p[2].split("-")[-1], p[7]) in c for p in P), ""
    if genre == "VP":
        ids = set()
        for f, x in proto(lire(url)):
            if f == 2: ids |= {coeur(w.decode()) for g, y in proto(x) if g == 4 for h, z in proto(y) if h == 1 for k, w in proto(z) if k == 1}
        return sum(coeur(p[0]) in ids for p in P), ""
    corps = SIRI.format(datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")).encode() if genre == "ET" else None
    with urllib.request.urlopen(urllib.request.Request(url, data=corps, headers={**AGENT, **({"Content-Type": "text/xml; charset=utf-8"} if corps else {})}), timeout=60) as r: b = r.read(); b = gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b
    if genre != "ET": return reconnaitre(*lire_gtfs_rt(b), P, entiers)
    courses, prevus = lire_siri(b); ids = {p[1] for p in P if coeur(p[0]) in courses}
    return sum(coeur(p[0]) in courses or p[1] not in ids and (p[1].removesuffix(":LOC"), p[2], p[3] // 60) in prevus for p in P), ""


def nu(s):
    """Un numéro d'arrêt sans son habillage : « NAVINEO:StopPoint:BP:0355:LOC » et « 0355 » sont le même. Comme dans net/Direct.kt."""
    if ":" not in s: return s
    l = [x for x in s.split(":") if x and x != "LOC"]; return next((x for x in reversed(l) if any(c.isdigit() for c in x)), l[-1] if l else s)


def meme_ligne(a, b):
    x, y = (nu(v).split("_")[0].lower() for v in (a, b))
    if not x or not y: return False
    c, d = x.split("-")[0], y.split("-")[0]; fin = lambda u, v: len(u) > 1 and len(v) > len(u) and v.endswith(u) and not v[-len(u) - 1].isdigit()
    return c == d or c.lstrip("0") == d.lstrip("0") or fin(c, d) or fin(d, c)


def avant_dernier(P):
    """L'arrêt qui précède le terminus, pour chaque ligne et chaque terminus : certains réseaux n'annoncent que des départs."""
    R = {}
    for p in P:
        if len(p) < 11 or not p[8] or (p[1], p[8]) in R or len(R) >= 16: continue
        try: L = json.loads(lire("https://api.transitous.org/api/v6/trip?" + urllib.parse.urlencode({"tripId": p[10], "joinInterlinedLegs": "false"}), 2))["legs"]
        except Exception: R[p[1], p[8]] = None; continue
        c = next((x for x in L if x.get("tripId") == p[10]), L[0]); M = c.get("intermediateStops") or []; R[p[1], p[8]] = nu(M[-1]["stopId"].partition("_")[2]) if M else None
    return R


def vehicules(url, siri):
    """Ce qu'un réseau annonce, véhicule par véhicule : sa ligne, sa course, ses arrêts et leurs heures."""
    corps = SIRI.format(datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")).encode() if siri else None
    with urllib.request.urlopen(urllib.request.Request(url, data=corps, headers={**AGENT, **({"Content-Type": "text/xml; charset=utf-8"} if corps else {})}), timeout=60) as r: b = r.read(); b = gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b
    if siri:
        nom = lambda x: x.tag.rpartition("}")[2]
        for j in ET.fromstring(b).iter():
            if nom(j) != "EstimatedVehicleJourney": continue
            d = {nom(x): (x.text or "").strip() for x in j}; A = []
            for c in j.iter():
                if nom(c) not in ("EstimatedCall", "RecordedCall"): continue
                e = {nom(x): x.text for x in c}; t = e.get("ExpectedDepartureTime") or e.get("ExpectedArrivalTime"); A.append((nu(e.get("StopPointRef") or ""), datetime.datetime.fromisoformat(t).timestamp() if t else 0))
            if A: yield d.get("LineRef", ""), d.get("DatedVehicleJourneyRef", ""), A
        return
    for f, x in proto(b):
        for g, y in proto(x) if f == 2 else ():
            if g != 3: continue
            ligne, course, A = "", "", []
            for h, z in proto(y):
                if h == 1:
                    for k, w in proto(z):
                        if k == 1: course = w.decode()
                        if k == 5: ligne = w.decode()
                if h == 2:
                    q = dict(proto(z)); e = dict(proto(q[3] if 3 in q else q.get(2, b"")))
                    if 4 in q: A.append((nu(q[4].decode()), signe(e[2]) if 2 in e else 0))
            if A: yield ligne, course, A


def essayer_paires(url, P, siri=False):
    """Quand les numéros de course ne disent rien, un véhicule se reconnaît à son arrêt et à son terminus, sinon à sa ligne si elle
    ne va que dans un sens. Rend les passages reconnus, ceux qui auraient pu l'être, et la part des véhicules dont le numéro est connu."""
    ids = {coeur(p[0]) for p in P}; ici = collections.defaultdict(list); t0 = time.time(); V = []
    for p in P: ici[nu(p[2])].append(p)
    for ligne, course, A in vehicules(url, siri):
        la = [(s, t) for s, t in A[:-1] if s in ici and t0 - 60 < t < t0 + 2400]
        if la: V.append((ligne, coeur(course) in ids, A[-1][0], la))
    def compte(avant):
        ok = tout = 0
        for ligne, _, fin, la in V:
            for s, t in la:
                M = [p for p in ici[s] if nu(p[8]) == fin or avant.get((p[1], p[8])) == fin]
                if not M: M = [p for p in ici[s] if meme_ligne(p[1], ligne) or meme_ligne(p[7], ligne)]; M = M if len({p[9] for p in M}) == 1 else []
                # Celui dont l'heure est celle de la fiche n'est pas encore parti : il ne prouve rien.
                if any(t == p[3] for p in M): continue
                tout += 1; ok += any(-240 <= t - p[3] <= 1500 for p in M)
        return ok, tout
    ok, tout = compte({})
    if tout and ok < 0.3 * tout: ok, tout = compte(avant_dernier(P))
    return ok, tout, sum(v[1] for v in V) / max(1, len(V))


REGIONS = re.compile(r"agreges|agregat|multimodale|reseaux-de-transport-des-membres|lignes-de-transports-en-commun-en-")


def doubles(vus):
    """Une région publie tous ses réseaux dans un seul fichier. Quand l'un d'eux publie aussi le sien, ses bus passeraient deux
    fois, et le fichier de la région est souvent le plus vieux : à Bordeaux, il annonçait des trams qui ne roulent pas."""
    ailleurs, L, vues = collections.defaultdict(list), [], {}; DOUBLES = os.path.join(ASSETS, "donnees", "doubles.tsv")
    for f, v in vus.items():
        if not REGIONS.search(f):
            for p in v["passages"]: ailleurs[p[7]].append((p[4], p[5]))
    for f, v in vus.items():
        if not REGIONS.search(f): continue
        G = collections.defaultdict(lambda: collections.defaultdict(list))
        for p in v["passages"]:
            t = p[1] if ":" in p[1] else p[0]
            if ":" in t and p[7]: G[t.split(":")[0] + ":"][p[7]].append((p[4], p[5]))
        for tete, lignes in G.items():
            pres = lambda a, b: abs(a[0] - b[0]) < 0.0022 and abs(a[1] - b[1]) < 0.003
            aussi = sum(any(pres(a, b) for a in set(P) for b in ailleurs[n]) for n, P in lignes.items()); vues[f, tete] = len(lignes)
            if aussi >= 2 and aussi >= 0.5 * len(lignes) or aussi == len(lignes) == 1: L.append([f, tete, aussi, len(lignes)]); print(f"  en double : {tete:26} {aussi} lignes sur {len(lignes)}", flush=True)
    # Une copie déjà reconnue le reste tant que ce qui passe à cette heure-ci ne dit pas le contraire.
    if os.path.exists(DOUBLES): L += [c for c in (l.rstrip("\n").split("\t") for l in open(DOUBLES, encoding="utf-8") if not l.startswith("#")) if len(c) == 4 and (c[0], c[1]) not in {(l[0], l[1]) for l in L} and vues.get((c[0], c[1]), 0) < 2]
    ecrire(DOUBLES, "Réseaux publiés deux fois, par eux et par leur région : flux de la région, début des numéros à ignorer, lignes en double, lignes vues.", sorted(L, key=lambda l: l[:2]), False)
    return {(l[0], l[1]) for l in L}


def direct(vus, D, jeux):
    """Le temps réel que Transitous ne relaie pas, lu chez le réseau lui-même. N'est gardé que ce qui retrouve de vraies courses."""
    avant = {}; jour = datetime.date.today()
    if os.path.exists(DIRECT):
        for l in open(DIRECT, encoding="utf-8"):
            c = l.rstrip("\n").split("\t")
            if len(c) >= 7 and not l.startswith("#"): avant[c[0], c[1]] = c
    pistes = []
    for f, v in sorted(vus.items(), key=lambda x: -len(x[1]["passages"])):
        # Ce qui manque : les passages de la demi-heure que Transitous ne donne pas en direct.
        P = [p for p in v["passages"] if not p[6] and p[3] < time.time() + 2400]
        if len(P) < 8: continue
        if f in ARRET_PAR_ARRET: tete, g, u = ARRET_PAR_ARRET[f]; pistes.append((f, tete, g, u, [p for p in P if p[0].startswith(tete)]))
        for r in (jeux.get(f) or {}).get("resources", []):
            u = r.get("original_url") or r["url"]; u = r["url"] if not u.startswith("https://") else u
            if r.get("format") == "gtfs-rt" and u.startswith("https://") and (not r.get("features") or "trip_updates" in r["features"]): pistes.append((f, "", "RT", u, P))
    # Un même service SIRI répond réseau par réseau ; le début des numéros de course dit lequel.
    for u in sorted({r["original_url"] for d in D for r in d["resources"] if r.get("format") == "SIRI" and "datasetId=" in (r.get("original_url") or "")}):
        tete = u.rpartition("datasetId=")[2] + ":"
        for f, v in vus.items():
            P = [p for p in v["passages"] if p[0].startswith(tete)]
            if len(P) >= 8: pistes.append((f, tete, "ET", u, P))
    L, faits, gagne, derniere, hote = [], set(), collections.Counter(), collections.defaultdict(float), lambda u: u.split("/")[2]
    for f, tete, genre, u, P in pistes:
        if (f, tete) in faits: continue
        # Certains services n'acceptent qu'une demande toutes les trente secondes.
        if genre == "ET": time.sleep(max(0, derniere[hote(u)] + 32 - time.time())); derniere[hote(u)] = time.time()
        try: n, bout = essayer(genre, u, P, vus[f]["direct"] > 0)
        except Exception as e: print("  temps réel illisible :", f[:50], str(e)[:70]); continue
        print(f"  {f[:58]:58} {tete[:22]:22} {genre} {n:5} passages reconnus sur {len(P)}" + (f", par le {bout} de leur numéro" if bout else ""), flush=True)
        # Le réseau suit ses bus, mais sous d'autres numéros que ceux de sa fiche : on les reconnaît à leur chemin.
        V = vus[f]["passages"]
        if genre in ("RT", "ET") and n < max(3, 0.03 * len(P)) and (genre == "ET" or vus[f]["direct"] < 0.02 * len(V)):
            if genre == "ET": time.sleep(32); derniere[hote(u)] = time.time(); V = P
            try: ok, tout, connus = essayer_paires(u, V, genre == "ET")
            except Exception as e: print("  temps réel illisible :", f[:50], str(e)[:70]); continue
            if tout: print(f"  {f[:58]:58} {tete[:22]:22} PAIR {ok:4} passages reconnus sur {tout} annoncés ici, {100 * connus:.0f} % de numéros connus", flush=True)
            if ok >= 5 and ok >= 0.6 * tout and connus < 0.2: faits.add((f, tete)); gagne[f] += ok; la, lo = (sum(p[i] for p in P) / len(P) for i in (4, 5)); L.append([f, tete, "ETP" if genre == "ET" else "PAIR", u, f"{la:.3f}", f"{lo:.3f}", jour.isoformat()]); continue
        # Un réseau déjà relayé n'est relu que si cela change vraiment quelque chose.
        if n >= max(3, (0.01 if vus[f]["direct"] < 0.04 * len(vus[f]["passages"]) else 0.3) * len(P)): faits.add((f, tete)); gagne[f] += n; la, lo = (sum(p[i] for p in P) / len(P) for i in (4, 5)); L.append([f, tete, genre, u, f"{la:.3f}", f"{lo:.3f}", jour.isoformat()] + [bout][:len(bout)])
    ailleurs(L, avant, jour); faits |= {(l[0], l[1]) for l in L}
    # Un réseau muet ce matin, mais reconnu il y a peu, garde sa place : une panne passe.
    for k, c in avant.items():
        if k not in faits and (jour - datetime.date.fromisoformat(c[6])).days < 45: L.append(c)
    ecrire(DIRECT, "Temps réel lu chez le réseau : flux de Transitous, début des numéros de course, genre, adresse, latitude, longitude, vérifié le, bout du numéro qui se compare.", sorted(L), False)
    return {l[0]: gagne[l[0]] for l in L}


# Hors de France. Au Portugal, l'autorité des transports de Lisbonne rassemble le temps réel de bien des réseaux (GO Hub,
# CC BY 4.0). GTFS.be donne celui des trains belges et des bus et
# trams flamands, sans compte ni limite, à qui renseigne des voyageurs ; l'un et l'autre ne parlent que de quelques arrêts (« partiel »). En Belgique, le portail commun donne la place des bus wallons et l'attente à chaque arrêt de Bruxelles
# (CC BY 4.0, cent demandes par jour sans compte). Au Pays basque, Open Data Euskadi publie celui de Moveuskadi (CC BY 4.0).
# À Cordoue et à Venise, c'est le réseau lui-même.
GO = "https://go.tmlmobilidade.pt/hub/api/v1/{}/eta/gtfs.pb"; GO_PLACE = GO.replace("eta", "vehicles/positions")
TEC = "https://api-management-opendata-production.azure-api.net/api/gtfs/feed/tec/rt/vehicle-position?format=protobuf"
STIB = "https://api-management-discovery-production.azure-api.net/api/datasets/stibmivb/rt/WaitingTimes?where=pointid%20in%20({})"
BASQUE = "https://opendata.euskadi.eus/transport/moveuskadi/{0}/gtfsrt_{0}_trip_updates.pb"
DEHORS = [("pt-Comboios-de-Portugal(CP)", "EST", GO.format("0XJC9"), "GO Hub", [(38.744, -9.158)]), ("pt-Cascais-Próxima", "EST", GO.format("0XJC9"), "GO Hub", [(38.700, -9.418)]), ("pt-Madeira-SIGA", "EST", GO.format("CBBG5"), "GO Hub", [(32.648, -16.908)]), ("pt-Flaviamobil", "EST", GO.format("QCY2N"), "GO Hub", [(41.740, -7.470)]),
          ("pt-Fergatus", "VP", GO_PLACE.format("0XJC9"), "GO Hub", [(38.7445, -9.1485), (38.666, -9.181), (38.530, -8.885)]),
          ("be-sncb", "RT", "https://data.gtfs.be/rt/nmbssncb/tripupdates.pb", "GTFS.be", [(50.8355, 4.3363), (51.0357, 3.7106), (51.2172, 4.4211), (50.6245, 5.5665), (50.8815, 4.7150), (51.1970, 3.2170), (50.4045, 4.4385), (50.4690, 4.8620), (50.4535, 3.9420), (51.2280, 2.9250), (50.8240, 3.2640), (49.6800, 5.8090)]),
          ("be-delijn", "RT", "https://data.gtfs.be/rt/delijn/tripupdates.pb", "GTFS.be", [(51.0543, 3.7174), (51.2194, 4.4025), (51.2093, 3.2247), (50.8798, 4.7005), (51.2300, 2.9200), (50.8280, 3.2649), (51.0259, 4.4776), (50.9307, 5.3325), (50.8467, 4.3525)]),
          ("be-stib", "RT", "https://data.gtfs.be/rt/stib/tripupdates.pb", "GTFS.be", [(50.847, 4.353), (50.8355, 4.3363)]), ("be-tec", "VP", TEC, "Belgian Mobility", [(50.411, 4.444), (50.633, 5.567), (50.464, 4.865), (50.454, 3.952), (50.606, 3.388), (50.745, 3.219), (50.479, 4.187), (50.589, 5.863), (50.669, 4.613), (50.261, 4.912), (50.000, 5.715), (49.683, 5.817)]),
          ("es-Transportes-Urbanos-de-Vitoria-(TUVISA)", "RT", BASQUE.format("tuvisa"), "Open Data Euskadi", [(42.847, -2.673)]), ("es-Euskotren", "RT", BASQUE.format("euskotren"), "Open Data Euskadi", [(42.847, -2.673), (43.263, -2.935)]), ("es-Metro-Bilbao", "PAIR", BASQUE.format("metro_bilbao"), "Open Data Euskadi", [(43.263, -2.935)]),
          ("es-Autobús-urbano-de-Córdoba", "RT", "https://api.aucorsa.es/GTFSRTapi/api/tripupdate", "AUCORSA", [(37.888, -4.779)]),
          ("it-Veneto-Venezia-Bus", "PAIR", "https://tpl.actv.it/aut/GTFSRT/tripUpdates", "ACTV", [(45.482, 12.231), (45.438, 12.319)])]

# Leurs courses ne parlent que de quelques arrêts : ceux où le retard change, ou ceux que le bus vient de passer.
PARTIELS = {"be-sncb", "be-delijn"}


def ailleurs(L, avant, jour):
    """Le temps réel des réseaux d'autres pays, lu chez eux. Essayé comme ceux de France : il doit retrouver de vraies courses."""
    for f, genre, u, _, points in DEHORS:
        bout = ""; n = 0; P = []; deja = 0
        # Un train toutes les vingt minutes : une seule gare ne suffit pas toujours à le voir passer.
        for la, lo in points[:3]:
            if n >= 3: break
            try:
                S = json.loads(lire("https://api.transitous.org/api/v6/stoptimes?" + urllib.parse.urlencode({"center": f"{la},{lo}", "radius": 1500, "exactRadius": "true", "n": 250, "window": 2400, "withAlerts": "false"}), attente=60))["stopTimes"]
                for s in S:
                    x = s["place"]; prevu = x.get("scheduledDeparture") or x.get("scheduledArrival")
                    if not s.get("routeId", "").startswith(f + "_") or s.get("realTime") and genre != "PAIR" or not prevu: continue
                    P.append((s["tripId"][16 + len(f):], s["routeId"][len(f) + 1:], x.get("stopId", "")[len(f) + 1:], int(datetime.datetime.fromisoformat(prevu.replace("Z", "+00:00")).timestamp()), la, lo, s.get("routeShortName") or "", (s.get("routeShortName") or "").lower(), ((s.get("tripTo") or {}).get("stopId") or "")[len(f) + 1:], s.get("directionId"), s["tripId"]))
                deja += sum(bool(s.get("realTime")) for s in S if s.get("routeId", "").startswith(f + "_"))
                # Déjà suivi par Transitous ? Les véhicules y sont pris : chercher les autres à leur terminus n'inventerait que des erreurs.
                if genre == "PAIR": n, tout, connus = essayer_paires(u, P); n = n if n >= 0.6 * tout and connus < 0.2 and deja < 0.05 * len(P) else 0
                else: n, bout = essayer(genre, u, P)
            except Exception as e: print("  temps réel illisible :", f, str(e)[:90])
        print(f"  {f:44} {genre:4} {n:5} passages reconnus sur {len(P)}", flush=True)
        for a, o in points:
            if n >= 3: L.append([f, "", genre, u, f"{a:.3f}", f"{o:.3f}", jour.isoformat()] + (["partiel"] if f in PARTIELS else [bout][:len(bout)]))
            elif (f, "") in avant and (jour - datetime.date.fromisoformat(avant[f, ""][6])).days < 45: L.append([f, "", genre, u, f"{a:.3f}", f"{o:.3f}", avant[f, ""][6]] + avant[f, ""][7:8])


# Ceux-là publient leur temps réel, mais ne l'ouvrent qu'à qui le demande.
SUR_DEMANDE = {"Idelis", "Ginko", "évolitY", "TUB"}
# Publiés ici sous une forme que personne ne lit, mais servis par un autre jeu.
AUTREMENT = {"Navettes Aéroport Paris Beauvais": "Horaires, avec ceux d'Île-de-France Mobilités"}
# Un seul jeu pour toute une métropole, dont une partie seulement est suivie.
EN_PARTIE = {"Métropole Aix-Marseille-Provence": "En direct à Marseille (RTM) ; horaires à Aix, Aubagne, Martigues et Istres"}


# Où regarder au Portugal : au moins un point par réseau.
PORTUGAL = [("Lisbonne", 38.7139, -9.1394), ("Lisbonne", 38.744, -9.158), ("Cascais", 38.700, -9.418), ("Sintra", 38.799, -9.386), ("Setúbal", 38.530, -8.885), ("Almada", 38.688, -9.147), ("Barreiro", 38.652, -9.079), ("Porto", 41.150, -8.608), ("Matosinhos", 41.183, -8.689), ("Gaia", 41.124, -8.612), ("Braga", 41.548, -8.434), ("Guimarães", 41.440, -8.295), ("Coimbra", 40.209, -8.429), ("Aveiro", 40.643, -8.641), ("Leiria", 39.744, -8.807), ("Tomar", 39.603, -8.413), ("Évora", 38.571, -7.909), ("Faro", 37.019, -7.940), ("Portimão", 37.138, -8.537), ("Lagos", 37.102, -8.673), ("Albufeira", 37.089, -8.250), ("Tavira", 37.127, -7.649), ("Olhão", 37.028, -7.841), ("Chaves", 41.740, -7.470), ("Funchal", 32.648, -16.908), ("Machico", 32.718, -16.766)]


VOISINS = [("Portugal", "PT", PORTUGAL),
    ("Belgique", "BE", [("Bruxelles", 50.8467, 4.3525), ("Bruxelles", 50.8355, 4.3363), ("Liège", 50.6326, 5.5797), ("Charleroi", 50.4055, 4.4380), ("Namur", 50.4690, 4.8620), ("Mons", 50.4535, 3.9420), ("Tournai", 50.6130, 3.3965), ("Mouscron", 50.7415, 3.2280), ("Arlon", 49.6800, 5.8090), ("Courtrai", 50.8280, 3.2649), ("Gand", 51.0543, 3.7174), ("Bruges", 51.2093, 3.2247), ("Anvers", 51.2194, 4.4025), ("Louvain", 50.8798, 4.7005), ("Ostende", 51.2300, 2.9200)]),
    ("Luxembourg", "LU", [("Luxembourg", 49.6000, 6.1340), ("Esch-sur-Alzette", 49.4950, 5.9800), ("Ettelbruck", 49.8470, 6.1040)]),
    ("Suisse", "CH", [("Genève", 46.2044, 6.1432), ("Lausanne", 46.5197, 6.6323), ("Bâle", 47.5476, 7.5897), ("Berne", 46.9480, 7.4474), ("Zurich", 47.3769, 8.5417), ("Neuchâtel", 46.9960, 6.9360), ("Delémont", 47.3620, 7.3490), ("Lugano", 46.0050, 8.9470)]),
    ("Allemagne", "DE", [("Sarrebruck", 49.2402, 6.9969), ("Kehl", 48.5760, 7.8080), ("Fribourg-en-Brisgau", 47.9959, 7.8522), ("Karlsruhe", 49.0094, 8.4044), ("Trèves", 49.7567, 6.6414), ("Aix-la-Chapelle", 50.7753, 6.0839), ("Cologne", 50.9430, 6.9583), ("Francfort", 50.1072, 8.6638), ("Berlin", 52.5250, 13.3694), ("Munich", 48.1402, 11.5600), ("Stuttgart", 48.7838, 9.1829), ("Lörrach", 47.6140, 7.6640)]),
    ("Espagne", "ES", [("Barcelone", 41.3870, 2.1701), ("Barcelone", 41.3790, 2.1400), ("Madrid", 40.4065, -3.6895), ("Valence", 39.4699, -0.3763), ("Séville", 37.3891, -5.9845), ("Bilbao", 43.2630, -2.9350), ("Vitoria", 42.8467, -2.6727), ("Cordoue", 37.8882, -4.7794), ("Saint-Sébastien", 43.3209, -1.9841), ("Irun", 43.3390, -1.7890), ("Saragosse", 41.6488, -0.8891), ("Malaga", 36.7213, -4.4214), ("Gérone", 41.9794, 2.8214), ("Figueres", 42.2660, 2.9610), ("Pampelune", 42.8125, -1.6458), ("Palma", 39.5696, 2.6502)]),
    ("Italie", "IT", [("Turin", 45.0628, 7.6785), ("Milan", 45.4642, 9.1900), ("Gênes", 44.4168, 8.9210), ("Vintimille", 43.7920, 7.6080), ("Aoste", 45.7370, 7.3200), ("Rome", 41.9010, 12.5010), ("Florence", 43.7760, 11.2480), ("Bologne", 44.5060, 11.3420), ("Venise", 45.4820, 12.2310), ("Venise", 45.4382, 12.3185), ("Naples", 40.8530, 14.2720), ("Vérone", 45.4290, 10.9820), ("Cuneo", 44.3890, 7.5480)])]
# Ce qui se voit de chaque réseau dont le temps réel se lit chez lui.
CHEZ = {"STIB": "En direct, l'attente à chaque arrêt", "VP": "En direct pour les bus suivis, d'après leur position"}
CHEZ_EUX = {"es-Euskotren": "En direct pour les trams de Bilbao et Vitoria ; horaires pour les trains", "pt-Fergatus": "En direct pour les trains suivis, d'après leur position", "be-sncb": "En direct pour les trains suivis"}


# Où roulent les réseaux que le téléphone lit lui-même.
CARNETS_AILLEURS = {"STCP": "Porto", "SMTUC": "Coimbra", "SIT Região de Coimbra": "Coimbra et ses environs", "Busway CIRA": "Aveiro et ses environs", "Linhas do Tâmega e Sousa": "Penafiel, Amarante, Paredes",
    "Ave Mobilidade": "Guimarães, Fafe, Vizela, Cabeceiras de Basto", "Guimabus": "Guimarães, Vizela", "TUBA Barcelos": "Barcelos", "MobiAve": "Famalicão, Santo Tirso, Trofa", "Mobicab": "Castelo Branco", "Mov Cávado": "Braga, Barcelos, Esposende, Amares, Vila Verde",
    "Mobilis": "Leiria", "Rodoviária do Lis": "Leiria, Pombal, Batalha, Porto de Mós, Marinha Grande", "POMBUS": "Pombal", "CIM Terras de Trás-os-Montes": "Bragance, Mirandela, Macedo, Miranda do Douro", "EMT Madrid": "Madrid", "Metro Ligero": "Madrid, Pozuelo, Boadilla, Parla"}


def voisin(points, code):
    """Les réseaux d'un pays voisin, vus passer autour de ces points : combien sont en direct, et chez qui. Les plus gros d'abord."""
    def une(p):
        try: return json.loads(lire("https://api.transitous.org/api/v6/stoptimes?" + urllib.parse.urlencode(dict(center=f"{p[1]},{p[2]}", radius=1500, exactRadius="true", n=250, window=2400, withAlerts="false")), 2)).get("stopTimes", [])
        except Exception as e: print("  sans réponse :", p[0], str(e)[:60], flush=True); return []
    G = collections.defaultdict(lambda: [0, 0, [], ""]); hub = {f: (g, q) for f, g, _, q, _ in DEHORS}; tete = code.lower() + "-"
    with concurrent.futures.ThreadPoolExecutor(3) as ex:
        for p, S in zip(points, ex.map(une, points)):
            for s in S:
                f = (s.get("routeId") or "").split("_")[0]
                if not f.startswith(tete): continue
                g = G[s.get("agencyName") or f]; g[0] += 1; g[1] += bool(s.get("realTime")); g[3] = f
                if p[0] not in g[2]: g[2].append(p[0])
    T = []
    for nom, (n, v, ou, f) in G.items():
        if n < 8 and len(G) > 12: continue
        part = round(100 * v / n); e, q = (CHEZ_EUX.get(f) or CHEZ.get(hub[f][0], "En direct pour les véhicules suivis"), hub[f][1]) if f in hub and part < 30 else (f"En direct, {max(1, part)} % des passages", "Transitous") if v else ("Horaires. Pas de temps réel pour l'instant", "")
        T.append((-n, nom, ", ".join(ou[:5]), e, q))
    T = sorted(T)[:26]; index = os.path.join(ASSETS, "donnees", "carnets.tsv"); C = {c[1]: len(c) > 13 for c in (l.rstrip("\n").split("\t") for l in open(index, encoding="utf-8")) if c[2:3] == [code]} if os.path.exists(index) else {}
    for n in C: T.append((0, n, CARNETS_AILLEURS.get(n, ""), "En direct, d'après la position de chaque bus" if C[n] else "Horaires, lus par le téléphone lui-même", {"STCP": "Ville de Porto"}.get(n, "SMTUC") if C[n] else ""))
    return [f"| {n} | {o} | {e} | {q} |" for _, n, o, e, q in sorted(T)]


def pays():
    T = []
    for nom, code, points in VOISINS: T += [f"## {nom}", "", "| Réseau | Où | Ce que montre l'application | Lu chez |", "|---|---|---|---|"] + voisin(points, code) + [""]
    return T


def rapport(D, flux, vus, chez):
    """docs/temps-reel.md : réseau par réseau, ce qui est en direct, ce qui ne l'est pas, et pourquoi."""
    N = [l.rstrip("\n").split("\t") for l in open(os.path.join(ASSETS, "donnees", "reseaux.tsv"), encoding="utf-8") if not l.startswith("#")]
    R = {l.split("\t")[0]: l.rstrip("\n").split("\t")[1] for l in open(os.path.join(ASSETS, "monde", "regions.tsv"), encoding="utf-8") if not l.startswith("#")}
    publie = {d["slug"] for d in D if any(x.get("format") in ("SIRI", "SIRI Lite") or x.get("format") == "gtfs-rt" and (not x.get("features") or "trip_updates" in x["features"]) for x in d["resources"])}
    index = os.path.join(ASSETS, "donnees", "carnets.tsv"); carnets = {l.split("\t")[1] for l in open(index, encoding="utf-8") if not l.startswith("#")} if os.path.exists(index) else set()
    bientot = time.time() + 2400; out = collections.defaultdict(list); total = collections.Counter()
    for n in N:
        F = [f for f in n[13].split(",") if f] if len(n) > 13 else []; P = [p for f in F for p in vus.get(f, {}).get("passages", []) if p[3] < bientot]; vif = sum(p[6] for p in P); plus = sum(chez.get(f, 0) for f in F)
        # Un service qui répond arrêt par arrêt n'est essayé qu'à quelques arrêts : cela ne fait pas une part.
        part = min(100, round(100 * (vif + plus) / len(P))) if P and not any(f in ARRET_PAR_ARRET for f in F) else None
        if n[10] == "2" and n[0] in EN_PARTIE: e = EN_PARTIE[n[0]]
        elif n[10] == "2" and part is None: e = "En direct"
        elif n[10] == "2": e = f"En direct, {max(part, 1)} % des passages"
        elif n[0] in AUTREMENT: e = AUTREMENT[n[0]]
        elif n[11] != "1": e = "Horaires, lus par le téléphone lui-même" if n[0] in carnets else "Pas encore dans l'application"
        elif n[0] in SUR_DEMANDE: e = "Horaires. Temps réel ouvert sur demande au réseau"
        elif n[12] in publie: e = "Horaires. Temps réel publié, mais muet ou illisible ce jour-là"
        else: e = "Horaires. Le réseau ne publie pas de temps réel"
        total["En direct" if n[10] == "2" else e.split(".")[0]] += 1; out[(n[2].split(",") or [""])[0]].append((n[1] not in "UD", -int(n[8] or 0), n[0], n[3], e, "réseau" if plus else "Transitous" if n[10] == "2" else ""))
    j = datetime.datetime.now(datetime.timezone.utc).strftime("%d/%m/%Y à %H h UTC")
    T = ["# Le temps réel, réseau par réseau", "", f"Écrit par [`monde.py`](../tools/donnees/monde.py), chaque semaine, d'après ce qui passe vraiment autour de 391 villes. Dernier passage : {j}.", "",
         f"**{total['En direct']} réseaux en direct**, {total['Horaires']} avec leurs seuls horaires, {total['Pas encore dans l' + chr(39) + 'application']} pas encore servis. Un passage n'est « en direct » que si le véhicule est suivi : un bus qui part dans une demi-heure ne l'est souvent pas encore, un métro automatique presque jamais.", ""]
    for r in sorted(out, key=lambda r: R.get(r, "zz")):
        T += [f"## {R.get(r, 'Toute la France')}", "", "| Réseau | Territoire | Ce que montre l'application | Lu chez |", "|---|---|---|---|"] + [f"| {n} | {t} | {e} | {q} |" for _, _, n, t, e, q in sorted(out[r])] + [""]
    T += pays()
    p = os.path.join(RACINE, "docs", "temps-reel.md"); open(p, "w", encoding="utf-8", newline="\n").write("\n".join(T)); print("  → docs/temps-reel.md :", dict(total), flush=True)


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


def catalogue():
    """Les jeux du point d'accès national, et ce que Transitous en prend : par jeu, ses flux d'horaires, et s'il y rattache du temps réel."""
    D = json.loads(lire("https://transport.data.gouv.fr/api/datasets", attente=240)); F = json.loads(lire("https://raw.githubusercontent.com/public-transport/transitous/main/feeds/fr.json"))["sources"]
    base = lambda s: re.sub(r"--\d+$", "", s["name"]); numeros = {n: d["slug"] for d in D for n in (d.get("datagouv_id"), d.get("id")) if n}
    jeu = lambda s: numeros.get(s.get("x-data-gov-fr-dataset-id")) or (s.get("license") or {}).get("url", "").rpartition("/datasets/")[2] or SANS_LIEN.get(base(s)) or base(s)
    ok = [s for s in F if not s.get("skip")]; flux = collections.defaultdict(set); vif = {jeu(s) for s in ok if s.get("spec") in ("gtfs-rt", "siri")}; liens = json.dumps(ok)
    for s in ok:
        if s.get("spec", "gtfs") in ("gtfs", "netex"): flux[jeu(s)].add(base(s))
    return D, flux, vif, liens


def reseaux(D, flux, vif, liens, vus, chez):
    """@param vus ce qui a été vu en direct. @param chez les flux dont l'application lit le temps réel chez le réseau."""
    porte = set(flux) | AUTRES; vivant = {f for f, v in vus.items() if v["direct"]} | chez
    com = json.loads(lire("https://geo.api.gouv.fr/communes?fields=code,centre,population,codeRegion,codeDepartement,codeEpci&format=json", attente=240)); par = collections.defaultdict(list)
    for x in com:
        c = x["centre"]["coordinates"]; v = (c[1], c[0], (x.get("population") or 0) + 1, x.get("codeRegion") or "")
        for k in ("c" + x["code"], "e" + str(x.get("codeEpci")), "d" + str(x.get("codeDepartement")), "r" + str(x.get("codeRegion")), "p"): par[k].append(v)
    hier = datetime.date.today().isoformat(); L = []
    for d in D:
        if d.get("type") != "public-transit": continue
        g = genre(d["title"], d.get("sub_types") or []); R = [r for r in d["resources"] if r["format"] in ("GTFS", "NeTEx") and r.get("type") != "community"]
        if g is None or not R: continue
        M = [r.get("metadata") or {} for r in R]; fin = max((m["end_date"] for m in M if m.get("end_date")), default=""); ici_vit = lambda a: par.get({"commune": "c", "epci": "e", "departement": "d", "region": "r", "pays": "p"}[a["type"]] + (a["insee"] if a["type"] != "pays" else ""), []); zone = [y for a in d["covered_area"] for y in ici_vit(a)]
        if not zone or fin and fin < hier and d["slug"] not in porte: continue
        w = sum(z[2] for z in zone); la = sum(z[0] * z[2] for z in zone) / w; lo = sum(z[1] * z[2] for z in zone) / w; reg = collections.Counter()
        for z in zone: reg[z[3]] += z[2]
        pays = any(a["type"] == "pays" for a in d["covered_area"]) and not any("Monaco" in a["nom"] for a in d["covered_area"])
        if any("Monaco" in a["nom"] for a in d["covered_area"]): la, lo, reg = 43.738, 7.424, collections.Counter({"93": w})
        st = [m.get("stats") or {} for m in M]; ici = d["slug"] in porte or any(r["url"] in liens or r["original_url"] in liens for r in R)
        rt = any(r["format"] in ("gtfs-rt", "SIRI", "SIRI Lite") for r in d["resources"]); modes = "".join(sorted({{"tramway": "T", "subway": "M", "metro": "M", "rail": "R", "ferry": "F", "gondola": "G", "cable_car": "G", "funicular": "G", "coach": "C"}.get(m, "B") for r in R for m in (r.get("modes") or [])}))
        L.append([nom(d["title"]), g, "" if pays else ",".join(r for r, n in reg.most_common(3) if n > w * 0.12 and r), "France" if pays else ", ".join(re.sub(r"^(CA|CC|CU|Métropole) (de |d'|du |des |de la |de l')?", "", a["nom"]) for a in sorted(d["covered_area"], key=lambda a: -sum(y[2] for y in ici_vit(a)))[:3]), f"{la:.3f}", f"{lo:.3f}", modes, max((s.get("routes_count") or 0 for s in st), default=0), max((s.get("stops_count") or 0 for s in st), default=0), fin, 2 if flux.get(d["slug"], set()) & vivant or rt and d["slug"] in vif and not flux.get(d["slug"], set()) & set(vus) else 1 if rt else 0, 1 if ici else 0, min(flux.get(d["slug"], ()), default=d["slug"]), ",".join(sorted(flux.get(d["slug"], ())))])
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


def a_voir(): return [l.rstrip("\n").split("\t") for l in open(os.path.join(ICI, "villes.tsv"), encoding="utf-8") if not l.startswith("#")]


def villes(titres, vivant):
    V = a_voir(); vif = {("fr", f) for f in vivant} | {(f[:2], f[3:]) for f, *_ in DEHORS}
    for c in sorted({v[0] for v in V} - {"FR"}):
        try: vif |= {(c.lower(), re.sub(r"--\d+$", "", s["name"])) for s in json.loads(lire(f"https://raw.githubusercontent.com/public-transport/transitous/main/feeds/{c.lower()}.json", 2))["sources"] if not s.get("skip") and s.get("spec") in ("gtfs-rt", "siri")}
        except Exception: print("  pas de liste pour", c)
    # Trois demandes à la fois, une fois par semaine : ce service est tenu par des bénévoles.
    with concurrent.futures.ThreadPoolExecutor(3) as ex: L = [l for l in ex.map(lambda v: ville(v, vif, titres), V) if l]
    ecrire(os.path.join(ASSETS, "donnees", "villes.tsv"), "Villes où des véhicules passent, vérifié : pays, région, nom, latitude, longitude, milliers d'habitants, lignes, modes, temps réel publié, réseaux. Transitous.", L)


if __name__ == "__main__":
    QUAND = os.environ.get("QUAND") or prochain()
    if "--fond" in sys.argv: fond(); sys.exit()
    # VU : garder l'observation dans un fichier, pour refaire la suite sans tout redemander.
    vu = os.environ.get("VU"); vus = json.load(open(vu)) if vu and os.path.exists(vu) else observer([v for v in a_voir() if v[0] == "FR"])
    if vu: json.dump(vus, open(vu, "w"))
    print(f"{len(vus)} flux observés, {sum(1 for v in vus.values() if v['direct'])} en direct", flush=True)
    D, flux, vif, liens = catalogue(); jeux = {f: d for d in D for f in flux.get(d["slug"], ())}; copies = doubles(vus)
    # Une copie ignorée par l'application ne compte ni comme un réseau en direct, ni comme un réseau qui ne l'est pas.
    for f, tete in copies: vus[f]["passages"] = [p for p in vus[f]["passages"] if not p[0].startswith(tete) and not p[1].startswith(tete)]
    chez = direct(vus, D, jeux)
    titres = reseaux(D, flux, vif, liens, vus, set(chez)); rapport(D, flux, vus, chez)
    if "--reseaux" not in sys.argv: print("heure demandée :", QUAND, flush=True); villes(titres, {f for f, v in vus.items() if v["direct"]} | set(chez))
