# Drittanbieter-Hinweise

| Komponente | Verwendung | Lizenz | Quelle |
| --- | --- | --- | --- |
| Inter | Schrift (`app/src/main/res/font/inter.ttf`) | SIL Open Font License 1.1 – Text in [licenses/Inter-OFL.txt](licenses/Inter-OFL.txt) | https://github.com/rsms/inter |
| Material Symbols Rounded | Icons (`app/src/main/res/drawable/ic_*.xml`) | Apache License 2.0 | https://github.com/google/material-design-icons |
| AndroidX / Jetpack Compose | App-Framework | Apache License 2.0 | https://developer.android.com/jetpack/androidx |
| HouseView | Hintergrund-Geometrie und Farben (`ui/components/Backdrop.kt`), nach Kotlin portiert | MIT License, Copyright (c) 2026 dandoingdev – Text in [licenses/HouseView-MIT.txt](licenses/HouseView-MIT.txt) | https://github.com/dandoingdev/HouseView |

## Optionale externe Home-Assistant-Integration

[KoljaWindeler/ytube_music_player](https://github.com/KoljaWindeler/ytube_music_player) ist eine separat zu installierende Serverintegration. Ihr Code und ihre Abhängigkeiten werden hier nicht ausgeliefert oder unter die HeimDash-Lizenz gestellt. Im geprüften Snapshot `8aa412fb8b87552fdb594d9cd5db15f342c83a39` wurde keine Lizenzdatei gefunden. Details: [docs/MUSIC.md](docs/MUSIC.md). Der generische Home-Dash Tablet Player ist eigener Code.

Der lokale Testserver benötigt das separat installierte, nur für Tests verwendete Python-Paket [websockets](https://github.com/python-websockets/websockets) (BSD 3-Clause); es wird nicht in die App oder HA-Integration eingebunden.
