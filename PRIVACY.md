# Privacy Policy: Klok

**Klok collects no data. None.**

- No analytics, no ads, no tracking, no accounts.
- All alarms, groups, holiday country preference, and settings stay exclusively on your device (in local Room storage and Android Device-Protected Storage for Direct Boot reliability) and are removed when you uninstall the app. Public holiday detection runs 100% offline.
- The only network use is the built-in **GitHub updater** (`7sStudio/klok`). An update check (24-hour unmetered background check via WorkManager, startup check, or manual check in Settings) sends one anonymous HTTPS request to the GitHub Releases API (`api.github.com`) to read the latest release version, plus an HTTPS APK download from trusted GitHub release hosts if you choose to install an update. Nothing about you or your device is ever uploaded.

The permissions Klok requests (Exact alarms, Notifications, Full-screen intent, Boot completed, Wake lock, Vibration, Foreground service, Battery optimization exemption, Internet, Install unknown apps) are used exclusively to ring alarms and sunrise screens reliably over silent/DND and lockscreen, notify you before upcoming alarms, and check for or install app updates from GitHub. See [README.md](README.md) for the full breakdown.

Contact: open an issue at https://github.com/7sStudio/klok/issues or email 7sStudio@tutamail.com
