#!/usr/bin/env bash
# Logs von HeimDash auf dem Tablet lesen – per WLAN oder per USB.
#
#   scripts/tablet-logs.sh                 letzte 2000 Zeilen
#   scripts/tablet-logs.sh stream          live mitlesen (Strg+C beendet)
#   scripts/tablet-logs.sh stream WakeWord live, nur Zeilen mit „WakeWord“
#   scripts/tablet-logs.sh crashes         festgehaltene Abstürze
#   scripts/tablet-logs.sh info            Version, Gerät, Einstellungen
#   scripts/tablet-logs.sh pull            alles nach scripts/out/tablet-<Zeit>.log
#   scripts/tablet-logs.sh clear           Logs auf dem Tablet löschen
#
# Das Tablet wird so gefunden:
#   1. HEIMDASH_TABLET=192.168.1.42 (oder mit :Port)
#   2. per mDNS (_heimdash._tcp, macOS: dns-sd, Linux: avahi-browse)
#   3. per USB: adb forward auf localhost
# Voraussetzung auf dem Tablet: Einstellungen → System → Entwicklung → „Logs im WLAN freigeben“
# Per WLAN braucht der Server den Schlüssel aus der dort angezeigten Adresse (…/?k=SCHLÜSSEL):
#   HEIMDASH_LOG_KEY=SCHLÜSSEL scripts/tablet-logs.sh   (per USB/adb geht es ohne)
# (in Debug-Builds schon an). Ohne Freigabe, aber mit USB: `scripts/tablet-logs.sh adb` liest logcat direkt.
set -euo pipefail

PORT=8765
cmd="${1:-tail}"
arg="${2:-}"

find_mdns() {
  if command -v dns-sd >/dev/null 2>&1; then
    # dns-sd läuft endlos; nach kurzer Zeit abbrechen und den ersten Treffer auflösen.
    local name
    name=$( (dns-sd -B _heimdash._tcp local. & sleep 2; kill $! 2>/dev/null) | awk '/Add/ {for (i=7; i<=NF; i++) printf "%s%s", $i, (i<NF?" ":""); print ""; exit}')
    [ -n "$name" ] || return 1
    local host
    host=$( (dns-sd -L "$name" _heimdash._tcp local. & sleep 2; kill $! 2>/dev/null) | awk '/can be reached at/ {print $(NF-3); exit}' | sed 's/:[0-9]*$//; s/\.$//')
    [ -n "$host" ] || return 1
    echo "$host:$PORT"
  elif command -v avahi-browse >/dev/null 2>&1; then
    avahi-browse -rtp _heimdash._tcp 2>/dev/null | awk -F';' '$1=="=" && $3=="IPv4" {print $8":"$9; exit}'
  else
    return 1
  fi
}

find_adb() {
  command -v adb >/dev/null 2>&1 || return 1
  adb get-state >/dev/null 2>&1 || return 1
  adb forward tcp:$PORT tcp:$PORT >/dev/null
  echo "localhost:$PORT"
}

if [ "$cmd" = "adb" ]; then
  pid=$(adb shell pidof de.heimdash | tr -d '\r')
  [ -n "$pid" ] || { echo "HeimDash läuft nicht auf dem Tablet." >&2; exit 1; }
  exec adb logcat -v threadtime --pid="$pid"
fi

target="${HEIMDASH_TABLET:-}"
if [ -n "$target" ] && [[ "$target" != *:* ]]; then target="$target:$PORT"; fi
[ -n "$target" ] || target=$(find_mdns || true)
[ -n "$target" ] || target=$(find_adb || true)
if [ -z "$target" ]; then
  echo "Tablet nicht gefunden. HEIMDASH_TABLET=<IP> setzen, per USB verbinden oder die Freigabe prüfen." >&2
  exit 1
fi
base="http://$target"
echo "→ $base" >&2
key="${HEIMDASH_LOG_KEY:-}"
k="k=$key"

case "$cmd" in
  tail) curl -fsS "$base/logs?lines=${arg:-2000}&$k" ;;
  stream)
    if [ -n "$arg" ]; then curl -fsSN "$base/stream?grep=$(printf %s "$arg" | jq -sRr @uri 2>/dev/null || printf %s "$arg")&$k"
    else curl -fsSN "$base/stream?$k"; fi ;;
  crashes) curl -fsS "$base/crashes?$k" ;;
  info) curl -fsS "$base/info?$k" ;;
  clear) curl -fsS -X POST "$base/clear?$k" ;;
  pull)
    out="$(dirname "$0")/out"
    mkdir -p "$out"
    file="$out/tablet-$(date +%Y%m%d-%H%M%S).log"
    { curl -fsS "$base/info?$k"; echo; curl -fsS "$base/crashes?$k"; echo; curl -fsS "$base/logs/all?$k"; } > "$file"
    echo "$file" ;;
  *) sed -n '2,19p' "$0"; exit 1 ;;
esac
