# Rechtliches: Regeln für ein öffentliches Repository

Ziel: Das Projekt soll jederzeit öffentlich auf GitHub stehen können, in Deutschland wie international. Diese Regeln gelten für jeden Beitrag. Keine Rechtsberatung – bei Unsicherheit lieber weglassen.

## 1. Keine Apple-Inhalte

| Verboten | Stattdessen |
| --- | --- |
| SF Pro, SF Compact, New York (Apple-Schriften) | Inter (SIL OFL 1.1) |
| SF Symbols oder nachgezeichnete SF Symbols | Material Symbols Rounded (Apache 2.0) oder eigene Icons |
| Apple-Hintergrundbilder, Screenshots, Fotos, Sounds | eigene oder frei lizenzierte Bilder (CC0) |
| Apple-Namen und -Logos im Projektnamen, App-Icon, Store-Eintrag | eigener Name „HeimDash“ |
| Kopierte Grafiken, Pixel-genaue Nachbauten einzelner Apple-Bildschirme | eigene Gestaltung, die dem Stil folgt |

**Ideen und Bedienkonzepte** (Kacheln, Wischgesten, Glas-Look, Raster) sind nicht geschützt. Geschützt sind konkrete Gestaltungen, Grafiken, Schriften, Marken und unter Umständen die Gesamtaufmachung („Trade Dress“, vgl. Apple gegen Samsung 2012). Deshalb: im Stil ähnlich, im Detail eigenständig.

**Apple erwähnen:** Sachlich darf man schreiben, dass das Projekt von Apples HomeView inspiriert ist (in der Doku). Nicht so, dass der Eindruck entsteht, es sei ein Apple-Produkt oder von Apple unterstützt. Gleiches gilt für Home Assistant, Claude, OpenAI usw.

## 2. Lizenzen von Abhängigkeiten

Die Android-App wird unter GPLv3 ausgeliefert.

Jede Bibliothek, Schrift, jedes Icon-Set und Modell wird vor der Aufnahme geprüft und in `licenses/THIRD_PARTY_NOTICES.md` eingetragen.

| Erlaubt | Mit Vorsicht | Nicht aufnehmen |
| --- | --- | --- |
| MIT, Apache 2.0, BSD, ISC, SIL OFL, CC0, CC BY | LGPL (nur dynamisch gelinkt), MPL | ohne Lizenz, „nur privat“, CC BY-NC, proprietär |

**Wichtig – Wakeword-Modelle:** Zwei Familien, zwei Regeln.

- **microWakeWord (ESPHome)**: `okay_nabu`, `hey_jarvis`, `alexa`, `hey_mycroft` stehen unter Apache 2.0 und liegen deshalb **im Repo und in der APK** (`assets/microwakeword/`, mit `NOTICE`). Die Wörter sind nur Namen der Modelle; Marken wie „Alexa“ gehören Dritten, es wird keine Verbindung behauptet.
- **openWakeWord**: Der Code ist frei, die **vortrainierten Modelle** stehen aber unter CC BY-NC-SA 4.0 (nicht kommerziell). Sie werden **nicht ins Repo eingecheckt**, sondern beim Einrichten heruntergeladen.

Langfristig: eigenes Modell mit klar lizenzierten Trainingsdaten.

**Spracherkennungsmodelle (HeimDash offline):** Die Modelle werden wie die Wakeword-Modelle nur beim Einrichten heruntergeladen, nicht eingecheckt und nicht in die APK gepackt. Herkunft und Prüfsummen stehen in `assistant/stt/SttModels.kt`, Details in [SPEECH-RECOGNITION.md](archiv/SPEECH-RECOGNITION.md).

| Modell | Lizenz | Hinweis |
| --- | --- | --- |
| Kroko DE (Banafo Kroko ASR, Community-Modell, über sherpa-onnx) | CC BY-SA | Namensnennung, Weitergabe nur unter gleicher Lizenz. Banafo nennt die Community-Modelle für Hobby, Forschung und kostenlose Angebote; kommerzielle Nutzung ist nicht ausdrücklich geregelt. Für ein späteres kommerzielles Angebot vorher klären oder nur FastConformer anbieten. |
| Kroko EN (Banafo Kroko ASR, `csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06`, Commit `572aaf4e2e0c603c3fc2a574d096e755a178faa1`, über sherpa-onnx; Englisch bei App-Sprache English) | CC BY-SA (laut Model-Card „See license at huggingface.co/Banafo/Kroko-ASR“) | Gleiche Bauart und Bedingungen wie Kroko DE: Namensnennung, Weitergabe nur unter gleicher Lizenz, kommerzielle Nutzung nicht ausdrücklich geregelt. Größe 71,0 MB (encoder 70 092 599, decoder 617 488, joiner 336 817, tokens 6 310 Byte), SHA-256 in `SttModels.kt`. |
| NVIDIA NeMo `stt_de_fastconformer_hybrid_large_pc` (int8-Export von sherpa-onnx) | CC BY 4.0 | Namensnennung genügt |
| Silero VAD v4 | MIT | – |

Die Laufzeit **sherpa-onnx 1.13.8** (Apache 2.0) liegt in der APK, mit fest eingebauter ONNX Runtime 1.28.2 (MIT).

**Stimmen (Sprachausgabe):** Auch die Piper-Stimmen werden nur auf Wunsch geladen (Herkunft und Prüfsummen in `assistant/tts/TtsVoices.kt`).

| Stimme | Lizenz | Hinweis |
| --- | --- | --- |
| Piper „Thorsten“ hoch/mittel (`vits-piper-de_DE-thorsten-*`, Export von sherpa-onnx) | Datensatz Thorsten-Voice CC0 | Laut Model Card von der englischen Piper-Stimme „lessac“ aus weitertrainiert; deren Datensatz (Blizzard 2011) hat eigene, enge Bedingungen. Für privaten Einsatz unkritisch, für ein kommerzielles Angebot vorher klären. |
| Piper „LJ Speech“ mittel (`vits-piper-en_US-ljspeech-medium`, Commit `34f390d13b9edbaa30c339127de0f9c4c5948c90`, Export von sherpa-onnx; englische Stimme bei App-Sprache English) | Datensatz LJ Speech: Public Domain (keithito.com/LJ-Speech-Dataset) | Bewusst gewählt statt „lessac“ (Blizzard-Bedingungen) und „ryan“/„hfc“ (CC BY-NC-SA). Modell 63 531 507 Byte, SHA-256 in `TtsVoices.kt`. |
| espeak-ng-Sprachdaten Englisch (`en_dict`, `lang/gmw/en-US`; `phontab`, `phondata`, `phonindex`, `intonations` sind dieselben Dateien wie beim Deutschen) | GPL-3.0 | Wie bei Deutsch: nur Daten, zur Laufzeit geladen; GPL-Pflichten vor einer Store-Veröffentlichung prüfen. |
| espeak-ng-Sprachdaten Deutsch (`phontab`, `phondata`, `de_dict` …) | GPL-3.0 | Nur Daten, zur Laufzeit geladen. espeak-ng selbst steckt als Teil von sherpa-onnx (piper-phonemize) schon in der APK; vor einer Veröffentlichung im Store die GPL-Pflichten (Quelltextangebot) prüfen. |

**OpenAI-Stimme (optional):** Mit eigenem OpenAI-Schlüssel geht der vorzulesende Antworttext an OpenAI (`gpt-4o-mini-tts`), keine Aufnahme. OpenAI verlangt, dass Hörende erfahren, dass die Stimme KI-erzeugt ist; die Fußnote in den Einstellungen sagt das.

## 3. Keine Geheimnisse und keine privaten Daten

- Keine API-Keys, Tokens, Passwörter, Hausadressen, IP-Adressen oder Entity-Namen aus dem eigenen Zuhause im Code
- Konfiguration über `local.properties` / `secrets.properties` (stehen in `.gitignore`) oder Eingabe in der App
- Beispielkonfigurationen nur mit Platzhaltern
- Screenshots fürs README nur mit Demo-Daten
- Vor dem Veröffentlichen die komplette Git-Historie auf Geheimnisse prüfen (z. B. mit `gitleaks`)

## 4. Datenschutz (DSGVO)

Das Projekt selbst verarbeitet keine Daten für Dritte. Wer es betreibt, ist für den eigenen Haushalt verantwortlich. Die App unterstützt das durch:

- Audio verlässt das Gerät erst nach dem Wakeword; sichtbare Anzeige, wenn das Mikrofon offen ist
- Hinweis in der Einrichtung, welche Daten an welchen KI-Anbieter gehen
- Gesprächsverlauf nur lokal und löschbar
- Gäste-Hinweis: Wer das Tablet sichtbar betreibt, sollte Mitbewohner und Gäste über die Sprachfunktion informieren

## 5. Projektlizenz

Aktueller Stand: **GPL-3.0-only für die kombinierte Android-App**. Frühere Apache-2.0-Lizenzhinweise werden erhalten. Die ursprüngliche Empfehlung war **Apache License 2.0** – erlaubt freie Nutzung, enthält eine Patentklausel und ist mit allen geplanten Abhängigkeiten verträglich. Alternative: MIT (kürzer, ohne Patentklausel).

## 6. Haftung

README und Lizenz enthalten den üblichen Haftungsausschluss. Zusätzlich: Hinweis, dass Aktionen wie Türen öffnen oder Alarm ausschalten auf eigenes Risiko konfiguriert werden und standardmäßig eine Bestätigung verlangen.

## 7. Streamingdienste (YouTube Music und andere)

HeimDash enthält **keine** Anbindung an YouTube Music und keinen Code, der Schutzmaßnahmen von Streamingdiensten umgeht oder nicht freigegebene Schnittstellen anspricht (u. a. wegen § 95a UrhG und der Nutzungsbedingungen der Anbieter). Direkt angebunden ist nur Spotify über die offizielle Web API.

Wer weitere Dienste nutzen will, richtet sie in **Music Assistant** ein (siehe [MUSIC.md](MUSIC.md)). Das ist ein eigenständiges Projekt, das der Nutzer selbst installiert; HeimDash steuert nur dessen Player über Home Assistant. Ob und unter welchen Bedingungen ein Dienst so nutzbar ist, entscheidet der jeweilige Anbieter; die Verantwortung dafür liegt beim Nutzer. Beiträge, die solche Anbindungen oder Umgehungen in dieses Repository bringen, werden nicht aufgenommen.
