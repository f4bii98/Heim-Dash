<div align="center">

# HeimDash

**Dein Android-Tablet als Smart-Home-Zentrale.**

Dein Zuhause, deine Musik, deine Termine und eine KI, die zuhört – auf einen Blick, mit einem Tippen oder einem Wort.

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

## Highlights

- 🟢 **Live-Aktivitäten** – Heimweg, Müllabfuhr, Waschmaschine: Was gerade läuft, hängt als Lasche oben am Bildschirmrand. Gespeist von Home Assistant. **Neu.**
- 🗑️ **Müll-Erinnerung** – Am Vorabend sagt dir das Tablet, welche Tonne raus muss, und die Tonnen mit Gesicht warten oben in der Lasche. Aber nur, wenn jemand da ist. **Neu.**
- 🎄 **Weihnachtszeit** – Schnee, der auf den Kacheln liegen bleibt, eine Lichterkette und ab und zu Besuch vom Weihnachtsmann. **Neu.**
- 🛒 **Einkaufsliste per Sprache** – „Hey Jarvis, setz Milch auf die Einkaufsliste.“ Landet sofort in Home Assistant und auf Wunsch in den Apple-Erinnerungen. **Neu.**
- 🎙️ **Eine KI, die zuhört** – Wakeword direkt auf dem Tablet, Antworten von Claude, OpenAI oder einem eigenen Ollama-Modell im Heimnetz. Gesprochen, während sie noch denkt.
- 🍳 **Rezepte** – Ideen von der KI und ein Kochmodus mit Timern und Zeitplan.
- 🖼️ **Foto-Uhr** – Deine Bilder mit Uhr, im Raum gut lesbar. Kommt jemand näher, blendet sie sanft aus und macht Platz für die Bedienung.
- 👋 **Erkennt, wer davor steht** – Gesicht und Stimme wählen das passende Profil. Alles bleibt auf dem Tablet.
- 🎵 **Musik** – YouTube Music, Spotify und Music Assistant. Direkt auf dem Tablet oder auf deinen Lautsprechern.
- 🔒 **Kiosk-Modus** – Das Tablet gehört ganz HeimDash. Keine Statusleiste, kein Sperrbildschirm, nach jedem Neustart sofort da.

## Was ist HeimDash?

HeimDash verwandelt ein ganz normales Android-Tablet in einen Home-Hub für die Wand, die Küche oder das Sideboard. Statt einer Webseite im Browser bekommst du eine native App mit großen, ruhigen Bedienelementen und Glas-Optik:

- 🕰️ **Faces** – schöne Startansichten mit Uhr, Kalender, Musik, Fotos oder Widgets
- 💡 **Dein Zuhause** – Licht, Heizung, Rollläden, Schlösser und Szenen über Home Assistant
- 📷 **Kameras & Türklingel** – Bilder deiner Kameras als Kachel und im Vollbild
- 🧹 **Saugroboter & Alarmanlage** – Saugroboter mit Karte und Raumauswahl, Alarmanlage mit Ziffernblock für den Code
- 📢 **Gegensprechen** – kurze Durchsage an die Lautsprecher und an andere HeimDash-Tablets
- 🌦️ **Wetter & Weltuhr** – eine eigene Wetter-App und ein Face mit Uhren aus aller Welt
- 🎵 **Musik** – YouTube Music, Spotify und Music Assistant
- 📅 **Kalender** – Google, Android und geteilte Apple-Kalender
- 🍳 **Rezepte** – vom „Worauf hab ich Lust?“ bis zum fertigen Teller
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

## Live-Aktivitäten

**Was gerade passiert, genau dann, wenn es wichtig ist.**

Was gerade läuft, hängt als schwarze Lasche oben am Bildschirmrand. Im Ruhezustand ist sie groß und von weitem lesbar. Bedienst du das Tablet, wird sie schmal und macht Platz. Antippen klappt sie auf, mit Timeline, Ankunftszeit und einer kurzen Infozeile. Laufende Timer teilen sich die Lasche mit den Aktivitäten.

- 🚗 **Heimweg** – Wer ist unterwegs, wo ungefähr, wann ist er da? Mit Timeline und Ankunftszeit, etwa aus Proximity und Waze.
- 🗑️ **Müllabfuhr** – Rechtzeitig erinnert die Lasche an die richtige Tonne, direkt aus deinem Abfallkalender. Erledigt? Einfach zur Seite schieben.
- ⏳ **Alles mit Anfang und Ende** – Waschmaschine, Paket, Zug, Backofen: Was Home Assistant kennt, kann zur Live-Aktivität werden.

<table>
  <tr>
    <td width="50%"><img src="docs/media/live-tab-expanded.png" alt="Aufgeklappte Lasche: Auf dem Heimweg mit Timeline von der Arbeit nach Hause, Ankunft und einer dezenten Infozeile"></td>
    <td width="50%"><img src="docs/media/live-tab-waste.png" alt="Aufgeklappte Lasche: Morgen Gelber Sack und Papier, mit zwei Tonnen mit Gesicht und den nächsten Abholterminen"></td>
  </tr>
  <tr>
    <td align="center"><sub>Heimweg mit Timeline</sub></td>
    <td align="center"><sub>Müllabfuhr aus dem Abfallkalender</sub></td>
  </tr>
</table>

<p align="center">
  <img src="docs/media/live-tab-compact.png" alt="Startansicht mit schmaler Lasche oben: Auf dem Heimweg, daneben eine runde Blase mit zwei Mülltonnen" width="720"><br>
  <sub>Beim Bedienen schmal: die wichtigste Aktivität in der Lasche, weitere als Blase daneben</sub>
</p>

Du brauchst dafür nichts zu installieren. Entweder bekommt eine Entität das Attribut `heimdash_live: true`, oder eine Automation schickt das Event `heimdash_live_activity`:

```yaml
alias: Heimweg auf dem Tablet
triggers:
  - trigger: state
    entity_id: sensor.waze_heimweg
conditions:
  - condition: state
    entity_id: sensor.zuhause_anna_richtung
    state: towards
actions:
  - event: heimdash_live_activity
    event_data:
      id: heimweg_anna
      title: Anna kommt nach Hause
      subtitle: "Noch {{ states('sensor.waze_heimweg') | int(0) }} Minuten"
      icon: mdi:car
      accent: blue
      steps: [Büro, Autobahn, Ortseingang, Zuhause]
      eta: "{{ (now() + timedelta(minutes=states('sensor.waze_heimweg') | int(0))).isoformat() }}"
```

Alle Felder, das Beenden einer Aktivität und weitere Beispiele: [Live-Aktivitäten einrichten](docs/live-activities.md).

## Müll-Erinnerung

**Die Tonne meldet sich selbst.**

Am Abend vor der Abholung sagt HeimDash dir per Stimme, was raus muss. Mal freundlich, mal mit einem Augenzwinkern: „Der Müll bringt sich leider nicht von alleine raus.“ Oben in der Lasche stehen die Tonnen mit Gesicht, bis du sie rausgestellt hast.

- 👀 **Nur, wenn jemand da ist** – Gesprochen wird erst, wenn die Kamera jemanden sieht oder das Tablet gerade benutzt wurde. Niemand redet mit einem leeren Raum.
- 🗓️ **Aus deinem Abfallkalender** – Müllkalender aus Home Assistant oder ein beliebiger Kalender im Widget „Abholung“.
- ✅ **Erledigt ist erledigt** – In der Lasche zur Seite schieben, und für diesen Abholtag ist Ruhe.
- ⚙️ **Ganz nach Wunsch** – Vorabend oder Abholtag, Zeitfenster, Abstand und Stimme unter Einstellungen → Bildschirm.

## Weihnachtszeit

**Vom ersten Advent bis Heilige Drei Könige.**

Pünktlich zum ersten Advent schneit es auf dem Tablet. Der Schnee bleibt auf den Kacheln liegen und rutscht herunter, wenn du wischst oder tippst. Oben am Sperrbildschirm hängt eine Lichterkette. Und ab und zu kommt Besuch vorbei: der Weihnachtsmann mit seinem Schlitten, ein Schneemann, ein Geschenk oder eine Sternschnuppe.

Alles einzeln abschaltbar oder auf Wunsch das ganze Jahr: Einstellungen → Bildschirm → Weihnachten.

<p align="center">
  <img src="docs/media/christmas.gif" alt="Animation: Der Weihnachtsmann fliegt mit Rentierschlitten über die verschneite Startansicht" width="720">
</p>

## Einkaufsliste per Sprache

**Sag es einfach. Sie ist schon drauf.**

„Hey Jarvis, wir brauchen Milch und zwei Packungen Nudeln.“ HeimDash setzt beides auf deine Einkaufsliste, ohne dass du das Tablet anfasst. Die Liste ist eine ganz normale To-do-Liste in Home Assistant. Ist sie mit den Apple-Erinnerungen synchronisiert, hast du sie im Laden schon auf dem iPhone.

- 🗣️ **Hinzufügen** – auch mehrere Dinge in einem Satz
- 📋 **Vorlesen** – „Was steht auf der Einkaufsliste?“
- ✅ **Abhaken** – „Milch ist erledigt.“
- 🍳 **Aus dem Rezept** – Was für das Abendessen fehlt, kommt aus der Rezepte-App auf dieselbe Liste

<!-- TODO screenshot: Einkaufsliste im Sprach-Overlay nach „Setz Milch auf die Einkaufsliste“ – im Demo-Modus aufnehmen -->

## Sprache und KI

**Ein Wort genügt.**

HeimDash hört auf ein Wakeword, direkt auf dem Tablet und ohne Cloud. Danach antwortet die KI deiner Wahl: Claude, OpenAI oder ein eigenes Modell über Ollama im Heimnetz. Die Antwort wird schon gesprochen, während sie noch entsteht, und läuft dabei als Text mit.

- 💡 **Dein Zuhause steuern** – „Heizung im Wohnzimmer auf 22 Grad.“
- ⏰ **Timer, Wecker, Erinnerungen** – „Erinnere mich in zehn Minuten an die Wäsche.“
- 📅 **Termine** – „Was steht morgen an?“ oder „Trag Freitag um neun Zahnarzt ein.“
- 🌍 **Websuche** – wenn die KI etwas nachschlagen muss
- 🔊 **Zwei Wege zuzuhören** – ganz offline auf dem Tablet (Erkennung mit Kroko, Stimme mit Piper) oder als Sprachsatellit von Home Assistant, der dort deine Assist-Pipeline nutzt

Wer spricht, erkennt HeimDash an Stimme und Gesicht. So bekommt jede Person ihre eigenen Termine und ihre eigene Begrüßung. Die Gesichtserkennung ist ausgeschaltet, bis du sie einschaltest, und die Bilder verlassen das Tablet nie.

Mehr dazu: [Sprachsteuerung und KI-Werkzeuge](docs/ASSISTANT-CONTROLS.md) · [Sprachmodi](docs/VOICE-MODES.md) · [Tablet als Sprachsatellit](docs/SATELLITE.md) · [Gesichtserkennung](docs/FACE-IDENTITY.md)

## Rezepte

**Vom „Was koche ich heute?“ bis zum fertigen Teller.**

Sag „Was koche ich heute?“, und die Rezepte-App zeigt dir eine Wand voller Ideen mit Bild, Zeit und Aufwand. Ein, zwei Rückfragen, und du hast dein Gericht.

- 👩‍🍳 **Kochmodus** – ein Schritt nach dem anderen, groß und mit den passenden Zutaten
- ⏱️ **Timer und Zeitplan** – HeimDash rechnet aus, was parallel geht, und sagt dir, wann du fertig bist
- ⭐ **Meine Rezepte** – bewerten, Notiz dazu, nochmal kochen

<!-- TODO screenshot: Rezepte-App (Meine Rezepte mit echten Bildern, Ideen-Wand, Kochmodus) – erst, wenn die Beispielrezepte eigene, frei nutzbare Bilder haben -->

Mehr dazu: [Rezepte-App](docs/RECIPES.md)

## Foto-Uhr

**Deine Bilder. Mit Uhr. Und genau im richtigen Moment weg.**

Im Raum zeigt HeimDash deine Fotos mit einer großen Uhr. Kommt jemand auf das Tablet zu, merkt das die Frontkamera. Das Foto blendet dabei sanft aus, und darunter wartet schon die Bedienung. Geht man wieder weg, kommt das Foto zurück. Neue Bilder schickst du einfach vom Handy per WLAN aufs Tablet: [Fotos senden](docs/PHOTO-DROP.md).

## Musik

**Deine Musik, ganz ohne Umweg.**

YouTube Music und Spotify direkt in HeimDash, dazu Music Assistant über Home Assistant für alles, was dort läuft. Bibliothek, Suche und Wiedergabe bleiben in der App. Abgespielt wird auf dem Tablet oder auf deinen Lautsprechern.

Mehr dazu: [Musik-Integration](docs/MUSIC.md)

## Für wen ist das?

Für alle, die **Home Assistant** nutzen (oder es vorhaben) und ein Tablet herumliegen haben, das mehr können soll. Du musst nicht programmieren können, um HeimDash zu benutzen.

Kein Home Assistant? Kein Problem: Ohne Anmeldung startet HeimDash mit einem **Demo-Zuhause**, damit du alles ausprobieren kannst.

## So funktioniert's

```text
   ┌──────────────────────┐          ┌──────────────────────────┐
   │   Tablet · HeimDash  │  ◀────▶  │      Home Assistant      │
   │  Anzeige & Bedienung │  WLAN    │  Geräte & Automationen   │
   └──────────────────────┘          └──────────────────────────┘
```

**HeimDash ist die Fernbedienung, Home Assistant das Gehirn.** Deine Geräte und Automationen bleiben in Home Assistant – HeimDash zeigt ihren Zustand live an und schickt deine Befehle dorthin. Geht das Tablet aus, läuft dein Zuhause einfach weiter. Ist Home Assistant mal nicht erreichbar, zeigt HeimDash den zuletzt bekannten Stand mit Uhrzeit und einen Hinweis, statt leer zu bleiben.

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
| „Hey Jarvis“ | Sprachassistent |

Nach einer Weile ohne Berührung kehrt HeimDash automatisch zu den Faces zurück und dimmt das Display.

## Loslegen

**Du brauchst:** ein Android-Tablet mit Android 12 oder neuer.

1. **APK herunterladen** – Öffne diesen Link direkt auf dem Tablet:

   <a href="https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk"><img src="https://img.shields.io/badge/HeimDash-APK%20herunterladen-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="APK herunterladen"></a>

2. **Installieren** – Die Datei antippen. Beim ersten Mal fragt Android, ob der Browser Apps installieren darf: erlauben, fertig.

3. **Einrichtung durchlaufen** – Ein Assistent führt dich durch Willkommen, Sprache, Home Assistant, den Raum, in dem das Tablet hängt, und die Berechtigungen. Zum Schluss legst du die Personen an, jede mit Name, Foto, Gesicht, Stimme, Musikkonten und Kalendern. Alles lässt sich überspringen und später in den **Einstellungen** nachholen.

4. **Home Assistant verbinden** – Das passiert im Assistenten: Der Server wird im Heimnetz automatisch gefunden (oder Adresse eingeben), dann mit Benutzername & Passwort oder einem Token anmelden und die Geräte für dieses Tablet auswählen. Räume, Geräte und Szenen erscheinen von selbst.

5. **Optional: Kiosk-Modus** – Soll das Tablet nur noch HeimDash zeigen, richte es einmal per USB als festes Dashboard ein: [Kiosk-Modus](docs/KIOSK.md).

6. **Optional: Ballast abschalten** – Hersteller-Apps, die an der Wand keiner braucht, per USB abschalten. Das bringt mehr freien Speicher und einen schnelleren Start und lässt sich jederzeit rückgängig machen: [Ballast abschalten](docs/DEBLOAT.md).

**Updates** findet HeimDash selbst: Gibt es eine neue Version, steht sie unter **Einstellungen → System**, und ein Tipp auf „Installieren“ genügt. Außerhalb des Kiosk-Modus kommt zusätzlich eine Benachrichtigung; im Kiosk-Modus sind Benachrichtigungen gesperrt. Deine Einstellungen bleiben erhalten.

> 💡 **Tipp:** Wähle HeimDash in Android als Standard-Startbildschirm. Dann bringt dich die Home-Taste immer zurück zum Dashboard.

## Was schon geht

<div align="center">

<table>
  <tr>
    <td width="50%" align="center"><img src="docs/media/face-today.png" alt="Faces"><br><b>Faces</b><br><sub>Datum, Uhr und Wetter – der schnelle Blick</sub></td>
    <td width="50%" align="center"><img src="docs/media/home-app.png" alt="Dein Zuhause"><br><b>Dein Zuhause</b><br><sub>Räume, Geräte, Szenen, live aus Home Assistant</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/app-grid.png" alt="Apps &amp; Widgets"><br><b>Apps &amp; Widgets</b><br><sub>Lieblings-Apps und Android-Widgets</sub></td>
    <td width="50%" align="center"><img src="docs/media/app-cameras.png" alt="Kameras"><br><b>Kameras</b><br><sub>Haustür, Einfahrt, Garten – als Kachel und im Vollbild</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/live-tab-expanded.png" alt="Live-Aktivitäten"><br><b>Live-Aktivitäten</b><br><sub>Heimweg mit Timeline und Ankunftszeit</sub></td>
    <td width="50%" align="center"><img src="docs/media/live-tab-waste.png" alt="Müll-Erinnerung"><br><b>Müll-Erinnerung</b><br><sub>Die richtige Tonne, direkt aus dem Abfallkalender</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/app-calendar.png" alt="Kalender"><br><b>Kalender</b><br><sub>Google, Android und geteilte Apple-Kalender</sub></td>
    <td width="50%" align="center"><img src="docs/media/app-music.png" alt="Musik"><br><b>Musik</b><br><sub>YouTube Music, Spotify und Music Assistant</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/app-weather.png" alt="Wetter"><br><b>Wetter</b><br><sub>Stundenwerte, 10-Tage-Vorhersage, Sonne und UV</sub></td>
    <td width="50%" align="center"><img src="docs/media/app-worldclock.png" alt="Weltuhr"><br><b>Weltuhr</b><br><sub>Die Zeit rund um den Globus</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/app-parcels.png" alt="Pakete"><br><b>Pakete</b><br><sub>Was heute kommt, mit Verlauf und Zustellfenster</sub></td>
    <td width="50%" align="center"><img src="docs/media/app-car.png" alt="Auto"><br><b>Auto</b><br><sub>Tank, Akku, Reichweite und Spritpreise in der Nähe</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/media/profiles.png" alt="Profile"><br><b>Profile</b><br><sub>Eigene Termine und Begrüßung pro Person</sub></td>
    <td width="50%" align="center"><img src="docs/media/christmas.png" alt="Weihnachtszeit"><br><b>Weihnachtszeit</b><br><sub>Schnee, Lichterkette und Besuch vom Weihnachtsmann</sub></td>
  </tr>
</table>

<h3>Alles im Überblick</h3>

<p align="center"><img src="https://img.shields.io/badge/Zuhause%20steuern-18BCF2?style=for-the-badge&logo=homeassistant&logoColor=white" alt="Zuhause steuern"></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><h1>💡</h1><b>Licht &amp; Schalter</b><br><sub>Live-Status, Helligkeit, Farbe</sub></td>
    <td width="33%" align="center" valign="top"><h1>🌡️</h1><b>Heizung &amp; Rollläden</b><br><sub>Temperatur und Position per Geste</sub></td>
    <td width="33%" align="center" valign="top"><h1>🔒</h1><b>Schlösser &amp; Alarm</b><br><sub>PIN-Schutz, Ziffernblock für den Code</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🤖</h1><b>Saugroboter</b><br><sub>Karte und Raumauswahl</sub></td>
    <td width="33%" align="center" valign="top"><h1>📷</h1><b>Kameras &amp; Türklingel</b><br><sub>Kachel und Vollbild</sub></td>
    <td width="33%" align="center" valign="top"><h1>📢</h1><b>Gegensprechen</b><br><sub>Durchsagen an Lautsprecher und Tablets</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🎬</h1><b>Szenen &amp; Räume</b><br><sub>Eigene Symbole, letzter Stand bei Ausfall</sub></td>
    <td width="33%" align="center" valign="top"><h1>🚗</h1><b>Auto</b><br><sub>BMW aus Home Assistant als App und Kachel</sub></td>
    <td width="33%" align="center" valign="top"><h1>📦</h1><b>Pakete</b><br><sub>Sendungen im Blick, mit QR-Code</sub></td>
  </tr>
</table>

<p align="center"><img src="https://img.shields.io/badge/Live%20%26%20Alltag-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Live %26 Alltag"></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🟢</h1><b>Live-Aktivitäten</b><br><sub>Heimweg, Waschmaschine, Müllabfuhr in der Lasche</sub></td>
    <td width="33%" align="center" valign="top"><h1>🗑️</h1><b>Müll-Erinnerung</b><br><sub>Per Stimme, nur wenn jemand da ist</sub></td>
    <td width="33%" align="center" valign="top"><h1>🛒</h1><b>Einkaufsliste</b><br><sub>Per Sprache hinzufügen, vorlesen, abhaken</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><h1>⏱️</h1><b>Timer &amp; Wecker</b><br><sub>Auch Erinnerungen per Zuruf</sub></td>
    <td width="33%" align="center" valign="top"><h1>📅</h1><b>Kalender</b><br><sub>Google, Android, Apple (webcal)</sub></td>
    <td width="33%" align="center" valign="top"><h1>🌦️</h1><b>Wetter &amp; Weltuhr</b><br><sub>Home Assistant oder Open-Meteo</sub></td>
  </tr>
</table>

<p align="center"><img src="https://img.shields.io/badge/Sprache%20%26%20KI-D97757?style=for-the-badge&logo=anthropic&logoColor=white" alt="Sprache %26 KI"></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🎙️</h1><b>Wakeword offline</b><br><sub>Läuft direkt auf dem Tablet</sub></td>
    <td width="33%" align="center" valign="top"><h1>🧠</h1><b>Claude · OpenAI · Ollama</b><br><sub>Antwort wird schon beim Entstehen gesprochen</sub></td>
    <td width="33%" align="center" valign="top"><h1>🌍</h1><b>Websuche</b><br><sub>Wenn die KI etwas nachschlagen muss</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><h1>📡</h1><b>Sprachsatellit</b><br><sub>Tablet als Assist-Satellit für Home Assistant</sub></td>
    <td width="33%" align="center" valign="top"><h1>👋</h1><b>Gesicht &amp; Stimme</b><br><sub>Passendes Profil, alles bleibt lokal</sub></td>
    <td width="33%" align="center" valign="top"><h1>🍳</h1><b>Rezepte</b><br><sub>KI-Ideen, Kochmodus, Timer und Zeitplan</sub></td>
  </tr>
</table>

<p align="center"><img src="https://img.shields.io/badge/Optik%20%26%20Musik-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Optik %26 Musik"></p>

<table>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🕰️</h1><b>Faces</b><br><sub>Uhr, Kalender, Musik, Fotos, Widgets</sub></td>
    <td width="33%" align="center" valign="top"><h1>🖼️</h1><b>Foto-Uhr</b><br><sub>Blendet aus, wenn jemand näher kommt</sub></td>
    <td width="33%" align="center" valign="top"><h1>🎵</h1><b>Musik</b><br><sub>YouTube Music, Spotify, Music Assistant</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top"><h1>🎄</h1><b>Weihnachtszeit</b><br><sub>Schnee, Lichterkette, Weihnachtsmann</sub></td>
    <td width="33%" align="center" valign="top"><h1>📱</h1><b>App-Raster</b><br><sub>Lieblings-Apps und Android-Widgets</sub></td>
    <td width="33%" align="center" valign="top"><h1>🔐</h1><b>Kiosk-Modus</b><br><sub>Nur HeimDash, nach Neustart sofort da</sub></td>
  </tr>
</table>

</div>

> ⚠️ HeimDash schickt Befehle direkt an Home Assistant. Vor dem Aufschließen von Schlössern und Öffnen von Toren fragt es nach, mit einer PIN unter *Einstellungen → Sicherheit* nur noch mit dieser (nach fünf Fehlversuchen eine Minute gesperrt); per Sprache öffnet es beides nie. Die Einstellungen selbst sind nicht geschützt. Verlangt die Alarmanlage in Home Assistant einen Code, fragt HeimDash danach. Im Satelliten-Modus entscheidet Home Assistant, was sein Sprachassistent schalten darf.

## Privatsphäre

- Zugangsdaten und API-Schlüssel bleiben auf dem Tablet, verschlüsselt mit einem Schlüssel aus dem Android Keystore.
- Das Wakeword läuft standardmäßig auf dem Tablet. Die Gesichtserkennung ebenso: Sie speichert keine Bilder, nur verschlüsselte Merkmale, und schickt nichts weg.
- An die KI geht nur, was für die Antwort nötig ist. Persönliche Kalender sieht nur die Person, der sie gehören.

## Wie ist das Projekt aufgebaut?

Eine native Android-App in **Kotlin** mit **Jetpack Compose**.

```text
android/app/src/main/java/de/heimdash/
├── assistant/  Wakeword, Spracherkennung, KI und Sprachausgabe
├── data/       Home Assistant, Musik, Kalender, Rezepte, Einstellungen
├── identity/   Gesichts- und Stimmerkennung für Profile
├── intercom/   Gegensprechen und Durchsagen
├── satellite/  Tablet als ESPHome-Sprachsatellit für Home Assistant
└── ui/         Faces, App-Raster, Geräte, Musik, Rezepte, Einstellungen …
custom_components/heimdash_player/   HA-Integration: Tablet als Lautsprecher
docs/           Hintergrund zu Design, Sprache, Musik und Features
```

Mehr Details für Entwickler:

- [Design & Bedienkonzept](docs/DESIGN.md)
- [Entwicklungsumgebung einrichten](docs/DEVELOPMENT.md)
- [Musik-Integration](docs/MUSIC.md)
- [UI-Bausteine](docs/UI-BAUSTEINE.md)
- [KI-Ansichten](docs/AI-VIEWS.md) · [Sprachsteuerung und KI-Werkzeuge](docs/ASSISTANT-CONTROLS.md)
- [Sprachmodi](docs/VOICE-MODES.md) · [Tablet als Sprachsatellit](docs/SATELLITE.md)
- [Gesichts- und Stimmerkennung](docs/FACE-IDENTITY.md)
- [Kameras des Tablets in Home Assistant](docs/tablet-kameras.md) · [Fotos senden](docs/PHOTO-DROP.md)
- [Live-Aktivitäten](docs/live-activities.md) · [Kiosk-Modus](docs/KIOSK.md)
- [Historische Planungen](docs/archiv/README.md)
- [Rechtliches zu Modellen und Diensten](docs/LEGAL.md)

## Selbst bauen

Mit [Android Studio](https://developer.android.com/studio) und einem per USB oder WLAN-Debugging verbundenen Tablet:

```bash
cd android && ./gradlew :app:installDebug
```

Eine Release-Version mit eigener Signatur aufs Tablet bringen (ohne R8, deutlich schneller):

```bash
scripts/install-release.sh --fast
```

**Bilder der README aktualisieren:** Alle Screenshots und GIFs entstehen per Skript in einem eigenen Emulator mit dem Demo-Zuhause – immer aus denselben Zuständen. Nach Änderungen an der Oberfläche einfach erneut ausführen:

```bash
scripts/readme-media.sh
```

Neue Versionen erscheinen über einen Git-Tag: `git tag v0.2.0 && git push origin v0.2.0`. Der Workflow in `.github/workflows/release.yml` baut dann die signierte APK und veröffentlicht sie als Release.

HeimDash ist noch in der **Alpha**: Alle Versionen tragen den Zusatz `-alpha` (z. B. `0.4.62-alpha`), die Releases heißen „HeimDash 0.4.62 (Alpha)“. Der Stand steht an einer Stelle, `releaseStage` in `android/app/build.gradle.kts`. Für die Beta wird daraus `"beta"`, für die erste stabile Version `""`. Tags bleiben rein numerisch (`v0.4.63`).

## Mitmachen

Ideen, Fehlerberichte und Pull Requests sind herzlich willkommen! Bei Bugs hilft es sehr, wenn du Tablet-Modell, Android-Version und die Schritte zum Nachstellen angibst. Bitte keine Passwörter, Tokens oder privaten Daten in Issues posten.

## Lizenz

HeimDash steht unter der [GPLv3](LICENSE). Eingebundene Schriften, Grafiken, Modelle und Bibliotheken haben eigene Lizenzen – siehe [THIRD_PARTY_NOTICES.md](licenses/THIRD_PARTY_NOTICES.md) und [Rechtliches](docs/LEGAL.md).

Danke an **HouseView** von dandoingdev, dessen Hintergrund-Design ([MIT](licenses/HouseView-MIT.txt)) nach Kotlin portiert wurde.

Wetterdaten von [Open-Meteo.com](https://open-meteo.com/), lizenziert unter [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

<sub>HeimDash ist ein unabhängiges Community-Projekt und steht in keiner Verbindung zu Home Assistant, Google, Spotify, Apple, Anthropic oder OpenAI.</sub>
