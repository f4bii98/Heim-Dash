# Sprache Phase 1: Push-to-Talk mit lokalen Befehlen

Planungsstand: 25.10.2026. Dieses Dokument präzisiert Schritt 2 aus dem [Plan für KI, Sprache und Gesichtserkennung](AI-VOICE-IDENTITY-PLAN.md) und weicht in einem Punkt bewusst ab: **Phase 1 kommt ganz ohne Cloud aus.** Es gibt keinen API-Key, kein LLM und keine Cloud-Transkription. Die Spracherkennung läuft lokal, Befehle erkennt ein eigener Parser in der App. Home Assistant Assist wird nicht verwendet.

Was nicht erkannt wird, bekommt in Phase 1 eine ehrliche Antwort („Das kann ich noch nicht“). In Phase 2 landet genau dieser Fall beim LLM.

## 1. Umfang

| Drin | Nicht drin (spätere Phasen) |
| --- | --- |
| Sprechen über das bestehende Sprach-Overlay (Herunterziehen) und Tippen auf die Kugel | Wakeword, Dauerzuhören, Folgefragefenster |
| Lokale Spracherkennung Deutsch | Cloud-STT, LLM, API-Keys |
| Timer: starten, abfragen, pausieren, fortsetzen, abbrechen | Mehrere Timer gleichzeitig (es gibt einen `KitchenTimer`) |
| Licht: an/aus, Helligkeit in Prozent, heller/dunkler – pro Gerät, Raum oder „alle“ | Farbe, Farbtemperatur |
| Szenen aktivieren | Rollläden, Heizung, Musik (eigene kleine Folgeschritte, gleiche Mechanik) |
| Gesprochene Bestätigung (Android TTS) oder nur Ton, wählbar | Cloud-Stimmen, Unterbrechen per Sprache |

## 2. Ablauf

```
Overlay offen ─► Mikrofon an (Ton + Kugel pulsiert) ─► STT mit Zwischenergebnissen ─► Satzende
     ─► IntentParser ─► EntityResolver ─► ActionDispatcher ─► Ergebnis abwarten ─► Anzeige + TTS/Ton ─► Overlay schließt
                                │
                                └─► mehrdeutig: Auswahl-Chips in der Blase („Decke“ / „Stehlampe“), Tippen führt aus
```

Zustände des `AssistantCoordinator`:

`Idle → Listening(partial) → Resolving → Executing → Done(text) | Clarify(options) | NotUnderstood(transcript) | Failed(reason) → Idle`

- Das Mikrofon startet, sobald die Blase abreißt (`DetachAt` in `VoicePanel.kt`) und das Overlay offen einrastet. Tippen auf die Kugel startet die Aufnahme erneut.
- Wird das Overlay geschlossen oder die App verlassen, bricht alles sofort ab: Erkennung stoppen, Puffer verwerfen, keine Aktion mehr auslösen.
- Satzende erkennt die STT-Engine selbst. Nach höchstens 10 Sekunden ist Schluss, nach 5 Sekunden ohne Sprache Abbruch mit „Ich habe nichts gehört“.
- Bei Erfolg schließt das Overlay nach ca. 2 Sekunden von selbst. Bei Rückfrage oder Fehler bleibt es offen.

## 3. Spracherkennung (lokal)

Hinter der Schnittstelle `SpeechToText` (`start()`, `Flow` aus Zwischen- und Endergebnissen, `cancel()`), damit die Engine austauschbar bleibt.

| Engine | Rolle | Prüfen |
| --- | --- | --- |
| **Android on-device** (`SpeechRecognizer.createOnDeviceSpeechRecognizer`, ab API 31) | Standard, falls verfügbar: kostenlos, streamt Zwischenergebnisse, kein Download in der App | `isOnDeviceRecognitionAvailable` und ob das deutsche Sprachpaket wirklich offline installiert ist; auf dem Honor Pad testen |
| **Vosk** oder **sherpa-onnx** mit deutschem Modell | Rückfallebene ohne Google-Paket; Download beim Einrichten | Modellgröße, Lizenz, Genauigkeit und Latenz auf dem Gerät; Vosk kann auf eine Wortliste beschränkt werden, was Befehle sehr treffsicher macht |

Umgesetzt (31.10.2026): sherpa-onnx als zweite Engine, wählbar in den Einstellungen, siehe [SPEECH-RECOGNITION.md](SPEECH-RECOGNITION.md).

Entscheidung in Schritt 3: Mit der Android-Engine beginnen. Den Rückfall nur bauen, wenn das Gerät kein Offline-Deutsch liefert oder die Trefferquote im Test unter dem Ziel liegt. Ein stiller Wechsel zu einer Cloud-Erkennung findet nie statt. Ist nichts verfügbar, zeigt das Overlay das klar an.

Berechtigung: `RECORD_AUDIO` neu im Manifest, beim ersten Öffnen des Overlays mit kurzer Erklärung anfragen. Bei Ablehnung zeigt die Blase einen Hinweis mit Link zu den Einstellungen.

## 4. Lokale Befehle ohne Handarbeit

Der Nutzer legt **nichts** an. Die App bringt deutsche Satzmuster mit; die Platzhalter füllt sie aus dem, was `HomeState` ohnehin kennt (Räume, Geräte, Szenen aus HA bzw. Demo).

### 4.1 Normalisieren (`Normalizer`)

- Kleinschreibung, Satzzeichen weg, Füllwörter weg („bitte“, „mal“, „doch“, „kannst du“, „hey“).
- Zahlwörter → Zahlen: „fünf“, „zwanzig“, „dreiundzwanzig“, „hundert“, „eineinhalb“/„anderthalb“, „halbe“, „viertel“, „dreiviertel“.
- Synonyme vereinheitlichen: „einschalten/anmachen/anschalten“ → `an`, „ausschalten/ausmachen“ → `aus`, „Lampe/Leuchte/Beleuchtung“ → `licht`.

### 4.2 Muster (`IntentParser`)

Kotlin-Regeln statt nachgebautem hassil, jeweils mit benannten Slots. Auszug:

| Intent | Beispielsätze |
| --- | --- |
| `TimerStart(dauer)` | „Timer 5 Minuten“, „stell einen Timer auf eine halbe Stunde“, „Wecker in 90 Sekunden“, „eineinhalb Stunden Timer“ |
| `TimerQuery` | „wie lange noch“, „wie lange läuft der Timer noch“ |
| `TimerPause` / `TimerResume` / `TimerCancel` | „Timer pausieren“, „Timer weiter“, „Timer stopp“, „Timer abbrechen“ |
| `LightPower(ziel, an/aus)` | „Licht an“, „mach das Licht in der Küche aus“, „Stehlampe aus“, „alle Lichter aus“ |
| `LightLevel(ziel, prozent)` | „Küche auf 40 Prozent“, „dimme das Wohnzimmer auf 20“, „Licht halb“ (= 50) |
| `LightStep(ziel, ±)` | „heller“, „etwas dunkler im Schlafzimmer“ (±20 Prozentpunkte) |
| `SceneActivate(szene)` | „Szene Filmabend“, „aktiviere Gute Nacht“, „Filmabend starten“ |

Die Reihenfolge der Satzteile ist frei („Küche Licht aus“ = „Licht aus in der Küche“). Erkannt wird über Schlüsselwörter + Slots, nicht über exakte Sätze.

### 4.3 Ziele auflösen (`EntityResolver`)

- Kandidaten: Raumnamen, Gerätenamen, Szenennamen aus `HomeState`, zusätzlich **Aliasse aus der HA-Entity-Registry** (Feld `aliases`, wird heute in `HomeAssistant.Registry` noch nicht gelesen).
- Ähnlichkeitsvergleich auf normalisierten Wörtern (z. B. Jaro-Winkler), damit „Wohnzimmer Lampe“ die Kachel „Wohnzimmerlampe“ findet und STT-Tippfehler nicht stören. Schwellenwert an den Tests abstimmen.
- Kein Raum genannt („Licht an“) → **Raum des Tablets** (neue Einstellung). Ohne Einstellung: Rückfrage.
- Raum genannt, mehrere Lichter → alle Lichter des Raums.
- Gerät mehrdeutig (zwei ähnlich gute Treffer) → `Clarify` mit den Kandidaten als Chips. Nie raten.
- „Alle Lichter aus“ ohne Raum → ganzes Haus. „Alle Lichter an“ ohne Raum → Rückfrage, weil selten gewollt.
- Nur Lichter (`DeviceKind.Light`) und Szenen sind in Phase 1 schaltbar. Schlösser sind ausdrücklich ausgeschlossen, auch wenn ein Name passt.

Ergebnis des Parsers ist entweder ein vollständig aufgelöster Befehl, `Clarify` oder `NotUnderstood`. Genau diese Schnittstelle bekommt in Phase 2 den LLM-Fallback.

## 5. Ausführen (`ActionDispatcher`)

- Licht und Szenen gehen über `HomeState` bzw. `HomeRemote` – dadurch funktioniert alles auch im Demo-Modus.
- „An“/„Aus“ statt Umschalten: Heute kennt `HomeRemote` nur `toggle`. Neu: `setPower(device, on)` (HA: `light.turn_on`/`turn_off`), damit „Licht an“ ein bereits brennendes Licht nicht ausschaltet.
- **Erfolg erst nach Bestätigung melden:** `HomeAssistant.call` ist heute „abschicken und vergessen“. Für Sprache eine `suspend`-Variante über das vorhandene `Session.request`, die das `result` von HA abwartet (Timeout 5 Sekunden). Timeout oder Fehler → „Home Assistant hat nicht geantwortet“, keine automatische Wiederholung.
- Timer direkt über `HomeState.timer` (`KitchenTimer`). Läuft schon ein Timer, fragt die Blase: „Es läuft noch ein Timer (3:12). Ersetzen?“ Danach öffnet sich wie beim Tippen das Timer-Face.
- Jede Ausführung bekommt eine ID; ein Befehl wird pro Aufnahme höchstens einmal ausgeführt (Schutz gegen doppelte Endergebnisse der STT).

## 6. Antwort

- Text in der Blase immer, kurz: „Küche · 40 %“, „Timer 5 Min läuft“, „Filmabend aktiviert“.
- Ton oder Sprache je nach Einstellung **Rückmeldung: Ton / Sprache**. Standard: Ton bei Licht und Szenen, Sprache bei Fragen („Noch 3 Minuten 12“) und Fehlern.
- `SpeechOutput` mit Android `TextToSpeech`, `Locale.GERMAN`. Prüfen, ob eine Offline-Stimme installiert ist; sonst nur Text + Ton. Piper/sherpa-onnx als bessere lokale Stimme ist ein späterer Austausch hinter derselben Schnittstelle.
- Audio-Fokus: Während Aufnahme und Antwort `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` anfordern, damit eigene Musik (`TabletAudio`, YouTube Music, Spotify) leiser wird. Fremde Apps dürfen Ducking ignorieren.

## 7. Einstellungen

Neuer Abschnitt **Sprache** in `SettingsApp`:

- Raum dieses Tablets (Auswahl aus `HomeState.rooms`)
- Rückmeldung: Ton / Sprache / nur Text
- Status der Spracherkennung („Deutsch offline verfügbar“ bzw. was fehlt) mit Testknopf
- Stimme (installierte deutsche TTS-Stimmen) mit Hörprobe

## 8. Dateien

| Datei | Inhalt |
| --- | --- |
| `assistant/AssistantCoordinator.kt` | Zustandsmaschine, Abbruch, Verbindung zum Overlay |
| `assistant/SpeechToText.kt` | Schnittstelle + `AndroidSpeechToText` |
| `assistant/SpeechOutput.kt` | TTS und Bestätigungston, Audio-Fokus |
| `assistant/intent/Normalizer.kt` | Text säubern, Zahlwörter, Synonyme |
| `assistant/intent/IntentParser.kt` | Muster → `Intent` mit Slots |
| `assistant/intent/EntityResolver.kt` | Slots → Geräte, Räume, Szenen |
| `assistant/ActionDispatcher.kt` | Ausführen, Ergebnis abwarten, Deduplizieren |
| `data/HomeAssistant.kt` | `setPower`, `suspend`-Serviceaufruf mit Ergebnis, Aliasse aus der Registry |
| `data/DemoHome.kt` | `HomeRemote.setPower`, Aliasse im `Device` |
| `ui/panels/VoicePanel.kt` | Blase zeigt Zwischentext, Ergebnis, Chips; Kugel reagiert auf Pegel |
| `ui/settings/SettingsApp.kt` | Abschnitt Sprache |
| `AndroidManifest.xml` | `RECORD_AUDIO` |

Parser, Normalizer und Resolver sind reines Kotlin ohne Android-Abhängigkeit und laufen als JVM-Unit-Tests unter `app/src/test`.

## 9. Reihenfolge und Fertigkriterien

1. **Parser und Resolver mit Tests** – ohne Gerät machbar. Fertig bei einer Tabelle von mindestens 150 deutschen Testsätzen (inkl. STT-typischer Fehler, Zahlwörter, freier Wortstellung, Mehrdeutigkeiten) gegen ein festes Test-Zuhause, alle grün.
2. **ActionDispatcher und HA-Erweiterungen** – `setPower`, Ergebnis abwarten, Aliasse. Fertig, wenn im Demo-Modus und gegen echtes HA jeder Befehl genau einmal ausgeführt und Fehler/Timeouts korrekt gemeldet werden.
3. **STT auf dem Gerät** – Berechtigung, Verfügbarkeitsprüfung, Zwischenergebnisse in der Blase. Entscheidung über den Rückfall (Vosk/sherpa-onnx) anhand der Messung in Schritt 6.
4. **Antwort** – TTS, Ton, Audio-Fokus.
5. **Overlay und Einstellungen** – alle Zustände sichtbar, Chips bei Rückfragen, Abbruch beim Schließen.
6. **Gerätetest auf dem Honor Pad** – 50 gesprochene Befehle aus 1 m und 3 m, ruhig und mit Musik. Ziele (vorläufig): ≥ 90 % richtig ausgeführt aus 1 m in Ruhe, keine falsche Aktion (lieber Rückfrage als falsches Licht), Median Satzende → Aktion unter 1 Sekunde.

## 10. Übergang zu Phase 2

`NotUnderstood` und schwierige `Clarify`-Fälle gehen später an das LLM mit Tools. Die Tools nutzen denselben `ActionDispatcher`, damit lokale und KI-Befehle identisch geprüft und ausgeführt werden. Für das LLM wird dann freier Text gebraucht. Eine auf Befehle beschränkte STT (Vosk-Wortliste) reicht dafür nicht. Das ist bei der Entscheidung in Schritt 3 zu berücksichtigen.

## 11. Nachtrag 14.11.2026: Schnellpfad für kurze Befehle

Seit es den KI-Fallback gibt, liefen manche kurze Befehle (Farben, Saugen, Wetter) über das LLM und wirkten träge. Danach hörte der Assistent oft weiter zu, weil die KI-Antwort mit einer Frage endete. Jetzt erkennt der lokale Parser diese Fälle selbst:

| Intent / Command | Beispielsätze |
| --- | --- |
| `HomeAction.Color` → `Command.SetColor` | „Licht auf blau“, „Wohnzimmer warmweiß“, „warmes Weiß“, „Stehlampe in Violett“, „Licht blau auf 50 %“ |
| `HomeAction.Step` (ohne Zahl) | „dimme das Licht“, „etwas dunkler“, „Licht heller“, „aufhellen“ (±20 Prozentpunkte) |
| `Intent.Vacuum` → `Command.CleanRooms` / `Command.Vacuum` | „Sauge die Küche“, „Sauge Küche und Flur“, „Saugroboter starten“, „Saugroboter stopp“, „Sauger zur Ladestation“ |
| `Intent.Weather` → `Command.QueryWeather` | „Wie wird das Wetter morgen?“, „Wird es heute regnen?“, „Brauche ich eine Jacke?“, „Wie warm wird es morgen?“ |
| `HomeAction.Color` (Weißton) | „Licht warm“, „Licht kälter“, „Mach es gemütlich“ (warmweiß, 40 %) |
| `Intent.Cover` → `Command.Cover` | „Rollladen auf“, „Rollläden im Wohnzimmer runter“, „Rollo auf 50 %“, „Markise einfahren“, „Rollladen stopp“ |
| `Intent.Climate` → `Command.Climate` | „Heizung im Bad auf 22 Grad“, „Mach es wärmer“ (±1 °C), „Heizung aus“ |
| `Intent.RoomClimate` → `Command.QueryClimate` | „Wie warm ist es im Wohnzimmer?“, „Luftfeuchtigkeit im Bad“ (Raumklimasensor, sonst Thermostat) |
| Steckdosen/Schalter → `Command.SetPower` | „Kaffeemaschine an“, „Ventilator aus“ (nur beim Namen genannt; Raumbefehle bleiben beim Licht) |
| `Intent.Media` → `Command.Media` | „Pause“, „Musik weiter“, „Nächstes Lied“, „Lauter“, „Lautstärke auf 30“, „Stumm“ |
| `Intent.Clock` → `Command.QueryTime` | „Wie spät ist es?“, „Welcher Tag ist heute?“ |
| `Intent.Dismiss` → `Command.Dismiss` | „Stopp“, „Danke“, „Nichts“, „Vergiss es“: Sprachausgabe aus, Blase blendet sofort aus. Klingelt ein Timer, stoppt „Stopp“ ihn. |
| Szenen per exaktem Namen | „Gemütlich“, „Guten Morgen“: ein genau passender Szenenname gewinnt vor jeder anderen Deutung. |

Regeln:

- Farben stammen aus `NamedColor`. Nur Lichter, die die Farbe bzw. den Weißton können, werden geschaltet; kann es keines, kommt eine kurze Absage. Zwei Farben in einem Satz, „und“, „gemütlich“, „warm“ oder „bunt“ gehen weiterhin an die KI (`VoiceCommands.needsAi`).
- Saugroboter: Räume werden unter den Räumen des Saugers gesucht (Dreame-Segmente oder HA-Bereiche), auch über die Aliasse des gleichnamigen HA-Raums. Mehrere Räume in einem Satz sind möglich. Ohne Raum startet er komplett. Mit Zeitangabe („in 10 Minuten“) oder unbekanntem Raum geht der Satz an die KI. Bei mehreren Saugern zählt der Name; kennt nur einer den Raum, ist er gemeint.
- Wetter nur für den Ort des Tablets und heute, morgen oder übermorgen. Andere Orte und Zeiträume („in Berlin“, „am Wochenende“) kann die KI besser.
- Rollläden, Heizung, Musik, Uhrzeit, Raumklima, Saugroboter und Wetter laufen lokal, bevor `requiresExtendedTools` den Satz an die KI gibt. Passen mehrere Geräte, fragt die Blase selbst nach. Musik etwas Bestimmtes abspielen („Spiel Queen“) bleibt bei der KI.
- Einkaufsliste („Setz Milch auf die Liste“) lief schon lokal; die Antwort endet ohne Fragezeichen, also kein Weiterhören.
- Offen, weil aufwendiger: „Was steht heute an?“ (Kalender braucht die Freigabe pro Person, siehe Kalendereinstellung), „Ist die Haustür zu?“ und „Sind Fenster offen?“ (Kontaktsensoren werden nicht geladen, Schlösser bewusst nicht per Sprache), Skripte (werden aus HA nicht geladen), TTS mitten im Sprechen per Sprache abbrechen (kein Barge-in, das Mikrofon ist während der Ausgabe zu).
- Ein lokal ausgeführter Befehl hört danach nicht weiter zu (keine Folgerunde, `FollowUp.expectsReply` ist für `Done` ohne Fragezeichen falsch). Die Blase bestätigt kurz (`AutoClose.QuickLinger`, 1,8 s) und schließt. Auskünfte (Wetter, Timer-Restzeit) werden kurz vorgelesen und bleiben danach noch die normale Lesezeit stehen.
