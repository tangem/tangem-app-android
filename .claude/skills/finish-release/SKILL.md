---
name: finish-release
description: Finish a regular X.Y release end to end — checks that releases/X.Y is merged back into develop in tangem-sdk-android, blockchain-sdk-kotlin and the app (stops if not), runs "[RM] Finish release" in both SDK repos and then in the app repo with the store build's version code (release tag, PR to master, Jira version released, APK published to GitHub releases), then follows the feature-toggle cleanup the app's finish starts on develop until its tech/cleanup-toggles-X.Y PR is merged. Use when the user asks to "finish the release", "зафинишь релиз", "закрой релиз X.Y", "/finish-release 6.11".
allowed-tools: Read, Bash, AskUserQuestion, Monitor, TaskStop
argument-hint: <X.Y> [--version-code N]
---

Finish release `X.Y` across the Card SDK, Blockchain SDK and the app, then follow the toggle cleanup
that the app's finish starts on develop until its PR is merged.

Every step that dispatches a workflow is **outward-facing** (tags the release, opens PRs to master,
releases the Jira version, publishes the APK to GitHub releases and the public S3 storage). Run them
only after the confirmation gate in Phase 2.

## Constants

| | Repo (`tangem-developments/…`) | Finish | Inputs |
|---|---|---|---|
| Card SDK | `tangem-sdk-android` | `finish_release.yml` | none |
| Blockchain SDK | `blockchain-sdk-kotlin` | `finish_release.yml` | none |
| App | `tangem-app-android` | `finish_release.yml` | `version_code=<N>` |

- Finish workflows are dispatched on `releases/X.Y`. All three call the shared
  `tangem-developments/actions` `finish-release.yml`: tag `release/X.Y.0`, PR
  `merge/releases/X.Y_to_master` → `master` (auto-merge), and, when a newer `releases/*` branch
  already exists, PR `merge/releases/X.Y_to_releases/<next>`. The app's finish also releases the Jira
  versions `AND X.Y.0` / `CRASHAND X.Y.0`, publishes the APK with the given `version_code` to GitHub
  releases (job in the `Production` environment — it waits for an approval and pings the approvers in
  Slack), and finally dispatches `cleanup_feature_toggles.yml` on `develop`.
- The app's finish refuses a release that develop does not contain yet (`Check release is merged to
  develop`); the SDK finishes don't check, so the preflight checks all three.
- `cleanup_feature_toggles.yml` runs the `cleanup-feature-toggles` skill headless (self-hosted
  runner, up to 4h) and opens `tech/cleanup-toggles-X.Y` → `develop`, merged by humans through the
  merge queue. It skips without a PR when an earlier `tech/cleanup-toggles-*` PR is still open or no
  toggle `<= X.Y` is left on develop.
- `version_code` of the store build is `<run number of the publish_stores.yml run> + INITIAL_VERSION_CODE`
  (constant in `publish_stores.yml`); `version_code.sh` resolves it from the latest successful store
  build on `releases/X.Y`.
- Hotfixes (`X.Y.Z`) are out of scope: they ship no toggles and have no cleanup to follow.
- Scripts: `.claude/skills/finish-release/scripts/` (`SCRIPTS` below). Run them from the repo root:
  `preflight.sh`, `finish_status.sh`, `version_code.sh`, `dispatch.sh`, `cleanup_status.sh`,
  `wait_cleanup.sh`, `sync_prs.sh`.
- **Bash calls share no shell variables.** Carry run ids, versions and codes between calls as literal
  values in the next command — never `$RUN_ID` set in an earlier call.
- Every skip/resume decision comes from the real state the status scripts report (active runs, job
  results, PR state) — never from a tag or branch merely existing.

## Phase 0 — Parse arguments

- First argument: version. Must match `^[0-9]+\.[0-9]+$`; otherwise stop and say why.
- Optional `--version-code N` (integer): overrides the resolved store build version code. Use it only
  when the user gives it; otherwise the code comes from `version_code.sh`.
- `gh auth status` must show the `workflow` scope; otherwise stop and suggest
  `! gh auth refresh -s workflow`.

## Phase 1 — Preflight (stop on any blocker)

```bash
bash SCRIPTS/preflight.sh X.Y
```

For each of the three repos it checks that `releases/X.Y` exists and has no commits that aren't in
`develop` (`compare develop...releases/X.Y` → `ahead_by == 0`). **Exit 1 → stop.** Show the blocker
lines (repo, the open `merge/releases/X.Y_to_develop` PR link when there is one) and tell the user the
release must be merged into develop first. Do not dispatch anything.

Then collect the state:

```bash
bash SCRIPTS/finish_status.sh tangem-developments/<repo> X.Y     # for all three repos
bash SCRIPTS/version_code.sh X.Y                                 # app only, unless --version-code given
bash SCRIPTS/cleanup_status.sh X.Y
```

`version_code.sh` prints `<code> <run-id> <run-number> <created-at> <head-sha>` of the latest successful
store build on `releases/X.Y` (the base constant is read at that build's commit); a non-zero exit means there is no successful store build → stop (the release
was never built, or the build is still running). Several store builds on the branch are normal
(rebuilds after fixes): the latest successful one is the build in the stores.

## Phase 2 — Confirm

Show one plan and ask with `AskUserQuestion` (Proceed / Cancel):

- version `X.Y`;
- per repo: the `finish_status.sh` state and what will happen (`absent` → dispatch, `running` → wait,
  `done` → skip, `partial` → rerun failed jobs);
- the app's `version_code`, with the store build run it comes from (link, run number, start time) —
  or "given by the user";
- what the finishes create: tags `release/X.Y.0`, PRs to `master`, PRs to the next release branch if
  one exists, Jira versions released, APK published to GitHub releases;
- the cleanup: `cleanup_feature_toggles.yml` on develop → PR `tech/cleanup-toggles-X.Y` → `develop`,
  which this skill follows until it is merged.

Nothing below runs without "Proceed".

## Phase 3 — Finish both SDKs (in parallel)

For each SDK repo, by `finish_status.sh` state:

| State | Action |
|---|---|
| `absent` | `bash SCRIPTS/dispatch.sh tangem-developments/<repo> finish_release.yml releases/X.Y` → prints the run id |
| `running <id>` | don't dispatch — wait for `<id>` |
| `done <id>` | nothing to do |
| `partial <id>` | show `gh run view <id> -R … --json jobs --jq '.jobs[] \| "\(.name): \(.conclusion)"'` and ask (Rerun failed jobs / Stop); on rerun `gh run rerun <id> -R … --failed`, then wait for it |

`dispatch.sh` refuses to start a second run while one is active on the same ref and returns that
run's id instead.

Print each run's URL (`https://github.com/tangem-developments/<repo>/actions/runs/<id>`). Wait for all
of them with **one background Bash call** (`run_in_background: true`), literal ids filled in:

```bash
gh run watch <id1> -R tangem-developments/tangem-sdk-android --exit-status --interval 15 > /dev/null; e1=$?
gh run watch <id2> -R tangem-developments/blockchain-sdk-kotlin --exit-status --interval 15 > /dev/null; e2=$?
echo "card=$e1 blockchain=$e2"; exit $((e1 | e2))
```

A failed run → `finish_status.sh` reports `partial`: act as in the table (show failed jobs, offer
rerun). Afterwards `finish_status.sh` must report `done` for both repos; anything else → stop.

## Phase 4 — Finish the app

`bash SCRIPTS/finish_status.sh tangem-developments/tangem-app-android X.Y`, then act as in Phase 3
(`absent` → `bash SCRIPTS/dispatch.sh tangem-developments/tangem-app-android finish_release.yml releases/X.Y version_code=<N>`
with the literal code from Phase 1; `running` → wait). Wait in the background with `gh run watch`.

The `Publish APK to GitHub releases` job runs in the `Production` environment: the run sits in
`waiting` until someone approves it in the Actions UI (the approvers get a Slack ping). If it waits
for more than a few minutes, tell the user it needs approval (link) and keep waiting.

`partial <id>` here usually means a Jira job (`Finish Jira release (AND/CRASHAND)`) or the APK
publish failed while the tag and PRs were created. Show which jobs failed and ask the user (Rerun
failed jobs / Stop). Never report success while the status is `partial`. The `Start feature toggles
cleanup` job is the last one: if it failed, `cleanup_status.sh` reports `dispatch-failed` — rerunning
the failed jobs dispatches the cleanup.

## Phase 5 — Follow the toggle cleanup

`bash SCRIPTS/cleanup_status.sh X.Y`:

| State | Action |
|---|---|
| `pr-merged <url>` | done → Phase 6 |
| `pr-open <url>` | the PR waits for review / the merge queue → wait (below) |
| `pr-closed <url>` | closed without merging → stop and report; the toggles are not cleaned up |
| `run-absent` / `run-running <id>` | the cleanup run is starting / in progress (resolve + headless skill, up to 4h) → wait (below). A run counts for `X.Y` only when its resolve job's log names `releases/X.Y`: cleanup runs of all releases share the `develop` ref |
| `run-failed <id>` | stop, show `gh run view <id> -R tangem-developments/tangem-app-android --log-failed \| tail -40`; the Slack alert went to the Android dev channel. It can be redone by hand: `cleanup_feature_toggles.yml` on `develop` with `release_branch=releases/X.Y` |
| `skipped <id>` | the run opened no PR → show the run's summary (`gh run view <id> -R … --json jobs` and the link): either an earlier `tech/cleanup-toggles-*` PR is still open (report its link; the `X.Y` toggles are picked up by the next release's cleanup) or no toggle `<= X.Y` is left on develop |
| `dispatch-failed <id>` | the latest finish run's dispatch job did not succeed (that run may have failed earlier) → Phase 4 rerun of its failed jobs |
| `finish-absent` | Phase 4 not done → stop |

Tell the user the cleanup run takes up to a few hours and the PR then waits for review, and wait
with **one background Bash call** (`run_in_background: true`):

```bash
bash SCRIPTS/wait_cleanup.sh X.Y 60
```

It exits 0 with `pr-merged <url>`, or 1 with the terminal line (`pr-closed`, `run-failed`,
`dispatch-failed`, `skipped`, or `run-absent` when no cleanup run appeared within 15 minutes of
the finish). Act on that line as in the table.

## Phase 6 — Report

A short summary:
- per repo: the final `finish_status.sh` state (`done` only) with the run link, and the output of
  `bash SCRIPTS/sync_prs.sh tangem-developments/<repo> X.Y` (the `release/X.Y.0` tag, the PR to
  `master` and its state, the PR to the next release branch if any);
- the app's `version_code` and the GitHub release;
- the cleanup PR link and its merge.

The PRs to `master` are auto-merged once their checks pass; an open one is reported, not waited for.

## Rules

- Never dispatch a workflow before the Phase 2 confirmation; never push to `releases/X.Y`, `master`
  or `develop` directly.
- A failed or blocked step stops the skill; rerunning it with the same arguments resumes from the
  state the status scripts report (active runs are awaited, not duplicated; a finished repo is skipped).
- Never poll with `sleep` loops in the foreground — wait with `gh run watch` (runs) or
  `wait_cleanup.sh` (the cleanup) in a background Bash call.