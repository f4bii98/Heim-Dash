# Musik

Home-Dash spielt selbst keine Musik. Das übernehmen die Musik-Apps auf dem Tablet (YouTube Music, Spotify, Apple Music). Das Musik-Widget im App-Raster zeigt, was gerade läuft, und steuert es: Abspielen/Pause, Weiter, Zurück. Dafür liest es die MediaSession der jeweiligen App ([Playback.kt](../app/src/main/java/de/homedash/data/Playback.kt)).

## Einrichtung

1. Die Musik-App auf dem Tablet installieren und sich anmelden.
2. Auf das Musik-Widget tippen und in den Einstellungen den Zugriff für Home-Dash erlauben. Android nennt das „Zugriff auf Benachrichtigungen“, die App liest aber nur die laufende Wiedergabe.
3. Danach öffnet ein Tippen auf das Widget die Musik-App, die zuletzt gespielt hat.

Rechts oben im Widget steht, wo der Ton herauskommt: „Tablet“, der Name des Bluetooth-Lautsprechers oder „Streaming“ (Cast bzw. Spotify Connect). Ein Tippen darauf öffnet die Bluetooth-Einstellungen.

Im Kiosk-Modus (Lock Task) müssen die Musik-Apps zusätzlich freigegeben werden, sonst lassen sie sich nicht öffnen.

## Ausgabe auf Alexa / Echo

| Weg | YouTube Music | Spotify | Apple Music | Echo-Gruppe | Aufwand |
| --- | --- | --- | --- | --- | --- |
| **Bluetooth**: Tablet mit einem Echo koppeln („Alexa, koppeln“) | ja | ja | ja | nein, nur ein Echo | keiner, funktioniert jetzt |
| **Spotify Connect**: in Spotify den Echo oder die Alexa-Gruppe als Gerät wählen | – | ja | – | ja | keiner |
| **Alexa per Sprache** („Alexa, spiele … auf Erdgeschoss“) | nein, Alexa kann kein YouTube Music | ja | ja | ja | keiner, aber nicht über das Tablet steuerbar |
| **Music Assistant** in Home Assistant | ja | ja | ja | ausprobieren | hoch |

- **Bluetooth** ist der einfachste Weg für YouTube Music. Grenzen: immer nur ein Echo, und Alexa-Gruppen nehmen keinen Bluetooth-Ton an.
- **Eine ganze Echo-Gruppe** mit YouTube Music geht nur über einen Umweg: [Music Assistant](https://music-assistant.io) als Home-Assistant-Add-on. Es kann YouTube Music als Quelle nutzen und Echos als Lautsprecher ansprechen. Die Alexa-Anbindung ist noch jung; ob Gruppen zuverlässig laufen, muss man testen. Home-Dash würde dann die `media_player.*`-Entitäten aus Home Assistant steuern statt der App auf dem Tablet. Das ist dieselbe Schnittstelle, die für HomePods (über AirPlay) und Google-Lautsprecher (über Cast) gilt.
- **Mit Spotify** gibt es Echo-Gruppen ohne Zusatzaufwand: Gruppen aus der Alexa-App tauchen in Spotify als Gerät auf.
