<p align="center">
  <img src="docs/logo.png" alt="Klok app icon" width="128" height="128">
</p>

<h1 align="center">Klok</h1>

<p align="center">
  <strong>Group-based alarm clock for Android 17+.</strong><br>
  Toggle an entire morning cluster in one tap, or skip the rest of today's alarms once you wake up.
</p>

<p align="center">
  <a href="https://github.com/7sStudio/klok/actions/workflows/ci.yml"><img src="https://github.com/7sStudio/klok/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;label=release&amp;color=4E5E99" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue.svg" alt="License: Apache 2.0"></a>
  <a href="https://developer.android.com/tools/releases/platforms"><img src="https://img.shields.io/badge/Android%2017%2B-API%2037-brightgreen.svg" alt="Android 17+ (API 37)"></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF.svg?logo=kotlin&amp;logoColor=white" alt="Kotlin 2.4"></a>
  <a href="https://developer.android.com/develop/ui/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4.svg" alt="Jetpack Compose Material 3 Expressive"></a>
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2F7sStudio%2Fklok"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
  <br>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;style=for-the-badge&amp;logo=android&amp;logoColor=white&amp;label=Download%20APK&amp;color=4E5E99" alt="Download the latest APK" height="56"></a>
</p>

Klok (`com.sevenstudio.klok`) groups related alarms together so you do not have to toggle five or six times by hand every night. Built for Android 17+ with Material 3 Expressive dynamic theming and spring motion physics. Ships directly via GitHub Releases and Obtainium with a built-in updater. No accounts, no ads, no tracking.

| Home | Alarm drawer | Ringing | Settings | Empty state |
| :---: | :---: | :---: | :---: | :---: |
| ![Home](docs/screenshots/home.png) | ![Alarm drawer](docs/screenshots/alarm-sheet.png) | ![Ringing](docs/screenshots/ringing.png) | ![Settings](docs/screenshots/settings.png) | ![Empty state](docs/screenshots/empty.png) |

## What it does

- **Alarm groups & expressive home:** Arm or disarm a whole routine with one switch while keeping each alarm's state intact. Features a Material 3 Next-Alarm hero card, stock M3 switches, `FloatingActionButtonMenu`, 1-tap direct time editing, drag-to-reorder groups, move alarms between groups, swipe actions, and an optional Dynamic color switch in Settings.
- **Quick alarms & launcher shortcuts:** Add standalone one-off alarms starting at the current device time without creating a group. Long-press the app icon for quick alarm, skip rest, or toggle primary group shortcuts. Fresh installs start empty.
- **Sequence generator:** Create a cluster by interval (`+2m`, `+3m`, `+5m`, `+10m`, custom) or type a list of times (`7:23, 7:25, 7:27, 7:30, 8:00`).
- **Skip rest:** Silence remaining alarms in a group for today from the ringing screen, home screen, widgets, Quick Settings tile, or shade notifications. Repeating alarms resume tomorrow.
- **Resizable Glance widget suite & Quick Settings tile:** Five resizable Material 3 home widgets covering Next Alarm (Card and wallpaper-adaptive Transparent), Configurable Single Group (Card and Transparent, showing the group's live alarm list when resized taller), and a scrollable All Groups dashboard with per-group toggles, alongside a Quick Settings tile.
- **Ongoing shade & Live Update snooze:** Silent Next-Alarm notification in the shade with `Dismiss` and `Skip rest`, plus an Android 17 Live Update countdown notification while snoozed.
- **Live countdown, progressive volume & previews:** Live "Rings in ..." countdown while editing, custom `Start %` to `Max %` volume ramp, 3-second audio preview, and live vibration pattern preview on tap (`Gentle`, `Standard`, `Heartbeat`, `Strong`).
- **Sunrise ramp & optional weather backdrop:** Smoothly brighten the display from 2% to 85% (`1m`, `3m`, or `5m` ahead), with an optional live 3D weather scene (volumetric clouds, simulated rain and snow, real sun and moon position) supporting Open-Meteo, Meteo-France AROME 1.5km, MET Norway, and Bright Sky (DWD) via manual city search or optional city-level current location (zero API keys, zero Play Services).
- **Public holiday skip:** Searchable country list covering 15 countries (including Algeria, Morocco, Tunisia, France, US, UK, Germany, Canada, Spain, Italy, Netherlands, Belgium, Switzerland, Australia, Japan) with offline Hijrah and Gregorian holiday rules.
- **Half-screen ringing UI & wake-up check:** Full bottom-half ringing controls with a large one-tap Snooze block and a morphing slide-to-dismiss pill, decreasing snooze intervals, optional post-dismiss wake-up check (`klok_wakeup_check_v1`), volume button actions, Flip-to-Snooze, Back-gesture lock, dismiss guards (`Tap`, `Slide`, `Hold`, `Math`), offline spoken time, and auto-delete for one-time alarms.
- **Anti-kill reliability:** Uses `AlarmManager.setAlarmClock`, `USAGE_ALARM` audio with DND bypass, a `systemExempted` `START_REDELIVER_INTENT` foreground service, 2-second audio watchdog, zero-volume guard, 12-hour schedule integrity worker, collapsible Reliability check card, explicit Room migrations, and Device-Protected Storage for Direct Boot.
- **OTA updates:** Checks `7sStudio/klok` on GitHub Releases over HTTPS (every 24h on unmetered Wi-Fi via WorkManager, or manually in Settings), renders formatted Markdown release notes, notifies on `klok_updates_v1`, and hands the APK to Android's installer.

## Permissions

| Permission | Purpose | Required |
| --- | --- | --- |
| `USE_EXACT_ALARM` | Fires alarms, pre-alarm alerts, and sunrise ramps on time in Doze | Yes |
| `POST_NOTIFICATIONS` | Ringing controls, next-alarm shade alert, snoozed countdown, and updates | Recommended |
| `POST_PROMOTED_NOTIFICATIONS` | Displays active snooze countdown as an Android 17 Live Update chip | Optional |
| `USE_FULL_SCREEN_INTENT` | Shows the ringing and sunrise screens over the lockscreen | Recommended |
| `RECEIVE_BOOT_COMPLETED` | Reschedules alarms after reboot, Direct Boot, or time zone change | Yes |
| `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Keeps audio, vibration, and volume ramp active while ringing | Yes |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Helps prevent OEM battery killers from delaying alarms | Optional |
| `SYSTEM_ALERT_WINDOW` | Optional. Opens the ringing screen in Total silence, where Android blocks it otherwise | Total silence only. If Android denies access, open App info, tap the three dots, then **Allow restricted settings** |
| `ACCESS_COARSE_LOCATION` | Resolves city-level (~3 km) location only if you tap "Use current location" for weather. Never fine or background | Weather only |
| `INTERNET` | Checks GitHub Releases, downloads update APKs, and fetches optional weather if enabled | Updates / weather only |
| `REQUEST_INSTALL_PACKAGES` | Opens Android's installer for downloaded updates | Updates only |

## Stack

- **Package:** `com.sevenstudio.klok`
- **SDK:** `minSdk 37`, `compileSdk 37`, `targetSdk 37` (Android 17+ exclusive)
- **UI:** Kotlin 2.4, Jetpack Compose, Material 3 Expressive (`1.5.0`), Navigation Compose, Jetpack Glance (`1.2.0`)
- **Storage & background:** Room (`2.8.5`, KSP, explicit migrations), Device-Protected Storage, WorkManager (`2.12.0`), ProfileInstaller Baseline Profile
- **Networking:** Plain `HttpURLConnection`, `org.json`, scoped `FileProvider` (no third-party network libraries)
- See [ARCHITECTURE.md](ARCHITECTURE.md) for module layout and design notes.

## Building

Requires JDK 21+ and Android SDK 37.

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a signed, R8-minified release build, add an untracked `keystore.properties` file in the project root:

```properties
storeFile=/path/to/klok.jks
storePassword=your-store-password
keyAlias=klok
keyPassword=your-key-password
```

Run tests, coverage, lint, and release build:

```bash
./gradlew :app:testDebugUnitTest :app:koverXmlReportDebug :app:lintDebug :app:assembleRelease
```

CI runs JVM unit tests on Robolectric SDK 37, Kover coverage, lint, and a minified release cold-start smoke test on an API 37 emulator on every push to `main`. Tagging `v*` verifies `versionName` and `versionCode`, builds and signs `Klok-vX.Y.Z.apk`, and publishes a GitHub Release.

## Distribution

- **GitHub Releases:** Signed APKs published by [release.yml](.github/workflows/release.yml) and installed via the built-in updater.
- **Obtainium:** Track releases directly using the badge above.
- **Privacy:** See [PRIVACY.md](PRIVACY.md).

## Credits

The Moon is drawn from the [CGI Moon Kit](https://svs.gsfc.nasa.gov/4720) by NASA's Scientific Visualization Studio (Lunar Reconnaissance Orbiter data).

Text is set in [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex) under the [SIL Open Font License](licenses/GoogleSansFlex-OFL.txt), trimmed to the weights Klok uses.

## License

[Apache License 2.0](LICENSE)
