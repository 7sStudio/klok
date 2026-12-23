#!/usr/bin/env bash
# Everything CI checks that needs no emulator, in one go and side by side: unit tests, lint, release APK.
# Takes about two minutes from scratch, seconds when little has changed.
#
# usage: scripts/check.sh [more gradle arguments]
set -euo pipefail
cd "$(dirname "$0")/.."
exec ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --continue "$@"
