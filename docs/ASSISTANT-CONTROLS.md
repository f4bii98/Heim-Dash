# Sprachsteuerung und Cloud-Erkennung

Stand: 1. November 2026. Die Funktionen sind unabhängig vom gewählten Text-KI-Anbieter angebunden. Ein vollständiges Speech-to-Speech-Gespräch mit Unterbrechungen ist damit noch nicht umgesetzt.

## Einrichtung

- **Einstellungen → Assistent:** Claude-Modell oder OpenAI GPT-5.6 Terra wählen und den jeweiligen API-Schlüssel hinterlegen. Websuche lässt sich dort separat ausschalten.
- **Einstellungen → Sprache → Spracherkennung → OpenAI (Cloud):** OpenAI-Schlüssel hinterlegen. Derselbe Schlüssel gilt für die optionale OpenAI-Stimme und die OpenAI-Text-KI. Claude kann ebenfalls mit OpenAI-Erkennung und -Stimme kombiniert werden.
- **Einstellungen → Kalender:** Kalender anzeigen/freigeben, KI-Zugriff wählen und für Android-Termine zusätzlich Schreibzugriff erlauben. Persönliche Kalender stehen nur der erkannten Person zur Verfügung. Ohne echte Quelle werden keine Demotermine an die KI gegeben.
- **Home Assistant:** Nur für dieses Tablet freigegebene Entitäten sind steuerbar; das Gerät muss die jeweilige Aktion unterstützen.

## Beispiele

| Wunsch | Verhalten |
| --- | --- |
| „Stell einen Wecker morgen um sieben.“ | Einmaliger Wecker auf diesem Tablet. |
| „Erinnere mich in zehn Minuten an die Wäsche.“ | Benannte Erinnerung mit Alarmton und Meldung. |
| „Welche Wecker sind gestellt?“ | Liste mit Zeitpunkten; gezieltes Löschen möglich. |
| „Welche Termine habe ich morgen?“ | Echte Android-/HA-Kalender; Freigaberückfrage gemäß Kalendereinstellung. |
| „Trage morgen von neun bis zehn Zahnarzt ein.“ | Kalender wählen, falls mehrdeutig; vor dem Speichern konkrete Bestätigung im Overlay. |
| „Heizung im Wohnzimmer auf 22 Grad.“ | Temperatur und bei Bedarf unterstützten Heizmodus setzen. |
| „Rollladen im Wohnzimmer auf 40 Prozent.“ | 40 % offen; öffnen, schließen und stoppen ebenfalls verfügbar. |
| „Mach die Musik zwanzig Prozentpunkte leiser.“ | Aktives Spotify-Ausgabegerät oder lokale Medienlautstärke bei YouTube Music. |
| „Suche die aktuellen Nachrichten.“ | Anbietereigene Websuche, Quellenlinks unter der Antwort. |

## Schnellpfad ohne KI

Kurze Befehle erkennt HeimDash selbst und führt sie sofort aus, ohne Anfrage an Claude oder OpenAI: Licht an und aus, Helligkeit („auf 100 %“), dimmen und heller machen, einfache Farben und Weißtöne („Licht auf blau“, „Licht warm“, „gemütlich“), Szenen, Steckdosen und Schalter beim Namen, Rollläden und Markise (auf, zu, Prozent, stopp), Heizung („Bad auf 22 Grad“, „wärmer“), Raumtemperatur und Luftfeuchtigkeit abfragen, Musik (Pause, weiter, nächstes Lied, lauter, leiser, Lautstärke, stumm), Uhrzeit und Datum, Timer stellen, abfragen und stoppen, den Saugroboter einen oder mehrere Räume saugen lassen („Sauge die Küche“) und das Wetter für heute, morgen oder übermorgen. „Stopp“, „danke“ oder „nichts“ schließen die Blase sofort. Der erkannte Satz erscheint kurz in der Blase, danach schließt sie nach etwa 2 Sekunden. Es wird nicht weiter zugehört. Nur was lokal nicht sicher passt (mehrere Ziele mit „und“, Stimmungen wie „gemütlich“, andere Orte, unbekannte Räume), geht an die KI.

## Grenzen und Datenschutz

Das Wakeword bleibt lokal. Cloud-STT öffnet eine einzelne Anfrage erst nach manueller Aktivierung oder einem Wakeword-Treffer. Es sendet Mono-Audio an OpenAI, zeigt Transkript-Deltas und wartet nach Satzende auf das Endergebnis. Verbindungsaufbau wird kurz lokal gepuffert; keine Aufnahmedateien werden gespeichert. Bei Fehlern erfolgt kein stiller Wechsel zu einem anderen Erkenner. Android und HeimDash/Sherpa bleiben als Offline-Optionen verfügbar.

Wecker und Erinnerungen sind **einmalig**; tägliche/wöchentliche Wiederholungen fehlen. Sie verwenden den gespeicherten Timer-/Alarmmechanismus, werden beim App-Start sowie nach Geräte-Neustart und App-Update wieder geplant und erscheinen in der Timer-Übersicht. „Alle Timer löschen“ erhält geplante Wecker/Erinnerungen. Exaktheit und Ton hängen von Androids Alarmberechtigungen und den Geräteeinstellungen ab.

Kalender können gelesen und neue zeitgebundene Termine erstellt werden. Bestehende Termine ändern/löschen, ganztägige Termine und Terminserien sind noch nicht als KI-Werkzeuge verfügbar. Ein Lesezugriff umfasst höchstens 31 Tage. Kalenderfreigaben werden nach einer Rückfrage erneut geprüft. Türen, Tore, Schlösser und Sicherheitsalarmanlagen werden durch die neuen Werkzeuge nicht freigeschaltet.

Die KI-Kostenschätzung umfasst Text-Tokens. Websuche, STT und TTS kosten zusätzlich und sind in dieser Schätzung nicht enthalten. Für den eigenen API-Schlüssel gelten die Bedingungen und Verarbeitungsregeln des jeweiligen Anbieters.

## Quellen für die Integration

- [OpenAI Live-Transkription](https://developers.openai.com/api/docs/guides/realtime-transcription)
- [OpenAI Websuche](https://developers.openai.com/api/docs/guides/tools-web-search)
- [Anthropic Websuche](https://platform.claude.com/docs/en/agents-and-tools/tool-use/web-search-tool)
- [Home Assistant Climate](https://www.home-assistant.io/integrations/climate/), [Cover](https://www.home-assistant.io/integrations/cover/), [Calendar](https://www.home-assistant.io/integrations/calendar/)
