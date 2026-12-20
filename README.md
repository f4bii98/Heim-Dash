<div align="center">

<img src="docs/media/face-home-framed.png" alt="HeimDash auf einem Tablet: Thermostat, Uhr, Wetter, Kamera und Gerätekacheln im Glas-Look" width="880">

# HeimDash

### Dein Android-Tablet als Smart-Home-Zentrale.

Licht, Heizung, Kameras, Musik, Termine und eine KI, die zuhört.<br>
Auf einen Blick, mit einem Tippen oder einem Wort.

<br>

<a href="https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk"><img src="https://img.shields.io/badge/APK%20herunterladen-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="APK herunterladen"></a>

![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Home Assistant](https://img.shields.io/badge/Home%20Assistant-kompatibel-18BCF2?logo=homeassistant&logoColor=white)
![Lizenz](https://img.shields.io/badge/Lizenz-GPLv3-blue)
![Status](https://img.shields.io/badge/Status-Alpha-orange)

[Loslegen](#loslegen) · [Funktionen](#funktionen) · [Bedienung](#bedienung) · [Dokumentation](#dokumentation)

</div>

<br>

## Auf einen Blick

HeimDash ist eine **native Android-App** für das Tablet an der Wand, in der Küche oder auf dem Sideboard. Keine Webseite im Browser, sondern große, ruhige Bedienelemente in Glas-Optik. **Home Assistant bleibt das Gehirn**, HeimDash ist die schöne Fernbedienung dazu.

<table>
  <tr>
    <td width="33%" valign="top"><h3>🏠 Steuern</h3>Licht, Heizung, Rollläden, Schlösser, Alarmanlage, Saugroboter, Kameras. Live aus Home Assistant.</td>
    <td width="33%" valign="top"><h3>🎙️ Sprechen</h3>„Hey Jarvis, Heizung auf 22 Grad.“ Wakeword auf dem Tablet, Antworten von Claude, OpenAI oder Ollama.</td>
    <td width="33%" valign="top"><h3>🖼️ Ansehen</h3>Faces mit Uhr, Kalender, Fotos und Wetter. Gesicht und Stimme wählen das passende Profil.</td>
  </tr>
</table>

Du hast **kein Home Assistant**? HeimDash startet dann mit einem Demo-Zuhause, damit du alles ausprobieren kannst.

<br>

## Funktionen

<table>
  <tr>
    <td width="33%"><img src="docs/media/face-today.png" alt="Face mit Datum, Uhr und Wetter"></td>
    <td width="33%"><img src="docs/media/home-app.png" alt="Räume und Geräte"></td>
    <td width="33%"><img src="docs/media/app-grid.png" alt="App-Raster mit Widgets"></td>
  </tr>
  <tr>
    <td align="center"><b>Faces</b><br><sub>Der schnelle Blick: Datum, Uhr, Wetter</sub></td>
    <td align="center"><b>Dein Zuhause</b><br><sub>Räume, Geräte, Szenen</sub></td>
    <td align="center"><b>Apps &amp; Widgets</b><br><sub>Lieblings-Apps im Raster</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/app-cameras.png" alt="Kameras"></td>
    <td><img src="docs/media/app-music.png" alt="Musik"></td>
    <td><img src="docs/media/app-calendar.png" alt="Kalender"></td>
  </tr>
  <tr>
    <td align="center"><b>Kameras &amp; Türklingel</b><br><sub>Als Kachel und im Vollbild</sub></td>
    <td align="center"><b>Musik</b><br><sub>YouTube Music, Spotify, Music Assistant</sub></td>
    <td align="center"><b>Kalender</b><br><sub>Google, Android, geteilte Apple-Kalender</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/app-weather.png" alt="Wetter"></td>
    <td><img src="docs/media/app-car.png" alt="Auto"></td>
    <td><img src="docs/media/app-parcels.png" alt="Pakete"></td>
  </tr>
  <tr>
    <td align="center"><b>Wetter</b><br><sub>Stunden, 10 Tage, Sonne und UV</sub></td>
    <td align="center"><b>Auto</b><br><sub>Tank, Akku, Reichweite, Spritpreise</sub></td>
    <td align="center"><b>Pakete</b><br><sub>Was heute kommt, mit Zustellfenster</sub></td>
  </tr>
</table>

<br>

### 🟢 Live-Aktivitäten

Heimweg, Müllabfuhr, Waschmaschine: Was gerade läuft, hängt als Lasche oben am Bildschirmrand. Im Ruhezustand groß und von weitem lesbar, beim Bedienen schmal. Antippen klappt sie auf. Du musst dafür nichts installieren, ein Home-Assistant-Event genügt.

<table>
  <tr>
    <td width="50%"><img src="docs/media/live-tab-expanded.png" alt="Aufgeklappte Lasche: Auf dem Heimweg mit Timeline und Ankunftszeit"></td>
    <td width="50%"><img src="docs/media/live-tab-waste.png" alt="Aufgeklappte Lasche: Müllabfuhr mit zwei Tonnen mit Gesicht"></td>
  </tr>
  <tr>
    <td align="center"><sub>Heimweg mit Timeline</sub></td>
    <td align="center"><sub>Müll-Erinnerung aus dem Abfallkalender</sub></td>
  </tr>
</table>

→ [Live-Aktivitäten einrichten](docs/live-activities.md)

<br>

### 🎙️ Eine KI, die zuhört

Ein Wakeword genügt, direkt auf dem Tablet und ohne Cloud. Die Antwort wird schon gesprochen, während sie noch entsteht.

- **Zuhause steuern**, Timer und Wecker stellen, Termine anlegen, Websuche
- **Einkaufsliste per Zuruf:** „Setz Milch auf die Einkaufsliste.“ Landet in Home Assistant, auf Wunsch auch in den Apple-Erinnerungen
- **Rezepte** mit Kochmodus, Timern und Zeitplan
- **Erkennt, wer spricht:** Gesicht und Stimme, alles lokal auf dem Tablet
- **Offline oder als Home-Assistant-Satellit:** Erkennung mit Kroko, Stimme mit Piper

→ [Sprachsteuerung](docs/ASSISTANT-CONTROLS.md) · [Sprachmodi](docs/VOICE-MODES.md) · [Satellit](docs/SATELLITE.md) · [Gesichtserkennung](docs/FACE-IDENTITY.md) · [Rezepte](docs/RECIPES.md)

<br>

### 🎄 Und mit Gefühl

<p align="center">
  <img src="docs/media/christmas.gif" alt="Animation: Der Weihnachtsmann fliegt mit Rentierschlitten über die verschneite Startansicht" width="720"><br>
  <sub>Von Advent bis Heilige Drei Könige: Schnee auf den Kacheln, Lichterkette und Besuch vom Weihnachtsmann</sub>
</p>

Dazu eine **Foto-Uhr**, die ausblendet, sobald jemand näher kommt, und ein **Kiosk-Modus**, in dem das Tablet ganz HeimDash gehört.

<br>

## Bedienung

<table>
  <tr>
    <td width="50%"><img src="docs/media/gesture-faces.gif" alt="Zwischen Faces wischen"></td>
    <td width="50%"><img src="docs/media/gesture-grid.gif" alt="App-Raster nach oben öffnen"></td>
  </tr>
  <tr>
    <td align="center"><sub>← → Zwischen Faces wischen</sub></td>
    <td align="center"><sub>↑ App-Raster öffnen</sub></td>
  </tr>
</table>

<details>
<summary><b>Alle Gesten</b></summary>

| Geste | Was passiert |
| --- | --- |
| ← → Wischen | Zwischen den Faces wechseln |
| ↑ Nach oben wischen | App-Raster öffnen |
| Face lange drücken | Face auswählen und anpassen |
| Kachel antippen | Gerät ein- oder ausschalten |
| Kachel lange drücken | Details (Helligkeit, Temperatur, Position …) |
| Von oben rechts ziehen | Kontrollzentrum |
| Vom unteren Rand nach oben | Zurück zum App-Raster |
| „Hey Jarvis“ | Sprachassistent |

Nach einer Weile ohne Berührung kehrt HeimDash zu den Faces zurück und dimmt das Display.

</details>

<br>

## Loslegen

**Du brauchst:** ein Android-Tablet mit Android 12 oder neuer.

1. **APK laden.** Öffne [diesen Link](https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk) direkt auf dem Tablet und tippe die Datei an. Beim ersten Mal fragt Android, ob der Browser Apps installieren darf: erlauben.
2. **Einrichtung durchlaufen.** Der Assistent führt dich durch Sprache, Home Assistant, Raum und Berechtigungen. Alles lässt sich überspringen und später nachholen.
3. **Home Assistant verbinden.** Der Server wird im Heimnetz automatisch gefunden. Anmelden, Geräte wählen, fertig. Räume und Szenen erscheinen von selbst.

Updates findet HeimDash selbst, ein Tipp auf „Installieren“ genügt. Deine Einstellungen bleiben erhalten.

> 💡 Wähle HeimDash als Standard-Startbildschirm, dann bringt dich die Home-Taste immer zurück zum Dashboard.

**Für Fortgeschrittene:** [Kiosk-Modus](docs/KIOSK.md) (nur noch HeimDash, nach Neustart sofort da) · [Ballast abschalten](docs/DEBLOAT.md) (Hersteller-Apps loswerden, schnellerer Start)

<br>

## So hängt es zusammen

```text
   ┌──────────────────────┐          ┌──────────────────────────┐
   │   Tablet · HeimDash  │  ◀────▶  │      Home Assistant      │
   │  Anzeige & Bedienung │  WLAN    │  Geräte & Automationen   │
   └──────────────────────┘          └──────────────────────────┘
```

Deine Geräte und Automationen bleiben in Home Assistant. Geht das Tablet aus, läuft dein Zuhause einfach weiter. Ist Home Assistant mal nicht erreichbar, zeigt HeimDash den letzten bekannten Stand mit Uhrzeit.

<details>
<summary><b>🔒 Privatsphäre und Sicherheit</b></summary>

<br>

- Zugangsdaten und API-Schlüssel bleiben auf dem Tablet, verschlüsselt mit einem Schlüssel aus dem Android Keystore.
- Wakeword und Gesichtserkennung laufen auf dem Tablet. Die Gesichtserkennung ist aus, bis du sie einschaltest, speichert keine Bilder (nur verschlüsselte Merkmale) und schickt nichts weg.
- An die KI geht nur, was für die Antwort nötig ist. Persönliche Kalender sieht nur die Person, der sie gehören.
- HeimDash schickt Befehle direkt an Home Assistant. Vor dem Aufschließen von Schlössern und Öffnen von Toren fragt es nach, auf Wunsch mit einer PIN (*Einstellungen → Sicherheit*, nach fünf Fehlversuchen eine Minute gesperrt). Per Sprache öffnet es beides nie. Die Einstellungen selbst sind nicht geschützt.

</details>

<details>
<summary><b>⚡ Live-Aktivität per Home-Assistant-Automation</b></summary>

<br>

Entweder bekommt eine Entität das Attribut `heimdash_live: true`, oder eine Automation schickt das Event `heimdash_live_activity`:

```yaml
actions:
  - event: heimdash_live_activity
    event_data:
      id: heimweg_anna
      title: Anna kommt nach Hause
      subtitle: "Noch {{ states('sensor.waze_heimweg') | int(0) }} Minuten"
      icon: mdi:car
      accent: blue
      steps: [Büro, Autobahn, Ortseingang, Zuhause]
```

Alle Felder und weitere Beispiele: [Live-Aktivitäten einrichten](docs/live-activities.md).

</details>

<details>
<summary><b>🛠️ Selbst bauen und mitmachen</b></summary>

<br>

Eine native Android-App in **Kotlin** mit **Jetpack Compose**, dazu eine kleine Home-Assistant-Integration ([`custom_components/heimdash_player`](custom_components/heimdash_player)), die das Tablet als Lautsprecher einbindet.

```bash
cd android && ./gradlew :app:installDebug
```

Release-Version mit eigener Signatur (ohne R8, deutlich schneller): `scripts/install-release.sh --fast`.
Alle README-Bilder entstehen per Skript aus dem Demo-Zuhause: `scripts/readme-media.sh`.

HeimDash ist in der **Alpha**, Versionen tragen den Zusatz `-alpha`. Neue Versionen erscheinen über einen Git-Tag (`v0.4.66`), ein Workflow baut und veröffentlicht die signierte APK.

Ideen, Fehlerberichte und Pull Requests sind willkommen. Bei Bugs helfen Tablet-Modell, Android-Version und die Schritte zum Nachstellen. Bitte keine Passwörter, Tokens oder privaten Daten in Issues posten.

</details>

<br>

## Dokumentation

| | |
| --- | --- |
| **Benutzen** | [Live-Aktivitäten](docs/live-activities.md) · [Musik](docs/MUSIC.md) · [Rezepte](docs/RECIPES.md) · [Fotos senden](docs/PHOTO-DROP.md) · [Kiosk-Modus](docs/KIOSK.md) · [Ballast abschalten](docs/DEBLOAT.md) |
| **Sprache und KI** | [Sprachsteuerung](docs/ASSISTANT-CONTROLS.md) · [Sprachmodi](docs/VOICE-MODES.md) · [Sprachsatellit](docs/SATELLITE.md) · [Gesichtserkennung](docs/FACE-IDENTITY.md) · [KI-Ansichten](docs/AI-VIEWS.md) |
| **Entwickeln** | [Entwicklungsumgebung](docs/DEVELOPMENT.md) · [Design und Bedienkonzept](docs/DESIGN.md) · [UI-Bausteine](docs/UI-BAUSTEINE.md) · [Tablet-Kameras in HA](docs/tablet-kameras.md) |
| **Rechtliches** | [Hinweise zu Modellen und Diensten](docs/LEGAL.md) · [Drittanbieter-Lizenzen](licenses/THIRD_PARTY_NOTICES.md) |

<br>

## Lizenz und Dank

HeimDash steht unter der [GPLv3](LICENSE). Eingebundene Schriften, Grafiken, Modelle und Bibliotheken haben eigene Lizenzen, siehe [THIRD_PARTY_NOTICES.md](licenses/THIRD_PARTY_NOTICES.md).

Danke an **HouseView** von dandoingdev, dessen Hintergrund-Design ([MIT](licenses/HouseView-MIT.txt)) nach Kotlin portiert wurde. Wetterdaten von [Open-Meteo.com](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)).

<sub>HeimDash ist ein unabhängiges Community-Projekt und steht in keiner Verbindung zu Home Assistant, Google, Spotify, Apple, BMW, Anthropic oder OpenAI. Alle Bilder in dieser README zeigen das Demo-Zuhause.</sub>
