# Sprache: Wakeword und Gespräch ohne Home Assistant Voice

> Historischer Entwurf. Der [konkrete Plan für KI, Sprache und persönliche Gesichtserkennung vom 24.10.2026](AI-VOICE-IDENTITY-PLAN.md) ersetzt die folgenden Auswahl-, Kosten- und Verhaltensannahmen. Insbesondere sind Wakeword-Lizenz/Tarif, Latenz, Offline-Fähigkeit und Sprachunterbrechung vor Umsetzung zu prüfen.

Home Assistant bleibt nur für Geräte zuständig. Die gesamte Sprachkette läuft in der App und spricht direkt mit den KI-Anbietern.

## Ablauf

```
Mikrofon ─► Wakeword (lokal, dauerhaft) ─► Aufnahme mit VAD ─► Spracherkennung (STT)
                                                                     │
        ┌──── lokale Befehle („weiter“, „Timer 5 Minuten“, „stopp“) ◄┤
        │                                                            ▼
        │                                              LLM mit Tools (Claude / GPT)
        │                                                            │
        └──────────────► Aktion / Ansicht anzeigen ◄─────────────────┤
                                                                     ▼
                                                        Sprachausgabe (TTS, gestreamt)
```

### 1. Wakeword – lokal, kostenlos, immer an

- **openWakeWord** über ONNX Runtime, umgesetzt mit eigener Pipeline, siehe [WAKEWORD.md](WAKEWORD.md)
- Fertige Modelle wie „Hey Jarvis“ zum Start, später ein eigenes Wort trainiert (z. B. „Hey Küche“)
- Die fertigen Modelle sind nur für nicht-kommerzielle Nutzung lizenziert (CC BY-NC-SA 4.0) und werden deshalb nicht ins Repo eingecheckt, sondern beim Einrichten geladen (siehe [LEGAL.md](../LEGAL.md))
- Läuft nur auf dem Gerät, es geht kein Audio ins Netz, bevor das Wakeword fällt
- Porcupine scheidet aus: Picovoice hat laut Berichten den kostenlosen Tarif zum 30.06.2026 eingestellt

### 2. Gesprächsmodus – kein Wakeword für jeden Satz

Stellt der Assistent eine **Rückfrage**, hört er nach dem Ende der eigenen Sprachausgabe (mit Startton) direkt wieder zu, ohne Wakeword. So umgesetzt (`assistant/Conversation.kt`, `AssistantCoordinator.converse`):

- **Erkennung:** lokale Rückfragen (Auswahl wie „In welchem Raum?“, Bestätigungen) immer; KI-Antworten, wenn die KI das Werkzeug `expects_reply` aufruft, sonst wenn die Antwort mit „?“ endet
- **Kontext:** Eine KI-Antwort geht in denselben Verlauf (bei `expects_reply` samt Tool-Ergebnis, ohne Zwischenrunde). Lokale Auswahl per Name („im Büro“), „ja“ oder „nein“; sonst wird der ergänzte Satz neu verstanden
- **Grenzen:** höchstens 3 Rückfragen hintereinander; nach 7 s Stille endet das Zuhören und die Blase blendet aus. Fragen per `askText` (Rezepte, ohne sichtbare Blase) öffnen das Mikrofon nie von selbst
- **Sichtbar:** Die Blase zeigt die Frage, „Mikrofon an · antworte einfach“ und einen pulsierenden roten Punkt am Mikrofon

**Ausblenden** (`AutoClose`): Jedes Ergebnis, auch Fehler, bleibt nach dem Ende der Sprachausgabe 4–12 s lesbar (je nach Länge), auch ein kurzer ausgeführter Befehl. Berühren startet die Zeit neu. Meldet die Sprachausgabe nie „fertig“, schließt die Blase nach geschätzter Sprechdauer plus Puffer trotzdem. Offen bleiben nur Zustände, die auf den Menschen warten: Mikrofon-Erlaubnis, fehlendes Sprachpaket, eine Freigabe.

Noch geplant: Ein Sprach-Detektor (Silero VAD) für Satzende und Stille.

- **Unterbrechen:** Während die KI spricht, beendet „Stopp“ oder neue Sprache die Ausgabe sofort
- **Echo-Unterdrückung:** Audioquelle `VOICE_COMMUNICATION` + `AcousticEchoCanceler`, damit die KI sich nicht selbst hört
- **Kochmodus:** Solange eine Rezept-Ansicht offen ist, reichen kurze Befehle wie „weiter“, „zurück“, „wie viel Mehl?“ ohne Wakeword-Pflicht; gesteuert über Aktivierungswörter mit hoher Schwelle

### 3. Lokale Schnellbefehle

„Weiter“, „zurück“, „Timer 10 Minuten“, „Licht aus“ und ähnliche feste Phrasen werden in der App erkannt und direkt ausgeführt. Das spart Latenz und API-Kosten. Nur alles andere geht ans LLM.

### 4. Anbieter – austauschbar

Die App kapselt jeden Schritt hinter einer Schnittstelle, sodass Anbieter wechselbar sind.

| Schritt | Standard | Alternative |
| --- | --- | --- |
| STT | OpenAI Transkription (gut im Deutschen, günstig) | Android-Spracherkennung (kostenlos, schwächer) |
| LLM | Claude mit Tool Use, gestreamt | GPT über OpenAI-API |
| TTS | OpenAI TTS oder ElevenLabs, gestreamt | Android TTS (kostenlos, roboterhaft) |

**Zusätzlicher Modus „Realtime“:** OpenAIs Realtime-API (`gpt-realtime`) macht Sprache-zu-Sprache in einem Schritt, mit sehr natürlicher Stimme, kurzer Latenz und eingebautem Unterbrechen. Nachteil: nur OpenAI und laut Drittquellen rund 0,18–0,24 $ pro Gesprächsminute. Eine 15-minütige Kochsession läge damit bei etwa 3 $. Deshalb als optionaler Modus, nicht als Standard.

Die Kette STT → Claude → TTS kostet pro Anfrage nur Bruchteile eines Cents bis wenige Cent und erlaubt Claude. Erwartete Latenz bis zum ersten gesprochenen Wort: 1–2 Sekunden.

## Schlüssel und Datenschutz

- API-Keys liegen im Android Keystore, nie im Code oder Repo
- Audio verlässt das Gerät erst nach dem Wakeword
- Optional später: ein kleiner Proxy auf dem Home-Assistant-Server, damit die Keys gar nicht auf dem Tablet liegen
