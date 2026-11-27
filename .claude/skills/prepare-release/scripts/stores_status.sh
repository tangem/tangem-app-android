#!/usr/bin/env bash
# Prints the state of the X.Y pin PR and of the store build that follows its merge, one line:
#   pr-absent            — no PR tech/X.Y_enable_toggles_sdk → releases/X.Y (Phase 6 not done)
#   pr-open <url>        — the PR is not merged yet → wait for the merge
#   pr-closed <url>      — the PR was closed without merging → stop
#   stale <run-id>       — the PR is merged, no store build started since, but one started before the
#                          merge is still active (dispatch.sh would reuse it) → wait for it, recheck
#   absent               — the PR is merged and no store build started since → dispatch
#   running <run-id>     — a store build started after the merge is in progress → reuse it
#   done <run-id>        — a store build started after the merge succeeded
#   failed <run-id>      — the latest store build started after the merge failed
# Usage: stores_status.sh <X.Y>
set -euo pipefail

VERSION="$1"
REPO="tangem-developments/tangem-app-android"
WORKFLOW="publish_stores.yml"
HEAD_BRANCH="tech/${VERSION}_enable_toggles_sdk"

pr=$(gh pr list -R "$REPO" --head "$HEAD_BRANCH" --base "releases/$VERSION" --state all -L 1 \
    --json url,state,mergedAt --jq 'first // empty | "\(.state) \(.url) \(.mergedAt // "")"')
if [[ -z "$pr" ]]; then
    echo "pr-absent"
    exit 0
fi

read -r state url merged_at <<<"$pr"
case "$state" in
    OPEN) echo "pr-open $url"; exit 0 ;;
    CLOSED) echo "pr-closed $url"; exit 0 ;;
esac

run=$(gh run list -R "$REPO" --workflow "$WORKFLOW" --branch "releases/$VERSION" -L 20 \
    --json databaseId,status,conclusion,createdAt \
    --jq "[.[] | select(.createdAt >= \"$merged_at\")] | sort_by(.createdAt) | last // empty
          | \"\(.databaseId) \(.status) \(.conclusion)\"")
if [[ -z "$run" ]]; then
    stale=$(gh run list -R "$REPO" --workflow "$WORKFLOW" --branch "releases/$VERSION" -L 20 \
        --json databaseId,status --jq '[.[] | select(.status != "completed")] | first | .databaseId // empty')
    if [[ -n "$stale" ]]; then
        echo "stale $stale"
    else
        echo "absent"
    fi
    exit 0
fi

read -r run_id run_status conclusion <<<"$run"
if [[ "$run_status" != "completed" ]]; then
    echo "running $run_id"
elif [[ "$conclusion" == "success" ]]; then
    echo "done $run_id"
else
    echo "failed $run_id"
fi
