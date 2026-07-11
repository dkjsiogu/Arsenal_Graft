#!/usr/bin/env node
/*
 * Offline rift core part sketch renderer.
 *
 * This is a draft-review tool, not a replacement for in-game screenshots.
 * It expands the same JSON part library used by the client and renders simple
 * orthographic sheets so individual groups can be judged before composition.
 */
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const args = Object.fromEntries(process.argv.slice(2).map((entry) => {
  const at = entry.indexOf('=');
  return at < 0 ? [entry, '1'] : [entry.slice(0, at), entry.slice(at + 1)];
}));

const W = num('W', 1600);
const H = num('H', 1000);
const SIDE = str('side', 'hybrid');
const MODE = str('mode', 'review');
const OUT = str('out', 'build/model-preview/rift-core-hybrid-review.png');
const OUT_DIR = str('outDir', OUT.endsWith('.png') ? path.dirname(OUT) : OUT);
const JSON_PATH = str('json', 'src/main/resources/assets/arsenalgraft/rift_core/cores/default.json');

const MATERIALS = {
  iron: 0xff6f7473,
  iron_dark: 0xff23282a,
  steel: 0xff8a9291,
  gold: 0xffd8b45a,
  heat: 0xffd36b2f,
  danger: 0xffd94a38,
  glass: 0xff9fc7d5,
  brass: 0xffc99b45,
  copper: 0xffc77345,
  shadow: 0xff171b1d,
  arcane_dark: 0xff352943,
  arcane_plate: 0xff3c315c,
  magic: 0xff8f6ee8,
  magic_flow: 0xffd8dcff,
  magic_echo: 0xff5d7dff,
  rune_white: 0xffedeaff,
  bio_dark: 0xff5c1830,
  bio_tissue: 0xffb86a70,
  bio_vein: 0xff7b2633,
  bio_green: 0xff76b06a,
  bone: 0xffc8b79a,
  sickly: 0xff9ac27c,
  governor_blue: 0xff9fd8ff,
  hybrid_plate: 0xff2b343b,
};

function main() {
  const root = JSON.parse(fs.readFileSync(JSON_PATH, 'utf8'));
  if (MODE === 'resource') {
    renderModularResourceImages(root);
    return;
  }
  const source = root.cores && root.cores[SIDE];
  if (!Array.isArray(source)) {
    throw new Error(`missing rift core side: ${SIDE}`);
  }
  const parts = [];
  parseElements(source, {}, identityTransform(), null, new Set(), parts);
  if (MODE === 'magic-parts') {
    renderMagicPartImages(parts);
    return;
  }
  if (MODE === 'magic-orthographic') {
    renderMagicOrthographicImages(parts);
    return;
  }
  const tiles = tilesForMode(parts);
  const image = makeImage(W, H, 0xfff4f1e9);
  drawSheet(image, tiles);
  ensureDir(path.dirname(OUT));
  fs.writeFileSync(OUT, encodePng(image));
  console.log(`[riftCoreSketch] wrote ${OUT} side=${SIDE} parts=${parts.length} mode=${MODE}`);
}

function tilesForMode(parts) {
  if (MODE === 'magic-review') {
    return [
      { title: 'magic full silhouette', parts },
      { title: 'hollow vessel + star space', parts: groupFilter(parts, [
        'central hollow rune vessel',
        'central hollow rune vessel shadow ribs',
        'creation star core anchor',
        'hollow vessel circular keystone ring',
        'hollow vessel rough stone arch',
        'hollow vessel rune stone facets',
        'dominant circular hollow rune halo',
        'vessel inner punctuation marks',
      ]) },
      { title: 'counter rotating rings', parts: groupFilter(parts, [
        'outer broken circle',
        'inner counter circle',
      ]) },
      { title: 'pylons + interaction dais', parts: groupFilter(parts, [
        'eight rune pylons',
        'interaction dais',
      ]) },
      { title: 'pages + glyph ladder', parts: groupFilter(parts, [
        'floating torn pages',
        'orbiting talisman shards',
        'etched glyph ladders',
      ]) },
      { title: 'gray audit: hollow vessel silhouette', parts, gray: true },
    ];
  }
  if (MODE === 'hybrid-crown') {
    return [
      { title: 'hybrid crown: all upper governor', parts: filter(parts, ['upper', 'governor', 'ring', 'shutter']) },
      { title: 'group: tri-phase crown ribs', parts: groupFilter(parts, ['tri-phase governor crown ribs']) },
      { title: 'group: crown apex lattice', parts: groupFilter(parts, ['tri-phase crown apex lattice']) },
      { title: 'group: upper sync apertures', parts: groupFilter(parts, ['upper sync aperture braces']) },
      { title: 'group: governor lock scale', parts: groupFilter(parts, ['governor lock and sync scale']) },
      { title: 'gray audit: crown silhouette', parts: filter(parts, ['upper', 'governor', 'ring', 'shutter']), gray: true },
    ];
  }
  if (MODE === 'mechanical-review') {
    return [
      { title: 'mechanical: full 9x9x9 silhouette', parts },
      { title: 'rift chamber: void slit + clamp lips', parts: groupFilter(parts, [
        'rift chamber void slit',
        'rift chamber upper clamp lip',
        'rift chamber lower clamp lip',
        'rift chamber edge glow',
        'rift chamber serrated clamp teeth',
      ]) },
      { title: 'main clamp arms: shoulders + sockets', parts: groupFilter(parts, [
        'main clamp shoulder blocks',
        'segmented main clamp arms',
        'clamp jaw tool sockets',
      ]) },
      { title: 'world anchors: feet + cracked ground', parts: groupFilter(parts, [
        'world anchor pressure feet',
        'world anchor talons and cracked ground',
      ]) },
      { title: 'extraction flow: throats + slits', parts: groupFilter(parts, [
        'extraction conduit throats',
        'directional extraction flow slits',
      ]) },
      { title: 'pressure governor: bridge + drums + vents', parts: groupFilter(parts, [
        'pressure governor bridge',
        'governor regulator drums',
        'governor lock pins and heat vents',
        'calibration tick rails',
      ]) },
      { title: 'interaction: service face + brass contacts', parts: groupFilter(parts, [
        'interaction service face',
        'interaction brass contacts',
      ]) },
      { title: 'gray audit: horizontal rift silhouette', parts, gray: true },
    ];
  }
  if (MODE === 'hybrid-review' || MODE === 'review') {
    return [
      { title: 'draft: full 9x9x9 silhouette', parts },
      { title: 'part: middle vessel + consoles', parts: filter(parts, ['vessel']) },
      { title: 'part: upper crown / governor', parts: filter(parts, ['upper', 'governor', 'ring', 'shutter']) },
      { title: 'part: production ports / rails', parts: filter(parts, ['port', 'rail', 'needle']) },
    ];
  }
  return [{ title: `side: ${SIDE}`, parts }];
}

const MAGIC_PART_TARGETS = [
  {
    file: 'broken_ritual_floor',
    title: 'part: broken ritual floor',
    groups: ['broken ritual floor', 'floor fracture rune inlays'],
    view: 'top',
  },
  { file: 'outer_broken_circle', title: 'part: outer broken circle', groups: ['outer broken circle'], view: 'top' },
  { file: 'inner_counter_circle', title: 'part: inner counter circle', groups: ['inner counter circle'], view: 'front' },
  { file: 'eight_rune_pylons', title: 'part: eight rune pylons', groups: ['eight rune pylons'], view: 'front' },
  {
    file: 'central_hollow_rune_vessel',
    title: 'part: central hollow rune vessel',
    groups: [
      'central hollow rune vessel',
      'central hollow rune vessel shadow ribs',
      'front heavy hollow vessel rim',
      'hollow vessel circular keystone ring',
      'hollow vessel rough stone arch',
      'hollow vessel rune stone facets',
      'dominant circular hollow rune halo',
      'creation star core anchor',
      'vessel inner punctuation marks',
    ],
    view: 'front',
  },
  {
    file: 'floating_torn_pages',
    title: 'part: floating torn pages',
    groups: ['floating torn pages', 'orbiting talisman shards'],
    view: 'top',
  },
  { file: 'upper_sigil_crown', title: 'part: upper sigil crown', groups: ['upper sigil crown'], view: 'front' },
  {
    file: 'glyph_ladder_and_motes',
    title: 'part: glyph ladder and motes',
    groups: ['etched glyph ladders', 'vessel inner punctuation marks'],
    view: 'front',
  },
  { file: 'interaction_dais', title: 'part: interaction dais', groups: ['interaction dais'], view: 'top' },
];

function renderMagicPartImages(parts) {
  if (SIDE !== 'magic') {
    throw new Error('mode=magic-parts requires side=magic');
  }
  ensureDir(OUT_DIR);
  const manifest = [];
  for (const target of MAGIC_PART_TARGETS) {
    const selected = groupFilter(parts, target.groups);
    if (selected.length === 0) {
      throw new Error(`missing magic part target ${target.file}: ${target.groups.join(', ')}`);
    }
    const image = makeImage(W, H, 0xfff4f1e9);
    drawStandaloneProjection(image, target.title, selected, target.view || str('view', 'front'), false);
    const out = path.join(OUT_DIR, `${target.file}.png`);
    fs.writeFileSync(out, encodePng(image));
    manifest.push({ file: out, groups: target.groups, projection: target.view || 'front', parts: selected.length });
  }
  writeManifest('magic-parts', manifest);
}

function renderMagicOrthographicImages(parts) {
  if (SIDE !== 'magic') {
    throw new Error('mode=magic-orthographic requires side=magic');
  }
  ensureDir(OUT_DIR);
  const manifest = [];
  for (const projection of ['front', 'side', 'top']) {
    const image = makeImage(W, H, 0xfff4f1e9);
    drawStandaloneProjection(image, `magic orthographic ${projection}`, parts, projection, false);
    const out = path.join(OUT_DIR, `magic_orthographic_${projection}.png`);
    fs.writeFileSync(out, encodePng(image));
    manifest.push({ file: out, projection, parts: parts.length });
  }
  if (str('sheet', '1') !== '0') {
    const sheet = makeImage(W, H, 0xfff4f1e9);
    drawSheet(sheet, [
      { title: 'magic orthographic front', parts },
      { title: 'magic orthographic side', parts, projection: 'side' },
      { title: 'magic orthographic top', parts, projection: 'top' },
    ]);
    const out = path.join(OUT_DIR, 'magic_orthographic_sheet.png');
    fs.writeFileSync(out, encodePng(sheet));
    manifest.push({ file: out, projection: 'sheet', parts: parts.length });
  }
  writeManifest('magic-orthographic', manifest);
}

function renderModularResourceImages(root) {
  const RESOURCE = str('resource', '');
  if (!RESOURCE) {
    throw new Error('mode=resource requires resource=<name>');
  }
  const spec = root.modularResources && root.modularResources[RESOURCE];
  if (!spec || !Array.isArray(spec.groups)) {
    throw new Error(`missing modular resource: ${RESOURCE}`);
  }
  const parts = [];
  parseElements(spec.groups, {}, identityTransform(), root.modularResources, new Set([RESOURCE]), parts);
  const outDir = str('outDir', `build/model-preview/modular/${RESOURCE}`);
  ensureDir(outDir);
  const manifest = [];
  for (const projection of ['front', 'side', 'top']) {
    const image = makeImage(W, H, 0xfff4f1e9);
    drawStandaloneProjection(image, `modular ${RESOURCE} ${projection}`, parts, projection, false);
    const out = path.join(outDir, `${RESOURCE}_${projection}.png`);
    fs.writeFileSync(out, encodePng(image));
    manifest.push({ file: out, projection, parts: parts.length });
  }
  if (str('sheet', '1') !== '0') {
    const sheet = makeImage(W, H, 0xfff4f1e9);
    drawSheet(sheet, [
      { title: `modular ${RESOURCE} front`, parts },
      { title: `modular ${RESOURCE} side`, parts, projection: 'side' },
      { title: `modular ${RESOURCE} top`, parts, projection: 'top' },
    ]);
    const out = path.join(outDir, `${RESOURCE}_sheet.png`);
    fs.writeFileSync(out, encodePng(sheet));
    manifest.push({ file: out, projection: 'sheet', parts: parts.length });
  }
  const manifestOut = path.join(outDir, `${RESOURCE}-manifest.json`);
  fs.writeFileSync(manifestOut, JSON.stringify({
    mode: 'modular-resource',
    resource: RESOURCE,
    reference: spec.reference || '',
    entries: manifest,
  }, null, 2) + '\n', 'utf8');
  for (const entry of manifest) {
    console.log(`[riftCoreSketch] wrote ${entry.file}`);
  }
  console.log(`[riftCoreSketch] wrote ${manifestOut} resource=${RESOURCE} parts=${parts.length}`);
}

function writeManifest(mode, entries) {
  const out = path.join(OUT_DIR, `${mode}-manifest.json`);
  fs.writeFileSync(out, JSON.stringify({ mode, side: SIDE, entries }, null, 2) + '\n', 'utf8');
  for (const entry of entries) {
    console.log(`[riftCoreSketch] wrote ${entry.file}`);
  }
  console.log(`[riftCoreSketch] wrote ${out} side=${SIDE} mode=${mode}`);
}

function parseElements(elements, defaults, transform, resources, stack, out) {
  for (const element of elements) {
    parseElement(element, defaults, transform, resources, stack, out);
  }
}

function parseElement(json, defaults, transform, resources, stack, out) {
  const inherited = {
    group: json.group || defaults.group || 'core',
    material: json.material || defaults.material,
    texture: json.texture || defaults.texture,
    light: json.light || defaults.light,
    tags: new Set([...(defaults.tags || []), ...(json.tags || [])]),
  };
  const shifted = withOffset(transform, json);
  if (json.repeat) {
    const repeat = json.repeat;
    const count = repeat.count || 1;
    const step = repeat.yawStep !== undefined ? repeat.yawStep : 360 / count;
    const start = repeat.yawOffset || 0;
    for (let i = 0; i < count; i++) {
      parseElements(repeat.parts || [], inherited, withYaw(shifted, start + step * i), resources, stack, out);
    }
    return;
  }
  if (json.resourceRef) {
    if (!resources) {
      throw new Error('resourceRef is only supported inside modularResources');
    }
    const name = json.resourceRef;
    if (stack.has(name)) {
      throw new Error(`cyclic modular resourceRef: ${name}`);
    }
    const resource = resources[name];
    if (!resource || !Array.isArray(resource.groups) || resource.groups.length === 0) {
      throw new Error(`resourceRef missing non-empty groups: ${name}`);
    }
    const nextStack = new Set(stack);
    nextStack.add(name);
    parseElements(resource.groups, inherited, shifted, resources, nextStack, out);
    return;
  }
  if (!json.at || !json.size || !inherited.material) {
    throw new Error(`bad part in group=${inherited.group}`);
  }
  const at = json.at;
  const size = json.size;
  const rot = json.rot || [0, 0, 0];
  const rotated = rotateY(at[0] + shifted.x, at[2] + shifted.z, shifted.yaw);
  out.push({
    group: inherited.group,
    material: inherited.material,
    texture: inherited.texture || '',
    color: MATERIALS[inherited.material] || 0xffff00ff,
    light: inherited.light === 'full_bright',
    tags: inherited.tags,
    x: rotated[0],
    y: at[1] + shifted.y,
    z: rotated[1],
    sx: size[0],
    sy: size[1],
    sz: size[2],
    pitch: rot[0] || 0,
    yaw: (rot[1] || 0) + shifted.yaw,
    roll: rot[2] || 0,
  });
}

function identityTransform() {
  return { yaw: 0, x: 0, y: 0, z: 0 };
}

function withYaw(transform, add) {
  return { ...transform, yaw: transform.yaw + add };
}

function withOffset(transform, json) {
  if (!json.offset) return transform;
  if (!Array.isArray(json.offset) || json.offset.length !== 3) {
    throw new Error('resource offset needs offset[3]');
  }
  return {
    yaw: transform.yaw,
    x: transform.x + json.offset[0],
    y: transform.y + json.offset[1],
    z: transform.z + json.offset[2],
  };
}

function drawSheet(image, tiles) {
  const cols = 2;
  const rows = Math.ceil(tiles.length / cols);
  const margin = 28;
  const gap = 18;
  const tileW = Math.floor((image.w - margin * 2 - gap * (cols - 1)) / cols);
  const tileH = Math.floor((image.h - margin * 2 - gap * (rows - 1)) / rows);
  for (let i = 0; i < tiles.length; i++) {
    const col = i % cols;
    const row = Math.floor(i / cols);
    const x = margin + col * (tileW + gap);
    const y = margin + row * (tileH + gap);
    drawTile(image, x, y, tileW, tileH, tiles[i]);
  }
}

function drawTile(image, x, y, w, h, tile) {
  fillRect(image, x, y, w, h, 0xffffffff);
  strokeRect(image, x, y, w, h, 0xff2c2f33);
  drawText(image, x + 12, y + 10, tile.title, 0xff202225);
  const viewH = h - 54;
  const topY = y + 42;
  const halfW = Math.floor((w - 24) / 2);
  const leftProjection = tile.projection || 'front';
  const rightProjection = tile.projection === 'side' ? 'top' : 'top';
  drawProjection(image, x + 10, topY, halfW, viewH, tile.parts, leftProjection, tile.gray);
  drawProjection(image, x + 14 + halfW, topY, halfW, viewH, tile.parts, rightProjection, tile.gray);
  drawText(image, x + 16, y + h - 18, leftProjection, 0xff5a5f66);
  drawText(image, x + 18 + halfW, y + h - 18, rightProjection, 0xff5a5f66);
}

function drawStandaloneProjection(image, title, parts, projection, gray) {
  fillRect(image, 0, 0, image.w, image.h, 0xfff4f1e9);
  fillRect(image, 26, 26, image.w - 52, image.h - 52, 0xffffffff);
  strokeRect(image, 26, 26, image.w - 52, image.h - 52, 0xff2c2f33);
  drawText(image, 44, 42, title, 0xff202225);
  drawProjection(image, 44, 78, image.w - 88, image.h - 126, parts, projection, gray);
  drawText(image, 48, image.h - 34, `${projection} only`, 0xff5a5f66);
}

function drawProjection(image, x, y, w, h, parts, projection, gray) {
  fillRect(image, x, y, w, h, 0xffeef1f4);
  strokeRect(image, x, y, w, h, 0xffb8bec6);
  const scale = Math.min((w - 24) / 9.6, (h - 24) / 9.6);
  const cx = x + w / 2;
  const cy = y + h - 12;
  const sorted = [...parts].sort((a, b) => depth(a, projection) - depth(b, projection));
  for (const part of sorted) {
    const rect = rectFor(part, projection, cx, cy, scale);
    let color = shade(part.color, part.light ? 1.12 : 0.86 + depth(part, projection) * 0.018);
    if (gray) {
      color = grayscale(color);
    }
    fillRect(image, rect.x, rect.y, rect.w, rect.h, color);
    if (part.texture && part.texture.includes('pylon_rune_slot')) {
      drawRuneSlotPattern(image, rect);
    }
    if (part.texture && part.texture.includes('pylon_glowing_rune')) {
      drawGlowingRunePattern(image, rect);
    }
    if (projection === 'top' && part.texture && part.texture.includes('pylon_shoulder_surface')) {
      drawShoulderSurfacePattern(image, rect);
    }
    strokeRect(image, rect.x, rect.y, rect.w, rect.h, 0xaa141719);
  }
  drawAxisBox(image, cx, cy, scale, projection);
}

function drawRuneSlotPattern(image, rect) {
  if (rect.w < 3 || rect.h < 3) {
    return;
  }
  if (rect.h > rect.w && rect.w < 10) {
    return;
  }
  const inset = Math.max(1, Math.min(4, Math.floor(Math.min(rect.w, rect.h) / 5)));
  const x = rect.x + inset;
  const y = rect.y + inset;
  const w = Math.max(1, rect.w - inset * 2);
  const h = Math.max(1, rect.h - inset * 2);
  fillRect(image, x, y, w, h, 0xff170b30);
  if (h >= w) {
    const center = x + Math.floor(w / 2);
    const laneWidth = Math.max(1, Math.floor(w / 10));
    const leftLane = x + Math.max(1, Math.floor(w * 0.33));
    const rightLane = x + Math.min(w - laneWidth - 1, Math.floor(w * 0.66));
    fillRect(image, center - Math.max(1, Math.floor(w / 14)), y + 1,
        Math.max(1, Math.floor(w / 7)), h - 2, 0xff120c25);
    fillRect(image, leftLane, y + 1, laneWidth, h - 2, 0xff8f55ff);
    fillRect(image, rightLane, y + 1, laneWidth, h - 2, 0xff8f55ff);
    const step = Math.max(5, Math.floor(h / 9));
    for (let yy = y + 2; yy < y + h - 2; yy += step) {
      const parity = Math.floor((yy - y) / step) % 2;
      const left = x + Math.max(1, Math.floor(w * (parity ? 0.10 : 0.16)));
      const right = x + Math.max(1, Math.floor(w * (parity ? 0.60 : 0.56)));
      fillRect(image, left, yy, Math.max(1, Math.floor(w * 0.24)),
          Math.max(1, Math.floor(step / 4)), 0xffedeaff);
      fillRect(image, right, yy + Math.max(1, Math.floor(step / 3)),
          Math.max(1, Math.floor(w * 0.24)), Math.max(1, Math.floor(step / 4)), 0xffb986ff);
      if (step > 6) {
        fillRect(image, leftLane - Math.max(1, Math.floor(w / 9)), yy + Math.floor(step / 2),
            Math.max(1, Math.floor(w / 5)), 1, 0xffd8dcff);
        fillRect(image, rightLane, yy + Math.floor(step / 2),
            Math.max(1, Math.floor(w / 5)), 1, 0xffd8dcff);
      }
    }
    return;
  }
  const step = Math.max(4, Math.floor(w / 8));
  const center = y + Math.floor(h / 2);
  fillRect(image, x + 1, center, w - 2, Math.max(1, Math.floor(h / 5)), 0xff8f55ff);
  for (let xx = x + 2; xx < x + w - 2; xx += step) {
    fillRect(image, xx, y + 1, Math.max(1, Math.floor(step / 3)), Math.max(1, h - 2), 0xffd8dcff);
  }
}

function drawGlowingRunePattern(image, rect) {
  if (rect.w < 3 || rect.h < 3) {
    return;
  }
  const inset = Math.max(1, Math.min(3, Math.floor(Math.min(rect.w, rect.h) / 6)));
  const x = rect.x + inset;
  const y = rect.y + inset;
  const w = Math.max(1, rect.w - inset * 2);
  const h = Math.max(1, rect.h - inset * 2);
  fillRect(image, x, y, w, h, 0xff14072e);
  if (h >= w) {
    const center = x + Math.floor(w / 2);
    const glow = Math.max(1, Math.floor(w / 6));
    fillRect(image, center - glow, y, glow * 2 + 1, h, 0xff8f55ff);
    const step = Math.max(5, Math.floor(h / 8));
    for (let yy = y + 2; yy < y + h - 2; yy += step) {
      const parity = Math.floor((yy - y) / step) % 2;
      const left = x + Math.max(1, Math.floor(w * (parity ? 0.12 : 0.20)));
      const right = x + Math.max(1, Math.floor(w * (parity ? 0.52 : 0.60)));
      fillRect(image, left, yy, Math.max(1, Math.floor(w * 0.30)),
          Math.max(1, Math.floor(step / 3)), 0xfff2ecff);
      fillRect(image, right, yy + Math.max(1, Math.floor(step / 2)),
          Math.max(1, Math.floor(w * 0.28)), Math.max(1, Math.floor(step / 3)), 0xffb986ff);
    }
    return;
  }
  const center = y + Math.floor(h / 2);
  fillRect(image, x, center - Math.max(1, Math.floor(h / 5)), w,
      Math.max(1, Math.floor(h / 3)), 0xff8f55ff);
  const step = Math.max(4, Math.floor(w / 7));
  for (let xx = x + 1; xx < x + w - 1; xx += step) {
    fillRect(image, xx, y + 1, Math.max(1, Math.floor(step / 3)), h - 2, 0xffedeaff);
  }
}

function drawShoulderSurfacePattern(image, rect) {
  if (rect.w < 5 || rect.h < 3) {
    return;
  }
  const horizontal = rect.w >= rect.h;
  const long = horizontal ? rect.w : rect.h;
  const short = horizontal ? rect.h : rect.w;
  const seam = Math.max(1, Math.floor(short / 4));
  const edge = Math.max(1, Math.floor(short / 6));
  if (horizontal) {
    fillRect(image, rect.x, rect.y + edge, rect.w, seam, 0xff171321);
    fillRect(image, rect.x, rect.y + rect.h - edge - seam, rect.w, seam, 0xff171321);
    for (let x = rect.x + Math.max(3, Math.floor(long / 5)); x < rect.x + rect.w - 2; x += Math.max(4, Math.floor(long / 4))) {
      fillRect(image, x, rect.y + 1, 1, Math.max(1, rect.h - 2), 0xff211a31);
    }
    return;
  }
  fillRect(image, rect.x + edge, rect.y, seam, rect.h, 0xff171321);
  fillRect(image, rect.x + rect.w - edge - seam, rect.y, seam, rect.h, 0xff171321);
  for (let y = rect.y + Math.max(3, Math.floor(long / 5)); y < rect.y + rect.h - 2; y += Math.max(4, Math.floor(long / 4))) {
    fillRect(image, rect.x + 1, y, Math.max(1, rect.w - 2), 1, 0xff211a31);
  }
}

function rotatedExtents(part) {
  const yaw = (part.yaw || 0) * Math.PI / 180;
  const pitch = (part.pitch || 0) * Math.PI / 180;
  const roll = (part.roll || 0) * Math.PI / 180;
  if (!yaw && !pitch && !roll) {
    return { ex: part.sx, ey: part.sy, ez: part.sz };
  }
  // World AABB of a box rotated by R = Ry(yaw)·Rx(pitch)·Rz(roll), matching
  // RiftCuboidRenderer's mulPose order: extent_i = Σ_j |R_ij| · size_j.
  const cy = Math.cos(yaw); const sy = Math.sin(yaw);
  const cx = Math.cos(pitch); const sx = Math.sin(pitch);
  const cz = Math.cos(roll); const sz = Math.sin(roll);
  const r00 = cy * cz + sy * sx * sz;
  const r01 = -cy * sz + sy * sx * cz;
  const r02 = sy * cx;
  const r10 = cx * sz;
  const r11 = cx * cz;
  const r12 = -sx;
  const r20 = -sy * cz + cy * sx * sz;
  const r21 = sy * sz + cy * sx * cz;
  const r22 = cy * cx;
  return {
    ex: Math.abs(r00) * part.sx + Math.abs(r01) * part.sy + Math.abs(r02) * part.sz,
    ey: Math.abs(r10) * part.sx + Math.abs(r11) * part.sy + Math.abs(r12) * part.sz,
    ez: Math.abs(r20) * part.sx + Math.abs(r21) * part.sy + Math.abs(r22) * part.sz,
  };
}

function rectFor(part, projection, cx, cy, scale) {
  const { ex, ey, ez } = rotatedExtents(part);
  let px;
  let py;
  let sx;
  let sy;
  if (projection === 'top') {
    px = part.x;
    py = part.z;
    sx = ex;
    sy = ez;
    return {
      x: Math.round(cx + (px - sx / 2) * scale),
      y: Math.round(cy - 4.8 * scale + (py - sy / 2) * scale),
      w: Math.max(1, Math.round(sx * scale)),
      h: Math.max(1, Math.round(sy * scale)),
    };
  }
  if (projection === 'side') {
    px = part.z;
    py = part.y;
    sx = ez;
    sy = ey;
    return {
      x: Math.round(cx + (px - sx / 2) * scale),
      y: Math.round(cy - (py + sy / 2) * scale),
      w: Math.max(1, Math.round(sx * scale)),
      h: Math.max(1, Math.round(sy * scale)),
    };
  }
  px = part.x;
  py = part.y;
  sx = ex;
  sy = ey;
  return {
    x: Math.round(cx + (px - sx / 2) * scale),
    y: Math.round(cy - (py + sy / 2) * scale),
    w: Math.max(1, Math.round(sx * scale)),
    h: Math.max(1, Math.round(sy * scale)),
  };
}

function drawAxisBox(image, cx, cy, scale, projection) {
  const left = Math.round(cx - 4.5 * scale);
  const right = Math.round(cx + 4.5 * scale);
  const top = projection === 'top' ? Math.round(cy - 9.3 * scale) : Math.round(cy - 9 * scale);
  const bottom = projection === 'top' ? Math.round(cy - 0.3 * scale) : Math.round(cy);
  strokeRect(image, left, top, right - left, bottom - top, 0xffd24a43);
}

function filter(parts, tags) {
  return parts.filter((part) => tags.some((tag) => part.tags.has(tag)));
}

function groupFilter(parts, groups) {
  return parts.filter((part) => groups.includes(part.group));
}

function depth(part, projection) {
  if (projection === 'top') {
    return part.y;
  }
  if (projection === 'side') {
    return part.x;
  }
  return part.z;
}

function rotateY(x, z, degrees) {
  const rad = degrees * Math.PI / 180;
  const sin = Math.sin(rad);
  const cos = Math.cos(rad);
  return [x * cos - z * sin, x * sin + z * cos];
}

function shade(argb, factor) {
  const a = (argb >>> 24) & 0xff;
  const r = clamp(((argb >>> 16) & 0xff) * factor);
  const g = clamp(((argb >>> 8) & 0xff) * factor);
  const b = clamp((argb & 0xff) * factor);
  return (a << 24) | (r << 16) | (g << 8) | b;
}

function grayscale(argb) {
  const a = (argb >>> 24) & 0xff;
  const r = (argb >>> 16) & 0xff;
  const g = (argb >>> 8) & 0xff;
  const b = argb & 0xff;
  const y = clamp(r * 0.2126 + g * 0.7152 + b * 0.0722);
  return (a << 24) | (y << 16) | (y << 8) | y;
}

function makeImage(w, h, bg) {
  const data = Buffer.alloc(w * h * 4);
  const image = { w, h, data };
  fillRect(image, 0, 0, w, h, bg);
  return image;
}

function fillRect(image, x, y, w, h, color) {
  const x0 = Math.max(0, Math.floor(x));
  const y0 = Math.max(0, Math.floor(y));
  const x1 = Math.min(image.w, Math.ceil(x + w));
  const y1 = Math.min(image.h, Math.ceil(y + h));
  for (let yy = y0; yy < y1; yy++) {
    for (let xx = x0; xx < x1; xx++) {
      setPixel(image, xx, yy, color);
    }
  }
}

function strokeRect(image, x, y, w, h, color) {
  fillRect(image, x, y, w, 1, color);
  fillRect(image, x, y + h - 1, w, 1, color);
  fillRect(image, x, y, 1, h, color);
  fillRect(image, x + w - 1, y, 1, h, color);
}

function drawText(image, x, y, text, color) {
  let cursor = x;
  for (const ch of text.toUpperCase()) {
    drawGlyph(image, cursor, y, ch, color);
    cursor += 6;
  }
}

function drawGlyph(image, x, y, ch, color) {
  const glyph = FONT[ch] || FONT['?'];
  for (let row = 0; row < glyph.length; row++) {
    const bits = glyph[row];
    for (let col = 0; col < 5; col++) {
      if (bits[col] === '1') {
        fillRect(image, x + col, y + row, 1, 1, color);
      }
    }
  }
}

function setPixel(image, x, y, color) {
  const i = (y * image.w + x) * 4;
  image.data[i] = (color >>> 16) & 0xff;
  image.data[i + 1] = (color >>> 8) & 0xff;
  image.data[i + 2] = color & 0xff;
  image.data[i + 3] = (color >>> 24) & 0xff;
}

function encodePng(image) {
  const chunks = [];
  const raw = Buffer.alloc((image.w * 4 + 1) * image.h);
  for (let y = 0; y < image.h; y++) {
    const rowStart = y * (image.w * 4 + 1);
    raw[rowStart] = 0;
    image.data.copy(raw, rowStart + 1, y * image.w * 4, (y + 1) * image.w * 4);
  }
  chunks.push(chunk('IHDR', ihdr(image.w, image.h)));
  chunks.push(chunk('IDAT', zlib.deflateSync(raw)));
  chunks.push(chunk('IEND', Buffer.alloc(0)));
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), ...chunks]);
}

function ihdr(w, h) {
  const b = Buffer.alloc(13);
  b.writeUInt32BE(w, 0);
  b.writeUInt32BE(h, 4);
  b[8] = 8;
  b[9] = 6;
  b[10] = 0;
  b[11] = 0;
  b[12] = 0;
  return b;
}

function chunk(type, data) {
  const typeBuf = Buffer.from(type);
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc(Buffer.concat([typeBuf, data])) >>> 0, 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function crc(buf) {
  let c = 0xffffffff;
  for (const byte of buf) {
    c ^= byte;
    for (let k = 0; k < 8; k++) {
      c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

function ensureDir(dir) {
  fs.mkdirSync(dir, { recursive: true });
}

function str(name, fallback) {
  return args[name] === undefined ? fallback : args[name];
}

function num(name, fallback) {
  return args[name] === undefined ? fallback : Number(args[name]);
}

function clamp(value) {
  return Math.max(0, Math.min(255, Math.round(value)));
}

const FONT = {
  ' ': ['00000', '00000', '00000', '00000', '00000', '00000', '00000'],
  '?': ['11110', '00010', '00100', '01000', '01000', '00000', '01000'],
  ':': ['00000', '01000', '01000', '00000', '01000', '01000', '00000'],
  '/': ['00001', '00010', '00100', '01000', '10000', '00000', '00000'],
  '+': ['00000', '00100', '00100', '11111', '00100', '00100', '00000'],
  '-': ['00000', '00000', '00000', '11111', '00000', '00000', '00000'],
  '0': ['01110', '10001', '10011', '10101', '11001', '10001', '01110'],
  '1': ['00100', '01100', '00100', '00100', '00100', '00100', '01110'],
  '2': ['01110', '10001', '00001', '00010', '00100', '01000', '11111'],
  '3': ['11110', '00001', '00001', '01110', '00001', '00001', '11110'],
  '4': ['00010', '00110', '01010', '10010', '11111', '00010', '00010'],
  '5': ['11111', '10000', '10000', '11110', '00001', '00001', '11110'],
  '6': ['01110', '10000', '10000', '11110', '10001', '10001', '01110'],
  '7': ['11111', '00001', '00010', '00100', '01000', '01000', '01000'],
  '8': ['01110', '10001', '10001', '01110', '10001', '10001', '01110'],
  '9': ['01110', '10001', '10001', '01111', '00001', '00001', '01110'],
  A: ['01110', '10001', '10001', '11111', '10001', '10001', '10001'],
  B: ['11110', '10001', '10001', '11110', '10001', '10001', '11110'],
  C: ['01111', '10000', '10000', '10000', '10000', '10000', '01111'],
  D: ['11110', '10001', '10001', '10001', '10001', '10001', '11110'],
  E: ['11111', '10000', '10000', '11110', '10000', '10000', '11111'],
  F: ['11111', '10000', '10000', '11110', '10000', '10000', '10000'],
  G: ['01111', '10000', '10000', '10111', '10001', '10001', '01111'],
  H: ['10001', '10001', '10001', '11111', '10001', '10001', '10001'],
  I: ['11111', '00100', '00100', '00100', '00100', '00100', '11111'],
  J: ['00111', '00010', '00010', '00010', '00010', '10010', '01100'],
  K: ['10001', '10010', '10100', '11000', '10100', '10010', '10001'],
  L: ['10000', '10000', '10000', '10000', '10000', '10000', '11111'],
  M: ['10001', '11011', '10101', '10101', '10001', '10001', '10001'],
  N: ['10001', '11001', '10101', '10011', '10001', '10001', '10001'],
  O: ['01110', '10001', '10001', '10001', '10001', '10001', '01110'],
  P: ['11110', '10001', '10001', '11110', '10000', '10000', '10000'],
  Q: ['01110', '10001', '10001', '10001', '10101', '10010', '01101'],
  R: ['11110', '10001', '10001', '11110', '10100', '10010', '10001'],
  S: ['01111', '10000', '10000', '01110', '00001', '00001', '11110'],
  T: ['11111', '00100', '00100', '00100', '00100', '00100', '00100'],
  U: ['10001', '10001', '10001', '10001', '10001', '10001', '01110'],
  V: ['10001', '10001', '10001', '10001', '10001', '01010', '00100'],
  W: ['10001', '10001', '10001', '10101', '10101', '10101', '01010'],
  X: ['10001', '10001', '01010', '00100', '01010', '10001', '10001'],
  Y: ['10001', '10001', '01010', '00100', '00100', '00100', '00100'],
  Z: ['11111', '00001', '00010', '00100', '01000', '10000', '11111'],
};

main();
