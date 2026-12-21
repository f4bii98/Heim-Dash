<div align="center">

<img src="docs/media/face-home-framed.png" alt="HeimDash on a tablet: thermostat, clock, weather, camera and device tiles in a glass look" width="880">

# HeimDash

**A native Android dashboard that turns a tablet into your smart-home control center.**

Lights, heating, cameras, music, calendar and a voice assistant that listens.<br>
Built for [Home Assistant](https://www.home-assistant.io/).

<a href="https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk"><img src="https://img.shields.io/badge/Download%20APK-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Download APK"></a>

![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Home Assistant](https://img.shields.io/badge/Home%20Assistant-compatible-18BCF2?logo=homeassistant&logoColor=white)
![License](https://img.shields.io/badge/License-GPLv3-blue)
![Status](https://img.shields.io/badge/Status-Alpha-orange)

[Install](#install) · [Features](#features) · [Gestures](#gestures) · [Docs](#documentation)

</div>

<br>

## Why HeimDash

- **Native, not a web page.** Jetpack Compose, glass-style UI, smooth on a wall-mounted tablet.
- **Home Assistant stays the brain.** Your devices and automations live in HA; HeimDash is the front end. If the tablet goes off, your home keeps running.
- **Voice built in.** Wakeword on the device, answers from Claude, OpenAI or Ollama.
- **English and German.** The whole app, including voice control, speaks both. It follows the system language or can be switched in the settings.
- **No Home Assistant yet?** HeimDash starts with a demo home so you can try everything.

<br>

## Features

<table>
  <tr>
    <td width="33%"><img src="docs/media/face-today.png" alt="Face with date, clock and weather"></td>
    <td width="33%"><img src="docs/media/home-app.png" alt="Rooms and devices"></td>
    <td width="33%"><img src="docs/media/app-grid.png" alt="App grid with widgets"></td>
  </tr>
  <tr>
    <td align="center"><b>Faces</b><br><sub>Clock, date and weather at a glance</sub></td>
    <td align="center"><b>Home</b><br><sub>Rooms, devices, scenes</sub></td>
    <td align="center"><b>Apps &amp; widgets</b><br><sub>Customizable grid</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/app-cameras.png" alt="Cameras"></td>
    <td><img src="docs/media/app-music.png" alt="Music"></td>
    <td><img src="docs/media/app-calendar.png" alt="Calendar"></td>
  </tr>
  <tr>
    <td align="center"><b>Cameras &amp; doorbell</b><br><sub>Live tiles and fullscreen</sub></td>
    <td align="center"><b>Music</b><br><sub>Spotify, Music Assistant (Apple Music, Tidal and more)</sub></td>
    <td align="center"><b>Calendar</b><br><sub>Google, Android, shared Apple calendars</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/app-weather.png" alt="Weather"></td>
    <td><img src="docs/media/app-car.png" alt="Car"></td>
    <td><img src="docs/media/app-parcels.png" alt="Parcels"></td>
  </tr>
  <tr>
    <td align="center"><b>Weather</b><br><sub>Hourly, 10 days, sun and UV</sub></td>
    <td align="center"><b>Car</b><br><sub>Fuel, battery, range, fuel prices</sub></td>
    <td align="center"><b>Parcels</b><br><sub>What arrives today, with time window</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/face-clock.png" alt="Big clock face"></td>
    <td><img src="docs/media/face-edit.png" alt="Edit mode with removable tiles"></td>
    <td><img src="docs/media/profiles.png" alt="Profile switcher with six people"></td>
  </tr>
  <tr>
    <td align="center"><b>Big clock</b><br><sub>Readable from across the room</sub></td>
    <td align="center"><b>Edit mode</b><br><sub>Rearrange and remove tiles, jiggle-style</sub></td>
    <td align="center"><b>Profiles</b><br><sub>Per-person apps, music and calendars</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/app-worldclock.png" alt="World clock"></td>
    <td><img src="docs/media/face-home.png" alt="Home face with thermostat, camera and device tiles"></td>
    <td><img src="docs/media/christmas.png" alt="Christmas look with snow on the tiles"></td>
  </tr>
  <tr>
    <td align="center"><b>World clock</b><br><sub>Time zones of family and friends</sub></td>
    <td align="center"><b>Home face</b><br><sub>Thermostat, camera and tiles on one page</sub></td>
    <td align="center"><b>Seasonal looks</b><br><sub>Snow, lights and a visit from Santa</sub></td>
  </tr>
</table>

### Live activities

Commute home, trash pickup, washing machine: what's happening right now sits as a tab at the top edge. Big when idle, slim while you use the tablet, tap to expand. All it takes is a Home Assistant event.

<table>
  <tr>
    <td width="50%"><img src="docs/media/live-tab-expanded.png" alt="Expanded tab: on the way home with timeline and arrival time"></td>
    <td width="50%"><img src="docs/media/live-tab-waste.png" alt="Expanded tab: trash pickup with two bins"></td>
  </tr>
</table>

→ [Set up live activities](docs/live-activities.md)

### Voice assistant

- **Say the wakeword** ("Hey Jarvis, set the heating to 22"). Detection runs on the tablet, no cloud.
- **Replies are spoken while they're still being written.**
- Control the home, set timers, add calendar events, search the web, manage the shopping list, cook with recipes and a cooking mode.
- **Recognizes who's talking** by face and voice, all local.
- **Speaks English and German.** Speech recognition, spoken replies, commands and the AI assistant follow the app language.
- Works offline (Kroko speech recognition, Piper voice) or as a Home Assistant satellite.

→ [Voice control](docs/ASSISTANT-CONTROLS.md) · [Voice modes](docs/VOICE-MODES.md) · [Satellite](docs/SATELLITE.md) · [Face identity](docs/FACE-IDENTITY.md) · [Recipes](docs/RECIPES.md)

### Seasonal touches

<p align="center">
  <img src="docs/media/christmas.gif" alt="Animation: Santa's sleigh flies over the snowy home screen" width="720">
</p>

Plus a photo clock that fades out as you approach, and a kiosk mode where the tablet belongs entirely to HeimDash.

<br>

## Gestures

<table>
  <tr>
    <td width="50%"><img src="docs/media/gesture-faces.gif" alt="Swipe between faces"></td>
    <td width="50%"><img src="docs/media/gesture-grid.gif" alt="Swipe up to open the app grid"></td>
  </tr>
  <tr>
    <td align="center"><sub>← → Swipe between faces</sub></td>
    <td align="center"><sub>↑ Open the app grid</sub></td>
  </tr>
</table>

<details>
<summary><b>All gestures</b></summary>

| Gesture | Action |
| --- | --- |
| Swipe left / right | Switch faces |
| Swipe up | Open app grid |
| Long-press face | Choose and customize faces |
| Tap tile | Toggle device |
| Long-press tile | Details (brightness, temperature, position …) |
| Drag from top right | Control center |
| Swipe up from bottom edge | Back to app grid |
| "Hey Jarvis" | Voice assistant |

After a while without touch, HeimDash returns to the faces and dims the display.

</details>

<br>

## Install

**Requires:** an Android tablet running Android 12 or newer.

1. **Download the APK** by opening [this link](https://github.com/f4bii98/Heim-Dash/releases/latest/download/HeimDash.apk) on the tablet and tapping the file. Android will ask once to allow installs from your browser.
2. **Run the setup.** It walks you through language (English or German), Home Assistant, room and permissions. Everything can be skipped and done later.
3. **Connect Home Assistant.** The server is found automatically on your network. Sign in, pick devices, done.

HeimDash finds updates itself; your settings are kept.

> Tip: set HeimDash as the default home app so the Home button always brings you back.

Going further: [Kiosk mode](docs/KIOSK.md) · [Remove vendor bloatware](docs/DEBLOAT.md)

<br>

## How it fits together

```text
   ┌──────────────────────┐          ┌──────────────────────────┐
   │   Tablet · HeimDash  │  ◀────▶  │      Home Assistant      │
   │   Display & control  │   Wi-Fi  │  Devices & automations   │
   └──────────────────────┘          └──────────────────────────┘
```

If Home Assistant is unreachable, HeimDash shows the last known state with a timestamp.

<details>
<summary><b>🔒 Privacy and security</b></summary>

<br>

- Fuel prices and history come from Tankerkönig sensors in Home Assistant. The Fuel app and the optional Home map load visible map tiles from [OpenStreetMap](https://www.openstreetmap.org/copyright). Tile requests reveal the viewed area and your IP address. Favorites stay on the tablet.
- Credentials and API keys stay on the tablet, encrypted with a key from the Android Keystore.
- Wakeword and face recognition run on-device. Face recognition is off until you enable it, stores no images (only encrypted features) and sends nothing away.
- Only what's needed for an answer goes to the AI. Personal calendars are only visible to their owner.
- Commands go straight to Home Assistant. Unlocking locks and opening gates asks for confirmation, optionally a PIN (*Settings → Security*, one-minute lockout after five wrong tries). Voice never opens either. The settings themselves are not protected.

</details>

<details>
<summary><b>⚡ Live activity via Home Assistant automation</b></summary>

<br>

Either give an entity the attribute `heimdash_live: true`, or fire the `heimdash_live_activity` event from an automation:

```yaml
actions:
  - event: heimdash_live_activity
    event_data:
      id: commute_anna
      title: Anna is on her way home
      subtitle: "{{ states('sensor.waze_commute') | int(0) }} minutes left"
      icon: mdi:car
      accent: blue
      steps: [Office, Highway, Town, Home]
```

All fields and more examples: [live activities](docs/live-activities.md).

</details>

<details>
<summary><b>🛠️ Build and contribute</b></summary>

<br>

A native Android app in **Kotlin** with **Jetpack Compose**, plus a small Home Assistant integration ([`custom_components/heimdash_player`](custom_components/heimdash_player)) that exposes the tablet as a speaker.

```bash
cd android && ./gradlew :app:installDebug
```

Release build with your own signature (no R8, much faster): `scripts/install-release.sh --fast`.
All README images are generated from the demo home: `scripts/readme-media.sh`.

HeimDash is in **alpha**; versions carry the `-alpha` suffix. New releases are cut by pushing a git tag (`v0.4.66`); a workflow builds and publishes the signed APK.

Ideas, bug reports and pull requests are welcome. For bugs, include tablet model, Android version and steps to reproduce. Please don't post passwords, tokens or private data in issues.

</details>

<br>

## Documentation

Most guides are currently written in German.

| | |
| --- | --- |
| **Using** | [Live activities](docs/live-activities.md) · [Music](docs/MUSIC.md) · [Recipes](docs/RECIPES.md) · [Photo drop](docs/PHOTO-DROP.md) · [Kiosk mode](docs/KIOSK.md) · [Debloat](docs/DEBLOAT.md) |
| **Voice & AI** | [Voice control](docs/ASSISTANT-CONTROLS.md) · [Voice modes](docs/VOICE-MODES.md) · [Satellite](docs/SATELLITE.md) · [Face identity](docs/FACE-IDENTITY.md) · [AI views](docs/AI-VIEWS.md) |
| **Developing** | [Dev setup](docs/DEVELOPMENT.md) · [Design](docs/DESIGN.md) · [UI building blocks](docs/UI-BAUSTEINE.md) · [Tablet cameras in HA](docs/tablet-kameras.md) |
| **Legal** | [Models and services](docs/LEGAL.md) · [Third-party licenses](licenses/THIRD_PARTY_NOTICES.md) |

<br>

## License and credits

Copyright © 2026 the HeimDash contributors. HeimDash is licensed under the [GPLv3](LICENSE). Bundled fonts, graphics, models and libraries have their own licenses, see [THIRD_PARTY_NOTICES.md](licenses/THIRD_PARTY_NOTICES.md).

Thanks to **HouseView** by dandoingdev, whose background design ([MIT](licenses/HouseView-MIT.txt)) was ported to Kotlin. Weather data by [Open-Meteo.com](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)).

<sub>HeimDash is an independent community project, not affiliated with Home Assistant, Google, Spotify, Apple, BMW, Anthropic or OpenAI. All images show the demo home.</sub>
