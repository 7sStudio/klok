<p align="center">
  <img src="docs/logo.png" alt="Klok app icon" width="128" height="128">
</p>

<h1 align="center">Klok</h1>

<p align="center">
  <strong>An alarm clock for people who need more than one alarm. Android 17+.</strong><br>
  Switch a whole morning on with one tap, and see the sky you will wake up to.
</p>

<p align="center">
  <a href="https://github.com/7sStudio/klok/actions/workflows/ci.yml"><img src="https://github.com/7sStudio/klok/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;label=release&amp;color=4E5E99" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue.svg" alt="License: Apache 2.0"></a>
  <a href="https://developer.android.com/tools/releases/platforms"><img src="https://img.shields.io/badge/Android%2017%2B-API%2037-brightgreen.svg" alt="Android 17+ (API 37)"></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF.svg?logo=kotlin&amp;logoColor=white" alt="Kotlin 2.4"></a>
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2F7sStudio%2Fklok"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
  <br>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;style=for-the-badge&amp;logo=android&amp;logoColor=white&amp;label=Download%20APK&amp;color=4E5E99" alt="Download the latest APK" height="56"></a>
</p>

Klok keeps alarms that belong together in groups, so nobody has to switch five or six of them by hand every night. It has a look of its own: the home screen is the landscape as it will be when the next alarm rings, with the real position of the sun, the forecast, and the time standing in the valley. No accounts, no ads, no tracking. It comes from GitHub Releases and Obtainium, and updates itself.

| Home | New alarm | Ringing | Widgets | Settings |
| :---: | :---: | :---: | :---: | :---: |
| ![Home](docs/screenshots/home.png) | ![New alarm](docs/screenshots/new-alarm.png) | ![Ringing](docs/screenshots/ringing.png) | ![Widgets](docs/screenshots/widgets.png) | ![Settings](docs/screenshots/settings.png) |

## What it does

- **Next alarm always in sight:** scroll to your groups and the time springs from the landscape to the top of the page.
- **Quick to set:** spin the hours and minutes like wheels, or touch the time and type 7 3 0.
- **Groups:** one switch for a whole morning. Times are laid out like a tram timetable, the hour once and then its minutes. Add several at once, shift them all, skip a day, or pause until a date.
- **Skip today:** once you are up, silence what is left of a group. Repeating alarms come back tomorrow, and every skip can be undone.
- **A sky that is real:** a small 3D renderer draws volumetric clouds, low clouds along the mountains, rain, snow, fog, stars and the moon in its true phase over a forest and a lake. Weather is optional and needs no account: Open-Meteo, Météo-France, MET Norway or Bright Sky, by city or approximate location.
- **A calm night:** in the evening Klok says "6:45 tomorrow, all set", or warns that the battery will not last. Lay the phone face down and it goes quiet, grey and dark until you dismiss the alarm.
- **Earlier when it snows:** on mornings with snow or heavy rain, alarms can ring 10, 15 or 30 minutes earlier.
- **Widgets for every size:** next alarm, morning, alarm group, all alarms, clock and nap, from one cell to a whole page. They are there right after a restart, without opening the app.
- **Quick Settings:** a group of your choice, skip next alarm, nap, new alarm.
- **Waking up gently, or surely:** screen sunrise, volume that grows, four vibration patterns, spoken time, shrinking snoozes, dismissing by slide, tap, hold or sum, and a check whether you really got up.
- **Holidays:** alarms can stay silent on public holidays in 15 countries, worked out offline.
- **It rings:** in Doze, on silent, in Do Not Disturb, after a restart and before the first unlock. Settings tell in one line whether anything stands in the way.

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
| `ACCESS_NOTIFICATION_POLICY` | Turns on Klok's own mode when you lay the phone face down in the evening | Only if you choose that in Settings > Night |
| `ACCESS_COARSE_LOCATION` | Resolves city-level (~3 km) location only if you tap "Use current location" for weather. Never fine or background | Weather only |
| `INTERNET` | Checks GitHub Releases, downloads update APKs, and fetches optional weather if enabled | Updates / weather only |
| `REQUEST_INSTALL_PACKAGES` | Opens Android's installer for downloaded updates | Updates only |

## Stack

- **Package:** `com.sevenstudio.klok`
- **SDK:** `minSdk 37`, `compileSdk 37`, `targetSdk 37` (Android 17+ exclusive)
- **UI:** Kotlin 2.4, Jetpack Compose with Klok's own components, Navigation Compose, OpenGL ES 3, Jetpack Glance (`1.2.0`)
- **Storage & background:** Room (`2.8.5`, KSP, explicit migrations), Device-Protected Storage, WorkManager (`2.12.0`), ProfileInstaller Baseline Profile
- **Networking:** Plain `HttpURLConnection`, `org.json`, scoped `FileProvider` (no third-party network libraries)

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

`scripts/install.sh` builds that and installs it the way people get it, compiled ahead of time. A plain `adb install` skips the compiling and feels slower.

Run tests, lint, and the release build side by side:

```bash
scripts/check.sh
```

CI does the same on separate machines and tries the release APK on an emulator. A `v*` tag publishes that very APK once CI has passed; `main` and the tag can be pushed together.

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
