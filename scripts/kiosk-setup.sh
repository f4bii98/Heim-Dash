#!/usr/bin/env bash
# Richtet den Kiosk-Modus auf einem per USB verbundenen Tablet ein (siehe docs/KIOSK.md).
#
#   scripts/kiosk-setup.sh                 # HeimDash muss schon installiert sein, sonst wird die Debug-App gebaut
#   scripts/kiosk-setup.sh pfad/zur.apk    # diese APK installieren, falls HeimDash noch fehlt
#
# Ablauf: prüft Konten und Benutzer, wartet, bis sie entfernt sind, trägt HeimDash als
# Device Owner ein und startet es. Danach können die Konten wieder angemeldet werden.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
PKG=de.heimdash
ADMIN="$PKG/.data.KioskAdmin"
APK="${1:-}"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"

ADB="$(command -v adb || echo "$SDK/platform-tools/adb")"
[[ -x "$ADB" ]] || { echo "adb nicht gefunden. Android Studio installieren oder ANDROID_HOME setzen."; exit 1; }

# Genau ein Gerät; bei mehreren entscheidet ANDROID_SERIAL.
devices=$("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }')
if [[ -z "${ANDROID_SERIAL:-}" ]]; then
    count=$(grep -c . <<<"$devices" || true)
    if (( count == 0 )); then
        echo "Kein Tablet gefunden. USB-Debugging einschalten, verbinden und die Freigabe auf dem Tablet bestätigen."
        exit 1
    elif (( count > 1 )); then
        echo "Mehrere Geräte verbunden. Eins wählen mit: ANDROID_SERIAL=<serial> $0"
        echo "$devices"
        exit 1
    fi
fi
shell() { "$ADB" shell "$@" | tr -d '\r'; }
echo "Tablet: $(shell getprop ro.product.manufacturer) $(shell getprop ro.product.model)"

owners=$(shell dumpsys device_policy | grep -A3 "Device Owner" || true)
if [[ "$owners" == *"$PKG"* ]]; then
    echo "HeimDash ist bereits Device Owner – nichts zu tun."
    exit 0
fi

# HeimDash installieren, falls es fehlt.
if [[ "$(shell pm path "$PKG")" != *package:* ]]; then
    if [[ -z "$APK" ]]; then
        echo "HeimDash fehlt – baue die Debug-App …"
        (cd "$ROOT/android" && ./gradlew -q :app:assembleDebug)
        APK="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
    fi
    echo "Installiere $(basename "$APK") …"
    "$ADB" install -r "$APK" >/dev/null
fi

# Ältere Versionen kennen den Kiosk-Modus noch nicht; dpm meldet dann nur irreführend „Not active admin“.
if [[ "$(shell dumpsys package "$PKG")" != *KioskAdmin* ]]; then
    echo "Die installierte HeimDash-Version ($(shell dumpsys package "$PKG" | sed -n 's/^ *versionName=//p' | head -1)) kennt den Kiosk-Modus noch nicht."
    echo "Zuerst HeimDash aktualisieren (Einstellungen → System → Update) und das Skript dann erneut starten."
    exit 1
fi

# Android lehnt den Device Owner ab, solange Konten oder weitere Benutzer da sind.
while true; do
    accounts=$(shell dumpsys account | sed -n 's/^ *Account {name=\(.*\), type=\(.*\)}$/  • \1  (\2)/p' | sort -u)
    users=$(shell pm list users | grep -c "UserInfo{" || true)
    [[ -z "$accounts" ]] && (( users <= 1 )) && break
    echo
    if [[ -n "$accounts" ]]; then
        echo "Diese Konten müssen kurz abgemeldet werden (Einstellungen → Benutzer und Konten):"
        echo "$accounts"
    fi
    if (( users > 1 )); then
        echo "Es gibt $users Benutzer. Weitere Benutzer, Gastmodus und App-Twin/PrivateSpace entfernen:"
        shell pm list users | sed -n 's/.*UserInfo{\([^}]*\)}.*/  • \1/p'
    fi
    read -rp "Danach Enter drücken (Strg+C bricht ab) … "
done

echo
echo "Trage HeimDash als Device Owner ein …"
if ! out=$(shell dpm set-device-owner "$ADMIN" 2>&1) || ! grep -qi success <<<"$out"; then
    echo "Fehlgeschlagen:"
    echo "$out"
    exit 1
fi

shell am start -n "$PKG/.MainActivity" >/dev/null
echo
echo "Fertig. HeimDash läuft jetzt im Kiosk-Modus."
echo "Die Konten (z. B. Google für den Kalender) können jetzt wieder angemeldet werden:"
echo "HeimDash → Einstellungen → System → Kiosk-Modus kurz aus, dann Android-Einstellungen."
