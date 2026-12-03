# Entwicklung auf dem Mac

Für die Entwicklung braucht man kein Tablet. Es gibt drei Wege, die App live zu sehen – vom schnellsten zum realistischsten.

## Einrichtung (einmalig)

```bash
brew install --cask android-studio
```

Android Studio starten und den Einrichtungsassistenten durchlaufen (installiert SDK, Emulator, `adb`). Für Apple-Silicon-Macs lädt er automatisch die passenden ARM-Systemabbilder.

Optional, um ein echtes Tablet auf dem Mac zu spiegeln:

```bash
brew install scrcpy
```

## Projekt öffnen

In Android Studio *File → Open* und den Ordner `HeimDash` wählen. Oben in der Geräteauswahl „HeimDash Tablet 12 Zoll“ wählen (2560 × 1600, 320 dpi, quer) und auf ▶ klicken.

Ohne Android Studio, aus dem Terminal:

```bash
~/Library/Android/sdk/emulator/emulator -avd HomeDash_Tablet &
cd android && ./gradlew :app:installDebug
```

Bedienung der Demo: Uhr-Face → nach links wischen für das Home-Face, nach oben wischen für das App-Raster. In *Home* tippen schaltet, langes Tippen öffnet den Regler.

## 1. Compose-Vorschau – sofort beim Tippen

Android Studio zeigt neben dem Code eine Vorschau der Oberfläche. Mit **Live Edit** aktualisiert sie sich beim Tippen, ohne neu zu bauen. Jede Ansicht bekommt Previews für die Bildschirmklassen aus [DESIGN.md](DESIGN.md) (kompakt, mittel, groß, sehr groß) sowie hell/dunkel. Im **Interactive Mode** lassen sich Tippen, Wischen und Animationen direkt in der Vorschau ausprobieren.

Gut für: Layout, Farben, Abstände, einzelne Animationen.

## 2. Emulator – die ganze App als virtuelles Tablet

Im Device Manager ein Tablet-Profil anlegen, z. B. „Pixel Tablet“ oder ein eigenes mit 2000 × 1200 und der Pixeldichte des Ziel-Tablets. Die App läuft dort komplett, inklusive Verbindung zu Home Assistant im Heimnetz. Live Edit funktioniert auch hier: Code ändern, die laufende App aktualisiert sich.

Gut für: Navigation, Gesten, Verbindung zu Home Assistant, Kiosk-Logik.

Grenzen: Der Emulator ist bei Blur und Animationen nicht repräsentativ für das echte Gerät, und das Mikrofon funktioniert nur eingeschränkt.

## 3. Echtes Tablet – kabellos gespiegelt

Auf dem Tablet: Entwickleroptionen aktivieren → **Kabelloses Debugging** einschalten. In Android Studio unter „Pair Devices Using Wi-Fi“ koppeln. Danach installiert jeder Klick auf *Run* die App direkt aufs Tablet.

Mit `scrcpy` erscheint der Tablet-Bildschirm als Fenster auf dem Mac und lässt sich mit Maus und Tastatur bedienen.

Gut für: echte Flüssigkeit (120 Hz), Blur-Leistung, Mikrofon und Wakeword, MagicOS-Eigenheiten.

## Empfohlener Ablauf

1. Gestaltung in der Compose-Vorschau
2. Abläufe im Emulator
3. Regelmäßig auf dem echten Tablet prüfen, vor allem Animationen und Sprache

## Logs vom Tablet lesen

HeimDash schreibt sein Logcat immer mit (`filesDir/logs/`, rotierend, höchstens etwa 12 MB) und hält Abstürze als eigene Datei fest (`data/DevLog.kt`). In **Debug-Builds** sind die Logs zusätzlich im WLAN freigegeben; in Release-Builds unter *Einstellungen → Entwickler → „Logs im WLAN freigeben“* (dort auch Testlabor, Vorschau der Live-Aktivitäten und Weihnachtsbesuch auf Knopfdruck). Dort steht auch die Adresse samt Schlüssel, etwa `http://192.168.1.42:8765/?k=…`.

Vom Mac aus (im selben WLAN):

```bash
scripts/tablet-logs.sh                 # letzte 2000 Zeilen
scripts/tablet-logs.sh stream          # live mitlesen
scripts/tablet-logs.sh stream WakeWord # live, nur Wakeword-Zeilen (Treffer und Beinahe-Treffer)
scripts/tablet-logs.sh crashes         # Abstürze
scripts/tablet-logs.sh pull            # alles nach scripts/out/
```

Per WLAN braucht jede Anfrage den Schlüssel `k=…` aus der angezeigten Adresse. Das Skript liest ihn aus `HEIMDASH_LOG_KEY`:

```bash
HEIMDASH_LOG_KEY=<schlüssel> scripts/tablet-logs.sh stream
```

Das Skript findet das Tablet über `HEIMDASH_TABLET=<IP>`, per mDNS (`_heimdash._tcp`) oder – mit USB-Kabel – über `adb forward`. Über `adb forward` (Loopback) geht es ohne Schlüssel. Mit Kabel geht auch `scripts/tablet-logs.sh adb` (liest logcat direkt, ohne Freigabe). Ohne Skript reicht ein Browser oder `curl "http://<tablet>:8765/logs?k=<schlüssel>"`.

Ohne passenden Schlüssel antwortet der Server mit 403. Die Logs können gesprochene Befehle enthalten; deshalb ist er in Release-Builds trotzdem aus, bis man ihn einschaltet, und die Adresse mit Schlüssel gehört nicht in Issues.

## Release-Version direkt aufs Tablet (lokal signiert)

Auf dem Tablet läuft die Release-Version, signiert mit dem Release-Schlüssel. Der liegt auf dem Mac **außerhalb des Repos** unter `~/HeimDash-Release/` (`heimdash-release.jks`, dazu `passwort.txt` mit `KEYSTORE_PASSWORD=…` und `KEY_ALIAS=…`; dieselben Werte stehen als Secrets im Release-Workflow). Nie ins Repo kopieren.

Tablet per USB (oder kabellosem Debugging) verbinden, dann:

```bash
scripts/install-release.sh          # Version: letzter Tag oder installierte, je nachdem was höher ist
scripts/install-release.sh 0.4.42   # bestimmte Version
scripts/install-release.sh --fast   # zum Testen: Variante fastRelease ohne R8, deutlich schneller
```

Das Skript baut `assembleRelease` mit diesem Schlüssel und installiert per `adb install -r`: gleiche Signatur wie die GitHub-Releases, also ein normales Update ohne Datenverlust. Die Version sollte nicht kleiner sein als die installierte, sonst lehnt Android ab. Ein offizielles Release (Tag `vX.Y.Z` auf `main`, siehe `.github/workflows/release.yml`) ist dafür nicht nötig.

## Entwicklungs-APK aus GitHub

Jeder Push auf einen Branch außer `main` baut per GitHub Actions („Dev-Build“) eine Debug-APK und führt die Unit-Tests aus. Die APK liegt am Lauf unter *Artifacts → HeimDash-dev*. Sie ist mit dem Debug-Schlüssel des Runners signiert; über eine Version aus Android Studio oder ein Release lässt sie sich deshalb nur nach einer Deinstallation installieren.
