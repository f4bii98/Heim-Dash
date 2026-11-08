# Tablet als Sprachsatellit von Home Assistant

Stand 7.11.2026. Schalter unter Einstellungen → Sprache → **Home Assistant Satellit**, standardmäßig aus.

## Was es macht

Das Tablet meldet sich wie ein ESPHome-Sprachsatellit (etwa ein ReSpeaker Lite) und erscheint in Home Assistant als eigenes Gerät mit `assist_satellite`-Entität, Pipeline-Auswahl, Wakeword-Auswahl und Durchsagen.

- **Eingeschaltet** führt Home Assistant das Gespräch: Nach dem Wakeword geht das Audio an die Pipeline des Satelliten (Spracherkennung, Gesprächsagent, Sprachausgabe). HeimDashs eigener Assistent und die KI sind dann außen vor. Die Sprachblase zeigt nur an, was Home Assistant meldet (Zuhören, erkannter Text, Antwort).
- **Ausgeschaltet** bleibt alles wie bisher.
- Das Wakeword erkennt weiter das Tablet (Einstellung „Wakeword“ muss an sein). Wählt man in Home Assistant ein anderes Wort, stellt HeimDash auf microWakeWord mit diesem Wort um.
- Fragt Home Assistant zurück (`continue_conversation`), hört das Tablet nach dem Startton ohne Wakeword weiter zu, höchstens fünf Runden.
- Durchsagen (`assist_satellite.announce`) und `assist_satellite.start_conversation` spielt das Tablet ab und zeigt den Text.

## Einrichten

1. Schalter einschalten. Das Tablet öffnet Port 6053 und meldet sich per mDNS als `_esphomelib._tcp`.
2. Home Assistant zeigt unter Einstellungen → Geräte & Dienste „Neues Gerät entdeckt: ESPHome“. Hinzufügen. Klappt die Erkennung nicht: ESPHome-Integration hinzufügen, Host = IP des Tablets (steht in den HeimDash-Einstellungen), Port 6053.
3. Beim Gerät die Pipeline („Assistent“) wählen.

## Technik

- `satellite/EspHomeWire.kt`: Protobuf und Rahmen der ESPHome-API im Klartext, ohne Bibliothek. Unit-Test gegen Bytes aus aioesphomeapi.
- `satellite/HaSatellite.kt`: Server, mDNS, Ablauf eines Laufs. Gemeldete Fähigkeiten: Voice Assistant, Audio über die API (TCP, kein UDP), Durchsagen, Gespräch starten. Kein „Speaker“: Die Antwort holt das Tablet von der URL, die Home Assistant in `TTS_END` schickt, und spielt sie mit `MediaPlayer`. Danach meldet es `VoiceAssistantAnnounceFinished`.
- Audio: 16 kHz, Mono, 16 Bit in Blöcken zu 1024 Bytes, ab Android 13 lückenlos aus der Pipe des Wakewords ohne den Vorlauf (der gehört zum Wort). Gesendet wird bis `STT_VAD_END`, höchstens 15 s.
- API-Version 1.14: Darüber fragt Home Assistant die Fähigkeiten mit einer eigenen Nachricht ab, die der Satellit nicht kennt.
- Kennung: feste, zufällige MAC (`02:…`) und Name `heimdash-xxxxxx` aus den Einstellungen des Satelliten. Neu installieren ohne Daten ergibt ein neues Gerät in Home Assistant.

## Grenzen

- Keine Verschlüsselung (Noise). Wer im Heimnetz Port 6053 erreicht, könnte sich als Home Assistant ausgeben und Durchsagen abspielen.
- Keine Timer über den Satelliten (Fähigkeit „Timers“ nicht gemeldet); Home Assistant sagt dann, dass das Gerät keine Timer kann.
- Läuft nur, solange HeimDash läuft. Das Wakeword hört nur bei sichtbarer App.
