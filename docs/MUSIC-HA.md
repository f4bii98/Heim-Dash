> Legacy server integration. The default music screen now uses the direct tablet client described in [MUSIC.md](MUSIC.md). This path is retained in source, but is not exposed by the default music navigation.

# YouTube Music in HeimDash

HeimDash provides its own library, search and playback controls. The native YouTube Music app is not opened by this mode.

## Architecture

```mermaid
flowchart LR
    Dashboard[HeimDash library and search] <-->|Authenticated HA WebSocket| HA[Home Assistant]
    HA <--> YTube[Separately installed yTube Music Player]
    YTube -->|Standard play_media action| Sink[HeimDash Tablet Player or existing speaker]
    Sink -->|Authenticated command subscription| Audio[Android foreground audio service]
    Audio -->|Position, state, completion| Sink
```

The Android app uses `media_player/browse_media`, `ytube_music_player.search` followed by a browse of the search results, and standard `media_player` actions. Provider discovery uses the entity registry's integration platform, not a hardcoded entity name. Selection is saved per installation. Search requests are serialized because the external provider stores its current search on the server.

The external provider handles the YouTube account and playlist. Our `heimdash_player` integration is a generic HTTP(S) audio sink. It forwards commands over the tablet's existing authenticated HA connection. Completion changes the sink to `idle`, which lets the external provider advance the playlist. It never saves stream URLs in entity state, and requires control permission for the paired player entity. A newer connection from the same authorized user replaces a stale tablet subscription (for example after a Wi-Fi drop). TTS and media-browser items (`media-source://`, relative `/api/...` paths) are resolved by HA into signed absolute URLs before they reach the tablet.

## One-time server setup

1. Install **HeimDash Tablet Player**: in HACS add this repository (`f4bii98/Heim-Dash`) as an integration, then download it. Alternatively copy only `custom_components/heimdash_player` into the HA configuration's `custom_components` directory. Restart Home Assistant after installation.
2. Open HeimDash → Music → Setup and copy the tablet ID. Add **HeimDash Tablet Player** under HA Settings → Devices & services and enter that ID. Each physical tablet/emulator has its own ID.
3. In HeimDash enable **Tablet playback**. The foreground audio service displays a notification; playback continues when navigating inside the dashboard. The notification can stop the receiver. If notification permission is denied, Android may show only its foreground-service task entry.
4. Separately install and configure [KoljaWindeler/ytube_music_player](https://github.com/KoljaWindeler/ytube_music_player) on your server. It is not bundled with HeimDash. Review the legal notes below before enabling it. Use its current account setup instructions; the repository's main README and browser-auth guide currently differ. Complete login yourself on the server; never paste session cookies into a GitHub issue or into this app.
5. Select the connected HeimDash tablet as an output in the provider's configuration. Existing supported speakers can also be used. The provider must be permitted to use the desired output; a new output may require its receiver list to be refreshed/reconfigured.
6. Connect HeimDash to the same HA server using the existing Home Assistant setup. Choose the discovered YouTube Music player if there is more than one. Library, search, source selection and playback then stay in HeimDash.

Pairing can be retried with **Check connection again** after setting up the server. To remove tablet playback, disable it in HeimDash and delete its HA config entry. Uninstalling the optional integration removes only that tablet player; other HA devices and automations are not changed by HeimDash.

## Behavior and limits

- The account and any Google session data belong to the separately operated server integration. HeimDash stores only its existing encrypted HA credentials and non-secret selection/pairing preferences.
- The tablet must be able to reach both Home Assistant and the stream URL selected by the server. HTTPS is recommended; self-signed TLS certificates are not bypassed.
- On a connection loss the receiver stops the current audio; it does not silently replay an expired URL. The app reconnects and the user can start the title again.
- The receiver is restored when the app is opened again after a process restart if it was previously enabled. It is not a boot-time kiosk implementation.
- The tablet sink plays one URL at a time. YouTube playlists and auto-advance belong to the external provider; it must receive the tablet's state feedback. Failure to load a stream reports `playback_error: true`.
- Spotify and other installed apps remain available in the separate **Spotify / tablet apps** mode through Android MediaSession. This is not Spotify App Remote or Spotify Web API library/search integration.
- Cover images are fetched without Google cookies. The HA bearer token is sent only to the configured HA origin. Images are bounded in size and downsampled.

## Legal review — 2026-10-24

This is a limited source/license and terms review, not legal clearance or legal advice.

### Source code

The inspected upstream snapshot was `8aa412fb8b87552fdb594d9cd5db15f342c83a39` (HACS advertised release `20260816.01`). Its tracked tree contains no LICENSE/COPYING/NOTICE file, and no license grant was found in its README. Public availability alone does not grant permission to incorporate and redistribute source. See [GitHub's licensing guidance](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository).

Consequently no upstream source, stream extractor, artwork, screenshots, cookies or binaries are included here. HeimDash's controller and generic tablet receiver are independently implemented under this repository's license. The external integration is optional and installed separately by its operator. This separation does not itself resolve that external project's licensing or usage rights.

### YouTube account, content and terms

The [German/EEA YouTube Terms](https://www.youtube.com/t/terms?hl=de&override_hl=1), section **Permissions and restrictions**, restrict automated access and content use outside authorized functions, subject to their stated permissions and applicable-law exceptions. The upstream provider uses unofficial client requests and extracts audio stream URLs. Its operation can therefore raise contractual and copyright questions. A Premium subscription is not, by itself, permission for every third-party access method.

No conclusion that this provider is compliant, or that public distribution/commercial deployment is cleared, is made here. Clarify rights with the provider/rights holders or obtain qualified advice before distributing a turnkey YouTube streaming product. HeimDash includes no paywall bypass, DRM circumvention, content downloading feature or bundled music; this does not guarantee the legality of the external provider.

## Validation

Checked on 2026-10-24: Android build and lint passed, all 14 protocol/bridge tests passed, and the emulator instrumentation completed the full local audio scenario successfully. The real server installation and Google account test remain pending.

- `python3 -m unittest discover -s tests -p 'test_*.py' -v`: protocol and WebSocket ownership/permission/cleanup tests using an HA API harness.
- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`: Android build and static checks.
- The Android instrumentation runner uses `tests/music_simulator.py`, a loopback-only HA-compatible fixture, and locally generated audio. It checks browsing, search, service failures, pairing, decoding, pause/resume, seeking, completion feedback, automatic next-track dispatch, volume and stop. It does not connect to Google.
- These checks do not prove the external provider's login or current YouTube streaming compatibility. Those need a configured account and a live test after server installation.

### Reproduce the emulator test

Create a temporary Python environment and install the test-only `websockets` package. Generate a short, self-owned MP3 with ffmpeg (about six seconds). Start:

```sh
python tests/music_simulator.py /absolute/path/test.mp3
adb reverse tcp:18765 tcp:18765
adb reverse tcp:18766 tcp:18766
cd android && ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e server http://127.0.0.1:18765 de.heimdash.test/de.heimdash.MusicIntegrationTest
```

Stop existing tablet playback before running. The test temporarily uses fake HA credentials on the emulator and restores the previous HA credentials in `finally`. It refuses any test-server address outside `127.0.0.1`. Afterwards stop the fixture and remove only the two test forwards with `adb reverse --remove tcp:18765` and `adb reverse --remove tcp:18766`.

## Existing Android-app mode: Bluetooth, Echo and Spotify Connect

The separate Android-app mode still reads MediaSessions through `Playback.kt` after the notification-listener permission is granted. Its music selection remains in the original app. A tap on the launcher music tile opens the dashboard music view rather than the external app.

For tablet audio, including the new generic receiver, Android can route sound to a paired Bluetooth speaker. The existing Echo output chooser asks the selected Echo to connect to the tablet through Home Assistant's Alexa integration. Initial Bluetooth pairing is still a one-time system setup step. A Bluetooth connection targets a single Echo; it is not an Alexa speaker-group transport.

Spotify Connect remains separate: choose an available Echo or Alexa group in Spotify. Available devices and group support depend on that service and setup. The new generic tablet receiver does not implement Spotify Connect, AirPlay, Cast, or Alexa-group playback and does not change existing Echo configuration.
