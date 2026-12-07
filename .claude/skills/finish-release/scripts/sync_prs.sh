#!/usr/bin/env bash
# Lists the sync PRs of releases/X.Y in a repo (merge/releases/X.Y_to_<target>: develop, master, next release) and the release tag.
# Usage: sync_prs.sh <owner/repo> <X.Y>
set -euo pipefail

REPO="$1"; VERSION="$2"

gh pr list -R "$REPO" --state all -L 100 --search "head:merge/releases/$VERSION" \
    --json headRefName,baseRefName,state,url,autoMergeRequest \
    --jq '.[] | select(.headRefName | startswith("merge/releases/'"$VERSION"'_to_"))
          | "  \(.state)\(if .autoMergeRequest != null then " (auto-merge)" else "" end) \(.headRefName) -> \(.baseRefName): \(.url)"'

tag=$(gh api "repos/$REPO/git/matching-refs/tags/release/$VERSION" --jq '.[].ref' | sed 's#^refs/tags/##' | head -3 | paste -sd' ' -)
echo "  tag: ${tag:-none}"
