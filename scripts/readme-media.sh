#!/usr/bin/env bash
# Erzeugt alle Bilder und GIFs der README neu – immer aus demselben Ausgangszustand.
#
#   scripts/readme-media.sh            # alles neu aufnehmen
#   scripts/readme-media.sh faces      # nur eine Szene (Name siehe unten)
#
# Ablauf: eigener Emulator "HeimDash_Readme" (2560×1600) wird frisch gebootet (-wipe-data),
# die Debug-App installiert, die Einrichtung übersprungen. Ohne Home-Assistant-Anmeldung zeigt
# HeimDash das Demo-Zuhause – keine privaten Daten. Dein normaler Emulator bleibt unberührt.
# Ändert sich die Oberfläche, nur die Szenen unten anpassen und das Skript erneut starten.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/docs/media"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
AVD=HeimDash_Readme
PORT=5580
SERIAL="emulator-$PORT"
PKG=de.heimdash
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"

adb() { "$SDK/platform-tools/adb" -s "$SERIAL" "$@"; }
command -v ffmpeg >/dev/null || { echo "ffmpeg fehlt (brew install ffmpeg)"; exit 1; }

# Bildschirm 2560×1600; Koordinaten als Anteil der Breite/Höhe, damit sie lesbar bleiben.
W=2560 H=1600
px() { echo "$(( $1 * W / 100 )) $(( $2 * H / 100 ))"; }
now() { perl -MTime::HiRes=time -e 'printf "%.3f", time'; }
# Während einer GIF-Aufnahme wird jede Geste mitprotokolliert, damit der Finger eingeblendet werden kann.
swipe() {
  local t0; t0=$(now)
  adb shell input swipe $(px "$1" "$2") $(px "$3" "$4") "${5:-350}"
  [ -n "${REC_START:-}" ] && echo "$(echo "$t0 - $REC_START" | bc) $(echo "$t0 - $REC_START + ${5:-350}/1000" | bc -l) $1 $2 $3 $4" >> "$OUT/.touches"
  sleep "${6:-1.5}"
}
tap() { adb shell input tap $(px "$1" "$2"); sleep "${3:-1.5}"; }
hold() { adb shell input swipe $(px "$1" "$2") $(px "$1" "$2") 900; sleep 1.5; }

# Screenshot, auf 1600 px Breite verkleinert, damit das Repo schlank bleibt.
shot() {
  adb exec-out screencap -p > "$OUT/.raw.png"
  ffmpeg -loglevel error -y -i "$OUT/.raw.png" -vf scale=1600:-1 "$OUT/$1.png"
  rm "$OUT/.raw.png"; echo "  → docs/media/$1.png"
}

# GIF: Bildschirm aufnehmen, während die übergebenen Schritte laufen.
gif() {
  local name=$1; shift
  adb shell rm -f /sdcard/rec.mp4
  : > "$OUT/.touches"
  adb shell screenrecord --time-limit 20 --size 1280x800 --bit-rate 8000000 /sdcard/rec.mp4 & local rec=$!
  REC_START=$(now)
  sleep 1.5; "$@"; sleep 0.5
  REC_START=
  adb shell pkill -INT screenrecord; wait $rec 2>/dev/null || true; sleep 1
  adb pull -q /sdcard/rec.mp4 "$OUT/.rec.mp4"
  python3 "$ROOT/scripts/touch-overlay.py" "$OUT/.rec.mp4" "$OUT/.touches" "$OUT/$name.gif"
  rm "$OUT/.rec.mp4" "$OUT/.touches"; echo "  → docs/media/$name.gif"
}

# Frischer Start der App auf den Faces.
reset_app() {
  adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 4
}

# App-Raster: Wischen muss in der Lücke zwischen den Kacheln beginnen, sonst fängt eine Kachel die Geste.
open_grid() { swipe 59 96 59 20 500 2.5; }

# ── Szenen ─────────────────────────────────────────────────────────────────────────────
scene_faces() {
  reset_app; shot face-home
  python3 "$ROOT/scripts/tablet-frame.py" "$OUT/face-home.png" "$OUT/face-home-framed.png"; echo "  → docs/media/face-home-framed.png"
  swipe 80 50 20 50; shot face-today
  swipe 80 50 20 50; shot face-clock
}
scene_grid() { reset_app; open_grid; shot app-grid; }
scene_profiles() { reset_app; open_grid; tap 93 10 2.5; shot profiles; }
# TODO: Sobald der Rezept-Builder fertig ist, diese Szene durch ihn ersetzen (README: "Faces anpassen").
scene_edit() { reset_app; hold 26 37; shot face-edit; }
scene_home() { reset_app; open_grid; tap 11 27 2.5; shot home-app; }
gif_faces() { swipe 80 50 20 50 350 1.8; swipe 80 50 20 50 350 1.8; swipe 20 50 80 50 350 1.8; swipe 20 50 80 50 350 1.5; }
scene_gesture_faces() { reset_app; gif gesture-faces gif_faces; }
gif_grid() { swipe 59 96 59 20 500 2.2; swipe 50 20 50 85 400 1.5; }
scene_gesture_grid() { reset_app; gif gesture-grid gif_grid; }
# Eine App aus dem Raster öffnen: Position der Kachel im Raster (Anteil von Breite/Höhe).
app_shot() { reset_app; open_grid; tap "$2" "$3" 3; shot "$1"; }
scene_weather() { app_shot app-weather 79 22; }
scene_worldclock() { app_shot app-worldclock 21 44; }
scene_cameras() { app_shot app-cameras 21 22; }
scene_calendar() { app_shot app-calendar 56 22; }
scene_music() { app_shot app-music 67 22; }
scene_parcels() { app_shot app-parcels 44 85; }
scene_car() { app_shot app-car 56 85; }
# Nicht aufgenommen: Rezepte (die Beispielbilder sind eigene Fotos; erst mit frei nutzbaren Bildern aufnehmen).
SCENES=(faces grid profiles edit home weather worldclock cameras calendar music parcels car gesture_faces gesture_grid)

# ── Emulator vorbereiten ───────────────────────────────────────────────────────────────
ensure_avd() {
  local dir="$HOME/.android/avd/$AVD.avd"
  [ -f "$dir/config.ini" ] && return
  local image; image=$(cd "$SDK" && ls -d system-images/android-*/google_apis*/arm64-v8a 2>/dev/null | sort -V | tail -1)
  [ -n "$image" ] || { echo "Kein Android-System-Image gefunden – in Android Studio eins installieren."; exit 1; }
  mkdir -p "$dir"
  cat > "$dir/config.ini" <<EOF
AvdId=$AVD
avd.ini.displayname=HeimDash README
abi.type=arm64-v8a
hw.cpu.arch=arm64
hw.cpu.ncore=4
hw.ramSize=4096
hw.lcd.width=$W
hw.lcd.height=$H
hw.lcd.density=320
hw.initialOrientation=landscape
hw.gpu.enabled=yes
hw.gpu.mode=host
hw.keyboard=yes
image.sysdir.1=$image/
showDeviceFrame=no
EOF
  printf 'avd.ini.encoding=UTF-8\npath=%s\npath.rel=avd/%s.avd\n' "$dir" "$AVD" > "$HOME/.android/avd/$AVD.ini"
}

boot() {
  if adb get-state >/dev/null 2>&1; then return; fi
  echo "Starte Emulator $AVD …"
  "$SDK/emulator/emulator" -avd $AVD -port $PORT -no-window -no-audio -no-boot-anim -no-snapshot -wipe-data >/dev/null 2>&1 &
  adb wait-for-device
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
}

prepare() {
  echo "Baue und installiere die App …"
  (cd "$ROOT/android" && ./gradlew -q :app:assembleDebug)
  adb install -r -g "$ROOT/android/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
  # Systemhinweise ausblenden, Animationen normal lassen (die GIFs sollen sie zeigen).
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2; adb shell am force-stop $PKG
  # Einrichtung als erledigt markieren (Debug-Build erlaubt run-as).
  local version; version=$(grep -o 'VERSION = [0-9]*' "$ROOT/android/app/src/main/java/de/heimdash/ui/settings/Setup.kt" | grep -o '[0-9]*$')
  printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <int name="setup_version" value="%s" />\n</map>\n' "$version" \
    | adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cat > shared_prefs/setup.xml'"
}

mkdir -p "$OUT"
ensure_avd
boot
prepare
for s in "${@:-${SCENES[@]}}"; do echo "Szene: $s"; "scene_$s"; done
echo "Fertig. Emulator stoppen mit: $SDK/platform-tools/adb -s $SERIAL emu kill"
