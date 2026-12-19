<p align="center">
  <img src="docs/logo.png" alt="Klok app icon" width="128" height="128">
</p>

<h1 align="center">Klok</h1>

<p align="center">
  <strong>Group-based alarm clock for Android.</strong><br>
  Toggle an entire morning cluster in one tap, or skip the rest of today's alarms once you wake up.
</p>

<p align="center">
  <a href="https://github.com/7sStudio/klok/actions/workflows/ci.yml"><img src="https://github.com/7sStudio/klok/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;label=release&amp;color=4E5E99" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue.svg" alt="License: Apache 2.0"></a>
  <a href="https://developer.android.com/tools/releases/platforms"><img src="https://img.shields.io/badge/API-31%2B%20(Target%2037)-brightgreen.svg" alt="API 31+ Target 37"></a>
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF.svg?logo=kotlin&amp;logoColor=white" alt="Kotlin 2.4"></a>
  <a href="https://developer.android.com/develop/ui/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg" alt="Jetpack Compose"></a>
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2F7sStudio%2Fklok"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
  <br>
  <a href="https://github.com/7sStudio/klok/releases/latest"><img src="https://img.shields.io/github/v/release/7sStudio/klok?sort=semver&amp;style=for-the-badge&amp;logo=android&amp;logoColor=white&amp;label=Download%20APK&amp;color=4E5E99" alt="Download the latest APK" height="56"></a>
</p>

Klok (`com.sevenstudio.klok`) groups related alarms together so you do not have to toggle five or six times by hand every night. Ships directly via GitHub Releases and Obtainium with a built-in updater. No accounts, no ads, no tracking.

| Home | Alarm drawer | Ringing | Settings | Empty state |
| :---: | :---: | :---: | :---: | :---: |
| ![Home](docs/screenshots/home.png) | ![Alarm drawer](docs/screenshots/alarm-sheet.png) | ![Ringing](docs/screenshots/ringing.png) | ![Settings](docs/screenshots/settings.png) | ![Empty state](docs/screenshots/empty.png) |

## What it does

- **Alarm groups:** Arm or disarm a whole routine with one switch while keeping each alarm's own state intact. Drag to reorder groups, move alarms between groups, or swipe rows to skip or delete.
- **Quick alarms:** Add standalone one-off alarms without creating a group. Fresh installs start empty.
- **Sequence generator:** Create a cluster by interval (`+2m`, `+3m`, `+5m`, `+10m`, custom) or type a list of times (`7:23, 7:25, 7:27, 7:30, 8:00`).
- **Skip rest:** Silence remaining alarms in a group for today from the ringing screen, home screen, widget, Quick Settings tile, or upcoming notification. Repeating alarms resume tomorrow.
- **Live countdown & progressive volume:** See exact "Rings in ..." feedback while editing an alarm, ramp volume from a custom start level to a max level over your chosen duration, and test with a 3-second audio preview in the editor.
- **Sunrise screen ramp:** Brighten the display from 2% to 85% (`1m`, `3m`, or `5m` ahead) before the alarm sounds.
- **Vibration patterns:** Choose `Gentle`, `Standard`, `Heartbeat`, or `Strong` per group or per alarm.
- **Public holiday skip:** Automatically skip repeating alarms on national holidays (`US`, `FR`, `GB`, `DE`, `CA`, `ES`, `IT`, `NL`, `BE`, `CH`, `AU`, `JP`). Runs completely offline.
- **Widget & Quick Settings tile:** Material 3 Glance home widget and Quick Settings tile showing the next alarm with one-tap group toggle and skip actions.
- **Pre-alarm notification, shift & pause:** Optional heads-up (`15m` to `120m` early) with Dismiss early and Skip rest, two-tap group time-shift (`±15m` / `±30m` / `±1h`), and pause-until-date.
- **Half-screen ringing UI & wake-up check:** Full bottom-half ringing controls with a large one-tap Snooze block and a morphing slide-to-dismiss pill, decreasing snooze intervals, optional post-dismiss wake-up check (`klok_wakeup_check_v1`), volume button actions, Flip-to-Snooze, Back-gesture lock, dismiss guards (`Tap`, `Slide`, `Hold`, `Math`), offline spoken time, and auto-delete for one-time alarms.
- **Anti-kill reliability:** Uses `AlarmManager.setAlarmClock`, `USAGE_ALARM` audio with DND bypass, a `systemExempted` `START_REDELIVER_INTENT` foreground service, 2-second audio watchdog, zero-volume guard, 12-hour schedule integrity worker, explicit Room migrations, and Device-Protected Storage so alarms still fire after a reboot before unlock.
- **OTA updates:** Checks `7sStudio/klok` on GitHub Releases over HTTPS (every 24h on unmetered Wi-Fi via WorkManager, or manually in Settings), notifies on `klok_updates_v1`, and hands the APK to Android's installer.

## Permissions

| Permission | Purpose | Required |
| --- | --- | --- |
| `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` | Fires alarms, pre-alarm alerts, and sunrise ramps on time in Doze | Yes |
| `POST_NOTIFICATIONS` | Ringing controls, upcoming alarm alert, and update notifications | Recommended |
| `USE_FULL_SCREEN_INTENT` | Shows the ringing and sunrise screens over the lockscreen | Recommended |
| `RECEIVE_BOOT_COMPLETED` | Reschedules alarms after reboot, Direct Boot, or time zone change | Yes |
| `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Keeps audio, vibration, and volume ramp active while ringing | Yes |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Helps prevent OEM battery killers from delaying alarms | Optional |
| `INTERNET` | Checks GitHub Releases and downloads update APKs. Nothing is uploaded | Updates only |
| `REQUEST_INSTALL_PACKAGES` | Opens Android's installer for downloaded updates | Updates only |

## Stack

- **Package:** `com.sevenstudio.klok`
- **SDK:** `minSdk 31` (Android 12), `compileSdk 37`, `targetSdk 37` (Android 17)
- **UI:** Kotlin 2.4, Jetpack Compose, Material 3, Navigation Compose, Jetpack Glance
- **Storage & background:** Room (KSP, explicit migrations), Device-Protected Storage, WorkManager, ProfileInstaller Baseline Profile
- **Updater:** Plain `HttpURLConnection`, `org.json`, scoped `FileProvider` (no third-party network libraries)
- See [ARCHITECTURE.md](ARCHITECTURE.md) for module layout and design notes.

## Building

Requires JDK 17+ and Android SDK 37.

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

CI runs unit tests, Kover coverage, lint, and a minified release cold-start smoke test on an emulator on every push to `main`. Tagging `v*` verifies `versionName` and `versionCode`, builds and signs `Klok-vX.Y.Z.apk`, and publishes a GitHub Release.

## Distribution

- **GitHub Releases:** Signed APKs published by [release.yml](.github/workflows/release.yml) and installed via the built-in updater.
- **Obtainium:** Track releases directly using the badge above.
- **Privacy:** See [PRIVACY.md](PRIVACY.md).

## License

[Apache License 2.0](LICENSE)
