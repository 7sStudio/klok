#!/usr/bin/env bash
set -euo pipefail

APK="${1:-klok-release-smoke.apk}"
PKG="com.sevenstudio.klok"

adb install -r "$APK"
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
adb shell dumpsys package "$PKG" | grep -q "KlokTileService"
adb shell dumpsys package "$PKG" | grep -q "KlokWidgetReceiver"
adb shell dumpsys package "$PKG" | grep -q "KlokTransparentWidgetReceiver"
adb shell dumpsys package "$PKG" | grep -q "KlokGroupWidgetReceiver"
adb shell dumpsys package "$PKG" | grep -q "KlokGroupTransparentWidgetReceiver"
adb shell dumpsys package "$PKG" | grep -q "KlokAllGroupsWidgetReceiver"
adb shell dumpsys package "$PKG" | grep -q "GroupWidgetConfigActivity"

echo "Release smoke test passed!"
