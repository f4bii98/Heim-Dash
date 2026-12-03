# KI Phase 2: Cloud-LLM als Rückfall hinter den lokalen Befehlen

Planungsstand: 31.10.2026. Baut auf [Sprache Phase 1](VOICE-PHASE1.md) und dem [Gesamtplan](AI-VOICE-IDENTITY-PLAN.md) auf. Phase 1 (lokale STT, Parser, Resolver, `ActionDispatcher`, TTS) und das Wakeword sind umgesetzt. Diese Phase ergänzt den Teil, der heute mit „Das kann ich noch nicht“ endet.

Grundsätze, unverändert:

- Die KI lebt in der App. Kein Home Assistant Assist, keine HA-Conversation-Agents.
- Der lokale Schnellpfad bleibt immer zuerst. Was `VoiceCommands.interpret` sicher versteht, geht nie an die Cloud.
- Die KI steuert ausschließlich über dieselben geprüften `Command`s und denselben `ActionDispatcher` wie die lokalen Befehle. Kein freier Servicezugriff.
- Nutzer bringt den eigenen API-Schlüssel mit (BYOK), gespeichert im `SecretStore`.

## 1. Wo die KI einsteigt

```
STT ─► VoiceCommands.interpret ─┬─ Run      ─► ActionDispatcher            (lokal, wie heute)
                                ├─ Clarify  ─► Chips                       (lokal, wie heute)
                                ├─ Refused  ─► Hinweis                     (lokal, wie heute)
                                └─ NotUnderstood ─► AiConversation ─► Tools ─► ActionDispatcher
                                                          │
                                                          └─► Antworttext (gestreamt) ─► TTS satzweise
```

Im `AssistantCoordinator.understand` wird aus `Interpretation.NotUnderstood` ein KI-Zug, sofern ein Anbieter eingerichtet und die KI eingeschaltet ist. Ohne Anbieter bleibt das heutige Verhalten.

Neue Zustände in `AssistantState`:

| Zustand | Anzeige im Overlay |
| --- | --- |
| `Thinking(transcript)` | Erkannter Satz, Kugel „denkt“ (eigene Animation, kein Pegel) |
| `Answering(transcript, text, actions)` | Antworttext wächst mit dem Stream; ausgeführte Aktionen als kleine Chips („Küche · 40 %“) |
| `FollowUp(…)` | Phase 2c: sichtbares Folgefragefenster, Mikrofon wieder offen |

`Done`, `Choose`, `Failed` werden weiterverwendet. Eine Rückfrage der KI („Welches Licht meinst du?“) ist einfach eine Antwort; im Folgefragefenster kann man direkt antworten.

## 2. Anbieter-Schnittstelle

```kotlin
interface AiProvider {
    val id: String                       // "anthropic", "openai"
    suspend fun check(): AiCheck          // Testanfrage aus den Einstellungen
    fun turn(request: AiRequest): Flow<AiEvent>
}

sealed interface AiEvent {
    data class TextDelta(val text: String) : AiEvent
    data class ToolCall(val id: String, val name: String, val input: JsonObject) : AiEvent
    data class Finished(val reason: AiStop, val usage: AiUsage) : AiEvent
}
```

`AiConversation` (neu, reines Kotlin, testbar mit einem Fake-Provider) besitzt den Tool-Loop: Zug senden, Tool-Aufrufe prüfen und über den `ActionDispatcher` ausführen, alle Ergebnisse eines Zugs gesammelt zurückgeben, höchstens **drei Tool-Runden** pro Anfrage, dann Schluss mit ehrlicher Meldung.

### 2.1 Anthropic (zuerst)

- Offizielles Java-SDK `com.anthropic:anthropic-java` (`AnthropicOkHttpClient`), aus Kotlin genutzt. OkHttp ist schon im Projekt. **Erster Prüfpunkt:** läuft das SDK auf Android (minSdk 31, R8/ProGuard-Regeln für Jackson, APK-Größe)? Nur wenn das scheitert, ein schlanker eigener HTTP-Adapter über das vorhandene Ktor – dann aber ausschließlich hinter `AnthropicProvider`, nicht gemischt.
- Modell standardmäßig **`claude-haiku-5-5`** (schnell, günstig, für kurze Sprachanfragen gedacht). In den Einstellungen wählbar aus einer festen, geprüften Liste: `claude-haiku-5-5`, `claude-sonnet-5-5`, `claude-opus-5-5`. Kein automatischer Wechsel auf ein teureres Modell.
- Streaming immer, damit der erste Satz früh vorgelesen werden kann.
- `output_config.effort: "low"` für Sprachanfragen (Haiku 5.5 hat sonst `medium`); explizit gesetzt, damit sich der Cache nicht durch wechselnde Werte invalidiert. Bei Bedarf später per Einstellung „Gründlicher antworten“.
- Tools mit `strict: true`, `tool_choice: auto`. Eingaben trotzdem in der App gegen das Schema prüfen.
- `stop_reason` vor dem Lesen auswerten: `refusal` → freundliche Absage; `max_tokens` → Antwort abschneiden und markieren; `tool_use` → Loop.
- Verlauf strikt nur anhängen (Antwortinhalte unverändert zurückgeben, nichts nachträglich editieren), sonst brechen Cache und Denkblöcke.

### 2.2 OpenAI (Phase 2e)

Gleiches Interface, Responses API. Erst nach stabiler Anthropic-Strecke. Kein stiller Anbieterwechsel bei Fehlern.

## 3. Tools

Die KI bekommt nur Tools, die auf vorhandene `Command`s abbilden. Ziele werden per **ID aus dem mitgeschickten Katalog** angegeben, nicht per Freitext; die App prüft jede ID gegen `voiceCatalog()` und `EntityAccess`.

| Tool | Abbildung | Phase |
| --- | --- | --- |
| `get_home` | Räume, Geräte, Szenen mit Zustand (nur Freigegebenes) | 2b |
| `set_lights(device_ids, on?, level?, delta?)` | `Command.SetPower` / `SetLevel` / `StepLevel` | 2b |
| `activate_scene(scene_id)` | `Command.ActivateScene` | 2b |
| `timer_start / timer_query / timer_pause / timer_resume / timer_cancel` | vorhandene Timer-`Command`s | 2b |
| `music(action)` | `Playback.toggle/next/previous` | 2b |
| `open_app(app)` | Benannte Apps/Faces öffnen (Wetter, Kalender, Timer, Musik) | 2b |
| `get_weather` | `WeatherService`, damit Wetterfragen echte Daten haben | 2b |
| `get_calendar(from, to)` | Kalender der erkannten Person, nur mit Freigabe (siehe 5) | 2d |
| `show_view / update_view / close_view` | Vorlagen aus [KI-Ansichten](../AI-VIEWS.md) | 2d |

Bestätigungen (`Outcome.Confirm`, z. B. Timer ersetzen) gehen nicht an die KI zurück, sondern erscheinen als Chips im Overlay wie heute; die KI erfährt nur das Ergebnis. Schlösser, Alarmanlage, Türen bleiben gesperrt, auch wenn das Modell darum bittet.

Jeder Tool-Aufruf wird über seine Tool-Use-ID dedupliziert (bestehende `requestId`-Logik im Dispatcher). Erfolg meldet die KI erst nach dem Dispatcher-Ergebnis; Timeouts gehen als Fehler zurück, keine automatische Wiederholung schreibender Aktionen.

## 4. Kontext und Prompt Caching

Reihenfolge der Anfrage, von stabil nach veränderlich:

1. **Tools** – feste, sortierte Liste. Ändert sich nur mit App-Version.
2. **System-Prompt** – Rolle, Ton („kurz, gesprochenes Deutsch, kein Markdown, keine Listen“), Regeln (nichts behaupten ohne Tool-Ergebnis, bei unklarem Ziel nachfragen). Fester Text, keine Uhrzeit darin.
3. **Haus-Katalog** – Räume, Geräte, Szenen mit IDs, Aliassen und Raum des Tablets. Ändert sich selten. **Cache-Breakpoint hier.**
4. **Pro Anfrage** (nach dem Breakpoint, im User-Turn): Uhrzeit/Datum, laufende Timer, offene App/Ansicht, wer spricht (nur Anzeigename und Rechte), Transkript.

Damit liest jede Folgeanfrage Tools + System + Katalog aus dem Cache. Prüfen über `usage.cache_read_input_tokens`; bleibt der Wert 0, steckt etwas Veränderliches im Präfix. Der Katalog wird deterministisch sortiert serialisiert.

Gesprächsverlauf nur im RAM, gelöscht bei Sitzungsende, Profilwechsel oder Verlassen der App. Kein Langzeitgedächtnis.

## 5. Identität, Rechte, Datenschutz

- Der `ConversationIdentity` des Gesprächs (Gesicht, Stimme, manuell) bestimmt, welche Tools freigeschaltet sind:
  - `Identified` → persönliche Tools (Kalender) nur, wenn diese Person die Kalender-KI-Freigabe aktiviert hat.
  - `Uncertain` → nur Haushalts-Tools; persönliche Fragen beantwortet die KI mit „Wer fragt?“ bzw. Profilwahl.
- Pro Person neue Einstellung **„Kalender für die KI freigeben“** (Standard aus).
- Gäste: Einstellung „KI auch für Gäste“ (Standard an für Geräte/Timer/Allgemeines, ohne persönliche Daten).
- Nie an den Anbieter: API-Schlüssel, Gesichts-/Stimmvektoren, Kamerabilder, Audio, HA-Token, nicht freigegebene Entitäten.
- Audio verlässt das Gerät auch in Phase 2 nicht: STT bleibt lokal, nur Text geht in die Cloud.

## 6. Antwort und Sprache

- Text-Deltas sammeln, an Satzgrenzen abschneiden, Satz für Satz an `SpeechOutput` geben. So beginnt die Ausgabe nach dem ersten Satz statt nach der ganzen Antwort.
- Tippen auf die Kugel oder Schließen bricht Stream, Tool-Loop und TTS sofort ab.
- Audio-Fokus wie in Phase 1; Musik bleibt bis zum Ende der Antwort leiser.
- Latenzziel (Satzende → erstes gesprochenes Wort): Median unter 2 Sekunden bei einfachen Fragen, am Gerät messen und in `VoiceTiming` loggen.

## 7. Einstellungen „Assistent“

- KI einschalten / aus
- Anbieter (Anthropic, später OpenAI), Schlüssel eingeben, ändern, löschen; Schlüssel wird nie wieder angezeigt
- „Verbindung testen“ (eine ausdrücklich ausgelöste Testanfrage)
- Modell aus fester Liste
- Verbrauch: Anfragen und geschätzte Kosten diesen Monat aus den echten `usage`-Werten, Warnschwelle und Sperrschwelle
- Pro Person: Kalender für die KI freigeben
- KI auch für Gäste

## 8. Fehlerverhalten

| Fall | Verhalten |
| --- | --- |
| Kein Internet | Lokale Befehle laufen weiter; bei `NotUnderstood` „Ohne Internet kann ich das nicht beantworten“ |
| 401 / ungültiger Schlüssel | Hinweis mit Sprung in die Einstellungen, kein Retry |
| 429 / Überlast | Ein Retry nach `retry-after`, dann Meldung |
| Timeout (z. B. 15 s ohne erstes Token) | Abbruch, „Das dauert gerade zu lange“ |
| `refusal` | Kurze Absage, nichts ausführen |
| Sperrschwelle erreicht | KI pausiert bis Monatsende oder bis zur Änderung, lokale Befehle laufen |
| Tool mit ungültigen Argumenten | Fehler als `tool_result` mit `is_error` an die KI, die korrigiert; zählt als Runde |

## 9. Kosten (Rechenbeispiel)

Claude Haiku 5.5: 0,10 $ pro 1 Mio. Eingabe-, 0,50 $ pro 1 Mio. Ausgabetokens (Prompts bis 100.000 Tokens). 30 Tage × 30 KI-Anfragen × ~3.000 Eingabe- (großteils aus dem Cache, günstiger) und ~150 Ausgabetokens ≈ 2,7 Mio. Eingabe + 0,14 Mio. Ausgabe ≈ **0,35 $ pro Monat** ohne Cache-Rabatt. Da der lokale Pfad die meisten Gerätebefehle abfängt, gehen nur die echten Fragen an die Cloud. Schätzung, keine Garantie.

## 10. Dateien

| Datei | Inhalt |
| --- | --- |
| `assistant/ai/AiProvider.kt` | Schnittstelle, `AiRequest`, `AiEvent`, `AiUsage` |
| `assistant/ai/AnthropicProvider.kt` | Java-SDK, Streaming, Tool-Abbildung, Fehler |
| `assistant/ai/AiConversation.kt` | Tool-Loop, Rundenlimit, Verlauf im RAM |
| `assistant/ai/AiTools.kt` | Tool-Schemas, Argumente → `Command`, Rechte je Identität |
| `assistant/ai/AiContext.kt` | Katalog-Serialisierung (stabil sortiert), Kontext pro Anfrage |
| `assistant/ai/AiPrefs.kt` | Anbieter, Modell, Schwellen, Verbrauch; Schlüssel im `SecretStore` |
| `assistant/ai/SentenceChunker.kt` | Stream → Sätze für TTS |
| `assistant/AssistantCoordinator.kt` | `NotUnderstood` → KI, neue Zustände, Abbruch |
| `ui/panels/VoicePanel.kt` | Denken, wachsender Antworttext, Aktions-Chips |
| `ui/settings/AssistantSettings.kt` | Abschnitt „Assistent“ |
| `ui/settings/PeopleSettings.kt` | Kalender-Freigabe pro Person |

Tests unter `app/src/test`: `AiConversation` mit Fake-Provider (Tool-Loop, Rundenlimit, Dedup, Abbruch), `AiTools` (ungültige IDs, gesperrte Entitäten, Rechte bei `Uncertain`), `AiContext` (stabile Serialisierung → gleicher Präfix), `SentenceChunker`.

## 11. Reihenfolge und Fertigkriterien

1. **2a – Anbieter und Einstellungen.** *Umgesetzt (31.10.2026), am Gerät mit echtem Schlüssel noch ungeprüft:* `assistant/ai/` (`AnthropicProvider` über `anthropic-java` 3.3.0, `AiAssistant`, `SentenceChunker`, `AiPrefs`), Zustand `AssistantState.Answer`, Einstellungsseite „Assistent“. Zusätzlich gehen Sätze, die nur nach einem Befehl klangen, aber kein Gerät trafen (`Interpretation.Refused(unmatched = true)`, z. B. „Wie hoch ist …“ wegen „hoch“), an die KI statt „Kein Gerät gefunden“ zu melden. SDK-Probe auf Android, `AnthropicProvider`, Schlüssel speichern, Testanfrage, reine Text-Antworten ohne Tools für `NotUnderstood`. Fertig, wenn „Wie hoch ist der Mount Everest?“ gesprochen beantwortet wird, Abbruch sofort greift und ein falscher Schlüssel verständlich gemeldet wird.
2. **2b – Tools.** *Umgesetzt (31.10.2026), am Gerät mit echtem Schlüssel noch ungeprüft:* `AiToolbox` mit `get_home`, `set_lights`, `activate_scene`, `timer`, `get_weather`, `music` (Suche und Steuerung über den aktiven Dienst, `ui/music/AssistantMusic.kt`) und `open_app`; Tool-Loop mit höchstens drei Runden im `AssistantCoordinator`, Haus-Katalog als zweiter System-Block mit Cache-Grenze, erledigte Aktionen als Marken in der Sprachblase. Rückfragen der Werkzeuge (Timer ersetzen, welcher Timer) beenden die KI-Runde mit Auswahl-Chips. Abweichung vom Plan: Tools ohne `strict`, die App prüft jede Eingabe selbst. Licht, Szenen, Timer, Musik, App öffnen, Wetter über den Dispatcher. Fertig, wenn freie Formulierungen wie „Mach es im Wohnzimmer gemütlich“ eine passende Szene bzw. Helligkeit setzen, jede Aktion genau einmal läuft, gesperrte Geräte abgelehnt werden und `cache_read_input_tokens` ab der zweiten Anfrage > 0 ist.
3. **2c – Gespräch.** Folgefragefenster (8 s, sichtbar), VAD-Satzende, Verlauf bis 2 Minuten, „Danke, fertig“. Hängt am offenen VAD-Punkt aus dem Gesamtplan.
4. **2d – Persönliches und Ansichten.** Kalender mit Freigabe und Identität, danach `show_view` mit `recipe` und `card` aus [KI-Ansichten](../AI-VIEWS.md).
5. **2e – OpenAI-Adapter** hinter derselben Schnittstelle.
6. **Gerätetest** auf dem Honor Pad: 50 freie Fragen/Befehle, Latenz Median/P95, keine falsche Aktion, Verbrauch plausibel.

## 12. Offene Entscheidungen

- Standardmodell Haiku 5.5 oder gleich Sonnet 5.5 (besseres Verständnis, ~20× teurer pro Token)?
- Soll die KI für Gäste standardmäßig an sein?
- Reicht für 2a die Android-On-Device-STT für freie Sätze, oder braucht es früher eine bessere lokale STT (sherpa-onnx)? Am Gerät mit freien Fragen messen.

## Ollama im Heimnetz

Einstellungen → Assistent → Modell „Ollama · im Heimnetz“. Adresse eingeben (etwa `192.168.1.20`; ohne Port wird `:11434` ergänzt), „Modelle suchen“ fragt `/api/tags` ab, dann das Sprachmodell wählen. Gesprochen wird über `/api/chat` mit Streaming und denselben Werkzeugen wie bei Claude und OpenAI (`assistant/ai/OllamaProvider.kt`).

- Das Modell muss Werkzeuge aufrufen können, etwa Qwen 3, Llama 3.1 oder Mistral. Denkblöcke (`<think>…</think>`) werden ausgeblendet.
- Ollama vergibt keine IDs für Werkzeugaufrufe; HeimDash nummeriert sie selbst (`0:set_lights`) und gibt das Ergebnis mit `tool_name` zurück.
- `keep_alive` 30 Minuten, damit das Modell zwischen Fragen geladen bleibt; Kontext 8192 Tokens.
- Keine Websuche, keine Kosten. Ollama muss im Netz erreichbar sein, auf dem Rechner also mit `OLLAMA_HOST=0.0.0.0` starten. Das Ollama-Add-on in Home Assistant gibt den Port im Netz frei, wenn er in den Add-on-Einstellungen eingetragen ist.
