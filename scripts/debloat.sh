#!/usr/bin/env bash
# Schaltet Honor-/Google-Apps ab, die ein Wand-Tablet mit HeimDash nicht braucht.
# Weniger Prozesse heißt: mehr freier Speicher, schnellerer Start, weniger Aufwachen im Hintergrund.
#
#   scripts/debloat.sh             # Probelauf: zeigt nur, was abgeschaltet würde
#   scripts/debloat.sh --apply     # abschalten (pm disable-user, kein Root, nichts wird gelöscht)
#   scripts/debloat.sh --restore   # alles aus der Liste wieder einschalten
#
# Anleitung, andere Hersteller und Regeln für KI-Agenten: docs/DEBLOAT.md
#
# Bewusst NICHT in der Liste, weil HeimDash oder das System sie braucht:
#   Google TTS + Google-App (Sprachausgabe/-erkennung), Play Store + GMS (WebView-Updates, Kalender-Sync),
#   Gboard (Tastatur), Kamera-HAL/-Erweiterung (Anwesenheit), Honor-Systemmanager/iaware/powergenie
#   (Abschalten kann auf MagicOS Bootschleifen auslösen), Honor-Launcher (Rückfall, falls der Kiosk aus ist),
#   Einrichtungsassistent, Dateimanager (Bildauswahl), Bluetooth, Wecker.
set -euo pipefail

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$(command -v adb || echo "$SDK/platform-tools/adb")"
[[ -x "$ADB" ]] || { echo "adb nicht gefunden."; exit 1; }

MODE="${1:-}"
case "$MODE" in ""|--apply|--restore) ;; *) echo "Unbekannte Option: $MODE"; exit 1 ;; esac

PACKAGES=(
    # Spiele, Shop, Themen, Tipps
    com.hihonor.gamecenter
    com.hihonor.gameassistant
    com.hihonor.game.kitserver
    com.hihonor.appmarket
    com.hihonor.android.thememanager
    com.hihonor.wallpapereditor
    com.hihonor.magazine
    com.hihonor.tips
    com.hihonor.android.upgradeguide
    com.hihonor.autoinstallapkfrommcc
    android.autoinstalls.config.honor.device
    # Honor-Apps, die HeimDash ersetzt oder die an der Wand keiner öffnet
    com.hihonor.email
    com.hihonor.notepad
    com.hihonor.calculator
    com.hihonor.calendar
    com.hihonor.contacts
    com.hihonor.contacts.sync
    com.hihonor.hnmusicplayer
    com.hihonor.hnvideoplayer
    com.hihonor.videoeditor
    com.hihonor.soundrecorder
    com.hihonor.screenrecorder
    com.hihonor.hnoffice
    com.hihonor.hnofficelauncher
    com.hihonor.android.totemweather
    com.hihonor.browserhomepage
    com.hihonor.search
    com.hihonor.searchservice
    com.hihonor.assistant
    com.hihonor.magicvoice
    com.hihonor.lens
    com.hihonor.smartshot
    com.hihonor.HnMultiScreenShot
    com.hihonor.fitness.healthservice
    com.hihonor.phoneservice
    com.hihonor.detectrepair
    # Konto, Cloud, Backup, Push
    com.hihonor.hncloud
    com.hihonor.koBackup
    com.hihonor.android.clone
    com.hihonor.android.pushagent
    com.hihonor.systemappsupdater
    # Geräteübergreifendes (Teilen, Spiegeln, PC, Stift)
    com.hihonor.airlink
    com.hihonor.android.instantshare
    com.hihonor.android.mirrorshare
    com.hihonor.android.wfdft
    com.hihonor.handoff
    com.hihonor.synergy
    com.hihonor.pcassistant
    com.hihonor.crossdeviceserviceshare
    com.hihonor.associateassistant
    com.hihonor.hnbluetoothpencilmanager
    com.hihonor.stylus.floatmenu
    com.hihonor.featurelayer.sharedfeature.stylus
    com.hihonor.globalwrite
    com.hihonor.android.FloatTasks
    com.hihonor.hndockbar
    # Vorinstallierte Fremd-Apps
    com.facebook.katana
    com.zhiliaoapp.musically
    com.booking
    cn.wps.moffice_eng
)

shell() { "$ADB" shell "$@" | tr -d '\r'; }
echo "Tablet: $(shell getprop ro.product.manufacturer) $(shell getprop ro.product.model)"

installed=$(shell pm list packages | sed 's/^package://')
enabled=$(shell pm list packages -e | sed 's/^package://')
before=$(shell cat /proc/meminfo | awk '/MemAvailable/ { print int($2/1024) }')

changed=0; failed=0
for pkg in "${PACKAGES[@]}"; do
    grep -qx "$pkg" <<<"$installed" || continue
    is_on=0; grep -qx "$pkg" <<<"$enabled" && is_on=1
    case "$MODE" in
        "")
            (( is_on )) && { echo "  würde abschalten: $pkg"; changed=$((changed + 1)); } ;;
        --apply)
            (( is_on )) || continue
            if out=$(shell pm disable-user --user 0 "$pkg" 2>&1) && [[ "$out" == *disabled* ]]; then
                echo "  aus: $pkg"; changed=$((changed + 1))
            else
                echo "  abgelehnt: $pkg ($out)"; failed=$((failed + 1))
            fi ;;
        --restore)
            (( is_on )) && continue
            if out=$(shell pm enable --user 0 "$pkg" 2>&1) && [[ "$out" == *enabled* ]]; then
                echo "  an: $pkg"; changed=$((changed + 1))
            else
                echo "  fehlgeschlagen: $pkg ($out)"; failed=$((failed + 1))
            fi ;;
    esac
done

echo
case "$MODE" in
    "") echo "$changed Apps würden abgeschaltet. Mit --apply ausführen." ;;
    --apply)
        echo "$changed abgeschaltet, $failed abgelehnt. Freier Speicher vorher: ${before} MB."
        echo "Für einen sauberen Vergleich neu starten: adb reboot" ;;
    --restore) echo "$changed wieder eingeschaltet, $failed fehlgeschlagen." ;;
esac
