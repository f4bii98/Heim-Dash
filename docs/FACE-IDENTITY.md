# Gesichtserkennung: Profil automatisch wählen

Stand 28.10.2026. Umsetzung der Identitäts-Schritte 4 und 5 aus dem [KI- und Sprachplan](AI-VOICE-IDENTITY-PLAN.md), Abschnitt 7. Auf dem Honor Pad noch nicht abgenommen.

## Verhalten

- Einstellungen → **Personen**: Gesamtschalter „Gesichtserkennung“ (Standard aus), Kamerafreigabe wie beim Mikrofon, Modell laden, Genauigkeit „Großzügig / Normal / Streng“ und pro Profil „Einlernen“, „Neu einlernen“, „Löschen“.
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

Die Haushaltsansicht ist das Pseudoprofil `HouseholdProfile` („Zusammen“, Haus-Symbol). Es gehört nicht zu `ProfileStore.profiles` und wird nicht gespeichert. Persönliche Inhalte gibt es derzeit noch nicht pro Profil; sobald es sie gibt, blendet die Haushaltsansicht sie aus.

## Pipeline

`CameraX ImageAnalysis (≈640×480, YUV) → ML Kit (Gesicht, Augen, Nase, Mundwinkel) → Qualitätsprüfung → Ausrichtung auf 112×112 → SFace (ONNX Runtime) → Kosinus gegen Profilvorlagen → IdentityTracker → ProfileStore`

- Gedrosselt auf 2 Bilder/s ohne Gesicht und 5 Bilder/s mit Gesicht (`STRATEGY_KEEP_ONLY_LATEST`, übrige Bilder werden sofort geschlossen). Alles läuft auf einem eigenen Hintergrund-Thread.
- **Ausrichtung** (`FaceAligner`): Ähnlichkeitstransformation (kleinste Quadrate) der fünf Punkte auf das übliche ArcFace-Raster, ohne Nase/Mund nur über die Augen. Die Punkte werden nach Bildposition geordnet, nicht nach ML Kits links/rechts. Abgetastet werden nur die 112×112 Zielpixel direkt aus den YUV-Ebenen, mitsamt Drehung des Sensorbilds. Es gibt keine Bitmap und keine Umwandlung des ganzen Bilds.
- **Qualität**: Gesicht mindestens 80 px breit, Kopfdrehung höchstens 32°, Nicken 25°, Neigung 30°, mittlere Helligkeit 40–220, Laplace-Varianz mindestens 25.
- **Vergleich** (`FaceMatcher`): Kosinus gegen die gemittelte, normierte Vorlage je Profil. Zugeordnet wird nur über der Schwelle (Großzügig 0,36, Normal 0,42, Streng 0,50; OpenCV nennt 0,363) und mit mindestens 0,06 Abstand zum zweitbesten Profil.
- **Keine Allokationen pro Bild** im eigenen Code: Tensor, Merkmalsvektor, Punkte und ONNX-Ein-/Ausgaben liegen fest im Analyzer. ML Kit legt intern Objekte an, das lässt sich nicht vermeiden.

## Einlernen

Kameravorschau nur während der Aufnahme. 8 Aufnahmen: 3 frontal, 2 leicht zur einen, 2 zur anderen Seite (8–32° Drehung), 1 wieder frontal. Fast gleiche Bilder (Kosinus über 0,97) und Bilder in weniger als 450 ms Abstand zählen nicht. Die Hinweise helfen dabei („Etwas näher kommen“, „Zu dunkel“, „Bitte nur eine Person vor der Kamera“). Gespeichert wird nur der Mittelwert.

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

## Offen

- Abnahme am Gerät (Plan, Abschnitt 11): je Person 20 Annäherungen bei verschiedenem Licht, Unbekannte und Gruppen, Schwellen nachstellen. Leistungsaufnahme und Temperatur im Dauerbetrieb messen.
- „Profil mit einer neuen Aufnahme prüfen“ (Plan, Abschnitt 3, Punkt 8) gibt es noch nicht.
- Persönliche Inhalte pro Profil verbergen, wenn die Person 5 s verschwunden ist. Dafür fehlen noch Profilinhalte.
- Kamera in der Einrichtung und unter „Freigaben“ anbieten (`Setup.kt`).
- Identitätskontext an laufende Sprachsitzungen binden (Plan, Abschnitt 4).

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
