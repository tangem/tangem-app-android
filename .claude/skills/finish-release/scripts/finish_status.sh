#!/usr/bin/env bash
# Prints the state of "[RM] Finish release" for X.Y in a repo, one line:
#   absent            — no finish run on releases/X.Y → dispatch
#   running <run-id>  — a finish run is queued/waiting/in progress → wait for it, don't dispatch
#   done <run-id>     — the latest finish run succeeded (every job success or skipped)
#   partial <run-id>  — the latest finish run completed, but a job failed (e.g. Jira release, APK publish)
# Usage: finish_status.sh <owner/repo> <X.Y>
set -euo pipefail

REPO="$1"; VERSION="$2"
WORKFLOW="finish_release.yml"
BRANCH="releases/$VERSION"

runs=$(gh run list -R "$REPO" --workflow "$WORKFLOW" --branch "$BRANCH" -L 20 \
    --json databaseId,status,conclusion,createdAt --jq 'sort_by(.createdAt)')

active=$(jq -r '[.[] | select(.status != "completed")] | first | .databaseId // empty' <<<"$runs")
if [[ -n "$active" ]]; then
    echo "running $active"
    exit 0
fi

last=$(jq -r 'last // empty | .databaseId // empty' <<<"$runs")
if [[ -z "$last" ]]; then
    echo "absent"
    exit 0
fi

failed=$(gh run view "$last" -R "$REPO" --json jobs \
    --jq '[.jobs[] | select(.conclusion != "success" and .conclusion != "skipped")] | length')
if [[ "$failed" -gt 0 ]]; then
    echo "partial $last"
else
    echo "done $last"
fi
