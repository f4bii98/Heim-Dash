# Ballast abschalten

Ein Tablet bringt viele Hersteller-Apps mit: Spiele-Center, App-Shop, Cloud, Teilen und Spiegeln, Stift-Dienste und vorinstallierte Fremd-Apps. Viele davon laufen ständig im Hintergrund. An der Wand mit HeimDash braucht man sie nicht.

Das Skript `scripts/debloat.sh` schaltet sie ab. Danach hat das Tablet mehr freien Speicher, startet schneller und wacht im Hintergrund seltener auf.

- **Sicher:** Nichts wird gelöscht. Die Apps sind nur abgeschaltet (`pm disable-user`), ihre Daten bleiben.
- **Rückgängig:** `scripts/debloat.sh --restore` schaltet alles wieder ein. Ein Werksreset tut das auch.
- **Ohne Eingriff ins System:** Kein Root, kein entsperrter Bootloader, kein Flashen.

Beispiel Honor Pad (ELN2-W29, MagicOS, Android 16): 60 Apps abgeschaltet, rund 660 MB mehr freier Speicher (2,2 → 2,9 GB). Nach einem Neustart ist HeimDash nach 54 Sekunden zu sehen.

## So geht's

Du brauchst einen Rechner mit `adb` (kommt mit Android Studio oder den [Platform Tools](https://developer.android.com/tools/releases/platform-tools)) und ein USB-Kabel.

1. Auf dem Tablet **Entwickleroptionen** und **USB-Debugging** einschalten (*Einstellungen → Über das Tablet → 7× auf die Build-Nummer tippen*, dann *System → Entwickleroptionen*).
2. Tablet per USB verbinden und die Freigabe auf dem Tablet bestätigen.
3. Probelauf. Er ändert nichts und zeigt nur, was abgeschaltet würde:

   ```bash
   scripts/debloat.sh
   ```

4. Abschalten und neu starten:

   ```bash
   scripts/debloat.sh --apply
   adb reboot
   ```

5. Nach dem Neustart kurz prüfen: HeimDash kommt nach vorne, Sprache funktioniert, die Kamera erkennt Personen.

Alles zurück:

```bash
scripts/debloat.sh --restore
```

Eine einzelne App wieder einschalten:

```bash
adb shell pm enable --user 0 <paketname>
```

## Was abgeschaltet wird und was nicht

Die Liste steht oben in `scripts/debloat.sh`, nach Gruppen sortiert. Das Skript fasst nur Pakete an, die auf dem Tablet auch installiert sind. Auf anderen Geräten passiert also nichts Falsches, es passiert nur weniger.

**Bleibt bewusst an**, weil HeimDash oder das System es braucht:

| Paket | Wozu |
| --- | --- |
| `com.google.android.tts` | Sprachausgabe und Spracherkennung |
| `com.google.android.googlequicksearchbox` | Spracherkennung (Rückfall) |
| `com.google.android.gms`, `com.android.vending` | Kalender-Sync, WebView- und Sicherheits-Updates |
| `com.google.android.inputmethod.latin` | Tastatur |
| Kamera-Dienste (`*camera.provider*`, `com.hihonor.cameraextension`) | Anwesenheits- und Gesichtserkennung |
| `com.hihonor.systemmanager`, `iaware`, `powergenie`, `systemserver` | Systemdienste von MagicOS. Abschalten kann Bootschleifen auslösen. |
| `com.hihonor.android.launcher` | Rückfall-Startbildschirm, wenn der Kiosk aus ist |
| Einrichtungsassistent, Dateimanager, Bluetooth, Wecker | Werksreset, Bildauswahl, Lautsprecher, Alarme |

Nutzt du eine der vorinstallierten Fremd-Apps (Facebook, TikTok, Booking, WPS) selbst, nimm sie vor `--apply` aus der Liste.

## Andere Tablets (Samsung, Lenovo, Xiaomi …)

Die Liste ist auf Honor zugeschnitten. Für andere Hersteller ergänzt man im Skript einen eigenen Block mit deren Paketnamen. Die installierten Pakete zeigt:

```bash
adb shell pm list packages -e | sort
```

Welche davon gerade Speicher belegen:

```bash
adb shell dumpsys meminfo | sed -n '/Total PSS by process/,/Total PSS by OOM/p'
```

Faustregel: Abschalten, was nach App aussieht (Shop, Spiele, Themen, Cloud, Tipps, Teilen). Anlassen, was nach System aussieht (`systemui`, `settings`, `phone`, `bluetooth`, Energie, Sicherheit, Launcher, Einrichtung). Im Zweifel anlassen.

## Maximale Leistung

Ein Wand-Tablet hängt dauerhaft am Strom, Energiesparen ist also nicht nötig. Was wirklich hilft und was nicht:

| Maßnahme | Bringt es was? |
| --- | --- |
| Ballast abschalten (oben) | **Ja.** Mehr freier Speicher, weniger Hintergrundarbeit. |
| HeimDash vorkompilieren: `adb shell cmd package compile -m speed -f de.heimdash` | **Ja.** Schnellerer Start und weniger Ruckler. `scripts/install-release.sh` macht das schon automatisch. Nach einem Update über die App einmal wiederholen. |
| Honor-Leistungsmodus (*Einstellungen → Akku → Leistungsmodus*) | **Etwas.** Höhere Taktraten. Geht nur in den Einstellungen, nicht per adb. Im Kiosk-Modus: HeimDash → *Einstellungen → System → Zu Android wechseln*. |
| 90/120 Hz statt 60 Hz | **Nein.** Gemessen (Honor Pad, je 12 Wischgesten): gleich viele Ruckler wie bei 60 Hz. |
| `cmd power set-fixed-performance-mode-enabled true` | **Nein, eher schlechter.** Hält die Takte auf einem Dauerniveau *unter* dem Maximum (gedacht für Benchmarks) und gilt nur bis zum Neustart. |

Ruckler selbst messen:

```bash
adb shell dumpsys gfxinfo de.heimdash reset
# ein paar Mal auf dem Tablet wischen
adb shell dumpsys gfxinfo de.heimdash | grep -E "Janky|percentile|Slow UI"
```

## Für KI-Agenten

Hilft ein KI-Agent (Claude Code, Codex, Cursor …) beim Einrichten, gelten diese Regeln:

1. **Erst schauen, dann ändern.** Immer zuerst `scripts/debloat.sh` ohne Option ausführen und das Ergebnis dem Menschen zeigen. `--apply` erst nach seinem ausdrücklichen Ja.
2. **Nur abschalten, nie deinstallieren.** Kein `pm uninstall`, kein `adb uninstall`. Auch HeimDash selbst nie deinstallieren: Dabei gehen App-Daten und die Kiosk-Rechte verloren.
3. **Abhängigkeiten von HeimDash prüfen,** bevor ein Paket neu in die Liste kommt. HeimDash nutzt `TextToSpeech`, `SpeechRecognizer`, CameraX und den Kalender-Provider. Der Dienst dahinter muss an bleiben:

   ```bash
   adb shell settings get secure voice_recognition_service
   adb shell settings get secure tts_default_synth
   ```

4. **Nach `--apply` neu starten und prüfen:**

   ```bash
   adb reboot
   adb wait-for-device
   until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done
   adb shell dumpsys activity activities | grep topResumedActivity   # muss de.heimdash zeigen
   adb logcat -d -b crash | tail -20                                 # sollte leer sein
   adb shell cat /proc/meminfo | grep MemAvailable
   ```

5. **Bei Problemen** sofort `scripts/debloat.sh --restore` ausführen und neu starten, statt einzelne Pakete zu raten.
6. **Neue Gerätelisten** als eigenen, kommentierten Block in `PACKAGES` ergänzen, mit Gerät und MagicOS-/Android-Version im Kommentar. Dazu diese Seite um eine Zeile ergänzen.

Hängt das Tablet in einer Bootschleife, was mit dieser Liste bisher nicht passiert ist: Über den Recovery-Modus (Ein/Aus + Lauter beim Start) einen Werksreset machen. Danach ist alles wieder im Auslieferungszustand, auch der Kiosk-Modus muss dann neu eingerichtet werden.
