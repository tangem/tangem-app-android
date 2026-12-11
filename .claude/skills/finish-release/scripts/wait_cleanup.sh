#!/usr/bin/env bash
# Blocks until the X.Y toggle cleanup reaches a terminal state, then prints the final cleanup_status.sh line.
# Meant for a background Bash call: the cleanup run takes up to 4h and the PR merge waits for a human review.
# Exit 0 — pr-merged; exit 1 — pr-closed, run-failed, dispatch-failed, skipped, or no cleanup run appeared
# within 15 minutes of the finish.
# Usage: wait_cleanup.sh <X.Y> [interval-seconds]
set -uo pipefail

VERSION="$1"; INTERVAL="${2:-60}"
SCRIPTS="$(cd "$(dirname "$0")" && pwd)"
absent_since=""

while true; do
    # A transient API error must not end the wait: retry on the next tick.
    if status=$(bash "$SCRIPTS/cleanup_status.sh" "$VERSION" 2>/dev/null); then
        case "$status" in
            pr-merged\ *) echo "$status"; exit 0 ;;
            pr-closed\ *|run-failed\ *|dispatch-failed\ *|skipped\ *|finish-absent) echo "$status"; exit 1 ;;
            run-absent)
                absent_since="${absent_since:-$(date +%s)}"
                if (( $(date +%s) - absent_since > 900 )); then echo "$status"; exit 1; fi ;;
            *) absent_since="" ;;
        esac
    fi
    sleep "$INTERVAL"
done
