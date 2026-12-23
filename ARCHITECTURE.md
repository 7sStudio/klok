# Klok - Architecture & Engineering Blueprint

**Klok** (package `com.sevenstudio.klok`) is a modern Android alarm clock engineered for **Pixel 10** (Android 16/17, Material 3 Expressive) and built from the ground up around **Alarm Groups**. It eliminates the core frustration of stock Android Clock: having to individually toggle 5-8 morning cluster alarms (e.g., `7:23`, `7:25`, `7:27`, `7:30`, `8:00`, `8:50`) every night or silence the rest of the cluster after waking up early.

---

## 1. Prioritized Feature Roadmap

### P0 - Core Differentiators & Reliability
1. **Alarm Groups & Standalone Quick Alarms**
   - One-tap **master toggle** to arm/disarm an entire group while preserving individual alarm `isEnabled` states (with individual switches always interactive even when the group is OFF).
   - Expandable pastel Material 3 Expressive group cards with reorder support (`reorderGroups`), drag/move alarms across groups (`moveAlarmToGroup`), and standalone quick alarms (`isStandalone` + `addStandaloneAlarm`).
   - Left/right swipe actions on alarm rows (swipe left = delete with Undo; swipe right = quick toggle) plus ergonomic M3 `ModalBottomSheet` alarm drawer on tap.
2. **Quick Burst / Sequence Generator ("Add Alarm Sequence")**
   - **Interval Burst mode**: start time + interval (`2m`, `3m`, `5m`, `10m`, custom) + count with live preview chips.
   - **Custom Multi-Time Rapid Entry**: quick-offset chips (`+2m`, `+3m`, `+5m`, `+10m`, `+30m`, `+1h`) or free-form cluster text (`7:23, 7:25, 7:27, 7:30, 8:00, 8:50`).
3. **"Skip rest" (Skip Remaining in Group Today)**
   - Available on the full-screen ringing screen (with anti-accidental hold guard), home cards, and pre-alarm "Upcoming alarm" notification.
   - Silences remaining alarms for today only (disabling one-shot alarms; setting `skippedUntilEpochMillis` to tomorrow 00:00 local time for repeating alarms) and auto-resumes tomorrow.
4. **Rock-Solid Alarm Reliability (Doze, Reboot/Direct Boot, Silent, Vibrate, DND, Overlapping)**
   - **Exact & Doze-Proof Scheduling**: `AlarmManager.setAlarmClock(...)`.
   - **Reboot & Direct Boot Persistence**: `BootCompletedReceiver` (`directBootAware="true"`) restores alarms on `LOCKED_BOOT_COMPLETED` (via `DirectBootAlarmStore` in Device-Protected Storage), `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`, and `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`.
   - **Silent / Vibrate / DND Bypass**: `AudioAttributes.USAGE_ALARM`, `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`, `VibrationAttributes.USAGE_ALARM`, `IMPORTANCE_HIGH` channel (`klok_alarm_ringing_v1`) with `setBypassDnd(true)`, Full-Screen Intent over lockscreen, `foregroundServiceType="systemExempted"` with `PARTIAL_WAKE_LOCK`, `AudioTrack.MODE_STATIC` fallback tone, `"silent"` sentinel support, and guaranteed `STREAM_ALARM` restore on stop.
   - **Overlapping & Back-to-Back Clusters**: deterministic same-group superseding vs different-group queuing with Main-thread `latestStartId` gating.
5. **Phase 4 & Phase 5 Flagship Capabilities**
   - **Progressive Volume Range (`Start % -> Max %` + Duration)** with live sound preview (`AlarmSoundPreviewer`).
   - **Custom Vibration Patterns (`VibrationPattern`)**: `GENTLE`, `STANDARD`, `HEARTBEAT`, `STRONG` per group or alarm override.
   - **Gradual Sunrise Pre-Brightening (`SunriseAlarmReceiver`, `sunriseMinutes`)**: gently warms and brightens the screen before alarm fire.
   - **Offline Public Holiday Skip (`skipPublicHolidays`, `holidayCountryCode`)**: automatically skips weekday alarms on national public holidays across supported countries (`US`, `FR`, `GB`, `DE`, `CA`, `ES`, `IT`, `NL`, `BE`, `CH`, `AU`, `JP`).
   - **Pre-Alarm "Upcoming Alarm" Notification** (`UpcomingAlarmReceiver`) with 1-tap **"Dismiss early"** and **"Skip rest"**.
   - **Hardware Volume Keys & Flip-to-Snooze + Back Block** in `AlarmRingingActivity` / `AlarmRingingService`.
   - **Anti-Oversleep Dismiss Guard (`DismissMethod`)**: `TAP`, `SLIDE`, `HOLD`, or `MATH_EASY`.
   - **Cluster Time-Shift (`shiftGroupAlarms`)**, **Vacation Group Pause (`pauseGroupUntil`)**, **Spoken Time (Offline TTS)**, and **Auto-Delete One-Shot Alarms (`deleteAfterRing`)**.
   - **Material 3 Glance Home Widget (`KlokWidgetReceiver`) & Quick Settings Tile (`KlokTileService`)** kept in sync via `WidgetAndTileUpdater`.
   - **GitHub Auto-Update (`UpdateManager` + `WorkManager` 24h background worker + `klok_updates_v1` channel)**: zero-dependency GitHub Releases API check (`7sStudio/klok`), HTTPS host allowlist, streaming download to `cache/updates/`, scoped `FileProvider`, and `REQUEST_INSTALL_PACKAGES` install flow.

---

## 2. Tech Stack & Verified Versions

- **Package / ApplicationId**: `com.sevenstudio.klok`
- **AGP**: `9.5.3` (built-in Kotlin; R8 + `isShrinkResources = true`; `dependenciesInfo` disabled)
- **Gradle**: `9.7.1`
- **Kotlin**: `2.4.10` + Kotlin Compose Compiler Plugin `2.4.10`
- **KSP**: `2.3.15` (Room compiler)
- **Coverage**: Kover `0.9.9` (`org.jetbrains.kotlinx.kover`)
- **SDK**: `compileSdk = 37`, `targetSdk = 37`, `minSdk = 37` (Android 17+ exclusive; JDK 21+ required for Robolectric `4.18.1` on SDK 37)
- **Compose**: BOM `2026.08.00` (Compose 1.12.0) + `androidx.compose.material3:material3:1.5.0` (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, purple/lavender/rose fallback palette, `FloatingActionButtonMenu`, `MaterialShapes`, `ButtonGroup`) + `material-icons-extended`
- **Navigation**: `androidx.navigation:navigation-compose:2.10.2`
- **Persistence**: `androidx.room:room-runtime:2.8.5`, `room-ktx`, `room-compiler` (KSP) with explicit non-destructive migrations (`MIGRATION_1_2` through `MIGRATION_4_5`) so OTA upgrades never lose user alarms.
- **Background & System Surfaces**: `androidx.work:work-runtime-ktx:2.12.0`, `androidx.glance:glance-appwidget:1.2.0`, `androidx.glance:glance-material3:1.2.0` (Normal Card + Transparent wallpaper-adaptive widgets), `KlokTileService`, Android 17 Live Updates (`POST_PROMOTED_NOTIFICATIONS`), launcher shortcuts (`res/xml/shortcuts.xml`), and `androidx.profileinstaller:profileinstaller:1.4.1` (`app/src/main/baseline-prof.txt`).
- **CI/CD**: GitHub Actions `ci.yml` (JDK 21, unit tests on Robolectric SDK 37, Kover XML report, Android Lint, debug/release builds, and KVM API 37 emulator minified release cold-start smoke test via `scripts/release-smoke-test.sh`) and `release.yml` (JDK 21, tag/version guard, signed `Klok-vX.Y.Z.apk`, changelog extraction, GitHub Release publish).
- **DI**: Zero-boilerplate manual `AppContainer` attached to `CadenceApplication`, lazy during Direct Boot and trivially swappable with fakes in tests.

---

## 3. Phase 5 Strict Parallel File Ownership Map

| Package / Path | Owner | Responsibility & Boundaries |
|---|---|---|
| `ARCHITECTURE.md`, `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/baseline-prof.txt`, `app/src/main/res/xml/*`, `com.sevenstudio.klok.model.*`, `com.sevenstudio.klok.contract.*`, `AppContainer.kt`, `CadenceApplication.kt`, `MainActivity.kt`, `AlarmRingingActivity.kt` | `architect` (frozen after Stage A) | Package identity (`com.sevenstudio.klok`), build graph, dependencies, manifest components, Baseline Profile, domain models, and pure contracts. |
| `com.sevenstudio.klok.data.*` & `com.sevenstudio.klok.engine.*` (plus matching `src/test/.../data` & `engine`) | **`engine-v2`** | Room v3 schema/entities/DAOs (`vibrationPattern`, `sunriseMinutes`, `skipPublicHolidays`, `isStandalone`, `defaultSunriseMinutes`, `holidayCountryCode`, `defaultVibrationPattern`), `reorderGroups`, `moveAlarmToGroup`, `addStandaloneAlarm`, offline `PublicHolidayCalendar`, `AlarmVibrator` 4 patterns, `SunriseAlarmReceiver` & scheduling, `DefaultAlarmSoundPreviewer`, `UpdateCheckWorker` (`WorkManager` 24h unmetered), `ProductionContainer` wiring (preserving `widgetAndTileUpdater` hook), and engine/data unit tests. |
| `com.sevenstudio.klok.system.*` (plus matching `src/test/.../system`) | **`widget-tile-dev`** | `KlokWidgetReceiver`, `KlokWidget` (Material 3 Glance home widget with next alarm, primary group toggle, and skip action), `KlokTileService` (Quick Settings Tile with next alarm subtitle + 1-tap toggle), `DefaultWidgetAndTileUpdater` (`WidgetAndTileUpdater`), and Glance/Tile unit tests. |
| `com.sevenstudio.klok.ui.*` (plus matching `src/test/.../ui`, `src/androidTest/.../ui`) | **`ui-v2`** | Phase 5 UI: standalone quick alarms UX, group drag/reorder & move-alarm-to-group, live sound preview button (`AlarmSoundPreviewer`), vibration pattern selector, sunrise lead-time selector, holiday country selector & group toggle, Sunrise gentle screen brightening on ringing screen, and UI/ViewModel/Compose tests. |
| `.github/workflows/*`, `README.md`, `CHANGELOG.md`, `PRIVACY.md`, `docs/*`, release/Kover CI gates | **`devops-dev`** | CI/CD pipelines (`ci.yml` with Kover + lint + unit tests, `release.yml`), public documentation, screenshots, signing verification, and GitHub publish (`7sStudio/klok`). |

---

## 4. Build & Verification Commands

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:koverHtmlReportDebug
./gradlew :app:assembleRelease
```

---

## Weather backdrop renderer

`ui/ringing/weather` draws the scene on its own thread and `SurfaceView`, so a slow GPU cannot delay the alarm controls.

| File | Role |
| --- | --- |
| `WeatherScene` | Turns a `WeatherSnapshot` and the sun/moon position (`model/Astronomy`) into numbers. All conditions share one scene. |
| `Atmosphere` | Physical sky (Rayleigh, Mie, ozone), baked on the CPU once per scene. |
| `WeatherRenderer` | Frame graph: clouds at low resolution with temporal accumulation, light shafts, landscape and fog, particles, glass, bloom and tone mapping. |
| `Precipitation`, `GlassRain`, `Lightning` | CPU simulations, covered by `WeatherSimulationTest`. |
| `WeatherSurfaceView` | EGL and frame loop. Drops quality when frames average over 24 ms, renders one still when animations are off. |

If OpenGL ES 3 is unavailable the backdrop falls back to a plain gradient. Lightning is limited to three flashes per second.

Debug builds include `lab/WeatherLabActivity` (any scene from `adb`) and `lab/LabAlarmReceiver` (arms real alarms for end-to-end tests).
