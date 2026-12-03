# Rezepte, Kochen, Einkaufsliste: Neukonzept

Stand: 15.11.2026. Löst den [ersten Entwurf](archiv/RECIPES-V1.md) ab. Grund: Die bisherige App ist um die KI gebaut (Moodboard, Vergleich, Vorrat mit Kassenbon), nicht um den Alltag. Die Einkaufsliste ist auf dem Tablet nicht zu sehen, der Vorrat stimmt nie, und beim Kochen braucht man die Hände.

Unverändert gilt: Die KI baut keine Bildschirme, sie liefert Daten ([KI-Ansichten](AI-VIEWS.md)). Kochmodus, Timer, Zeitplan und Portionen laufen lokal.

## Leitlinien

1. **Zwei echte Anlässe statt Planung.** (a) „Ich hab noch Sachen da und will damit was kochen.“ (b) „Ich frag vor dem Einkaufen, was es heute gibt, und kauf das Fehlende.“ Keine Wochenplanung.
2. **Nichts wird mitgeführt.** Kein Vorrat, keine Haltbarkeit, kein Kassenbon. Was da ist, sagt man im Moment, für genau diese Frage.
3. **Beim Kochen geht alles ohne Hände.** Jeder Knopf in Prüfliste, Rezept und Kochmodus hat einen gesprochenen Befehl. Touch ist die Ergänzung.
4. **Der Assistent denkt mit.** Er fragt nach, wenn etwas Wichtiges fehlt, und sonst nicht.
5. **Home Assistant bleibt die Quelle der Einkaufsliste**, damit sie auf dem iPhone funktioniert.

## Ablauf

```
 „Was koche ich?“ ──▶ Vorschläge ──▶ Rezept + Prüfliste ──▶ Fehlendes auf die Liste ──▶ Kochen
   (Gespräch oder       (Karten mit     („hab ich / fehlt“)     (HA, mit „für …“)          (ohne Hände)
    zwei Knöpfe)         „fehlt …“)                 │
                                                    └──▶ „Heute: …“ auf dem Start, bis gekocht
```

## 1. Start

- Groß: **„Was koche ich?“** mit zwei Knöpfen: **„Mit dem, was da ist“** (Feld bzw. Sprache: „Zucchini, Feta, Reis“) und **„Ich kauf noch ein“**.
- Darüber, falls vorhanden: **„Heute: Ofen-Lachs“** mit „Kochen“ und der Fertigzeit.
- Kachel **„Einkaufsliste · 12 offen“**, „Weiterkochen“ während einer laufenden Kochsitzung.
- Darunter die Sammlung (Suche, Favoriten, zuletzt gekocht). Kein eigener Reiter für Ideen oder Vorrat.

## 2. Rezeptgespräch

Per Sprache ist der Einstieg ein kurzes Gespräch. Die Regeln stehen im Prompt der KI:

- **Rückfrage nur, wenn Wichtiges fehlt.** „Was koche ich heute?“ → „Hast du noch was da, das weg soll, oder gehst du eh einkaufen?“ Wer Zutaten oder „ich geh gleich los“ schon nennt, bekommt sofort Vorschläge.
- **Auf das Ergebnis reagieren.** Fehlt fürs beste Gericht nur eine Kleinigkeit: „Dafür bräuchtest du nur Sahne. Gehst du noch los, oder lieber was ohne?“ Passt nichts Vernünftiges: ehrlich sagen, Vorschlag mit kurzer Einkaufsliste anbieten. „Lieber was anderes“ heißt andere Richtung.
- **Wissen nutzen statt fragen:** Uhrzeit (um 19 Uhr nichts mit 90 Minuten), die letzten gekochten Gerichte (nicht dreimal Pasta), Vorlieben aus den Einstellungen, vorgemerktes Rezept („Bleibt's beim Ofen-Lachs?“).
- **Grenzen:** höchstens eine Rückfrage pro Runde. Vorschläge erscheinen sofort, gesprochen wird ein Satz. Genannte Zutaten gelten bis zum Ende des Gesprächs, gespeichert wird nichts.

Vorschläge sind normale Rezeptkarten mit Bild, Zeit und **„Alles da“ / „Fehlt: Sahne“ / „Fehlen 3“**, sortiert nach „fehlt am wenigsten“, wenn Zutaten genannt wurden. Kein Moodboard mit Stimmungskacheln, keine Vergleichsseite.

**Kontext für die KI pro Anfrage:** Bildschirm und Zustand in einer Zeile, genannte Zutaten, vorgemerktes Rezept, die letzten 5 gekochten Gerichte, Uhrzeit.

## 3. Prüfliste

Nach der Wahl eines Rezepts, für beide Anlässe gleich. Ersetzt das bisherige Abhaken mit doppelter Bedeutung.

- Jede Zutat mit **hab ich / fehlt**, Mengen schon auf die Portionen umgerechnet.
- Vorbelegt als „hab ich“: genannte Zutaten und **Grundzutaten** (Salz, Pfeffer, Öl, Zucker, Mehl … als feste Liste im Code, abwählbar, nichts zu pflegen).
- **„3 Fehlende auf die Einkaufsliste“** → Einträge mit dem Vermerk „für Ofen-Lachs“. Danach steht das Rezept auf dem Start als „Heute: …“.
- Per Sprache: „Hab ich alles“, „Sahne fehlt“, „Setz den Rest auf die Liste“, „Für vier Personen“.

## 4. Einkaufsliste

Eigene Ansicht, erreichbar vom Start und per Sprache („zeig die Einkaufsliste“).

- Offene Einträge nach **Laden-Bereich** gruppiert (Obst & Gemüse, Kühlregal, Fleisch & Fisch, Brot, Trockenwaren, Tiefkühl, Drogerie, Sonstiges). Die Zuordnung erfolgt lokal über Wortlisten.
- Vermerk „für Ofen-Lachs“ im HA-Feld `description` (siehe offene Punkte), sonst im Namen.
- Gleiche Artikel zusammenziehen, wenn sie aus Rezepten kommen (500 g + 250 g Hack = 750 g Hack).
- Abhaken per Touch, Hinzufügen per Sprache wie bisher (`ShoppingCommands`, `shopping_list`), Erledigtes einklappbar.
- Neu laden beim Öffnen und bei HA-Ereignissen (`todo`-Status), damit Änderungen vom iPhone ankommen.

## 4a. Rezepte aus dem Netz wie in Apples Home View

Stand 15.11.2026, gebaut. Hauptweg für ein bestimmtes Gericht: echte Rezepte suchen statt sie von der KI schreiben zu lassen.

- **Rezept-Browser** (`ui/recipes/RecipeBrowser.kt`, Bildschirm `RecipeScreen.Browser`): Seite im WebView, oben Schließen, Zurück und die Adresse mit Neu laden, unten rechts **„Als Rezept öffnen“**. Nur http(s), keine Dateien, keine fremden Apps, keine neuen Fenster.
- **Umwandeln ohne KI** (`data/recipes/WebRecipe.kt`): liest das schema.org-`Recipe` aus dem JSON-LD der Seite (Chefkoch, BBC Good Food, Lecker, Kitchen Stories …), auch in `@graph`, mit `HowToSection`/`HowToStep`. Zutaten werden in Menge, Einheit, Name und Notiz zerlegt („100 g Pecorino, frisch gerieben“, „2 onions, finely chopped“). Schritte laufen nacheinander; Dauer aus der längsten Zeitangabe (jetzt auch „10-12 mins“), passiv mit Timer bei Backen, Köcheln, Ruhen usw., Herd/Ofen aus Stichwörtern. Ist die Seite als Rezept erkannt, ist der Knopf farbig.
- **Ohne schema.org** liest die KI den Seitentext (`VisionReader.readText`, `PagePrompt`), sofern ein OpenAI- oder Anthropic-Schlüssel da ist.
- Danach die gewohnte Rezeptseite mit Prüfliste und Kochmodus; „Zurück“ führt wieder zur Webseite.
- **Wege dahin:** Suchfeld „Rezept im Netz suchen“ auf dem Start (DuckDuckGo mit „Rezept“); Ideen-Karten mit Quelle öffnen die Seite direkt statt die KI schreiben zu lassen; die KI sucht und öffnet eine Seite mit `recipe_web` (url oder query) und wandelt mit `convert=true` um. Per Sprache lokal auf der Webseite: „Übernehmen“, „Als Rezept“, „Das nehm ich“.
- **Selbst geschrieben** werden Rezepte nur noch auf Wunsch, wenn nichts Passendes im Netz ist oder angepasst werden soll (Reste, „ohne Sahne“).
- **Kochschritt-Pille:** Läuft der Kochmodus und man ist woanders, steht er als Live-Aktivität in der Pille oben („Schritt 2 von 5“, Fertigzeit, aktueller Schritt; `RecipeHub.liveActivity`, `LiveActivities.local`). Antippen klappt sie auf; direkt zurück in den Kochmodus springt sie noch nicht.
- **Offen:** Rezept vom Handy aufs Tablet schicken (kein Handoff); denkbar über das Teilen-Menü an Home Assistant oder einen Link per Sprache.

## 5. Kochen ohne Hände

Kochmodus wie bisher: ein Schritt pro Seite, groß, Timer aus dem Text, Zeitplan im Hintergrund. Neu:

- **Vorbereiten** als erste Seite: alle Zutaten des Rezepts auf einen Blick, Mise en place.
- **Kein Scrollen**: alles Nötige passt auf einen Bildschirm, lesbar aus zwei Metern. Bildschirm bleibt an.
- **Rückmeldung ohne Hinsehen**: kurzer Ton bei jedem erkannten Befehl, beim Schrittwechsel der Schritt in einem Satz.
- **Riesenknopf**: die rechte Bildschirmhälfte ist „weiter“, die linke „zurück“, mit Knöchel oder Ellenbogen zu treffen. Nur im Kochmodus, Knöpfe oben bleiben bedienbar.
- **„Fertig“** räumt „Heute: …“ ab und führt zu Bewertung und Notiz (wie bisher).

### Sprachbefehle

Lokal über den Schnellpfad, ohne KI. Im Kochmodus **ohne Wakeword** (siehe unten), sonst mit.

| Wo | Gesagt | Wirkung |
| --- | --- | --- |
| überall | „Zeig die Einkaufsliste“, „Zeig meine Rezepte“, „Zurück“ | Navigation |
| Vorschläge | „Nimm das zweite“, „Zeig das mit Lachs“, „Andere Vorschläge“ | wählen, neu holen |
| Prüfliste | „Hab ich alles“, „Sahne fehlt“, „Rest auf die Liste“, „Für vier“ | siehe 3 |
| Rezept | „Fang an zu kochen“, „Speichern“, „Für morgen vormerken“ | |
| Kochmodus | „Weiter“, „Zurück“, „Nochmal“, „Was kommt danach?“ | Schritte |
| Kochmodus | „Wie viel Mehl?“, „Welche Zutaten?“ | Mengen |
| Kochmodus | „Starte den Timer“, „Wie lange noch?“, „Wann ist es fertig?“ | Timer, Zeitplan |
| Timer klingelt | „Stopp“, „Ist raus“ | Alarm aus, nächster Schritt; **immer ohne Wakeword** |
| Vorlesen läuft | „Weiter“, „Stopp“ | unterbricht die Sprachausgabe |

Alles andere („Kann ich statt Butter Öl nehmen?“) geht an die KI, mit Rezept, Schritt und Timern als Kontext.

### Zuhören ohne Wakeword im Kochmodus

Das größte technische Risiko, deshalb vor dem Kochmodus-Umbau am Tablet zu prüfen.

- **Kein fertiges deutsches Schlüsselwort-Modell** für sherpa-onnx (Stand 15.11.2026, nur englische und chinesische KWS-Modelle).
- **Vorgesehener Weg:** Die App hat schon das lokale deutsche Streaming-Modell (kroko, sherpa-onnx), VAD und `Endpointer`. Im Kochmodus läuft die VAD dauernd; nur bei Sprache wird kroko gefüttert. Kurze Äußerungen (bis ca. 2 s) werden gegen die Befehlsliste geprüft, alles andere verworfen. Kein Audio verlässt das Gerät.
- Alternativ ausprobieren: das sherpa-KWS-Verfahren direkt auf dem kroko-Transducer (Schlüsselwörter als Token-Folgen).
- **Zu messen:** CPU und UI-Flüssigkeit auf dem Tablet (UI-Thread ist schon der Engpass, siehe Leistungsmessungen), Fehlauslösungen mit Abzugshaube, Brutzeln, Musik und eigener Sprachausgabe; Mitschnitte davon als Testmaterial.
- **Rückfall**, falls es nicht trägt: Gesprächsfenster im Kochmodus länger offen halten, sonst Wakeword plus Riesenknopf.

### Handgesten (später, nur bei Bedarf)

- Einfach: Hand vor die Frontkamera halten bzw. winken = „weiter“. Bildunterschied bei wenigen Bildern pro Sekunde, wenig Last.
- Aufwendig: Wischen in der Luft, Daumen hoch über ein Handmodell (MediaPipe). Nur im Kochmodus, abseits des UI-Threads.
- Die Kamera nutzt schon die Gesichtserkennung; beides darf sich nicht in die Quere kommen.

## 6. Was wegfällt

- Reiter **Vorrat** mit Kassenbon-Scan und geschätzter Haltbarkeit (`Pantry`, `FinishAndPantry`-Teil, `pantry`-Werkzeug, Beleg-Prompt im `VisionReader`). Die Vorratsdaten auf dem Tablet werden beim Laden verworfen, ohne Neuinstallation.
- **Moodboard** mit Stimmungskacheln und **Vergleichsseite** (`recipe_compare`).
- Abhaken der Zutaten auf der Detailseite (ersetzt durch die Prüfliste).

Bleibt: Sammlung, Favoriten, Verlauf (`CookLog`), Rezept vom Foto, Diktat, Bilderkette, Editor, Zeitplanung, Kochmodus, Zwischenfragen.

## 7. Zustand und Werkzeuge

**Ein gemeinsamer Zustand** für Touch, Sprache und KI in `RecipeHub`, neu zugeschnitten:

| Feld | Bedeutung |
| --- | --- |
| `have` | im Gespräch genannte Zutaten, verfällt mit dem Gespräch bzw. nach 2 Stunden |
| `suggestions` | aktuelle Vorschlagskarten mit `missing` pro Karte |
| `shown` + `check` | gewähltes Rezept, Portionen, Prüfliste (Zutat → hab ich / fehlt) |
| `today` | vorgemerktes Rezept („Heute: …“), bis gekocht oder verworfen |
| `session` | Kochsitzung wie bisher |
| `shopping` | zuletzt geladene Einkaufsliste (nur Anzeige, Quelle ist HA) |

**KI-Werkzeuge:**

| Werkzeug | Änderung |
| --- | --- |
| `recipe_ideas` | bekommt `have` als Kontext, liefert pro Karte `main_ingredients`; die App berechnet `missing` selbst (Grundzutaten zählen als da) |
| `recipe_show` | wie bisher; öffnet direkt Rezept + Prüfliste |
| `recipe_check` | neu: Prüfliste ändern („Sahne fehlt“) |
| `shopping_list` | `add` mit `for_recipe` (Vermerk); `missing=true` nimmt die „fehlt“-Einträge der Prüfliste |
| `cooking` | wie bisher |
| `recipe_compare`, `pantry` | entfallen |

## 8. Offene Punkte vor der Umsetzung

- **HA `description`:** Zeigt die HA-Version das Feld bei der gewählten Liste (Integration „Shopping List“ kann es nicht, „Local To-do“ schon) und zeigt die iPhone-App es an? Sonst Vermerk im Namen („Sahne (Ofen-Lachs)“).
- **Zuhören ohne Wakeword** am Tablet messen (siehe 5). Bis dahin bleibt das Wakeword.
- **Laden-Bereiche:** feste Reihenfolge oder an den eigenen Laden anpassbar?
- **Portionen:** eine Zahl pro Rezept (Standard aus den Einstellungen) oder Profile einbeziehen? Vorschlag: vorerst eine Zahl.

## 9. Reihenfolge

1. **Einkaufsliste als eigene Ansicht** (größter Alltagsnutzen, unabhängig vom Rest). Fertig, wenn Liste gruppiert angezeigt, abgehakt und per Sprache ergänzt werden kann und Änderungen vom iPhone ankommen. **Gebaut 15.11.2026:** Reiter „Einkaufsliste“ in der Rezepte-App (`ui/recipes/ShoppingPage.kt`), Laden-Bereiche über Wortteile (`data/ShoppingAisles.kt`, das zuletzt endende Wortglied entscheidet), Abhaken und wieder Öffnen per Tipp, „Erledigte löschen“, Hinzufügen per Feld. Neu geladen beim Öffnen und bei jedem `state_changed` der Liste (`HomeAssistant.todoChanges`). Per Sprache lokal: „Zeig die Einkaufsliste“, „Was steht auf der Einkaufsliste?“, „Was müssen wir noch einkaufen?“; nach diesen Sätzen und nach dem Hinzufügen geht die Liste hinter der Sprachblase auf (`AnswerApp.Shopping`), außer im Kochmodus. Die Liste `todo.einkaufsliste` (Integration „Shopping List“) kann kein `description`, der Vermerk „für …“ muss also in den Namen.
2. **Zustand neu zuschneiden** (`RecipeHub`), Vorrat, Moodboard und Vergleich ausbauen. **Gebaut 15.11.2026:** Vorrat ganz entfernt (Reiter, `PantryItem`/`FoodCategory`/`ReceiptCodec`, Kassenbon-Prompt, KI-Werkzeug `pantry`, „aus dem Vorrat austragen“ beim Abschluss); alte Vorratsdaten in `recipes.json` werden beim nächsten Speichern verworfen. Der großzügige Namensabgleich bleibt als `FoodNames.matches` (Kochbefehl „Wie viel Mehl?“, später Prüfliste). Vergleichsseite und `recipe_compare` entfernt, ebenso das Vormerken von Ideen. Die Ideen-Seite zeigt ohne Ideen nur noch Stimmungs-Chips statt großer Kacheln; die Karten selbst bleiben bis Schritt 4. Der übrige Zuschnitt von `RecipeHub` (`have`, `check`, `today`) kommt mit den Schritten 3 und 4.
3. **Prüfliste** mit Grundzutaten und „Fehlende auf die Liste“. **Gebaut 15.11.2026:** Auf der Rezeptseite heißt der Zutatenblock „Hast du alles?“; ein Haken heißt „hab ich“, sonst steht „fehlt“ dabei. Anfangs abgehakt sind Grundzutaten (`Checklist.Staples`, auch „Salz und Pfeffer“, aber nicht „Kräutersalz“) und im Gespräch genannte Zutaten (`RecipeHub.have`, für Schritt 4). „N Fehlende auf die Einkaufsliste“ setzt Menge und Rezeptname in Klammern drauf („200 ml Sahne (Ofen-Lachs)“); was dort schon offen steht, kommt nicht doppelt drauf. Die Einkaufsliste zeigt den Vermerk klein als „für …“, Laden-Bereich und Vorlesen ignorieren ihn. Per Sprache lokal auf der Rezeptseite (`CheckVoice`, `RecipeVoice`): „Hab ich alles“, „Sahne fehlt“, „Ich hab keine Sahne“, „Kartoffeln hab ich“, „Was fehlt noch?“, „Rest auf die Liste“, „Für vier Personen“, „Fang an zu kochen“. Für freie Sätze das KI-Werkzeug `recipe_check`; `shopping_list` mit `missing=true` nutzt dieselbe Prüfliste. Mengen gleicher Zutaten aus zwei Rezepten werden noch nicht zusammengezogen.
4. **Start und Rezeptgespräch**: zwei Wege, Vorschlagskarten mit „fehlt …“, Prompt-Regeln, Kontext. **Gebaut 15.11.2026:** Reiter „Kochen“ und „Einkaufsliste“ (die Ideen-Seite ist weg). Der Start zeigt von oben: „Heute: …“ (`RecipeHub.today`, gesetzt, sobald Fehlendes für ein Rezept auf die Liste geht; gilt bis Mitternacht, endet beim Abschluss oder per ✕; gespeichert), „Was koche ich?“ mit „Mit dem, was da ist“ (Feld, setzt `have`) und „Ich kauf noch ein“, darunter Vorschläge mit Rückfrage und Verfeinern-Chips, dann „Meine Rezepte“. Vorschlagskarten tragen „Alles da“, „Fehlt: Sahne“ oder „Fehlen 3“, gemessen an `have` (bei gespeicherten Rezepten alle Zutaten, sonst `main_ingredients`, Grundzutaten zählen nie), und sind danach sortiert. `recipe_ideas` nimmt `have` entgegen und meldet der KI pro Karte, was fehlt. `have` verfällt nach 2 Stunden. Kontext für die KI: Uhrzeit, vorgemerktes Rezept, die letzten 5 gekochten Gerichte, genannte Zutaten. Die Gesprächsregeln aus Abschnitt 2 stehen in `RecipeTools.Rules`.
5. **Sprachbefehle** für Navigation, Prüfliste und Kochmodus nach der Tabelle; Riesenknopf, Rückmeldetöne, Vorbereiten-Seite.
6. **Zuhören ohne Wakeword** nach Messung am Tablet.
7. Handgesten nur bei Bedarf.
