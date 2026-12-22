# Changelog

All notable changes to this project are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning: [SemVer](https://semver.org).

## [1.1.0] - 2026-12-22

### Added
- **Dual Glance widgets:** Added responsive Material 3 Card (`Klok`) and wallpaper-adaptive Transparent (`Klok (transparent)`) home widgets with automatic dark/light wallpaper text contrast and Android 17 widget picker previews.
- **Ongoing Next-Alarm & Live Update snooze notifications:** Shows the next armed alarm in the shade with `Dismiss` and `Skip rest`, and promotes active snooze countdowns as Android 17 Live Updates (`POST_PROMOTED_NOTIFICATIONS`).
- **Live vibration pattern previews:** Tapping `Gentle`, `Standard`, `Heartbeat`, or `Strong` in Settings, Group Editor, or Alarm Drawer plays a single-cycle tactile preview immediately.
- **Searchable public holiday country picker & Maghreb support:** Added Algeria (`DZ`), Morocco (`MA`), and Tunisia (`TN`) with built-in Hijrah lunar and fixed holiday schedules, presented in a searchable bottom sheet of 15 countries.
- **Optional OLED weather ringing backdrop:** Opt-in Open-Meteo city weather backdrop rendered on a low-alpha Compose Canvas (Clear, Cloudy, Rain, Snow, Storm, Fog) with reduced-motion support, cached offline before ringing.
- **Launcher app shortcuts:** Long-press the Klok icon to create a quick alarm, skip remaining alarms today, or toggle the primary group.

### Changed
- **Material 3 Expressive purple/rose design & spring motion physics:** Updated to always-on dynamic color with purple/lavender/rose expressive fallback tones, bouncy spatial springs, colorful Next-Alarm hero and armed group cards, `FloatingActionButtonMenu`, `MaterialShapes`, and connected `ButtonGroup` selectors.
- **Android 17+ exclusive (`minSdk = 37`):** Raised minimum SDK to API 37, removed legacy pre-API-37 compatibility branches, upgraded Robolectric to `4.18.1` (JDK 21), and updated CI smoke testing to API 37.
- **Cleaner Settings, ringing & notifications:** Collapsed Reliability checks into a single green passing row when healthy (surfacing only failing items directly), defaulted new alarms and sequences to current phone time, removed gradual-volume clutter from the ringing screen, removed redundant dynamic color and editable GitHub repo fields, and tightened ringing notification actions to `Dismiss`, `Snooze`, and `Skip rest`.

## [1.0.0] - 2026-12-18

### Added
- **Alarm groups (`com.sevenstudio.klok`):** Group alarms with one-tap master toggles that preserve individual alarm states, drag-and-drop group reordering, move-alarm-to-group, swipe-to-skip and swipe-to-delete, and compact override summary chips.
- **Quick alarms:** Standalone one-off alarms accessible from the `+` menu while keeping fresh installs empty.
- **Sequence generator:** Interval bursts (`+2m`, `+3m`, `+5m`, `+10m`, custom) and multi-time text entry (`7:23, 7:25, 7:27, 7:30, 8:00`).
- **Skip rest:** Silence remaining alarms in a group for today from the ringing screen, home cards, widget, Quick Settings tile, or upcoming notification; repeating alarms resume tomorrow.
- **Progressive volume, live countdown & sound preview:** Live "Rings in ..." countdown while editing, custom `Start %` to `Max %` volume ramp with M3 `RangeSlider`, 4-state audio icons, and inline 3-second audio preview.
- **Sunrise screen ramp:** Smoothly brightens the display from 2% to 85% (`1m`, `3m`, or `5m` ahead) before the alarm sounds.
- **Vibration patterns:** `Gentle`, `Standard`, `Heartbeat`, and `Strong` waveforms configurable per group or per alarm.
- **Offline public holiday skip:** Automatically skips repeating alarms on national holidays for `US`, `FR`, `GB`, `DE`, `CA`, `ES`, `IT`, `NL`, `BE`, `CH`, `AU`, and `JP`.
- **Glance widget & Quick Settings tile:** Material 3 home widget and Quick Settings tile displaying the next alarm with quick group toggle and skip actions.
- **Pre-alarm notification, cluster shift & vacation pause:** Heads-up notification (`15m` to `120m` ahead) with Dismiss early and Skip rest, two-tap time shift (`±15m` / `±30m` / `±1h`), and pause-until-date.
- **Half-screen ringing UI, decreasing snooze & wake-up check:** Bottom-half ergonomic ringing screen with a large one-tap Snooze block and morphing slide-to-dismiss pill, decreasing snooze intervals, optional post-dismiss wake-up check (`klok_wakeup_check_v1`), hardware volume key actions, Flip-to-Snooze, Back lock, dismiss guards (`Tap`, `Slide`, `Hold`, `Math`), offline spoken time, and auto-delete one-time alarms.
- **Anti-kill reliability engine:** Exact `AlarmManager.setAlarmClock` scheduling, Direct Boot persistence across reboots, DND bypass on `USAGE_ALARM`, `systemExempted` `START_REDELIVER_INTENT` foreground service, 2-second audio watchdog, zero-volume guard, 12-hour schedule integrity worker, and explicit non-destructive Room migrations.
- **Baseline Profile & Android 17 target:** Bundled `ProfileInstaller` Baseline Profile, R8 minification with resource shrinking, and `targetSdk = 37`.
- **GitHub OTA updater:** 24-hour unmetered WorkManager background checks against `7sStudio/klok`, HTTPS host allowlisting, `klok_updates_v1` (`App updates`) notification channel, and scoped `FileProvider` APK handoff.
