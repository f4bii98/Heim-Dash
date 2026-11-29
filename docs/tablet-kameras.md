# Kameras des Tablets in Home Assistant

HeimDash gibt Front- und Rückkamera des Tablets als MJPEG-Kameras im Heimnetz frei
(`data/TabletCamera.kt`). Einstellungen → Home Assistant → „Kameras des Tablets“.

| Adresse | Inhalt |
|---|---|
| `http://<tablet>:8767/front.jpg?k=<schlüssel>` | Standbild Frontkamera |
| `http://<tablet>:8767/front.mjpg?k=<schlüssel>` | Stream Frontkamera (~8 Bilder/s, 1280×960) |
| `http://<tablet>:8767/back.jpg?k=<schlüssel>` / `back.mjpg` | dasselbe für die Rückkamera |

- **Nur bei Bedarf:** Die Kamera geht erst mit einer Anfrage an und etwa 5 s nach der letzten wieder aus.
  Standbilder bis 1,5 s alt kommen aus dem Speicher. Ein Standbild wartet höchstens 4 s, bis die Belichtung steht.
- **Eine Kamera gleichzeitig:** Wird die andere angefragt, schaltet sie um; offene Streams der vorigen enden.
- **Gesichtserkennung** pausiert, solange die Kamera für Home Assistant läuft, und läuft danach von selbst weiter.
  Haben Profilfoto oder Rezeptkamera die Kamera gerade, antwortet der Server mit 503.
- Der Punkt oben zeigt „Home Assistant: Frontkamera“, solange eine Kamera an ist.
- Ohne den Schlüssel `k` antwortet der Server mit 403. „Neuen Schlüssel erzeugen“ macht alte Adressen ungültig.
- Ist eine andere App im Vordergrund, kann Android den Kamerazugriff verweigern (dann 503).

## Home Assistant

Zwei Einträge der Integration **MJPEG IP Camera**: `camera.tablet_frontkamera` und `camera.tablet_ruckkamera`.
Das Dashboard holt nur Standbilder, solange es offen ist; der Live-Stream läuft nur beim Öffnen der Kamera.

Damit die Adresse stimmt, sollte das Tablet im Router eine feste IP haben (etwa per DHCP-Reservierung).

## HomeKit

Jede Kamera ist ein eigenes HomeKit-Zubehör der HomeKit-Bridge-Integration (wie die Tapo-Kameras):
„Tablet Frontkamera“ (Port 21071) und „Tablet Rückkamera“ (Port 21072). Video wird von MJPEG nach H.264
umgewandelt (nicht „kopieren“, das geht nur bei Kameras, die selbst H.264 liefern). Den Kopplungscode zeigt
Home Assistant in den Benachrichtigungen; in der Home-App über „Gerät hinzufügen“ → „Weitere Optionen“ koppeln.

HomeKit holt Standbilder nur bei geöffneter Home-App und startet den Stream erst beim Antippen.
