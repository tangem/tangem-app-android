#!/usr/bin/env bash
# Prints the state of the feature-toggle cleanup that the app's finish dispatches on develop, one line:
#   pr-merged <url>            — tech/cleanup-toggles-X.Y → develop is merged (terminal)
#   pr-open <url>              — the cleanup PR is open → wait for the merge
#   pr-closed <url>            — the cleanup PR was closed without merging → stop
#   finish-absent              — no completed app finish run on releases/X.Y yet
#   dispatch-failed <run-id>   — the latest finish run's "Start feature toggles cleanup" job did not succeed
#                                (the run itself may have failed earlier) → rerun its failed jobs
#   run-absent                 — the finish dispatched the cleanup, but no cleanup run for releases/X.Y is
#                                visible yet (also while its resolve job has not produced a log)
#   run-running <run-id>       — the cleanup run (resolve + headless skill, up to 4h) is in progress
#   run-failed <run-id>        — the cleanup run failed → show its log
#   skipped <run-id>           — the run succeeded without a PR: an earlier tech/cleanup-toggles-* PR is
#                                still open, or no toggle <= X.Y is left on develop
# Cleanup runs of every release share the develop ref, so a run counts for X.Y only when its resolve
# job's log shows `RELEASE_BRANCH: releases/X.Y` (the workflow_dispatch input is not in the runs API).
# Usage: cleanup_status.sh <X.Y>
set -euo pipefail

VERSION="$1"
REPO="tangem-developments/tangem-app-android"
HEAD_BRANCH="tech/cleanup-toggles-$VERSION"

pr=$(gh pr list -R "$REPO" --head "$HEAD_BRANCH" --base develop --state all -L 1 \
    --json url,state --jq 'first // empty | "\(.state) \(.url)"')
if [[ -n "$pr" ]]; then
    read -r state url <<<"$pr"
    case "$state" in
        MERGED) echo "pr-merged $url" ;;
        OPEN) echo "pr-open $url" ;;
        *) echo "pr-closed $url" ;;
    esac
    exit 0
fi

finish=$(gh run list -R "$REPO" --workflow finish_release.yml --branch "releases/$VERSION" -L 20 \
    --json databaseId,status,createdAt \
    --jq '[.[] | select(.status == "completed")] | sort_by(.createdAt) | last // empty
          | "\(.databaseId) \(.createdAt)"')
if [[ -z "$finish" ]]; then
    echo "finish-absent"
    exit 0
fi
read -r finish_id finished_at <<<"$finish"

dispatch=$(gh run view "$finish_id" -R "$REPO" --json jobs \
    --jq '[.jobs[] | select(.name == "Start feature toggles cleanup")] | first | .conclusion // "missing"')
if [[ "$dispatch" != "success" ]]; then
    echo "dispatch-failed $finish_id"
    exit 0
fi

belongs_to_release() {
    local run_id="$1" job_id
    job_id=$(gh api "repos/$REPO/actions/runs/$run_id/jobs" \
        --jq '[.jobs[] | select(.name == "Resolve toggles" and .status == "completed")] | first | .id // empty')
    [[ -n "$job_id" ]] || return 1
    gh api "repos/$REPO/actions/jobs/$job_id/logs" 2>/dev/null \
        | grep -qE "RELEASE_BRANCH: releases/${VERSION//./\\.}\$"
}

run=""
while read -r candidate; do
    [[ -n "$candidate" ]] || continue
    read -r run_id _ <<<"$candidate"
    if belongs_to_release "$run_id"; then
        run="$candidate"
        break
    fi
done < <(gh run list -R "$REPO" --workflow cleanup_feature_toggles.yml --branch develop -L 20 \
    --json databaseId,status,conclusion,createdAt \
    --jq "[.[] | select(.createdAt >= \"$finished_at\")] | sort_by(.createdAt) | reverse | .[]
          | \"\(.databaseId) \(.status) \(.conclusion)\"")

if [[ -z "$run" ]]; then
    echo "run-absent"
    exit 0
fi

read -r run_id run_status conclusion <<<"$run"
if [[ "$run_status" != "completed" ]]; then
    echo "run-running $run_id"
elif [[ "$conclusion" == "success" ]]; then
    echo "skipped $run_id"
else
    echo "run-failed $run_id"
fi
