#!/usr/bin/env bash
# Blocks until the X.Y pin PR leaves the open state, then prints the final stores_status.sh line.
# Meant for a background Bash call: the merge waits for a human review and can take hours.
# Exit 0 — merged; exit 1 — closed without merging, or the PR is missing.
# Usage: wait_pr_merge.sh <X.Y> [interval-seconds]
set -uo pipefail

VERSION="$1"; INTERVAL="${2:-60}"
SCRIPTS="$(cd "$(dirname "$0")" && pwd)"

while true; do
    # A transient API error must not end the wait: retry on the next tick.
    if status=$(bash "$SCRIPTS/stores_status.sh" "$VERSION" 2>/dev/null); then
        case "$status" in
            pr-open\ *) ;;
            pr-closed\ *|pr-absent) echo "$status"; exit 1 ;;
            *) echo "$status"; exit 0 ;;
        esac
    fi
    sleep "$INTERVAL"
done
