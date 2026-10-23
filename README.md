# Home-Dash

Ein Smart-Home-Dashboard für Android-Tablets im Stil von Apples Home-App (iPadOS) – als native App, die selbst ein Kiosk ist, mit integrierter Sprach-KI.

## Ziele

- **Look & Feel wie Apple Home:** unscharfer Hintergrund, Kacheln aus Milchglas, weiche Animationen, Räume und Szenen, Detailansicht per langem Tippen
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
| Wakeword | lokal auf dem Gerät (z. B. openWakeWord oder Porcupine) |
| Spracherkennung / -ausgabe | Home Assistant Assist-Pipeline (Whisper/Piper lokal) oder Cloud |
| KI | Claude über die API mit Tool Use |
| Geheimnisse | Android Keystore (HA-Token, API-Key) |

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
2. **Design:** Räume, Szenen, Milchglas, Detailansichten (Dimmer, Farbe, Klima, Rollläden)
3. **Kiosk:** Device Owner, Autostart, Bildschirmschoner mit Uhr, Display-Zeitplan
4. **Sprache:** Wakeword, Spracherkennung, Sprachausgabe
5. **KI:** Tool-Layer, Policy-Gate, Bestätigungsdialoge, Protokoll
6. **Extras:** Kameras, Kalender, Wetter, Energie
