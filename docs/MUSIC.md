# YouTube Music direkt auf dem Tablet

Die Musikansicht verwendet einen lokalen YouTube-Music-Client. Home Assistant, ein eigener Server und die YouTube-Music-App sind dafür nicht erforderlich.

## Einrichtung

1. In HeimDash **Musik → YouTube Music verbinden** öffnen. Derselbe Einstieg steht im Einrichtungsassistenten zur Verfügung.
2. Auf Googles eingebetteter Anmeldeseite selbst anmelden und gegebenenfalls die Zwei-Faktor-Bestätigung durchführen. HeimDash liest keine Passwörter aus. Nach der Rückkehr zu `music.youtube.com` wird die Sitzung mit einer Kontoverifikationsanfrage geprüft; alternativ **Konto übernehmen** antippen.
3. In der nativen Ansicht suchen oder **Bibliothek**, **Playlists**, **Lieblingstitel** beziehungsweise **Alben** öffnen.
4. Einen Titel oder **Abspielen** wählen. Die Warteschlange lässt sich in HeimDash anzeigen und steuern. Weitere Playlistseiten werden beim Erreichen des Warteschlangenendes nachgeladen.

Die Anmeldung ist ein inoffizieller Integrationsweg. Google kann eingebettete Anmeldungen ablehnen oder zusätzliche Prüfungen verlangen. Es gibt keinen automatischen Wechsel in eine externe App, keine Browser-UA-Tarnung, keinen Passwort-Import und keine Umgehung von Anmeldesperren. Ein erfolgreicher Build beweist keine erfolgreiche Anmeldung mit einem echten Konto.

## Bedienung

- Titelsuche und Album-/Playlistnavigation sind nativ in Compose implementiert.
- Play/Pause, vorheriger/nächster Titel, Positionsregler, Warteschlange, Zufall und Wiederholung stehen in der App bereit.
- Die Musik-Kachel und das Musik-Face steuern denselben lokalen Player ohne Benachrichtigungslesezugriff.
- Der Media3-Wiedergabedienst bleibt beim Navigieren innerhalb der App bestehen. Android-Medienbenachrichtigung, Audiofokus und Pausieren beim Trennen eines Kopfhörers werden unterstützt.
- Ton kommt vom Tablet und folgt dessen Android-Audioausgabe, beispielsweise einem bereits verbundenen Bluetooth-Lautsprecher.
- **Abmelden** stoppt die Wiedergabe und löscht Sitzung, Warteschlange sowie Anmeldedaten der eingebetteten Webansicht auf diesem Tablet.

## Technischer Aufbau

`Compose → YouTubeMusicClient → InnerTubeX → YouTube`

`InnerTubeX → temporäre Streamadresse → Media3 ExoPlayer / MediaSessionService → Tablet-Audio`

- InnerTubeX ist auf `v0.11.0` festgelegt; Bezug ausschließlich über die eingeschränkten JitPack-Gruppen. Ktor/OkHttp transportieren die API-Anfragen.
- Die Android-PO-Token-Integration einschließlich lokalem JavaScript wurde aus Metrolist übernommen und angepasst; Herkunft und Änderungen stehen in `THIRD_PARTY_NOTICES.md`.
- Die Anmeldung verwendet eine kurzlebige WebView nur für Google-/YouTube-Anmeldeseiten. Kein JavaScript-Interface ist auf diesen Seiten verfügbar. Konfigurationswerte werden nur auf dem exakten HTTPS-Musik-Origin gelesen.
- Sitzungs-Cookies, Kontoname und Sitzungsmetadaten werden zusammen mit AES-GCM und einem Android-Keystore-Schlüssel verschlüsselt. Android-Backups sind für die App deaktiviert. Konto-, Cookie- und Streamwerte werden nicht protokolliert.
- Die separate Token-WebView führt nur das mitgelieferte lokale Dokument aus; Netzwerk-, Datei- und Content-Zugriff sind gesperrt. Native Token-Anfragen gehen ohne Kontocookies an feste YouTube-Endpunkte und sind zeitlich sowie in ihrer Antwortgröße begrenzt.
- Der Player verarbeitet HTTPS-Streams des Googlevideo-CDN. Konto-Cookies und Authorization-Header werden nicht an den Audioplayer oder Coverabruf weitergegeben. Direct-Audio und HLS werden unterstützt; Video-Tracks sind deaktiviert. SABR, Downloads und Offline-Wiedergabe sind nicht implementiert.
- Bei einem abgelaufenen/abgewiesenen Stream wird die Adresse einmal neu aufgelöst. Weitere Fehler werden angezeigt; es gibt keine endlose Wiederholung.
- Playlists werden seitenweise geladen. Zufall mischt die bereits geladenen Titel und anschließend jede nachgeladene Seite; es ist keine globale Zufallsauswahl über noch unbekannte Titel.

## Grenzen und Verifikation

Die Implementierung benötigt Internet und einen aktuellen Android-System-WebView. YouTubes private Schnittstellen, Kontoprüfungen und Streamformate können sich ändern. Private Uploads, altersbeschränkte Inhalte und kontospezifische Sonderfunktionen sind nicht als unterstützt bestätigt. Playlistbearbeitung, Downloads und Chromecast-/Alexa-Gruppensteuerung gehören nicht zu dieser Umsetzung.

Lokale Prüfungen:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Die JVM-Tests prüfen echte Renderer-Strukturen als synthetische Fixtures: Titel, Album-/Playlistnavigation, Fortsetzungstokens, wiederholte Titel sowie fehlende Einträge. Weitere Tests prüfen die Origin-/Stream-URL-Grenzen und begrenztes Einlesen von Netzwerkantworten.

**Noch erforderlich:** reale Google-Anmeldung einschließlich möglicher Zwei-Faktor-Prüfung, Bibliothek mit dem eigenen Konto, Audioausgabe, Playlistfortsetzung und Gerätelebenszyklus auf dem Zieltablet. Die lokalen Prüfungen ersetzen diese Kontoprüfung nicht.

## Lizenz und Herkunft

Die Android-App wird mit den GPLv3-Komponenten unter **GPL-3.0-only** ausgeliefert. Frühere Apache-2.0-Lizenzhinweise und MIT/OFL-/Apache-Hinweise anderer Komponenten bleiben erhalten. Siehe `LICENSE`, `licenses/Apache-2.0.txt` und `THIRD_PARTY_NOTICES.md`. Eine Open-Source-Lizenz ist keine Freigabe durch Google; HeimDash ist ein unabhängiger, inoffizieller Client.

Die ältere HA-basierte Musikimplementierung und der generische Tablet-Empfänger bleiben als Quellcode erhalten. Sie sind für die neue Musikansicht nicht erforderlich und werden nicht automatisch gestartet, sofern der alte Empfänger nicht zuvor ausdrücklich aktiviert wurde. Die frühere Dokumentation steht unter [MUSIC-HA.md](MUSIC-HA.md).
