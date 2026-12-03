# HeimDash: KI, Sprache und persönliche Gesichtserkennung

Planungsstand: 24.10.2026. Zielgerät laut Nutzer: Honor Pad X9b. Dies ist ein Umsetzungsvorschlag, keine implementierte oder auf dem Gerät nachgewiesene Funktion. Exakte Modellnummer, Android-Version, RAM, Mikrofonverhalten und Offline-Sprachpakete werden bei der Geräteanbindung ausgelesen. Keine technischen Daten des X9 oder X9b Max übertragen.

## 1. Produktentscheidung

HeimDash wird ein persönlicher, sprachbedienbarer Home-Hub. Wakeword und Gesichtsvergleich laufen lokal. Nach Aktivierung verarbeitet eine wählbare Cloud-KI die Anfrage. Home Assistant bleibt für Geräte zuständig; Sprache benötigt keine Home-Assistant-Voice-Pipeline.

Die erste Version arbeitet bei sichtbarem Dashboard, auch in dessen abgedunkeltem Ruhemodus. Automatisches Mikrofon-/Kamerastarten nach Neustart, hinter fremden Apps oder bei Android-Sperrbildschirm ist kein zugesichertes Verhalten. Android beschränkt Kamera-/Mikrofondienste im Hintergrund [1]. Kein Aufwecken aus vollständigem Geräteschlaf durch Kamera versprechen.

## 2. So verhält sich die App im Alltag

| Situation | Verhalten |
| --- | --- |
| Niemand davor | Neutrale Uhr/Haushaltsansicht, abgedunkelt; keine persönlichen Termine. Wakeword bleibt aktiv, sofern eingeschaltet. |
| Eine unbekannte Person | Oberfläche wird heller; Gastansicht. Keine automatische Registrierung. |
| Eine bekannte Person | Nach stabiler Erkennung persönliches Profil, eigene Favoriten und freigegebene Kalender. Kleine Begrüßung auf dem Bildschirm, keine ungefragte Sprachausgabe. |
| Mehrere Personen | Haushaltsansicht und Profilchips. Keine Entscheidung nur nach dem größten Gesicht. Für persönliche Anfragen Profilwahl verlangen. |
| Person verschwindet | Persönliche Inhalte nach zunächst 5 Sekunden ausblenden; nach 15 Sekunden Gastprofil. Werte sind abstimmbare Startwerte. |
| Profil manuell gewählt | Automatische Wechsel während Interaktion sperren. Bei Abwesenheit trotzdem persönliche Inhalte verbergen. |
| Gesichtserkennung aus/fehlgeschlagen | Manuelle Profilwahl und Sprachbedienung bleiben nutzbar. |
| Kamera durch andere App belegt | Kamera freigeben/Fehler anzeigen; Gastansicht statt veralteter Identität. |

Beispiel: Anna kommt zum Tablet, ihre Startansicht erscheint. „Hey Jarvis, mach das Licht in der Küche auf 40 Prozent.“ Ein kurzer Ton bestätigt die Aktivierung, Musik wird leiser, der erkannte Satz erscheint, HeimDash führt den geprüften Gerätebefehl aus und bestätigt das Ergebnis. Für acht Sekunden sind Folgefragen möglich. Danach endet die Aufnahme für Cloud-Verarbeitung.

## 3. Einrichtung

1. Mikrofon und Kamera getrennt erklären und freigeben; beides ist einzeln abschaltbar.
2. Raum des Tablets festlegen, damit „hier das Licht“ eindeutig aufgelöst wird.
3. KI-Anbieter wählen, eigenen API-Schlüssel eingeben, Verbindung mit einer ausdrücklich ausgelösten Testanfrage prüfen. Modellwahl getrennt von Sprachdiensten.
4. Sprache Deutsch und Stimme einstellen. Android-Offline-Spracherkennung auf Verfügbarkeit und tatsächliches Sprachpaket prüfen [2].
5. Wakeword zunächst „Hey Jarvis“; Mikrofonpegel und einige Erkennungsversuche zeigen. Empfindlichkeit mit verständlichen Stufen.
6. Eigene Haushaltsprofile statt der bisherigen Demo-Profile anlegen. Pro Profil persönliche Favoriten, Kalenderquellen und Sichtbarkeit festlegen. Umgesetzt in `data/ProfileStore` und „Lerne dich kennen“ (`ui/settings/PersonOnboarding.kt`): Name, Spitzname, Profilbild (verschlüsselt), Gesicht, Stimme, eigene Kalender. Demo-Profile mit eingelernten Vorlagen werden beim ersten Start übernommen, die übrigen entfallen. Favoriten pro Person offen.
7. Freiwillige Gesichtseinrichtung pro Person: Kameravorschau nur während Einrichtung, frontal und leicht seitlich, gegebenenfalls mit/ohne Brille. Ziel 5–10 voneinander verschiedene, scharfe Aufnahmen. Nur Merkmalsvektoren dauerhaft speichern.
8. Profil mit einer neuen Aufnahme prüfen; Gesichtsmerkmale jederzeit löschen oder neu einlernen.

## 4. Sprachablauf und Zustände

`Aus → Bereit → Aktiviert → Aufnahme → Transkription → Verarbeiten → [Rückfrage/Bestätigung/Aktion] → Sprechen → Folgefragefenster → Bereit`

- Genau ein Audio-Controller besitzt das Mikrofon. Wakeword, Sprachaktivitätserkennung und Aufnahme bekommen dessen Frames; keine konkurrierenden Recorder.
- In Bereitschaft nur lokale Verarbeitung. Kurzer RAM-Ringpuffer für den Übergang; keine dauerhaften Aufnahmen. Ein eventueller Upload-Vorlauf darf nur den kurzen Bereich unmittelbar um die Aktivierung umfassen, keinen längeren Raumton.
- Nach Wakeword hörbares/visuelles Signal, Aufnahmeindikator und Stoppknopf. Tippen auf Mikrofon startet denselben Ablauf.
- Satzende per VAD; Startwerte: 0,8–1,2 Sekunden Stille, maximal 30 Sekunden Aufnahme, Abbruch nach 5 Sekunden ohne Sprache. Für ruhigeres Sprechen einstellbar.
- Musik nach Möglichkeit über Audio-Fokus absenken; beim Ende ursprünglichen Zustand wiederherstellen. Fremde Apps können Ducking ignorieren; dann keine zuverlässige Fernfelderkennung behaupten.
- Erste Version: während TTS kein normales Folgenfragen-Streaming; Tippen stoppt sofort. Sprachunterbrechung erst nach erfolgreicher Echo-Prüfung einschalten. Android AcousticEchoCanceler ist geräteabhängig, keine Garantie.
- Folgefragefenster zunächst 8 Sekunden nach Ende der Antwort, sichtbar markiert. Maximal 2 Minuten Sitzung, anschließend erneutes Wakeword. „Danke, fertig“ beendet sofort.
- Pro Gespräch Identitätskontext festhalten. Kamerawechsel darf weder laufende Aktionen umadressieren noch fremden Gesprächsverlauf übernehmen.
- Wenn mehrere Personen erscheinen oder Identität verloren geht: private Antworten pausieren/ausblenden; vor weiteren persönlichen Daten neu zuordnen. Gesicht ist keine Sprechererkennung.
- Gesprächsverlauf standardmäßig nur im RAM; Löschen bei Sitzungsende/Profilwechsel. Kein automatisches Langzeitgedächtnis.

## 5. KI und konkrete Aktionen

Anbieteradapter hinter gemeinsamer Schnittstelle: OpenAI Responses API und Anthropic Messages API. Streaming-Antworten, normalisierte Tool-Aufrufe, Abbruch und Nutzungswerte. Modell-ID konfigurierbar; nicht beliebig aus einer ungeprüften Modellliste auswählen.

Startkandidaten nach offizieller Dokumentation am Planungsdatum: `gpt-6-luna` und `claude-haiku-5-5`. Verfügbarkeit mit dem jeweiligen Konto prüfen. Keine größeren Modelle automatisch als kostenpflichtigen Fallback wählen.

| Funktion | Erste Version |
| --- | --- |
| Licht/Szenen | Freigegebene Entitäten lesen, schalten, Helligkeit setzen, Szenen aktivieren |
| Timer | Vorhandenen Timer starten, abfragen, pausieren, abbrechen; nicht mehrere Timer vortäuschen |
| Musik | Bestehenden Player starten/pausieren, weiter/zurück; Suche nur wenn der aktive Musikadapter sie unterstützt |
| Kalender | Freigegebene Kalenderquellen des gewählten Profils lesen; keine Termine schreiben |
| Navigation | Benannte App-/Dashboardansichten öffnen |
| Allgemeine Fragen | Kurze Antworten; keine aktuellen Wetter-/Webdaten ohne echte angebundene Quelle behaupten |

Die KI erhält nur relevante Räume, freigegebene Geräte und benötigte Kontextdaten. Keine Zugangsschlüssel, Gesichtsvektoren oder Kamerabilder. Private Kalenderinhalte erst nach bewusst aktivierter Kalender-KI-Freigabe an den Anbieter senden.

Ein ActionDispatcher prüft Toolname, Parameter, erlaubte Entitäten und aktuelle Verfügbarkeit. „Licht aus“ bei unklarem Raum führt zur Rückfrage. Kein frei formulierter Home-Assistant-Servicezugriff, kein Shell-/Code-Ausführen durch das Modell. Türöffnung, Alarmdeaktivierung und vergleichbare Aktionen sind in V1 nicht freigegeben.

Erfolg erst nach Adapterergebnis melden. Bei HA: angenommener Auftrag und beobachteter Zustand unterscheiden. Timeout nicht als Erfolg darstellen; nicht automatisch schreibende Aktionen wiederholen. Tool-ID/Request-ID deduplizieren, insbesondere Timer und Szenen. Auf höchstens drei aufeinanderfolgende Tool-Runden begrenzen.

Einfache transkribierte Befehle wie „Timer fünf Minuten“ direkt parsen, ohne LLM. Das spart die Text-KI; es macht Cloud-Transkription nicht offline. Echte Offline-Befehle benötigen lokale Spracherkennung.

## 6. Sprachdienste und Wakeword-Auswahl

| Teil | Startentscheidung | Alternative/Entscheidungspunkt |
| --- | --- | --- |
| Wakeword | openWakeWord „Hey Jarvis“ als Evaluationskandidat, ONNX Runtime Android | Porcupine hinter gleichem Adapter bei besserem Geräteergebnis und passendem Tarif |
| Satzende | Lokale VAD, z. B. Silero; konkrete Version und Lizenz vor Integration prüfen | Parameter an Geräteaufnahmen abstimmen |
| STT | OpenAI `gpt-4o-mini-transcribe` bei vorhandenem OpenAI-Key | Android on-device Deutsch nach Verfügbarkeitsprüfung; bei ausschließlich Anthropic-Key lokale STT oder separaten Sprachzugang einrichten |
| LLM | Nutzer wählt OpenAI/Anthropic | Kein heimlicher Anbieterwechsel |
| TTS | Installierte deutsche Offline-Android-Stimme | Cloud-Stimme separat aktivierbar und abgerechnet |

openWakeWord bietet derzeit offiziell englische Modelle; fertige Gewichte haben eine andere Lizenz als der Code [3]. Ein Download erst bei Einrichtung hebt Einschränkungen der Modelllizenz nicht auf. Vor Weitergabe/veröffentlichter Nutzung passende Rechte prüfen. „Hey HeimDash“ ist ein eigener Trainings- und Evaluationsschritt, kein bloßes Umbenennen.

Porcupine bietet Android-SDK und benutzerdefinierte Wörter [4], benötigt aber AccessKey und passende Nutzungsrechte. Auf der geprüften Preisseite ließ sich kein belastbarer Tarif auslesen; weder kostenlos noch dauerhaft ausgeschlossen behaupten. Der alte VOICE.md-Entwurf ist in diesem Punkt keine Entscheidungsgrundlage.

Realtime-Sprache bleibt eine spätere Option. Die getrennte Kette erlaubt beide KI-Anbieter und eine günstige lokale Stimme.

## 7. Persönliche Gesichtserkennung

Pipeline: `CameraX → ML Kit Gesichtserkennung → Qualitätsprüfung/Ausrichtung → lokales Embedding-Modell → Vergleich mit eingelernten Profilen → zeitliche Stabilisierung → Profilereignis`.

ML Kit erkennt Gesichter und Landmarken, identifiziert aber keine Personen [5]. Für Identität ist ein zusätzliches kleines Modell nötig; MobileFaceNet-/ArcFace-artige Architektur als Kandidat, ONNX Runtime oder LiteRT je nach ausgewähltem Modell. Konkrete Gewichte erst nach Prüfung von Herkunft, Nutzungsrecht und Gerätequalität festlegen. InsightFace-Code unter MIT macht seine vortrainierten Gewichte nicht frei für jede Nutzung [6]. Dies ist ein offener Auswahlpunkt vor dem Identitäts-Prototyp.

- Startkonfiguration: Kamerastream etwa 640×480; nur circa 1–2 Bilder/Sekunde im ruhigen Zustand auswerten, kurzzeitig etwa 5 bei Auftauchen eines Gesichts. Das sind Messkandidaten, keine zugesicherte Leistung oder entsprechend niedrige Kamera-Leistungsaufnahme.
- Mindestens drei konsistente gute Erkennungen über ungefähr eine Sekunde vor Profilwechsel.
- Unscharfe, zu kleine, stark gedrehte oder schlecht belichtete Gesichter nicht zuordnen.
- Vergleich per modellgerechtem Ähnlichkeitsmaß; Schwellenwert und Mindestabstand zum zweitbesten Profil an echten positiven/negativen Beispielen kalibrieren. Keine scheinpräzise „95 % sicher“-Anzeige aus einem Cosinuswert.
- Tracker-ID ist keine Personen-ID. Unbekannte Person bleibt unbekannt, selbst wenn ein Profil mathematisch am ähnlichsten ist.
- Kein automatisches Nachlernen aus eigenen Vorhersagen; zusätzliche Beispiele nur bewusst im Profil aufnehmen.
- Modellversion bei Vorlagen speichern. Bei inkompatiblem Modellwechsel neu einlernen, nicht alte und neue Vektoren mischen.
- Gesichtsvorlagen mit AES-GCM verschlüsseln; Schlüssel im Android Keystore. Keine Bilder/Embeddings in Logs, Cloud-Backups oder KI-Anfragen. Rohbilder unmittelbar nach Verarbeitung verwerfen.
- Löschen eines Profils entfernt Vorlagen, Präferenzen und Sitzungsdaten. Auch bei Kamerafehlern muss ein manuell nutzbarer Gastmodus existieren.

Komfortfunktion, keine sichere Authentifizierung: Foto-/Display-Angriffe sind bei normaler RGB-Kamera möglich. Profile dürfen daher nur ausdrücklich zur offenen Anzeige freigegebene persönliche Inhalte zeigen. Geschützte Daten brauchen separate PIN-/Geräteauthentifizierung. Optionale Lebenderkennung ersetzt diese Grenze nicht.

## 8. Einstellungen und Fehlerverhalten

Einstellungen gruppieren nach „Assistent“, „Sprache“, „Personen“ und „Privatsphäre“. Enthalten: Anbieter/Modell, Schlüssel ändern/löschen, Sprache/Stimme, Wakeword/Empfindlichkeit, Folgefragen, Gesichtserkennung, Profilaufnahme, Sichtbarkeit persönlicher Daten und lokale Verbrauchsschätzung.

| Fehler | Verhalten |
| --- | --- |
| Internet fehlt | Dashboard/HA im LAN bleiben nutzbar; Sprachbefehle nur soweit lokale STT/Parser vorhanden. Kein endloses Warten. |
| Anbieterlimit/ungültiger Key | Klarer Hinweis; Einstellungen verlinken, kein unbegrenztes Retry. |
| HA nicht erreichbar | Keine erfolgreiche Schaltung behaupten. |
| Kein Sprachpaket/keine Offline-Stimme | Fähigkeit ausdrücklich als nicht verfügbar zeigen; kein stiller Cloud-Wechsel. |
| Kamera/Mikrofon entzogen oder Privatschalter aus | Verarbeitung sofort stoppen, Puffer löschen, neutrale Oberfläche; restliche App weiter nutzbar. |
| App im Hintergrund | V1 Kamera und Aufnahme sauber stoppen; laufende persönliche Antwort abbrechen. |
| Prozess beendet | Keine laufende Aktion wiederholen; neutraler Neustart ohne alte erkannte Identität. |

BYOK für das eigene Tablet: API-Schlüssel verschlüsselt speichern, Schlüsselmaterial im Keystore, nie in APK/Repository. Für eine später vertriebene App mit zentral bezahltem Zugang braucht es ein Backend mit Authentifizierung und serverseitiger Budgetkontrolle; keinen gemeinsamen Anbieter-Key ausliefern.

## 9. Kostenmodell

Preise am Planungsdatum, US-Dollar, Standard-Textpreise ohne Cache/Steuern/Zusatztools [7][8]:

| Modell | 1 Mio. Eingabetokens | 1 Mio. Ausgabetokens |
| --- | ---: | ---: |
| GPT-6 Luna | 0,20 | 1,00 |
| Claude Haiku 5.5 (Prompts bis 100.000 Tokens) | 0,10 | 0,50 |

Beispiel: 30 Tage × 100 Anfragen × 2.000 Eingabe-/200 Ausgabetokens = 6 Mio. Eingabe + 0,6 Mio. Ausgabe. Textkosten: 1,80 Dollar/OpenAI oder 0,90 Dollar/Anthropic. Annahme: genau diese abgerechneten Tokens, keine zusätzlichen Denk-/Tool-Runden. Bei durchschnittlich 6 Sekunden Cloud-Audio pro Anfrage kommen 300 Minuten × 0,003 Dollar für mini-transcribe = 0,90 Dollar hinzu [7]. Lokale TTS hat keine API-Minutenkosten. Das ist ein Rechenbeispiel, kein garantiertes Monatsbudget.

Verbrauch aus tatsächlichen API-Nutzungswerten und Audiolänge zählen, Ausgabe kurz halten, Kontext begrenzen. Warnschwelle und lokale Sperrschwelle konfigurierbar; Schätzung kennzeichnen. Keine accountweite Kostengarantie bei Schlüsselverwendung außerhalb der App.

## 10. Umsetzung im bestehenden Projekt

Vorhanden: `ui/panels/VoicePanel.kt` als visuelles Overlay, `data/Profiles.kt` mit Demo-Profilen und Face-Anmeldequelle, Home-Assistant-, Timer-, Musik- und lesender Kalendercode. `data/FaceStore.kt` verwaltet Startbildschirm-Designs („Faces“), keine biometrischen Vorlagen; nicht dafür umnutzen.

Neue Zuständigkeiten (Vorschlag):

- `assistant/AssistantCoordinator`: Zustandsmaschine, Abbruch, Sitzungs-/Profilbindung.
- `assistant/AudioController`, `WakeWordEngine`, `SpeechRecognizer`, `SpeechOutput`: Audio und austauschbare Sprachbausteine.
- `assistant/AiProvider`, `OpenAiProvider`, `AnthropicProvider`: normalisierte Text-/Tool-Streams.
- `assistant/ActionDispatcher`: geprüfte Adapter zu vorhandenen Funktionen.
- `identity/CameraAnalyzer`, `FaceMatcher`, `FaceTemplateStore`, `IdentityCoordinator`: lokale Erkennung und Stabilisierung.
- `data/ProfileStore`: persistente eigene Profile, Gastzustand, Kalenderzuordnung; ersetzt den Demo-only-Store. Löschen entfernt Bild, Gesichts- und Stimmvorlage.
- Compose-Einstellungen und bestehendes VoicePanel an beobachtbare Zustände anbinden. Kamerabilder/Audiopuffer nicht im UI-State halten.

Aktuelle fremde/unfertige Änderungen, insbesondere Musik, werden nicht Teil einer beiläufigen Planänderung. Spätere Adapter gegen den dann aktuellen Musikstand prüfen.

## 11. Reihenfolge und überprüfbare Fertigkriterien

1. **Geräte- und Modellprobe:** tatsächliches Gerät identifizieren; Kamera/Mikrofon, Echo, Offline-Sprachpaket prüfen; Wakeword-/Gesichtsmodellrechte und konkrete Dateien festlegen. Output: reproduzierbare Kandidaten und gemessene Grenzen.
2. **Assistent per Tippen:** Anbieter/Schlüssel, Transkription, TTS, Overlay, Abbruch, Timer/Licht/Navigation. Fertig, wenn reale Ergebnisse angezeigt, Fehler verständlich behandelt und Aktionen nicht doppelt ausgelöst werden. Aufgeteilt: zuerst rein lokal ohne Cloud, siehe [Sprache Phase 1](VOICE-PHASE1.md), danach Anbieter/Schlüssel und LLM, siehe [KI Phase 2](AI-PHASE2.md).
3. **Lokales Wakeword:** exklusiver Audiozugriff, VAD, Musikabsenkung, sichtbares Folgefragefenster. Vor Upload prüfen, dass Bereitschaft keinen Raumton an KI-Anbieter sendet. Wakeword selbst umgesetzt, siehe [Wakeword](WAKEWORD.md); VAD und Folgefragefenster offen.
4. **Profile und Anwesenheit:** echte Profile, Gastansicht, Kalenderzuordnung, CameraX/ML Kit, Verbergen bei Abwesenheit und mehreren Personen.
5. **Identität:** Einlernen, verschlüsselte Vorlagen, lokaler Vergleich, unsichere Zuordnung/Gruppen/Profilwechsel. Keine private Antwort an neu auftauchendes Profil fortsetzen. Umgesetzt zusammen mit CameraX/ML Kit aus Schritt 4, siehe [Gesichtserkennung](../FACE-IDENTITY.md); Abnahme am Gerät offen.
6. **Dauerbetrieb:** Ressourcen, Temperatur, WLAN-Abbruch, Bildschirmdimmung, Appwechsel, Neustart, Musikparallelbetrieb; erst danach optional Sprachunterbrechen, eigenes Wakeword und Realtime.

Gezielte automatische Tests für Zustandsübergänge, Toolvalidierung/Deduplizierung, Profilisolation und Timeoutverhalten. Native Builds/Lint je nach Implementierung. Kein Browser nötig für diese native Funktion.

Vorläufige Abnahmeziele, am Gerät zu bestätigen: mindestens 90 % Wakeword-Treffer in je 30 Versuchen bei 1 m und 3 m unter definierten ruhigen Bedingungen; Musik separat protokollieren. Höchstens eine unbeabsichtigte Aktivierung in 8 Stunden Haushaltsaudio als erster Test. Gesicht: pro Person mindestens 20 getrennte Annäherungen bei verschiedenen Lichtverhältnissen, keine falschen Profilwechsel in dieser kleinen Testreihe, zusätzliche unbekannte Personen und Gruppen prüfen. Diese Stichproben sind keine statistische Sicherheitsgarantie. Antwortlatenz ab Satzende als Median/P95 messen; vorläufiges Ziel für einfache Anfragen Median unter 3 Sekunden, keine Zusage vor Messung. Zwei Stunden gemeinsamer Betrieb ohne Absturz, Audioaussetzer oder fortschreitenden Speicheranstieg; anschließend längerer Alltagstest.

## Quellen

1. Android Hintergrunddienste: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
2. Android SpeechRecognizer: https://developer.android.com/reference/android/speech/SpeechRecognizer
3. openWakeWord, Modelle/Sprachen/Lizenzen: https://github.com/dscripka/openWakeWord
4. Porcupine Android: https://picovoice.ai/docs/quick-start/porcupine-android/
5. ML Kit Face Detection: https://developers.google.com/ml-kit/vision/face-detection
6. InsightFace Modelllizenzen: https://github.com/deepinsight/insightface
7. OpenAI API-Preise: https://developers.openai.com/api/docs/pricing
8. Claude Haiku 5.5: https://platform.claude.com/docs/en/models/haiku-5-5/overview
