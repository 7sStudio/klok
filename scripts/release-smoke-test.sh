#!/usr/bin/env bash
set -euo pipefail

APK="${1:-klok-release-smoke.apk}"
PKG="com.sevenstudio.klok"

# An incremental install, adb's default, skips the compiler.
adb install --no-incremental -r "$APK"
DEXOPT="$(adb shell dumpsys package dexopt | grep -A 3 "\[${PKG}\]" || true)"
if ! grep -q "status=speed-profile" <<< "$DEXOPT"; then
  echo "::error::Android did not compile ${PKG} while installing it"
  echo "$DEXOPT"
  exit 1
fi
adb logcat -c
adb shell am start -W -n "${PKG}/.MainActivity"
sleep 5

PID="$(adb shell pidof "$PKG" | tr -d '\r')"
if [ -z "$PID" ]; then
  echo "::error::${PKG} is not running after cold launch"
  adb logcat -d -s AndroidRuntime:E > release-smoke-logcat.txt
  cat release-smoke-logcat.txt
  exit 1
fi
echo "Running ${PKG} (PID ${PID})"

adb logcat -d -s AndroidRuntime:E > release-smoke-logcat.txt
if grep -q "FATAL EXCEPTION" release-smoke-logcat.txt; then
  cat release-smoke-logcat.txt
  exit 1
fi

adb shell dumpsys notification --noredact | grep -q "klok_updates_v1"
COMPONENTS="$(adb shell dumpsys package "$PKG")"
for component in \
  KlokTileService SkipTileService NapTileService NewAlarmTileService \
  KlokWidgetReceiver KlokMorningWidgetReceiver KlokRowWidgetReceiver KlokCellWidgetReceiver \
  KlokGroupWidgetReceiver KlokGroupPageWidgetReceiver KlokGroupRowWidgetReceiver KlokGroupCellWidgetReceiver \
  KlokAllGroupsWidgetReceiver KlokClockWidgetReceiver KlokNapWidgetReceiver \
  WidgetRefreshReceiver GroupWidgetConfigActivity EveningReceiver FaceDownWatchService; do
  if ! grep -q "$component" <<< "$COMPONENTS"; then
    echo "::error::$component is missing from the release APK"
    exit 1
  fi
done

echo "Release smoke test passed!"
