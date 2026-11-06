# Live-Aktivitäten

HeimDash zeigt laufende Dinge aus Home Assistant wie Live-Aktivitäten unter iOS:

- **Ruhezustand** (abgedunkelt oder jemand im Raum): Karten im Stil des Sperrbildschirms unten in der Mitte, über
  allen Faces und über der Foto-Uhr. Sie driften langsam um ein paar Punkte, damit nichts einbrennt. Antippen zeigt
  die `details`.
- **Bedienung**: eine schwarze Pille oben in der Mitte, ähnlich der Dynamic Island. Sie zeigt die wichtigste Aktivität
  und einen Zähler (`+1`). Antippen oder Herunterwischen klappt sie zur großen Karte mit Timeline, Ankunft und
  `details` auf. Hochwischen oder Tippen daneben klappt sie wieder ein.

Ein- und ausschalten lässt sich das unter **Einstellungen → Anzeige → Live-Aktivitäten**. Dort gibt es auch die
Müllabfuhr und eine Vorschau ohne Home Assistant.

## Vertrag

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
| `steps`    | Liste                | Beschriftungen der Timeline, z. B. `["Arbeit","¼","½","¾","Zuhause"]`. |
| `step`     | Zahl                 | Index des erreichten Schritts. Ohne `progress` ergibt er den Fortschritt. Ohne `step` folgt er aus `progress`. |
| `eta`      | ISO-Zeitpunkt        | Zeigt „Ankunft 17:24“ und einen Countdown („in 14 Min“). |
| `priority` | Zahl                 | Höher kommt zuerst. Bei Gleichstand gewinnt die zuletzt geänderte. |
| `details`  | Liste von Texten     | Zeilen für die aufgeklappte Ansicht. |
| `expires`  | ISO-Zeitpunkt        | Danach ausgeblendet, auch wenn der State noch aktiv ist. |

Zeitpunkte dürfen eine Zeitzone haben (`2026-11-06T17:24:00+01:00`) oder keine, dann gilt die Zeitzone des
Tablets. Auch die Form mit Leerzeichen, die `now()` als Text liefert, wird verstanden.

## Beispiel: Pendel-Tracker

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

## Code

- `android/app/src/main/java/de/heimdash/data/LiveActivity.kt`: Modell, Parser des Vertrags und Zeitfenster der Müllabfuhr
- `android/app/src/main/java/de/heimdash/data/LiveActivities.kt`: Quellen, Einstellungen, Vorschau
- `android/app/src/main/java/de/heimdash/ui/live/LiveActivityViews.kt`: Karten, Pille, Timeline
- Eingehängt in `ui/HeimDashApp.kt` über `LiveActivityLayer`, direkt über dem Timer-Overlay
