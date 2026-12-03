> Erster Entwurf und Umsetzungsstand bis 14.11.2026. Abgelöst durch das [Neukonzept vom 15.11.2026](../RECIPES.md). Gültig bleiben vorerst Bilder (Abschnitt 6 und 10c), Datenmodell (7) und Zeitplanung.

# Rezepte-App: Konzept

Stand: 04.11.2026. Baut auf [KI-Ansichten](../AI-VIEWS.md) auf: Die KI baut keine Bildschirme. Sie liefert strukturierte Rezeptdaten, die App zeigt sie in eigenen, festen Ansichten an. Alles, was nach dem Auswählen passiert (Kochmodus, Timer, Zeitplan, Portionen umrechnen), läuft lokal auf dem Tablet. Das ist schnell, kostet nichts und klappt auch, wenn die KI gerade nicht erreichbar ist.

## Grundidee: vier Phasen eines Abends

```
 Lust finden  ──▶  Entscheiden  ──▶  Vorbereiten  ──▶  Kochen
 (Bilder, Gespräch)  (2–3 Kandidaten)  (Zutaten, Plan)    (Schritte, Timer, Zeitplan)
        ▲                                                   │
        └──────────── Sammlung „Meine Rezepte“ ◀── speichern, bewerten, Foto
```

Jede Phase geht per Sprache und per Touch gleich gut. Sagt man „Hey Jarvis, was koche ich heute?“, öffnet sich die Rezepte-App immer direkt in der Phase „Lust finden“, und das Gespräch läuft dort weiter.

## 1. Lust finden

Ziel: in einer Minute herausfinden, worauf man Lust hat, ohne Formular.

**Bildschirm:** großes Raster aus 6–8 Bildkarten („Moodboard“). Jede Karte zeigt ein Gericht mit Bild, Namen und drei kleinen Kennzahlen:

| Kennzahl | Darstellung |
| --- | --- |
| Zeit | „35 min“, darunter klein „davon 15 aktiv“ |
| Aufwand | 1–3 Kochmützen |
| Zutaten | „8 Zutaten“, mit Hinweis „alles da“ oder „2 fehlen“, sobald es einen Vorrat gibt |

Oben eine Leiste mit Schnellfiltern als Chips: *Schnell (< 30 min)*, *Wenig Aufwand*, *Vegetarisch*, *Ofen*, *Etwas Neues*, *Aus meiner Sammlung*, Portionen (−/+).

**Im Gespräch einengen:** Die KI stellt höchstens eine kurze Frage pro Runde und zeigt sofort neue Karten, statt lange zu reden:

1. „Was koche ich heute?“ → 8 gemischte Karten (Sammlung, Klassiker, etwas Neues), Frage: „Eher was Warmes, Leichtes oder Deftiges?“
2. „Was Deftiges, aber nicht zu lange.“ → neue Karten, Filter *< 45 min* wird sichtbar gesetzt
3. „Mehr wie das zweite“ / Tippen auf das Herz einer Karte → ähnliche Gerichte
4. „Das dritte und das fünfte klingen gut“ → weiter zu *Entscheiden*

Wischen nach links an einer Karte heißt „heute nicht“. Das merkt sich die Runde, damit es nicht wiederkommt.

**Woher die Ideen kommen** (die KI mischt):
- **Sammlung:** eigene, gespeicherte Rezepte, bevorzugt lange nicht gekochte und gut bewertete
- **Internet:** die vorhandene Websuche von Claude bzw. OpenAI (`webSearch` in beiden Anbietern) für echte Rezepte mit Quelle
- **Neu erfunden:** die KI denkt sich eine Variante aus, z. B. aus dem, was da ist

## 2. Entscheiden

2–3 Kandidaten nebeneinander als große Karten (Vorlage `compare`):

- großes Bild, Titel, Herkunft (*Meine Sammlung* / *chefkoch.de* / *Idee von Jarvis*)
- Gesamtzeit und **„fertig um 19:40, wenn du jetzt anfängst“**
- Portionen mit −/+; Mengen rechnen sich sofort um
- Zutatenliste kompakt, fehlende Zutaten markiert
- Aufwand, grobe Schrittzahl, benötigte Geräte (Ofen, Pfanne, Topf)

Sprache: „Nimm das mittlere“, „Wie wäre das ohne Sahne?“, „Mach es für vier.“ Änderungswünsche passt die KI an (`update_view`), alles andere bleibt lokal.

Danach eine Detailseite für das gewählte Rezept: links Zutaten, rechts Schritte, unten der Zeitplan als Vorschau. Darauf zwei Knöpfe: **Kochen starten** und **Speichern**.

## 3. Vorbereiten

Ein kurzer Zwischenschritt vor dem Kochmodus, den man auch überspringen kann:

- **Zutaten-Check:** Liste zum Abhaken („Hab ich da“). Fehlendes landet auf Wunsch auf der HA-Einkaufsliste
- **Wann soll es fertig sein?** „Jetzt anfangen“ oder eine Uhrzeit („Um 19:30 essen“). Bei einer Uhrzeit rechnet die App rückwärts und sagt, wann man anfangen muss. Auf Wunsch erinnert ein Wecker aus dem vorhandenen `schedule`-Werkzeug daran
- **Mise en place:** Vorbereitungsschritte (schneiden, abwiegen) gesammelt, wenn das Rezept das sinnvoll macht

## 4. Kochmodus

Der Kern. Querformat, groß, aus zwei Metern lesbar, Bildschirm bleibt an.

```
┌──────────────────────────────────────────────────────────────────────────┐
│ Ofen-Lachs mit Kartoffeln          Schritt 4 / 9          fertig 19:42 ✕ │
├──────────────────────────────────────────────┬───────────────────────────┤
│                                              │  ⏱ Kartoffeln   12:40    │
│   Lachs würzen und auf das Blech zu den      │  ⏱ Ofen vorheizen  fertig │
│   Kartoffeln legen.                          ├───────────────────────────┤
│                                              │  Dafür brauchst du:       │
│   [ ▶ Timer 15 min „Lachs“ ]                 │  · 4 Lachsfilets (600 g)  │
│                                              │  · 1 Zitrone              │
│                                              │  · Salz, Pfeffer          │
├──────────────────────────────────────────────┴───────────────────────────┤
│ Herd    ▓▓▓▓▓▓░░░░░░                                                     │
│ Ofen    ░░▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓░░                                           │
│ Du      ▓▓░▓▓░░░░▓▓░░░░░░▓▓                       ▲ jetzt     ▲ 19:42    │
├──────────────────────────────────────────────────────────────────────────┤
│   ◀ Zurück          Alle Schritte          Weiter ▶                      │
└──────────────────────────────────────────────────────────────────────────┘
```

**Aktueller Schritt** groß in der Mitte, mit den Zutaten (und Mengen, schon umgerechnet), die genau für diesen Schritt gebraucht werden. Enthält der Schritt eine Zeit, steht dort ein Timer-Knopf mit passendem Namen.

**Timer** sind die vorhandenen `TimerEntry`/`Timers` aus `data/Timer.kt`, mit `TimerOverlay` und Alarm. Ergänzt wird nur ein optionaler Bezug auf Rezept und Schritt. Dadurch gilt:
- mehrere laufen gleichzeitig (Ofen + Herd)
- sie überleben einen App-Neustart und sind auch auf anderen Seiten sichtbar
- „Wie lange noch die Kartoffeln?“ funktioniert über die vorhandenen Timer-Werkzeuge
- läuft ein Timer ab, sagt der Kochmodus, was jetzt zu tun ist („Lachs ist fertig, raus aus dem Ofen“), statt nur zu klingeln

**Zeitplan (Timeline):** Spuren für *Du* (Hände), *Herd*, *Ofen* und ggf. *Ruhen/Kühlschrank*. Ein Strich markiert *jetzt*, rechts steht die voraussichtliche Fertigzeit. Die verschiebt sich live, wenn man schneller oder langsamer ist. Tippen auf einen Block springt zu diesem Schritt.

**Schritte in der richtigen Reihenfolge:** Die KI liefert Schritte mit Dauer und Abhängigkeiten. Die App plant daraus selbst, was parallel geht (siehe Datenmodell). Während etwas im Ofen ist, rückt der nächste Handgriff nach vorne. So wird aus „Kartoffeln 40 min backen, Lachs 15 min backen“ automatisch: Lachs erst nach 25 Minuten rein.

**Sprache ohne Wakeword:** Solange der Kochmodus offen ist, reichen kurze Befehle (wie in VOICE.md vorgesehen). Sie laufen lokal über den Schnellpfad, ohne KI-Aufruf:

| Gesagt | Wirkung |
| --- | --- |
| „Weiter“, „zurück“, „nochmal“ | Schritt wechseln bzw. vorlesen |
| „Wie viel Mehl?“ | Menge aus der Zutatenliste, umgerechnet |
| „Starte den Timer“ | Timer des aktuellen Schritts |
| „Wie lange noch?“ | alle Rezept-Timer oder der nächste |
| „Wann ist es fertig?“ | Fertigzeit aus dem Zeitplan |
| „Was kommt als Nächstes?“ | nächster Schritt |

Alles andere („Kann ich statt Butter Öl nehmen?“, „Ist das Hähnchen durch, wenn es innen rosa ist?“) geht an die KI. Sie bekommt dabei immer den Stand mit: Rezept, Schritt, laufende Timer.

**Ende:** „Fertig!“ → Bewertung (1–5 Sterne, „nochmal kochen?“), optional ein Foto mit der Tablet-Kamera als echtes Rezeptbild, Notiz („nächstes Mal weniger Salz“). Das Rezept wandert in die Sammlung bzw. wird aktualisiert.

## 5. Sammlung „Meine Rezepte“

- Raster mit großen Bildern, Suche, Filter (Zeit, Aufwand, Tags, Bewertung, zuletzt gekocht)
- Eigene Rezepte anlegen: diktieren („Ich erzähl dir mein Gulasch-Rezept“), die KI strukturiert es. Oder einen Link bzw. ein Foto von einem Kochbuch, die KI liest es aus
- Notizen und Varianten pro Rezept
- Später pro Profil: Vorlieben, Abneigungen, Allergien (Profile gibt es schon)

## 6. Bilder

Bilder sind fürs Aussuchen das Wichtigste, aber die KI kann sie nicht einfach mitliefern. Reihenfolge:

1. **Eigenes Foto** aus dem Kochmodus, wenn vorhanden
2. **Bild der Quelle** bei Rezepten aus dem Netz (`og:image` der Seite). Die App lädt es selbst und speichert es zwischen
3. **Fotosuche im Netz** nach einem echten Foto des fertigen Gerichts (seit 07.11.2026, siehe 10c). KI-Bilder gibt es nicht
4. **Platzhalter** im App-Design (Farbverlauf und Symbol der Küche) als Rückfall, wie `ArtworkPlaceholder` in der Musik-App

## 7. Datenmodell

```kotlin
data class Recipe(
    val id: String,
    val title: String,
    val summary: String?,              // ein Satz für die Karte
    val image: RecipeImage?,           // Quelle: Foto | Web | generiert
    val servings: Int,
    val difficulty: Int,               // 1–3
    val tags: List<String>,            // vegetarisch, Ofen, asiatisch …
    val ingredients: List<Ingredient>,
    val steps: List<Step>,
    val source: RecipeSource,          // Sammlung | Web(url) | KI
    val notes: String? = null,
    val rating: Int? = null,
    val lastCooked: LocalDate? = null,
)

data class Ingredient(
    val id: String,
    val name: String,                  // „Lachsfilet“
    val amount: Double?,               // null bei „etwas“, „nach Geschmack“
    val unit: String?,                 // g, ml, EL, Stück …
    val group: String? = null,         // „Für die Soße“
)

data class Step(
    val id: String,
    val text: String,
    val minutes: Int,                  // geschätzte Dauer
    val attention: Attention,          // Aktiv (Hände nötig) | Passiv (läuft allein)
    val resource: Resource?,           // Herd | Ofen | Kühlschrank | null
    val after: List<String>,           // Schritt-IDs, die vorher fertig sein müssen
    val timer: StepTimer? = null,      // Name + Dauer, z. B. „Lachs“, 15 min
    val ingredients: List<String>,     // Zutaten-IDs für diesen Schritt
)
```

Gesamtzeit, aktive Zeit und Zeitplan werden **nicht gespeichert, sondern berechnet**. So stimmen sie immer mit den Schritten überein.

**Zeitplanung:** eine einfache Listenplanung, lokal und testbar:
- Ein Schritt kann starten, wenn alle `after`-Schritte fertig sind
- *Aktive* Schritte brauchen die Hände: immer nur einer zur selben Zeit
- *Passive* Schritte laufen parallel, solange ihre Ressource frei ist (ein Ofen, mehrere Herdplatten)
- Gewählt wird der Schritt, der auf dem längsten Weg zum Ende liegt (kritischer Pfad). Dadurch kommt „Kartoffeln zuerst in den Ofen“ von selbst
- Bei „fertig um 19:30“ dieselbe Planung rückwärts

Gespeichert wird lokal als JSON, so wie die Timer (`TimerStorage`). Fotos liegen als Dateien im App-Speicher.

## 8. KI-Werkzeuge

Neben die vorhandenen Werkzeuge in `AssistantExtensions` kommen:

| Werkzeug | Zweck |
| --- | --- |
| `recipe_ideas(cards[], question?)` | Zeigt bzw. ersetzt das Moodboard. Karten sind kurz: Titel, Satz, Zeit, Aufwand, Zutatenzahl, Bild-Hinweis (URL oder Suchbegriff) |
| `recipe_compare(ids[])` | Kandidaten nebeneinander |
| `recipe_show(recipe)` | Vollständiges Rezept nach Schema; die App prüft es (Abhängigkeiten ohne Kreise, Einheiten, Zutaten-IDs) und meldet Fehler zurück |
| `recipe_update(id, patch)` | Änderungswünsche („ohne Sahne“, „für vier“) |
| `recipe_search_saved(query)` | Durchsucht die Sammlung, liefert nur Kurzinfos |
| `recipe_save(id)` | In die Sammlung übernehmen |
| `cooking(action)` | start / step / finish, falls man den Kochmodus per KI statt per Knopf startet |

Als Kontext bekommt die KI pro Anfrage nur eine Zeile, z. B. „Rezepte-App: Moodboard mit 8 Karten, Filter < 45 min“ oder „Kochmodus: Ofen-Lachs, Schritt 4/9, Timer Kartoffeln 12:40“. Die Sammlung selbst geht nicht jedes Mal mit, nur über `recipe_search_saved`.

**Kosten:** Das Moodboard braucht kurze Antworten. Erst das gewählte Rezept wird vollständig erzeugt. Websuche nur, wenn nötig (höchstens 3 Abrufe, wie schon eingestellt). Der Kochmodus kostet nichts, außer man stellt freie Fragen.

## 9. Später: Vorrat und Kassenbon

Ziel: Die App weiß ungefähr, was da ist und was bald weg muss, und schlägt passend vor („Die Zucchini sollten heute weg, wie wäre …“).

**Woher die Einkäufe kommen**, realistisch bewertet:

| Weg | Einschätzung |
| --- | --- |
| **Kassenbon fotografieren** | Am robustesten. Tablet-Kamera, die KI liest Artikel, Mengen und Markt aus dem Bild. Funktioniert mit jedem Laden |
| **eBon per E-Mail** (z. B. REWE kann Bons per Mail schicken) | Gut automatisierbar, wenn der Markt das anbietet. Mail-Postfach muss angebunden werden |
| **Lidl Plus, REWE- und Aldi-App direkt** | Keine offiziellen Schnittstellen. Inoffizielle Wege gibt es, sie brechen aber oft und verstoßen gegen die Nutzungsbedingungen. Nicht empfohlen |
| **Digitaler Bon aus der App als PDF/Screenshot teilen** | Brauchbarer Mittelweg: in der Händler-App teilen → an HeimDash, gleiche Auswertung wie beim Foto |

**Haltbarkeit:** Ein Kassenbon enthält kein MHD. Die App schätzt es pro Warengruppe (Salat 3 Tage, Hackfleisch 1–2 Tage, Nudeln Monate). Man kann es korrigieren, und abgehakte Zutaten beim Kochen buchen den Vorrat ab. Das bleibt eine Schätzung, also nur Hinweise, keine Garantie.

**Nutzen im Alltag:**
- Moodboard markiert „alles da“ bzw. „2 fehlen“
- „Muss bald weg“-Zutaten bevorzugt die KI in Vorschlägen
- Fehlendes geht auf die HA-Einkaufsliste

## 10. Umsetzung in Schritten

1. **Grundgerüst ohne KI.** Datenmodell, Speicher, Sammlung mit 3–4 Beispielrezepten, Detailseite, Kochmodus mit Schritten, Timern (vorhandene Bausteine), Portionen umrechnen, Zeitplanung mit Tests, lokale Sprachbefehle im Kochmodus. Fertig, wenn ein Beispielrezept mit Ofen und Herd komplett per Sprache und Touch durchgekocht werden kann und die Fertigzeit stimmt.
2. **KI-Rezepte.** Werkzeuge aus Abschnitt 8, Schema-Prüfung, Detailseite und Kochmodus mit KI-Rezepten, Speichern, Rezepte diktieren.
3. **Lust finden und Entscheiden.** Moodboard, Filter-Chips, Vergleich, Websuche mit Quellen, Bilder (Quelle, generiert, Platzhalter), „Was koche ich heute?“ öffnet die App.
4. **Abschluss und Vorlieben.** Bewertung, Foto, Notizen, „fertig um“ mit Erinnerung, Einkaufsliste, Vorlieben pro Profil.
5. **Vorrat.** Kassenbon-Foto, geschätzte Haltbarkeit, Vorschläge nach Vorrat; eBon per Mail als Option.

## 10a. Stand der Umsetzung (04.11.2026)

Alle fünf Schritte sind gebaut, Unit-Tests grün, im Emulator angesehen. Mit echtem KI-Schlüssel, Kamera und Home-Assistant-Einkaufsliste noch nicht am Tablet geprüft.

| Teil | Dateien |
| --- | --- |
| Datenmodell, Zeitplanung, Kochablauf, Vorrat | `data/recipes/` (`Recipe`, `CookingPlanner`, `CookingSession`, `Pantry`, `RecipeHub`) |
| Sprachbefehle im Kochmodus (lokal) | `data/recipes/CookingVoice.kt`, `CookingReplies.kt`, Haken `local` im `AssistantCoordinator` |
| KI-Werkzeuge | `assistant/ai/RecipeTools.kt`: `recipe_ideas`, `recipe_compare`, `recipe_show`, `recipe_save`, `cooking`, `pantry`; Einkaufsliste: `assistant/ai/ShoppingTools.kt` (`shopping_list`) |
| Bilder | `data/recipes/RecipeImages.kt` (Foto → Bild-URL → `og:image` → Fotosuche: Commons, Openverse, Wikipedia → Platzhalter) |
| Fotos lesen (Kassenbon, Kochbuch) | `data/recipes/VisionReader.kt` (OpenAI, sonst Anthropic) |
| Oberfläche | `ui/recipes/` |

Abweichungen vom Konzept:
- Kochbefehle brauchen weiter das Wakeword („Hey Jarvis, weiter“). Ohne Wakeword zuzuhören bräuchte ein eigenes Erkennungsmodell für „weiter“ & Co.
- Die KI hat kein Gedächtnis über mehrere Anfragen; „das dritte“ funktioniert, weil der Stand des Moodboards bei jeder Anfrage als Kontext mitgeht.
- Vorlieben gelten für den Haushalt, nicht pro Profil.

## 10b. Überarbeitung (04.11.2026, abends)

Nach dem ersten Ausprobieren:

- **Kochmodus entschlackt:** Statt der großen Zeitleiste eine schmale Schrittleiste (ein Segment pro Schritt: erledigt, läuft, aktuell). Rechts nur noch laufende Timer, Fragen an HeimDash und eine Zeile „Danach“. Zeitplan, alle Schritte und Portionen liegen hinter „Schritte“.
- **Ändern während des Kochens:** „Ändern“ öffnet einen Editor für Mengen, Zutaten, Schritte, Zeiten, Herd/Ofen und Timer (Name und Dauer). Der Fortschritt bleibt erhalten (`CookingSession.withRecipe`). Änderungswünsche gehen auch an die KI („ohne Sahne“); `recipe_show` ändert im Kochmodus das laufende Rezept.
- **Zwischenfragen:** Feld „Frage zum Rezept“ auf Detailseite und im Kochmodus, mit Vorschlägen. Die Antwort steht im Rezept und wird vorgelesen, ohne Sprachblase. Gesprochene KI-Antworten landen dort ebenfalls, solange die App offen ist. Die KI bekommt dafür Zutaten und Schritte als Kontext.
- **Sprachblase blockiert nicht mehr:** Steht die Antwort, gehen Berührungen unterhalb der Blase direkt an die App (scrollen, tippen). Ist fertig gesprochen, schließt sie sich dabei.
- **Bilder:** Reihenfolge jetzt eigenes Foto → Bild-URL → `og:image` der Quelle → Wikipedia-Artikelbild (nur wenn der Artikel wirklich das Gericht ist, `wikiMatches`) → erzeugtes Symbolbild → Platzhalter. Symbolbilder standardmäßig auch für Ideen; die KI soll für Ideen im Netz suchen und echte Bild-URLs mitgeben.
- **Favoriten und Verlauf:** Herz auf Kacheln und Detailseite; „Meine Rezepte“ hat „Alle · Favoriten · Gekocht“. Jeder Abschluss schreibt einen `CookLog` (Datum, Portionen, Bewertung, Foto; bei nicht gespeicherten Rezepten eine Kopie zum Wiederöffnen).
- **Timer oben links:** neben dem Zifferblatt Symbol (Ofen, Topf, Pfanne, Kühlen, Ruhen; aus dem Rezeptschritt oder dem Namen) und Name samt Endzeit.

## 10c. Bilder: echte Fotos statt KI-Bilder (06./07.11.2026)

- **Warum die Beispielrezepte nur den Platzhalter zeigten:** Außer Bild-URL und `og:image` (fehlen bei eigenen Rezepten) gab es nur das Wikipedia-Artikelbild, das für Lachs und Curry absichtlich nicht greift (`wikiMatches`), und das KI-Symbolbild. Das brauchte einen OpenAI-Schlüssel, und Fehler der Bild-API wurden still verschluckt.
- **Neue Kette:** eigenes Foto → schon geladenes Bild → Bild-URL → `og:image` der Quelle → Fotosuche → Platzhalter. Für alle Rezepte gleich, auch die Beispielrezepte. Keine KI-Bilder und keine mitgelieferten Bilder mehr; die Einstellung „Symbolbilder erzeugen“ und `image_prompt` sind entfernt. Früher erzeugte Symbolbilder auf dem Gerät werden beim nächsten Anzeigen verworfen und durch ein Foto ersetzt.
- **Fotosuche** (`photoQueries`, `photoFits`): Anfragen von genau zu grob, z. B. „Ofen-Lachs mit Zitronen-Kartoffeln“ → „Lachs Kartoffeln“ → „salmon potatoes“ (kleines Wörterbuch `FoodWords`). Ein einzelnes Wort wie „Lachs“ wird nie gesucht. Pro Anfrage erst Wikimedia Commons (Dateisuche, Rasterbilder), dann Openverse (offene Fotos u. a. von Flickr), zuletzt das Wikipedia-Artikelbild. Alle drei ohne API-Schlüssel. Ein Treffer zählt nur, wenn sein Titel die Suchwörter trägt (bis zwei Wörter alle, sonst zwei Drittel), er JPEG/PNG/WebP ist, die kürzere Seite mindestens 400 px misst (nach dem Laden erneut geprüft) und das Seitenverhältnis zwischen 0,6 und 2 liegt. Es gelten weiter `PublicOnlyDns` und die Timeouts; das Bild wird einmal geladen und unter dem Titel abgelegt.
- **Wiederholung:** Ohne Treffer oder bei Fehlern wird nach 10 min, 1 h, dann alle 6 h erneut gesucht (`RetryGate`), nie für immer gesperrt. Suchfehler gehen ins Log (`RecipeImages`).
- **Ergebnis mit den Beispieltiteln** (lokal nachgestellt am 07.11.2026): Aglio e Olio → Commons „Spaghetti aglio e olio KB“; Ofen-Lachs → Commons „Graved Lachs Kartoffeln Senfsosse“ (Lachs mit Kartoffeln, aber gebeizt statt aus dem Ofen); Gemüse-Curry → Commons „Basmati-Reis mit einem Mango-Curry“.

## 10d. Rezeptwunsch an den Assistenten (14.11.2026)

- Ein bestimmtes Gericht („mach mir Spaghetti Carbonara“, „ich will Pfannkuchen backen“, „zeig mir ein Rezept für Linsensuppe“) geht direkt an `recipe_show`, ohne Moodboard und ohne Rückfrage: gespeichertes Rezept per `saved_id`, sonst ein echtes Rezept aus dem Netz. `recipe_ideas` nur, wenn noch offen ist, was es geben soll.
- `recipe_show` öffnet die Rezepte-App **hinter der Antwort** (`RecipeHub.peek`, wie Wetter oder Timer) statt sie nach vorn zu reißen, und legt eine Karte in die Sprachblase (`ToolOutcome.Result.card` → `AssistantState.Answer.cards`, `assistant/ai/AnswerCard.kt`, `ui/panels/AnswerCards.kt`): Bild, Titel, Dauer, Zutaten, Portionen, Quelle.
- Tipp auf die Karte: `RecipeHub.reveal` holt genau dieses Rezept auf die Detailseite und die App nach vorn, die Blase schließt. Ohne Tipp bleibt das Rezept auf der Detailseite liegen; beim nächsten Öffnen der Rezepte-App ist es da.
- Die KI sagt dazu nur einen kurzen Satz („Hier ist Spaghetti Carbonara, in 25 Minuten fertig.“). Diese Antwort landet nicht als Zwischenfrage im Rezept.

## 11. Offene Entscheidungen

- Generierte Bilder für erfundene Rezepte: ja (wenige Cent pro Bild) oder nur Platzhalter?
- Standardportionen (2?) und ob Vorlieben pro Profil oder für den Haushalt gelten
- Kochmodus ohne Wakeword: nur während er offen ist (Vorschlag) oder auch auf der Detailseite?
