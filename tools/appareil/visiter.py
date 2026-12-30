#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Passe par chaque écran sur un téléphone simulé et prend une photo de chacun.

    visiter.py <apk> <dossier>

Sans clé d'accès, comme une version publique qui vient d'être installée : les horaires viennent de Transitous.
Échoue si l'application s'arrête.
"""
import datetime, re, subprocess, sys, time
from zoneinfo import ZoneInfo
import telephone as t
from telephone import *

def fermer():
    """Revient à l'accueil de l'application, d'où que l'on soit."""
    go("TRAFFIC"); tap("Aller", exact=True, low=True, wait=2)
def matin():
    """La nuit, presque rien ne roule : l'horloge du téléphone passe alors au prochain matin, et les vrais horaires de ce matin-là s'affichent."""
    sh("settings put global auto_time 0"); h = datetime.datetime.now(ZoneInfo("Europe/Paris"))
    if 7 <= h.hour < 20: return
    d = h.replace(hour=8, minute=31, second=0) + datetime.timedelta(days=h.hour >= 20); adb("root"); time.sleep(4); adb("wait-for-device"); print("horloge :", sh(f"date -u @{int(d.timestamp())}").strip()); adb("unroot"); time.sleep(4); adb("wait-for-device")
def bienvenue():
    print(adb("install", "-r", APK)); sh("settings put system screen_off_timeout 1800000"); sh("svc power stayon true"); sh("settings put system time_12_24 24"); sh("cmd alarm set-timezone Europe/Paris"); sh("service call alarm 3 s16 Europe/Paris"); matin(); sh(f"cmd locale set-app-locales {PKG} --locales fr-FR")
    adb("emu", "geo", "fix", "2.1856", "48.9197"); launch(); time.sleep(3); shot("bienvenue"); tap("Commencer"); time.sleep(1); shot("bienvenue-cle"); tap("Plus tard"); shot("bienvenue-permissions")
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"): sh(f"pm grant {PKG} android.permission.{p}")
    tap("Continuer"); shot("bienvenue-adresses"); tap("C'est parti", wait=14); shot("accueil")
def ouverture():
    """L'animation d'ouverture, filmée : elle ne se joue qu'en touchant l'icône."""
    sh("input keyevent 3; am force-stop " + PKG); time.sleep(2); film = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 7 --size 540x1200 /sdcard/ouverture.mp4"]); time.sleep(1.5)
    sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {MAIN}"); film.wait(60); time.sleep(1); adb("pull", "/sdcard/ouverture.mp4", f"{t.OUT}/ouverture.mp4"); time.sleep(4); shot("ouverte")
def carte():
    swipe(1150, 1950); time.sleep(6); shot("carte"); tap("Choisir la carte"); shot("carte-choix")
    for nom, photo in (("Carto", "carto"), ("Plan IGN", "ign"), ("Vue du ciel", "ciel"), ("En 1950", "1950")):
        tap(nom, exact=True, must=photo != "1950") or (sh("input swipe 900 1500 300 1500 250"), time.sleep(1), tap(nom, exact=True)); time.sleep(1); back(); time.sleep(9); shot("carte-" + photo); tap("Choisir la carte")
    sh("input swipe 300 1500 900 1500 250"); time.sleep(1); tap("IDFMium", exact=True); back(); time.sleep(3)
    for _ in range(2): sh("input swipe 700 700 380 900 250"); time.sleep(.6)
    time.sleep(6); shot("carte-ailleurs"); swipe(1950, 900); time.sleep(1); swipe(1950, 700); shot("accueil-ouvert"); swipe(700, 1900); swipe(300, 1300)
def trajet():
    go("NEW"); shot("recherche-vide"); text("nation"); time.sleep(4); shot("recherche"); tap("Paris 11e", exact=True, wait=3); wait("Partez", 45); time.sleep(3); shot("resultats"); swipe(); shot("resultats-2"); swipe(700, 1800); swipe(700, 1800)
    tap("Garder", exact=True); time.sleep(1); tap("Partir maintenant"); tap("Partir à", exact=True); time.sleep(1); shot("quand"); back(); tap("Options"); time.sleep(1); shot("options"); back()
    p = find("Partez dans") or find("Partez à") or find("Partez")
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(12)
    shot("trajet"); swipe(1900, 700); time.sleep(1); shot("trajet-etapes"); tap("Démarrer", wait=5, must=False); shot("guidage-autoriser"); tap("Plus tard", must=False, wait=5); shot("guidage"); sh("cmd statusbar expand-notifications"); time.sleep(3); shot("notification"); sh("cmd statusbar collapse"); time.sleep(1)
    tap("Étapes", must=False); time.sleep(1); shot("guidage-etapes"); back(); tap("J'y suis", must=False, wait=4); shot("guidage-attente"); petite(); tap("Je suis dedans", must=False, wait=5); shot("guidage-bord"); tap("Quitter", must=False, wait=2); shot("arreter"); tap("Arrêter", exact=True, must=False, low=True); fermer(); time.sleep(3); shot("accueil-trajet")
def suivre():
    """Le guidage suit la vraie position : on descend les Champs-Élysées, au-dessus du métro 1, de l'Étoile à la Concorde."""
    def ici(k): adb("emu", "geo", "fix", f"{2.2950 + 0.0262 * k:.5f}", f"{48.8738 - 0.0082 * k:.5f}")
    ici(0); fermer(); time.sleep(10); go("NEW"); text("concorde"); time.sleep(4); tap("Concorde", exact=True, must=False, wait=3); wait("Partez", 45); time.sleep(2); shot("suivre-resultats"); p = find("Partez dans") or find("Partez à") or find("Partez")
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(8)
    tap("Démarrer", wait=5, must=False); tap("Plus tard", must=False, wait=3); shot("suivre-depart"); tap("J'y suis", must=False, wait=4); tap("Je suis dedans", must=False, wait=3); shot("suivre-dedans")
    for i in range(1, 26):
        ici(i / 25); time.sleep(3.5)
        if i in (6, 13, 20, 25): shot(f"suivre-{i:02d}")
    time.sleep(6); shot("suivre-arrivee"); tap("Quitter", must=False, wait=2); tap("Arrêter", exact=True, must=False, low=True); adb("emu", "geo", "fix", "2.1856", "48.9197"); time.sleep(3); fermer()
def petite():
    """On quitte l'application en plein guidage : la consigne et la carte restent par-dessus les autres, et sur l'écran verrouillé."""
    sh("input keyevent 3"); time.sleep(6); shot("petite-accueil")
    if "pinned" not in sh("dumpsys activity activities"): problems.append("la petite fenêtre ne s'est pas ouverte")
    sh("am start -a android.settings.SETTINGS"); time.sleep(6); shot("petite-reglages"); sh("am force-stop com.android.settings"); launch(); time.sleep(4); shot("petite-retour")
    sh("input keyevent 223"); time.sleep(3); sh("input keyevent 224"); time.sleep(4); shot("guidage-verrou"); sh("wm dismiss-keyguard"); time.sleep(2); launch()
def horaires():
    go("TRAFFIC"); tap("Horaires", exact=True, low=True, wait=5); shot("horaires"); tap("Houilles - Carrières-sur-Seine", exact=True, wait=10, must=False); shot("arret"); tap("Ajouter à mes arrêts"); swipe(); shot("arret-2"); swipe(700, 1800); tap("Écran de gare", must=False, wait=9); shot("ecran-de-gare")
def fiche():
    """Toutes les lignes d'un arrêt, puis la journée entière d'une ligne."""
    go("TRAFFIC"); tap("Horaires", exact=True, low=True, wait=5); tap("Houilles - Carrières-sur-Seine", exact=True, wait=9, must=False); shot("arret-lignes"); tap("Fiche horaire", must=False, wait=5); shot("fiche-lignes"); tap("RER A", exact=True, low=True, wait=9); shot("fiche"); swipe(); shot("fiche-2"); back(); back(); back()
def partout():
    """Où ça marche : la France, une région, un pays voisin."""
    go("TRAFFIC"); tap("Plus", exact=True, low=True, wait=2); tap("Où ça marche", wait=6); shot("partout"); tap("France", exact=True, must=False, wait=4); shot("partout-france"); swipe(); shot("partout-regions"); tap("Occitanie", must=False, wait=4); shot("partout-region"); swipe(700, 1900); tap("Belgique", exact=True, must=False, wait=4); shot("partout-belgique"); back()
def ailleurs():
    """Un pays voisin : ce qui passe, la carte officielle, les lignes d'ici, un trajet qui passe la frontière."""
    adb("emu", "geo", "fix", "4.3570", "50.8455"); fermer(); time.sleep(15); shot("bruxelles-accueil"); swipe(1150, 1950); tap("Me retrouver", must=False, wait=10); shot("bruxelles-carte"); tap("Choisir la carte"); tap("Plan IGN", must=False, wait=1) or tap("IGN Belgique", must=False, wait=1); back(); time.sleep(8); shot("bruxelles-carte-officielle"); tap("Choisir la carte"); sh("input swipe 300 1500 900 1500 250"); time.sleep(1); tap("IDFMium", exact=True, must=False); back()
    swipe(1950, 900); tap("Les lignes", must=False, wait=9); shot("bruxelles-lignes"); back(); go("NEW"); text("lille flandres"); time.sleep(5); tap("Lille", must=False, wait=3); wait("Partez", 40); time.sleep(2); shot("bruxelles-lille")
    adb("emu", "geo", "fix", "2.1856", "48.9197"); time.sleep(3)
def langues():
    for c in ("de-DE", "es-ES", "it-IT", "nl-NL", "pt-PT", "en-GB"):
        sh(f"cmd locale set-app-locales {PKG} --locales {c}"); time.sleep(2); launch(); time.sleep(6); shot("langue-" + c[:2])
        if c == "en-GB": galerie("en-widgets-")
        else: go("WIDGETS"); time.sleep(2); shot("langue-widgets-" + c[:2])
    sh(f"cmd locale set-app-locales {PKG} --locales fr-FR"); time.sleep(2); launch()
def trafic():
    go("TRAFFIC"); time.sleep(16); shot("trafic"); swipe(); shot("trafic-2"); go("LINE", "C01742"); time.sleep(6); shot("ligne"); tap("En direct", must=False, wait=9); shot("ligne-direct"); tap("Voir sur la carte", must=False, wait=11); shot("ligne-carte"); back(); back()
    tap("Plus", exact=True, low=True, wait=2); tap("Plans officiels", wait=8); shot("plans"); tap("Plan Métro", wait=9, must=False); shot("plan-metro"); sh("input tap 540 1100; input tap 540 1100"); time.sleep(3); shot("plan-metro-gros")
FAMILLES = (("TRIP", "trajet"), ("COUNT", "compte"), ("STOP", "passages"), ("BOARD", "gare"), ("LINE", "ligne"), ("TRAFFIC", "trafic"), ("SEARCH", "recherche"), ("PLACES", "lieux"))
def galerie(prefixe):
    for f, nom in FAMILLES: go("WIDGETS", f); time.sleep(1.5); shot(prefixe + nom)
def widgets():
    galerie("widgets-")
    # Les poser pour de vrai sur l'écran d'accueil, puis les regarder vivre.
    for famille, habit in (("TRIP", "Bleu émaillé"), ("STOP", "Nuit"), ("BOARD", "Comme le téléphone"), ("SEARCH", "Blanc")):
        go("WIDGETS", famille); time.sleep(1)
        for _ in range(4):
            if find(habit, exact=True): break
            swipe(1900, 900)
        tap(habit, exact=True, must=False, wait=9)
        # L'arrêt d'à côté est proposé, il suffit de le toucher.
        if famille in ("STOP", "BOARD"): swipe(1700, 1000); tap("Houilles - Carrières", must=False, wait=8, low=True)
        shot("widget-reglage"); tap("Poser sur l'écran", must=False, wait=5); shot("widget-poser"); tap("Add to home screen", must=False, wait=4) or tap("Add automatically", must=False, wait=4) or tap("Ajouter à l'écran", must=False, wait=4)
    sh("input keyevent 3"); time.sleep(25); shot("widget-pose"); sh("input swipe 900 1200 150 1200 200"); time.sleep(2); shot("widget-pose-2")
def france():
    """Ailleurs en France, sans aucune clé : ce qui passe, la carte, un trajet écrit d'un trait."""
    adb("emu", "geo", "fix", "3.0700", "50.6365"); fermer(); time.sleep(14); shot("lille-accueil"); swipe(1150, 1950); tap("Me retrouver", must=False, wait=12); shot("lille-carte")
    go("NEW"); text("tarbes verdun vers gare"); time.sleep(7); shot("a-vers-b"); tap("Gare", must=False, wait=12); shot("a-vers-b-trajets"); go("ASK"); time.sleep(2); shot("assistant"); fermer()
    adb("emu", "geo", "fix", "2.1856", "48.9197"); time.sleep(3)
def reglages():
    launch(); go("TRAFFIC"); tap("Plus", exact=True, low=True, wait=2); shot("plus")
    for x in ("Clés d'accès", "Guidage", "Notifications", "Affichage", "Données et vie privée", "Diagnostic", "À propos"):
        for _ in range(3):
            if find(x): break
            swipe()
        tap(x, must=False, wait=14 if x == "Diagnostic" else 2); shot("reglages-" + re.sub(r"\W+", "-", x).lower()); back()
    tap("Guidage", must=False, wait=2); tap("La voix", must=False, wait=4); shot("reglages-voix"); back(); back()
    go("PLANS"); shot("surveiller"); tap("Surveiller un trajet", must=False, wait=2); shot("surveiller-choix"); tap("Nation", must=False, wait=2, low=True); shot("surveiller-reglage"); swipe(); shot("surveiller-reglage-2")
def nuit():
    dark(True); fermer(); time.sleep(7); shot("nuit-accueil"); go("NEW"); text("chatelet"); time.sleep(3); tap("Châtelet", must=False, wait=3); wait("Partez", 30); time.sleep(3); shot("nuit-resultats"); p = find("Partez")
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(10); shot("nuit-trajet")
    dark(False)
def grand():
    sh("settings put system font_scale 1.6"); time.sleep(2); fermer(); time.sleep(3); shot("grand-accueil"); go("NEW"); text("bastille"); time.sleep(3); shot("grand-recherche"); sh("settings put system font_scale 1.0")

for f in (bienvenue, ouverture, carte, trajet, suivre, horaires, fiche, trafic, partout, france, ailleurs, widgets, reglages, nuit, grand, langues): part(f)
sys.exit(fin())
