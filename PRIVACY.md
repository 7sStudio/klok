# Privacy Policy: Klok

**Klok collects no data. None.**

- No analytics, no ads, no tracking, no accounts, no GPS or location permission.
- All alarms, groups, holiday country preference, and settings stay exclusively on your device (in local Room storage and Android Device-Protected Storage for Direct Boot reliability) and are removed when you uninstall the app. Public holiday detection runs offline.
- Network access is strictly limited to two transparent features:
  - **Built-in GitHub updater (`7sStudio/klok`):** An update check (24-hour unmetered background check via WorkManager, startup check, or manual check in Settings) sends one anonymous HTTPS request to the GitHub Releases API (`api.github.com`) to read the latest release version, plus an HTTPS APK download from trusted GitHub release hosts if you choose to install an update.
  - **Optional Weather backdrop (off by default):** Only if you enable the ringing weather backdrop and pick a city in Settings, Klok queries Open-Meteo (`geocoding-api.open-meteo.com` and `api.open-meteo.com`) using the city name or coordinates you chose to cache local weather conditions on your device. No device identifiers or personal data are sent.

The permissions Klok requests (Exact alarms, Notifications, Promoted Live Update notifications, Full-screen intent, Boot completed, Wake lock, Vibration, Foreground service, Battery optimization exemption, Internet, Install unknown apps) are used exclusively to ring alarms and sunrise screens reliably over silent/DND and lockscreen, display next-alarm and snoozed countdown notifications, check for or install updates from GitHub, and fetch optional weather when enabled. See [README.md](README.md) for the full breakdown.

Contact: open an issue at https://github.com/7sStudio/klok/issues or email 7sStudio@tutamail.com
