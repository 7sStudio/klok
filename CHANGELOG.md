# Changelog

All notable changes to this project are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning: [SemVer](https://semver.org).

## [1.8.3] - 2026-12-24

### Fixed
- With the list scrolled down, switching an alarm on or off made the text in the header flicker between the old and the new one. It now fades from one to the other from its very first frame.

## [1.8.2] - 2026-12-24

### Fixed
- Turning a wheel to a new time could show the old number for a split second when it stopped. The landscape now lights its letters only once the new ones are drawn.
- The clock's glow flickered after it had landed, as if it went out for a moment. It now keeps its own light until that of the landscape can be seen, and lets go of it just as fast as the other comes up, however long the phone takes to answer.

## [1.8.1] - 2026-12-24

### Changed
- **Rain, snow and storms cost less.** What falls has a layer of its own, so the sky behind it need not be put together anew for every step of a drop. The water on the pane is worked out on a thread of its own.
- The first scroll after opening the app no longer has to prepare the flight of the clock: that happens behind the opening picture.
- Frosted cards are refreshed less often while the sky changes; far out of focus, nobody can tell.

## [1.8.0] - 2026-12-24

### Changed
- **Everything moves at the full rate of the display, up to 120 frames per second.** The landscape used to be drawn 30 times a second at most, and its clouds took a step only when the phone had finished computing them, on a slow day once a second. Now every frame is drawn afresh from what is already there: clouds are carried on by the wind by a fraction of a pixel, and the expensive work happens in thin slices in the background. A slower phone gets new detail less often before it ever gets fewer frames, and never a lesser picture.
- **Switching an alarm on or off shows at once.** Switch, words, colours and the time in the valley react to the touch itself instead of waiting for the new sky. Day turns to night in one continuous change that begins about a tenth of a second later and can be interrupted at any point.
- **The clock already glows as it comes down.** On its way from the header to the valley its light grows, and is all there before it arrives. The landscape then takes over exactly the same light, so nothing lights up late any more, least of all at night.
- **With no alarm on, "Off" stands in the valley** where the time would be, under the sky as it is right now. It moves into the header like a time does.
- Landscape and page are drawn independently of each other, so neither can hold up the other. Coming back from another app, the landscape is simply still there.
- Alarms are written and scheduled away from the thread that draws the page, and only the cards that changed are laid out again.

### Fixed
- The brightness of the landscape could differ from phone to phone, depending on how the graphics driver averages a picture.

## [1.7.1] - 2026-12-24

### Changed
- **Night clouds after real photographs.** Moonlit clouds have bright, crisp tops and shaded undersides, are nearly neutral instead of blue, and glow near the moon; more stars stand in the gaps.
- **One quality, the best.** Clouds are drawn finer and enlarged smoothly, without the soft squares they could show. A phone that cannot keep up takes more time for the clouds; the picture stays the same.
- **Compiled in full while installing**, so nothing is slower on the first day.
- The landscape is ready about twice as fast from the second start on: what is the same every time is now kept.

### Fixed
- Switching the first alarm on or the last one off made the landscape flash and flicker through all the hours in between. One sky now dissolves calmly into the other, together with the time and the colours of the page.

## [1.7.0] - 2026-12-23

### Added
- **The next alarm stays in sight.** Scroll to your groups and the time lets go of the landscape and springs to the top, small, with the day and how long until it rings. Scroll back and it drops into its valley again, behind the mountains, and lights up as it lands. Touch it to go up. The landscape steps back evenly behind the page.
- **Type a time.** Touch the time while setting an alarm and enter it on a keypad: 7 3 0 is half past seven. Digits that make no time are greyed out.
- **Change a time without opening the editor.** Touch an alarm, then the time at the top of its drawer.
- **Swipe a group to the left to delete it,** as in the Pixel clock, with Undo.
- Holding a group's name opens its options, like touching it does.

### Changed
- **Hours and minutes are wheels.** Flick them and they race off, slow down like an iPhone's and stop on a number; however hard the flick, never more than half a turn. The sky follows once the time has settled for half a second.
- The plus for another alarm moved from behind the last time to the head of the group, next to its switch.
- After closing the editor you are back at the same place on the page.

### Fixed
- The landscape no longer jolts, grows grainy or changes its brightness in the first seconds after opening the app.
- A new message replaces the one before, so "Undo" always means what was done last. A deleted group comes back to its old place.

## [1.6.0] - 2026-12-23

### Added
- **Goodnight check.** In the evening Klok says "6:45 tomorrow, all set", or, with a sound, that the battery may not last the night or that something keeps the alarm from ringing. It looks once more two hours later. Settings > Night.
- **Ring earlier in bad weather.** On mornings with snow, sleet, storm or heavy rain, all alarms of the morning ring 10, 15 or 30 minutes earlier. The forecast is read in the evening and again before the first alarm. Off until chosen in Settings > Weather.
- **Lay the phone face down for the night.** In the evening this turns on Klok's own bedtime mode (quiet, grey, dark) or plain Do Not Disturb, until you dismiss the morning alarm. A mode that is already on is left alone, and alarms always ring. Off until chosen in Settings > Night.

### Fixed
- Coming back to Klok from the home screen could show the landscape too small, with black around it.

## [1.5.1] - 2026-12-23

### Changed
- **Smooth at 120 Hz.** Scrolling, setting a time, the slider and the notification shade over the app now draw at the full rate of the screen; the landscape works in the time left over and holds still under your finger. Android still lowers the rate in battery saver.
- **Landscapes compared one by one with photographs.** Sunrise lights only the air under the sun, dusk turns the land blue, snow lies on the mountains and between dark trees, fog is even and swallows the far ridges first, storm clouds hang in dark rolls.
- Clouds drift at the real speed of the wind, in uneven swells, and sunbeams stay in place and come and go as clouds pass the sun.
- Low clouds hang among the mountains, in front of and behind the peaks, and leave the summits visible.
- The lake meets the woods in a natural shoreline, with waves that grow towards you.
- **The Moon as it really is tonight** above your city: phase, tilt and dark seas, calculated on the phone without any service. Clear, moonless nights show the Milky Way.
- The app opens straight on the current sky, and Android compiles it while installing instead of some night later.

### Fixed
- One-row and small widgets have the right preview in the widget picker.
- The Moon no longer shines through a closed cloud cover.

## [1.5.0] - 2026-12-23

### Added
- **New widgets**, each from one cell to a whole page and laid out for the size it has:
  - **Next alarm** shows the landscape and light you will wake up to, with the time standing in it. **Morning**, its largest size, adds the weather, sunrise, when to be asleep for 8 hours, and a switch for every alarm.
  - **Alarm group** for a group of your choice: its switch, next alarm and timetable. Tap a single time to switch only that alarm; the largest size also moves the whole group 15 minutes earlier or later.
  - **All alarms**, scrolling through every group and single alarm.
  - **Clock**, written on the wallpaper, with the next alarm. **Nap**, woken in 20, 45 or 90 minutes with one tap.
- **Undo** after skipping an alarm from a widget, a notification or Quick Settings.
- Quick Settings tiles: Alarm group (hold to choose which), Skip next alarm, Nap, New alarm.
- Add widgets and tiles from Settings > Widgets, or a group's own widget from its menu.

### Changed
- Widgets are ready right after a restart, without opening the app, and follow every change at once.
- Notifications use Klok's icon and the words of the app. The countdown before an alarm replaces the "next alarm" notification instead of doubling it, a snoozed alarm counts down in the status bar, and missed alarms have their own category.
- **A new look of its own.** The home screen opens on the landscape as it will be when your next alarm rings: real sun position, forecast weather, and the time standing in the valley. It stands at a lake that mirrors the sky, and the alarms lie on it in frosted glass.
- Groups are laid out like a tram timetable, the hour once and then its minutes, so a whole morning fits in two lines.
- Set a time with the arrows, or drag the hour and minutes. The sky follows.
- A large, clear slider to dismiss an alarm: the app's switch at full width.
- Settings are six short pages under one line that says whether alarms are ready to ring.
- Much less text everywhere: one or two words and a symbol instead of sentences.
- The angry alarm clock is redrawn: his scowl is now the time, ten past ten.
- New alarm shows one alarm clock with a plus, New group shows two. With enlarged text the buttons stack, so their names stay whole.
- Night clouds glow in the moonlight instead of hanging as dark slabs.
- Sunbeams drift and part slowly, and looking towards the sun leaves faint reflections in the lens.
- Google Sans Flex throughout.

### Fixed
- In the evening, "Skip rest" on the next-alarm notification did nothing for tomorrow's alarms.
- A Quick Settings press could be lost when the panel closed right away.
- The notification no longer pops up over the alarm page. It still appears if the page cannot open, or if you leave the page while the alarm rings.
- The alarm page no longer flashes white before it opens.

### Removed
- The transparent widgets (use Clock instead).
- Colours taken from the wallpaper, home search, swipe actions on alarms, the one-tap backup alarm, and drag to reorder groups (now Move up and Move down in the group's menu).

## [1.4.1] - 2026-12-23

### Added
- The home screen offers the permission that lets alarms sound in Total silence once an alarm is set. "Not now" hides the offer for good. If Android denies access, it explains how to allow restricted settings.
- A warning appears on the home screen while Do Not Disturb is muting alarms and Klok is not allowed to ring through it.

### Changed
- Weather scenes: rugged far mountains softened by haze, a natural star field where only the brightest stars shimmer, and the real Moon from NASA lunar maps with the correct phase.

### Fixed
- Clouds were almost black at dusk, and dusk skies were too violet.
- The back gesture shrank the page instead of using the same transition as the back button.
- Reliability said "All checks passing" even when alarms would make no sound in Total silence.
- The settings banner counted minor issues as critical permissions.

## [1.4.0] - 2026-12-23

### Added
- **Photorealistic weather, rebuilt from scratch.** The ringing backdrop is now a small 3D renderer (OpenGL ES 3) instead of flat 2D shaders:
  - Volumetric clouds, sunbeams, fog banks, stars, moon phase and lightning over a mountain forest.
  - Rain, snow and hail are simulated particle by particle: drop sizes and fall speeds follow measured rainfall, and gusts and turbulence push each one individually.
  - Drops on the glass refract the scene, stick, run, merge and leave trails.
  - The sky is lit by the real position of the sun and moon at the chosen city, so an alarm at dawn shows that dawn.
- New conditions: partly cloudy, overcast, drizzle, sleet, and hail in storms. Wind, cloud cover and light/moderate/heavy intensity change the scene.
- **Preview scenes** in Settings shows every weather, strength and time of day.
- **Missed alarm** notification when an alarm rings unattended or comes due while the phone is off.
- **Total silence** in Settings > Reliability: with "Display over other apps" allowed, alarms also sound in Do Not Disturb modes that mute alarms.

### Changed
- Snooze and Dismiss are translucent over live weather.
- The ringing screen no longer shows a group pill for alarms without a group of their own.

### Fixed
- Snoozing or dismissing an alarm after a restart but before first unlock was forgotten on unlock: the snooze never rang, and one-time alarms came back the next day.
- An alarm that came due while the phone was restarting was dropped. It now rings if the phone is back within 30 minutes.
- The backdrop could show weather, and day or night, from many hours earlier. It now uses the forecast for the hour the alarm rings and refreshes while ringing.
- Weather and the chosen dismiss method were ignored before first unlock.
- Shifting a group past midnight kept the old weekday.

## [1.3.0] - 2026-12-22

### Added
- **Full resizable Material 3 Glance widget suite (5 widgets):**
  - **Next Alarm (Card & Transparent):** Shows the next upcoming alarm across all groups and quick alarms with optional cached weather, 1-tap toggle, and Skip rest across `2x1`, `4x1`, and `4x2` sizes.
  - **Configurable Single Group (Card & Transparent):** Includes a Material 3 group picker (`GroupWidgetConfigActivity`, reconfigurable) with big ON/OFF and Skip rest buttons; resizing vertically (`4x3` / `4x4`) reveals the live list of alarms in that group.
  - **All Groups Dashboard:** Scrollable Material 3 widget listing every alarm group with individual 1-tap ON/OFF switches directly on the home screen.

### Fixed
- **Coarse location hang & spinner lock:** Replaced sequential passive provider waits with an instant fresh-cache check plus a 6-second parallel active-provider race (`FUSED`, `NETWORK`, `GPS` only), guaranteed `finally` spinner reset, and structured feedback (`PermissionDenied`, `LocationDisabled` with direct Location Settings shortcut, `FixUnavailable`).
- **Dark-mode white flash on navigation:** Matched native `windowBackground` (`values/themes.xml`, `values-night/themes.xml`, and runtime `ColorDrawable`) and wrapped `NavHost` in a matching `Surface` with smooth overlapping transitions so navigating back from Settings never flashes white.
- **Hardened OTA Markdown release notes:** Normalized CRLF (`\r\n`) GitHub release bodies and added support for `#`..`####` headings, `__bold__`, `*italic*`, and `[label](url)` links so zero raw markdown syntax appears in the Update dialog.

## [1.2.0] - 2026-12-22

### Added
- **Free open-source weather providers & coarse location:** Choose between Open-Meteo (global auto), Meteo-France AROME 1.5km (via Open-Meteo), MET Norway, and Bright Sky DWD (Central Europe, with automatic Open-Meteo fallback). Supports one-tap "Use current location" using city-level `ACCESS_COARSE_LOCATION` and Android `LocationManager` + `Geocoder` with zero Play Services, plus 350ms debounced city search in a fixed-height sheet.
- **Formatted Markdown release notes:** The built-in OTA Update dialog now renders Markdown headings, bullet lists, bold text, and inline monospace code cleanly with no raw syntax markers.
- **1-tap direct alarm time editing:** Tapping an alarm's time digits opens the alarm drawer with the time picker immediately expanded.

### Changed
- **Official Material 3 color-role & Pixel Clock UI alignment:** Moved the Next-Alarm Hero card to `surfaceContainerHigh` with `primaryContainer` medallion, `secondaryContainer` group pill, and `tertiaryContainer` weather pill; restored stock Material 3 `primary`/`onPrimary` switches; fixed monochrome Pixel FAB contrast with an `80.dp` Medium `+` FAB; matched Android 17 Pixel Clock's expanding swipe-to-delete pill, capsule Undo Snackbar, morphing day-of-week circle/square selectors, segmented `surfaceContainerHigh` alarm sheet tiles, compact pill Delete/Save footer, and collapsing `LargeTopAppBar` Settings header; and restored the `Dynamic color` toggle in Settings.
- **Realistic GPU AGSL weather backdrop:** Upgraded the ringing screen weather backdrop to 7 Skia AGSL `RuntimeShader` scenes with Beer-Lambert volumetric cumulus lighting, Rayleigh sky gradients, ACES filmic tone mapping, 1-LSB OLED dithering, refractive rain droplets on glass, 3-branch fractal lightning, 6-depth bokeh snow, rolling fog, precision readability scrim, and reduced-motion/Canvas fallback support.
- **CI Android 17 emulator runner:** Replaced hardcoded `android-37` emulator action with self-contained decimal SDK discovery (`android-37.*`) for reliable API 37 smoke tests.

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
