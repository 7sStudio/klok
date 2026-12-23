#!/usr/bin/env bash
# Builds the signed release app and installs it the way people get it: compiled and ready, data kept.
# A plain "adb install" leaves it uncompiled, and everything feels slower than it is.
#
# usage: scripts/install.sh   (needs keystore.properties, see README, and one device or emulator)
set -euo pipefail
cd "$(dirname "$0")/.."

PKG=com.sevenstudio.klok
OUT=app/build/outputs/apk/release
BUILD_TOOLS="$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/* | sort -V | tail -1)"
prop() { sed -n "s/^$1=//p" keystore.properties; }

./gradlew :app:assembleRelease -q
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp "$OUT/app-release.apk" "$work/klok.apk"
scripts/embed-profile.sh "$work/klok.apk" "$(ls "$OUT"/baselineProfiles/0/*.dm)"
"$BUILD_TOOLS/zipalign" -p -f 4 "$work/klok.apk" "$work/aligned.apk"
STORE_PASS="$(prop storePassword)" KEY_PASS="$(prop keyPassword)" "$BUILD_TOOLS/apksigner" sign \
  --ks "$(prop storeFile)" --ks-key-alias "$(prop keyAlias)" --ks-pass env:STORE_PASS --key-pass env:KEY_PASS \
  --out "$work/signed.apk" "$work/aligned.apk" 2>/dev/null
adb install --no-incremental -r "$work/signed.apk"
adb shell dumpsys package dexopt | grep -A 3 "\[$PKG\]" | grep -o "status=[a-z-]*" | head -1
