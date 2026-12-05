#!/usr/bin/env bash
# Resolves the version code of the X.Y store build: the latest successful "[Publish] to stores" run on
# releases/X.Y, whose version code is <run number> + INITIAL_VERSION_CODE. The constant is read from
# publish_stores.yml at the commit that run built, so a later change of the base on the branch cannot
# produce a code that was never built.
# Prints: <version-code> <run-id> <run-number> <created-at> <head-sha>
# Usage: version_code.sh <X.Y>
set -euo pipefail

VERSION="$1"
REPO="tangem-developments/tangem-app-android"
BRANCH="releases/$VERSION"

run=$(gh run list -R "$REPO" --workflow publish_stores.yml --branch "$BRANCH" -L 30 \
    --json databaseId,number,status,conclusion,createdAt,headSha \
    --jq '[.[] | select(.status == "completed" and .conclusion == "success")] | sort_by(.createdAt) | last // empty
          | "\(.databaseId) \(.number) \(.createdAt) \(.headSha)"')
if [[ -z "$run" ]]; then
    echo "No successful store build on $BRANCH" >&2
    exit 1
fi
read -r run_id number created sha <<<"$run"

base=$(gh api -H "Accept: application/vnd.github.raw" \
    "repos/$REPO/contents/.github/workflows/publish_stores.yml?ref=$sha" \
    | grep -oE 'INITIAL_VERSION_CODE: *[0-9]+' | grep -oE '[0-9]+$' | head -1)
if [[ -z "$base" ]]; then
    echo "INITIAL_VERSION_CODE not found in publish_stores.yml at $sha (store build $run_id)" >&2
    exit 1
fi

echo "$((number + base)) $run_id $number $created $sha"
