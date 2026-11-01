<div align="center">

# HeimDash

**Dein Android-Tablet als Smart-Home-Zentrale.**

Uhr, Termine, Musik und dein Zuhause – auf einen Blick, mit einem Tippen.

![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Home Assistant](https://img.shields.io/badge/Home%20Assistant-kompatibel-18BCF2?logo=homeassistant&logoColor=white)
![Lizenz](https://img.shields.io/badge/Lizenz-GPLv3-blue)
![Status](https://img.shields.io/badge/Status-in%20Entwicklung-orange)

<br>

<a href="https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk"><img src="https://img.shields.io/badge/HeimDash-APK%20herunterladen-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="APK herunterladen"></a>

<br><br><br>

<img src="docs/media/face-home-framed.png" alt="HeimDash auf einem Tablet: Startansicht mit Thermostat, Uhr, Wetter und Gerätekacheln" width="860">

<sub><i>Beispielhaft dargestellt auf einem Honor Pad X9a – HeimDash läuft auf jedem Android-Tablet ab Android 12.</i></sub>

<br><br>

</div>

---

## Was ist HeimDash?

HeimDash verwandelt ein ganz normales Android-Tablet in einen Home-Hub für die Wand, die Küche oder das Sideboard. Statt einer Webseite im Browser bekommst du eine native App mit großen, ruhigen Bedienelementen:

- 🕰️ **Faces** – schöne Startansichten mit Uhr, Kalender, Musik oder Widgets
- 💡 **Dein Zuhause** – Licht, Heizung, Rollläden & Szenen über Home Assistant
- 🎵 **Musik** – YouTube Music und Spotify direkt auf dem Tablet
- 📅 **Kalender** – deine Termine immer im Blick
- 📱 **Deine Apps** – Lieblings-Apps und Android-Widgets im App-Raster

<table>
  <tr>
    <td width="33%"><img src="docs/media/face-today.png" alt="Face mit Datum, Uhr und Wetter"></td>
    <td width="33%"><img src="docs/media/face-clock.png" alt="Face mit großer Uhr"></td>
    <td width="33%"><img src="docs/media/app-grid.png" alt="App-Raster mit Widgets"></td>
  </tr>
  <tr>
    <td align="center"><sub>Faces für den schnellen Blick</sub></td>
    <td align="center"><sub>… frei wählbar</sub></td>
    <td align="center"><sub>Apps & Widgets</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/home-app.png" alt="Räume und Geräte"></td>
    <td><img src="docs/media/profiles.png" alt="Benutzerauswahl"></td>
    <td><img src="docs/media/face-edit.png" alt="Faces bearbeiten"></td>
  </tr>
  <tr>
    <td align="center"><sub>Dein Zuhause</sub></td>
    <td align="center"><sub>Benutzer wechseln</sub></td>
    <td align="center"><sub>Faces anpassen</sub></td>
  </tr>
</table>

## Für wen ist das?

Für alle, die **Home Assistant** nutzen (oder es vorhaben) und ein Tablet herumliegen haben, das mehr können soll. Du musst nicht programmieren können, um HeimDash zu benutzen – aktuell musst du die App aber noch selbst bauen (siehe unten).

Kein Home Assistant? Kein Problem: Ohne Anmeldung startet HeimDash mit einem **Demo-Zuhause**, damit du alles ausprobieren kannst.

## So funktioniert's

```text
   ┌──────────────────────┐          ┌──────────────────────────┐
   │   Tablet · HeimDash  │  ◀────▶  │      Home Assistant      │
   │  Anzeige & Bedienung │  WLAN    │  Geräte & Automationen   │
   └──────────────────────┘          └──────────────────────────┘
```

**HeimDash ist die Fernbedienung, Home Assistant das Gehirn.** Deine Geräte und Automationen bleiben in Home Assistant – HeimDash zeigt ihren Zustand live an und schickt deine Befehle dorthin. Geht das Tablet aus, läuft dein Zuhause einfach weiter.

## Bedienung

Alles läuft über einfache Gesten:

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

| Geste | Was passiert |
| --- | --- |
| ← → Wischen | Zwischen den Faces wechseln |
| ↑ Nach oben wischen | App-Raster öffnen |
| Face lange drücken | Face auswählen & anpassen |
| Kachel antippen | Gerät ein- oder ausschalten |
| Kachel lange drücken | Details öffnen (Helligkeit, Temperatur, Position …) |
| Von oben rechts herunterziehen | Kontrollzentrum |
| Vom unteren Rand nach oben wischen | Zurück zum App-Raster |

Nach einer Weile ohne Berührung kehrt HeimDash automatisch zu den Faces zurück und dimmt das Display.

## Loslegen

**Du brauchst:** ein Android-Tablet mit Android 12 oder neuer.

1. **APK herunterladen** – Öffne diesen Link direkt auf dem Tablet:

   <a href="https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk"><img src="https://img.shields.io/badge/HeimDash-APK%20herunterladen-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="APK herunterladen"></a>

2. **Installieren** – Die Datei antippen. Beim ersten Mal fragt Android, ob der Browser Apps installieren darf: erlauben, fertig.

3. **Einrichtung durchlaufen** – Ein Assistent führt dich Schritt für Schritt durch Sprache, Home Assistant, Musik, Kalender und Widgets. Alles lässt sich überspringen und später in den **Einstellungen** nachholen.

4. **Home Assistant verbinden** – Server wird im Heimnetz automatisch gefunden (oder Adresse eingeben), dann mit Benutzername & Passwort oder einem Token anmelden. Fertig – Räume, Geräte und Szenen erscheinen von selbst.

**Updates** findet HeimDash selbst: Gibt es eine neue Version, erscheint eine Benachrichtigung, und unter **Einstellungen → System** genügt ein Tipp auf „Installieren“. Deine Einstellungen bleiben erhalten.

> 💡 **Tipp:** Wähle HeimDash in Android als Standard-Startbildschirm. Dann bringt dich die Home-Taste immer zurück zum Dashboard.

## Was schon geht – und was noch kommt

| ✅ Funktioniert | 🚧 In Arbeit |
| --- | --- |
| Faces, App-Raster, Gesten & Animationen | Kamerastreams & Türklingel |
| Home Assistant: Live-Status, Räume, Szenen | |
| Licht, Schalter, Heizung, Rollläden, Schlösser, Lüfter, Media-Player | Kiosk-Modus mit PIN-Schutz |
| YouTube Music & Spotify | |
| Kalender lesen und per KI Termine erstellen & Android-Widgets | |
| Sprachsteuerung mit Claude/OpenAI, Websuche und optionaler Cloud-Erkennung | |
| Timer, einmalige Wecker und Erinnerungen | |
| Wetter aus Home Assistant oder Open-Meteo | |

Einrichtung, Sprachbeispiele und Grenzen der neuen Funktionen: [Sprachsteuerung und Cloud-Erkennung](docs/ASSISTANT-CONTROLS.md).

> ⚠️ HeimDash schickt Befehle direkt an Home Assistant – eine zusätzliche Sicherheitsabfrage (z. B. für Türschlösser) gibt es noch nicht.

## Wie ist das Projekt aufgebaut?

Eine native Android-App in **Kotlin** mit **Jetpack Compose**.

```text
android/app/src/main/java/de/heimdash/
├── data/      Home Assistant, Musik, Kalender, gespeicherte Einstellungen
└── ui/        Faces, App-Raster, Geräte, Musik, Einstellungen …
docs/          Hintergrund zu Design, Musik und geplanten Features
```

Zugangsdaten werden nur auf dem Tablet gespeichert – verschlüsselt mit einem Schlüssel aus dem Android Keystore.

Mehr Details für Entwickler:

- [Design & Bedienkonzept](docs/DESIGN.md)
- [Entwicklungsumgebung einrichten](docs/DEVELOPMENT.md)
- [Musik-Integration](docs/MUSIC.md)

## Selbst bauen

Mit [Android Studio](https://developer.android.com/studio) und einem per USB oder WLAN-Debugging verbundenen Tablet:

```bash
cd android && ./gradlew :app:installDebug
```

**Bilder der README aktualisieren:** Alle Screenshots und GIFs entstehen per Skript in einem eigenen Emulator mit dem Demo-Zuhause – immer aus denselben Zuständen. Nach Änderungen an der Oberfläche einfach erneut ausführen:

```bash
scripts/readme-media.sh
```

Neue Versionen erscheinen über einen Git-Tag: `git tag v0.2.0 && git push origin v0.2.0`. Der Workflow in `.github/workflows/release.yml` baut dann die signierte APK und veröffentlicht sie als Release.

## Mitmachen

Ideen, Fehlerberichte und Pull Requests sind herzlich willkommen! Bei Bugs hilft es sehr, wenn du Tablet-Modell, Android-Version und die Schritte zum Nachstellen angibst. Bitte keine Passwörter, Tokens oder privaten Daten in Issues posten.

## Lizenz

HeimDash steht unter der [GPLv3](LICENSE). Eingebundene Schriften, Grafiken und Bibliotheken haben eigene Lizenzen – siehe [THIRD_PARTY_NOTICES.md](licenses/THIRD_PARTY_NOTICES.md).

Danke an **HouseView** von dandoingdev, dessen Hintergrund-Design ([MIT](licenses/HouseView-MIT.txt)) nach Kotlin portiert wurde.

Wetterdaten von [Open-Meteo.com](https://open-meteo.com/), lizenziert unter [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

<sub>HeimDash ist ein unabhängiges Community-Projekt und steht in keiner Verbindung zu Home Assistant, Google oder Spotify.</sub>
