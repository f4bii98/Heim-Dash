# Fotos senden

Fotos vom Handy aufs Tablet schicken: für den **Sperrbildschirm** („Foto mit Uhr“, wenn jemand im Raum ist), das
**Foto-Face** und den **Hintergrund**. Mehrere Fotos werden jeweils zur Diashow.

## Warum kein echtes AirDrop

AirDrop läuft über AWDL, Apples eigenes WLAN-Protokoll. Ein iPhone findet Empfänger nur darüber. Android hat dafür keinen
Treiber. Auch [AirDrop-for-Everything](https://github.com/BenItBuhner/AirDrop-for-Everything) sagt selbst: Auf Android
können Apple-Geräte den Empfänger nicht finden. Es funktioniert dort nur mit anderen Geräten, auf denen dasselbe
Programm läuft. Deshalb geht HeimDash den Weg über das Heim-WLAN, und das klappt mit jedem Handy.

## Ablauf

1. Tablet: Einstellungen → **Fotos senden** → „Fotos empfangen“ einschalten.
2. Mit der Handykamera den QR-Code scannen. Die Upload-Seite des Tablets öffnet sich.
3. Ziel wählen, „Hinzufügen“ oder „Ersetzen“, Fotos auswählen. Sie erscheinen nach wenigen Sekunden.

Auf der Seite lassen sich Fotos auch ansehen und löschen. Tipp fürs iPhone: In Safari über Teilen → **Zum
Home-Bildschirm** speichern.

### Aus dem Teilen-Menü (iOS-Kurzbefehl)

Neuer Kurzbefehl, „Im Share-Sheet anzeigen“ an, Eingabe Bilder:
*Wiederholen mit jedem Objekt* → *Bild konvertieren* (JPEG) → *Inhalte von URL abrufen*,
Methode POST, Hauptteil „Datei“, URL `http://<tablet>:8766/upload?k=<schlüssel>&t=raum`
(`t=face` oder `t=hintergrund` für die anderen Ziele). Die genaue Adresse steht auf der Upload-Seite.

## Technik

- `data/PhotoDrop.kt`: HTTP-Server auf Port **8766**, läuft nur, solange der Schalter an ist. Jede Anfrage braucht den
  Schlüssel `k` aus dem QR-Code. „Neuen Schlüssel erzeugen“ macht alte Links ungültig. Pro Foto höchstens 60 MB,
  pro Ziel höchstens 300 Fotos. Angenommen werden nur JPEG, PNG, WebP und HEIC (am Dateianfang geprüft).
- `data/PhotoDropHttp.kt`: Kopf und Körper lesen (Content-Length oder chunked), ohne Android, getestet in
  `PhotoDropHttpTest`.
- `assets/photodrop.html`: die Upload-Seite im Glas-Look von HeimDash. Als Hintergrund dient das neueste eigene
  Hintergrundbild des Tablets (`/wallpaper`), sonst das eingebaute. Die Schrift ist Inter aus der App (`/inter.ttf`).
  Fotos werden vor dem Senden auf höchstens 2880 px verkleinert.
- Ordner unter `Android/data/de.heimdash/files/`: `ambient/` (Sperrbildschirm), `photoface/`, `wallpaper/`.
  Per adb hineingelegte Fotos gehen weiterhin.
- `PhotoAlbum` (in `data/AmbientPhotos.kt`) bereitet Fotos erst bei Bedarf auf und hält nur drei im Speicher.
  Lange Diashows brauchen deshalb nicht mehr Speicher.
- Wie lange ein Foto stehen bleibt, stellt man je Ziel unter Fotos senden → Diashow ein.

Die Verbindung im WLAN ist unverschlüsseltes HTTP. Das reicht fürs Heimnetz, aber im Gäste-WLAN sollte der Empfang aus sein.
