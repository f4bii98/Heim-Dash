# Design

Vorbild für Bedienung und Anmutung ist Apples Home-Hub **HomeView** (vorgestellt am 13.10.2026). Wir übernehmen Ideen und Abläufe, aber keine Apple-Assets: eigene Icons, freie Schrift, eigener Code. Was erlaubt ist und was nicht, steht in [LEGAL.md](LEGAL.md).

## Bedienkonzept

| HomeView | HeimDash |
| --- | --- |
| **Faces** als Startbildschirm: Fotos, Uhr, Geräte, Kamera-Raster bis 9 Feeds | Faces zum Durchwischen: Home-Mosaik (Datum, Uhrzeit, Thermostat, Uhr, Live-Kamera, Wetter, Geräte), Home Modular (quadratisches Kachelraster wie bei HomeView, siehe [Home Modular](#home-modular)), Widgets (sechs Plätze ohne Kästen, belegt über Anpassen → Widgets), Digitaluhr, gestapelte Digitaluhr, Analoguhr, Relief-Analoguhr, animiertes Wetter, Weltuhr, Musik-Cover, Fotos (mit Tiefeneffekt), Kalender, Kameras. Timer und Türklingel erscheinen von selbst darüber |
| Faces anpassen: langer Druck, „Customize“ mit Stil, Farbe, Schrift, Widgets | Langer Druck öffnet die Galerie: Name in Großbuchstaben oben, Nachbarn seitlich angeschnitten, unten die Pille „Anpassen“, unten rechts ein rundes „+“ für „Neues Face hinzufügen“ (Rubriken mit Überschrift, Beschreibung und Vorschauen). Der Editor hat Reiter für Stil, Widgets, Farbe (Punkte rechts, „Automatisch“ nach Tageszeit), Schrift und Hintergrund; gespeichert wird in `FaceStore` |
| Wischen nach oben öffnet ein App-Raster mit runden Icons | Wischen nach oben öffnet das Raster mit gerenderten Icons (`res/drawable-nodpi/app_*.png`). Das Raster **scrollt frei nach unten** (keine Seiten, es bleibt stehen, wo man loslässt), rechts erscheint nur beim Scrollen ein schmaler Balken wie bei Apple; ganz oben schließt Ziehen nach unten den Startbildschirm. Oben „GUTEN TAG, NAME“ und der Profil-Avatar. Anordnung und Icon-Stil gelten pro Profil, siehe [App-Raster bearbeiten](#app-raster-bearbeiten) |
| Kamera-Live-Ansicht, Ereignisliste, Türklingel | Live-Ansicht: Kreuz, Kameraname mit „Live“ bzw. „Zuletzt aktualisiert vor 4 s“ (Standbilder aus Home Assistant), Ton. Bild als Squircle-Karte mit „● LIVE“, Nachbarkameras angeschnitten, seitlich wischen wechselt mit Feder. Unten links alle Kameras, mittig gelbes Mikrofon (nur mit Gegensprechen), rechts Ereignisliste; Kurzbefehle (Außenlicht, Summer, Tür) neben dem Mikrofon. Ereignisliste (auf breiten Tablets als Spalte neben dem Bild) nach Tagen („Heute“, „Gestern“) mit Vorschaubild, Beschreibung, Uhrzeit, Dauer. Türklingel: randloses Livebild mit Name und Aktualisierung, Antippen öffnet die Live-Ansicht. Das Außenlicht leuchtet sichtbar im Bild |
| Musik mit großem Cover und Warteschlange | Musik-App: Cover links, Spulen, Steuerung, Lautstärke; Listen-Knopf zeigt die Warteschlange mit Covern |
| Widgets und Smart Stack, der je nach Tageszeit wechselt | Widget-Leiste auf dem Home-Face, Smart Stack (morgens Wetter + Termine, abends Szenen) |
| Apps im iPad-Layout | Seiten mit Seitenleiste für Räume, Kacheln rechts |
| Rezepte als Schritt-für-Schritt-Anleitung mit Timern und Zutaten-Abhaken | Rezept-Ansicht, von der KI befüllt (siehe [AI-VIEWS.md](AI-VIEWS.md)) |
| Abstand bestimmt die Detailtiefe | Im Leerlauf große, einfache Uhr; bei Berührung oder Annäherung die volle Ansicht |
| Siri als Hauptbedienung, Touch zusätzlich | Sprache und Touch gleichwertig |

## Seitenstruktur

```
Face (Uhr / Fotos / Home / Kameras)   ← links/rechts wischen
   │ nach oben wischen
   ▼
App-Raster
   ├── Home        Räume, Szenen, Kacheln, Detailansicht per langem Tippen
   ├── Kameras     Raster bis 3×3, Tippen = Vollbild
   ├── Rezepte     gespeicherte Rezepte + aktive Koch-Ansicht
   ├── Kalender    Tag / Woche, aus Home Assistant
   ├── Listen      Einkauf und Aufgaben (HA-To-do-Listen)
   ├── Timer       mehrere parallele Timer
   └── Einstellungen (PIN-geschützt)
```

Die KI-Ebene liegt über allem: ein Sprach-Overlay, das jede Seite öffnen oder befüllen kann.

## Gesten

Nach den Hands-ons von HomeView (Oktober 2026). Alle Gesten folgen dem Finger und lassen sich mittendrin abbrechen.

| Geste | Wirkung |
| --- | --- |
| Auf einem Face links/rechts wischen | Face wechseln |
| Über das letzte Face hinaus nach links wischen | Startbildschirm kommt von rechts; nach rechts wischen führt zurück |
| Irgendwo auf den Faces nach oben wischen | Startbildschirm; nach unten wischen schließt ihn |
| In einer App vom unteren Rand nach oben wischen | App schließen, zurück zum Startbildschirm (der Griff unten zeigt das an) |
| Vom oberen Rand herunterziehen (Mitte/links) | Sprach-Overlay (bei HomeView: Siri) |
| Irgendwo auf den Faces nach unten wischen | Sprach-Overlay: vom oberen Rand wird Dunkelheit heruntergezogen, ein Tropfen reißt ab und wird zur Sprachblase; nach oben wischen oder Antippen schließt es |
| Von der rechten oberen Ecke herunterziehen | Kontrollzentrum (siehe [Kontrollzentrum](#kontrollzentrum)); nach oben ziehen oder Tippen neben die Flächen schließt es |
| Langer Druck auf ein Face | Face-Galerie: verkleinerte Faces durchwischen, Antippen wählt; Anpassen, Entfernen, Hinzufügen |
| Im Kalender senkrecht wischen | voriger / nächster Monat; Tag antippen zeigt rechts seine Termine |
| Zurück-Taste | schließt die oberste Ebene: Panel → Face-Auswahl → App → Startbildschirm |

Randgesten beginnen in einer 56 dp hohen Zone am oberen bzw. unteren Rand. Ohne Kiosk-Modus blendet Android beim Ziehen vom oberen Rand kurz die Statusleiste ein.

## Bildschirmgrößen

HomeView hat ein fast quadratisches 7″-Display. Android-Tablets sind meist 16:10 und 10–12″ groß. Deshalb gibt es kein festes Layout, sondern ein Raster, das sich an die verfügbare Breite anpasst.

| Klasse | Breite | Beispiel | Layout |
| --- | --- | --- | --- |
| Kompakt | < 600 dp | Handy, kleines Tablet hochkant | 1 Spalte, Räume als Tabs oben |
| Mittel | 600–840 dp | Tablet hochkant | Kachelraster 3–4 Spalten, Räume als Tabs |
| Groß | 840–1200 dp | 11″-Tablet quer | Seitenleiste + Raster 4–5 Spalten |
| Sehr groß | > 1200 dp | 12″+ quer | Seitenleiste + Raster 5 Spalten |

- Alle Größen (Kacheln, Abstände, Schrift) kommen aus einer zentralen Token-Datei und skalieren mit der Klasse
- Kacheln haben feste Seitenverhältnisse (1×1, 2×1, 2×2), das Raster füllt die Breite
- Faces sind zentriert und nutzen bei 16:10 die zusätzliche Breite für eine Widget-Spalte
- Getestet wird mit Compose-Previews für jede Klasse und mit Emulator-Profilen

## Home Modular

Face nach HomeViews „Home Modular“ (`HomeModularFace.kt`, Daten in `data/ModularFace.kt`):

- **Raster:** anders als bei HomeView (Quadrat) fürs Querformat gebaut: drei Reihen quadratischer Einheiten, so groß wie das Display zulässt, mittig. Fünf Layouts im Reiter Stil (`ModularLayout`): Thermostat groß (2×2 links, drei Spalten daneben, unten eine breite Kachel), 4×3, 5×3, Breite Kacheln (2×1 oben und unten) und Mit Infospalte (links Uhr, Datum, Wetter, daneben 4×3). Gespeichert sind 15 Plätze (`tiles=` in `FaceStore`); Layouts mit weniger Plätzen nutzen die ersten. Ohne eigene Belegung gilt `defaultModularTiles` je Layout: Thermostat, Home-Symbol, Geräte (Favoriten zuerst), Szenen, auf den letzten Plätzen bis zu zwei Kameras. Editor-Vorschau und Galerie zeigen das Face im Seitenverhältnis des Displays.
- **Kacheln:** Geräte (Symbol, Name, Raum), Szenen, Uhr I (Minutenteilung) und Uhr II (Stundenstriche), Home-Symbol (öffnet die Home-App), Kamera-Livebild. Thermostat mit großer Solltemperatur; in der großen Kachel dazu ↓ ↑ und „Raum · Ist-Temperatur“. Eingeschaltete Lichter tönen die Kachel in ihrer Lichtfarbe, das Symbol leuchtet farbig, der Untertitel zeigt die Helligkeit in %. Andere Geräte werden beim Einschalten hell. Breite Kacheln (2×1) zeigen Symbol oder Temperatur links und Name und Zustand daneben; die breite Uhr hat das Zifferblatt links und Uhrzeit und Wochentag daneben.
- **Kachelfarbe** (Reiter Farbe, Punkte rechts): Dunkles Glas (Standard), Hell, Grau, Rosé, Sand, Salbei, Nacht. „Automatisch“ ist tagsüber hell, abends Rosé, nachts dunkles Glas (`autoModularTint`). **Hintergrund** (eigener Reiter): Hintergrundbild, abgedunkelt oder schwarz.
- **Toast:** Antippen schaltet und zeigt oben über den Kacheln eine Pille mit rundem Symbol in Gerätefarbe (grau, wenn aus), Name und neuem Zustand („An“/„Aus“, bei Schlössern „Verriegelt“ …, bei Szenen „Aktiviert“). Sie federt herein und nach 2 s wieder weg; erneutes Schalten ersetzt sie. Langes Drücken öffnet wie gewohnt den Regler.
- **Widgets:** Im Editor bekommen alle Plätze einen Rahmen, leere ein „+“. Antippen öffnet „Szene oder Gerät wählen“ (`FaceTilePicker.kt`): Suchfeld, dann Rubriken Sonstiges (Uhr I, Uhr II, Home, Leer), Kameras, Szenen und je Raum die Geräte. „Automatisch belegen“ unter der Vorschau verwirft die eigene Belegung.
- **Leistung:** deckende Flächen oder vorberechnetes Milchglas, kein Liquid Glass; jede Kachel liest nur ihr eigenes Gerät, Farben animieren nur beim Schalten.

### Anpassen-Editor

Wie bei HomeView für alle Faces: schwarzer Grund, oben die Reiter in einer seitlich scrollbaren Zeile mit weichen Rändern (aktiv weiß, die übrigen grau; der gewählte wandert in die Mitte), mittig die verkleinerte Vorschau mit weißem Rahmen, rechts eine senkrechte Leiste mit Layouts, Farbpunkten oder Optionen, unten links das X, unten rechts der blaue Haken. Im Reiter Farbe steht unter der Vorschau die Pille „Automatisch“.

## Visuelle Sprache

- **Glas-Look:** Zwei Arten Glas, siehe [Liquid Glass](#liquid-glass). Wo kein Liquid Glass liegt, wird der Hintergrund einmal gerendert und einmal in 1/8 Auflösung weichgezeichnet; jede Glasfläche zeigt den passenden Ausschnitt dieser Kopie, darüber eine helle Tönung und eine feine Kante.
- **Ecken:** Squircles und konzentrische Ecken wie bei Apple, siehe [Ecken](#ecken).
- **Hintergründe:** Petrol-Falten und Bänder in sechs Farben, portiert aus [HouseView](https://github.com/dandoingdev/HouseView) (MIT); dazu „Foto“ (eingebautes Foto oder eigene aus „Fotos senden“). Gewählt unter *Einstellungen → Erscheinungsbild* (`WallpaperChoice`), bleibt über Neustarts erhalten. Oben steht das Erscheinungsbild *Automatisch / Hell / Dunkel* (`Appearance`); *Automatisch* wechselt bei Sonnenauf- und -untergang (aus dem Wetter). Darunter je ein Platz für den hellen und den dunklen Hintergrund: Antippen wählt, für welchen Platz die vorgefertigten und eigenen Bilder darunter gelten, das „+“ holt ein Bild aus der Mediathek (Bildauswahl des Systems, im Kiosk freigegeben). Ohne eigenen dunklen Hintergrund wird der helle abgedunkelt („Abgedunkelt“). Die App selbst bleibt dunkel; das Erscheinungsbild steuert nur den Hintergrund.
- **Kacheln:** quadratisch, Icon oben, Name und Raum/Zustand darunter, zentriert; aus = Glas, an = fast weiß mit farbigem Icon. Thermostat als 2×2-Kachel mit großer Zahl und Pfeilen
- **Raumklima:** wie die Sensor-Kacheln in Apples Home, links ausgerichtet: oben der Raum, darunter groß die Temperatur (eine Nachkommastelle), klein mit Tropfen die Luftfeuchtigkeit, wenn es eine gibt; breit (2×1) steht sie rechts. Quelle sind `sensor.*` mit `device_class` temperature in einem Raum; die Luftfeuchtigkeit kommt vom selben Gerät oder vom einzigen Feuchtigkeitssensor im Raum (`ClimateSensors.kt`). „Automatisch“ zeigt je Raum einen Sensor mit Luftfeuchtigkeit am selben Gerät (etwa Aqara), damit Drucker-Düsen und Ähnliches draußen bleiben; alle anderen lassen sich in der Auswahl unter „Klima“ wählen
- **Schrift:** **Inter** (SIL Open Font License). Sie ist der SF-Schrift von Apple sehr ähnlich und darf frei mitgeliefert werden. Ziffern mit `tnum` (gleich breit) für Uhr und Werte
- **Icons:** **Material Symbols Rounded** (Apache 2.0) als Basis, gefüllt und abgerundet; eigene Icons im gleichen Stil, wo nötig. Keine SF Symbols
- **Dunkel als Standard**, nachts automatisch noch gedimmter

## Liquid Glass

Die Kacheln auf dem Hauptbildschirm sind Liquid Glass im Stil von iOS 26: Das Glas bricht den Hintergrund am Rand, hat ein Glanzlicht von oben links und färbt das, was durchscheint, leicht ein. Unter dem Finger wölbt, dehnt und erhellt es sich (Vitros `interactive`); die Kachel federt dabei nicht zusätzlich ein (`liquidPressScale`).

- **Grundlage:** [Vitro](https://github.com/itshedimisawi/vitro) (Apache 2.0), AGSL-Shader ab Android 13, darunter eine Annäherung. Der Quellcode liegt im Projekt unter `android/app/src/main/java/io/github/itshedimisawi/vitro/` (Stand Commit `3384d04`), weil der Shader für [Squircles](#ecken) angepasst ist. Änderungen sind dort mit „HeimDash:“ markiert.
- **Woher das Glas sein Bild hat:** Die Faces-Ebene (`HeimDashApp.kt`) schaltet Liquid Glass über `LocalLiquidBackdrop` ein. Jedes Face legt darunter einen eigenen, unsichtbaren Backdrop mit dem scharfen Hintergrund an (`hiddenGlassBackdrop`), den seine Kacheln mit `glassEffect` nutzen.
- **Kacheln:** `Modifier.liquidGlass(minimum)` in `ui/components/Glass.kt`, Material `TileGlass`. Immer das dunkle Material, weil Text und Symbole auf den Kacheln weiß sind; Vitro wählte sonst über hellen Hintergründen das helle. Eingeschaltete Geräte legen ihre helle Farbe deckend aufs Glas.
- **Scheibe des App-Rasters:** bewusst kein Liquid Glass, sondern das vorberechnete Milchglas mit `liquidRim` (als Squircle). Die bildschirmgroße Scheibe mit Vitro neu zu rechnen, gab bei jedem Hochziehen sichtbare Hänger.
- **Wo nicht:** Scheibe und Widgets im App-Raster, Apps und Einstellungen behalten das vorberechnete Milchglas (`Modifier.glass`). Ohne `LocalLiquidBackdrop` fällt auch `liquidGlass` darauf zurück.
- **Leistung:** Liquid Glass darf nicht ruckeln. Gemessen auf dem Honor-Tablet mit `dumpsys gfxinfo` (Median / 90. Perzentil der Frame-Zeit), Stand nach der Optimierung:

  | | main ohne Liquid Glass | erste Fassung | jetzt |
  | --- | --- | --- | --- |
  | Ruhe auf dem Face | 29 ms | 89 ms | 20 ms |
  | Wischen zwischen Faces | 20 / 36 ms | 40 / 97 ms | 21 / 34 ms |
  | Raster hoch- und runterziehen | 15 / 38 ms | 29 / 300 ms | 17 / 53 ms |

  Was es gebracht hat:
  - **Rechnen nur bei Änderung:** Das Glas zeichnet den scharfen Hintergrund live weich (10 dp), aber das Ergebnis liegt in einer zwischengespeicherten Ebene. Im Stillstand kostet es nichts. Ein Versuch mit vorab weichgezeichnetem Hintergrund war kaum schneller, sah aber deutlich weniger nach Glas aus.
  - **Glas wandert mit:** Jedes Face und der Startbildschirm haben einen eigenen unsichtbaren Backdrop, der mit ihnen verschoben wird, und Vitro misst die Lage gegen den Backdrop statt gegen den Bildschirm. Beim Wischen und Hochziehen rechnet das Glas deshalb nicht neu; die fertige Ebene wird nur verschoben.
  - **Material nur bei Änderung neu:** Vitro nahm das Material bei jedem Zeichnen neu auf (etwa jede Sekunde wegen des Zeigers der Uhr). Jetzt nur, wenn sich Lage, Größe, Form oder Glas ändern.
  - **Kein Schatten unter den Kacheln:** Vitros Schatten ist ein Shader, der in jedem Frame läuft, und kostete allein rund 25 ms GPU pro Frame. Beim dunklen Glas ist er ohnehin kaum sichtbar. Ein Ersatz durch `softShadow` wirkte zu schwer.
  - **Squircles schneiden in eigener Ebene zu:** Ein Squircle ist ein Pfad, ihn als Maske für jedes Icon in jedem Frame anzuwenden kostete beim Scrollen spürbar GPU. Icons und Widgets im Raster nutzen `squircleClip`, das einmal zuschneidet und dann nur das Bild verschiebt.
  - **Shader nicht neu übersetzen:** Der Startbildschirm entsteht bei jedem Hochziehen neu, und damit auch Vitros Shader. Vitro hebt sie jetzt auf und nutzt sie wieder.

  Der Startbildschirm war schon ohne Liquid Glass das Langsamste auf dem Tablet (gemessen mit langsamem Fingerzug: Hochziehen 34 / 69 ms, Scrollen 42 / 53 ms auf main). Mit Liquid Glass auf der Scheibe waren es beim Hochziehen 34 / 150 ms; deshalb hat sie wieder das Milchglas. Jetzt: Hochziehen 28 / 69 ms, Scrollen 48 / 57 ms.

  Bei jeder Änderung am Glas erneut messen. Wichtig ist, dass es im Stillstand gut aussieht; während Animationen darf das Glas ungenauer sein (es wandert mit statt neu zu rechnen). Leistung geht vor.

## App-Raster bearbeiten

Wie bei HomeView, aber für das größere 16:10-Tablet ausgelegt statt 1:1 übernommen.

- **Raster:** quer vier Zeilen hoch, die Spaltenzahl folgt der Breite (4–10; auf dem Honor-Tablet quer acht). Icons 1×1, Widgets 2×2. Gespeichert wird pro Profil nur die Reihenfolge der Einträge (`LauncherLayouts`, SharedPreferences `launcher`); `GridPacking.pack` legt sie zeilenweise an die erste freie Stelle, also ohne Lücken. Neue Apps und Widgets anderer Apps kommen ans Ende, das Plus bleibt immer letztes. Ohne gespeicherte Anordnung gilt die Grundanordnung (Musik oben, Wetter, Termine, Zuhause).
- **Langer Druck auf ein Icon oder Widget:** startet den Bearbeiten-Modus und hebt das Element gleich an (leicht vergrößert). Über einer anderen Zelle nimmt es deren Platz ein, die anderen gleiten mit Feder an ihren neuen Platz; am oberen oder unteren Rand scrollt das Raster mit. Gespeichert wird beim Loslassen.
- **Langer Druck auf freie Fläche:** Bearbeiten-Modus und Glas-Menü direkt über der Fingerspitze mit „Widget hinzufügen“ und „Anpassen“.
- **Bearbeiten-Modus:** Icons und Widgets zittern leicht (Widgets schwächer), Widgets haben „−“ oben links, ✓ oben rechts an der Stelle des Avatars beendet; ebenso Tippen auf freie Fläche oder Zurück. Apps öffnen sich in dem Modus nicht. Fremde Widgets bekommen eine Fläche darüber, damit sie sich ziehen lassen; „−“ entfernt ein fremdes Widget für alle Profile (es gibt nur einen Widget-Host).
- **Widget wählen:** Sheet mit X, eigene Widgets als Live-Vorschau in echter Größe, verkleinert, darunter App-Name und Widget-Art (Smart Stack, Musik, Wetter, Kalender, Home, Fotos), dann die Widgets installierter Android-Apps. Quer fünf Vorschauen pro Reihe. Neue Widgets kommen nach oben.
- **Smart Stack:** Musik, Wetter, Termine und Zuhause an einem Platz, seitlich zum Blättern (senkrecht kollidierte es mit dem Scrollen), Seitenpunkte statt Beschriftung.
- **Anpassen:** Icon-Stile Standard / Dunkel / Klar / Getönt, darunter Immer / Automatisch (Stil nur von 20 bis 7 Uhr). Umgesetzt als Farbmatrix auf die vorhandenen Icons (`IconFilter`), keine neuen Assets: Bilder bekommen sie als `colorFilter` beim Zeichnen, gemalte Icons rechnen ihre Farben vorher um. Getönt nimmt die Farbe des Profils.
- **Leistung:** Außerhalb des Bearbeitens kostet das nichts zusätzlich: Positionen werden erst beim Platzieren gelesen, die Zitter-Ebene und die Uhr dafür gibt es nur im Bearbeiten-Modus, Icon-Stile brauchen keinen Zwischenpuffer. Im Bearbeiten-Modus meldet das Raster „scrollt“, damit der Startbildschirm direkt statt über seine Zwischenebene zeichnet. Das Fotos-Widget wechselt nur alle zehn Minuten und animiert nicht.

## Ecken

Zwei Regeln von Apple, übers ganze Home-Layout:

**Squircles** (`RoundedCornerStyle.continuous`). Ecken sind keine Kreisbögen, sondern Superellipsen: Die Krümmung beginnt weich an der Kante. `SquircleShape` in `ui/components/Squircle.kt` ersetzt `RoundedCornerShape` auf den Faces, im App-Raster, bei Icons, Widgets, Kacheln, Schatten (`softShadow`) und App-Fenstern.

- Gezeichnet wird genau Apples Eckkurve (`UIBezierPath` bzw. SwiftUI `.continuous`): drei Bézier-Stücke je Ecke, die 1,528 · r weit in die Kanten reichen. An der Spitze nimmt sie so viel weg wie ein Kreisbogen mit Radius r, setzt aber weich an der Kante an.
- Passt die Kurve nicht mehr (r größer als etwa ⅓ der kurzen Seite), geht die Ecke stufenlos in eine Kapsel über.
- Der Vitro-Shader braucht eine Formel statt Bézier-Kurven: eine Superellipse |x|ⁿ + |y|ⁿ = Eⁿ mit E = 1,22 · r und n = 2,56 (`corner()` in `GlassShaders.kt`, `squircleCorner()` in Kotlin). Sie trifft Apples Kurve auf 0,3 % von r, also unter einem Pixel. `SquircleTest` prüft das.
- Erster Versuch war eine Superellipse mit n = 4: an der Spitze 6 % von r zu eckig, das sah kantig aus.
- Unter Android 13 zeichnet Vitros Annäherung die Glaskante noch mit Kreisbögen.

**Konzentrische Ecken** (`ConcentricRectangle`). Liegt eine Fläche in einer anderen, läuft ihre Rundung parallel zur äußeren: innerer Radius = äußerer Radius − Abstand, mindestens ein Mindestradius.

- `ConcentricContainer` mit `Modifier.concentricContainer()` und `LocalConcentricContainer` markiert die äußere Fläche, `rememberConcentricShape(minimum)` rechnet jede Ecke eines Elements einzeln aus seinem Abstand zur nächsten Behälterecke.
- **Display → Scheibe:** Die Scheibe des App-Rasters sitzt 6 dp im Display und hat dessen Radius minus 6 dp (mindestens 12 dp). Den Displayradius liefert `displayCornerRadius()`; das Honor-Tablet meldet keinen, dort gelten 18 dp.
- **Mosaik → Kacheln:** Das Kachel-Mosaik eines Faces ist Behälter mit 1,6 × Kachelradius, die Kacheln nutzen `liquidGlass(tileRadius)`. So sind die äußeren Ecken der Eckkacheln, zum Tabletrand hin, deutlich runder; alle anderen Ecken behalten den Kachelradius. (Erst war das Face mit dem Displayradius der Behälter. Weil der Rand breiter ist als die 18 dp, bekamen dann aber alle Kacheln überall den Mindestradius.)
- **Platz → Inhalt im Editor:** Inhalte in den Platzrahmen der Faces nutzen `SlotRadius − SlotInset`.

## Kontrollzentrum

Nach dem Kontrollzentrum von HomeView (`ui/panels/ControlCenter.kt`). Hinter ihm wird alles live unscharf und abgedunkelt; die Flächen sind helles, durchscheinendes Glas (`glass(…, useBackdrop = false)`), damit das unscharfe Face durchscheint und kein zweites Hintergrundbild gezeichnet wird. Tippen neben die Flächen schließt.

**Breite:** HomeView ist fast quadratisch, das Tablet quer 16:10. Ab 900 dp Breite (Honor-Tablet quer) stehen deshalb Musik, Regler und Knöpfe links (40 % der Breite, 420–500 dp) und die Geräte-Pillen rechts über die ganze Höhe in so vielen Spalten, wie bei mindestens 200 dp je Pille passen; der Raster-Knopf tauscht dort nur den Inhalt rechts. Schmaler bleibt es eine höchstens 640 dp breite Spalte wie bei HomeView mit zwei Pillen-Spalten. Insgesamt höchstens 1240 dp breit, mittig.

- **Kopf:** links Wochentag und Datum in Großbuchstaben („SONNTAG 15 NOV“), darunter die Uhrzeit. Rechts die Profil-Pille: Avatar in der Profilfarbe (Initialen oder Bild) und Name. Antippen klappt darunter die Personen und „Zusammen“ (Haushaltsansicht) auf.
- **Musik:** `CompactNowPlaying` (in `NowPlayingCard.kt`, gleiche Logik wie die Musikkachel): kleines Cover, Titel, Interpret, Ausgabe-Knopf (öffnet die Ausgabewahl über der Karte), Fortschritt, Zurück / Play / Weiter.
- **Regler:** zwei hohe Kapseln für Bildschirmhelligkeit (gelbe Sonne) und Lautstärke (türkiser Lautsprecher), hellgrau von unten gefüllt. Ziehen folgt dem Finger, Tippen setzt den Wert. Die Füllung wird nur im Zeichnen gelesen, Ziehen komponiert nichts neu.
- **Runde Knöpfe:** WLAN (weiß mit blauem Symbol, solange das Tablet im WLAN ist, sonst durchgestrichen; öffnet die Einstellungen), Nicht stören (System-„Nicht stören“; ohne Zugriff öffnet es die Systemseite zum Erteilen), Gegensprechen, Bildschirm abdunkeln, Faces anpassen, Einstellungen. Langer Druck auf Einstellungen: „Klingel testen“ und „Zum Android-Startbildschirm“.
- **Geräte:** Feld mit Pillen in zwei Spalten, scrollbar: rundes Symbol (an: in Gerätefarbe, Pille hell; aus: grau auf Glas), Name, Zustand („Verriegelt“, „Aus“, „80 %“). Gezeigt werden die Lieblingsgeräte (Label „Favorit“ in Home Assistant), ohne Favoriten alle. Antippen schaltet, langes Drücken öffnet bei Licht, Rollladen und Saugroboter die Vollansicht.
- **Raster-Knopf** unten links im Feld (gelb, wenn aktiv): zeigt alle Szenen und alle Geräte nach Räumen als Pillen. Im schmalen Layout klappen dabei Musik, Regler und Knöpfe weg, das Feld nutzt die ganze Höhe.

## Animationen und Flüssigkeit

Flüssigkeit hat Vorrang vor Effekten. Ziel: auf 120-Hz-Displays durchgehend 120 fps, auf 60-Hz-Displays nie unter 60 fps.

- **Federphysik** statt fester Dauern (`spring()` in Compose), abgestimmt auf das Apple-Gefühl: wenig Überschwingen, schnelles Ansprechen
- **Shared-Element-Übergänge:** eine Kachel wächst in ihre Detailansicht, ein Icon im App-Raster wächst zur Seite
- **Gesten folgen dem Finger:** Wischen zwischen Faces und das Hochziehen des App-Rasters sind an die Fingerbewegung gekoppelt und lassen sich mittendrin abbrechen
- **Druckfeedback:** Kacheln schrumpfen beim Antippen leicht, dazu ein kurzes Haptik-Signal
- **Vollbild-Regler** (nach HomeView): Halten auf Licht oder Rollladen öffnet eine Fläche, die sich in der Gerätefarbe von unten füllt; Ziehen irgendwo verstellt, oben und unten liegen Streifen für 100 % und 0 %. Oben X, Name mittig, Uhrzeit rechts (gilt für alle Geräte-Vollbilder); in der Mitte das Symbol und riesig die Zahl mit kleinem grauem „%“. Unten links schaltet ein runder Knopf ein und aus, unten rechts zeigt ein runder Knopf die Lichtfarbe im Regenbogenring (nur Lichter mit Farbe oder Weißtönen). Auf dem breiten Tablet (16:10 quer) sitzt die Zahl links, und rechts daneben liegt die Farbblume direkt auf der Fläche statt hinter dem Farbknopf; ihr Farbrad öffnet das Farbfeld
  - **Farbvorgaben („Blume“):** schwarzer Grund, Zurück-Pfeil und Uhrzeit; sechs große Kreise im Sechseck gleiten aus der Mitte auf ihre Plätze: kalt-, neutral- und warmweiß, dann aktuelle bzw. zuletzt genutzte Farben (`LightPalette.flower`), unten das Farbrad. Die gewählte Vorgabe bekommt einen Doppelring. Reine Weißlichter sehen fünf Weißstufen
  - **Farbfeld:** die ganze Fläche ist Farbe (Winkel = Farbton, Abstand zur Mitte = Sättigung), ein weißer Ring folgt dem Finger; das Thermometer unten rechts wechselt zum Weißtonfeld (oben kalt, unten warm). Werte gehen live und gedrosselt an Home Assistant, X stellt die alte Farbe her, ✓ übernimmt sie und merkt sie sich als zuletzt genutzt. Im Querformat liegt links auf dunklem Grund die Farbblume und rechts das Feld als große Fläche mit runden Ecken; die Blume setzt Vorgaben direkt
- **Alarmanlage:** Antippen öffnet das Vollbild (nie direkt schalten). Die Fläche hat die Zustandsfarbe – grün scharf, hell aus, orange im Übergang, rot ausgelöst –, darauf Sirene und riesig der Zustand. Die Pille unten zeigt den Modus und klappt die unterstützten Modi auf; einen Code fragt ein Ziffernblock nur ab, wenn Home Assistant ihn verlangt. Im Querformat steht der Zustand links und alle Modi stehen als große Pillen rechts daneben, ohne Aufklappen
- **Lebendige Faces:** Sekundenzeiger gleitet, der Wetterhimmel bewegt sich (Wolken, Regen, Schnee, Nebel, Blitze, Sterne, Sonnenstrahlen; höchstens drei Animationen zugleich, nur im Draw-Schritt), Fotos mit Ken-Burns-Zoom und Überblendung, der Timer-Ring läuft gleichmäßig ab
- **Dynamic Island** wie bei iPhone und HomeView: Laufende Timer und Live-Aktivitäten stehen beim Bedienen in einer schwarzen Kapsel oben in der Mitte, egal wo man ist; Antippen morpht sie zur großen Karte, eine zweite Aktivität sitzt als Blase daneben, ein abgelaufener Timer klappt sie zur Meldung auf. Im Ruhezustand wächst stattdessen eine große Karte aus dem unteren Rand (siehe [live-activities.md](live-activities.md)). Die Türklingel erscheint über allem
- **Kameras** (`ui/cameras/`, `ui/panels/Doorbell.kt`):
  - Nicht 1:1 HomeView: Das Tablet ist größer und 16:10 quer. Die Karte füllt die Höhe; ab 840 dp Breite blendet der Listen-Knopf die Ereignisliste als Spalte rechts neben dem Livebild ein (32 % der Breite, 340–440 dp, mit Feder), statt das Bild zu ersetzen. Die Spalte folgt der Kamera, die im Karussell vorne steht. Schmaler ersetzt die Liste das Bild wie bei HomeView
  - Live-Ansicht als `HorizontalPager` mit Seitenrand: Karte 16:9, so groß wie möglich bei höchstens 84 % der Breite, Nachbarn links und rechts angeschnitten. Nachbarn sind 8 % kleiner und gedämpft; Skalierung und Deckkraft werden nur in `graphicsLayer` gelesen, Wischen komponiert nicht neu. Einrasten mit Feder (Dämpfung 0,82, Steifigkeit MediumLow), Antippen einer Nachbarkarte fährt zu ihr
  - Nur die eingerastete Karte lädt schnell (alle 2 s, bis 1600 px); angeschnittene Nachbarn laden wie Kacheln (10 s, 720 px). „Zuletzt aktualisiert vor N s“ kommt aus `CameraFrames.loadedAt`; nur dieser Text tickt sekündlich. Die „● LIVE“-Plakette verschwindet, wenn 10 s kein Bild kam
  - Gegensprechen (gelber Knopf, 84 dp) nur bei Kameras mit `talk`; Home Assistant liefert dafür bisher nichts, dort stehen Kurzbefehle (Lichter, Schalter, Schlösser am Gerät der Kamera) mittig
  - Ereignisliste: Quelle ist die History (`history/history_during_period`, letzte 48 h) der `binary_sensor.*` und `event.*` am Gerät der Kamera, eingeordnet nach Geräteklasse und Name (Klingel, Person, Fahrzeug, Tier, Bewegung, Geräusch). Gleichzeitige Meldungen (Bewegung + Person) werden zu einem Ereignis, der wichtigere Typ gewinnt. Home Assistant hebt keine alten Kamerabilder auf: Beginnt ein Ereignis, holt das Tablet ein 360-px-Standbild und legt es in `files/camera-events/` ab (höchstens eins je 30 s und Kamera, drei Tage). Ohne Bild zeigt die Zeile ein Symbol; ohne passende Sensoren einen leeren Zustand mit Hinweis
  - Türklingel: randloses Livebild der Haustür-Kamera (erste mit Klingel-Entität, sonst nach Namen, sonst die erste), oben Name und Aktualisierung auf Verlauf. Antippen öffnet die Live-Ansicht und hält den 30-s-Timer an
- **Ruhe und Einbrennschutz:** Nach 2 Minuten ohne Berührung schließen Apps und Panels. Nach einer weiteren Minute auf den Faces werden die Farben in 2 Sekunden zu gedämpftem Grau, und das Bild verschiebt sich jede Minute um wenige Pixel. Die erste Berührung weckt nur auf
- **Sprachblase ohne Statuswörter:** Was der Assistent gerade tut, zeigt die Blase nur über Farbe und Bewegung. Zuhören: kräftiges Cyan-Blau, Rand und Schimmer pulsieren mit dem Mikrofonpegel, außen läuft ein Ring. Denken: gedämpftes Violett, ein heller Bogen kreist. Sprechen: warmes Grün, das im Sprechtakt atmet. Wartet sie nach einer Rückfrage auf eine Antwort, pulsiert die Zuhörfarbe langsam. Fertig: neutral, Fehler warm. Screenreader sagen den Zustand an (`VoiceActivity.description()`)
- **Reduzierte Bewegung:** Steht die Animator-Dauer des Systems auf 0, stehen alle Daueranimationen still
- **Leistung:**
  - Hintergrund wird einmal unscharf vorberechnet; live geblurrt werden nur die Glasflächen
  - Baseline Profiles und R8 für schnellen Start und ruckelfreies erstes Scrollen
  - Zustandsänderungen aus Home Assistant aktualisieren nur die betroffene Kachel
  - Messung mit Macrobenchmark (Frame-Zeiten) in der CI

## Sprachantwort und Gegensprechen

### Antwortkarte

Sobald die KI antwortet, wird aus der dunklen Sprachkapsel eine helle Antwortkarte (`AnswerSheet` in `ui/panels/VoicePanel.kt`). Zuhören und Denken bleiben in der Kapsel.

- Heller, deckender Grund (`#F8F8FA`), Squircle-Ecken, Schatten. Kein Glas und kein Weichzeichner, weil der Text länger stehen bleibt (Leistung).
- Oben links die Sprachblase als kleine dunkle Kugel (Wellenform oder Profilbild), oben rechts das Mikrofon-Symbol, damit sichtbar bleibt, ob gleich wieder zugehört wird.
- Darunter die Antwort groß (30 sp, halbfett), höchstens etwa 640 dp breit, damit die Zeilen lesbar bleiben. Etwa 4 Zeilen stehen ohne Scrollen, längere Antworten scrollen in der Karte.
- Darunter kleine graue Pillen: Erledigtes mit Haken und je Website eine Quelle mit Kurznamen („Wikipedia“ statt „de.wikipedia.org“, `siteName()`). Antippen öffnet die Seite.
- Bild: Zeigt die KI eines (`show_image`, Karte `AnswerCard.Image`), steht es im Querformat **rechts neben dem Text** als Squircle-Karte (440 dp breit); die Karte wird dafür bis 1180 dp breit. Das Tablet ist größer als HomeView und 16:10, deshalb nebeneinander statt untereinander. Findet sich kein Bild, verschwindet der Platz wieder.
- Rezept- und App-Karten folgen darunter in heller Variante (`CardColors.Light`).

Bilder lädt `AnswerImages`: direkte Bildadresse oder Vorschaubild einer Seite (Wikipedia über die REST-Zusammenfassung, sonst `og:image`), nur öffentliche https-Ziele, höchstens 8 MB, verkleinert auf 1200 px.

### Gegensprechen (Durchsage)

Vollbild in Orange (`ui/intercom/IntercomScreen.kt`):

- Oben die Pille „Schritt 1 von 2“, darunter groß das Ziel „An alle ⌄“. Antippen öffnet die Auswahl: an alle, Räume mit Lautsprechern, einzelne Lautsprecher und andere HeimDash-Tablets.
- Die Aufnahme startet sofort. Mittig eine große weiße Wellenform mit dem Live-Pegel (neueste Balken rechts), darunter die Dauer. Höchstens 30 Sekunden.
- Unten links ein gelber Rückgängig-Knopf (neu aufnehmen), unten rechts ein roter Senden-Knopf. Oben links Schließen.
- Nach „Senden“: „Schritt 2 von 2“, „Wird gesendet …“, dann ein Haken mit „Gesendet“; die Ansicht schließt von selbst.

**Einstieg für andere Teile der App:** `de.heimdash.intercom.Intercom.open()` öffnet das Gegensprechen, optional mit Vorwahl: `Intercom.open(Intercom.Preset.Room("kitchen"))` oder `Intercom.open(Intercom.Preset.Speaker("media_player.kueche"))`. Mehr braucht ein Knopf im Kontrollzentrum oder bei den Kameras nicht; `HeimDashApp` hängt `IntercomOverlay` einmal über allem ein. Per Sprache: „Durchsage“, „Mach eine Durchsage in der Küche“, „Gegensprechen“ (`IntercomCommand`, lokal, ohne KI).

Technik:
- Aufgenommen wird über den einen Wakeword-Recorder (`WakeWordEngine.capture`); liefert er nicht, öffnet die Aufnahme nach 1,5 s selbst ein Mikrofon.
- Ziele sind die `media_player` aus Home Assistant ohne Fernseher, YouTube-Music-Steuerung und Alexa. Andere Tablets erscheinen über den HeimDash Tablet Player; das eigene Tablet erkennt HeimDash am Attribut `tablet_id`.
- Versand (`IntercomSender`): WAV unter „Meine Medien“ in HA hochladen (braucht Admin-Rechte), signierte Adresse über `media_source/resolve_media` holen und per `media_player.play_media` abspielen, mit `announce` bei Lautsprechern, die das können. Ohne Admin-Rechte liefert das Tablet die Datei selbst im Heimnetz aus (Port 6056, zufälliges Kürzel, 10 Minuten gültig). Hochgeladene Dateien löscht HeimDash nach 10 Minuten wieder.

## Zielgeräte

Kaufentscheidung offen. Alle infrage kommenden Honor-Tablets laufen mit **Android** (Honors Oberfläche heißt Magic UI bzw. MagicOS) und Google-Diensten – nicht zu verwechseln mit Huawei, dessen Tablets HarmonyOS ohne Google nutzen.

| Modell | Display | Chip | System | Einschätzung |
| --- | --- | --- | --- | --- |
| Pad 8 (2022) | 12″, 2000 × 1200 | Snapdragon 680 | Android 12 | schwächster Chip, ältestes System |
| Pad X8a (2024) | 11″, 1920 × 1200, 90 Hz | Snapdragon 680 | Android 14 | günstig, aber langsam |
| Pad X9 | 11,5″, 2000 × 1200, 120 Hz | Snapdragon 685 | Android 13 | ok, 4 GB RAM knapp |
| Pad X9a | 11,5″ | – | Android 15, 8 GB RAM | solide Mitte |
| **Pad 10 (2025)** | 12,1″ | **Snapdragon 7 Gen 3** | – | deutlich mehr Leistung, beste Wahl für flüssige Animationen |

Mindestanforderung der App: Android 12 (für echten Blur). Empfohlen: 6 GB+ RAM und ein Snapdragon 7er.

MagicOS beendet Hintergrundprozesse aggressiv. Als Device Owner und Launcher ist die App davon weitgehend ausgenommen; der Wakeword-Dienst läuft zusätzlich als Foreground Service. Muss auf dem Gerät getestet werden.
