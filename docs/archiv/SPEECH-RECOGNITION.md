# Spracherkennung: Android oder HeimDash (offline)

> Stand 08.11.2026: Erkannt wird nur noch mit Kroko (sherpa-onnx). Die Wahl zwischen Engines ist entfernt, siehe [VOICE-MODES.md](../VOICE-MODES.md).

Stand: 31.10.2026. Ergänzt [VOICE-PHASE1.md](VOICE-PHASE1.md#3-spracherkennung-lokal) um die zweite lokale Engine. Androids eigene Erkennung bleibt Standard. Unter **Einstellungen → Sprache → Spracherkennung** lässt sich auf **HeimDash (offline)** umstellen. Beide laufen nur auf dem Gerät, Audio verlässt das Tablet nie. Fehlt der gewählten Engine etwas, meldet die Sprachblase das. Gewechselt wird nie von allein, in eine Cloud-Erkennung schon gar nicht.

## Modelle

Alle deutschen Modelle für [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), die im Oktober 2026 im Release `asr-models` lagen, wurden geprüft. Nur ein Modell streamt wirklich. Die übrigen erkennen den ganzen Satz auf einmal.

| Modell | Art | Download | Lizenz | Bewertung |
| --- | --- | --- | --- | --- |
| **Kroko DE** (`streaming-zipformer-de-kroko-2025-08-06`) | Streaming-Zipformer | 71,7 MB | CC BY-SA (Banafo Kroko ASR, Community-Modell) | **Gewählt.** Das einzige deutsche Streaming-Modell. Wörter erscheinen schon während des Sprechens. Der Hersteller nennt keine Fehlerquote. |
| **NVIDIA FastConformer DE** (`nemo-transducer-stt_de_fastconformer_hybrid_large_pc-int8`) | Transducer, nicht streamend, int8 | 137,1 MB | CC BY 4.0 | **Gewählt als „genau“.** Laut Modellkarte 5,1 % Wortfehler auf Common Voice 12 und 3,9 % auf MLS. Mit Groß-/Kleinschreibung und Satzzeichen. |
| NeMo FastConformer CTC DE (int8) | CTC, nicht streamend | 105 MB | CC BY 4.0 | Gleiches Grundmodell, die Transducer-Variante ist laut NVIDIA genauer |
| Parakeet TDT 0.6B v3 (int8, 25 Sprachen) | nicht streamend | 487 MB | CC BY 4.0 | Für ein Tablet zu groß und zu langsam |
| Canary 180M Flash (en/de/es/fr, int8) | Encoder-Decoder | 154 MB | CC BY 4.0 | Mehrsprachig, kein Vorteil gegenüber FastConformer DE |
| Whisper tiny/base/small | Encoder-Decoder | 116–639 MB | MIT | Ohne Streaming. Die kleinen Varianten sind im Deutschen deutlich schwächer, `small` ist zu langsam. |
| Omnilingual ASR 300M/1B | CTC | 292–787 MB | Apache 2.0 | 1600 Sprachen, zu groß |

Dazu kommt **Silero VAD v4** (`silero_vad.onnx`, 0,6 MB, MIT). Bei beiden Modellen erkennt es, wann gesprochen wird. Das Satzende kommt nach 1 s Stille, wie bei Androids Erkenner.

Alle Dateien werden erst geladen, wenn jemand in den Einstellungen auf „Laden“ tippt. Die Hugging-Face-Dateien sind auf einen Commit festgelegt, und jede Datei wird nur mit passender SHA-256-Prüfsumme übernommen ([SttModels.kt](../../android/app/src/main/java/de/heimdash/assistant/stt/SttModels.kt)). Das nicht gewählte Modell lässt sich in den Einstellungen wieder entfernen.

**Erster Test am Mac** mit sherpa-onnx für Python und 8 Sätzen aus der deutschen Systemstimme „Anna“ (sauberes Audio, kein Raum). Beide Modelle erkannten fast alles richtig. Kroko schrieb „Mach“ und „Schließ“ richtig, wo FastConformer „Macht“ und „Schließt“ hörte. FastConformer schrieb „Donnerstag Nachmittag“, Kroko „Donnerstagnachmittag?“. Daraus folgt nichts für 3 m Abstand im Raum, dafür ist die Messung unten da.

## Laufzeit und APK-Größe

sherpa-onnx gibt es nicht in Maven Central, nur als AAR im GitHub-Release. Gradle holt es über ein Ivy-Repository direkt von dort (`settings.gradle.kts`). Version 1.13.8, die 2.0-Reihe war beim Einbau erst wenige Tage alt.

Es gibt zwei Varianten:

- **Geteilt** (`sherpa-onnx-1.13.8.aar`): JNI-Bibliothek 4,8 MB, dazu eine eigene `libonnxruntime.so` (ORT **1.28.2**). Die JNI-Bibliothek verlangt das Symbol `OrtGetApiBase@VERS_1.28.2`. Die App hat für Wakeword, Gesicht und Stimme bereits `onnxruntime-android` **1.31.1**, und dessen Bibliothek exportiert nur `VERS_1.31.1`. Beide Dateien heißen gleich, nur eine kann in die APK. 1.28.x gibt es in Maven Central nicht, ein Angleichen ist also nicht möglich.
- **Fest eingebaut** (`sherpa-onnx-static-link-onnxruntime-1.13.8.aar`, **gewählt**): Eine einzige `libsherpa-onnx-jni.so` enthält ihre ONNX Runtime. Sie kollidiert nicht mit der vorhandenen. Nur für 32-Bit-x86 legt auch diese Variante eine `libonnxruntime.so` bei. Dort wird per `pickFirst` die der App genommen, und die HeimDash-Erkennung meldet auf 32-Bit-x86 „nicht verfügbar“.

**Kosten:** Die Release-APK (nur arm64) wächst um **24,2 MB**. Native Bibliotheken liegen unkomprimiert in der APK. Komprimiert, also beim Herunterladen der APK, sind es etwa **9 MB**. Zum Vergleich: ORT 1.31.1 belegt 34,2 MB.

Im Speicher bleibt das gewählte Modell nach dem ersten Laden, damit nach dem Wakeword nichts wartet. Vorgeladen wird beim App-Start und nach der Auswahl. Ladezeit im arm64-Emulator am Mac: FastConformer 3,5 s, Kroko 12 s (fp32). Auf dem Honor Pad bitte nachmessen (Log unten). Wer Speicher braucht, stellt auf Android zurück, dann wird das Modell freigegeben.

## Aufbau

| Datei | Inhalt |
| --- | --- |
| `assistant/stt/SttModels.kt` | Modellkatalog mit URLs und Prüfsummen, `SpeechEngine`, `SpeechSettings` |
| `assistant/stt/SttModelStore.kt` | Download mit Fortschritt, Prüfsumme und Entfernen. Läuft unabhängig von der Einstellungsseite weiter. |
| `assistant/stt/RecognitionLoop.kt` | Gerätunabhängiger Kern: VAD-Fenster, Satzende, Zwischenstände, Text aufräumen. Mit Unit-Tests. |
| `assistant/stt/SherpaSpeechToText.kt` | sherpa-onnx, Mikrofon oder Wakeword-Pipe, Ereignisse `Ready`/`Level`/`Partial`/`Final`/`Error` |
| `assistant/stt/SelectedSpeechToText.kt` | Liest bei jeder Anfrage die Wahl aus den Einstellungen |

**Nach dem Wakeword** liest die HeimDash-Erkennung dieselbe Pipe wie Androids Erkenner (`WakeAudioFeed.readSide`), also lückenlos ab kurz vor dem Wort. Wie bei Android gibt es die Pipe erst ab Android 13. Darunter öffnet die Erkennung nach dem Wakeword selbst das Mikrofon. Schließt sie die Pipe, gibt der Wakeword-Recorder das Mikrofon frei.

**Zwischenergebnisse:** Kroko liefert sie mit jedem Block. FastConformer rechnet den bisherigen Satz alle 0,7 s neu. Dauert das Rechnen länger, werden die Abstände größer (`PartialSchedule`), und der Text erscheint in Schüben.

## Messung: beide Engines am Gerät vergleichen

Ziel: Zeigen, welche Engine freie Sätze im echten Raum besser versteht und wie schnell.

### Vorbereitung

1. Debug-Build installieren. Unter **Einstellungen → Sprache** das Mikrofon erlauben, dann bei „HeimDash (offline)“ **beide** Modelle laden. Danach zurück auf die Engine, die gemessen wird.
2. Ruhiger Raum, Musik aus, Fenster zu. Tablet an seinem normalen Platz. Abstand mit dem Zollstock auf **1 m** und **3 m** markieren, Mund etwa auf Höhe des Tablets.
3. Das Log mitschreiben (USB oder WLAN-ADB):

   ```bash
   adb logcat -c && adb logcat -s VoiceTiming SherpaStt | tee messung-$(date +%Y%m%d-%H%M).log
   ```

### Ablauf

Für jede Kombination aus **Engine** (Android, HeimDash · Kroko, HeimDash · FastConformer) und **Abstand** (1 m, 3 m): alle 30 Sätze unten nacheinander sprechen. Start immer per Wakeword, wie im Alltag. In normaler Lautstärke sprechen, nicht deutlicher als sonst. Die Reihenfolge der Engines pro Abstand wechseln, damit Müdigkeit nicht immer dieselbe trifft.

Pro Satz notieren:

- **Transkript**: steht in der Sprachblase. Bei HeimDash zusätzlich im Log als `Endergebnis`.
- **Wortfehler**: falsche, fehlende und zusätzliche Wörter. Groß-/Kleinschreibung und Satzzeichen zählen nicht.
- **Richtig verstanden?**: Hat HeimDash das Richtige getan oder die richtige Frage an die KI gestellt? ja/nein
- **Zeiten** aus dem Log: `Erstes Teilergebnis nach … ms ab Wakeword` und `Endergebnis nach … ms ab Wakeword`. Androids Erkenner meldet dieselben Zeilen ohne Präfix.

Auswertung je Kombination: Summe der Wortfehler ÷ Summe der Wörter (= Wortfehlerrate), Anteil „richtig verstanden“, Median der beiden Zeiten. Ergebnis als Tabelle hier ergänzen.

### Ohne Mikrofon: dieselben Dateien für alle Modelle

Für reproduzierbare Vergleiche (etwa nach einem Modell-Update) gibt es eine Instrumentation, die WAV-Dateien (16 kHz, Mono, 16 Bit) über dieselbe Pipe wie nach dem Wakeword schickt:

```bash
cd android && ./gradlew :app:installDebug :app:installDebugAndroidTest -PtestRunner=de.heimdash.SpeechFileCheck
```

```bash
adb push aufnahmen/*.wav /data/local/tmp/stt/
```

```bash
adb shell am instrument -w -e dir /data/local/tmp/stt -e model FastConformer de.heimdash.test/de.heimdash.SpeechFileCheck
```

Die Modelle müssen dafür schon in der App geladen sein. Eigene Aufnahmen aus 3 m lassen sich so beliebig oft gegen beide HeimDash-Modelle laufen lassen. Androids Erkenner lässt sich so nicht prüfen, er bekommt Audio nur live.

### Die 30 Sätze

Gemischt: kurze Befehle für den lokalen Parser, freie Fragen für die KI, Namen, Zahlen, Umlaute und zusammengesetzte Wörter.

1. Mach das Licht im Wohnzimmer an.
2. Schalte alle Lichter im Erdgeschoss aus.
3. Dimm die Küche auf dreißig Prozent.
4. Stell einen Timer auf zwölf Minuten.
5. Wie lange läuft der Nudeltimer noch?
6. Fahr die Rollläden im Schlafzimmer zur Hälfte runter.
7. Wie warm ist es gerade im Kinderzimmer?
8. Spiel bitte etwas ruhige Musik von Ludovico Einaudi.
9. Mach die Musik etwas leiser.
10. Welche Termine habe ich am Donnerstagnachmittag?
11. Wie wird das Wetter morgen in Hamburg?
12. Brauche ich heute einen Regenschirm?
13. Erzähl mir etwas über die Geschichte der Eisenbahn in Deutschland.
14. Wie viele Kalorien hat eine Banane ungefähr?
15. Was ist der Unterschied zwischen Backpulver und Natron?
16. Wie lange muss ein weich gekochtes Ei kochen?
17. Rechne mir bitte dreihundertachtundvierzig geteilt durch zwölf aus.
18. Wann hat Frau Müller-Lüdenscheidt Geburtstag?
19. Setz Haferflocken, Spülmittel und Glühbirnen auf die Einkaufsliste.
20. Erinnere mich übermorgen um halb acht an den Zahnarzttermin.
21. Ist die Haustür abgeschlossen?
22. Wer hat die Fußballweltmeisterschaft zweitausendvierzehn gewonnen?
23. Übersetze „Ich hätte gern ein Glas Wasser“ ins Französische.
24. Wie heißt die Hauptstadt von Australien?
25. Schlag mir ein vegetarisches Abendessen mit Zucchini und Feta vor.
26. Wie viel Strom hat die Photovoltaikanlage heute erzeugt?
27. Mach im Bad das Licht an und die Lüftung aus.
28. Was bedeutet eigentlich das Wort Schadenfreude?
29. Lies mir die neuesten Nachrichten aus Bayern vor.
30. Gute Nacht, mach bitte überall das Licht aus.

### Worauf achten

- Fehlt bei Kroko das letzte Wort, ist der Nachlauf zu kurz (`TailPaddingSamples`, derzeit 1,5 s).
- Bricht die Aufnahme mitten im Satz ab, war die Pause länger als 1 s (`Endpointer.TrailingSilenceMs`). Das ist derselbe Wert wie bei Android.
- Kommt nach dem Wakeword „Ich habe nichts gehört“, obwohl gesprochen wurde: Im Log nach `Modell geladen in` suchen. Lädt das Modell länger als das Stille-Limit von 5 s, hilft es, die App einmal neu zu öffnen.
