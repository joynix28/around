#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Écrit les icônes de l'application à partir de Phosphor Icons (MIT).

    npm pack @phosphor-icons/core && tar xf *.tgz && python3 tools/icones.py package/assets
"""
import os, re, sys

RACINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main")
KIT = os.path.join(RACINE, "kotlin", "io", "github", "joynix28", "idfmium", "ui", "kit", "Icons.kt")
DESSINS = os.path.join(RACINE, "res", "drawable")
# nom : (icône, graisse)
ICONES = {
    "Search": ("magnifying-glass", "bold"), "Back": ("arrow-left", "bold"), "Next": ("caret-right", "bold"), "Down": ("caret-down", "bold"), "Up": ("caret-up", "bold"), "Close": ("x", "bold"), "Swap": ("arrows-down-up", "bold"), "Check": ("check", "bold"), "Plus": ("plus", "bold"), "Minus": ("minus", "bold"), "Arrow": ("arrow-right", "bold"),
    "Route": ("path", "bold"), "RouteFill": ("path", "fill"), "Clock": ("clock", "bold"), "ClockFill": ("clock", "fill"), "Pulse": ("broadcast", "bold"), "PulseFill": ("broadcast", "fill"), "Menu": ("squares-four", "bold"), "MenuFill": ("squares-four", "fill"), "Map": ("map-trifold", "bold"), "MapFill": ("map-trifold", "fill"),
    "Home": ("house", "fill"), "HomeLine": ("house", "bold"), "Work": ("briefcase", "fill"), "WorkLine": ("briefcase", "bold"), "Star": ("star", "bold"), "StarFill": ("star", "fill"), "Pin": ("map-pin", "fill"), "PinLine": ("map-pin", "bold"), "Flag": ("flag-checkered", "fill"), "Shop": ("storefront", "fill"), "School": ("graduation-cap", "fill"), "Building": ("buildings", "fill"),
    "Locate": ("gps-fix", "bold"), "LocateFill": ("gps-fix", "fill"), "Here": ("navigation-arrow", "fill"), "HereLine": ("navigation-arrow", "bold"), "Compass": ("compass", "bold"), "Layers": ("stack", "bold"), "Expand": ("arrows-out-simple", "bold"), "Small": ("picture-in-picture", "bold"), "Lock": ("lock-simple", "bold"), "History": ("clock-counter-clockwise", "bold"),
    "Walk": ("person-simple-walk", "bold"), "WalkFill": ("person-simple-walk", "fill"), "Wheelchair": ("wheelchair", "bold"), "Bike": ("bicycle", "bold"), "Train": ("train-regional", "fill"), "Subway": ("train", "fill"), "Tram": ("tram", "fill"), "Bus": ("bus", "fill"), "Boat": ("boat", "fill"), "Cable": ("cable-car", "fill"), "Lift": ("elevator", "fill"), "Stairs": ("stairs", "bold"), "Escalator": ("escalator-up", "bold"), "Door": ("sign-out", "bold"), "Toilet": ("toilet", "fill"), "Water": ("drop", "fill"),
    "Left": ("arrow-bend-up-left", "bold"), "Right": ("arrow-bend-up-right", "bold"), "SlightLeft": ("arrow-up-left", "bold"), "SlightRight": ("arrow-up-right", "bold"), "Ahead": ("arrow-up", "bold"), "UTurn": ("arrow-u-up-left", "bold"),
    "Cart": ("shopping-cart", "fill"), "Pill": ("pill", "fill"), "Bread": ("bread", "fill"), "Food": ("fork-knife", "fill"), "Coffee": ("coffee", "fill"), "Aid": ("first-aid", "fill"), "Doctor": ("stethoscope", "fill"), "Tooth": ("tooth", "fill"), "Bank": ("bank", "fill"), "Mail": ("envelope-simple", "fill"), "Bed": ("bed", "fill"), "Film": ("film-slate", "fill"), "Fuel": ("gas-pump", "fill"), "Book": ("book-open", "fill"), "Scissors": ("scissors", "fill"), "Gym": ("barbell", "fill"), "Download": ("download-simple", "bold"),
    "Warn": ("warning", "fill"), "Alert": ("warning-circle", "fill"), "Info": ("info", "fill"), "InfoLine": ("info", "bold"), "Stop": ("prohibit", "bold"), "Works": ("traffic-cone", "fill"), "Ok": ("check-circle", "fill"), "Offline": ("wifi-slash", "bold"), "People": ("users-three", "fill"),
    "Settings": ("gear-six", "bold"), "SettingsFill": ("gear-six", "fill"), "Sliders": ("sliders-horizontal", "bold"), "Bell": ("bell", "bold"), "BellFill": ("bell-ringing", "fill"), "Alarm": ("alarm", "bold"), "AlarmFill": ("alarm", "fill"), "Calendar": ("calendar-blank", "bold"), "Key": ("key", "bold"), "KeyFill": ("key", "fill"), "Eye": ("eye", "bold"), "EyeOff": ("eye-slash", "bold"),
    "Voice": ("speaker-high", "bold"), "VoiceOff": ("speaker-slash", "bold"), "Mic": ("microphone", "bold"), "Spark": ("sparkle", "fill"), "SparkLine": ("sparkle", "bold"), "Send": ("paper-plane-right", "fill"), "Vibrate": ("vibrate", "bold"), "Refresh": ("arrow-clockwise", "bold"), "Share": ("share-network", "bold"), "Trash": ("trash", "bold"), "Edit": ("pencil-simple", "bold"), "More": ("dots-three-vertical", "bold"), "Link": ("arrow-square-out", "bold"), "Paste": ("clipboard-text", "bold"), "Doc": ("file-text", "bold"), "Drag": ("dots-six-vertical", "bold"),
    "Widgets": ("squares-four", "fill"), "Screen": ("monitor", "bold"), "Text": ("text-aa", "bold"), "Palette": ("palette", "bold"), "Sun": ("sun", "bold"), "Moon": ("moon", "bold"), "Language": ("translate", "bold"), "Shield": ("shield-check", "bold"), "ShieldFill": ("shield-check", "fill"), "Code": ("github-logo", "fill"), "Heart": ("heart", "fill"), "Battery": ("battery-charging", "bold"), "Phone": ("device-mobile", "bold"), "Leaf": ("leaf", "fill"), "Ticket": ("ticket", "fill"), "Chat": ("chat-circle-dots", "bold"), "Test": ("pulse", "bold"), "Globe": ("globe-hemisphere-west", "bold"), "Play": ("play", "fill"), "Pause": ("pause", "fill"), "Exit": ("sign-out", "fill"), "Photo": ("image", "bold"), "Bolt": ("lightning", "fill"),
}
# Celles qu'Android dessine lui-même : widgets, notifications, raccourcis.
SYSTEME = ["Search", "Swap", "Clock", "Refresh", "Home", "Work", "StarFill", "Pin", "Walk", "Train", "Subway", "Tram", "Bus", "Warn", "Ok", "Stop", "Works", "Info", "Settings", "Route", "Flag", "Close", "Here", "Plus", "Alarm", "Map", "Spark", "Left", "Right", "Ahead", "Voice", "Offline", "PulseFill", "Screen", "Bell", "Next", "Mic", "Leaf", "Check", "VoiceOff"]

source = sys.argv[1]
def trace(nom, graisse):
    svg = open(os.path.join(source, graisse, nom + ("" if graisse == "regular" else "-" + graisse) + ".svg"), encoding="utf-8").read()
    return " ".join(re.findall(r'<path[^>]* d="([^"]+)"', svg)) or " ".join(re.findall(r'<path d="([^"]+)"', svg))

with open(KIT, "w", encoding="utf-8") as f:
    f.write("// SPDX-License-Identifier: MIT\n// Écrit par tools/icones.py à partir de Phosphor Icons (MIT). Ne pas modifier à la main.\npackage io.github.joynix28.idfmium.ui.kit\n\nimport androidx.compose.ui.graphics.Color\nimport androidx.compose.ui.graphics.SolidColor\nimport androidx.compose.ui.graphics.vector.ImageVector\nimport androidx.compose.ui.graphics.vector.addPathNodes\nimport androidx.compose.ui.unit.dp\n\n")
    f.write('private fun ic(d: String): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 256f, viewportHeight = 256f).addPath(addPathNodes(d), fill = SolidColor(Color.Black)).build()\n\nobject Ic {\n')
    for n, (i, g) in ICONES.items(): f.write(f'    val {n} by lazy {{ ic("{trace(i, g)}") }}\n')
    f.write("}\n")
os.makedirs(DESSINS, exist_ok=True)
for n in SYSTEME:
    i, g = ICONES[n]; nom = "ic_" + re.sub(r"(?<!^)([A-Z])", r"_\1", n).lower()
    open(os.path.join(DESSINS, nom + ".xml"), "w", encoding="utf-8").write(f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="256" android:viewportHeight="256">\n    <path android:fillColor="#FFFFFFFF" android:pathData="{trace(i, g)}"/>\n</vector>\n')
print(len(ICONES), "icônes,", len(SYSTEME), "pour le système")
