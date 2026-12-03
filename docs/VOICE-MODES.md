# Sprache: drei Modi

Stand 08.11.2026. Einstellungen → Sprache fragt zuerst nur eines: **Wie soll das Tablet zuhören?**

| Modus | Was passiert | Was darunter steht |
|---|---|---|
| **Aus** | Keine Sprachsteuerung. Das Wakeword hört nicht zu, Herunterziehen öffnet überall das Kontrollzentrum. | nichts |
| **Home-Assistant-Satellit** | ESPHome-Sprachsatellit ([SATELLITE.md](SATELLITE.md)). Das Tablet erkennt das Wakeword selbst und streamt danach an Home Assistant. Home Assistant versteht und antwortet. | Verbindung, „Antworten über“, Lautsprecher, Wakeword |
| **Auf dem Tablet** | HeimDashs eigener Assistent, alles auf dem Gerät. Nur Fragen, die die lokalen Befehle nicht abdecken, gehen an den KI-Anbieter. | Einrichten (solange etwas fehlt), Wakeword, Raum, Antworten, Erweitert |

Gespeichert als `VoicePrefs.mode` (`VoiceMode`). Ohne gespeicherten Wert gilt: Satellit, wenn er an war, sonst „Auf dem Tablet“.

## Feste Engines

Nach den Tests ([SPEECH-RECOGNITION.md](archiv/SPEECH-RECOGNITION.md), [WAKEWORD.md](archiv/WAKEWORD.md)) gibt es keine Auswahl mehr:

- **Wakeword:** microWakeWord (Modelle in der APK). openWakeWord und das Wakeword über Home Assistant sind entfernt. Ein altes openWakeWord-Wort wird beim Laden zum gleichnamigen microWakeWord-Wort.
- **Spracherkennung:** sherpa-onnx mit Kroko. Androids Erkenner, OpenAI und Home Assistant (Whisper) sind entfernt.
- **Stimme:** Piper (Thorsten). Androids Stimme springt nur ein, solange Piper noch lädt. Die Stimme von OpenAI ist entfernt.

„Einrichten“ lädt Kroko und die Piper-Stimme mit einem Knopf als „Sprachpaket“.
