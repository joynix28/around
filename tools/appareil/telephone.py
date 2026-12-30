#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""De quoi conduire l'application sur un téléphone simulé : toucher un mot, écrire, prendre une photo."""
import glob, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
def paquet(apk):
    """Le nom de paquet d'un fichier : avant la 1.8, l'application en portait un autre."""
    return subprocess.run([sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/aapt2"))[-1], "dump", "packagename", apk], capture_output=True, text=True, check=True).stdout.strip()
def conduire(p):
    """L'application que l'on conduit à partir de maintenant."""
    global PKG, MAIN
    PKG = p; MAIN = f"{PKG}/.MainActivity"
conduire(paquet(APK))
os.makedirs(OUT, exist_ok=True); problems, n = [], 0

def adb(*a, binary=False, timeout=90):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired: return b"" if binary else ""
    return r.stdout if binary else r.stdout.decode(errors="ignore")
def sh(c, **k): return adb("shell", c, **k)
def alive(): return bool(sh("pidof " + PKG).strip())
def systeme(): return sh("pidof system_server").strip()
coeur = systeme()
def arret(ou):
    """Pourquoi l'application n'est plus là. Sur une machine trop chargée, c'est parfois Android lui-même qui s'arrête et emporte tout : elle n'y est pour rien."""
    global coeur
    c = systeme(); suite = c == coeur; coeur = c or coeur; problems.append(f"application arrêtée à « {ou} »" if suite else f"le téléphone simulé a redémarré à « {ou} », et l'application avec lui")
def shot(name):
    global n
    n += 1; path = f"{OUT}/{n:02d}-{name}.png"; open(path, "wb").write(adb("exec-out", "screencap", "-p", binary=True)); print("·", os.path.basename(path), flush=True)
    if not alive(): arret(name); launch()
def tree():
    for _ in range(3):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml"); x = adb("exec-out", "cat", "/sdcard/ui.xml")
        late = re.search(r"isn.t responding", x) and re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        if late: a, b, c, d = map(int, late.groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(3); continue
        if "<hierarchy" in x:
            try: return list(ET.fromstring(x[x.index("<"):]).iter("node"))
            except ET.ParseError: pass
        time.sleep(1)
    return []
def find(label, exact=False, low=False, noeuds=None):
    want = label.lower(); hits = []
    for e in tree() if noeuds is None else noeuds:
        for a in ("text", "content-desc"):
            v = re.sub(r"[\u00a0\u202f]", " ", e.get(a, "").replace("\u200b", "")).lower()
            if v == want or not exact and want in v:
                a1, b1, a2, b2 = map(int, re.findall(r"-?\d+", e.get("bounds")))
                if a2 > a1 and b2 > b1: hits.append(((a1 + a2) // 2, (b1 + b2) // 2))
    return None if not hits else max(hits, key=lambda p: p[1]) if low else hits[0]
def regard(motif):
    """Le premier élément dont le texte suit ce motif."""
    for e in tree():
        if any(re.search(motif, re.sub(r"[\u00a0\u202f]", " ", e.get(a, ""))) for a in ("text", "content-desc")): a1, b1, a2, b2 = map(int, re.findall(r"-?\d+", e.get("bounds"))); return (a1 + a2) // 2, (b1 + b2) // 2
def tap(label, exact=False, wait=1.5, must=True, tries=3, low=False):
    for _ in range(tries):
        p = find(label, exact, low)
        if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(wait); return True
        time.sleep(1)
    if must: problems.append(f"« {label} » introuvable (photo {n})"); shot("manque-" + re.sub(r"\W+", "-", label)[:20])
    return False
def wait(label, seconds=25):
    end = time.time() + seconds
    while time.time() < end:
        if find(label): return True
        time.sleep(1.2)
    return False
def text(s): sh("input text '" + s.replace(" ", "%s") + "'"); time.sleep(.6)
def back(): sh("input keyevent 4"); time.sleep(1.2)
def swipe(a=1700, b=700):
    """Fait défiler, sans élan. Un geste trop bref sur une machine chargée perd ses étapes : l'application ne voit qu'un doigt posé, puis levé."""
    sh(f"input swipe 540 {a} 540 {b} 700"); time.sleep(1)
def launch(extra=""): sh(f"am start -W -n {MAIN} {extra}"); time.sleep(3)
def go(where, arg=""): sh(f"am start -n {MAIN} -a {PKG}.OUVRIR --es go {where}" + (f" --es arg '{arg}'" if arg else "")); time.sleep(3)
def dark(on): sh("cmd uimode night " + ("yes" if on else "no")); time.sleep(3)
def ici(lat, lon): adb("emu", "geo", "fix", f"{lon:.5f}", f"{lat:.5f}")
def expect(what, *labels, seconds=12):
    """L'un de ces mots doit paraître. Sinon, une photo et un problème de plus."""
    fin = time.time() + seconds
    while True:
        vu = tree()
        if any(find(l, noeuds=vu) for l in labels): return True
        if time.time() > fin: break
        time.sleep(1.2)
    problems.append(f"{what} : rien qui dise « {labels[0]} » (photo {n})"); shot("manque-" + re.sub(r"\W+", "-", what)[:24]); return False
def part(f):
    t0 = time.time()
    try: f()
    except Exception as e: problems.append(f"{f.__name__} : {e!r}")
    print(f"— {f.__name__} : {time.time() - t0:.0f} s", flush=True)


def fin():
    """Range le journal et dit ce qui n'a pas marché."""
    log = adb("logcat", "-d", "-v", "time", timeout=120); open(f"{OUT}/journal.txt", "w").write("\n".join(l for l in log.splitlines() if "Around" in l or "io.github.joynix28" in l or "AndroidRuntime" in l or "Mbgl" in l)[-400_000:])
    bad = [l for l in log.splitlines() if "Fermeture inattendue" in l]
    if bad: problems.append(f"{len(bad)} fermeture(s)")
    open(f"{OUT}/problemes.txt", "w").write("\n".join(problems) or "aucun"); print("\n".join(problems) or "aucun problème")
    # Au bas de la page de l'exécution, sans rien télécharger.
    if os.environ.get("GITHUB_STEP_SUMMARY"): open(os.environ["GITHUB_STEP_SUMMARY"], "a").write(f"**{os.path.basename(OUT)}** : {n} photos, " + ("aucun problème" if not problems else f"{len(problems)} à regarder\n\n" + "\n".join("- " + p for p in problems)) + "\n\n")
    return 1 if any("arrêtée" in p or "fermeture" in p for p in problems) else 0
