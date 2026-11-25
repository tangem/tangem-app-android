---
name: update-review-tiers
description: Headless monthly upkeep of the review tier map `.github/review-tiers.yml` — audits the map against the code as it is now (critical signing/key code outside T0 paths, new modules, new sensitive SDK APIs, rules that match nothing, tier split of last month's PRs), applies only the safe, tier-raising edits and opens a `tech/review_tiers_update_<date>` PR to develop with the rest listed for a human. Runs on CI without prompts; runnable locally with `--dry-run`. Use for "update the tier map", "обнови карту tier'ов", "аудит review-tiers", "проверь карту tier'ов".
allowed-tools: Read, Grep, Glob, Bash, Edit
argument-hint: [--since-days 30] [--dry-run] [--run-url <url>]
---

Keep `.github/review-tiers.yml` in step with the code: the code changes every day, the map does not.

**CRITICAL: this skill runs on CI. NEVER ask questions.** When unsure, do not edit: list the item for a
human. The map decides how many approvals a PR needs, so a wrong edit costs more than a missed one.

**OUTPUT DISCIPLINE:** stay silent while working. The final message is the only output. Its first line is
exactly `REVIEW_TIERS_OUTCOME=<pr-opened|dry-run|skipped-open-pr|nothing-to-change|failed>` and its second
line is `REVIEW_TIERS_HUMAN=<n>`, the number of items left for a human. Both are plain text: no code
fence, no backticks, no bold. Then the report (see Phase 5).

## Constants

- **Arguments** (from `$ARGUMENTS` or the prompt): `--since-days <n>` (default 30), `--dry-run`,
  `--run-url <url>` (PR footer only).
- **State dir `<W>`**: run `echo "${TMPDIR:-/tmp}/review-tiers"` once and use the printed path literally.
- **Branch**: `tech/review_tiers_update_<YYYY-MM-DD>` (UTC) off `origin/develop`; `_2`, `_3` if taken.
- **Commit subject = PR title**: `Update review tier map`. No body, no trailers, no Jira key, no mention of
  Claude or AI in commit or PR text.
- **Editable file**: `.github/review-tiers.yml` only.
- **Python**: the scripts need PyYAML. If `python3 -c "import yaml"` fails, run
  `python3 -m pip install --quiet --user pyyaml==6.0.3`.

## What the map is

Read the header of `.github/review-tiers.yml` first: rules are first-match per file, max per PR, and
`content_rules` raise any Kotlin file that uses a signing / sending / key API to T0 whatever its path. Order
of `rules` matters: exceptions (`**/src/test/**`, `features/**/ui/**`) sit above the T0 rules they carve out of.

## Phase 0: Preflight

Any failure → `REVIEW_TIERS_OUTCOME=failed` plus one `**Reason:**` line. Stop.

```bash
rm -rf <W> && mkdir -p <W>
test -z "$(git status --porcelain --untracked-files=no)" && echo CLEAN_TREE || echo DIRTY_TREE
git fetch --no-tags origin develop && git checkout --detach origin/develop && echo ON_DEVELOP
python3 -c "import yaml" && echo YAML_OK
gh auth status >/dev/null 2>&1 && echo GH_OK          # live run only
gh pr list --state open --limit 100 --json headRefName,url \
  --jq '[.[] | select(.headRefName | startswith("tech/review_tiers_update_"))][0].url // "NO_OPEN_PR"'
```

Needs `CLEAN_TREE`, `ON_DEVELOP`, `YAML_OK`, and `GH_OK` unless `--dry-run`. An open update PR →
`REVIEW_TIERS_OUTCOME=skipped-open-pr` with its URL. Stop.

## Phase 1: Audit

```bash
cd .github/scripts && python3 -m unittest test_review_tier_content && cd ../..
PYTHONPATH=.github/scripts python3 .github/scripts/review_tier_audit.py --since-days <n> --json <W>/before.json > <W>/before.md
```

Tests must pass (else `failed`). Read `<W>/before.md`; `<W>/before.json` has the same data.

## Phase 2: Decide

Go through the sections in this order. For each item either make one of the **allowed edits** or put it on
the **human list** with one line of why. Look at the code (`Read`, `Grep`) before deciding; never decide on a
name alone.

### Allowed edits — nothing else

1. **Add an API to `content_rules.apis`** — for an entry of "SDK imports that look sensitive" whose class
   signs, sends a transaction, derives or exports keys, or reads/creates/purges a seed, mnemonic or master
   secret. Check the SDK class's role by its usages: a command, task, signer or sender qualifies; a model,
   result, enum, exception, path or style (`DerivationPath`, `MnemonicType`, `*Result`, `*Exception`)
   does not. One package per entry; alternatives only in the class name, e.g.
   `'com\.tangem\.operations\.masterSecret\.\w+'`. Never remove or narrow an entry.
2. **Add a T0 path rule** for a new module from "New modules" only when the whole module exists for keys,
   signing or money movement (a `domain/*` or `data/*` module whose critical files are its core, or an SDK
   wrapper under `libs/`). Add it to the matching region, below the exceptions and above
   "Explicit T1", in the same `- { glob: "…", tier: T0 }` style with a short comment. Feature modules
   (`features/**`) are never added as a whole: the content rules already cover their critical files.
3. **Refresh the simulation lines** of the header with `--update-header` (Phase 3). Do this only together
   with an edit from 1 or 2; numbers alone are not worth a PR.

### Never

- lower a tier, change or remove an existing glob, reorder rules, or touch `default_tier`, `diff_rules`,
  `di_calls`, `wrapper_depth` or `presentation_suffixes`;
- remove a rule that matches no file (it may be prepared for code that is coming, like `.claude/hooks`);
- edit any file but the map.

### Human list

Everything else, one line each, for example:

- critical code outside T0 paths, grouped by module: say whether it looks like it belongs in a T0 module or
  in the detekt allowlist (`ForbiddenMethodCall`, phase 3 of the plan);
- "New critical code in non-T0 paths" — the PR number and file; these are the cases a reviewer of that PR
  should have seen as T0;
- a new module you did not add as T0 but that holds critical code;
- rules that match no file;
- an API candidate you are unsure about.

## Phase 3: Edit and verify

Make the edits with the Edit tool. Then:

```bash
PYTHONPATH=.github/scripts python3 .github/scripts/review_tier_audit.py --since-days <n> --json <W>/after.json --update-header --compare <W>/before.json > <W>/after.md
cd .github/scripts && python3 -m unittest test_review_tier_content && cd ../..
git diff --name-only
```

Check, else revert the edits and end `failed`:
- only `.github/review-tiers.yml` changed;
- tests pass (the repo map's `content_rules` load);
- the audit did not exit with 3: no file that was T0 before (by path or by content) has lost it. Totals are
  not compared: a new T0 path turns the wrappers in it into gateways, so their callers leave the critical
  list and `critical_total` drops although nothing was lowered. Those callers are listed under "Now behind a
  T0 gateway" at the end of `after.md`: put them on the human list. New files in `critical_outside_t0` are
  expected after adding an API: they go to the human list too.

No edit from Phase 2 → `git checkout -- .github/review-tiers.yml`, outcome `nothing-to-change`, skip Phase 4.

## Phase 4: Commit and PR

```bash
git checkout -b <branch>
git add .github/review-tiers.yml
git commit -m "Update review tier map"
```

`--dry-run`: print the `git push` and `gh pr create` commands instead of running them, outcome `dry-run`.

Live:

```bash
git push -u origin <branch>
gh pr create --base develop --head <branch> --label deep --title "Update review tier map" --body-file <W>/body.md
```

`<W>/body.md`:

```
## What
<1–3 sentences, ≤ 500 characters: what was added to the map and why>

## For a human
<the human list, or "Nothing.">

## Tier split, last <n> days
<the "Tier split" table from after.md>

<run URL if given>
```

No Jira keys anywhere in the body.

## Phase 5: Final message

```
REVIEW_TIERS_OUTCOME=<outcome>
REVIEW_TIERS_HUMAN=<n>
PR: <url or "none">
Edits: <one line per edit, or "none">
For a human:
- <item>
```