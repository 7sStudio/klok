#!/usr/bin/env bash
# Boots an Android 17 emulator while another job of the same workflow run still builds the release APK,
# then signs that APK with a throwaway key and tries it.
#
# Needs GH_TOKEN with read access to actions, and the variables GitHub sets for every step.
set -euo pipefail
cd "$(dirname "$0")/.."

ARTIFACT=klok-release-unsigned
BUILD_JOB="Release APK"

# ---- the emulator

CMDLINE_BIN="$ANDROID_HOME/cmdline-tools/latest/bin"
if [ ! -x "$CMDLINE_BIN/sdkmanager" ]; then
  CMDLINE_BIN="$(dirname "$(find "$ANDROID_HOME/cmdline-tools" -name sdkmanager -type f | sort -V | tail -1)")"
fi
yes | "$CMDLINE_BIN/sdkmanager" --licenses >/dev/null || true
SDK_LIST="$("$CMDLINE_BIN/sdkmanager" --list 2>/dev/null | awk '{print $1}' || true)"
IMAGE=""
for kind in 'google_apis(_ps16k)?' 'google_apis_playstore(_ps16k)?' '[^;]*'; do
  IMAGE="$(grep -E "^system-images;android-37(\.[0-9]+)?;${kind};x86_64$" <<< "$SDK_LIST" | sort -V | tail -1 || true)"
  [ -n "$IMAGE" ] && break
done
if [ -z "$IMAGE" ]; then
  echo "::error::No Android 17 x86_64 system image found in sdkmanager --list"
  grep 'system-images;android-37' <<< "$SDK_LIST" || true
  exit 1
fi
echo "Selected Android 17 system image: $IMAGE"
"$CMDLINE_BIN/sdkmanager" "platform-tools" "emulator" "$IMAGE" >/dev/null

export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo "no" | "$CMDLINE_BIN/avdmanager" create avd --force -n klok_ci -k "$IMAGE"
test -f "$ANDROID_AVD_HOME/klok_ci.ini"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
adb start-server

EMU_PID=""
cleanup() {
  [ -n "$EMU_PID" ] || return 0
  # Without a GPU the emulator can stay busy drawing the landscape and never quit by itself.
  # The machine is thrown away after this anyway.
  pkill -KILL -P "$EMU_PID" >/dev/null 2>&1 || true
  kill -KILL "$EMU_PID" >/dev/null 2>&1 || true
  pkill -KILL -f qemu-system >/dev/null 2>&1 || true
}
trap cleanup EXIT

emulator -avd klok_ci \
  -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -camera-back none \
  > emulator.log 2>&1 &
EMU_PID=$!

# ---- the APK, as soon as the other job has it

echo "Waiting for the job \"$BUILD_JOB\""
FOUND=0
for _ in $(seq 1 180); do
  if gh run download "$GITHUB_RUN_ID" -R "$GITHUB_REPOSITORY" -n "$ARTIFACT" -D smoke 2>/dev/null; then
    FOUND=1
    break
  fi
  RESULT="$(gh api "repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/attempts/$GITHUB_RUN_ATTEMPT/jobs" \
    --jq ".jobs[] | select(.name == \"$BUILD_JOB\") | .conclusion // empty" 2>/dev/null || true)"
  case "$RESULT" in
    failure | cancelled | timed_out | skipped)
      echo "::error::There is no APK to try: the job \"$BUILD_JOB\" ended with $RESULT"
      exit 1
      ;;
  esac
  sleep 5
done
if [ "$FOUND" -ne 1 ]; then
  echo "::error::No release APK after 15 minutes"
  exit 1
fi

BUILD_TOOLS="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"
keytool -genkeypair -noprompt -storetype PKCS12 -keystore smoke/smoke.keystore -alias smoke \
  -keyalg RSA -keysize 2048 -validity 2 -dname "CN=Klok Smoke, O=7sStudio" \
  -storepass smoketest -keypass smoketest
"$BUILD_TOOLS/zipalign" -p -f 4 "smoke/$ARTIFACT.apk" smoke/aligned.apk
"$BUILD_TOOLS/apksigner" sign --ks smoke/smoke.keystore --ks-pass pass:smoketest \
  --ks-key-alias smoke --key-pass pass:smoketest --out klok-release-smoke.apk smoke/aligned.apk
"$BUILD_TOOLS/apksigner" verify klok-release-smoke.apk

# ---- both ready?

echo "Waiting for Android 17 emulator boot..."
BOOTED=0
for _ in $(seq 1 300); do
  if ! kill -0 "$EMU_PID" 2>/dev/null; then
    echo "::error::Emulator exited prematurely"
    tail -n 80 emulator.log || true
    exit 1
  fi
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
    BOOTED=1
    break
  fi
  sleep 1
done
if [ "$BOOTED" -ne 1 ]; then
  echo "::error::Emulator timed out waiting for sys.boot_completed=1"
  tail -n 80 emulator.log || true
  exit 1
fi

adb shell input keyevent 82 || true
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global "$scale" 0 || true
done

bash scripts/release-smoke-test.sh
