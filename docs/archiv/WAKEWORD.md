# Wakeword: openWakeWord auf dem Tablet

> Stand 08.11.2026: Auf dem Tablet hört nur noch microWakeWord zu. openWakeWord und das Wakeword über Home Assistant sind entfernt, siehe [VOICE-MODES.md](../VOICE-MODES.md). Der Text unten beschreibt die frühere Umsetzung.

Stand 28.10.2026. Umsetzung von Schritt 3 aus dem [KI- und Sprachplan](AI-VOICE-IDENTITY-PLAN.md), zunächst ohne VAD und Folgefragefenster.

## Verhalten

- Einstellungen → Sprache → **Wakeword**: an/aus (Standard aus), Erkennung „Tablet / Home Assistant“, Wort, Empfindlichkeit und ein Test mit Pegel- und Erkennungsbalken („Sag jetzt …“). Im Test öffnet ein Treffer nichts, er wird nur gezählt.
- Empfindlichkeit: „Streng / Zurückhaltend / Normal / Empfindlich“ mit Schwelle 0,85 / 0,7 / 0,5 / 0,3, die in 4 / 3 / 2 / 1 Frames (je 80 ms) **in Folge** erreicht werden muss. Ein echtes „Hey Jarvis“ liegt mehrere Frames über der Schwelle, Fernsehton meist nur kurz. „Streng“ ist für Räume mit laufendem Fernseher gedacht.
- Jeder Treffer und jeder Beinahe-Treffer (ab 60 % der Schwelle, höchstens einmal pro Sekunde) steht im Log (`WakeWord`), siehe [DEVELOPMENT.md](../DEVELOPMENT.md#logs-vom-tablet-lesen). So lässt sich vor dem Fernseher ablesen, wie nah Fehlauslösungen an die Schwelle kommen.

## microWakeWord auf dem Tablet

Standard für neue Einstellungen (Erkennung „microWakeWord“). Die Modelle von ESPHome (Apache 2.0, je 50–60 KB) liegen in der APK, nichts wird geladen. Wörter: „Okay Nabu“ (am gründlichsten trainiert), „Hey Jarvis“, „Alexa“, „Hey Mycroft“.

- **Vorverarbeitung:** `MicroFrontend.kt` ist das Frontend von TensorFlow Lite Micro in Kotlin, mit derselben Ganzzahl-Arithmetik und der 16-Bit-Festkomma-FFT von KISS FFT. 30-ms-Fenster, 10-ms-Schritt, 40 Kanäle, Rauschminderung, PCAN, Log-Skala.
- **Modell:** LiteRT, ein Interpreter je Zuhörer, das Modell hält seinen Zustand selbst. Je 3 Merkmalsvektoren (30 ms) eine Auswertung. Ausgelöst wird, wenn der Mittelwert der letzten 5 Werte die Schwelle aus dem Manifest erreicht (0,97 für „Okay Nabu“ und „Hey Jarvis“). „Zurückhaltend“ und „Streng“ heben Schwelle und Fenster an. Die erste Sekunde nach dem Start und nach einem Treffer zählt nicht.
- **Geprüft** (November 2026) gegen pymicro-features 2.0.2 auf synthetischer Sprache (Piper), Rauschen, Stille und übersteuertem Audio. Die Modellausgaben waren bei allen vier Wörtern in jeder Auswertung identisch zum C-Original. Bei den Merkmalen wichen von rund 120 000 Werten 5 um 1 bis 5 ab. Ein Satz mit „Hey, Jarvis Cocker is on the radio“ löste „Hey Jarvis“ nicht aus. Der Unit-Test `MicroFrontendTest` hält Referenzwerte des Originals fest.

## Wakeword und Spracherkennung in Home Assistant

- **Spracherkennung:** Einstellungen → Sprache → Spracherkennung „Home Assistant“. Nach dem Aktivieren geht das Audio über die bestehende WebSocket-Verbindung an `assist_pipeline/run` (nur Stufe `stt`), etwa an Whisper auf dem Rechner. Home Assistant liefert nur den Text, verstanden und ausgeführt wird wie gewohnt in HeimDash. Das Satzende erkennt das Tablet selbst; meldet Home Assistant es früher (`stt-vad-end`), endet die Aufnahme dann. Die Pipeline ist wählbar, Standard ist die bevorzugte.
- **Wakeword:** Erkennung „Home Assistant“ streamt in Bereitschaft jeden Frame an einen Lauf mit der Stufe `wake_word` (etwa openWakeWord oder microWakeWord in Home Assistant). Meldet die Pipeline das Wort (`wake_word-end`), geht es weiter wie bei einem eigenen Treffer: Ringpuffer mit Vorlauf an die gewählte Spracherkennung. Danach startet sofort ein neuer Lauf. Fehlt der Pipeline die Wakeword-Erkennung, steht das in den Einstellungen.
- Beides braucht eine verbundene Home-Assistant-Instanz. Ohne Verbindung meldet der Assistent das, statt still auf eine andere Erkennung zu wechseln.
- Ein erkanntes Wort öffnet das Sprach-Overlay wie die Geste. Das Overlay startet dann wie gewohnt Startton und Zuhören. Ist das Overlay schon offen, beginnt direkt eine neue Anfrage.
- Nach einem Treffer gilt eine Sperrzeit von 2 s im Erkenner. Danach ruht das Wakeword bis zu 4 s, bis der Assistent das Mikrofon übernommen hat.
- Es gibt genau einen Recorder: Solange der Assistent zuhört, verarbeitet oder spricht (`AssistantCoordinator.active`), ist der Wakeword-Recorder freigegeben. Danach geht es erst 1 s später weiter, damit der Nachklang der Antwort nicht auslöst.
- Es läuft nur, solange HeimDash sichtbar ist (`onStart`/`onStop`), auch abgedunkelt. Ohne Mikrofonfreigabe bleibt es aus, und die Einstellungen zeigen einen Hinweis.
- In Bereitschaft wird nur auf dem Gerät gerechnet. Im RAM liegen nur die letzten 110 ms Audio für das Melspektrogramm, nichts wird gespeichert oder gesendet.

## In einem Satz sprechen

„Hey Jarvis, mach das Licht im Wohnzimmer an“ geht ohne Pause:

- Nach dem Treffer läuft der Wakeword-Recorder weiter. Er schreibt 500 ms Vorlauf aus dem RAM-Ringpuffer und danach das Live-Audio in eine Pipe (`WakeAudioFeed`).
- Androids On-Device-Erkenner bekommt die Leseseite per `RecognizerIntent.EXTRA_AUDIO_SOURCE` (ab Android 13; 16 kHz, Mono, PCM 16 Bit). Er startet sofort beim Treffer, das Overlay öffnet parallel. So bleibt es bei einem Recorder, und was während des Starts gesagt wird, steht schon in der Pipe.
- Kein Startton bei diesem Weg, weil er mit aufgenommen würde. Musik wird trotzdem abgesenkt.
- `stripWakeWord` entfernt das Wakeword am Anfang des Transkripts, auch leicht falsch erkannt („He Jervis“, „Hi Travis“).
- **Rückfall:** Lehnt der Erkenner die fremde Quelle ab oder bleibt nach dem Entfernen nichts übrig („Hey Jarvis“ … Pause), gibt der Recorder das Mikrofon frei, und es wird normal mit Startton weiter zugehört. Vor Android 13 gilt immer der normale Weg.
- **Warum nicht sherpa-onnx-ASR:** Das würde ein weiteres deutsches Streaming-Modell (rund 100 MB und mehr), einen eigenen Download und eine neue Erkennungsqualität bedeuten. Der Systemerkenner bleibt die bisherige, schon geprüfte Erkennung. Die Pipe-Quelle ist eine offizielle API. Ob der Erkenner auf dem Honor Pad sie annimmt, zeigt das Log.
- **Messen:** `adb logcat -s VoiceTiming WakeWord` zeigt „Erkenner bereit“, „Erstes Teilergebnis“ und „Endergebnis“ jeweils in ms ab dem Treffer sowie die Ladezeit der Modelle.

Der Schalter springt sofort um. Modelle laden auf einem Hintergrund-Thread mit niedriger Priorität, erst die Aufnahme läuft mit Audio-Priorität. Darunter steht der Zustand: „Modell wird geladen …“, „Wird vorbereitet …“ oder „Hört zu“.

## Pipeline

16 kHz Mono, PCM 16 Bit, `AudioSource.VOICE_RECOGNITION`, 80-ms-Frames (1280 Samples):

1. `melspectrogram.onnx` auf den letzten 1760 Samples ergibt 8 Zeilen à 32, skaliert mit `x / 10 + 2` wie in openWakeWord.
2. `embedding_model.onnx` auf den letzten 76 Zeilen ergibt ein Embedding mit 96 Werten.
3. Das Wortmodell auf den letzten 16 Embeddings (1,28 s) ergibt eine Sicherheit von 0 bis 1.

Inferenz und Aufnahme laufen auf einem eigenen Thread mit je einem Kern für ONNX Runtime. Ein- und Ausgabetensoren liegen in festen, direkten Puffern (ONNX Runtime „pinned outputs“). Pro Frame wird nur kopiert, Puffer werden nicht neu angelegt. Pegel und Sicherheit gehen nur während des Tests an die Oberfläche.

Die Streaming-Logik (`WakeFeatures`) ist reines Kotlin und per Unit-Test abgedeckt. Gegen die Python-Bibliothek openWakeWord 0.6 wurde sie mit synthetischer Sprache (macOS `say`) einmalig auf dem Mac geprüft. Beide liefern 0,999 für „Hey Jarvis“ und unter 0,001 für die Gegenproben. Die Abnahme auf dem Honor Pad steht noch aus (Plan, Abschnitt 11: 90 % Treffer aus 1 m und 3 m, höchstens eine Fehlaktivierung in 8 Stunden).

## Entscheidungen

**Eigene Pipeline statt Bibliothek.** Es gibt keine gepflegte Android-Bibliothek für openWakeWord. Die vorhandenen Repositories sind Einzelprojekte ohne Releases oder Lizenz. Die Pipeline umfasst rund 150 Zeilen.

**Download statt Assets.** Die vortrainierten Wortmodelle stehen unter CC BY-NC-SA 4.0 und kommen laut [LEGAL.md](../LEGAL.md) nicht ins Repository. In den Assets würden sie außerdem jede APK um 3–4 MB vergrößern, auch ohne Wakeword. Sie werden beim ersten Einschalten aus dem offiziellen Release `v0.5.1` geladen (gesamt etwa 2,4 MB plus 0,2–1,3 MB je Wort) und nur mit passender SHA-256-Prüfsumme übernommen (`WakeWord.kt`). Sie liegen in `filesDir/wakeword/`.

**Auswahl.** Das Release enthält vier Aktivierungswörter: „Hey Jarvis“, „Alexa“, „Hey Mycroft“ und „Hey Rhasspy“. „timer“ und „weather“ aus demselben Release sind Befehlsmodelle und fehlen deshalb. Alle Wörter sind englisch trainiert.

**ONNX Runtime 1.31.1 und APK-Größe.** Die native Bibliothek ist je Architektur 25–40 MB groß. Release-Builds enthalten deshalb nur `arm64-v8a`, Debug-Builds alle Architekturen für den Emulator. Falls das zu groß ist, wäre LiteRT mit den `.tflite`-Varianten derselben Modelle die kleinere Alternative.

**Telemetrie aus.** ONNX Runtime 1.31 bringt für Android einen `TelemetryInitializer` mit, der beim App-Start Nutzungsdaten sendet. Er ist im Manifest per `tools:node="remove"` entfernt, zusätzlich gilt `OrtEnvironment.setTelemetry(false)`.

## Eigenes Wort später

Ein weiteres Wort ist ein neuer Eintrag in `WakeWord` mit Dateiname, Prüfsumme und Größe. Die Fensterlänge liest `OnnxWakeModels` aus dem Modell selbst. Melspektrogramm und Embedding bleiben gleich. Ein eigenes, auf Deutsch trainiertes Wort („Hey HeimDash“) ist ein eigener Trainings- und Evaluationsschritt, siehe Plan Abschnitt 6.

## Dateien

| Datei | Inhalt |
| --- | --- |
| `assistant/wake/WakeWord.kt` | Wörter, Modelldateien mit Prüfsumme, Empfindlichkeit, `WakeSettings` |
| `assistant/wake/WakePipeline.kt` | `WakeModels`, `WakeFeatures` (Framing), `WakeTrigger` (Schwelle und Sperrzeit), `WakeGate` |
| `assistant/wake/OnnxWakeModels.kt` | ONNX Runtime mit festen Puffern |
| `assistant/wake/WakeModelStore.kt` | Download mit Prüfsumme |
| `assistant/wake/WakeWordEngine.kt` | Recorder-Thread, Pausen und Übergabe an den Assistenten |
| `ui/settings/WakeWordSettings.kt` | Einstellungen und Test |
| `ui/HeimDashApp.kt` | Sichtbarkeit, Kopplung an `AssistantCoordinator.active`, Öffnen des Overlays |
