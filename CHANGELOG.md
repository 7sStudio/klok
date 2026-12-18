# Changelog

All notable changes to this project are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning: [SemVer](https://semver.org).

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
