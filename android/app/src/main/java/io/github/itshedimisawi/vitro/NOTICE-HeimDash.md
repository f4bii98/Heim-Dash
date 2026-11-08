# Vitro in HeimDash

Quellcode von [Vitro](https://github.com/itshedimisawi/vitro), Commit `3384d0432dc2a7fe69804873f607af941c2d1088`,
Apache License 2.0 (siehe `LICENSE` in diesem Ordner). Copyright der ursprünglichen Dateien bei den Vitro-Autoren.

Geändert von HeimDash (2026-11-08):

- `internal/render/GlassShaders.kt`: Ecken als Superellipsen (Squircles, wie Apples `RoundedCornerStyle.continuous`)
  statt Kreisbögen, passend zu `de.heimdash.ui.components.SquircleShape`. Markiert mit „HeimDash:“.
- `GlassBackdrop.kt`, `internal/node/BackdropNode.kt`: `hiddenGlassBackdrop`, ein Backdrop, der nur für das Glas
  aufgenommen und nicht gezeichnet wird. So bekommt das Glas den vorab weichgezeichneten Hintergrund und muss nicht
  live weichzeichnen.
- `internal/node/GlassNode.kt`: Lage gegenüber dem Backdrop statt dem Bildschirm gemessen. Glas, das mit seinem
  Backdrop wandert (eine Seite beim Wischen), zeichnet dann nicht in jedem Frame neu.
- `internal/node/NodeUtils.kt`, `internal/render/GlassScene.kt`: Das Material wird nur neu aufgenommen, wenn sich
  etwas daran ändert. Sonst lief der Shader bei jeder Änderung des Inhalts (Sekundenzeiger) erneut.
- `internal/render/ShaderRenderer.kt`, `internal/render/GlassRenderer.kt`: Shader-Renderer werden nach dem Ablösen
  aufgehoben und wiederverwendet. Sonst kompilierte jedes neue Glas (der Startbildschirm entsteht bei jedem
  Hochziehen neu) seine Shader neu, was auf dem Tablet einen Frame von mehreren hundert Millisekunden kostete.

Sonst unverändert; Tests und Build-Dateien von Vitro sind nicht übernommen.
