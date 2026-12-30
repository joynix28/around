#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# Installe l'application, l'ouvre deux fois, et vérifie qu'elle reste ouverte. Rien n'est publié sans cela.
#   ouvrir.sh <apk> <dossier> <nom du paquet>
set -uo pipefail
apk="$1"; out="$2"; pkg="$3"; mkdir -p "$out"; bad=0
adb logcat -c || true
adb install -r "$apk" || { echo "::error::installation refusée"; exit 1; }
tool="$(ls "$ANDROID_HOME"/build-tools/*/aapt2 | sort -V | tail -1)"; "$tool" dump badging "$apk" | grep -E "^application-label:|^package|^sdkVersion|^targetSdk" | head
for i in 1 2; do
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$pkg/io.github.joynix28.idfmium.MainActivity"; sleep 10
  if [ -z "$(adb shell pidof "$pkg")" ]; then echo "::error::l'application s'est arrêtée (ouverture $i)"; bad=1; fi
  adb exec-out screencap -p > "$out/ouverture-$i.png"; adb shell input keyevent 3; sleep 2
done
adb logcat -d -b crash,main,system -v time > "$out/journal.txt"
python3 - "$out" "$pkg" <<'P' || bad=1
import sys
out, pkg = sys.argv[1:3]; t = open(f"{out}/journal.txt", errors="ignore").read().splitlines(); found = []
for i, l in enumerate(t):
    if "Fermeture inattendue" in l or "FATAL EXCEPTION" in l and any(f"Process: {pkg}" in x for x in t[i:i + 3]): found.append("\n".join(t[i:i + 60]))
    elif f"ANR in {pkg}" in l or "Fatal signal" in l and pkg[-12:] in " ".join(t[i:i + 12]): found.append("\n".join(t[i:i + 40]))
    elif "Erreur sans gravité" in l: print("\n".join(t[i:i + 12]))
open(f"{out}/arrets.txt", "w").write("\n\n".join(found) or "aucun")
print("\n\n".join(found[:3]) or "aucun arrêt"); sys.exit(1 if found else 0)
P
exit $bad
