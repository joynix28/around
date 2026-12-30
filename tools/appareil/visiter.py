#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Passe par chaque écran sur un téléphone simulé et prend une photo de chacun.

    visiter.py <apk> <dossier>

Sans clé d'accès, comme une version publique qui vient d'être installée : les horaires viennent de Transitous.
Échoue si l'application s'arrête.
"""
import re, sys, time
import telephone as t
from telephone import *

def fermer():
    """Revient à l'accueil de l'application, d'où que l'on soit."""
    go("TRAFFIC"); tap("Aller", exact=True, low=True, wait=2)
def bienvenue():
    print(adb("install", "-r", APK)); sh("settings put system screen_off_timeout 1800000"); sh("svc power stayon true"); sh("settings put system time_12_24 24"); sh("cmd alarm set-timezone Europe/Paris"); sh("service call alarm 3 s16 Europe/Paris"); sh(f"cmd locale set-app-locales {PKG} --locales fr-FR")
    adb("emu", "geo", "fix", "2.1856", "48.9197"); launch(); time.sleep(3); shot("bienvenue"); tap("Commencer"); time.sleep(1); shot("bienvenue-cle"); tap("Plus tard"); shot("bienvenue-permissions")
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"): sh(f"pm grant {PKG} android.permission.{p}")
    tap("Continuer"); shot("bienvenue-adresses"); tap("C'est parti", wait=14); shot("accueil")
def carte():
    swipe(1150, 1950); time.sleep(6); shot("carte"); tap("Choisir la carte"); shot("carte-choix")
    for nom, photo in (("Plan IGN", "ign"), ("Vue du ciel", "ciel"), ("En 1950", "1950")):
        tap(nom, exact=True, must=photo != "1950") or (sh("input swipe 900 1500 300 1500 250"), time.sleep(1), tap(nom, exact=True)); time.sleep(1); back(); time.sleep(9); shot("carte-" + photo); tap("Choisir la carte")
    sh("input swipe 300 1500 900 1500 250"); time.sleep(1); tap("Idfmium", exact=True); back(); time.sleep(3)
    for _ in range(2): sh("input swipe 700 700 380 900 250"); time.sleep(.6)
    time.sleep(6); shot("carte-ailleurs"); swipe(1950, 900); time.sleep(1); swipe(1950, 700); shot("accueil-ouvert"); swipe(700, 1900); swipe(300, 1300)
def trajet():
    go("NEW"); shot("recherche-vide"); text("nation"); time.sleep(4); shot("recherche"); tap("Paris 11e", exact=True, wait=3); wait("Partez", 45); time.sleep(3); shot("resultats"); swipe(); shot("resultats-2"); swipe(700, 1800); swipe(700, 1800)
    tap("Garder", exact=True); time.sleep(1); tap("Partir maintenant"); tap("Partir à", exact=True); time.sleep(1); shot("quand"); back(); tap("Options"); time.sleep(1); shot("options"); back()
    p = find("Partez dans") or find("Partez à") or find("Partez")
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(12)
    shot("trajet"); swipe(1900, 700); time.sleep(1); shot("trajet-etapes"); tap("Démarrer", wait=9, must=False); shot("guidage"); sh("cmd statusbar expand-notifications"); time.sleep(3); shot("notification"); sh("cmd statusbar collapse"); time.sleep(1)
    tap("Étapes", must=False); time.sleep(1); shot("guidage-etapes"); back(); tap("J'y suis", must=False, wait=4); shot("guidage-attente"); tap("Je suis dedans", must=False, wait=5); shot("guidage-bord"); tap("Quitter", must=False, wait=2); shot("arreter"); tap("Arrêter", exact=True, must=False, low=True); fermer(); time.sleep(3); shot("accueil-trajet")
def horaires():
    go("TRAFFIC"); tap("Horaires", exact=True, low=True, wait=5); shot("horaires"); swipe(); tap("Gare Saint-Lazare", wait=10, must=False); shot("arret"); tap("Ajouter à mes arrêts"); swipe(); shot("arret-2"); swipe(700, 1800); tap("Écran de gare", must=False, wait=9); shot("ecran-de-gare")
def trafic():
    go("TRAFFIC"); time.sleep(16); shot("trafic"); swipe(); shot("trafic-2"); go("LINE", "C01742"); time.sleep(6); shot("ligne"); tap("En direct", must=False, wait=9); shot("ligne-direct"); tap("Voir sur la carte", must=False, wait=11); shot("ligne-carte"); back(); back()
    tap("Plus", exact=True, low=True, wait=2); tap("Plans officiels", wait=8); shot("plans"); tap("Plan Métro", wait=9, must=False); shot("plan-metro"); sh("input tap 540 1100; input tap 540 1100"); time.sleep(3); shot("plan-metro-gros")
def widgets():
    go("WIDGETS"); time.sleep(2); shot("widgets")
    for x in ("Compte à rebours", "Prochains passages"): tap(x, exact=True, must=False, wait=3); shot("widgets-" + re.sub(r"\W+", "-", x).lower())
    for _ in range(2): sh("input swipe 950 365 250 365 250"); time.sleep(1)
    for x in ("Écran de gare", "Une ligne, une direction", "Trafic"): tap(x, exact=True, must=False, wait=3); shot("widgets-" + re.sub(r"\W+", "-", x).lower())
    for _ in range(2): sh("input swipe 950 365 250 365 250"); time.sleep(1)
    for x in ("Recherche", "Mes lieux"): tap(x, exact=True, must=False, wait=3); shot("widgets-" + re.sub(r"\W+", "-", x).lower())
    for famille, habit in (("Mon trajet", "Bleu émaillé"), ("Prochains passages", "Nuit"), ("Écran de gare", "Comme le téléphone"), ("Recherche", "Blanc")):
        go("WIDGETS"); time.sleep(1)
        if famille not in ("Mon trajet",): 
            for _ in range(3):
                if tap(famille, exact=True, must=False, wait=2, tries=1): break
                sh("input swipe 950 365 350 365 250"); time.sleep(1)
        for _ in range(4):
            if find(habit, exact=True): break
            swipe(1900, 900)
        tap(habit, exact=True, must=False, wait=9); shot("widget-reglage"); tap("Poser sur l'écran", must=False, wait=5); shot("widget-poser"); tap("Add to home screen", must=False, wait=4) or tap("Add automatically", must=False, wait=4) or tap("Ajouter à l'écran", must=False, wait=4)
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
    go("PLANS"); shot("surveiller"); tap("Surveiller un trajet", must=False, wait=2); shot("surveiller-choix"); tap("Nation", must=False, wait=2, low=True); shot("surveiller-reglage"); swipe(); shot("surveiller-reglage-2")
def nuit():
    dark(True); fermer(); time.sleep(7); shot("nuit-accueil"); go("NEW"); text("chatelet"); time.sleep(3); tap("Châtelet", must=False, wait=3); wait("Partez", 30); time.sleep(3); shot("nuit-resultats"); p = find("Partez")
    if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(10); shot("nuit-trajet")
    dark(False)
def grand():
    sh("settings put system font_scale 1.6"); time.sleep(2); fermer(); time.sleep(3); shot("grand-accueil"); go("NEW"); text("bastille"); time.sleep(3); shot("grand-recherche"); sh("settings put system font_scale 1.0")

for f in (bienvenue, carte, trajet, horaires, trafic, france, widgets, reglages, nuit, grand): part(f)
sys.exit(fin())
