#!/usr/bin/env bash
# Puts the startup profile inside the APK, where Android looks for it while installing.
#
# usage: scripts/embed-profile.sh <unsigned.apk> <app.dm>
#
# Android compiles an app during installation only if it has a profile at hand. App stores deliver one next to
# the APK (the .dm file); an APK from GitHub has none, runs uncompiled on its first day and is compiled some
# night later. ART also accepts a profile at assets/art-profile/baseline.prof, in the format of the .dm file.
# Run this before aligning and signing: it changes the APK.
set -euo pipefail

apk=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
dm=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

mkdir -p "$work/assets/art-profile"
unzip -p "$dm" primary.prof > "$work/assets/art-profile/baseline.prof"
[ -s "$work/assets/art-profile/baseline.prof" ] || { echo "No profile in $dm" >&2; exit 1; }
(cd "$work" && zip -q -X -0 "$apk" assets/art-profile/baseline.prof)
echo "Embedded $(wc -c < "$work/assets/art-profile/baseline.prof" | tr -d ' ') bytes of profile in $(basename "$apk")"
