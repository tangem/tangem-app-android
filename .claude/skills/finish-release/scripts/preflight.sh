#!/usr/bin/env bash
# Checks that releases/X.Y exists and is fully merged into develop in every release repo.
# Usage: preflight.sh <X.Y>
# Exit 0 — clean; exit 1 — blockers found (printed); exit 2 — usage/env error.
set -euo pipefail

VERSION="${1:-}"
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+$ ]]; then
    echo "Usage: preflight.sh <X.Y> (got '$VERSION')" >&2
    exit 2
fi

ORG="tangem-developments"
REPOS=(tangem-sdk-android blockchain-sdk-kotlin tangem-app-android)
BLOCKERS=0

for repo in "${REPOS[@]}"; do
    echo "== $repo"
    branch="releases/$VERSION"

    if ! gh api "repos/$ORG/$repo/branches/$branch" --silent 2>/dev/null; then
        gh api "repos/$ORG/$repo" --silent
        echo "  BLOCKER $branch does not exist (run /prepare-release $VERSION first)"
        BLOCKERS=$((BLOCKERS + 1))
        continue
    fi

    ahead=$(gh api "repos/$ORG/$repo/compare/develop...$branch" --jq '.ahead_by')
    if [[ "$ahead" -gt 0 ]]; then
        sync_pr=$(gh pr list -R "$ORG/$repo" --state open --base develop --limit 100 \
            --json headRefName,url \
            --jq '[.[] | select(.headRefName == "merge/'"$branch"'_to_develop" or .headRefName == "'"$branch"'")] | first | .url // empty')
        echo "  BLOCKER $branch has $ahead commit(s) not merged into develop${sync_pr:+ — merge $sync_pr first}"
        BLOCKERS=$((BLOCKERS + 1))
    else
        echo "  OK $branch is fully merged into develop"
    fi
done

if [[ "$BLOCKERS" -gt 0 ]]; then
    echo "RESULT: $BLOCKERS blocker(s)"
    exit 1
fi
echo "RESULT: clean"
