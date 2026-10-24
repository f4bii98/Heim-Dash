<div align="center">

# HeimDash

### Dein Zuhause. Ein Blick. Ein Tablet.

Ein natives Smart-Home-Dashboard für Android — mit Home Assistant, anpassbaren Startansichten, Musik, Kalender und deinen Lieblings-Apps.

**Android 12+ · Kotlin & Jetpack Compose · Apache 2.0 · In Entwicklung**

[Die Idee](#die-idee) · [Funktionsumfang](#funktionsumfang) · [Erste Schritte](#erste-schritte) · [Entwicklung](#entwicklung) · [Roadmap](#roadmap)

</div>

---

## Die Idee

Ein Tablet an der Wand oder auf dem Sideboard kann mehr sein als ein Bildschirm mit einer geöffneten Webseite. **HeimDash soll daraus einen Home-Hub machen, der sich selbstverständlich in den Alltag einfügt:** Im Vorbeigehen die Uhrzeit und nächste Termine sehen, mit einem Tippen das Licht schalten, beim Kochen die Musik steuern und bei Bedarf eine Android-App öffnen.

Inspiriert vom Home-Hub-Bedienkonzept, das diesem Projekt unter dem Namen „Apple HomeView“ als Referenz dient, verfolgt HeimDash eine eigene Umsetzung für normale Android-Tablets: mit einer eigenen Oberfläche, frei wählbaren Apps und Home Assistant als Verbindung zum Zuhause.

Das Projekt ist eine native Android-App mit Jetpack Compose. Die Oberfläche wird direkt auf dem Tablet gezeichnet; ein Browser oder eine WebView ist dafür nicht erforderlich.

> **Projektstatus:** HeimDash befindet sich in früher, aktiver Entwicklung. Die Verbindung zu Home Assistant und mehrere Alltagsfunktionen sind implementiert. Andere Ansichten zeigen noch Beispieldaten oder demonstrieren geplante Funktionen. Die Übersicht unten beschreibt diesen Unterschied ausdrücklich.
>
> **Zum Namen:** Das Projekt heißt jetzt **HeimDash**. Das Repository, die Android-App-Bezeichnung und technische Kennungen verwenden derzeit teilweise noch **Home-Dash** beziehungsweise `de.homedash`.

## Was HeimDash ausmacht

- **Ein Startbildschirm fürs Zuhause.** Große Bedienelemente, Räume und Szenen statt einer Desktop-Oberfläche auf einem kleinen Touchscreen.
- **Faces für den schnellen Blick.** Wählbare Startansichten mit Uhren, Kalender, Musik, Widgets und weiteren Informationen.
- **Home Assistant als Basis.** Geräte und Automationen bleiben in deiner vorhandenen Installation; HeimDash ergänzt die Bedienoberfläche.
- **Android bleibt nutzbar.** Installierte Apps lassen sich anheften, Widgets anderer Apps einbinden und der normale Android-Startbildschirm bleibt erreichbar.
- **Ein zusammenhängendes Design.** Transparente Flächen, weiche Übergänge und Gesten verbinden Startansichten, App-Raster und Detailansichten.
- **Ohne Zuhause ausprobieren.** Ohne Home-Assistant-Anmeldung startet die Oberfläche mit einem interaktiven Demo-Zuhause.

## Funktionsumfang

„Implementiert“ beschreibt den aktuellen Codeumfang. Es bedeutet keine bestätigte Kompatibilität mit jedem Tablet oder jeder Home-Assistant-Integration.

| Bereich | Aktueller Stand |
| --- | --- |
| **Oberfläche und Navigation** | Native Oberfläche im Querformat, App-Raster, Wischgesten, animierte Übergänge und Kontrollzentrum. |
| **Faces** | Auswahl und Anpassung verschiedener Startansichten, unter anderem Uhren, Weltuhr, Kalender, Musik und Widgets. Die Auswahl wird lokal gespeichert. |
| **Home Assistant** | Serversuche im lokalen Netzwerk, Anmeldung mit Benutzername und Passwort einschließlich Authenticator-Code oder alternativ mit langlebigem Token. Live-Zustände über WebSocket und automatische Wiederverbindung. |
| **Geräte und Szenen** | Räume, Szenen und Kacheln für unterstützte Entitäten. Ein-/Ausschalten sowie passende Detailfunktionen, etwa Lichthelligkeit, Rollladenposition und Heizungs-Solltemperatur. |
| **Musik** | Eigene YouTube-Music-Bibliothek und Suche über eine separat einzurichtende Home-Assistant-Integration; generischer Tablet-Audioempfänger enthalten. Daneben Steuerung aktiver Android-Mediensitzungen, etwa Spotify. Einrichtung und Live-Kontotest erforderlich, siehe [Musik](docs/MUSIC.md). |
| **Kalender** | Lesender Zugriff auf die von Android synchronisierten Kalender. Ohne Freigabe oder eingerichtete Kalender werden Beispieltermine angezeigt. |
| **Android-Apps und Widgets** | Installierte Apps im Raster anheften und Android-Widgets einbinden. Geteilter Bildschirm und Fenstermodus hängen vom Tablet ab. |
| **Timer und Display** | Timer-Oberfläche, Rückkehr zu den Faces bei Inaktivität sowie Abdunklung und leichter Bildversatz im Ruhezustand. Das Display bleibt bei geöffneter App eingeschaltet. |
| **Wetter** | Gestaltete Wetteransichten mit generierten Beispieldaten; noch keine echte Wetterquelle angebunden. |
| **Kameras und Türklingel** | Demo-Oberflächen und gezeichnete Kamerabilder; noch keine echten Kamerastreams oder Gegensprechfunktion. |
| **Sprachassistent und KI** | Visuelles Sprach-Overlay vorhanden. Wakeword, Spracherkennung, KI-Anbindung und Sprachausgabe sind geplant. |
| **Abgesicherter Kiosk** | Als Android-Startbildschirm nutzbar. Device Owner, Lock Task, PIN-Schutz und ein eigener Boot-Autostart sind noch nicht implementiert. |

Einige Einträge im App-Raster sind Vorschauen oder Platzhalter für spätere Funktionen.

### Unterstützte Home-Assistant-Entitäten

Die aktuelle Geräteabbildung berücksichtigt `light`, `switch`, `input_boolean`, `climate`, `cover`, `lock`, `fan` und `media_player`. Szenen werden aus Home Assistant übernommen. Welche Aktionen verfügbar sind, hängt vom Entitätstyp und den Funktionen der jeweiligen Integration ab; nicht jede domänenspezifische Funktion ist bereits abgebildet.

**Achtung bei echten Geräten:** Befehle werden an Home Assistant weitergegeben. Die geplanten zusätzlichen Bestätigungsdialoge und PIN-Sperren sind noch nicht vorhanden — das betrifft auch eingebundene Schlösser.

## Erste Schritte

### Voraussetzungen

- Ein **Android-Tablet mit Android 12 oder neuer** (API 31+). Die App ist aktuell auf Querformat ausgelegt.
- Für echte Smart-Home-Geräte: eine laufende **Home-Assistant-Installation**, die vom Tablet aus erreichbar ist, und ein passender Benutzerzugang.
- Für YouTube Music im Dashboard: die separat konfigurierte yTube-Music-Integration auf Home Assistant, für Ausgabe auf dem Tablet zusätzlich die hier enthaltene Home-Dash Tablet Player-Integration. Für den Android-App-Modus: eine separat installierte Musik-App.
- Für eigene Termine: ein auf Android eingerichtetes Kalenderkonto mit synchronisierten Kalendern.

Home Assistant, Musik und Kalender sind für das Ausprobieren der Demo nicht erforderlich. Ein KI-API-Schlüssel wird aktuell nicht benötigt.

### 1. App bauen und installieren

Der nachvollziehbare Einstieg ist derzeit der Build aus dem Quellcode. Die Einrichtung der Entwicklungsumgebung steht unter [Entwicklung](#entwicklung).

Mit angeschlossenem Tablet oder laufendem Android-Emulator:

```bash
./gradlew :app:installDebug
```

Alternativ nur eine Debug-APK erzeugen:

```bash
./gradlew :app:assembleDebug
```

Die APK liegt anschließend unter:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Das ist ein Entwicklungsbuild. Ein signierter Release-Build benötigt eine eigene Signierung; ein Release-Schlüssel ist nicht im Repository enthalten.

### 2. Einrichtung durchlaufen

Der Einrichtungsassistent führt durch Startbildschirm, Musik, Kalender, Widgets und Home Assistant. Schritte lassen sich überspringen und später unter **Einstellungen → Freigaben** erneut aufrufen.

Die App erscheint in Android derzeit noch als **Home-Dash**. Du kannst sie als Standard-Startbildschirm auswählen, damit die Home-Taste beziehungsweise Home-Geste dorthin zurückführt. Über **Einstellungen → Zu Android wechseln** erreichst du wieder den normalen Android-Startbildschirm; die Standard-App lässt sich in den Android-Einstellungen ändern.

### 3. Home Assistant verbinden

1. Im Assistenten **Home Assistant** öffnen oder später **Einstellungen → Home Assistant** wählen.
2. Einen automatisch gefundenen Server auswählen oder die Basisadresse eingeben, zum Beispiel `http://homeassistant.local:8123` oder `https://ha.example.com`.
3. Mit **Benutzer & Passwort** anmelden und gegebenenfalls den Code aus der Authenticator-App eingeben. Alternativ unter **Mit Token** ein langlebiges Zugriffstoken aus deinem Home-Assistant-Profil verwenden.
4. Nach erfolgreicher Verbindung werden Räume, unterstützte Geräte und Szenen geladen.

Falls Android nach Zugriff auf das lokale Netzwerk fragt, muss dieser für die Serversuche und Verbindung im Heimnetz erlaubt werden. Wenn die automatische Suche keinen Server findet, kann die Adresse trotzdem manuell eingegeben werden.

Die App speichert Zugriffstokens verschlüsselt mit einem Schlüssel aus dem Android Keystore. Die Adresse wird lokal gespeichert. Über **Trennen** wird der gespeicherte Zugang entfernt und das Demo-Zuhause wieder angezeigt.

### 4. Musik und Kalender einrichten

**YouTube Music im Dashboard:** Die eigene Bibliothek, Suche, Musikauswahl und Wiedergabesteuerung nutzen eine separat konfigurierte Home-Assistant-Integration. Die native YouTube-Music-App wird dabei nicht geöffnet. Der mitgelieferte **Home-Dash Tablet Player** macht das Tablet zum Audioausgabegerät; vorhandene unterstützte Lautsprecher sind ebenfalls möglich. Kontoanmeldung und Ersteinrichtung erfolgen einmalig auf dem Server. Details: [Musik einrichten](docs/MUSIC.md).

**Spotify / Tablet-Apps:** Der separate Android-App-Modus steuert laufende Mediensitzungen. Titel, Cover, Fortschritt und Warteschlange hängen von der Musik-App ab. Suche und Playlist-Auswahl bleiben in diesem Modus in der Original-App; eine Spotify-SDK- oder Web-API-Anbindung ist nicht enthalten.

**Rechtliches:** Die externe YouTube-Integration verwendet inoffizielle Schnittstellen und wird nicht mit HeimDash ausgeliefert. Im geprüften Upstream wurde keine Lizenzdatei gefunden. Öffentliche Verfügbarkeit und Premium-Abo sind keine pauschale Freigabe für diese Zugriffsmethode. Siehe die [begrenzte Rechtsprüfung](docs/MUSIC.md#legal-review--2026-10-24).

**Kalender:** Das Kalenderkonto zuerst auf Android einrichten und synchronisieren lassen, dann den Kalenderzugriff im Assistenten freigeben. HeimDash liest Termine für Kalenderansicht, Faces und Widgets; es erstellt oder verändert keine Termine.

## Bedienung

| Geste oder Aktion | Ergebnis |
| --- | --- |
| Auf den Faces nach links oder rechts wischen | Zwischen Startansichten wechseln. |
| Nach oben oder über das letzte Face hinaus wischen | App-Raster öffnen. |
| Ein Face lange drücken | Face-Auswahl und Anpassung öffnen. |
| Eine Gerätekachel antippen | Die zugehörige Geräteaktion auslösen. |
| Eine Gerätekachel lange drücken | Detailansicht für den jeweiligen Gerätetyp öffnen. |
| In einer integrierten App vom unteren Rand nach oben wischen | Zurück zum App-Raster. |
| Vom oberen Rand herunterziehen | Das bisher rein visuelle Sprach-Overlay öffnen. |
| Aus der rechten oberen Ecke herunterziehen | Kontrollzentrum öffnen. |

Externe Android-Apps verwenden ihre eigene Navigation. Wurde HeimDash als Standard-Startbildschirm gewählt, führt die Android-Home-Geste wieder dorthin.

## Architektur

```text
Android-Tablet · HeimDash
│
├── Jetpack Compose: Faces, App-Raster, Räume und Detailansichten
├── Android: Startbildschirm, App-Widgets, Kalender und MediaSessions
└── Home-Assistant-Client: Anmeldung, WebSocket und Gerätebefehle
    │
    └── Home Assistant auf einem separaten Server
        ├── Geräte und Integrationen
        ├── Räume und Szenen
        └── Automationen
```

**Home Assistant bleibt die Zentrale.** HeimDash zeigt Zustände an und sendet Bedienbefehle. Die Geräteanbindung und Automationen laufen auf dem Home-Assistant-Server weiter, auch wenn das Tablet ausgeschaltet ist. Matter-, Thread-, Zigbee- und andere Geräte werden über die dort eingerichteten Integrationen eingebunden; HeimDash implementiert keinen eigenen Funk- oder Matter-Controller.

| Baustein | Umsetzung |
| --- | --- |
| App und Oberfläche | Kotlin, Jetpack Compose, Material 3 und eigene UI-Komponenten |
| Netzwerk | OkHttp, Home-Assistant-WebSocket-API und HTTP-Authentifizierung |
| Zugangsdaten | AES-GCM-Verschlüsselung mit einem Schlüssel aus dem Android Keystore |
| Musik | Home-Assistant-Medienbibliothek, authentifizierter Tablet-Audioempfänger; alternativ Android MediaSessions |
| Kalender | Android Calendar Provider, nur lesend |
| Widgets | Android AppWidgetHost |
| Typografie und Symbole | Inter und Material Symbols Rounded |

## Entwicklung

### Projekt öffnen

Das Repository klonen und in Android Studio öffnen:

```bash
git clone https://github.com/f4bii98/Home-Dash.git
cd Home-Dash
```

Der Repository-Name ist noch `Home-Dash`; er unterscheidet sich vom neuen Projektnamen **HeimDash**.

Für den aktuellen Build werden **Android SDK Platform 37** und eine zur verwendeten Android-Gradle-Plugin-Version passende JDK-/Gradle-JVM benötigt. Am einfachsten lässt sich die Umgebung über Android Studio einrichten. Den SDK-Pfad bei Bedarf lokal in `local.properties` setzen; diese Datei wird nicht eingecheckt.

Die im Repository festgelegten Versionen stehen in [gradle/libs.versions.toml](gradle/libs.versions.toml), die Android-Konfiguration in [app/build.gradle.kts](app/build.gradle.kts). Für Kommandozeilen-Builds den mitgelieferten Gradle Wrapper verwenden.

### Build und statische Prüfung

```bash
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```

Unter Windows entsprechend `gradlew.bat` verwenden. Für Installation und Ausführung ein Tablet mit aktiviertem USB-/WLAN-Debugging verbinden oder einen eigenen Tablet-Emulator anlegen. Ein bestimmtes lokal benanntes Emulatorprofil wird nicht vorausgesetzt.

### Projektstruktur

```text
app/src/main/
├── java/de/homedash/
│   ├── MainActivity.kt       # Android-Einstiegspunkt
│   ├── data/                 # Home Assistant, Musik, Kalender und lokale Daten
│   └── ui/                   # Faces, Launcher, Smart Home und weitere Ansichten
├── res/                      # Schriften, Icons und weitere Ressourcen
└── AndroidManifest.xml       # Berechtigungen und Android-Komponenten

docs/                         # Konzept- und Entwicklungsdokumentation
licenses/                     # Lizenztexte eingebundener Ressourcen
```

## Roadmap

Die nächsten Ausbauschritte sollen aus der bestehenden Oberfläche einen verlässlichen Home-Hub für den Alltag machen. Die Reihenfolge ist eine Orientierung, keine Release-Zusage.

- [ ] **Alltagsbetrieb festigen:** Gerätekompatibilität, Verbindungsabbrüche, Fehleranzeigen und die Unterscheidung zwischen Demo- und Live-Daten verbessern.
- [ ] **Echte Informationsquellen anbinden:** Wetter, Kamerastreams und Türklingel-Ereignisse integrieren.
- [ ] **Kiosk-Betrieb ergänzen:** Device Owner, Lock Task, kontrollierten Ausstieg und Display-Zeitpläne umsetzen.
- [ ] **Sprachsteuerung aufbauen:** Wakeword, Spracherkennung, Gesprächsmodus und Sprachausgabe verbinden.
- [ ] **KI-Aktionen absichern:** Einen begrenzten Tool-Layer mit festen Risikostufen, Bestätigungen, PIN-Schutz und Aktionsprotokoll implementieren.
- [ ] **KI-Ansichten ergänzen:** Rezepte, Pläne, Checklisten und weitere Inhalte in festen nativen Vorlagen darstellen.

Die in den Konzeptdokumenten beschriebenen KI-Schutzmechanismen sind Zielarchitektur und noch keine Sicherheitsgarantie des aktuellen Builds.

## Weitere Dokumentation

Die README beschreibt den aktuellen Einstieg und Funktionsstand. Die vertiefenden Dokumente enthalten auch Entwürfe, Zukunftspläne und teilweise noch den bisherigen Namen Home-Dash.

| Dokument | Inhalt |
| --- | --- |
| [Design](docs/DESIGN.md) | Bedienkonzept, Layouts, Animationen und Zielgeräte |
| [Entwicklung auf dem Mac](docs/DEVELOPMENT.md) | Android Studio, Vorschau, Emulator und echtes Tablet; lokale Profilnamen sind Beispiele |
| [Musik](docs/MUSIC.md) | YouTube-Music-Bibliothek, Tablet-Audioempfänger, Einrichtung, Tests und Rechtsprüfung |
| [Sprache](docs/VOICE.md) | Konzept für Wakeword, Gesprächsmodus und Sprachanbieter |
| [KI-Ansichten](docs/AI-VIEWS.md) | Konzept für strukturierte Inhalte in nativen Vorlagen |
| [Repository-Regeln](docs/LEGAL.md) | Projektinterne Vorgaben zu Ressourcen, Lizenzen und Veröffentlichung |

## Mitwirken

Fehlerberichte, Ideen und Beiträge sind willkommen. Beschreibe bei Fehlern bitte das Tablet-Modell, die Android-Version, den verwendeten Projektstand und die Schritte zum Nachstellen. Bei Home-Assistant-Problemen helfen zusätzlich die Serverversion und der betroffene Entitätstyp.

Verwende für Screenshots möglichst die Demo. Entferne Tokens, Passwörter, persönliche Termine und andere private Informationen aus Logs und Fehlerberichten. Neue Ressourcen und Abhängigkeiten brauchen eine nachvollziehbare Lizenz und einen Eintrag in den [Drittanbieter-Hinweisen](THIRD_PARTY_NOTICES.md).

## Lizenz und Quellen

HeimDash steht unter der [Apache License 2.0](LICENSE). Für eingebundene Schriften, Grafiken und Bibliotheken gelten zusätzlich die jeweiligen Lizenzbedingungen; siehe [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) und [licenses/](licenses/).

Danke an **HouseView** von dandoingdev: Die Hintergrund-Geometrie und Farben wurden unter dessen MIT-Lizenz nach Kotlin portiert. Der Lizenztext ist unter [licenses/HouseView-MIT.txt](licenses/HouseView-MIT.txt) enthalten.

HeimDash ist ein unabhängiges Community-Projekt. Es ist kein Produkt von Apple, Home Assistant, Google oder Spotify und wird von diesen nicht unterstützt. Genannte Produkt- und Markennamen dienen der Beschreibung von Inspiration und Integrationen.
