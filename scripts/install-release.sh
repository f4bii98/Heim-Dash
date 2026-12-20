#!/usr/bin/env bash
# Baut eine signierte Release-APK lokal mit dem echten Release-Schlüssel und installiert sie per adb.
# Gleiche Signatur wie die GitHub-Releases, daher Update ohne Deinstallation (Daten bleiben erhalten).
#
#   scripts/install-release.sh                # Version = letzter Git-Tag oder installierte, je nachdem was höher ist
#   scripts/install-release.sh 0.4.42         # bestimmte Version
#   scripts/install-release.sh --fast [ver]   # zum Testen: ohne R8-Verkleinerung, deutlich schneller
#
# Geht per Kabel oder drahtlos über „Kabelloses Debugging“ (einmal koppeln: adb pair <IP:Kopplungsport> <Code>).
#
# Schlüssel: ~/HeimDash-Release/ (außerhalb des Repos, nie committen)
#   heimdash-release.jks   Keystore
#   passwort.txt           KEYSTORE_PASSWORD=…  und  KEY_ALIAS=…
#
# Nur ein Build gleichzeitig: Mehrere Sessions im selben Checkout teilen sich den Build-Ordner.
set -euo pipefail

VARIANT=release
if [ "${1:-}" = "--fast" ]; then VARIANT=fastRelease; shift; fi

KEY_DIR="${HEIMDASH_KEY_DIR:-$HOME/HeimDash-Release}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"

# Tablet finden: per Kabel oder im WLAN („Kabelloses Debugging“, einmal mit `adb pair` gekoppelt). Der WLAN-Port
# ändert sich nach jedem Neustart; adb findet ihn über mDNS. Sind Kabel und WLAN beide verbunden, nimmt das Skript
# eines davon, sonst scheitert `adb install` an „more than one device“. ANDROID_SERIAL von außen gewinnt.
pick_device() {
    "$ADB" devices | awk 'NR>1 && $2=="device" {print $1}' | head -1
}
if [ -z "${ANDROID_SERIAL:-}" ]; then
    SERIAL="$(pick_device)"
    if [ -z "$SERIAL" ]; then
        WIFI="$("$ADB" mdns services 2>/dev/null | awk '$2 ~ /_adb-tls-connect/ {print $3}' | head -1)"
        [ -n "$WIFI" ] && "$ADB" connect "$WIFI" >/dev/null 2>&1 || true
        SERIAL="$(pick_device)"
    fi
    if [ -z "$SERIAL" ]; then
        # Rückfall: fester Port 5555 (einmal per Kabel `adb tcpip 5555`). Android schaltet „Kabelloses Debugging“ bei
        # Netzwechsel und Neustart von selbst ab; Port 5555 überlebt den Netzwechsel, nur einen Neustart nicht.
        # Die Tablet-IP kommt aus HEIMDASH_TABLET_IP (z. B. in ~/.zshrc), sie steht bewusst nicht im Repo.
        [ -z "${HEIMDASH_TABLET_IP:-}" ] || "$ADB" connect "$HEIMDASH_TABLET_IP:5555" >/dev/null 2>&1 || true
        SERIAL="$(pick_device)"
    fi
    [ -n "$SERIAL" ] || { echo "Kein Tablet gefunden: Kabel anstecken und einmal \`adb shell settings put global adb_wifi_enabled 1; adb tcpip 5555\` ausführen (Android schaltet das drahtlose Debugging nach Neustart/Netzwechsel ab)" >&2; exit 1; }
    export ANDROID_SERIAL="$SERIAL"
fi
echo "Tablet: $ANDROID_SERIAL"

value() { grep -E "^$1=" "$KEY_DIR/passwort.txt" | head -1 | cut -d= -f2- | tr -d '\r"'; }

export KEYSTORE_FILE="$KEY_DIR/heimdash-release.jks"
export KEYSTORE_PASSWORD="$(value KEYSTORE_PASSWORD)"
export KEY_ALIAS="$(value KEY_ALIAS)"
[ -f "$KEYSTORE_FILE" ] && [ -n "$KEYSTORE_PASSWORD" ] && [ -n "$KEY_ALIAS" ] || { echo "Schlüssel in $KEY_DIR unvollständig" >&2; exit 1; }

# Android lehnt kleinere Versionen ab. Ohne Angabe also nie unter die installierte Version gehen.
if [ -z "${1:-}" ]; then
    TAG="$(git -C "$ROOT" describe --tags --abbrev=0 | sed 's/^v//')"
    INSTALLED="$("$ADB" shell dumpsys package de.heimdash 2>/dev/null | grep -m1 versionName | sed 's/.*versionName=//; s/-.*//' | tr -d '\r' || true)"
    VERSION="$(printf '%s\n%s\n' "$TAG" "$INSTALLED" | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)"
else
    VERSION="$1"
fi
export RELEASE_VERSION="$VERSION"
echo "Baue HeimDash $VERSION ($VARIANT, signiert) …"

cd "$ROOT/android"
TASK=":app:assemble$(printf '%s' "${VARIANT:0:1}" | tr a-z A-Z)${VARIANT:1}"
./gradlew --quiet "$TASK"

APK="$ROOT/android/app/build/outputs/apk/$VARIANT/app-$VARIANT.apk"
echo "Installiere $APK …"
"$ADB" install -r "$APK"
# Gleich vorab kompilieren: Android tut das sonst nur, wenn das Gerät ruht, und das Wand-Tablet ruht nie. Bis dahin lief
# die App im Interpreter bzw. JIT, und die ersten Male Öffnen ruckelten stärker (gemessen: p90 81 statt 61 ms).
echo "Kompiliere vorab …"
"$ADB" shell cmd package compile -m speed -f de.heimdash >/dev/null || echo "Vorab-Kompilieren fehlgeschlagen, läuft trotzdem" >&2
"$ADB" shell am start -n de.heimdash/.MainActivity >/dev/null 2>&1 || true
"$ADB" shell dumpsys package de.heimdash | grep -m1 versionName
