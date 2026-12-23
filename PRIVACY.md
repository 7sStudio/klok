# Privacy Policy: Klok

**Klok collects no data. None.**

- No analytics, no ads, no tracking, no accounts, no fine GPS or background location.
- All alarms, groups, holiday country preference, and settings stay exclusively on your device (in local Room storage and Android Device-Protected Storage for Direct Boot reliability) and are removed when you uninstall the app. Public holiday detection runs offline.
- Network access is strictly limited to two transparent features:
  - **Built-in GitHub updater (`7sStudio/klok`):** An update check (24-hour unmetered background check via WorkManager, startup check, or manual check in Settings) sends one anonymous HTTPS request to the GitHub Releases API (`api.github.com`) to read the latest release version, plus an HTTPS APK download from trusted GitHub release hosts if you choose to install an update.
  - **Optional Weather backdrop (off by default):** Only if you enable the ringing weather backdrop in Settings, Klok queries your chosen free open-source provider (Open-Meteo `api.open-meteo.com`, Meteo-France via Open-Meteo, MET Norway `api.met.no`, or Bright Sky DWD `api.brightsky.dev`, plus `geocoding-api.open-meteo.com` for city search) using either a city you searched or a one-time city-level (`ACCESS_COARSE_LOCATION`, ~3 km) lookup if you explicitly tap "Use current location". Coordinates and cached weather stay on your device; no device identifiers or personal data are sent.

The permissions Klok requests (Exact alarms, Notifications, Promoted Live Update notifications, Full-screen intent, Boot completed, Wake lock, Vibration, Foreground service, Battery optimization exemption, Optional coarse location, Internet, Install unknown apps) are used exclusively to ring alarms and sunrise screens reliably over silent/DND and lockscreen, display next-alarm and snoozed countdown notifications, check for or install updates from GitHub, and fetch optional weather when enabled. See [README.md](README.md) for the full breakdown.

"Display over other apps" is optional and off by default. Klok uses it only to open its own ringing screen in Do Not Disturb modes that silence alarms; it never draws over or reads other apps.

"Modes access" (Do Not Disturb access) is optional and off by default. Klok uses it only to turn its own mode on and off when you choose "Phone face down" in Settings. For that, the proximity and motion sensors are read on the phone in the evening; nothing is stored or sent.

Contact: open an issue at https://github.com/7sStudio/klok/issues or email 7sStudio@tutamail.com
