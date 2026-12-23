#!/usr/bin/env bash
# Runs Gradle, and tries again when a server refused or dropped a download.
#
# usage: scripts/gradle-retry.sh <gradle arguments>
#
# Maven Central limits how much one address may download, and GitHub's machines share theirs with
# strangers. Only such failures are repeated, after a pause; a failing test or build stops at once.
set -uo pipefail
cd "$(dirname "$0")/.."

log=$(mktemp)
trap 'rm -f "$log"' EXIT
for pause in ${GRADLE_RETRY_PAUSES:-60 180 300} last; do
  ./gradlew "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0
  if [ "$pause" = last ] ||
    ! grep -qE "Received status code (429|5[0-9][0-9]) from server|Could not (GET|HEAD) 'https?://|Could not download |(Read|Connect|Connection) timed out|Connection reset" "$log"; then
    exit "$status"
  fi
  echo "::warning::A download failed; trying again in $pause seconds"
  sleep "$pause"
done
