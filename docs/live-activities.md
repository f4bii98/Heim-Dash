# Live-Aktivitäten

HeimDash zeigt laufende Dinge aus Home Assistant wie Live-Aktivitäten unter iOS:

Alle Aktivitäten stehen an **einem Ort**: in einer **Lasche, die oben am Displayrand hängt**
(`ui/island/DynamicIsland.kt`, Form `LiveTabShape` in `ui/live/LiveTab.kt`). Unten hat sie Squircle-Ecken, oben gehen
ihre Seiten mit nach außen gewölbten (konkaven) Rundungen in den Displayrand über. Die Fläche ist immer deckend
schwarz. Zwischen Ruhe, kompakt und aufgeklappt bleibt die Lasche am selben Ort und ändert nur ihre Größe (eine
Feder für Breite und Höhe), der Inhalt blendet über. Laufende Timer teilen sich die Lasche mit den Aktivitäten.

- **Ruhezustand** (abgedunkelt oder jemand im Raum), wie auf dem Sperrbildschirm des iPhones: die Lasche ist groß und
  von weitem lesbar, über allen Faces und über der Foto-Uhr. Links eine große Symbolkachel wie ein App-Symbol (bei
  der Müllabfuhr gezeichnete Tonnen in ihren Farben, deren Deckel ab und zu aufklappt), daneben eine kleine farbige
  Zeile aus dem Titel („Morgen: Restmüll“ → „MORGEN“ / „Restmüll“) und der Titel in 60 sp. Bis zu zwei Aktivitäten
  stehen untereinander, durch eine Linie getrennt. Gegen Einbrennen driftet die Lasche langsam ein paar Punkte zur
  Seite. Antippen klappt die Aktivität auf.
- **Bedienung, kompakt**: eine schmalere Lasche (76 dp hoch): links Symbolkachel bzw. Timer-Zifferblatt, daneben der
  Name, rechts der wichtigste Wert (Restzeit, Ankunft, Fortschritt). Eine zweite Aktivität sitzt als runde Blase
  rechts daneben, ab drei mit „+n“; Antippen der Blase holt sie in die Lasche und klappt sie auf.
- **Aufgeklappt** (Antippen, in Ruhe wie beim Bedienen): 1000 dp breit mit Timeline; die `details` stehen klein und
  gedämpft in **einer Zeile** (mit „ · “ getrennt, eine Zeile mit „:“ am Ende leitet ein). Bei der Müllabfuhr darunter
  über die volle Breite der Schieberegler
  **„Zum Erledigen schieben“** (siehe unten). Bei Timern Pause, +1 Min, Stopp. Antippen des Inhalts oder 20 Sekunden
  ohne Berührung klappt zu; Schieben am Regler hält sie offen. Ein abgelaufener Timer klappt die Lasche von selbst
  zur Meldung auf.
- **In Apps** schwebt die Lasche rundum abgerundet unter der Kopfzeile, statt am Rand zu hängen; in der Timer-App und
  im Kochmodus bleibt sie weg.

### Erledigt

- **„Zum Erledigen schieben“** (nur Müllabfuhr): den runden Knopf nach rechts ziehen, ab 80 % rastet er ein. Das
  markiert den Abholtag als erledigt (`WasteReminders.done`, wie „Erledigt“ in der Müll-Erinnerung): Für diesen
  Abholtag kommt keine Erinnerung mit Tonne und Stimme mehr, und die Live-Aktivität verschwindet bis zur nächsten
  Abholung.

### Fehler beim Aufklappen (behoben)

Früher wurde die Insel beim Aufklappen erst schwarz und nach ein bis zwei Sekunden durchsichtig; Text und Tonne lagen
dann ohne Hintergrund über den Kacheln. Hintergrund und Zuschnitt saßen auf einem `AnimatedContent` mit
`SizeTransform`, dessen Zielzustand das ganze Datenobjekt (Modus samt Aktivität) war, mit `contentKey` als Schlüssel.
Das Bild passt zu einem Behälter, der plötzlich mit 0 × 0 gemessen wird: Der Hintergrund ist weg, und einen leeren
Zuschnitt ignoriert Android, sodass der Inhalt ungeschnitten weiter zu sehen ist. Der Zeitpunkt fiel mit dem Takt der
Aktivitäten (alle zwei Sekunden) zusammen. `SizeTransform` merkt sich die Größe je Zielzustand; ein neuer Zielzustand
unter demselben `contentKey` hat dort keinen Eintrag. Das ist die wahrscheinlichste Ursache. Jetzt sitzen Hintergrund und Zuschnitt auf einer eigenen Box mit `animateContentSize`, und die Überblendung
(`Crossfade`) hängt nur an einem festen Schlüssel als Text.

Ein- und ausschalten lässt sich das unter **Einstellungen → Bildschirm → Live-Aktivitäten**. Dort gibt es auch die
Müllabfuhr; die Vorschau ohne Home Assistant steht unter **Einstellungen → Entwickler**.

## Drei Wege

1. **`input_text.heimdash_live_<id>`** mit einem JSON-Objekt als Wert. **Empfohlen:** geht ohne Admin-Rechte und
   ohne YAML, das `input_text` lässt sich in der Oberfläche als Helfer anlegen.
2. **Entität** mit dem Attribut `heimdash_live: true`, z. B. ein Template-Sensor in YAML.
3. **Event** `heimdash_live_activity` aus einer Automation. Geht mit einem Administrator als Tablet-Benutzer oder,
   ohne Adminrechte, über die Integration `heimdash_player` ab Version 0.3.0 (siehe Weg 3).

Alle drei laufen in derselben Liste zusammen und nutzen dieselben Felder. Die ersten beiden kommen über das normale
Zustands-Abo, das jeder Benutzer hat, und überstehen Verbindungsabbrüche. Weil die Entitäten ausdrücklich für
HeimDash angelegt sind, gilt die Geräte-Freigabe für sie nicht.

## Weg 1: `input_text.heimdash_live_<id>` (empfohlen)

Jede Entität `input_text.heimdash_live_<id>` ist eine Live-Aktivität, `<id>` ist der Rest der Entity-ID (z. B.
`input_text.heimdash_live_heimweg` → `heimweg`). Ihr **Wert ist ein JSON-Objekt** mit den Feldern aus dem Vertrag
unten.

- Leer, `off`, `unknown`, `unavailable` oder kein gültiges JSON-Objekt heißt: keine Aktivität.
- Ein Feld `state` im JSON mit `off`, `idle` oder `inactive` blendet ebenfalls aus. `expires` gilt wie gehabt.
- **Höchstens 255 Zeichen.** Das ist die Grenze von `input_text`. Beim Anlegen des Helfers die maximale Länge auf
  255 stellen. `steps`, `accent`, `priority` und `details` sind optional und können wegfallen. Statt einer Liste darf
  `steps` eine Zahl sein (`"steps": 5`): dann gibt es fünf Punkte ohne Beschriftung, am Anfang ein Arbeits- und am
  Ende ein Haus-Symbol.

### Beispiel: Automation für den Heimweg mit `input_text.set_value`

Vorher in Home Assistant unter Einstellungen → Geräte & Dienste → Helfer einen Text-Helfer
`heimdash_live_heimweg` mit maximaler Länge 255 anlegen.

```yaml
alias: HeimDash Heimweg
mode: restart
triggers:
  - trigger: zone
    entity_id: person.anna
    zone: zone.arbeit
    event: leave
actions:
  - repeat:
      while:
        - condition: not
          conditions:
            - condition: state
              entity_id: person.anna
              state: home
      sequence:
        - variables:
            start_km: "{{ states('input_number.pendeln_start_km') | float(1) }}"
            km: "{{ states('sensor.anna_entfernung_zuhause') | float(0) }}"
            minutes: "{{ states('sensor.fahrzeit_nach_hause') | int(0) }}"
            progress: "{{ [[(start_km - km) / start_km, 0] | max, 1] | min | round(2) }}"
        - action: input_text.set_value
          target:
            entity_id: input_text.heimdash_live_heimweg
          data:
            value: >
              {{ {
                "title": "Auf dem Heimweg",
                "subtitle": "Noch " ~ (km | round(1)) ~ " km",
                "icon": "mdi:car",
                "steps": 5,
                "progress": progress,
                "eta": (now() + timedelta(minutes=minutes)).strftime('%Y-%m-%dT%H:%M%z'),
                "expires": (now() + timedelta(minutes=5)).strftime('%Y-%m-%dT%H:%M%z')
              } | to_json }}
        - delay: "00:01:00"
  # Zuhause angekommen: Aktivität beenden.
  - action: input_text.set_value
    target:
      entity_id: input_text.heimdash_live_heimweg
    data:
      value: "off"
```

Das ergibt etwa 190 Zeichen. `expires` sorgt dafür, dass nichts stehen bleibt, falls die Automation abbricht.

## Vertrag (Felder) und Weg 2: Attribut `heimdash_live`

Jede Entität mit dem Attribut `heimdash_live: true` ist eine Live-Aktivität. Es braucht keine Konfiguration in
HeimDash. Gelesen wird über das normale Zustands-Abo, daher übersteht alles Verbindungsabbrüche. Weil die Entität
ausdrücklich für HeimDash markiert ist, gilt die Geräte-Freigabe dafür nicht.

Die Aktivität ist sichtbar, solange ihr **State** nicht `off`, `idle`, `inactive`, `unknown` oder `unavailable` ist
und `expires` nicht überschritten ist.

Alle Attribute sind optional:

| Attribut   | Typ                  | Bedeutung |
|------------|----------------------|-----------|
| `title`    | Text                 | Überschrift. Fehlt sie, gilt `friendly_name`. |
| `subtitle` | Text                 | Zweite Zeile. |
| `icon`     | `mdi:…`              | Symbol, z. B. `mdi:car`, `mdi:trash-can`, `mdi:train`, `mdi:truck`. Unbekannte Symbole bekommen eine Glocke. |
| `accent`   | Hex oder Name        | `#30D158`, `#f90`, `orange`, `blue`, `gelb` … (iOS-Systemfarben). Standard ist Grün. |
| `progress` | Zahl 0..1            | Fortschritt. Werte über 1 bis 100 gelten als Prozent. |
| `steps`    | Liste oder Zahl      | Beschriftungen der Timeline, z. B. `["Arbeit","¼","½","¾","Zuhause"]`, oder nur die Anzahl der Punkte (`5`, mit Arbeits- und Haus-Symbol). |
| `step_icons` | Liste              | Symbol je Schritt (`mdi:…` oder kurzer Name), gleich lang wie `steps`. Kürzer: Einträge in `steps` als `symbol:Name`, z. B. `"roundabout:Kreisel"`. |
| `step`     | Zahl                 | Index des erreichten Schritts. Ohne `progress` ergibt er den Fortschritt. Ohne `step` folgt er aus `progress`. |
| `eta`      | ISO-Zeitpunkt        | Zeigt „Ankunft 17:24“ und einen Countdown („in 14 Min“). |
| `priority` | Zahl                 | Höher kommt zuerst. Bei Gleichstand gewinnt die zuletzt geänderte. |
| `details`  | Liste von Texten     | Zeilen für die aufgeklappte Ansicht. |
| `expires`  | ISO-Zeitpunkt        | Danach ausgeblendet, auch wenn der State noch aktiv ist. |

Zeitpunkte dürfen eine Zeitzone haben (`2026-11-06T17:24:00+01:00`) oder keine, dann gilt die Zeitzone des
Tablets. Auch die Form mit Leerzeichen, die `now()` als Text liefert, wird verstanden.

Zahlen (`progress`, `step`, `priority`) dürfen auch als Text kommen, wie Templates sie oft liefern. Listen
(`steps`, `details`) dürfen ein JSON-Array oder ein Text wie `["Arbeit","Zuhause"]` sein.

### Stationen mit Symbolen: `input_text.heimdash_route_<id>`

Ein `input_text` fasst nur 255 Zeichen; benannte Stationen mit Symbolen passen dann nicht mehr neben Titel, Ankunft
und Ablauf. Deshalb darf die Route in einem eigenen Text-Helfer `input_text.heimdash_route_<id>` stehen, als JSON-Array
wie `steps` (oder Objekt mit `steps`). Hat die Aktivität `heimdash_live_<id>` selbst keine Liste (oder nur `steps: 5`),
nimmt HeimDash die Route. `step` zählt dann in der Route.

Unter jedem Punkt der Timeline stehen Symbol und Name: erreichte Stationen in der Akzentfarbe, kommende grau.
Bekannte kurze Namen: `work`, `home`, `town`/`city`, `road`, `roundabout`, `forest`, `cart`/`shop`, `hamburger`,
`dumbbell`/`fitness`, `car`, `train` und die übrigen `mdi:`-Namen aus der Tabelle oben.

```json
["work:Arbeit","town:Altstadt","road:B10","cart:Supermarkt","roundabout:Kreisel","road:Ringstraße","roundabout:2. Kreisel","home:Zuhause"]
```

**Beispiel Heimweg:** Ein Skript (etwa `script.heimdash_heimweg_senden`) legt jede Standortmeldung des Handys
(meist alle paar Minuten) auf eine feste Route Arbeit → Altstadt → B10 → Kreisel → Ringstraße → 2. Kreisel → Zuhause
und merkt sich die weiteste Stelle (`input_number.heimdash_heimweg_strecke`), sodass Stationen zwischen zwei Meldungen
trotzdem als passiert gelten. Liegt eine Meldung nah an einem bekannten Halt (Supermarkt, Tankstelle, Fitnessstudio),
wird der Halt an seiner Stelle in die Route eingefügt (`input_text.heimdash_heimweg_halte`) und der Titel heißt etwa
„Anna ist beim Supermarkt“. Die Koordinaten der Stationen stehen nur im Skript in Home Assistant, nicht im Tablet.

## Weg 3: Event `heimdash_live_activity`

HeimDash abonniert das Event `heimdash_live_activity` über die WebSocket-API. `event.data` hat dieselben Felder wie
die Attribute oben, dazu:

| Feld    | Pflicht | Bedeutung |
|---------|---------|-----------|
| `id`    | ja      | Kennung der Aktivität. Ein Event mit gleicher `id` ersetzt die vorige. |
| `state` | nein    | `off`, `idle`, `inactive` oder `ended` entfernt die Aktivität. Sonst bleibt sie sichtbar. |

- Läuft `expires` ab, verschwindet die Aktivität. **Ohne `expires` gilt eine Standard-TTL von 15 Minuten** ab
  Empfang. Eine Automation sendet während einer aktiven Fahrt deshalb jede Minute neu.
- Die Aktivitäten werden auf dem Tablet gespeichert und überstehen einen App-Neustart innerhalb ihrer Gültigkeit.
- **Ohne Adminrechte über die Integration:** Eigene Events darf über `subscribe_events` nur ein **Administrator**
  abonnieren. Lehnt Home Assistant das Abo ab, fragt HeimDash stattdessen den WebSocket-Befehl
  `heimdash_player/subscribe_live` der Integration `heimdash_player` (Ordner `custom_components/heimdash_player/`, ab
  Version **0.3.0**). Sie leitet nur das Event `heimdash_live_activity` weiter, im selben Format wie
  `subscribe_events`. Abonnieren darf jeder Benutzer, der mindestens ein eingerichtetes HeimDash-Tablet
  (`media_player` der Integration) steuern darf. Nach dem Update der Integration **Home Assistant neu starten**,
  sonst ist der Befehl noch nicht registriert.
- Fehlt auch die Integration, steht das unter Einstellungen → Bildschirm → Live-Aktivitäten. Die Wege 1 und 2
  funktionieren immer, auch ohne Administratorrechte und ohne Integration.

### Beispiel: Automation für den Heimweg

```yaml
alias: HeimDash Heimweg
mode: restart
triggers:
  - trigger: zone
    entity_id: person.anna
    zone: zone.arbeit
    event: leave
actions:
  - repeat:
      while:
        - condition: not
          conditions:
            - condition: state
              entity_id: person.anna
              state: home
      sequence:
        - variables:
            start_km: "{{ states('input_number.pendeln_start_km') | float(1) }}"
            km: "{{ states('sensor.anna_entfernung_zuhause') | float(0) }}"
            minutes: "{{ states('sensor.fahrzeit_nach_hause') | int(0) }}"
            progress: "{{ [[(start_km - km) / start_km, 0] | max, 1] | min | round(3) }}"
        - event: heimdash_live_activity
          event_data:
            id: heimweg
            state: driving
            title: Auf dem Heimweg
            subtitle: "Noch {{ km | round(1) }} km"
            icon: mdi:car
            accent: green
            priority: 10
            steps: ["Arbeit", "¼", "½", "¾", "Zuhause"]
            progress: "{{ progress }}"
            step: "{{ (progress * 4) | round(0, 'floor') | int }}"
            eta: "{{ (now() + timedelta(minutes=minutes)).isoformat() }}"
            details:
              - "Fahrzeit laut Verkehr: {{ minutes }} Min"
            expires: "{{ (now() + timedelta(minutes=5)).isoformat() }}"
        - delay: "00:01:00"
  # Zuhause angekommen: Aktivität beenden.
  - event: heimdash_live_activity
    event_data:
      id: heimweg
      state: ended
```

## Beispiel: Pendel-Tracker als Template-Sensor

Ein Template-Sensor in `configuration.yaml` (oder als Paket). Er nimmt an, dass es eine Zone `zone.arbeit`, eine
Entfernung nach Hause in `sensor.anna_entfernung_zuhause` (km) und eine Fahrzeit in `sensor.fahrzeit_nach_hause`
(Minuten, z. B. aus Waze Travel Time) gibt. Die Namen sind Beispiele.

```yaml
template:
  - sensor:
      - name: "Pendeln nach Hause"
        unique_id: heimdash_pendeln
        icon: mdi:car
        # Aktiv, solange man unterwegs ist; sonst "off" und damit ausgeblendet.
        state: >
          {% set km = states('sensor.anna_entfernung_zuhause') | float(0) %}
          {{ 'driving' if is_state('input_boolean.pendeln_aktiv', 'on') and km > 0.3 else 'off' }}
        attributes:
          heimdash_live: true
          title: "Auf dem Heimweg"
          subtitle: >
            Noch {{ states('sensor.anna_entfernung_zuhause') | float(0) | round(1) }} km
          icon: mdi:car
          accent: green
          priority: 10
          # Startentfernung merkt sich ein input_number beim Verlassen der Arbeit.
          progress: >
            {% set start = states('input_number.pendeln_start_km') | float(0) %}
            {% set km = states('sensor.anna_entfernung_zuhause') | float(0) %}
            {{ ((start - km) / start) | round(3) if start > 0 else 0 }}
          steps: ["Arbeit", "¼", "½", "¾", "Zuhause"]
          eta: >
            {{ (now() + timedelta(minutes=states('sensor.fahrzeit_nach_hause') | int(0))).isoformat() }}
          details: >
            {{ [
              'Losgefahren um ' ~ as_timestamp(states.input_boolean.pendeln_aktiv.last_changed) | timestamp_custom('%H:%M'),
              'Fahrzeit laut Verkehr: ' ~ states('sensor.fahrzeit_nach_hause') ~ ' Min'
            ] }}
          expires: >
            {{ (now() + timedelta(hours=2)).isoformat() }}
```

`input_boolean.pendeln_aktiv` und `input_number.pendeln_start_km` setzt eine Automation, wenn man `zone.arbeit`
verlässt, und setzt sie zurück, wenn man zuhause ankommt.

## Eingebaut: Müllabfuhr

HeimDash liest dafür einen Kalender aus Home Assistant, standardmäßig `calendar.mull` (in den Einstellungen
wählbar). Jeder Termin ist eine Abholung, sein Titel die Tonne. Die Aktivität „Morgen: Gelber Sack und Papier“ ist
von **16:00 am Vortag bis 10:00 am Abholtag** zu sehen. Mehrere Abholungen am selben Tag werden zusammengefasst.
Aufgeklappt zeigt sie die nächsten Termine. Der Kalender wird alle 30 Minuten und nach jedem Neuverbinden geladen.

## Eingebaut: Saugroboter

Solange ein freigegebener Saugroboter (`vacuum.*`) reinigt, pausiert oder zur Station fährt, erscheint ohne
Konfiguration eine Aktivität (`data/VacuumLive.kt`, ID `heimdash.vacuum.<entity_id>`): Titel „Robertus saugt“ bzw.
„… wischt“, darunter der Raum („Flur · 2 von 3“). Bei mehreren Räumen im Auftrag (Dreame: `active_segments`) zeigt die
Timeline die Räume mit dem aktuellen als erreichtem Schritt. Rechts in der kompakten Lasche steht der echte Fortschritt,
falls der Sauger ihn meldet (`cleaning_progress`), sonst die Dauer. Details: Dauer, Fläche, Akku. Aufgeklappt gibt es
**Pause** bzw. **Fortsetzen** und **Zur Station**.

## Eingebaut: Waschmaschine

Ohne Konfiguration (`data/WasherLive.kt`, ID `heimdash.washer`), gelesen aus den Entitäten `sensor.waschmaschine_*`
(Maschinenstatus, Programm, Restzeit, Gesamtdauer, Türstatus). Solange sie läuft: „Waschmaschine läuft“ mit Programm,
Fortschritt, Restzeit und „Fertig gegen HH:mm“; pausiert: „pausiert“; bei Fehler rot. Geht der Lauf zu Ende, steht
**„Wäsche fertig · Bitte ausräumen“** in Grün, bis die Tür aufgeht oder man sie aufgeklappt mit „Zum Erledigen schieben“ wegwischt. Das Ende merkt sich
HeimDash nur im Speicher; nach einem App-Neustart zwischen Ende und Ausräumen fehlt die Meldung.

## Code

- `android/app/src/main/java/de/heimdash/data/LiveActivity.kt`: Modell, Parser des Vertrags und Zeitfenster der Müllabfuhr
- `android/app/src/main/java/de/heimdash/data/LiveActivities.kt`: Quellen, Speicher der Events, Einstellungen, Vorschau
- `android/app/src/main/java/de/heimdash/ui/live/LiveActivityViews.kt`: Karten, Ecke, Symbole, Timeline
- Eingehängt in `ui/HeimDashApp.kt` über `LiveActivityLayer`, direkt über dem Timer-Overlay
