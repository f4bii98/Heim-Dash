# Kiosk-Modus

HeimDash kann das Tablet ganz übernehmen: keine Statusleiste, keine Benachrichtigungen, keine App-Übersicht, kein Sperrbildschirm. HeimDash ist fest der Startbildschirm, auch nach einem Neustart. Apps aus dem App-Raster öffnen sich weiter, und „Zurück“ oder Home führt danach immer zu HeimDash. Der Ein/Aus-Dialog bleibt, damit man das Tablet neu starten kann.

Dafür muss HeimDash einmal per ADB als **Device Owner** eingetragen werden. Am Betriebssystem ändert sich nichts: kein Root, kein entsperrter Bootloader.

## Einrichten

Am einfachsten mit dem Skript: Tablet per USB verbinden (USB-Debugging an) und

```bash
scripts/kiosk-setup.sh
```

ausführen. Es zeigt, welche Konten und Benutzer noch im Weg sind, wartet, bis sie entfernt sind, installiert HeimDash bei Bedarf, trägt es ein und startet es.

Von Hand geht es so:

1. **Alle Konten vom Tablet entfernen** (Google, Honor ID, …) unter *Einstellungen → Benutzer und Konten*. Android lehnt den Device Owner sonst ab. Weitere Benutzer, Gastmodus und App-Twin/PrivateSpace müssen ebenfalls weg.
2. Entwickleroptionen und USB-Debugging einschalten und das Tablet per USB verbinden.
3. HeimDash installieren und als Device Owner eintragen:

```bash
adb shell dpm set-device-owner de.heimdash/.data.KioskAdmin
```

4. Die Konten wieder hinzufügen, z. B. Google für den Kalender.
5. HeimDash öffnen. Der Kiosk-Modus ist sofort aktiv.

Meldet `dpm` „already several accounts on the device“ oder „several users“, ist noch ein Konto oder ein Benutzer übrig (Schritt 1).

Danach lohnt es sich, die Hersteller-Apps abzuschalten, die an der Wand keiner braucht: [Ballast abschalten](DEBLOAT.md).

## Im Alltag

- *Einstellungen → System → Kiosk-Modus* schaltet die Sperre aus und wieder ein.
- *Zu Android wechseln* hebt die Sperre kurz auf. Sobald HeimDash wieder vorne ist, greift sie erneut.
- Neu installierte Apps sind beim nächsten Öffnen von HeimDash freigegeben.

## Rückgängig machen (z. B. vor dem Verkauf)

Entweder *Einstellungen → System → Kiosk-Rechte abgeben* oder einfach ein **Werksreset**. Danach ist das Tablet ein normales MagicOS-Gerät.

Per ADB (`dpm remove-active-admin`) lässt sich ein Device Owner nur entfernen, wenn die App als `testOnly` installiert wurde. Das passiert z. B. beim Start aus Android Studio. Für normal installierte Versionen bleiben die beiden Wege oben.
