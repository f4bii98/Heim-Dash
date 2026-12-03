# Gesichts- und Stimmerkennung: Profil automatisch wählen

Stand 3.12.2026. Umsetzung der Identitäts-Schritte 4 und 5 aus dem [KI- und Sprachplan](archiv/AI-VOICE-IDENTITY-PLAN.md) (historisch), Abschnitt 7. Zeiten und Schwellen sind weiterhin Startwerte, die am Gerät nachzustellen sind.

## Verhalten

- Einstellungen → **Personen**, Gruppe „Erkennung“: Gesamtschalter „Gesichtserkennung“ (Standard aus), Kamerafreigabe wie beim Mikrofon, Modell laden und Genauigkeit „Großzügig / Normal / Streng“.
- Eingelernt wird pro Person im Personen-Onboarding (`ui/settings/PersonOnboarding.kt`, Schritt „Gesicht“). Es läuft bei einer neuen Person in der Einrichtung und lässt sich später unter Einstellungen → Personen → *Person* → „Gesicht“ einzeln öffnen.
- Die Kamera läuft nur, solange HeimDash sichtbar ist, die Erkennung an ist und mindestens ein Profil eingelernt ist. Oben in der Mitte steht dann ein Hinweis „Kamera“ mit grünem Punkt.
- Ist der Bildschirm 2 Minuten abgedunkelt, pausiert die Kamera. Berührung oder Wakeword heben das Abdunkeln und damit die Pause auf.

| Situation | Verhalten |
| --- | --- |
| Bekannte Person | Nach 3 gleichen, sicheren Treffern in Folge (bei 5 Bildern/s etwa 0,6 s, Lücke höchstens 1,5 s) meldet HeimDash das Profil mit `SignInSource.Face` an. Die Begrüßung blendet den Namen über. |
| Unbekannte Person | Ebenso stabil: Haushaltsansicht. Keine automatische Registrierung, kein Nachlernen. |
| Mehrere Personen | Haushaltsansicht; keine Entscheidung nach dem größten Gesicht. Die Profilwahl zeigt alle Personen als Chips. |
| Niemand für 15 s | Haushaltsansicht. |
| Profil von Hand gewählt | Keine automatischen Wechsel, bis 15 s niemand zu sehen war. |
| Unscharf, zu klein, gedreht, zu dunkel | Zählt als anwesend, wird aber keinem Profil zugeordnet. |
| Kamera belegt oder entzogen | Hinweis in den Einstellungen, Haushaltsansicht statt veralteter Identität. |

Nach jedem Wechsel gelten 8 s Ruhezeit gegen Flackern. Alle Zeiten und Schwellen sind Startwerte (`IdentityTracker`, `FaceIdentity`), die am Gerät mit echten Annäherungen nachzustellen sind.

Die Haushaltsansicht ist das Pseudoprofil `HouseholdProfile` („Zusammen“, Haus-Symbol). Es gehört nicht zu `ProfileStore.profiles` und wird nicht gespeichert. Persönliche Inhalte wie eigene Kalender und Musikkonten blendet die Haushaltsansicht aus.

## Pipeline

`CameraX ImageAnalysis (≈640×480, YUV) → ML Kit (Gesicht, Augen, Nase, Mundwinkel) → Qualitätsprüfung → Ausrichtung auf 112×112 → SFace (ONNX Runtime) → Kosinus gegen Profilvorlagen → IdentityTracker → ProfileStore`

- Gedrosselt auf 2 Bilder/s ohne Gesicht und 5 Bilder/s mit Gesicht (`STRATEGY_KEEP_ONLY_LATEST`, übrige Bilder werden sofort geschlossen). Alles läuft auf einem eigenen Hintergrund-Thread.
- **Ausrichtung** (`FaceAligner`): Ähnlichkeitstransformation (kleinste Quadrate) der fünf Punkte auf das übliche ArcFace-Raster, ohne Nase/Mund nur über die Augen. Die Punkte werden nach Bildposition geordnet, nicht nach ML Kits links/rechts. Abgetastet werden nur die 112×112 Zielpixel direkt aus den YUV-Ebenen, mitsamt Drehung des Sensorbilds. Es gibt keine Bitmap und keine Umwandlung des ganzen Bilds.
- **Qualität**: Gesicht mindestens 80 px breit, Kopfdrehung höchstens 32°, Nicken 25°, Neigung 30°, mittlere Helligkeit 40–220, Laplace-Varianz mindestens 25.
- **Vergleich** (`FaceMatcher`): Kosinus gegen die gemittelte, normierte Vorlage je Profil. Zugeordnet wird nur über der Schwelle (Großzügig 0,36, Normal 0,42, Streng 0,50; OpenCV nennt 0,363) und mit mindestens 0,06 Abstand zum zweitbesten Profil.
- **Keine Allokationen pro Bild** im eigenen Code: Tensor, Merkmalsvektor, Punkte und ONNX-Ein-/Ausgaben liegen fest im Analyzer. ML Kit legt intern Objekte an, das lässt sich nicht vermeiden.

## Einlernen

Kameravorschau nur während der Aufnahme (`EnrollmentCard`). 8 Aufnahmen: 3 frontal, 2 leicht zur einen, 2 zur anderen Seite (8–32° Drehung), 1 wieder frontal. Echte Doppel (Kosinus über 0,995) und Bilder in weniger als 450 ms Abstand zählen nicht. Die Hinweise helfen dabei („Etwas näher kommen“, „Zu dunkel“, „Bitte nur eine Person vor der Kamera“). Gespeichert wird nur der Mittelwert.

**Auslöser von Hand:** Findet die Automatik keine passende Kopfhaltung, nimmt „Zusätzliche Aufnahme“ (`FaceIdentity.captureNow`) das nächste brauchbare Gesicht trotzdem. Es zählt dann für den aktuellen Schritt, ohne Prüfung von Kopfdrehung und Mindestabstand. Echte Doppel werden auch hier verworfen. Kommt gar kein Bild an, etwa weil die Kamera belegt ist, steht dort „Erneut versuchen“.

## Datenschutz

- Gespeichert werden nur die gemittelten Merkmalsvektoren (128 Werte je Profil), mit AES-GCM verschlüsselt, Schlüssel im Android Keystore (`SecretStore`, Eintrag `face_templates`). Keine Bilder, keine Einzelaufnahmen, nichts in Logs. `allowBackup` ist aus.
- Jede Vorlage trägt die Modellversion. Bei einem anderen Modell werden alte Vektoren verworfen, die Einstellungen bitten um neues Einlernen.
- ML Kit würde Nutzungsstatistiken über Googles Datatransport/Clearcut senden. Das Backend ist im Manifest entfernt, die Ereignisse werden lokal verworfen. Bilder sendet ML Kit nicht.
- Komfortfunktion, keine sichere Anmeldung: Ein Foto oder Display kann die normale RGB-Kamera täuschen.

## Modell: Auswahl und Lizenz

**SFace** aus dem [OpenCV Model Zoo](https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface), Datei `face_recognition_sface_2021dec_int8.onnx`. Laut README eine MobileFaceNet-Architektur, trainiert mit dem SFace-Verlust ([Paper](https://arxiv.org/abs/2205.12010)). Lizenz des Modellordners: **Apache 2.0**. Genauigkeit laut README auf LFW: 99,40 % (fp32), 99,32 % (int8).

| | |
| --- | --- |
| Quelle | `https://github.com/opencv/opencv_zoo/raw/088c3571ec70df15100a5e4c26894d95951e92e9/models/face_recognition_sface/face_recognition_sface_2021dec_int8.onnx` |
| SHA-256 | `2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a` |
| Größe | 9 896 933 Bytes |
| Ein-/Ausgabe | `data` [1, 3, 112, 112] RGB 0–255 → `fc1` [1, 128] |

Warum dieses Modell:
- Die in Beispielprojekten verbreiteten MobileFaceNet-`.tflite`-Dateien haben meist keine nachvollziehbare Herkunft oder Lizenz. InsightFace-Gewichte sind nur für nicht kommerzielle Forschung freigegeben (Plan, Abschnitt 7).
- SFace hat eine klare Apache-2.0-Lizenz, eine dokumentierte Herkunft und dieselbe Kette wie das Referenzprojekt OnDevice-Face-Recognition-Android (Erkennen, Ausrichten, Embedding, Kosinus).
- ONNX statt TFLite: ONNX Runtime ist für das Wakeword schon in der App. LiteRT wäre eine zweite native Laufzeit.
- int8 statt fp32: 9,9 statt 38,7 MB bei kaum geringerer Genauigkeit.

Wie die Wakeword-Modelle liegt es nicht in der APK. Es wird beim Einschalten oder ersten Einlernen nach `filesDir/faces/` geladen und nur mit passender Prüfsumme übernommen. Die Trainingsdaten (u. a. öffentliche Gesichtsdatensätze) haben eigene Bedingungen. Vor einer kommerziellen Weitergabe ist das gesondert zu prüfen.

**ML Kit Face Detection** (gebündelt, `com.google.mlkit:face-detection:16.1.7`) arbeitet offline. Es ist nicht quelloffen und steht unter den ML-Kit-Nutzungsbedingungen von Google, siehe Drittanbieter-Hinweise. Der Detektor sitzt an einer Stelle im `Analyzer` von `FaceIdentity`. Ein freier Ersatz wäre YuNet aus demselben Model Zoo (MIT, ONNX, liefert ebenfalls fünf Punkte).

## Stimmerkennung

Einstellungen → Personen → **Stimmerkennung** (Standard aus) und Abschnitt „Stimmen“ mit Einlernen, Neu einlernen und Löschen pro Profil.

**Audioquelle: kein eigener Recorder.** Das Mikrofon gehört weiter `WakeWordEngine`. Sie hält einen RAM-Ringpuffer mit den letzten 2 s (nur, wenn die Stimmerkennung ihn abnimmt). Beim erkannten Wakeword übergibt sie ihn noch auf dem Aufnahme-Thread an `SpeakerIdentity.onWakeAudio`, die ihn in einen festen Puffer kopiert. Ausgewertet wird also die Äußerung „Hey Jarvis“ samt dem, was unmittelbar davor kam.

Abweichung vom Auftrag: Die 2–3 s *nach* dem Wakeword bis Satzende sind nicht erreichbar. Danach gibt die Engine das Mikrofon an Androids `SpeechRecognizer` ab, der es selbst öffnet und kein Audio herausgibt. Das ginge erst, wenn HeimDash den Recorder behält und die Erkennung über `RecognizerIntent.EXTRA_AUDIO_SOURCE` (ab Android 13) speist. Das ist ein Umbau des Sprachablaufs und gehört nicht in diesen Schritt.

**Pipeline**: höchstens 30 % der 2 s still → Kaldi-Fbank (80 Bänder, wie sherpa-onnx) → ERes2Net (ONNX Runtime) → Kosinus gegen die gemittelte Vorlage je Profil. Einmal pro Äußerung, auf einem eigenen Hintergrund-Thread. Läuft noch eine Auswertung, wird die nächste Äußerung übersprungen. Merkmale, Tensoren und Audio liegen fest im Objekt.

**Einlernen**: vier vorgegebene Sätze, zusammen etwa 15 s, der erste enthält das Wakeword. Jeder Satz wird bis zu 6 s aufgenommen, mit Pegelanzeige und „Fertig gelesen“. Die Frames liefert dieselbe `WakeWordEngine` (`capture`), solange hört sie nicht auf das Wort. Aus jeder Aufnahme zählen die mindestens halb gesprochenen 2-s-Fenster (alle 0,5 s), damit die Vorlage zur kurzen Äußerung beim Wakeword passt. Zu leise oder zu kurz: derselbe Satz noch einmal. Gespeichert wird nur der Mittelwert, verschlüsselt im eigenen Eintrag `voice_templates`, mit Modellversion.

**Schwelle**: 0,60 mit mindestens 0,10 Abstand zum zweitbesten Profil (`VoiceThresholds`). Das ist bewusst höher als beim Gesicht. In einer kleinen Stichprobe mit den sherpa-onnx-Testaufnahmen lagen bei 2 s gleiche Sprecher im Median bei 0,66 (Minimum 0,52), fremde höchstens bei 0,38. Mit Aufnahmen am Gerät nachzustellen.

### Gesicht und Stimme kombiniert

`IdentityResolver`, einmal pro Gespräch (`PersonIdentity.resolve`, aufgerufen von `AssistantCoordinator` beim ersten Verstehen):

1. Bekanntes Gesicht stabil erkannt (3 Treffer, Bild höchstens 2 s alt): dieses Profil, auch gegen eine abweichende Stimme.
2. Sonst ein von Hand gewähltes Profil.
3. Mehrere oder eine unbekannte Person vor der Kamera: unsicher, auch bei passender Stimme.
4. Ohne verwertbares Gesicht (aus, niemand, unklar): die Stimme, aber nur über der sicheren Schwelle.
5. Sonst unsicher.

Das Ergebnis steht als `AssistantCoordinator.identity` (`Identified(profil, via)` oder `Uncertain(grund)`) bis zum nächsten Gespräch fest, auch wenn die Kamera inzwischen jemand anderen sieht. Die Stimme zu einem Wakeword wird beim Abholen verbraucht und gilt höchstens 20 s. Ein später angetipptes Gespräch bekommt sie nicht.

Persönliche Befehle (Kalender, Favoriten) gibt es im Sprachablauf noch nicht. Wer sie baut, liest `assistant.identity`. Bei `Uncertain` gibt es keine persönlichen Daten, sondern eine kurze Rückfrage („Für wen?“ mit Profilwahl über `AssistantState.Choose`).

### Modell: Auswahl und Lizenz

**3D-Speaker ERes2Net, VoxCeleb, 16 kHz** (Alibaba DAMO, [ModelScope iic/speech_eres2net_sv_en_voxceleb_16k](https://www.modelscope.cn/models/iic/speech_eres2net_sv_en_voxceleb_16k/summary), Apache 2.0), in der ONNX-Fassung von sherpa-onnx.

| | |
| --- | --- |
| Quelle | `https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx` |
| SHA-256 | `c59158379255ad66e161679cca6af8d52d51e389e3224ab7d7a7baae295c2db5` (gleich der `checksum.txt` des Release) |
| Größe | 26 485 263 Bytes |
| Ein-/Ausgabe | `x` [N, T, 80] Fbank → `embedding` [N, 192]; Metadaten `normalize_samples=1`, `feature_normalize_type=global-mean` |

Warum dieses Modell: Es ist das kleinste Modell im Release mit klarer Apache-2.0-Lizenz. Es wurde auf VoxCeleb trainiert, also auf vielen Sprachen und nicht nur Chinesisch. Mit 26,5 MB liegt es knapp über dem Ziel von 25 MB. Kleiner sind nur NeMo SpeakerNet (23 MB, andere Lizenzlage) und selbst quantisierte Fassungen, die man selbst hosten müsste. Es wird beim Einschalten geladen, nicht mit der APK ausgeliefert.

**sherpa-onnx als Bibliothek nicht eingebunden, nur seine Modelle und seine Merkmalsberechnung.** Das sherpa-onnx-AAR bringt eine eigene `libonnxruntime.so` mit. Sie kollidiert mit der von `onnxruntime-android` 1.31.1, die das Wakeword schon nutzt (gleicher Dateiname, andere Version). Dazu kämen je Architektur weitere native MB. Stattdessen ist die Fbank von kaldi-native-fbank, die sherpa-onnx verwendet, in Kotlin nachgebaut (`SpeakerFeatures`, etwa 150 Zeilen). Das Modell läuft über die vorhandene ONNX Runtime. Geprüft wurde zweifach: In Python liefert die nachgebaute Kette dasselbe Embedding wie `sherpa_onnx.SpeakerEmbeddingExtractor` (Kosinus 0,99999999). Der Unit-Test vergleicht die Kotlin-Merkmale mit kaldi-native-fbank (Abweichung unter 0,002).

## Offen

- Abnahme am Gerät (Plan, Abschnitt 11): je Person 20 Annäherungen bei verschiedenem Licht, Unbekannte und Gruppen, Schwellen nachstellen. Leistungsaufnahme und Temperatur im Dauerbetrieb messen.
- „Profil mit einer neuen Aufnahme prüfen“ (Plan, Abschnitt 3, Punkt 8) gibt es noch nicht.
- Persönliche Inhalte pro Profil verbergen, wenn die Person 5 s verschwunden ist. Dafür fehlen noch Profilinhalte.
- Kamera in der Einrichtung und unter „Freigaben“ anbieten (`Setup.kt`).
- Stimme: Abnahme am Gerät (Schwelle, Abstand, Lautstärke, Musik im Hintergrund). Audio nach dem Wakeword nutzen, sobald HeimDash den Recorder für die Erkennung behält.
- Persönliche Sprachbefehle mit Rückfrage bei `Uncertain`.

## Dateien

| Datei | Inhalt |
| --- | --- |
| `identity/FaceIdentity.kt` | Kamera, ML Kit, Analyzer-Thread, Modi Erkennen/Einlernen, Anbindung an `ProfileStore` |
| `identity/FaceAligner.kt` | Ausrichtung und Abtastung aus YUV, Schärfe und Helligkeit |
| `identity/FaceModel.kt` | Modelldatei, Download mit Prüfsumme, `FaceEmbedder` (ONNX Runtime) |
| `identity/FaceMatcher.kt` | Kosinus, Mittelwert, Schwelle, Abstand, Strenge |
| `identity/IdentityTracker.kt` | Stabilität, Ruhezeit, Abwesenheit, manuelle Sperre |
| `identity/Enrollment.kt` | Aufnahmen beim Einlernen |
| `identity/FaceTemplateStore.kt` | Verschlüsselte Vorlagen mit Modellversion |
| `ui/settings/PeopleSettings.kt` | Einstellungsseite „Personen“ |
| `ui/components/CameraIndicator.kt` | Hinweis bei laufender Kamera |
| `data/Profiles.kt` | `HouseholdProfile`, `ProfileStore.showHousehold()` |
| `identity/IdentityResolver.kt` | Kombination Gesicht/Stimme/manuell, Stimmschwellen |
| `identity/PersonIdentity.kt` | Liest alle Quellen für ein Gespräch |
| `identity/voice/SpeakerFeatures.kt` | Kaldi-Fbank wie sherpa-onnx |
| `identity/voice/SpeakerModel.kt` | Modelldatei, Download, `SpeakerEmbedder` |
| `identity/voice/SpeakerIdentity.kt` | Wakeword-Ringpuffer auswerten, Einlernen über `WakeWordEngine.capture` |
| `identity/voice/VoiceEnrollment.kt` | Sprachaktivität, 2-s-Fenster, Sätze |
| `ui/settings/VoiceIdentitySettings.kt` | Stimmerkennung und Stimmen in „Personen“ |
| `assistant/wake/WakeWordEngine.kt` | Ringpuffer (`onWakeAudio`) und `capture` |
| `assistant/AssistantCoordinator.kt` | `identity` pro Gespräch |
