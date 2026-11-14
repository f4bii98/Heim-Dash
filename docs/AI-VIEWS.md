# KI-Ansichten: fertige Vorlagen, die die KI befüllt

Die KI baut keine Bildschirme. Die App bringt fertige, native Ansichten mit (Rezept, Plan, Kalender, …). Die KI liefert nur strukturierte Daten, die App rendert sie im eigenen Design.

**Warum so:**
- Sieht immer gleich gut aus und passt zum Rest der Oberfläche
- Schnell: kein generiertes HTML, keine WebView
- Sicher: die KI kann keinen Code oder beliebige Inhalte einschleusen
- Günstig: kompaktes JSON statt langer Markup-Ausgaben
- Nachträglich bedienbar per Touch, auch ohne KI

## Tools für die KI

| Tool | Zweck |
| --- | --- |
| `show_view(type, data)` | Öffnet eine Vorlage mit Inhalt. Liefert eine `view_id` zurück |
| `update_view(view_id, patch)` | Ändert Teile, z. B. Schritt weiterschalten, Zutat abhaken, Termin ergänzen |
| `close_view(view_id)` | Schließt die Ansicht |
| `save_item(type, data)` | Speichert dauerhaft, z. B. Rezept in die Sammlung |
| `get_view_state(view_id)` | Liest den aktuellen Stand, z. B. welcher Schritt gerade aktiv ist |

Jede Vorlage hat ein festes JSON-Schema. Die App prüft die Daten, bevor sie etwas anzeigt. Ungültige Daten gehen als Fehler an die KI zurück, damit sie korrigiert.

## Vorlagen (Start)

| Typ | Inhalt | Besonderheiten |
| --- | --- | --- |
| `recipe` | Titel, Portionen, Zutaten (Menge, Einheit, Name), Schritte (Text, optional Timer, verwendete Zutaten) | Großer Schritt-Modus für die Küche, Zutaten abhaken, Portionen in der App umrechnen, Timer direkt aus dem Schritt starten |
| `plan` | Titel, Abschnitte mit Punkten, optional Datum und Zuständigkeit | Für Wochenplan, Essensplan, Projekt, Putzplan |
| `checklist` | Liste mit Häkchen | Kann mit einer Home-Assistant-To-do-Liste verknüpft werden (Einkaufsliste) |
| `agenda` | Termine eines Zeitraums | Liest aus Home-Assistant-Kalendern; neue Termine nur mit Bestätigung |
| `card` | Überschrift, Text, optional Bild, Kennzahlen | Für Antworten, die man sehen statt hören will |
| `compare` | Tabelle mit Optionen und Kriterien | Z. B. Rezeptvarianten, Geräte vergleichen |
| `timer` | ein oder mehrere Timer | Bleiben als Mini-Leiste sichtbar, auch auf anderen Seiten |

Neue Vorlagen kommen bei Bedarf dazu. Die KI kennt immer nur die vorhandenen Typen.

## Beispiel: Rezept in der Küche

1. „Hey Jarvis, ich hab Hähnchen, Paprika und Reis. Was kann ich kochen?“
2. Die KI schlägt zwei, drei Ideen vor (gesprochen, optional als `compare`).
3. „Das zweite, für vier Personen.“
4. Die KI ruft `show_view("recipe", {...})` auf. Auf dem Bildschirm erscheint das Rezept mit Zutatenliste links und Schritten rechts.
5. „Weiter“ schaltet den Schritt lokal weiter, ohne KI-Aufruf. Schritt 3 enthält „20 Minuten köcheln“: Tippen oder „Starte den Timer“ startet ihn.
6. „Hab keine Sahne, was stattdessen?“ – die KI antwortet und passt per `update_view` Zutat und Schritt an.
7. „Speicher das Rezept“ → `save_item`, danach unter *Rezepte* zu finden. „Setz fehlende Zutaten auf die Einkaufsliste“ → `checklist` mit der HA-Einkaufsliste.

## Gesprächskontext

Die KI bekommt bei jeder Anfrage kurz mit, welche Ansicht offen ist und in welchem Zustand (z. B. „Rezept X, Schritt 3 von 7, Timer läuft noch 12 min“). So versteht sie Fragen wie „Wie lange noch?“ oder „Was kommt als Nächstes?“ ohne lange Erklärung.

## Passende App hinter der Sprachblase (Stand 14.11.2026)

Zu einer Antwort geht die passende App dezent hinter der Blase auf; schließt sich die Blase, sieht man sie. Eine Karte in der Blase („Wetter öffnen ›“, beim Rezept die Rezept-Karte) holt sie dauerhaft nach vorn. Die Zuordnung steht an einer Stelle: `assistant/AnswerApps.kt`.

| Auslöser | App |
| --- | --- |
| Wetter (lokal `QueryWeather`, KI `get_weather`) | Wetter |
| Timer stellen oder abfragen (lokal, KI `timer` start/status), Wecker und Erinnerungen (`schedule` create/list) | Timer |
| Musik abspielen oder Status (`music` play/status) | Musik |
| Termine lesen oder anlegen (`calendar`), erst nach der Freigabe | Kalender |
| Rezept (`recipe_show`) | Rezepte, mit eigener Karte |

Nicht geöffnet wird bei reinen Schaltbefehlen (Licht, Rollläden, Heizung, Saugen, Pause, lauter, Timer abbrechen): Die Blase schließt dort weiter nach `AutoClose.QuickLinger`. Kameras und Einkaufsliste haben noch kein passendes Werkzeug bzw. keine fertige Ansicht.

Wie die App aufgeht, regelt `HeimDashApp` (`showBehindVoice`): Ist eine selbst geöffnete App gerade in Benutzung (Berührung in den letzten 30 s), bleibt sie vorn. Sonst ersetzt die Antwort-App sie (auch nach dem Wakeword) und kehrt nach zwei Minuten ohne Bedienung zur vorigen App bzw. zum Face zurück. Im schwarzen Nacht-Fenster wird nichts geöffnet.
