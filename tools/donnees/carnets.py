#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Les réseaux que le calculateur ouvert ne sert pas encore : navettes de station, petites villes, Porto, Coimbra…
Leurs fiches horaires officielles tiennent chacune dans un petit fichier, que le téléphone prend quand on y passe
et lit lui-même (voir net/Local.kt).

    carnets.py              refait donnees/carnets/*.gz et assets/donnees/carnets.tsv
    carnets.py stcp coimbra seulement ceux dont le nom contient l'un de ces mots, sans toucher aux autres
"""
import collections, concurrent.futures, csv, datetime, gzip, io, json, os, re, sys, zipfile, zlib
import commun
from commun import defaut, encoder, lire, propre, simplifier, table

SORTIE = os.path.join(commun.RACINE, "donnees", "carnets"); INDEX = os.path.join(commun.DONNEES, "carnets.tsv")
CLES = "0123456789abcdefghijklmnopqrstuvwxyz"
# Au-delà, un fichier ne serait plus petit : ces réseaux-là ont leur place dans le calculateur.
MAXIMUM = 900_000


def base36(n):
    if n < 0: return "-" + base36(-n)
    s = ""
    while True:
        n, r = divmod(n, 36); s = CLES[r] + s
        if n == 0: return s


def simple(s): return re.sub(r"[^a-z0-9]+", "-", commun.simple(s)).strip("-")


def secondes(t):
    t = (t or "").strip()
    if not t: return None
    h, m, s = (t.split(":") + ["0"])[:3]; return int(h) * 3600 + int(m) * 60 + int(s)


class Gtfs:
    def __init__(self, octets):
        self.z = zipfile.ZipFile(io.BytesIO(octets)); self.noms = {}
        for n in sorted(self.z.namelist(), key=len, reverse=True):
            if "__MACOSX" not in n: self.noms[n.split("/")[-1].lower()] = n
    def rangs(self, nom):
        if nom not in self.noms: return
        b = self.z.read(self.noms[nom]); t = b.decode("utf-8-sig") if self._utf8(b) else b.decode("cp1252", errors="replace")
        for r in csv.DictReader(io.StringIO(t, newline="")): yield {(k or "").strip(): (v or "").strip() if isinstance(v, str) else "" for k, v in r.items()}
    @staticmethod
    def _utf8(b):
        try: b.decode("utf-8-sig"); return True
        except UnicodeDecodeError: return False


def paques(an):
    a, b, c = an % 19, an // 100, an % 100; h = (19 * a + b - b // 4 - (b - (b + 8) // 25 + 1) // 3 + 15) % 30; l = (32 + 2 * (b % 4) + 2 * (c // 4) - h - c % 4) % 7; m = (a + 11 * h + 22 * l) // 451
    return datetime.date(an, (h + l - 7 * m + 114) // 31, (h + l - 7 * m + 114) % 31 + 1)


# Les jours fériés : ceux de date fixe, puis ceux qui suivent Pâques, en jours.
FERIES = {"PT": ("1-1 4-25 5-1 6-10 8-15 10-5 11-1 12-1 12-8 12-25", (-2, 0, 60)), "ES": ("1-1 1-6 5-1 8-15 10-12 11-1 12-6 12-8 12-25", (-2, 0)), "FR": ("1-1 5-1 5-8 7-14 8-15 11-1 11-11 12-25", (1, 39, 50))}


def feries(pays, an):
    fixes, mobiles = FERIES[pays]; return {**{datetime.date(an, *map(int, x.split("-"))): x for x in fixes.split()}, **{paques(an) + datetime.timedelta(days=n): n for n in mobiles}}


def reconduire(J, pays, courte=45, longue=180):
    """Beaucoup de réseaux publient leur année, puis la suivante des mois plus tard : au portail du Minho, celle de 2026
    est arrivée en mai. Leurs bus roulent pourtant dès janvier. Passé le dernier jour, on reprend le même jour de l'année
    d'avant, ou des dernières semaines ; l'application le dit partout où ces heures se lisent. Rend le nouveau dernier jour."""
    roule = collections.defaultdict(set); un = datetime.timedelta(days=1)
    for s, D in J.items():
        for d in D: roule[d].add(s)
    debut, fin = min(roule), max(roule); F = {d: n for an in range(debut.year - 1, fin.year + 2) for d, n in feries(pays, an).items()}
    calme = lambda d: (d.month, d.day) >= (12, 19) or (d.month, d.day) <= (1, 3) or d.month in (7, 8)
    def pareil(d):
        """Le jour connu qui ressemble le plus à celui-ci."""
        if d in F:
            meme = next((x for x, n in F.items() if n == F[d] and x.year == d.year - 1), None)
            if meme and debut <= meme <= fin: return meme
            # Noël et le jour de l'an se ressemblent : là où des bus roulent, ce sont les deux jours où il y en a le moins.
            froids = ("1-1", "12-25"); passes = [x for x, n in F.items() if debut <= x <= fin and (n in froids) == (F[d] in froids)]
            return max(passes) if passes else max((x for x in roule if x.weekday() == 6), default=None)
        an = d - datetime.timedelta(days=364)
        if debut <= an <= fin and an not in F: return an
        l = [x for k in range(60) for x in [fin - un * ((fin.weekday() - d.weekday()) % 7 + 7 * k)] if debut <= x and x not in F]
        return next((x for x in l if calme(x) == calme(d)), l[0] if l else None)
    suite = [fin + un * n for n in range(1, (longue if (fin - debut).days >= 200 else courte) + 1)]
    for d in suite:
        x = pareil(d)
        for s in roule.get(x, ()): J[s].add(d)
    return suite[-1]


def dates_de(g, tout=False):
    """Les jours de chaque service. @param tout ceux d'avant aussi, pour comparer les années."""
    J = collections.defaultdict(set); d8 = lambda s: datetime.date(int(s[:4]), int(s[4:6]), int(s[6:8])); noms = ("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"); hier = (datetime.date.today() - datetime.timedelta(days=2)).replace(day=1); loin = hier + datetime.timedelta(days=430)
    if tout: hier -= datetime.timedelta(days=400)
    for c in g.rangs("calendar.txt"):
        a, b = max(d8(c["start_date"]), hier), min(d8(c["end_date"]), loin); jours = [c.get(n) == "1" for n in noms]
        while a <= b:
            if jours[a.weekday()]: J[c["service_id"]].add(a)
            a += datetime.timedelta(days=1)
    for c in g.rangs("calendar_dates.txt"):
        if len(c.get("date", "")) != 8: continue
        d = d8(c["date"])
        if not hier <= d <= loin: continue
        if c.get("exception_type") == "2": J[c["service_id"]].discard(d)
        else: J[c["service_id"]].add(d)
    return J


def ecrire(chemin, nom, g, numeros=False, garde=None, pays="FR", regulier=False):
    """Un réseau, dans l'ordre où le téléphone le lit. Rend sa fiche pour l'index, ou une raison de ne pas le garder.
    @param regulier il roule toute l'année : sa fiche finie, on la reconduit. Une navette de saison, jamais."""
    # Compté depuis le premier du mois : le fichier ne change que si le réseau change.
    jour = datetime.date.today() - datetime.timedelta(days=1); J = dates_de(g, regulier); officiel = max((max(d) for d in J.values() if d), default=jour)
    if regulier:
        if officiel < jour + datetime.timedelta(days=45): reconduire(J, pays)
        premier = (jour - datetime.timedelta(days=1)).replace(day=1); J = {s: {x for x in d if x >= premier} for s, d in J.items()}
    J = {s: d for s, d in J.items() if d and max(d) >= jour}; T = {t["trip_id"]: t for t in g.rangs("trips.txt") if J.get(t["service_id"]) and (garde is None or garde(t["route_id"]))}
    if not T: return "aucun service à venir"
    R = {r["route_id"]: r for r in g.rangs("routes.txt")}; S = {s["stop_id"]: s for s in g.rangs("stops.txt")}; agence = next(iter(g.rangs("agency.txt")), {})
    H = collections.defaultdict(list)
    for h in g.rangs("stop_times.txt"):
        t = h["trip_id"]
        if t in T and h["stop_id"] in S: H[t].append((int(h["stop_sequence"]), h["stop_id"], secondes(h.get("arrival_time")), secondes(h.get("departure_time")), h.get("pickup_type") or "0", h.get("drop_off_type") or "0"))
    F = collections.defaultdict(list)
    for f in g.rangs("frequencies.txt"):
        if f["trip_id"] in T: F[f["trip_id"]].append((secondes(f["start_time"]), secondes(f["end_time"]), int(f["headway_secs"])))
    # À Madrid, chaque départ est déjà écrit un par un ; la fréquence ne fait que le décrire. La suivre le compterait vingt fois.
    pareils = collections.Counter((T[t]["route_id"], T[t]["service_id"], T[t].get("direction_id"), T[t].get("shape_id"), x) for t, l in F.items() for x in l)
    if pareils and sum(pareils.values()) > 2 * len(pareils): F.clear()
    formes = collections.defaultdict(list); utiles = {t.get("shape_id") for t in T.values()} - {None, ""}
    for p in g.rangs("shapes.txt"):
        if p["shape_id"] in utiles: formes[p["shape_id"]].append((int(float(p["shape_pt_sequence"])), float(p["shape_pt_lat"]), float(p["shape_pt_lon"])))
    motifs, durees, courses, tracés = {}, {}, collections.defaultdict(list), collections.defaultdict(collections.Counter)
    for t, h in H.items():
        h.sort(); n = len(h)
        if n < 2: continue
        temps = [x[3] if x[3] is not None else x[2] for x in h]; arrive = h[-1][2] if h[-1][2] is not None else temps[-1]
        if temps[0] is None or arrive is None: continue
        temps[-1] = arrive; i = 0
        # Entre deux heures publiées, les arrêts sans heure se partagent le temps.
        while i < n - 1:
            j = i + 1
            while temps[j] is None: j += 1
            for k in range(i + 1, j): temps[k] = temps[i] + (temps[j] - temps[i]) * (k - i) // (j - i)
            i = j
        if any(b < a for a, b in zip(temps, temps[1:])): continue
        # Une étoile renvoie à une note que personne ne voit ici ; « Départ - Arrivée » ne dit rien de plus que l'arrivée.
        c = T[t]; de, vers = (propre(S[h[i][1]].get("stop_name")) for i in (0, -1)); tete = propre(c.get("trip_headsign")).rstrip("* ") or vers; tete = vers if simple(tete) == simple(f"{de} - {vers}") else tete; marques = "".join("d" if x[5] == "1" and k else "m" if x[4] == "1" and k < n - 1 else "r" if x[4] in "23" and k < n - 1 else "." for k, x in enumerate(h)); marques = "" if set(marques) == {"."} else marques
        m = (c["route_id"], c.get("direction_id") or "0", tete, tuple(x[1] for x in h), marques); im = motifs.setdefault(m, len(motifs)); d = (im, tuple(b - a for a, b in zip(temps, temps[1:]))); iden = durees.setdefault(d, len(durees))
        if c.get("shape_id") in formes: tracés[im][c["shape_id"]] += 1
        if t in F: departs = [x for a, b, e in F[t] if e > 0 for x in range(a, b, e)]
        else: departs = [temps[0]]
        for x in departs: courses[iden, c["service_id"]].append((x, t))
    if not courses: return "aucune course lisible"
    services = {s: i for i, s in enumerate(sorted({s for _, s in courses}))}; jours = set().union(*(J[s] for s in services)); debut = min(jours); fin = max(jours); officiel = min(officiel, fin)
    arrets = {s: i for i, s in enumerate(sorted({s for m in motifs for s in m[3]}))}; lignes = {r: i for i, r in enumerate(sorted({m[0] for m in motifs}))}
    out = ["V\t1", "\t".join(["N", propre(nom), agence.get("agency_timezone") or "Europe/Paris", propre(agence.get("agency_url")), debut.isoformat(), fin.isoformat()])]
    for s in arrets: a = S[s]; out.append("\t".join(["S", s, propre(a.get("stop_name")), f"{float(a['stop_lat']):.5f}", f"{float(a['stop_lon']):.5f}", propre(a.get("platform_code"))]).rstrip("\t"))
    for r in lignes: x = R[r]; out.append("\t".join(["L", r, propre(x.get("route_short_name")), propre(x.get("route_long_name")), x.get("route_type") or "3", (x.get("route_color") or "").lstrip("#"), (x.get("route_text_color") or "").lstrip("#")]).rstrip("\t"))
    for m, im in motifs.items():
        forme = tracés[im].most_common(1); P = simplifier([(a, o) for _, a, o in sorted(formes[forme[0][0]])], 6.0) if forme else []
        out.append("\t".join(["P", str(lignes[m[0]]), m[1], m[2], ".".join(base36(arrets[s]) for s in m[3]), m[4], encoder(P)]).rstrip("\t"))
    for (im, d), _ in durees.items(): out.append(f"T\t{im}\t" + ".".join(base36(x) for x in d))
    for s in services: out.append("C\t" + f"{sum(1 << (j - debut).days for j in J[s]):x}")
    for (iden, s), l in sorted(courses.items()):
        l.sort(); prec = 0; suite = []
        for x, _ in l: suite.append(base36(x - prec)); prec = x
        out.append(f"R\t{iden}\t{services[s]}\t" + ".".join(suite) + ("\t" + " ".join(t for _, t in l) if numeros else ""))
    b = gzip.compress("\n".join(out).encode(), 9, mtime=0)
    if len(b) > MAXIMUM: return f"trop gros ({len(b) // 1000} ko)"
    os.makedirs(os.path.dirname(chemin), exist_ok=True)
    if not os.path.exists(chemin) or open(chemin, "rb").read() != b: open(chemin, "wb").write(b)
    la = [float(S[s]["stop_lat"]) for s in arrets]; lo = [float(S[s]["stop_lon"]) for s in arrets]
    print(f"  {nom[:44]:44} {len(b) // 1000:4} ko, {len(lignes)} lignes, {len(arrets)} arrêts, {sum(len(l) for l in courses.values())} courses, {len(motifs)} parcours, {len(durees)} durées, du {debut} au {officiel}" + (f", reconduit jusqu'au {fin}" if fin > officiel else ""), flush=True)
    return [f"{min(la):.3f}", f"{min(lo):.3f}", f"{max(la):.3f}", f"{max(lo):.3f}", debut.isoformat(), officiel.isoformat(), str(len(b)), agence.get("agency_timezone") or "Europe/Paris"], fin.isoformat() if fin > officiel else ""


# --- Où prendre chaque réseau

def porto():
    """Le portail ouvert de la ville garde toutes les versions : la dernière est marquée « Mais Recente »."""
    R = json.loads(lire("https://dadosabertos.cm-porto.pt/api/3/action/package_show?id=horarios-paragens-e-rotas-stcp"))["result"]["resources"]
    return next((r for r in R if "mais recente" in r["name"].lower()), max(R, key=lambda r: r.get("created", "")))["url"]


def leiria(fichier):
    """La région de Leiria dépose ses fiches dans un dossier ouvert, celui que donne le point d'accès national portugais."""
    def f():
        page = lire("https://drive.google.com/embeddedfolderview?id=1QH90GAg1X49uo4x3PLuG1_Bkd6xKHyjP").decode("utf-8", "replace")
        return "https://drive.usercontent.google.com/download?export=download&id=" + dict((n, i) for i, n in re.findall(r'/file/d/([\w-]+)/.{0,900}?flip-entry-title">([^<]+)<', page, re.S))[fichier]
    return f


def go(nom):
    """Un plan en vigueur du GO Hub, l'entrepôt ouvert de l'autorité des transports de Lisbonne."""
    def f():
        j = datetime.date.today().strftime("%Y%m%d"); L = [p for p in json.loads(lire("https://go.tmlmobilidade.pt/hub/api/v1/Y4FLB/plans"))["data"] if p["agency_name"] == nom and p["is_active"] and p.get("operation_gtfs_normalized_url")]
        return max(L, key=lambda p: (str(p["active_from"]) <= j <= str(p["active_until"]), str(p["active_from"])))["operation_gtfs_normalized_url"]
    return f


def minho(id, mot=""):
    """Un réseau du Minho Access Point, le portail ouvert du nord du Portugal. Il ajoute un fichier par année : le plus
    récent qui vaut aujourd'hui, sinon le plus récent."""
    def f():
        R = json.loads(lire("https://minhoaccesspoint.eu/api/3/action/package_show?id=" + id))["result"]["resources"]; dernier = None; jour = datetime.date.today()
        for r in sorted((r for r in R if "gtfs" in r["name"].lower() and r["name"].endswith(mot) and r["url"].endswith(".zip")), key=lambda r: r["created"], reverse=True):
            b = lire(r["url"], 300); dernier = dernier or b
            if any(jour in d for d in dates_de(Gtfs(b)).values()): return b
        return dernier
    return f


def castelo_branco():
    """Castelo Branco n'a pas de fichier, mais ouvre ses horaires jour par jour (CC BY, dados.gov.pt) : quatre semaines, remises
    en forme de GTFS. Une lecture par semaine suffit : le serveur est petit."""
    j0 = datetime.date.today(); fin = next((c[8] for c in table(INDEX) if c[0] == "castelo-branco"), "")
    if fin > (j0 + datetime.timedelta(days=21)).isoformat(): raise RuntimeError("relu il y a moins d'une semaine")
    prendre = lambda u: json.loads(lire("https://mcb.elevensystems.pt/api/" + u, 40)); L = prendre("routes"); roule = collections.defaultdict(set); S, H = {}, []
    with concurrent.futures.ThreadPoolExecutor(3) as ex:
        demandes = [(l["id"], j0 + datetime.timedelta(days=d)) for l in L for d in range(29)]
        for (l, d), C in zip(demandes, ex.map(lambda x: prendre(f"routes/{x[0]}/journeys?day={x[1]}"), demandes)):
            for c in C: roule[l, c["id"], c["direction"]].add(d)
        for (l, c, _), r in zip(roule, ex.map(lambda x: prendre(f"routes/{x[0]}/journeys/{x[1]}"), list(roule))):
            for a in r["circulations"]: e = a["stage"]; S[e["id"]] = [e["id"], e["name"], e["position"]["lat"], e["position"]["lon"]]; H.append([f"{l}-{c}", a["sequence"], e["id"]] + [f"{t // 3600}:{t // 60 % 60:02}:{t % 60:02}" for t in (a["arrivalTime"], a["departureTime"])])
    b = io.BytesIO(); jours = sorted({frozenset(d) for d in roule.values()}, key=sorted)
    with zipfile.ZipFile(b, "w") as z:
        def poser(nom, tete, rangs): o = io.StringIO(); csv.writer(o).writerows([tete.split()] + rangs); z.writestr(nom + ".txt", o.getvalue())
        poser("agency", "agency_id agency_name agency_url agency_timezone", [["1", "Mobicab", "https://mobicab.pt", "Europe/Lisbon"]]); poser("stops", "stop_id stop_name stop_lat stop_lon", list(S.values()))
        poser("routes", "route_id route_short_name route_long_name route_type route_color", [[l["id"], l["nameShort"], l["name"], 3, l.get("color") or ""] for l in L]); poser("trips", "route_id service_id trip_id direction_id", [[l, jours.index(frozenset(d)), f"{l}-{c}", sens] for (l, c, sens), d in roule.items()])
        poser("stop_times", "trip_id stop_sequence stop_id arrival_time departure_time", H); poser("calendar_dates", "service_id date exception_type", [[i, f"{d:%Y%m%d}", 1] for i, J in enumerate(jours) for d in sorted(J)])
    return b.getvalue()


GO, CC0, CCBY = "GO Hub, TML", "CC0", "CC BY 4.0"
# Le consortium des transports de Madrid publie ses fiches une à une ; celle du métro n'est plus publique depuis décembre 2026.
def crtm(id): return lambda: f"https://crtm.maps.arcgis.com/sharing/rest/content/items/{id}/data"
SMTUC = "https://gtfs-api.smtuc.pt/api/"
# Les bus de Porto disent où ils sont, sur la plateforme ouverte de la ville ; ceux de Coimbra, en GTFS-RT, au service public de leur réseau.
VIVANTS = {"porto-stcp": "https://broker.fiware.urbanplatform.portodigital.pt/v2/entities?q=vehicleType==bus&limit=1000&options=keyValues&attrs=location,annotations,observationDateTime", "coimbra-smtuc": SMTUC + "vehicle-positions"}
# nom du fichier : (réseau, pays, adresse, crédit, garder les numéros de course)
AILLEURS = {
    "porto-stcp": ("STCP", "PT", porto, f"Câmara Municipal do Porto, {CC0}", True),
    "coimbra-smtuc": ("SMTUC", "PT", lambda: SMTUC + "static/", "SMTUC, gtfs.smtuc.pt", True),
    "coimbra-sit": ("SIT Região de Coimbra", "PT", go("SIT Metropolitano da Região de Coimbra"), f"{GO}, {CCBY}", False),
    "aveiro-busway": ("Busway CIRA", "PT", go("CIRA Busway"), f"{GO}, {CCBY}", False),
    "madrid-emt": ("EMT Madrid", "ES", crtm("868df0e58fca47e79b942902dffd7da0"), "Powered by EMT de Madrid, CRTM", False),
    "madrid-ligero": ("Metro Ligero", "ES", crtm("aaed26cc0ff64b0c947ac0bc3e033196"), "Powered by CRTM", False),
    "minho-ave": ("Ave Mobilidade", "PT", minho("d4d6e951-1fb5-45f7-a36f-5484cc79a95d"), f"Minho Access Point, {CCBY}", False),
    "minho-guimabus": ("Guimabus", "PT", minho("ee6d46e4-9f19-4f4a-ab93-1a3cd69df349"), f"Minho Access Point, {CCBY}", False),
    "minho-barcelos": ("TUBA Barcelos", "PT", minho("1842a15c-1aec-4f65-8e29-e57c8b4cbd74"), f"Minho Access Point, {CCBY}", False),
    "minho-famalicao": ("MobiAve", "PT", minho("fe6015e4-86c7-437a-8d31-10759fe21a1d"), f"Minho Access Point, {CCBY}", False),
    "minho-cavado-l1": ("Mov Cávado", "PT", minho("332cc43a-5567-4521-88aa-6a0fc8d11eaa", "L1"), f"Minho Access Point, {CCBY}", False),
    "minho-cavado-l2": ("Mov Cávado", "PT", minho("332cc43a-5567-4521-88aa-6a0fc8d11eaa", "L2"), f"Minho Access Point, {CCBY}", False),
    "leiria-mobilis": ("Mobilis", "PT", leiria("mobilis.zip"), f"CIM Região de Leiria, {CCBY}", False),
    "leiria-region": ("Rodoviária do Lis", "PT", leiria("cimrl.zip"), f"CIM Região de Leiria, {CCBY}", False),
    "leiria-pombus": ("POMBUS", "PT", leiria("pombus.zip"), f"CIM Região de Leiria, {CCBY}", False),
    "leiria-tumg": ("TUMG", "PT", leiria("tumg.zip"), f"CIM Região de Leiria, {CCBY}", False),
    "castelo-branco": ("Mobicab", "PT", castelo_branco, f"Município de Castelo Branco, {CCBY}", False),
    "tras-os-montes": ("CIM Terras de Trás-os-Montes", "PT", lambda: "https://transporte-regular.cim-ttm.pt/MobilityHub.Api/api/Gtfs", "CIM Terras de Trás-os-Montes, CC BY-SA 4.0", False),
    "tamega-transdev": ("Linhas do Tâmega e Sousa", "PT", go("Transdev"), f"{GO}, {CCBY}", False),
    "tamega-expressdiagram": ("Linhas do Tâmega e Sousa", "PT", go("Expressdiagram"), f"{GO}, {CCBY}", False),
    "tamega-etapas": ("Linhas do Tâmega e Sousa", "PT", go("Etapas Remotas"), f"{GO}, {CCBY}", False),
    "tamega-rota": ("Linhas do Tâmega e Sousa", "PT", go("Rota da Razão"), f"{GO}, {CCBY}", False),
}


def gardee(d, r):
    """La fiche chez son réseau ou, quand il ne répond pas, la dernière copie que le Point d'Accès National en a gardée."""
    try: return lire(r["url"], 60)
    except Exception as e: print("  absent chez lui :", d["title"], str(e)[:60], flush=True)
    H = [h["payload"] for h in json.loads(lire("https://transport.data.gouv.fr/api/datasets/" + d["id"], 120)).get("history") or [] if (h.get("payload") or {}).get("format") == "GTFS" and h["payload"].get("resource_url") == r.get("original_url")]
    return lire(max(H, key=lambda h: h["download_datetime"])["permanent_url"])


def france():
    """Les réseaux du Point d'Accès National que le calculateur ne sert pas, d'après la dernière observation."""
    N = table(os.path.join(commun.DONNEES, "reseaux.tsv")); veut = {n[12]: n for n in N if n[11] != "1" and n[2] != "11" and n[1] != "D"}
    if not veut: return
    for d in json.loads(lire("https://transport.data.gouv.fr/api/datasets", 240)):
        n = veut.get(d["slug"])
        if not n: continue
        R = [r for r in d["resources"] if r.get("format") == "GTFS"]
        if R: yield simple(n[0]), (n[0], "FR", (lambda d=d, R=R: gardee(d, max(R, key=lambda r: (r.get("is_available", True), r.get("updated") or "")))), "transport.data.gouv.fr", False)


def tout(choix):
    avant = {c[0]: c for c in table(INDEX) if len(c) > 10}; L = {}
    for f, (nom, pays, ou, credit, numeros) in list(AILLEURS.items()) + list(france()):
        if choix and not any(simple(x) in f or simple(x) in simple(nom) for x in choix):
            if f in avant: L[f] = avant[f]
            continue
        chemin = os.path.join(SORTIE, f + ".gz"); hier = open(chemin, "rb").read() if os.path.exists(chemin) else None
        try: r = ecrire(chemin, nom, Gtfs(b if isinstance(b := ou(), bytes) else lire(b)), numeros, pays=pays, regulier=f in AILLEURS)
        except Exception as e: r = f"{type(e).__name__} {str(e)[:90]}"
        if isinstance(r, tuple):
            r, suite = r; b = open(chemin, "rb").read(); fin = [VIVANTS.get(f, ""), suite]
            while fin and not fin[-1]: fin.pop()
            l = [f, nom, pays] + r + [credit, f"{zlib.crc32(b):08x}"] + fin; r = defaut(l, b)
            if not r: L[f] = l; continue
            # Un carnet bancal n'empêche pas les autres de partir : le sien reste celui d'hier.
            if hier is None: os.remove(chemin)
            else: open(chemin, "wb").write(hier)
        # Une panne d'un matin ne retire pas un réseau dont les horaires valent encore.
        print("  laissé :", nom, "|", r, flush=True)
        if f in avant and max([avant[f][8], *avant[f][14:]]) >= datetime.date.today().isoformat(): L[f] = avant[f]
    lignes = ["\t".join(L[f]) for f in sorted(L)]
    # Rien n'a changé : la liste garde sa date, et le dépôt son calme.
    if ["\t".join(c) for c in table(INDEX)] == lignes: print("rien de neuf"); return
    with open(INDEX, "w", encoding="utf-8", newline="\n") as s:
        s.write("# Réseaux que l'application lit elle-même : fichier, nom, pays, latitude et longitude du coin bas puis du coin haut, premier et dernier jour, octets, fuseau, crédit, empreinte, où lire la place de ses véhicules, puis jusqu'où sa fiche est reconduite quand la suite n'est pas parue.\n#date\t" + datetime.date.today().isoformat() + "\n")
        for l in lignes: s.write(l + "\n")
    for x in os.listdir(SORTIE) if os.path.isdir(SORTIE) else []:
        if x.endswith(".gz") and x[:-3] not in L: os.remove(os.path.join(SORTIE, x))
    print(len(L), "carnets,", sum(int(l[9]) for l in L.values()) // 1000, "ko")


if __name__ == "__main__": tout(sys.argv[1:])
