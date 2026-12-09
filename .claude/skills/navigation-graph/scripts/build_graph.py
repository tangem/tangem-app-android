#!/usr/bin/env python3
"""
build_graph.py — scan the live codebase and regenerate the managed region of
.claude/docs/navigation-graph.md (the source of truth for module-connectivity.html).

What it extracts from code:
  - features/domain/data Gradle project dependencies -> area graph + module graph
  - every `FeatureEntry` type (a screen of the root stack), its variants and the factory bound to it
  - `push` / `replaceCurrent` / `replaceAll` / `popTo` calls with an entry -> screen navigation graph
  - `@DeepLinkKey` bindings -> deep link table
  - sealed `Route` types inside features -> feature-internal routes

What it preserves:
  - the hand-written text ABOVE the <!-- NAVGRAPH:BEGIN --> marker
  - the curated CONFIG block (groups / teams) inside the managed region

Run from anywhere inside the repo:  python3 build_graph.py
Then render the HTML:               python3 render_html.py
"""
import os, re, json, sys
from collections import defaultdict

def find_root(start):
    d = os.path.abspath(start)
    while d != os.path.dirname(d):
        if os.path.exists(os.path.join(d, "settings.gradle.kts")):
            return d
        d = os.path.dirname(d)
    sys.exit("ERROR: could not locate repo root (settings.gradle.kts not found).")

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
ROOT = find_root(os.getcwd())
SKILL = os.path.dirname(SCRIPT_DIR)
DOCS = os.path.join(ROOT, ".claude", "docs")
MD = os.path.join(DOCS, "navigation-graph.md")
SEED = os.path.join(SKILL, "assets", "config.seed.json")

BEGIN = "<!-- NAVGRAPH:BEGIN — managed by the navigation-graph skill. Edit only the CONFIG json; the rest is generated from code. -->"
END = "<!-- NAVGRAPH:END -->"
SKIP_DIRS = ('/build/', '/.git', '/.gradle', '/.claude/')

def block(text, key):
    """Return the JSON string inside the <!-- NAVGRAPH:key:BEGIN/END --> markers, or None."""
    m = re.search(r"<!-- NAVGRAPH:%s:BEGIN -->\s*```json\s*(.*?)\s*```\s*<!-- NAVGRAPH:%s:END -->"
                  % (re.escape(key), re.escape(key)), text, re.S)
    return m.group(1) if m else None

def wrap(key, payload):
    return f"<!-- NAVGRAPH:{key}:BEGIN -->\n```json\n{payload}\n```\n<!-- NAVGRAPH:{key}:END -->"

def rel(path): return os.path.relpath(path, ROOT)

# ---------------------------------------------------------------- gradle dependency scan
def camel_to_kebab(s): return re.sub(r'(?<!^)(?=[A-Z])', '-', s).lower()
def accessor_to_path(acc): return ':' + ':'.join(camel_to_kebab(p) for p in acc.split('.'))
def dir_to_path(d): return ':' + rel(d).replace(os.sep, ':')

PROJ_RE = re.compile(r'(api|implementation|testImplementation|androidTestImplementation|'
                     r'compileOnly|kapt|ksp|debugImplementation)\s*\(\s*projects\.([A-Za-z0-9_.]+)\s*\)')

def scan_modules():
    modules = {}
    edges = []
    for dp, _, fns in os.walk(ROOT):
        if any(s in dp + '/' for s in SKIP_DIRS): continue
        if 'build.gradle.kts' not in fns: continue
        if dp == ROOT: continue
        modules[dir_to_path(dp)] = dp
    for path, dp in modules.items():
        txt = open(os.path.join(dp, 'build.gradle.kts'), encoding='utf-8', errors='ignore').read()
        for m in PROJ_RE.finditer(txt):
            edges.append((path, accessor_to_path(m.group(2)), m.group(1)))
    return modules, edges

SCOPED_LAYERS = ('features', 'domain', 'data')
# Modules outside features/domain/data that the graph still shows, with the layer they act as. The template knows
# only the three layers, so an extra module borrows one and keeps its full path as id and label.
EXTRA_LAYERS = {':grow:datasource': 'data'}
def is_scoped(m): return m in EXTRA_LAYERS or any(m.startswith(':' + layer) for layer in SCOPED_LAYERS)
def area_of(m):
    if m in EXTRA_LAYERS: return m[1:]
    p = m.split(':')[1:]
    return f"{p[0]}:{p[1]}" if len(p) > 1 and p[0] in SCOPED_LAYERS else None
def area_layer(a): return EXTRA_LAYERS.get(':' + a) or a.split(':')[0]
def area_label(a): return a if ':' + a in EXTRA_LAYERS else a.split(':')[1]
def module_layer(m): return EXTRA_LAYERS.get(m) or m.split(':')[1]
def module_label(m): return m[1:] if m in EXTRA_LAYERS else ':'.join(m.split(':')[2:])

def build_area_graph(modules, edges):
    agg = defaultdict(lambda: {"w": 0, "api": False})
    for s, d, c in edges:
        if not (is_scoped(s) and is_scoped(d)): continue
        sa, da = area_of(s), area_of(d)
        if not sa or not da or sa == da: continue
        agg[(sa, da)]["w"] += 1
        if c == 'api': agg[(sa, da)]["api"] = True
    indeg, outdeg = defaultdict(int), defaultdict(int)
    for (s, d) in agg: outdeg[s] += 1; indeg[d] += 1
    nodes = sorted({n for e in agg for n in e})
    N = [[n, area_label(n), area_layer(n), indeg[n], outdeg[n]] for n in nodes]
    E = [[s, d, v["w"], 1 if v["api"] else 0] for (s, d), v in agg.items()]
    return {"n": N, "e": E}

def build_module_graph(modules, edges):
    agg = defaultdict(lambda: {"w": 0, "api": False})
    for s, d, c in edges:
        if not (is_scoped(s) and is_scoped(d)) or s == d: continue
        agg[(s, d)]["w"] += 1
        if c == 'api': agg[(s, d)]["api"] = True
    indeg, outdeg = defaultdict(int), defaultdict(int)
    for (s, d) in agg: outdeg[s] += 1; indeg[d] += 1
    conn = {n for e in agg for n in e}
    N = [[m, module_label(m), module_layer(m), indeg[m], outdeg[m]] for m in sorted(conn)]
    E = [[s, d, v["w"], 1 if v["api"] else 0] for (s, d), v in agg.items()]
    return {"n": N, "e": E}

# ---------------------------------------------------------------- team ownership (.github/CODEOWNERS)
CODEOWNERS = os.path.join(ROOT, ".github", "CODEOWNERS")

def read_codeowners(warns):
    """[(pattern, owners)] in file order. Only `/dir/` and `/file` patterns are understood; the `*` catch-all is
    skipped on purpose, so a module nobody claims stays unowned instead of falling to the default team."""
    rules = []
    if not os.path.exists(CODEOWNERS):
        warns.append(f"{rel(CODEOWNERS)} not found — no team overlay")
        return rules
    for n, line in enumerate(open(CODEOWNERS, encoding='utf-8'), 1):
        line = line.split('#', 1)[0].strip()
        if not line: continue
        pattern, *owners = line.split()
        if pattern == '*': continue
        if not pattern.startswith('/') or any(c in pattern for c in '*?['):
            # a glob outside the scanned directories (e.g. /core/res/…/strings.xml) can't change the overlay
            literal = re.split(r'[*?\[]', pattern, 1)[0].lstrip('/')
            if is_scoped(':' + literal.replace('/', ':')) or not literal:
                warns.append(f"CODEOWNERS:{n} pattern '{pattern}' is not a /path — ignored by the team overlay")
            continue
        rules.append((pattern, owners))
    return rules

def owners_of(path, rules):
    """Owners of a repo-relative directory like `features/feed/earn/impl`: the last matching rule wins, and a rule
    without owners (e.g. `/domain/models/`) leaves the path unowned."""
    target = '/' + path.strip('/') + '/'
    found = []
    for pattern, owners in rules:
        prefix = pattern if pattern.endswith('/') else pattern + '/'
        if target.startswith(prefix): found = owners
    return found

def build_teams(cfg, rules, modules, area_g, screen_meta, warns):
    """Team overlay generated from CODEOWNERS: each CONFIG team names its `codeowner` handle; its roots are every
    graph module and area that handle owns, its screens every entry declared in one of those modules."""
    handle_of = {t['codeowner']: t['id'] for t in cfg['teams'] if t.get('codeowner')}
    roots = defaultdict(set)
    unmapped = defaultdict(int)

    def claim(node_id):
        for h in owners_of(node_id.replace(':', '/'), rules):
            if h in handle_of: roots[handle_of[h]].add(node_id)
            elif h.startswith('@tangem-developments/'): unmapped[h] += 1

    for m in modules:
        if is_scoped(m): claim(m[1:])
    for a, *_ in area_g['n']: claim(a)

    screens = defaultdict(list)
    for s, meta in screen_meta.items():
        for team, rs in roots.items():
            if meta['module'] in rs: screens[team].append(s)

    for h, count in sorted(unmapped.items()):
        warns.append(f"CODEOWNERS team {h} owns {count} graph node(s) but has no team in CONFIG")
    return [{"id": t['id'], "name": t['name'], "color": t['color'],
             "roots": sorted(roots[t['id']]), "screens": sorted(screens[t['id']])} for t in cfg['teams']]

# ---------------------------------------------------------------- kotlin sources
def kotlin_sources():
    """(path, text) of every production Kotlin file."""
    out = []
    for dp, _, fns in os.walk(ROOT):
        if any(s in dp + '/' for s in SKIP_DIRS): continue
        if '/src/main/' not in dp + '/': continue
        for fn in fns:
            if fn.endswith('.kt'):
                fp = os.path.join(dp, fn)
                out.append((fp, open(fp, encoding='utf-8', errors='ignore').read()))
    return out

def module_of(fp):
    """Gradle path of the module that holds a source file, e.g. `features:hot-wallet:api`."""
    parts = rel(fp).split(os.sep)
    return ':'.join(parts[:parts.index('src')]) if 'src' in parts else parts[0]

def area(fp):
    """Feature area of a file: `features:onramp`, `store:features:card-settings`, `app`, …"""
    mod = module_of(fp).split(':')
    while mod and mod[-1] in ('api', 'impl'): mod.pop()
    return ':'.join(mod)

def strip_parens(s):
    """Drop the contents of balanced (...) and <...> so constructor parameters and type bounds don't look like
    supertypes."""
    out, depth = [], 0
    for c in s:
        if c in '(<': depth += 1; continue
        if c in ')>': depth -= 1; continue
        if depth == 0: out.append(c)
    return ''.join(out)

def headers(text, indent):
    """(name, kind, supertypes, start offset) of class-like declarations at the given indentation."""
    pat = re.compile(r'^%s(?:(?:internal|public|private|data|sealed|abstract|open|enum) )*(interface|class|object) (\w+)'
                     % (' ' * indent), re.M)
    res = []
    for m in pat.finditer(text):
        tail = text[m.end():m.end() + 2000]
        stop = re.search(r'\{|\n\s*\n|\n(?=\S)', strip_parens(tail))
        head = strip_parens(tail)[:stop.start() if stop else 200]
        sup = head.split(':', 1)[1] if ':' in head else ''
        res.append((m.group(2), m.group(0).strip(), sup, m.start()))
    return res

def supertype_names(sup): return set(re.findall(r'\b([A-Z]\w*)\b', sup))

def scan_sealed(sources, base):
    """Top-level types that implement `base`; sealed ones with their direct variants."""
    types = []
    for fp, txt in sources:
        if base not in txt: continue
        for name, decl, sup, start in headers(txt, 0):
            if name == base or base not in supertype_names(sup): continue
            sealed = 'sealed' in decl
            variants = [n for n, _, s, _ in headers(txt, 4) if name in supertype_names(s)] if sealed else []
            line = txt.count('\n', 0, start) + 1
            types.append({"type": name, "variants": variants, "file": rel(fp), "line": line,
                          "module": module_of(fp), "area": area(fp)})
    return types

# ---------------------------------------------------------------- entries, factories, references
def scan_factories(sources):
    """`@ClassKey(X::class)` bound to a FeatureComponentFactory -> factory class name."""
    pat = re.compile(r'@ClassKey\((\w+)::class\)\s*fun \w+\(\w+: (\w+)\): FeatureComponentFactory')
    return {m.group(1): m.group(2) for _, txt in sources for m in pat.finditer(txt)}

def short(screen_id):
    return screen_id.replace('FeatureEntry', '') if screen_id != 'InitialRoute' else 'Initial'

def entry_screens(entries):
    """Screen ids: `Type` for a plain entry, `Type.Variant` for each variant of a sealed one."""
    screens = {}
    for e in entries:
        ids = [f"{e['type']}.{v}" for v in e['variants']] or [e['type']]
        for s in ids: screens[s] = e
    return screens

NAV_RE = re.compile(r'\b(push|replaceCurrent|replaceAll|popTo)\s*\(')

def call_args(txt, open_paren):
    depth, i = 0, open_paren
    while i < len(txt):
        if txt[i] == '(': depth += 1
        elif txt[i] == ')':
            depth -= 1
            if depth == 0: return txt[open_paren + 1:i]
        i += 1
    return txt[open_paren + 1:]

def refs_in(text, entries_by_type, imported_variants):
    """Screen ids referenced in a piece of code, in order of appearance."""
    found = []
    for m in re.finditer(r'\b([A-Z]\w*)(?:\.([A-Z]\w*))?\b', text):
        t, v = m.group(1), m.group(2)
        e = entries_by_type.get(t)
        if e:
            if e['variants']:
                if v in e['variants']: found.append(f"{t}.{v}")
            else:
                found.append(t)
        elif t in imported_variants and not v:
            found.append(imported_variants[t])
    return found

def scan_navigation(sources, entries):
    by_type = {e['type']: e for e in entries}
    decl_files = {e['file'] for e in entries}
    usage = defaultdict(lambda: defaultdict(int))
    calls = []
    for fp, txt in sources:
        if rel(fp) in decl_files: continue
        if not any(t in txt for t in by_type): continue
        imported = {}
        for m in re.finditer(r'^import [\w.]*\.(\w+)\.(\w+)$', txt, re.M):
            e = by_type.get(m.group(1))
            if e and m.group(2) in e['variants']: imported[m.group(2)] = f"{m.group(1)}.{m.group(2)}"
        a = area(fp)
        for s in refs_in(txt, by_type, imported): usage[s][a] += 1
        for m in NAV_RE.finditer(txt):
            targets = refs_in(call_args(txt, m.end() - 1), by_type, imported)
            line = txt.count('\n', 0, m.start()) + 1
            for t in dict.fromkeys(targets):
                calls.append({"area": a, "target": t, "method": m.group(1), "at": f"{rel(fp)}:{line}"})
    return usage, calls

# ---------------------------------------------------------------- deep links
def scan_deeplinks(sources, entries):
    consts = {}
    for fp, txt in sources:
        local = {m.group(1): m.group(2) for m in re.finditer(r'const val (\w+) =\s*"([^"]*)"', txt)}
        expand = lambda v: re.sub(r'\$\{?(\w+)\}?', lambda r: local.get(r.group(1), r.group(0)), v)
        owners = [n for n, *_ in headers(txt, 0)]
        for name, value in local.items():
            for o in owners: consts[(o, name)] = expand(expand(value))
    handler_files = {}
    for fp, txt in sources:
        for n, *_ in headers(txt, 0): handler_files.setdefault(n, (fp, txt))
    by_type = {e['type']: e for e in entries}
    links = []
    pat = re.compile(r'@DeepLinkKey\(([^)]*)\)\s*fun \w+\(\w+: (\w+)\)')
    for fp, txt in sources:
        for m in pat.finditer(txt):
            arg, handler = m.group(1).strip(), m.group(2)
            if arg.startswith('"'):
                key = arg.strip('"')
            else:
                owner, _, name = arg.rpartition('.')
                key = consts.get((owner, name), arg)
            hfp, htxt = handler_files.get(handler, (fp, ''))
            opens = sorted(set(refs_in(htxt, by_type, {})))
            links.append({"key": key, "handler": handler, "module": module_of(hfp), "opens": opens})
    return sorted(links, key=lambda l: l['key'])

# ---------------------------------------------------------------- generated prose
def md_entries(entries, factories):
    rows = ["| Entry | Variants | Declared in | Factory |", "|---|---|---|---|"]
    for e in sorted(entries, key=lambda e: e['type']):
        variants = ', '.join(f"`{v}`" for v in e['variants']) or '—'
        factory = f"`{factories[e['type']]}`" if e['type'] in factories else '—'
        rows.append(f"| `{e['type']}` | {variants} | `{e['file']}:{e['line']}` | {factory} |")
    return "\n".join(rows)

def md_edges(calls):
    by_area = defaultdict(list)
    for c in calls: by_area[c['area']].append(c)
    out = []
    for a in sorted(by_area):
        out.append(f"### {a}\n\n| Target | Method | Call site |\n|---|---|---|")
        for c in sorted(by_area[a], key=lambda c: (c['target'], c['method'], c['at'])):
            out.append(f"| `{c['target']}` | {c['method']} | `{c['at']}` |")
        out.append("")
    return "\n".join(out)

def md_deeplinks(links):
    rows = ["| Key | Handler | Module | Opens |", "|---|---|---|---|"]
    for l in links:
        opens = ', '.join(f"`{o}`" for o in l['opens']) or '—'
        rows.append(f"| `{l['key']}` | `{l['handler']}` | `{l['module']}` | {opens} |")
    return "\n".join(rows)

def md_inner(routes):
    rows = ["| Route | Screens | Declared in |", "|---|---|---|"]
    for r in sorted(routes, key=lambda r: (r['area'], r['type'])):
        variants = ', '.join(f"`{v}`" for v in r['variants']) or '—'
        rows.append(f"| `{r['type']}` | {variants} | `{r['file']}:{r['line']}` |")
    return "\n".join(rows)

# ---------------------------------------------------------------- screen graph
def build_screen_graph(screens, usage, calls, cfg, factories):
    total = {s: sum(usage[s].values()) for s in screens}
    sg = cfg["screenGroups"]
    owned = defaultdict(list)
    for s, e in screens.items(): owned[e['area']].append(s)
    def fnorm(a): return a.split(':')[-1].replace('-', '').lower()
    def main_of(a, ss):
        epon = [s for s in ss if short(s).split('.')[0].lower() == fnorm(a)]
        return min(epon) if epon else max(ss, key=lambda x: (total[x], x))  # deterministic tie-break
    main = {a: main_of(a, ss) for a, ss in owned.items()}
    APPSHELL = 'AppShell'
    edge = defaultdict(int)
    for c in calls:
        src = main.get(c['area'], APPSHELL)
        if src == c['target']: continue
        edge[(src, c['target'])] += 1
    use_shell = any(s == APPSHELL for s, _ in edge)
    indeg, outdeg = defaultdict(int), defaultdict(int)
    for (s, t) in edge: outdeg[s] += 1; indeg[t] += 1
    N = [[s, short(s), sg.get(s, cfg["defaultGroup"]), indeg[s], outdeg[s]] for s in sorted(screens)]
    if use_shell: N.append([APPSHELL, 'App shell', 'shell', indeg[APPSHELL], outdeg[APPSHELL]])
    E = [[s, t, w, 0] for (s, t), w in edge.items()]
    meta = {}
    for s, e in sorted(screens.items()):
        meta[s] = {"module": e['module'], "factory": factories.get(e['type'], ''), "owner": e['area'],
                   "group": sg.get(s, cfg["defaultGroup"]), "total": total[s],
                   "refs": sorted(usage[s].items(), key=lambda kv: -kv[1])}
    return {"n": N, "e": E}, meta

# ---------------------------------------------------------------- main
def main():
    old = open(MD, encoding='utf-8').read() if os.path.exists(MD) else ""

    # config: prefer the one already in the doc (human edits win), else seed
    cfg_str = block(old, "config")
    cfg = json.loads(cfg_str) if cfg_str else json.load(open(SEED))

    modules, dep_edges = scan_modules()
    area_g = build_area_graph(modules, dep_edges)
    mod_g = build_module_graph(modules, dep_edges)

    sources = kotlin_sources()
    entries = scan_sealed(sources, 'FeatureEntry')
    if not entries: sys.exit("ERROR: no FeatureEntry types found — is this the right repo?")
    factories = scan_factories(sources)
    screens = entry_screens(entries)
    usage, calls = scan_navigation(sources, entries)
    links = scan_deeplinks(sources, entries)
    inner = [r for r in scan_sealed(sources, 'Route') if r['variants']]

    warns = []
    for s in sorted(screens):
        if s not in cfg["screenGroups"]:
            cfg["screenGroups"][s] = cfg["defaultGroup"]
            warns.append(f"NEW screen '{s}': group defaulted to '{cfg['defaultGroup']}' — set it in CONFIG")
    for e in entries:
        if e['type'] not in factories and e['type'] != 'InitialRoute':  # the splash has no screen, so no factory
            warns.append(f"entry '{e['type']}' has no @ClassKey factory binding")
    stale = [s for s in cfg["screenGroups"] if s not in screens]

    screen_g, screen_meta = build_screen_graph(screens, usage, calls, cfg, factories)
    teams = build_teams(cfg, read_codeowners(warns), modules, area_g, screen_meta, warns)
    inv_area = sum(1 for s, t, w, a in area_g["e"] if t.startswith('features:') and not s.startswith('features:'))

    cj = lambda o: json.dumps(o, separators=(',', ':'))
    summary = (
        f"_Auto-generated from code by the `navigation-graph` skill. Edit only the CONFIG block below._\n\n"
        f"- **Root-stack screens:** {len(screens)} from {len(entries)} `FeatureEntry` types · "
        f"{len(calls)} navigation calls · {len(links)} deep link keys\n"
        f"- **Area graph:** {len(area_g['n'])} feature/domain/data areas · {len(area_g['e'])} dependency edges · {inv_area} inverted (domain/data→features)\n"
        f"- **Module graph:** {len(mod_g['n'])} modules · {len(mod_g['e'])} edges\n"
        f"- **Teams (from `.github/CODEOWNERS`):** "
        + " · ".join(f"{t['name']} {len(t['roots'])} nodes / {len(t['screens'])} screens" for t in teams) + "\n"
    )
    if warns: summary += "\n**Action needed:**\n" + "\n".join(f"- {w}" for w in warns) + "\n"
    if stale: summary += f"\n_Config has {len(stale)} screen(s) no longer in code (kept, harmless): {', '.join(stale)}_\n"

    managed = "\n\n".join([
        BEGIN,
        "## Summary (generated)\n\n" + summary,
        "## 1. Root-stack entries\n\nEvery `FeatureEntry` type and the factory bound to it with `@ClassKey`. "
        "A sealed entry is one binding for all its variants.\n\n" + md_entries(entries, factories),
        "## 2. Navigation calls\n\n`push` / `replaceCurrent` / `replaceAll` / `popTo` calls with an entry, "
        "grouped by the calling feature.\n\n" + md_edges(calls),
        "## 3. Deep links\n\n`@DeepLinkKey` bindings; *Opens* lists the entries the handler references.\n\n"
        + md_deeplinks(links),
        "## 4. Feature-internal routes\n\nSealed `Route` types of features' own `childStack`s.\n\n" + md_inner(inner),
        "## 5. Connectivity data\n\n### Curated config (editable — preserved across refreshes)\n\n"
        + wrap("config", json.dumps(cfg, indent=2)),
        "### Graph data (auto — overwritten every refresh; do not hand-edit)\n\n" +
        wrap("areaGraph", cj(area_g)) + "\n\n" + wrap("moduleGraph", cj(mod_g)) + "\n\n" +
        wrap("screensGraph", cj(screen_g)) + "\n\n" + wrap("screensMeta", cj(screen_meta)) + "\n\n" +
        wrap("teams", cj(teams)),
        END,
    ])

    if BEGIN in old and END in old:
        head = old[:old.index(BEGIN)].rstrip() + "\n\n"
        tail = old[old.index(END) + len(END):]
        new = head + managed + tail
    elif old.strip():
        new = old.rstrip() + "\n\n" + managed + "\n"
    else:
        new = "# Navigation Graph\n\n" + managed + "\n"

    os.makedirs(DOCS, exist_ok=True)
    open(MD, "w", encoding='utf-8').write(new)
    print(f"✓ updated {rel(MD)}")
    print(f"  screens={len(screens)} entries={len(entries)} calls={len(calls)} deeplinks={len(links)} "
          f"inner-routes={len(inner)} | areas={len(area_g['n'])}/{len(area_g['e'])} | "
          f"modules={len(mod_g['n'])}/{len(mod_g['e'])}")
    for w in warns: print("  ⚠ " + w)
    print("Next: python3 " + os.path.join(SCRIPT_DIR, "render_html.py"))

if __name__ == "__main__":
    main()
