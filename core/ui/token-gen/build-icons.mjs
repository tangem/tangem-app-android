import crypto from 'crypto';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { stripCr, compareCodeUnits } from './hash-util.mjs';

// ── Paths ──────────────────────────────────────────────────────────────────────
const __dirname = path.dirname(fileURLToPath(import.meta.url));
const dsTokensDir = path.join(__dirname, '..', 'ds-tokens');
const generatedDir = path.join(
  __dirname, '..', 'src', 'main', 'java', 'com', 'tangem', 'core', 'ui', 'res', 'generated',
);

// ── Build configs ────────────────────────────────────────────────────────────────
// Two families of SVG vectors are generated the same way, only differing by:
//  • source folder / output folder / package / namespace object
//  • tint handling: icons are single-color and tintable (the #0F0F0F placeholder is
//    rewritten to Color.Black so Icon(tint = …) can recolor them); illustrations
//    ("assets") keep their own colors verbatim, so they have no tint placeholder.

const ICONS_CONFIG = {
  label: 'icon',
  sourceDir: path.join(dsTokensDir, 'icons'),
  outputDir: path.join(generatedDir, 'icons'),
  packageName: 'com.tangem.core.ui.res.generated.icons',
  namespace: 'Icons',
  // Icons own the `Icons` namespace object, generated alongside them in this package.
  generateNamespaceObject: true,
  namespaceImport: null,
  hashFileName: '.icons-hash',
  namespaceDoc:
    'Auto-generated namespace for design-system icons.\n' +
    ' * Each icon is provided as an extension property on this object.',
  // Source SVGs use #0F0F0F as a "tint placeholder" — rewrite to Color.Black so
  // Icon(tint = …) at the call site can re-color the icon.
  tintPlaceholders: new Set(['#0f0f0f', '#0F0F0F']),
};

const ASSETS_CONFIG = {
  label: 'asset',
  sourceDir: path.join(dsTokensDir, 'assets'),
  outputDir: path.join(generatedDir, 'assets'),
  packageName: 'com.tangem.core.ui.res.generated.assets',
  // Illustrations are exposed as `Icons.<name>` extensions (same namespace as icons),
  // so they reuse the `Icons` object from the icons package — no separate object here.
  namespace: 'Icons',
  generateNamespaceObject: false,
  namespaceImport: 'com.tangem.core.ui.res.generated.icons.Icons',
  hashFileName: '.assets-hash',
  namespaceDoc: null,
  // Illustrations keep their own colors — no tint placeholder rewrite.
  tintPlaceholders: new Set(),
};

// ── Helpers ────────────────────────────────────────────────────────────────────

function* walkSvgs(dir) {
  if (!fs.existsSync(dir)) return;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) yield* walkSvgs(full);
    else if (entry.name.endsWith('.svg')) yield full;
  }
}

function capitalize(s) {
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/** Rounds away float noise from computed coordinates (e.g. 20.000000000000004 → 20). */
function num(n) {
  return String(+n.toFixed(6));
}

// ── SVG subset ───────────────────────────────────────────────────────────────────
// An ImageVector has paths, groups with a clip path, solid/linear/radial brushes and per-path
// alpha — nothing else. Every element and attribute outside the list below fails the build, so an
// unsupported SVG is caught here instead of silently rendering differently from the design.
//  • <g opacity> is pushed down into each child's fill/stroke alpha: exact while children don't overlap.
//  • <mask> is only accepted with opaque white shapes, where it is equivalent to a clip path
//    (Figma exports inside/outside strokes this way).
//  • gradientTransform is limited to translate/rotate/uniform scale: a brush can't be skewed or stretched.
//  • <use> is replaced by a copy of the shape it references, as SVG defines it (Figma exports inside strokes
//    as a <use> plus a <mask> of another <use>); x/y/transform on it are not supported.

const PRESENTATION_ATTRS = [
  'fill', 'fill-opacity', 'fill-rule', 'clip-rule',
  'stroke', 'stroke-opacity', 'stroke-width', 'stroke-linecap', 'stroke-linejoin', 'stroke-miterlimit',
  'opacity', 'clip-path', 'mask',
];
const INHERITED_ATTRS = PRESENTATION_ATTRS.filter(a => !['opacity', 'clip-path', 'mask'].includes(a));

const ELEMENT_ATTRS = {
  svg: ['xmlns', 'xmlns:xlink', 'version', 'width', 'height', 'viewBox', ...PRESENTATION_ATTRS],
  g: ['id', ...PRESENTATION_ATTRS],
  path: ['id', 'd', ...PRESENTATION_ATTRS],
  rect: ['id', 'x', 'y', 'width', 'height', 'rx', 'ry', 'transform', ...PRESENTATION_ATTRS],
  circle: ['id', 'cx', 'cy', 'r', 'transform', ...PRESENTATION_ATTRS],
  ellipse: ['id', 'cx', 'cy', 'rx', 'ry', 'transform', ...PRESENTATION_ATTRS],
  defs: ['id'],
  clipPath: ['id', 'clipPathUnits'],
  mask: ['id', 'fill', 'fill-opacity', 'fill-rule'],
  use: ['xlink:href', 'href', ...PRESENTATION_ATTRS],
  linearGradient: ['id', 'gradientUnits', 'gradientTransform', 'x1', 'y1', 'x2', 'y2'],
  radialGradient: ['id', 'gradientUnits', 'gradientTransform', 'cx', 'cy', 'r'],
  stop: ['offset', 'stop-color', 'stop-opacity'],
  title: [],
  desc: [],
};

const SHAPES = new Set(['path', 'rect', 'circle', 'ellipse']);
const USE_GROUP_ATTRS = ['opacity', 'clip-path', 'mask'];
const NON_RENDERED = new Set(['defs', 'clipPath', 'mask', 'linearGradient', 'radialGradient', 'stop', 'title', 'desc']);
const METADATA = new Set(['title', 'desc']);

function parseXml(src) {
  const root = { name: '#document', attrs: {}, children: [] };
  const stack = [root];
  const tokenRe = /<!--[\s\S]*?-->|<\?[\s\S]*?\?>|<!DOCTYPE[^>]*>|<(\/?)([A-Za-z][\w:.-]*)([^>]*?)(\/?)>/g;
  for (const [, closing, name, rawAttrs, selfClosing] of src.matchAll(tokenRe)) {
    if (!name) continue;
    if (closing) {
      const open = stack.pop();
      if (stack.length === 0 || open.name !== name) throw new Error(`Unexpected </${name}>`);
      continue;
    }
    const node = { name, attrs: parseAttrs(name, rawAttrs), children: [] };
    stack.at(-1).children.push(node);
    if (!selfClosing) stack.push(node);
  }
  if (stack.length !== 1) throw new Error(`<${stack.at(-1).name}> is not closed`);
  return root;
}

function parseAttrs(element, raw) {
  const supported = ELEMENT_ATTRS[element];
  if (!supported) throw new Error(`<${element}> is not supported`);
  const attrs = {};
  for (const [, name, dq, sq] of raw.matchAll(/([\w:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g)) {
    if (!supported.includes(name)) throw new Error(`<${element} ${name}="…"> is not supported`);
    attrs[name] = dq ?? sq;
  }
  return attrs;
}

function indexById(node, index = new Map()) {
  for (const child of node.children) {
    const id = child.attrs.id;
    if (id != null) {
      if (index.has(id)) throw new Error(`Duplicate id "${id}"`);
      index.set(id, child);
    }
    indexById(child, index);
  }
  return index;
}

/**
 * Replaces every <use> with a copy of the shape it references. The referenced shape's own attributes win over the
 * ones <use> passes down, as in SVG; opacity, clip-path and mask apply to <use> as a group, which for one shape is
 * the same as applying them to the shape, unless the shape has its own.
 */
function expandUses(node, defs) {
  node.children = node.children.map((child) => {
    if (child.name !== 'use') {
      expandUses(child, defs);
      return child;
    }
    const { 'xlink:href': xlinkHref, href = xlinkHref, ...useAttrs } = child.attrs;
    const id = /^#(.+)$/.exec(href ?? '')?.[1];
    const target = id != null ? defs.get(id) : null;
    if (!target) throw new Error(`<use href="${href}"> must reference an element of this file`);
    if (!SHAPES.has(target.name)) throw new Error(`<use> of <${target.name} id="${id}"> is not supported`);
    const { id: _, ...targetAttrs } = target.attrs;
    for (const name of USE_GROUP_ATTRS) {
      if (useAttrs[name] != null && targetAttrs[name] != null) {
        throw new Error(`<use href="${href}" ${name}> over a shape with its own ${name} is not supported`);
      }
    }
    return { name: target.name, attrs: { ...useAttrs, ...targetAttrs }, children: [] };
  });
}

/** Parse an SVG file into a normalized icon descriptor: a tree of paths and clipped groups. */
function parseSvg(filePath) {
  const doc = parseXml(fs.readFileSync(filePath, 'utf8'));
  const [svg, ...rest] = doc.children;
  if (svg?.name !== 'svg' || rest.length > 0) throw new Error('Expected a single <svg> root element');

  let viewportW, viewportH;
  if (svg.attrs.viewBox) {
    const parts = svg.attrs.viewBox.trim().split(/[\s,]+/).map(Number);
    if (parts[0] !== 0 || parts[1] !== 0) throw new Error('A viewBox with a non-zero origin is not supported');
    viewportW = parts[2];
    viewportH = parts[3];
  }
  const defaultW = parseFloat(svg.attrs.width) || viewportW;
  const defaultH = parseFloat(svg.attrs.height) || viewportH;
  viewportW = viewportW ?? defaultW;
  viewportH = viewportH ?? defaultH;
  if (!viewportW || !viewportH) throw new Error('Missing viewBox/width/height');

  const defs = indexById(doc);
  expandUses(doc, defs);
  const rootCtx = { style: inheritStyle({}, svg.attrs), opacity: parseFloat(svg.attrs.opacity ?? '1') };
  const items = clipItems(collectItems(svg.children, rootCtx, defs), svg.attrs, defs);
  if (items.length === 0) throw new Error('No visible shapes found');

  return { viewportW, viewportH, defaultW, defaultH, items };
}

function inheritStyle(parentStyle, attrs) {
  const style = { ...parentStyle };
  for (const name of INHERITED_ATTRS) {
    if (attrs[name] != null) style[name] = attrs[name];
  }
  return style;
}

function collectItems(nodes, ctx, defs) {
  const items = [];
  for (const node of nodes) {
    if (NON_RENDERED.has(node.name)) continue;
    if (node.name === 'svg') throw new Error('Nested <svg> is not supported');
    const nodeCtx = {
      style: inheritStyle(ctx.style, node.attrs),
      opacity: ctx.opacity * parseFloat(node.attrs.opacity ?? '1'),
    };
    const drawn = node.name === 'g'
      ? collectItems(node.children, nodeCtx, defs)
      : [shapeItem(node, nodeCtx, defs)].filter(Boolean);
    items.push(...clipItems(drawn, node.attrs, defs));
  }
  return items;
}

function clipItems(items, attrs, defs) {
  let result = items;
  for (const clip of [maskClip(attrs.mask, defs), clipPathClip(attrs['clip-path'], defs)]) {
    if (clip != null && result.length > 0) result = [{ kind: 'group', clip, children: result }];
  }
  return result;
}

function shapeItem(node, { style, opacity }, defs) {
  const fill = resolvePaint(style.fill ?? 'black', defs);
  const stroke = resolvePaint(style.stroke ?? 'none', defs);
  if (!fill && !stroke) return null;
  return {
    kind: 'path',
    d: shapePathData(node),
    fill,
    fillAlpha: opacity * parseFloat(style['fill-opacity'] ?? '1'),
    fillType: style['fill-rule'] === 'evenodd' ? 'EvenOdd' : 'NonZero',
    stroke,
    strokeAlpha: opacity * parseFloat(style['stroke-opacity'] ?? '1'),
    strokeWidth: parseFloat(style['stroke-width'] ?? '1'),
    strokeLinecap: style['stroke-linecap'],
    strokeLinejoin: style['stroke-linejoin'],
    strokeMiter: style['stroke-miterlimit'] != null ? parseFloat(style['stroke-miterlimit']) : null,
  };
}

// ── Geometry ───────────────────────────────────────────────────────────────────────

/** SVG transform list → affine matrix [a b c d e f]. */
function parseTransform(value) {
  let matrix = [1, 0, 0, 1, 0, 0];
  if (value == null) return matrix;
  const fnRe = /(matrix|translate|scale|rotate)\s*\(([^)]*)\)/g;
  if (value.replace(fnRe, '').replace(/[\s,]/g, '') !== '') {
    throw new Error(`transform="${value}": only matrix/translate/scale/rotate are supported`);
  }
  for (const [, fn, rawArgs] of value.matchAll(fnRe)) {
    const n = rawArgs.split(/[\s,]+/).filter(Boolean).map(Number);
    let next;
    if (fn === 'matrix') {
      next = n;
    } else if (fn === 'translate') {
      next = [1, 0, 0, 1, n[0], n[1] ?? 0];
    } else if (fn === 'scale') {
      next = [n[0], 0, 0, n[1] ?? n[0], 0, 0];
    } else {
      const rad = (n[0] * Math.PI) / 180;
      const [cos, sin] = [Math.cos(rad), Math.sin(rad)];
      const [cx, cy] = [n[1] ?? 0, n[2] ?? 0];
      next = [cos, sin, -sin, cos, cx - cos * cx + sin * cy, cy - sin * cx - cos * cy];
    }
    matrix = multiply(matrix, next);
  }
  return matrix;
}

function multiply([a1, b1, c1, d1, e1, f1], [a2, b2, c2, d2, e2, f2]) {
  return [
    a1 * a2 + c1 * b2,
    b1 * a2 + d1 * b2,
    a1 * c2 + c1 * d2,
    b1 * c2 + d1 * d2,
    a1 * e2 + c1 * f2 + e1,
    b1 * e2 + d1 * f2 + f1,
  ];
}

function applyTransform([a, b, c, d, e, f], x, y) {
  return [a * x + c * y + e, b * x + d * y + f];
}

function numberAttr(node, name, fallback) {
  const value = node.attrs[name];
  if (value == null) return fallback;
  if (value.endsWith('%')) throw new Error(`<${node.name} ${name}="${value}">: percentages are not supported`);
  return parseFloat(value);
}

function shapePathData(node) {
  if (node.name === 'path') {
    if (!node.attrs.d) throw new Error('A <path> is missing the "d" attribute');
    return node.attrs.d;
  }
  const [a, b, c, d, dx, dy] = parseTransform(node.attrs.transform);
  if (a !== 1 || b !== 0 || c !== 0 || d !== 1) {
    throw new Error(`<${node.name} transform="${node.attrs.transform}">: only translate() is supported`);
  }
  const n = (name, fallback) => numberAttr(node, name, fallback);
  switch (node.name) {
    case 'rect':
      return rectToPathData(n('x', 0) + dx, n('y', 0) + dy, n('width'), n('height'), n('rx'), n('ry'));
    case 'circle':
      return ellipseToPathData(n('cx', 0) + dx, n('cy', 0) + dy, n('r'), n('r'));
    case 'ellipse':
      return ellipseToPathData(n('cx', 0) + dx, n('cy', 0) + dy, n('rx'), n('ry'));
    default:
      throw new Error(`<${node.name}> is not a shape`);
  }
}

/** <rect> → equivalent path data, rounded corners drawn with arcs. */
function rectToPathData(x, y, w, h, rxAttr, ryAttr) {
  if (!(w > 0) || !(h > 0)) throw new Error('A <rect> needs a positive width and height');
  const rx = Math.min(rxAttr ?? ryAttr ?? 0, w / 2);
  const ry = Math.min(ryAttr ?? rxAttr ?? 0, h / 2);
  if (rx <= 0 || ry <= 0) return `M${x} ${y}H${x + w}V${y + h}H${x}Z`;
  return [
    `M${x + rx} ${y}`,
    `H${x + w - rx}`,
    `A${rx} ${ry} 0 0 1 ${x + w} ${y + ry}`,
    `V${y + h - ry}`,
    `A${rx} ${ry} 0 0 1 ${x + w - rx} ${y + h}`,
    `H${x + rx}`,
    `A${rx} ${ry} 0 0 1 ${x} ${y + h - ry}`,
    `V${y + ry}`,
    `A${rx} ${ry} 0 0 1 ${x + rx} ${y}`,
    'Z',
  ].join('');
}

function ellipseToPathData(cx, cy, rx, ry) {
  if (!(rx > 0) || !(ry > 0)) throw new Error('A <circle>/<ellipse> needs a positive radius');
  const [left, right] = [num(cx - rx), num(cx + rx)];
  return `M${right} ${num(cy)}A${num(rx)} ${num(ry)} 0 1 1 ${left} ${num(cy)}` +
    `A${num(rx)} ${num(ry)} 0 1 1 ${right} ${num(cy)}Z`;
}

// ── Clip regions ────────────────────────────────────────────────────────────────────

function referencedNode(value, defs, expectedName) {
  const id = value.match(/^url\(#([^)]+)\)$/)?.[1];
  const node = id != null ? defs.get(id) : null;
  if (node?.name !== expectedName) throw new Error(`"${value}" does not reference a <${expectedName}>`);
  return node;
}

function clipPathClip(value, defs) {
  if (value == null || value === 'none') return null;
  const node = referencedNode(value, defs, 'clipPath');
  if ((node.attrs.clipPathUnits ?? 'userSpaceOnUse') !== 'userSpaceOnUse') {
    throw new Error(`<clipPath id="${node.attrs.id}"> must use clipPathUnits="userSpaceOnUse"`);
  }
  return regionPathData(node, child => {
    // A group clip is always filled NonZero in an ImageVector.
    if (child.attrs['clip-rule'] === 'evenodd') {
      throw new Error(`<clipPath id="${node.attrs.id}">: clip-rule="evenodd" is not supported`);
    }
  });
}

function maskClip(value, defs) {
  if (value == null || value === 'none') return null;
  const node = referencedNode(value, defs, 'mask');
  const maskStyle = inheritStyle({}, node.attrs);
  return regionPathData(node, child => {
    const style = inheritStyle(maskStyle, child.attrs);
    const opaqueWhite = ['white', '#fff', '#ffffff'].includes((style.fill ?? 'black').toLowerCase()) &&
      parseFloat(style['fill-opacity'] ?? '1') === 1 &&
      parseFloat(child.attrs.opacity ?? '1') === 1 &&
      (style.stroke ?? 'none') === 'none' &&
      style['fill-rule'] !== 'evenodd';
    if (!opaqueWhite) {
      throw new Error(`<mask id="${node.attrs.id}"> is only supported with opaque white shapes (drawn as a clip)`);
    }
  });
}

function regionPathData(node, validate) {
  const shapes = node.children.filter(child => !METADATA.has(child.name));
  if (shapes.length === 0) throw new Error(`<${node.name} id="${node.attrs.id}"> is empty`);
  return shapes.map(child => {
    if (!SHAPES.has(child.name)) {
      throw new Error(`<${child.name}> inside <${node.name} id="${node.attrs.id}"> is not supported`);
    }
    if (child.attrs['clip-path'] != null || child.attrs.mask != null) {
      throw new Error(`Nested clip-path/mask inside <${node.name} id="${node.attrs.id}"> is not supported`);
    }
    validate(child);
    return shapePathData(child);
  }).join('');
}

// ── Paints ─────────────────────────────────────────────────────────────────────────────

function resolvePaint(value, defs) {
  if (value === 'none') return null;
  if (!value.startsWith('url(')) return { type: 'solid', color: value };
  const id = value.match(/^url\(#([^)]+)\)$/)?.[1];
  const node = id != null ? defs.get(id) : null;
  if (node?.name === 'linearGradient') return parseLinearGradient(node);
  if (node?.name === 'radialGradient') return parseRadialGradient(node);
  throw new Error(`Paint "${value}" does not reference a gradient`);
}

function parseGradientBase(node) {
  const id = node.attrs.id;
  if (node.attrs.gradientUnits !== 'userSpaceOnUse') {
    throw new Error(`<${node.name} id="${id}"> must use gradientUnits="userSpaceOnUse"`);
  }
  const stops = node.children.filter(child => child.name === 'stop').map(stop => {
    const offset = stop.attrs.offset ?? '0';
    return {
      offset: offset.endsWith('%') ? parseFloat(offset) / 100 : parseFloat(offset),
      color: stop.attrs['stop-color'] ?? 'black',
      opacity: parseFloat(stop.attrs['stop-opacity'] ?? '1'),
    };
  });
  if (stops.length < 2) throw new Error(`<${node.name} id="${id}"> needs at least two <stop> elements`);

  const transform = parseTransform(node.attrs.gradientTransform);
  const [a, b, c, d] = transform;
  if (Math.abs(a - d) > 1e-9 || Math.abs(b + c) > 1e-9) {
    throw new Error(
      `<${node.name} id="${id}" gradientTransform="${node.attrs.gradientTransform}">: ` +
      'only translate/rotate/uniform scale are supported',
    );
  }
  return { stops, transform };
}

function parseLinearGradient(node) {
  const { stops, transform } = parseGradientBase(node);
  const n = name => numberAttr(node, name, 0);
  return {
    type: 'linear',
    stops,
    start: applyTransform(transform, n('x1'), n('y1')),
    end: applyTransform(transform, n('x2'), n('y2')),
  };
}

function parseRadialGradient(node) {
  const { stops, transform } = parseGradientBase(node);
  const radius = numberAttr(node, 'r', 0) * Math.hypot(transform[0], transform[1]);
  if (!(radius > 0)) throw new Error(`<radialGradient id="${node.attrs.id}"> needs a positive radius`);
  return {
    type: 'radial',
    stops,
    center: applyTransform(transform, numberAttr(node, 'cx', 0), numberAttr(node, 'cy', 0)),
    radius,
  };
}

/**
 * ic_arrow_down_24_regular.svg →
 *   { propName: 'ic_arrow_down_24', fileName: 'IcArrowDown24' }
 * il_token_custom.svg →
 *   { propName: 'il_token_custom', fileName: 'IlTokenCustom' }
 */
function deriveNames(svgFile) {
  const base = path.basename(svgFile, '.svg').replace(/_regular$/, '');
  const fileName = base
    .split('_')
    .map(part => capitalize(part))
    .join('');
  if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(base)) {
    throw new Error(`Vector name "${base}" is not a valid Kotlin identifier`);
  }
  return { propName: base, fileName };
}

// ── Rendering ─────────────────────────────────────────────────────────────────────────

/** Convert an SVG color string into a Compose Color expression. */
function svgColorToKotlin(value, tintPlaceholders) {
  if (tintPlaceholders.has(value.toLowerCase())) return 'Color.Black';

  const hex6 = value.match(/^#([0-9a-fA-F]{6})$/);
  if (hex6) return `Color(0xFF${hex6[1].toUpperCase()})`;

  const hex3 = value.match(/^#([0-9a-fA-F]{3})$/);
  if (hex3) {
    const [r, g, b] = hex3[1].toUpperCase().split('');
    return `Color(0xFF${r}${r}${g}${g}${b}${b})`;
  }

  const hex8 = value.match(/^#([0-9a-fA-F]{8})$/);
  if (hex8) return `Color(0x${hex8[1].toUpperCase()})`;

  const rgba = value.match(/^rgba\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*([\d.]+)\s*\)$/);
  if (rgba) {
    const r = (+rgba[1]).toString(16).padStart(2, '0').toUpperCase();
    const g = (+rgba[2]).toString(16).padStart(2, '0').toUpperCase();
    const b = (+rgba[3]).toString(16).padStart(2, '0').toUpperCase();
    const a = Math.round(parseFloat(rgba[4]) * 255).toString(16).padStart(2, '0').toUpperCase();
    return `Color(0x${a}${r}${g}${b})`;
  }

  if (value === 'black') return 'Color.Black';
  if (value === 'white') return 'Color.White';
  if (value === 'transparent') return 'Color.Transparent';

  throw new Error(`Unsupported SVG color: "${value}"`);
}

function gradientStopColorToKotlin(stop) {
  const named = { black: '#000000', white: '#FFFFFF' };
  const value = named[stop.color] ?? stop.color;
  const hex6 = value.match(/^#([0-9a-fA-F]{6})$/);
  if (!hex6) throw new Error(`Unsupported gradient stop color: "${stop.color}"`);
  const alpha = Math.round(stop.opacity * 255).toString(16).padStart(2, '0').toUpperCase();
  return `Color(0x${alpha}${hex6[1].toUpperCase()})`;
}

function renderPaint(paint, pad, config) {
  if (paint.type === 'solid') return `SolidColor(${svgColorToKotlin(paint.color, config.tintPlaceholders)})`;
  const stops = paint.stops.map(s => `${pad}    ${num(s.offset)}f to ${gradientStopColorToKotlin(s)},`);
  const geometry = paint.type === 'linear'
    ? [
      `${pad}    start = Offset(${num(paint.start[0])}f, ${num(paint.start[1])}f),`,
      `${pad}    end = Offset(${num(paint.end[0])}f, ${num(paint.end[1])}f),`,
    ]
    : [
      `${pad}    center = Offset(${num(paint.center[0])}f, ${num(paint.center[1])}f),`,
      `${pad}    radius = ${num(paint.radius)}f,`,
    ];
  return [`Brush.${paint.type}Gradient(`, ...stops, ...geometry, `${pad})`].join('\n');
}

function renderPath(p, indent, config) {
  const pad = '    '.repeat(indent);
  const pad1 = '    '.repeat(indent + 1);
  const args = [];

  if (p.fill) {
    args.push(`fill = ${renderPaint(p.fill, pad1, config)}`);
    if (p.fillAlpha !== 1) args.push(`fillAlpha = ${num(p.fillAlpha)}f`);
  }
  if (p.stroke) {
    args.push(`stroke = ${renderPaint(p.stroke, pad1, config)}`);
    if (p.strokeAlpha !== 1) args.push(`strokeAlpha = ${num(p.strokeAlpha)}f`);
    args.push(`strokeLineWidth = ${num(p.strokeWidth)}f`);
    if (p.strokeLinecap) args.push(`strokeLineCap = StrokeCap.${capitalize(p.strokeLinecap)}`);
    if (p.strokeLinejoin) args.push(`strokeLineJoin = StrokeJoin.${capitalize(p.strokeLinejoin)}`);
    if (p.strokeMiter != null) args.push(`strokeLineMiter = ${num(p.strokeMiter)}f`);
  }
  args.push(`pathFillType = PathFillType.${p.fillType}`);
  args.push(`pathData = addPathNodes(${JSON.stringify(p.d)})`);

  const lines = [`${pad}addPath(`];
  for (const arg of args) lines.push(`${pad1}${arg},`);
  lines.push(`${pad})`);
  return lines.join('\n');
}

function renderItems(items, indent, config) {
  return items.map(item => {
    if (item.kind === 'path') return renderPath(item, indent, config);
    const pad = '    '.repeat(indent);
    return [
      `${pad}group(clipPathData = addPathNodes(${JSON.stringify(item.clip)})) {`,
      renderItems(item.children, indent + 1, config),
      `${pad}}`,
    ].join('\n');
  }).join('\n');
}

function flattenPaths(items) {
  return items.flatMap(item => (item.kind === 'path' ? [item] : flattenPaths(item.children)));
}

function renderIconFile({ propName, fileName }, icon, config) {
  const paths = flattenPaths(icon.items);
  const usesStroke = paths.some(p => p.stroke);
  const usesGradient = paths.some(p => [p.fill, p.stroke].some(paint => paint && paint.type !== 'solid'));
  const usesGroup = icon.items.some(item => item.kind === 'group');

  const imports = [
    'androidx.compose.material3.Icon',
    'androidx.compose.runtime.Composable',
    'androidx.compose.ui.graphics.Color',
    'androidx.compose.ui.graphics.PathFillType',
    'androidx.compose.ui.graphics.SolidColor',
    'androidx.compose.ui.graphics.vector.ImageVector',
    'androidx.compose.ui.graphics.vector.addPathNodes',
    'androidx.compose.ui.tooling.preview.Preview',
    'androidx.compose.ui.unit.dp',
  ];
  if (usesStroke) {
    imports.push('androidx.compose.ui.graphics.StrokeCap');
    imports.push('androidx.compose.ui.graphics.StrokeJoin');
  }
  if (usesGradient) {
    imports.push('androidx.compose.ui.geometry.Offset');
    imports.push('androidx.compose.ui.graphics.Brush');
  }
  if (usesGroup) imports.push('androidx.compose.ui.graphics.vector.group');
  // When the namespace object lives in another package, import it.
  if (config.namespaceImport) imports.push(config.namespaceImport);
  imports.sort();

  const body = renderItems(icon.items, 2, config);

  return `@file:Suppress("all")

package ${config.packageName}

${imports.map(i => `import ${i}`).join('\n')}

/**
 * Auto-generated from design tokens. Do not edit manually.
 */

private var _${propName}: ImageVector? = null

val ${config.namespace}.${propName}: ImageVector
    get() {
        if (_${propName} != null) return _${propName}!!
        _${propName} = ImageVector.Builder(
            name = ${JSON.stringify(propName)},
            defaultWidth = ${icon.defaultW}.dp,
            defaultHeight = ${icon.defaultH}.dp,
            viewportWidth = ${icon.viewportW}f,
            viewportHeight = ${icon.viewportH}f,
        ).apply {
${body.replace(/^/gm, '    ')}
        }.build()
        return _${propName}!!
    }

@Composable
@Preview(showBackground = true)
private fun ${fileName}Preview() {
    Icon(
        imageVector = ${config.namespace}.${propName},
        contentDescription = null,
    )
}
`;
}

function renderNamespaceFile(config) {
  return `@file:Suppress("all")

package ${config.packageName}

/**
 * ${config.namespaceDoc}
 */
object ${config.namespace}
`;
}

// ── Hash gate ──────────────────────────────────────────────────────────────────

function computeSourceHash(config) {
  const files = [...walkSvgs(config.sourceDir)];
  // Code-unit order (not localeCompare) to match the Kotlin verifier's invariantSeparatorsPath
  // sort deterministically across locales/ICU versions — see hash-util.mjs.
  files.sort((a, b) => compareCodeUnits(
    path.relative(config.sourceDir, a).split(path.sep).join('/'),
    path.relative(config.sourceDir, b).split(path.sep).join('/'),
  ));
  const hash = crypto.createHash('sha256');
  for (const file of files) {
    hash.update(path.relative(config.sourceDir, file).split(path.sep).join('/'));
    hash.update('\0');
    hash.update(stripCr(fs.readFileSync(file)));
    hash.update('\0');
  }
  return hash.digest('hex');
}

// ── Generic build ────────────────────────────────────────────────────────────────

function buildVectors(config) {
  console.log(`\nBuilding ${config.label} vectors...`);

  const newHash = computeSourceHash(config);
  const hashFile = path.join(config.outputDir, config.hashFileName);
  if (fs.existsSync(hashFile)) {
    const prev = fs.readFileSync(hashFile, 'utf8').trim();
    if (prev === newHash) {
      console.log(`  ✓ ${config.label}s unchanged (${newHash.substring(0, 12)}…); skipping`);
      return { hash: newHash };
    }
  }

  fs.mkdirSync(config.outputDir, { recursive: true });

  // Parse every SVG up-front so we fail fast on errors before writing anything.
  const icons = [];
  for (const svgFile of walkSvgs(config.sourceDir)) {
    const names = deriveNames(svgFile);
    let parsed;
    try {
      parsed = parseSvg(svgFile);
    } catch (e) {
      throw new Error(`${path.relative(config.sourceDir, svgFile)}: ${e.message}`);
    }
    icons.push({ names, parsed });
  }

  // Detect property-name collisions early.
  const seen = new Map();
  for (const { names } of icons) {
    if (seen.has(names.propName)) {
      throw new Error(
        `Duplicate ${config.label} property "${names.propName}" (file collision: ` +
        `${seen.get(names.propName)}.kt vs ${names.fileName}.kt)`,
      );
    }
    seen.set(names.propName, names.fileName);
  }

  // Write namespace (only if this family owns the object) + per-vector files.
  const expectedFiles = new Set([config.hashFileName]);
  if (config.generateNamespaceObject) {
    const namespaceFile = `${config.namespace}.kt`;
    expectedFiles.add(namespaceFile);
    fs.writeFileSync(path.join(config.outputDir, namespaceFile), renderNamespaceFile(config));
  }

  for (const { names, parsed } of icons) {
    const file = `${names.fileName}.kt`;
    expectedFiles.add(file);
    fs.writeFileSync(path.join(config.outputDir, file), renderIconFile(names, parsed, config));
  }

  // Cleanup stale generated files (vectors that no longer have a source SVG).
  let removed = 0;
  for (const entry of fs.readdirSync(config.outputDir)) {
    if (!expectedFiles.has(entry) && entry.endsWith('.kt')) {
      fs.unlinkSync(path.join(config.outputDir, entry));
      removed++;
    }
  }

  fs.writeFileSync(hashFile, newHash + '\n');
  const removedNote = removed > 0 ? `, removed ${removed} stale` : '';
  console.log(`  ✓ ${icons.length} ${config.label}(s) (${newHash.substring(0, 12)}…${removedNote})`);
  return { hash: newHash };
}

// ── Public API ───────────────────────────────────────────────────────────────────

export async function buildIcons() {
  return buildVectors(ICONS_CONFIG);
}

export async function buildAssets() {
  return buildVectors(ASSETS_CONFIG);
}

// Run directly when executed as `node build-icons.mjs`.
if (process.argv[1] && fileURLToPath(import.meta.url) === path.resolve(process.argv[1])) {
  await buildIcons();
  await buildAssets();
}
