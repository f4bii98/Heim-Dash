# UI-Bausteine

Gemeinsame Grundlage für alle Bereiche. Neue oder umgestellte Oberflächen nutzen diese Bausteine statt eigener Literale und Kopien. Stil siehe [DESIGN.md](DESIGN.md).

## Tokens (`ui/theme`)

- **Farben `HdColors`** (`Tokens.kt`): Systemfarben wie iOS dunkel: `SystemRed` (Fehler, Löschen), `SystemOrange` (Warnung), `SystemYellow`, `SystemGreen` (Erfolg, an), `SystemMint`, `SystemTeal`, `SystemCyan`, `SystemBlue` (Akzent, Bestätigen, blauer Haken), `SystemIndigo`, `SystemPurple`, `SystemPink`, `SystemGray`. Text: `TextPrimary`, `TextSecondary`, `TextTertiary` (Platzhalter). Flächen: `SurfaceRaised` (deckende Dialog-/Menüfläche), `SurfaceRaisedHigh` (Felder darauf), `Separator`. Gerätefarben (`Light`, `Climate` …) bleiben wie gehabt. Lokale Kopien wie `Color(0xFFFF453A)` durch diese ersetzen.
- **Schrift `HdType`** (`Type.kt`), alle in Inter, ohne Farbe:
  `LargeTitle` 30 fett · `Title` 26 fett · `Section` 22 halbfett · `Row` 18 mittel · `Body` 17 · `Button` 17 halbfett · `Hint` 15 (mit `HdColors.TextSecondary`) · `Mini` 13 mittel.
  Nutzung: `Text("…", style = HdType.Row)`; Abweichungen per `.copy(...)`. Riesige Zahlen (Uhr, Regler) bleiben eigene Größen.
- **Material-Farben**: `HeimDashTheme` setzt ein vollständiges dunkles Schema (primary = `SystemBlue`, Flächen = `SurfaceRaised`, error = `SystemRed`). Übrig gebliebene Material-Teile sind damit nicht mehr lila; trotzdem lieber die Glas-Bausteine unten nehmen.

## Bewegung (`ui/components/Motion.kt`)

- `HdMotion.Quick` = 160 ms (Druck, kleine Teile ein/aus), `HdMotion.Standard` = 220 ms (Inhaltswechsel, Dialoge, Farben), `HdMotion.Emphasized` = 400 ms (große Flächen, Vollbilder).
- Fertige Specs: `HdMotion.quick<T>()`, `standard<T>()`, `emphasized<T>()` (Tweens), `HdMotion.defaultSpring<T>()` und `DefaultSpring` (Float) für alles, was der Finger bewegt oder nachfedert.
- `LocalReducedMotion` beachten: dann nur blenden, keine Dauer-Animationen.

## Bausteine (`ui/components`)

| Baustein | Wann |
|---|---|
| `GlassCloseButton` | Schließen-X oben links in Apps (gab es schon) |
| `CircleIconButton(icon, label, onClick, …)` | Jeder runde Symbolknopf; `label` ist Pflicht (Screenreader), mindestens 48 dp |
| `GlassPill(label, onClick, …)` | Kapselknopf mit Text: ohne `fill` Glas (zweitrangig), mit `fill = HdColors.SystemBlue`/`SystemRed` Hauptaktion; ersetzt die vielen lokalen `Pill`/`PillButton` und `TextButton` |
| `GlassDialog(visible, title, onConfirm, onDismiss, …)` | Statt Material-`AlertDialog`; als letztes Kind in eine bildschirmfüllende Box legen. `destructive = true` für Löschen |
| `EmptyState(icon, title, hint?, actionLabel?, onAction?)` | Leere Listen, Ladefehler, „nicht eingerichtet“; mit `light = true` in hellen Apps |
| `userMessage(e, fallback)` | Jeder Fehlertext aus einer Exception; nie `e.message` anzeigen |
| `StatusPill(text, dotColor, pulsing)` / `OfflinePill()` | Kurzer Zustand mit Punkt; `OfflinePill` für „Home Assistant nicht erreichbar“ (Einbindung in die Shell steht noch aus) |
| `SegmentedControl` / `SlidingSegmented` (`Sliding.kt`) | Umschalter mit gleitendem Highlight |
| `AppScaffold`, `AppHeader`, `Modifier.softEdges` (`AppScaffold.kt`) | Grundgerüst einer App, weiche Scrollkanten |
| `Modifier.glass`, `Modifier.pressable`, `GlassButton` | Glasflächen und Drückgefühl für eigene Teile |

Fehler/Leer-Muster: `EmptyState(R.drawable.…, "Konnte nicht laden", hint = userMessage(e, "Bitte später erneut versuchen"), actionLabel = "Erneut laden", onAction = ::reload)`.
