# Drittanbieter-Hinweise

| Komponente | Verwendung | Lizenz | Quelle |
| --- | --- | --- | --- |
| Inter | Schrift (`android/app/src/main/res/font/inter.ttf`) | SIL Open Font License 1.1 – Text in [licenses/Inter-OFL.txt](Inter-OFL.txt) | https://github.com/rsms/inter |
| Material Symbols Rounded | Icons (`android/app/src/main/res/drawable/ic_*.xml`, u. a. `ic_wallpaper.xml`) | Apache License 2.0 | https://github.com/google/material-design-icons |
| AndroidX / Jetpack Compose | App-Framework | Apache License 2.0 | https://developer.android.com/jetpack/androidx |
| ONNX Runtime | `1.31.1`, Inferenz für Wakeword (`assistant/wake/`), Gesichts- und Stimmmerkmale (`identity/`) | MIT License | https://github.com/microsoft/onnxruntime |
| microWakeWord-Modelle (ESPHome) | `okay_nabu`, `hey_jarvis`, `alexa`, `hey_mycroft` aus `esphome/micro-wake-word-models`, Commit `40ff33f`, in der APK unter `assets/microwakeword/` (mit NOTICE). Die Audio-Vorverarbeitung ist eigener Kotlin-Code nach dem TensorFlow-Lite-Micro-Frontend und KISS FFT | Apache License 2.0 (Modelle), Apache 2.0 (TFLM-Frontend), BSD-3 (KISS FFT) | https://github.com/esphome/micro-wake-word-models, https://github.com/kahrendt/microWakeWord |
| LiteRT | `1.4.0`, Laufzeit für microWakeWord | Apache License 2.0 | https://github.com/google-ai-edge/LiteRT |
| openWakeWord-Modelle | Melspektrogramm, Embedding und vortrainierte Wörter aus Release `v0.5.1`; **nicht im Repository oder in der APK**, werden beim Einschalten auf das Gerät geladen. Die Pipeline ist eigener Code nach openWakeWord (Apache 2.0) | Wortmodelle CC BY-NC-SA 4.0 (nur nicht kommerziell); siehe [docs/WAKEWORD.md](../docs/archiv/WAKEWORD.md) | https://github.com/dscripka/openWakeWord |
| CameraX | `1.6.2`, Kamerabild für die Gesichtserkennung (`identity/`) | Apache License 2.0 | https://developer.android.com/jetpack/androidx/releases/camera |
| ZXing Core | `3.5.3`, QR-Code mit der Adresse der Upload-Seite für „Fotos senden“ (`data/PhotoDrop.kt`) | Apache License 2.0 | https://github.com/zxing/zxing |
| ML Kit Face Detection | `16.1.7` (gebündelt, offline), findet Gesichter und Augen; Nutzungsstatistik im Manifest abgeschaltet | Proprietär, [ML Kit Terms](https://developers.google.com/ml-kit/terms); nicht quelloffen, siehe [docs/FACE-IDENTITY.md](../docs/FACE-IDENTITY.md) | https://developers.google.com/ml-kit/vision/face-detection |
| SFace (OpenCV Model Zoo) | `face_recognition_sface_2021dec_int8.onnx`, Commit `088c357`; Merkmalsvektoren fürs Gesicht. **Nicht im Repository oder in der APK**, wird beim Einschalten geladen | Apache License 2.0 | https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface |
| 3D-Speaker ERes2Net (VoxCeleb) | `3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx` aus dem sherpa-onnx-Release `speaker-recongition-models`; Sprecher-Embeddings. **Nicht im Repository oder in der APK**, wird beim Einschalten geladen. Fbank-Berechnung als eigener Code nach kaldi-native-fbank/sherpa-onnx (Apache 2.0) | Apache License 2.0 | https://github.com/modelscope/3D-Speaker, https://github.com/k2-fsa/sherpa-onnx |
| sherpa-onnx | `1.13.8`, AAR `sherpa-onnx-static-link-onnxruntime` aus dem GitHub-Release; lokale Spracherkennung (`assistant/stt/`). Enthält ONNX Runtime 1.28.2 (MIT) fest eingebaut | Apache License 2.0 | https://github.com/k2-fsa/sherpa-onnx |
| Kroko ASR Deutsch | Streaming-Zipformer `sherpa-onnx-streaming-zipformer-de-kroko-2025-08-06`, Hugging Face Commit `887db3d`. **Nicht im Repository oder in der APK**, wird auf Wunsch geladen | CC BY-SA (Banafo); siehe [docs/LEGAL.md](../docs/LEGAL.md) | https://huggingface.co/Banafo/Kroko-ASR |
| NVIDIA NeMo FastConformer Deutsch | `stt_de_fastconformer_hybrid_large_pc`, int8-Transducer-Export von sherpa-onnx, Hugging Face Commit `df32693`. **Nicht im Repository oder in der APK**, wird auf Wunsch geladen | CC BY 4.0 | https://huggingface.co/nvidia/stt_de_fastconformer_hybrid_large_pc |
| Piper-Stimme „Thorsten“ | `vits-piper-de_DE-thorsten-high` (Commit `d0d70c9`) und `-medium` (Commit `da8bed7`), Export von sherpa-onnx. **Nicht im Repository oder in der APK**, wird auf Wunsch geladen | Datensatz CC0 (Thorsten-Voice); siehe [docs/LEGAL.md](../docs/LEGAL.md) | https://github.com/thorstenMueller/Thorsten-Voice, https://huggingface.co/rhasspy/piper-voices |
| espeak-ng-Sprachdaten | Deutsche Ausspracheregeln für Piper, mit der Stimme geladen. **Nicht im Repository oder in der APK** | GPL-3.0 | https://github.com/espeak-ng/espeak-ng |
| Silero VAD | `silero_vad.onnx` (v4) aus dem sherpa-onnx-Release `asr-models`; Sprachaktivität für die lokale Spracherkennung. **Nicht im Repository oder in der APK** | MIT License | https://github.com/snakers4/silero-vad |
| Vitro | Commit `3384d04`, Quellcode in `android/app/src/main/java/io/github/itshedimisawi/vitro/`, Glas-Shader für Squircle-Ecken angepasst (siehe `NOTICE-HeimDash.md` dort); Liquid Glass der Kacheln auf dem Hauptbildschirm und der Scheibe des App-Rasters | Apache License 2.0 – Text in [licenses/Apache-2.0.txt](Apache-2.0.txt) | https://github.com/itshedimisawi/vitro |
| HouseView | Hintergrund-Geometrie und Farben (`ui/components/Backdrop.kt`), nach Kotlin portiert | MIT License, Copyright (c) 2026 dandoingdev – Text in [licenses/HouseView-MIT.txt](licenses/HouseView-MIT.txt) | https://github.com/dandoingdev/HouseView |

## Direkte YouTube-Music-Anbindung

Die kombinierte Android-App steht unter GPL-3.0-only. Frühere Apache-2.0-Beiträge behalten ihre ursprünglichen Lizenzhinweise (`licenses/Apache-2.0.txt`); vorhandene MIT-, Apache- und OFL-Komponenten behalten ihre jeweiligen Bedingungen.

| Komponente | Version / Herkunft | Verwendung | Lizenz |
| --- | --- | --- | --- |
| [InnerTubeX](https://github.com/MetrolistGroup/innertubex) | `v0.11.0`, Commit `9276796` | YouTube-Music-API und Streamauflösung | GPL-3.0 |
| [QuackJS](https://github.com/MetrolistGroup/quackjs) | `0.1.0`, transitiv durch InnerTubeX | Kotlin-Player-Skriptverarbeitung | GPL-3.0, siehe veröffentlichtes POM und Upstream-Lizenz |
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | Commit `6d08504262de76a4ba841dc24489a754e2f48e4f` | `data/ytmusic/potoken/*.kt` und `assets/po_token.html` | GPL-3.0; Lizenztext: `licenses/Metrolist-GPL-3.0.txt` |
| [AndroidX Media3](https://github.com/androidx/media) | `1.10.0` | ExoPlayer, HLS, Mediensitzung und Benachrichtigung | Apache-2.0 |
| [Ktor](https://github.com/ktorio/ktor) | `3.6.0` | API-Transport | Apache-2.0 |
| [OkHttp / Okio](https://github.com/square/okhttp) | Über Gradle aufgelöst | HTTP und Puffer | Apache-2.0 |
| [kotlinx.serialization / coroutines](https://github.com/Kotlin/kotlinx.serialization) | Über Gradle aufgelöst | JSON und asynchrone Verarbeitung | Apache-2.0 |

Die Metrolist-Dateien wurden am 24.10.2026 angepasst: eigenes Package, entfernte Metrolist-/Proxy-/BuildConfig-/Timber-Abhängigkeiten, keine Konsolen- oder Token-Protokollierung, eingeschränkter WebView-Zugriff, begrenzte Netzwerkantworten, keine Redirects bei Token-Anfragen, sichere JavaScript-Stringkodierung und Freigabe abgebrochener Token-Anfragen. Die lokale HTML-Datei enthält den BotGuard-Client aus demselben Quellstand. Google-Challengecode wird erst zur Laufzeit geladen, nicht mit dem Projekt ausgeliefert.

Die Gradle-Abhängigkeiten sind keine Kontozugangsdaten. Die öffentlichen Clientkennungen der Token-Referenzimplementierung gehören zum YouTube-Protokoll, nicht zu einem persönlichen Google-Cloud-Projekt.

## Optionale externe Home-Assistant-Integration

[KoljaWindeler/ytube_music_player](https://github.com/KoljaWindeler/ytube_music_player) ist eine separat zu installierende Serverintegration. Ihr Code und ihre Abhängigkeiten werden hier nicht ausgeliefert oder unter die HeimDash-Lizenz gestellt. Im geprüften Snapshot `8aa412fb8b87552fdb594d9cd5db15f342c83a39` wurde keine Lizenzdatei gefunden. Der generische HeimDash Tablet Player ist eigener Code.

Der lokale Testserver benötigt das separat installierte, nur für Tests verwendete Python-Paket [websockets](https://github.com/python-websockets/websockets) (BSD 3-Clause); es wird nicht in die App oder HA-Integration eingebunden.

## Logos der Paketdienste

Die Paket-Kachel kennzeichnet Sendungen mit den Logos der Paketdienste. Die Dateien stammen von Wikimedia Commons und sind Marken ihrer Inhaber; sie dienen nur der Kennzeichnung des jeweiligen Dienstes, nicht als Hinweis auf eine Verbindung zu HeimDash.

| Datei | Quelle | Marke |
| --- | --- | --- |
| `res/drawable/logo_amazon.xml` | [Amazon_icon.svg](https://commons.wikimedia.org/wiki/File:Amazon_icon.svg) | Amazon.com, Inc. |
| `res/drawable-nodpi/logo_dhl.png` | [DHL_Logo.svg](https://commons.wikimedia.org/wiki/File:DHL_Logo.svg) | Deutsche Post AG |
| `res/drawable-nodpi/logo_dpd.png` | [DPD_logo_(2015).svg](https://commons.wikimedia.org/wiki/File:DPD_logo_(2015).svg) | DPD Group |
| `res/drawable-nodpi/logo_gls.png` | [GLS_Logo_2021.svg](https://commons.wikimedia.org/wiki/File:GLS_Logo_2021.svg) | General Logistics Systems B.V. |
| `res/drawable-nodpi/logo_hermes.png` | [Hermes_Logo_2008.svg](https://commons.wikimedia.org/wiki/File:Hermes_Logo_2008.svg) | Hermes Germany GmbH |
| Foto „BMW iX5 Hydrogen“ | Beispielbild des Autos in der Demo (`android/app/src/main/res/drawable-nodpi/demo_car.png`), vom Hintergrund freigestellt und verkleinert | CC0 1.0 (gemeinfrei, kein Hinweis nötig) | https://commons.wikimedia.org/wiki/File:BMW_iX5_Hydrogen_JMS_2025.jpg (Foto: TTTNIS) |
