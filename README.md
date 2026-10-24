# Home-Dash

Ein Smart-Home-Dashboard für Android-Tablets – als native App, die selbst ein Kiosk ist, mit integrierter Sprach-KI. Bedienkonzept inspiriert von Apples Home-Hub HomeView. Kein Apple-Produkt und nicht mit Apple verbunden.

## Ziele

- **Look & Feel eines modernen Home-Hubs:** Faces als Startbildschirm, App-Raster, Glas-Kacheln, Räume und Szenen, Detailansicht per langem Tippen
- **Flüssig auf jedem Tablet:** anpassbares Layout für verschiedene Bildschirmgrößen, Federanimationen, Ziel 120 fps
- **Kiosk eingebaut:** kein Fully Kiosk Browser nötig; die App startet beim Booten, ist nicht zu verlassen und hält das Display unter Kontrolle
- **Schnell und sparsam:** native App, Live-Status über WebSocket, keine WebView
- **KI-Assistent:** Sprechen per Wakeword oder Taste; Zugriff auf Smart Home und Tablet-Funktionen über klar definierte Tools
- **Abgesichert:** kritische Aktionen nur mit Bestätigung oder PIN – im Code erzwungen, nicht per Prompt

## Architektur

```
┌──────────────── Android-Tablet (Home-Dash-App) ────────────────┐
│  UI (Jetpack Compose)          Kiosk (Device Owner / Lock Task) │
│  Kacheln, Räume, Szenen        Autostart, Display, Helligkeit   │
│            │                              │                     │
│            └──────── Tool-Layer + Policy-Gate ─────┐            │
│                      (Risikostufen, Bestätigung)   │            │
│  Sprache: Wakeword → STT → LLM (Tool Use) → TTS ───┘            │
└────────────┬───────────────────────────────────────┬────────────┘
             │ WebSocket API                         │ HTTPS
     ┌───────▼────────┐                      ┌───────▼───────┐
     │ Home Assistant │  Matter, Thread,      │   LLM-API     │
     │ (Server, 24/7) │  Zigbee, WLAN, …      │   (Claude)    │
     └────────────────┘                      └───────────────┘
```

**Das Tablet ist ein Client, kein Controller.** Home Assistant läuft dauerhaft auf einem Server, hält die Geräte (inklusive Matter/Thread) und führt Automationen aus. Das Tablet zeigt an, steuert und spricht.

### Warum Home Assistant statt eigenem Matter-Controller

- Ein Android-Tablet hat kein Thread-Funkmodul (802.15.4) und kann daher kein Thread Border Router sein. Dafür braucht es Hardware wie den Home Assistant Connect ZBT-1 oder einen bestehenden Border Router (HomePod, Nest Hub, …).
- Ein Controller muss rund um die Uhr laufen. Ein Tablet, das schläft, neu startet oder Updates installiert, ist dafür der falsche Ort.
- Home Assistant bringt Matter, Zigbee, WLAN-Geräte, Kameras und Automationen schon mit. Ein eigener Controller würde nur Matter abdecken.
- Die WebSocket-API liefert Zustandsänderungen sofort und ist damit schnell genug für eine flüssige Oberfläche.

### Technik

| Bereich | Wahl |
| --- | --- |
| Sprache / UI | Kotlin, Jetpack Compose, Material 3 als Basis mit eigenem Design |
| Milchglas-Effekt | `RenderEffect`-Blur (Android 12+), z. B. über die Bibliothek Haze |
| Smart Home | Home Assistant WebSocket-API (`subscribe_entities`, `call_service`) |
| Kiosk | Device Owner + `startLockTask()`, `HOME`-Intent-Filter, Boot-Receiver |
| Wakeword | openWakeWord lokal auf dem Gerät (ONNX Runtime) |
| Spracherkennung / -ausgabe | in der App, Cloud-APIs (OpenAI STT/TTS), kein Home Assistant Voice |
| KI | Claude oder GPT über die API mit Tool Use, Anbieter austauschbar |
| KI-Ansichten | feste native Vorlagen (Rezept, Plan, Kalender, …), die die KI mit JSON befüllt |
| Geheimnisse | Android Keystore (HA-Token, API-Keys) |
| Schrift / Icons | Inter (SIL OFL), Material Symbols Rounded (Apache 2.0) |
| Zielgeräte | Android-Tablets ab Android 12, z. B. Honor Pad 10 / X9 / X9a |

Details:
- [docs/DESIGN.md](docs/DESIGN.md) – Bedienung, Bildschirmgrößen, Animationen, Zielgeräte
- [docs/LEGAL.md](docs/LEGAL.md) – Regeln für ein öffentliches Repository
- [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) – Entwicklung und Live-Vorschau auf dem Mac
- [docs/VOICE.md](docs/VOICE.md) – Wakeword, Gesprächsmodus, Sprachanbieter
- [docs/AI-VIEWS.md](docs/AI-VIEWS.md) – wie die KI Rezepte, Pläne und Kalender anzeigt

## KI-Sicherheit: Risikostufen

Jedes Tool hat eine feste Risikostufe. Das Policy-Gate in der App entscheidet – das Modell kann eine Bestätigung nicht überspringen.

| Stufe | Beispiele | Verhalten |
| --- | --- | --- |
| Lesen | Temperatur, Status, Kalender | direkt ausführen |
| Normal | Licht, Rollläden, Musik, Helligkeit | direkt ausführen, kurz anzeigen |
| Sensibel | Haustür öffnen, Alarm aus, Garage | Bestätigung auf dem Bildschirm |
| Kritisch | Neustart, Kiosk verlassen, Einstellungen | PIN oder Biometrie |

Es gibt keine freie Shell und keine beliebigen Systembefehle – nur eine Positivliste von Tools. Jede Aktion landet in einem Protokoll.

## Kiosk-Einrichtung (später)

```bash
adb shell dpm set-device-owner de.homedash/.kiosk.AdminReceiver
```

Voraussetzung: auf dem Tablet ist kein Google-Konto angemeldet (oder das Tablet wurde frisch zurückgesetzt).

## Fahrplan

1. **Grundgerüst:** Compose-Projekt, Verbindung zu Home Assistant, Kacheln für Licht und Schalter
2. **Design:** Faces, App-Raster, Räume, Szenen, Liquid Glass, Detailansichten (Dimmer, Farbe, Klima, Rollläden)
3. **Kiosk:** Device Owner, Autostart, Bildschirmschoner mit Uhr, Display-Zeitplan
4. **Sprache:** Wakeword, Gesprächsmodus, Spracherkennung, Sprachausgabe
5. **KI:** Tool-Layer, Policy-Gate, Bestätigungsdialoge, Protokoll
6. **KI-Ansichten:** Rezept, Plan, Checkliste, Agenda, Timer
7. **Extras:** Kameras, Wetter, Energie, Realtime-Sprachmodus

## Musik: YouTube Music und Spotify

Die Musikansicht, Musik-Faces und das Musik-Widget steuern die offiziellen Android-Apps über deren MediaSessions. Home-Dash verarbeitet keine Zugangsdaten und benötigt dafür keine Spotify-Client-ID oder Web-API-Schlüssel.

1. YouTube Music oder Spotify auf dem Tablet installieren und dort anmelden.
2. Im Home-Dash-Einrichtungsschritt **Musik** den Benachrichtigungszugriff erlauben.
3. Einen Titel in der Musik-App starten und mit Home zu Home-Dash zurückkehren (Home-Dash als Standard-Startbildschirm wählen).
4. Unter **Musik** YouTube Music, Spotify oder **Automatisch** auswählen. Die Auswahl wird gespeichert und gilt auch für die Widgets und Faces. Automatisch bevorzugt eine gerade laufende Sitzung; eine explizite Auswahl steuert nur den gewählten Dienst und startet ihn nicht von selbst.

Titel, Interpret, Cover, Play/Pause und Titelsprünge kommen von der Musik-App. Fortschritt, Spulen und Warteschlange sind verfügbar, soweit die App sie bereitstellt; nicht unterstützte Funktionen sind deaktiviert. Die Warteschlange ist keine vollständige Bibliothek. Anmeldung, Suche und Playlist-Auswahl öffnen weiterhin die Original-App. Nach einem Neustart kann es notwendig sein, dort erneut eine Wiedergabe zu starten.

Für Hintergrundwiedergabe von Musik benötigt YouTube Music YouTube Music Premium oder YouTube Premium. Diese Integration verwendet bei beiden Diensten Androids Mediensteuerung, nicht das Spotify App Remote SDK. Ein künftiger Lock-Task-Kiosk muss die benötigten Musik-Apps ausdrücklich erlauben.
