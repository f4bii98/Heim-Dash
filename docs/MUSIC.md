# Musik: Spotify und Music Assistant

HeimDash bindet zwei Wege an: **Spotify** direkt über die offizielle Web API und **Music Assistant** über Home Assistant. Weitere Dienste, etwa YouTube Music, Apple Music oder Tidal, laufen über Music Assistant.

## Music Assistant (Home Assistant)

[Music Assistant](https://music-assistant.io/) ist ein eigenes Open-Source-Projekt und läuft als Server oder Add-on neben Home Assistant. HeimDash zeigt Bibliothek, Suche und Steuerung und spielt auf den Playern, die Music Assistant über Home Assistant bereitstellt. HeimDash selbst greift nicht auf die Dienste zu und enthält keinen Code dafür.

1. Music Assistant in Home Assistant installieren (Add-on oder Integration, siehe die Anleitung des Projekts).
2. In Music Assistant unter **Einstellungen → Anbieter** den gewünschten Dienst hinzufügen, zum Beispiel YouTube Music, Spotify, Apple Music oder Tidal. Die Anmeldung und die Zugangsdaten bleiben dort.
3. Die Player in Home Assistant für das Tablet freigeben, damit sie in HeimDash erscheinen.
4. In HeimDash unter **Einstellungen → Musik** Music Assistant verbinden und den Player wählen.

Hinweise:

- Welche Dienste möglich sind und unter welchen Bedingungen, bestimmt Music Assistant und der jeweilige Anbieter. Lies die Nutzungsbedingungen deines Dienstes und die Hinweise des Music-Assistant-Projekts. Einige Anbieter schränken Zugänge über nicht offizielle Clients ein.
- Für YouTube Music gilt das ausdrücklich: Es gibt dafür keine offizielle, freigegebene Schnittstelle. HeimDash liefert und empfiehlt keinen eigenen Zugang. Wer es über Music Assistant nutzt, tut das auf eigene Verantwortung.

## Spotify

Spotify wird über die offizielle Web API angebunden. Bibliothek und Suche laufen nativ in HeimDash; den Ton spielt Spotify selbst per **Spotify Connect** ab – auf der Spotify-App des Tablets, einem Echo oder einem anderen Lautsprecher des Kontos.

### Einrichtung

1. Auf [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard) eine App anlegen und **Web API** auswählen.
2. Als Redirect URI `de.heimdash://spotify-callback` eintragen.
3. Unter **User Management** das eigene Spotify-Konto hinzufügen (Entwicklungsmodus: bis zu fünf Konten, der App-Besitzer braucht Premium).
4. In HeimDash unter **Einrichtung → Musik**, **Einstellungen → Musik** oder in der Musik-App **Spotify verbinden** wählen, die Client ID eintragen und auf Spotifys Seite anmelden. Alternativ `spotify.clientId=…` in `local.properties` setzen, dann entfällt die Eingabe.

### Technischer Aufbau

- Authorization Code mit PKCE: kein Client Secret auf dem Tablet. Die Anmeldung läuft in einer kurzlebigen WebView, die nur Spotifys Anmeldeseiten öffnet und die Weiterleitung mit dem Einmalcode abfängt. Die Anmeldung über Google funktioniert in der WebView nicht.
- Access- und Refresh-Token werden mit AES-GCM und einem Android-Keystore-Schlüssel verschlüsselt (`SecretStore`).
- Der Wiedergabestatus wird nur abgefragt, solange Musik-App, Kachel oder Face sichtbar sind (alle 4 s, kurz nach einem Befehl sofort); dazwischen läuft die Position lokal weiter.
- Ohne aktives Gerät startet die Wiedergabe bevorzugt auf dem Tablet. Taucht kein Gerät auf, kann man die Spotify-App aus HeimDash heraus starten, damit sie sich als Connect-Gerät meldet.

### Grenzen

- Wiedergabesteuerung erfordert Spotify Premium.
- Seit den API-Änderungen vom Februar 2026 liefern nur eigene oder gemeinsame Playlists ihre Titelliste; fremde Playlists lassen sich trotzdem als Ganzes abspielen. Die Suche liefert höchstens zehn Treffer pro Typ und Seite.
- Ist Spotify Premium, Client ID oder User-Management-Eintrag nicht vorhanden, meldet die App das als Fehler. Eine echte Kontoanmeldung und Connect-Wiedergabe wurden lokal nicht geprüft.

## Einrichtung und Einstellungen

Beide Wege lassen sich im Einrichtungsassistenten (Schritt **Musik**) und unter **Einstellungen → Musik** verbinden, neu anmelden oder abmelden. Sind beide verbunden, wählt man dort den Standarddienst für Musik-App, Kachel und Face; in der Musik-App wechselt ein Umschalter oben zwischen ihnen.

## Lizenz und Herkunft

Die Android-App steht unter **GPL-3.0-only**. Siehe `LICENSE`, `licenses/Apache-2.0.txt` und `licenses/THIRD_PARTY_NOTICES.md`. Der generische Tablet-Empfänger (`TabletAudio`) bleibt als Quellcode erhalten; er ist für die Musikansicht nicht erforderlich und startet nicht automatisch, sofern er nicht zuvor ausdrücklich aktiviert wurde.
