---
name: navigation-graph
description: Refresh the app's navigation/dependency graph from live code and rebuild the interactive visualization. Scans features/domain Gradle project dependencies, every FeatureEntry (root-stack screen) with its factory binding, every navigation call, @DeepLinkKey bindings and feature-internal Route types, regenerates .claude/docs/navigation-graph.md (preserving the intro and the curated config), then renders .claude/docs/module-connectivity.html (Area / Module / Screens views with team overlays). Use when the user asks to update/regenerate/refresh the navigation graph, screen map, deep link table, module connectivity diagram or module-connectivity.html, after adding/removing FeatureEntry screens, deep links or feature/domain modules, or to add/recolor a team. Triggers: "update the navigation graph", "regenerate module-connectivity.html", "refresh the screen map", "rebuild the module connectivity diagram", "add a team to the graph".
allowed-tools: Bash, Read, Edit, Grep, Glob
---

Refresh and rebuild the app's connectivity visualization. The data flows **code → doc → HTML**:

```
features/domain/data build.gradle.kts deps        ─┐
FeatureEntry types + @ClassKey factory bindings    │
push/replaceCurrent/replaceAll/popTo calls         ├─▶ build_graph.py ─▶ .claude/docs/navigation-graph.md
@DeepLinkKey bindings                              │                       │ (tables + data + curated config)
sealed Route types inside features                ─┘                       ▼
                                                              render_html.py ─▶ .claude/docs/module-connectivity.html
```

How navigation itself works (entries, factories, `Router`, deep links) is in `.claude/rules/navigation.md`.

`navigation-graph.md` holds a short hand-written intro above `<!-- NAVGRAPH:BEGIN -->`, which is never touched.
Everything between `<!-- NAVGRAPH:BEGIN -->` and `<!-- NAVGRAPH:END -->` is generated:
- **tables** — root-stack entries with their factories, navigation calls by feature with call sites, deep link keys
  with the handler and the entries it opens, feature-internal routes. Overwritten every run.
- an **editable CONFIG json block** — functional groups (label/color/grid anchor), the group of each screen, and
  teams (name, colour, CODEOWNERS handle). Preserved across refreshes (human edits win).
- **auto data blocks** — `areaGraph`, `moduleGraph`, `screensGraph`, `screensMeta`, and `teams` (each team's modules
  and screens, resolved from `.github/CODEOWNERS`). Overwritten every run.

## To refresh after a code change (the common case)

Run both scripts from anywhere in the repo (they locate the root via `settings.gradle.kts`). The scan walks the whole
tree — expect ~10–20s.

```bash
python3 .claude/skills/navigation-graph/scripts/build_graph.py
python3 .claude/skills/navigation-graph/scripts/render_html.py
```

Then report to the user: the printed counts, **any `⚠` warnings**, and that `.claude/docs/module-connectivity.html`
is a self-contained file they can open in a browser.

**`⚠ NEW screen …`:** an entry was added but isn't classified, so it went to group `misc`. Set its
`screenGroups[<id>]` in the CONFIG block of `.claude/docs/navigation-graph.md` (pick the group by where the screen
lives and who opens it), then re-run both scripts. Screen ids are the Kotlin reference: `SwapFeatureEntry` for a plain
entry, `OnrampFeatureEntry.Buy` for a variant of a sealed one. Screens no longer in code are listed as stale and are
harmless; delete them from CONFIG when convenient.

**`⚠ entry '…' has no @ClassKey factory binding`:** the screen can't be opened. Bind its factory — see
`.claude/rules/navigation.md`.

## To change grouping, colors, or teams

Edit the **CONFIG** json block inside `.claude/docs/navigation-graph.md` (between `<!-- NAVGRAPH:config:BEGIN -->` and
`:END`), then run `render_html.py` (no need to re-scan code unless code changed):
- **`groups`** — add/rename a functional group or change its `color` / `label` / grid `anchor` (`x`,`y` are 0–1
  fractions of the canvas).
- **`screenGroups`** — reassign a screen.
- **`teams`** — `{ "id", "name", "color", "codeowner" }`, where `codeowner` is the team handle used in
  `.github/CODEOWNERS` (e.g. `"@tangem-developments/android-grow-team"`). This sets only the team's name and colour.
  **Which modules and screens a team owns comes from CODEOWNERS, not from CONFIG.** `build_graph.py` resolves every
  graph module and area against it (last matching rule wins; the `*` catch-all is skipped, so an unclaimed module stays
  unowned), assigns each screen to the owners of the module that declares it, and writes the result to the auto
  `teams` block. To move a module to another team, change CODEOWNERS and re-run both scripts.
  `⚠ CODEOWNERS team … has no team in CONFIG` means a handle owns graph modules but has no team here: add one.

## What gets extracted (and what's inferred)

- **Dependency edges** (Area/Module): only project (`projects.*`) deps among `features/*`, `domain/*` and `data/*` —
  external libraries excluded. Area view merges each area's `api`/`impl`/`models`. A module outside those three
  directories is shown only if `EXTRA_LAYERS` in `build_graph.py` lists it with the layer it acts as (today
  `:grow:datasource` as `data`).
- **Screens**: every production type whose supertypes include `FeatureEntry`; a sealed one contributes each direct
  variant. The owner is the feature area of the declaring module; the factory is the `@ClassKey` binding.
- **Screen edges** (Screens): the **target** is exact — an entry referenced in the arguments of a `push` /
  `replaceCurrent` / `replaceAll` / `popTo` call, qualified (`OnrampFeatureEntry.Buy`) or through an import of the
  variant. The **source** is the calling feature collapsed to its main screen (eponymous if one exists, else the most
  referenced), so intra-feature hops are merged. Calls from shared UI / the app root attach to a synthetic **App
  shell** node. Calls through a variable (`router.push(route)`) are not seen.
- **Deep links**: `@DeepLinkKey` arguments, resolving `const val` strings and their `$NAME` templates in the declaring
  file. *Opens* lists every entry the handler's file references, not only the ones it pushes.

## Files

```
.claude/skills/navigation-graph/
  SKILL.md
  assets/template.html        # parameterized HTML (8 inject points: 4 data blocks + teams + group colors/labels/anchors)
  assets/config.seed.json     # initial curation; used only when the doc has no CONFIG block yet
  scripts/build_graph.py      # code  -> navigation-graph.md (managed region)
  scripts/render_html.py      # navigation-graph.md -> module-connectivity.html
```

Outputs live in `.claude/docs/`. The scripts are idempotent — re-running never duplicates the managed region. Do not
hand-edit the generated tables or data blocks; edit CONFIG instead. After regenerating, sanity-check the HTML by
extracting its `<script>` and running `node --check` if Node is available.