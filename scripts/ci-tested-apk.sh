#!/usr/bin/env bash
# Fetches the release APK that CI built for a commit, once CI has passed. Waits while it is still running.
#
# usage: scripts/ci-tested-apk.sh <commit> <artifact>
#
# Needs GH_TOKEN with read access to actions. Leaves <artifact>.apk in the current directory.
set -euo pipefail

commit=$1
artifact=$2
repo=${GITHUB_REPOSITORY:-$(gh repo view --json nameWithOwner --jq .nameWithOwner)}

last=""
for _ in $(seq 1 240); do
  # Only runs for pushes: those of pull requests test a merge that nobody has made yet.
  read -r id status conclusion < <(gh api \
    "repos/$repo/actions/workflows/ci.yml/runs?head_sha=$commit&event=push&per_page=1" \
    --jq '.workflow_runs[0] | "\(.id // "none") \(.status // "missing") \(.conclusion // "-")"' 2>/dev/null \
    || echo "none unreachable -")
  if [ "$status" = completed ]; then
    if [ "$conclusion" != success ]; then
      echo "::error::CI ended with $conclusion for $commit: https://github.com/$repo/actions/runs/$id"
      exit 1
    fi
    gh run download "$id" -R "$repo" -n "$artifact" -D .
    test -s "$artifact.apk"
    echo "Got $artifact.apk from https://github.com/$repo/actions/runs/$id"
    exit 0
  fi
  [ "$status" = "$last" ] || echo "CI for ${commit:0:7}: $status"
  last=$status
  sleep 10
done
echo "::error::CI has not finished for $commit after 40 minutes. Was the commit pushed to main?"
exit 1
