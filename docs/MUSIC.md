# Musik: YouTube Music und Spotify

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
- Die Android-PO-Token-Integration einschließlich lokalem JavaScript wurde aus Metrolist übernommen und angepasst; Herkunft und Änderungen stehen in `licenses/THIRD_PARTY_NOTICES.md`.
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
cd android && ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Die JVM-Tests prüfen echte Renderer-Strukturen als synthetische Fixtures: Titel, Album-/Playlistnavigation, Fortsetzungstokens, wiederholte Titel sowie fehlende Einträge. Weitere Tests prüfen die Origin-/Stream-URL-Grenzen und begrenztes Einlesen von Netzwerkantworten.

**Noch erforderlich:** reale Google-Anmeldung einschließlich möglicher Zwei-Faktor-Prüfung, Bibliothek mit dem eigenen Konto, Audioausgabe, Playlistfortsetzung und Gerätelebenszyklus auf dem Zieltablet. Die lokalen Prüfungen ersetzen diese Kontoprüfung nicht.

## Spotify

Spotify wird über die offizielle Web API angebunden. Bibliothek und Suche laufen nativ in HeimDash; den Ton spielt Spotify selbst per **Spotify Connect** ab – auf der Spotify-App des Tablets, einem Echo oder einem anderen Lautsprecher des Kontos.

### Einrichtung

1. Auf [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard) eine App anlegen und **Web API** auswählen.
2. Als Redirect URI `de.heimdash://spotify-callback` eintragen.
3. Unter **User Management** das eigene Spotify-Konto hinzufügen (Entwicklungsmodus: bis zu fünf Konten, der App-Besitzer braucht Premium).
4. In HeimDash unter **Einrichtung → Musik**, **Einstellungen → Musik** oder in der Musik-App **Spotify verbinden** wählen, die Client ID eintragen und auf Spotifys Seite anmelden. Alternativ `spotify.clientId=…` in `local.properties` setzen, dann entfällt die Eingabe.

### Technischer Aufbau

- Authorization Code mit PKCE: kein Client Secret auf dem Tablet. Die Anmeldung läuft in einer kurzlebigen WebView, die nur Spotifys Anmeldeseiten öffnet und die Weiterleitung mit dem Einmalcode abfängt. Die Anmeldung über Google funktioniert in der WebView nicht.
- Access- und Refresh-Token werden wie bei YouTube Music mit AES-GCM und einem Android-Keystore-Schlüssel verschlüsselt (`SecretStore`).
- Der Wiedergabestatus wird nur abgefragt, solange Musik-App, Kachel oder Face sichtbar sind (alle 4 s, kurz nach einem Befehl sofort); dazwischen läuft die Position lokal weiter.
- Ohne aktives Gerät startet die Wiedergabe bevorzugt auf dem Tablet. Taucht kein Gerät auf, kann man die Spotify-App aus HeimDash heraus starten, damit sie sich als Connect-Gerät meldet.

### Grenzen

- Wiedergabesteuerung erfordert Spotify Premium.
- Seit den API-Änderungen vom Februar 2026 liefern nur eigene oder gemeinsame Playlists ihre Titelliste; fremde Playlists lassen sich trotzdem als Ganzes abspielen. Die Suche liefert höchstens zehn Treffer pro Typ und Seite.
- Ist Spotify Premium, Client ID oder User-Management-Eintrag nicht vorhanden, meldet die App das als Fehler. Eine echte Kontoanmeldung und Connect-Wiedergabe wurden lokal nicht geprüft.

## Einrichtung und Einstellungen

Beide Dienste lassen sich im Einrichtungsassistenten (Schritt **Musik**) und unter **Einstellungen → Musik** verbinden, neu anmelden oder abmelden. Sind beide verbunden, wählt man dort den Standarddienst für Musik-App, Kachel und Face; in der Musik-App wechselt ein Umschalter oben zwischen ihnen.

## Lizenz und Herkunft

Die Android-App wird mit den GPLv3-Komponenten unter **GPL-3.0-only** ausgeliefert. Frühere Apache-2.0-Lizenzhinweise und MIT/OFL-/Apache-Hinweise anderer Komponenten bleiben erhalten. Siehe `LICENSE`, `licenses/Apache-2.0.txt` und `licenses/THIRD_PARTY_NOTICES.md`. Eine Open-Source-Lizenz ist keine Freigabe durch Google; HeimDash ist ein unabhängiger, inoffizieller Client.

Die ältere HA-basierte Musikimplementierung und der generische Tablet-Empfänger bleiben als Quellcode erhalten. Sie sind für die neue Musikansicht nicht erforderlich und werden nicht automatisch gestartet, sofern der alte Empfänger nicht zuvor ausdrücklich aktiviert wurde. Die frühere Dokumentation steht unter [MUSIC-HA.md](MUSIC-HA.md).
