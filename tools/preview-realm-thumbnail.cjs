// 门内世界缩略图的离线对照台（零依赖）：合成四个世界 -> 按 4 格 1 样本取样 -> 用「现状管线」与
// 「新管线」各渲一遍 -> 出对照 PNG 与数字报告。改 Java 里的常量前先在这里看数字。
//
// 用法：node tools/preview-realm-thumbnail.cjs
// 产物：build/realm-thumbnail/compare.png（每个世界一行：现状 / 新管线逐行 / 合并2格均值 / 合并2格取大）
//       build/realm-thumbnail/metrics.json
//
// ⚠️ 这里的 PARAMS / 管线必须与 src/main/java/com/arsenalgraft/client/render/RealmSandboxMesh.java 对齐；
//    实机断言才是真源，本脚本只负责「改之前先看数字」。
'use strict';
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const OUT_DIR = path.join(__dirname, '..', 'build', 'realm-thumbnail');

const PARAMS = {
  window: 24,          // 门内取样窗边长（格）
  step: 4,             // 界域取样步长（世界方块）
  apertureW: 4.06,     // 门洞净宽
  apertureH: 2.90,     // 门洞净高
  depth: 1.15,         // 整幅地图往后铺多远（受门框厚度约束，不再增大）
  band: 0.88,          // 近沿到远沿的高差（现状）
  baseY: 0.14,
  nearZ: -0.30,
  pitchDeg: 37.4,      // atan(band/depth)
  // ---- 现状管线 ----
  old: { exagPerCell: 18, cap: 0.62, smoothPasses: 2, smoothSelf: 0.58, haze: 0.62, edgeHaze: 0.80, edgeFade: 2.2 },
  // ---- 新管线 ----
  fresh: {
    band: 1.02,            // 每行在屏幕上更高 => 少一点「横条纹」
    scalePerBlock: 0.055,  // 1 格起伏 = 多少沙盘单位（绝对尺度，不再按窗内极差归一化）
    kneeBlocks: 8,         // 超过这个起伏进软拐点
    cap: 0.62,
    compress: 0.55,        // 拐点以上的压缩强度（越小压得越狠）
    smoothPasses: 1, smoothSelf: 0.72,
    hazeMax: 0.35, hazePow: 1.2, edgeFade: 0.9,
  },
};

// ---------------------------------------------------------------- PNG 输出
function crc32(bytes) {
  let c, table = [];
  for (let n = 0; n < 256; n++) { c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; table[n] = c >>> 0; }
  let crc = 0xFFFFFFFF;
  for (const b of bytes) crc = table[(crc ^ b) & 0xFF] ^ (crc >>> 8);
  return (crc ^ 0xFFFFFFFF) >>> 0;
}
function chunk(type, data) {
  const length = Buffer.alloc(4); length.writeUInt32BE(data.length);
  const head = Buffer.from(type, 'ascii');
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(Buffer.concat([head, data])));
  return Buffer.concat([length, head, data, crc]);
}
function writePng(file, width, height, rgb) {
  const raw = Buffer.alloc((width * 3 + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (width * 3 + 1)] = 0;
    rgb.copy(raw, y * (width * 3 + 1) + 1, y * width * 3, (y + 1) * width * 3);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; ihdr[9] = 2;
  fs.writeFileSync(file, Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

// ---------------------------------------------------------------- 噪声与合成世界
function hash2(x, y, seed) {
  let n = (x * 374761393 + y * 668265263 + seed * 1013904223) | 0;
  n = ((n ^ (n >>> 13)) * 1274126177) | 0;
  return ((n ^ (n >>> 16)) >>> 0) / 4294967296;
}
function valueNoise(x, y, seed) {
  const xi = Math.floor(x), yi = Math.floor(y), xf = x - xi, yf = y - yi;
  const u = xf * xf * (3 - 2 * xf), v = yf * yf * (3 - 2 * yf);
  const a = hash2(xi, yi, seed), b = hash2(xi + 1, yi, seed);
  const c = hash2(xi, yi + 1, seed), d = hash2(xi + 1, yi + 1, seed);
  return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
}
function fbm(x, y, seed, octaves) {
  let value = 0, amplitude = 0.5, frequency = 1, total = 0;
  for (let i = 0; i < octaves; i++) {
    value += amplitude * valueNoise(x * frequency, y * frequency, seed + i * 17);
    total += amplitude; amplitude *= 0.5; frequency *= 2;
  }
  return value / total;
}

const FINE = 128;                 // 合成世界按 1 格 1 样本生成
const CENTER = FINE / 2;

/** 四个世界：密林、平原湖、雪山脊、虚空家园。返回 1 格 1 样本的高度/材质/光照。 */
function buildWorld(kind) {
  const height = new Float32Array(FINE * FINE);
  const material = new Array(FINE * FINE);
  const light = new Float32Array(FINE * FINE);
  for (let z = 0; z < FINE; z++) for (let x = 0; x < FINE; x++) {
    const at = z * FINE + x;
    const continent = fbm(x / 46, z / 46, 7, 4);
    const ridge = fbm(x / 23, z / 23, 31, 3);
    const patch = fbm(x / 7, z / 7, 71, 2);
    const r = Math.hypot(x - CENTER, z - CENTER);
    let h, mat;
    if (kind === 'forest') {
      h = 64 + continent * 16 + Math.max(0, ridge - 0.58) * 44;
      const river = Math.abs(fbm(x / 14, z / 14, 53, 2) - 0.5);
      if (river < 0.018) h = 61;
      if (h < 61.5) mat = 'water';
      else if (h < 63) mat = 'sand';
      else if (patch > 0.60 && h > 64) mat = 'leaves';
      else if (h > 92) mat = 'snow';
      else if (ridge > 0.76 && h > 80) mat = 'stone';
      else mat = 'grass';
      if (r < 7) { h = 66; mat = 'plank'; }                 // 业主营地
      else if (r < 11 && patch > 0.45) mat = 'path';
    } else if (kind === 'plains') {
      h = 63 + continent * 3.4 + Math.max(0, ridge - 0.72) * 7;
      const lake = Math.hypot(x - 40, z - 86) < 16 && Math.hypot(x - 40, z - 86) > 12.5;
      if (lake) h = 60.5;
      if (h < 61.4) mat = 'water';
      else if (h < 62.4) mat = 'sand';
      else if (patch > 0.74) mat = 'leaves';
      else mat = 'grass';
      if (r < 6) { h = 64; mat = 'plank'; }
    } else if (kind === 'flatland') {
      // 真·平坦：整窗起伏只有两三格（对照台里那个「平原」其实有 4.9 格起伏，不够平）
      h = 64 + continent * 1.4 + Math.max(0, ridge - 0.80) * 2.2;
      if (h < 63.2) mat = 'water';
      else if (patch > 0.86) mat = 'leaves';
      else mat = 'grass';
      if (r < 6) { h = 65; mat = 'plank'; }
    } else if (kind === 'mountain') {
      h = 58 + Math.max(0, ridge - 0.34) * 92 + continent * 6;
      if (h > 108) mat = 'snow';
      else if (h > 92) mat = 'stone';
      else if (patch > 0.78 && h < 88) mat = 'leaves';
      else mat = 'grass';
    } else {                                                // void：只有门口一块平台
      if (r < 12) { h = 64; mat = 'plank'; }
      else if (r < 13.5) { h = 64; mat = 'stone'; }
      else { h = 64; mat = 'air'; }
    }
    height[at] = h; material[at] = mat;
    light[at] = mat === 'water' ? 9 : mat === 'snow' ? 13 : mat === 'stone' ? 7 : mat === 'leaves' ? 5 : 11;
  }
  return { kind, height, material, light };
}

/** 模拟服务端：以 (cx,cz) 为中心按 step 取窗口，地表取「自上而下第一个有碰撞面的方块」。 */
function survey(world, cx, cz) {
  const n = PARAMS.window, step = PARAMS.step;
  const half = (n - 1) / 2;
  const height = new Float32Array(n * n), light = new Float32Array(n * n);
  const material = new Array(n * n);
  for (let gz = 0; gz < n; gz++) for (let gx = 0; gx < n; gx++) {
    const wx = Math.round(cx + (gx - half) * step), wz = Math.round(cz + (gz - half) * step);
    const at = gz * n + gx;
    if (wx < 0 || wz < 0 || wx >= FINE || wz >= FINE) { material[at] = 'air'; continue; }
    const src = wz * FINE + wx;
    material[at] = world.material[src];
    height[at] = world.height[src];
    light[at] = world.light[src];
  }
  return { height, material, light, n, step, kind: world.kind };
}

// ---------------------------------------------------------------- 渲染
const CANOPY = new Set(['leaves', 'log']);
const COLORS = {
  water: [63, 118, 228], sand: [219, 211, 160], grass: [106, 155, 60], leaves: [62, 106, 38],
  stone: [138, 138, 138], snow: [240, 248, 255], plank: [176, 138, 90], path: [156, 138, 110],
  air: [32, 38, 47], log: [104, 78, 46],
};
const TINT = { forest: [86, 150, 62], plains: [122, 170, 74], mountain: [128, 156, 96], void: [110, 158, 70] };

function shade(rgb, f) { return rgb.map((c) => Math.max(0, Math.min(255, Math.round(c * f)))); }
function mix(a, b, t) { return a.map((c, i) => Math.round(c + (b[i] - c) * t)); }

/** 地面高度场：树冠格不参与，用邻域地面格中位补齐（免得树把地形顶起来）。 */
function groundField(cells, n) {
  const ground = new Float32Array(n * n).fill(NaN);
  for (let i = 0; i < n * n; i++) if (!CANOPY.has(cells.material[i])) ground[i] = cells.height[i];
  const out = new Float32Array(n * n);
  for (let gz = 0; gz < n; gz++) for (let gx = 0; gx < n; gx++) {
    const i = gz * n + gx;
    if (!Number.isNaN(ground[i])) { out[i] = ground[i]; continue; }
    const near = [];
    for (let dz = -2; dz <= 2; dz++) for (let dx = -2; dx <= 2; dx++) {
      const x = gx + dx, z = gz + dz;
      if (x < 0 || z < 0 || x >= n || z >= n) continue;
      const v = ground[z * n + x];
      if (!Number.isNaN(v)) near.push(v);
    }
    near.sort((a, b) => a - b);
    out[i] = near.length ? near[(near.length - 1) >> 1] : cells.height[i];
  }
  return out;
}

function smooth(field, n, passes, self) {
  const copy = new Float32Array(field.length);
  for (let p = 0; p < passes; p++) {
    copy.set(field);
    for (let gz = 0; gz < n; gz++) for (let gx = 0; gx < n; gx++) {
      const i = gz * n + gx;
      let sum = 0, found = 0;
      if (gx > 0) { sum += copy[i - 1]; found++; }
      if (gx < n - 1) { sum += copy[i + 1]; found++; }
      if (gz > 0) { sum += copy[i - n]; found++; }
      if (gz < n - 1) { sum += copy[i + n]; found++; }
      if (found) field[i] = copy[i] * self + (sum / found) * (1 - self);
    }
  }
  return field;
}

/** 现状管线：按窗内极差归一化 + 两次平滑 + 固定天幕 + 重雾。 */
function pipelineOld(cells) {
  const n = cells.n;
  let minH = Infinity, maxH = -Infinity, lit = 0, litSum = 0;
  for (let i = 0; i < n * n; i++) {
    if (cells.material[i] === 'air') continue;
    minH = Math.min(minH, cells.height[i]); maxH = Math.max(maxH, cells.height[i]);
    lit++; litSum += cells.light[i] / 15;
  }
  const unitU = PARAMS.apertureW / n;
  const scale = Math.min(PARAMS.old.exagPerCell * unitU / cells.step, PARAMS.old.cap / Math.max(1, maxH - minH));
  const lift = new Float32Array(n * n);
  for (let i = 0; i < n * n; i++) lift[i] = cells.material[i] === 'air' ? 0 : (cells.height[i] - minH) * scale;
  smooth(lift, n, PARAMS.old.smoothPasses, PARAMS.old.smoothSelf);
  const lightFactor = lit ? litSum / lit : 1;
  const sky = { top: [91, 143, 212], horizon: [240, 221, 190], haze: [198, 216, 230], dim: 0.62 + 0.38 * lightFactor };
  const haze = new Float32Array(n * n);
  for (let gz = 0; gz < n; gz++) for (let gx = 0; gx < n; gx++) {
    const i = gz * n + gx, row = n - 1 - gz;
    const depth = row / Math.max(1, n - 1);
    const edge = Math.min(Math.min(gx, n - 1 - gx), Math.min(gz, n - 1 - gz));
    const air = depth + PARAMS.old.edgeHaze * Math.max(0, 1 - edge / PARAMS.old.edgeFade);
    haze[i] = Math.min(0.92, PARAMS.old.haze * Math.pow(Math.max(0, air), 1.35));
  }
  return { lift, haze, sky, unitU, n, band: PARAMS.band, scale, rowMerge: 1, mergeMode: 'mean', canopy: null,
    count: { canopy: 0, canopyTop: 0, ground: null } };
}

/** 新管线：绝对尺度 + 软拐点 + 树冠单独成层 + 轻保边平滑 + 大气透视 + 世界自己的天幕。 */
function pipelineFresh(cells, rowMerge, mergeMode) {
  const n = cells.n;
  const ground = groundField(cells, n);
  let minH = Infinity;
  for (let i = 0; i < n * n; i++) if (cells.material[i] !== 'air') minH = Math.min(minH, ground[i]);
  if (!Number.isFinite(minH)) minH = 0;

  // 绝对尺度：1 格起伏固定对应多少沙盘单位，超出拐点的部分按指数压缩，因此「平的就是平的」。
  const p = PARAMS.fresh;
  const raw = (h) => {
    const blocks = Math.max(0, h - minH);
    const linear = Math.min(blocks, p.kneeBlocks) * p.scalePerBlock;
    const excess = Math.max(0, blocks - p.kneeBlocks) * p.scalePerBlock;
    const kneeValue = Math.min(p.cap, p.kneeBlocks * p.scalePerBlock);
    return Math.min(p.cap, linear + (p.cap - kneeValue) * (1 - Math.exp(-excess * p.compress)) * 0.999);
  };
  const lift = new Float32Array(n * n);
  for (let i = 0; i < n * n; i++) lift[i] = cells.material[i] === 'air' ? 0 : raw(ground[i]);
  smooth(lift, n, p.smoothPasses, p.smoothSelf);

  // 树冠：离地一层小盒，高度取「自己那一列的高度 - 地面高度」，夹在 0.10~0.28。
  const canopy = new Float32Array(n * n);
  let canopyCells = 0, canopyTop = 0;
  for (let i = 0; i < n * n; i++) {
    if (!CANOPY.has(cells.material[i])) continue;
    const above = Math.max(0, cells.height[i] - ground[i]);
    const boxH = Math.max(0.10, Math.min(0.28, above * p.scalePerBlock * 2.2));
    canopy[i] = boxH; canopyCells++; canopyTop = Math.max(canopyTop, boxH);
  }

  // 世界自己的天幕/雾色：由该世界的统计推出来（水多偏青、雪多偏冷白、沙石多偏暖尘、树多偏湿绿）。
  let water = 0, snow = 0, sand = 0, tree = 0, stone = 0, lit = 0, litSum = 0, total = 0;
  for (let i = 0; i < n * n; i++) {
    const m = cells.material[i];
    if (m === 'air') continue;
    total++;
    if (m === 'water') water++;
    else if (m === 'snow') snow++;
    else if (m === 'sand') sand++;
    else if (m === 'stone') stone++;
    else if (CANOPY.has(m)) tree++;
    litSum += cells.light[i] / 15;
  }
  const litFrac = total ? litSum / total : 0;
  const tint = TINT[cells.kind] || TINT.plains;
  const f = (v) => total ? v / total : 0;
  const cool = [176, 206, 236], warm = [244, 214, 176], white = [246, 250, 255], deep = [96, 150, 214];
  let horizon = mix(warm, white, Math.min(1, f(snow) * 3.2));
  horizon = mix(horizon, [206, 226, 234], Math.min(0.6, f(water) * 2.2));
  let top = mix(deep, [150, 190, 232], Math.min(0.7, f(sand) * 2.4 + f(snow) * 1.4));
  top = mix(top, shade(tint, 0.82), Math.min(0.45, f(tree) * 0.8));
  const hazeRgb = mix(horizon, cool, 0.35);
  const sky = { top, horizon, haze: hazeRgb, dim: 0.55 + 0.45 * litFrac };

  const haze = new Float32Array(n * n);
  for (let gz = 0; gz < n; gz++) for (let gx = 0; gx < n; gx++) {
    const i = gz * n + gx, row = n - 1 - gz;
    const depth = row / Math.max(1, n - 1);
    const edge = Math.min(Math.min(gx, n - 1 - gx), Math.min(gz, n - 1 - gz));
    const valley = 1 - Math.min(1, lift[i] / Math.max(0.05, p.cap)) * 0.55;   // 高处更清、谷底更雾
    const air = depth * valley + Math.max(0, 1 - edge / p.edgeFade) * 0.45;
    haze[i] = Math.min(p.hazeMax, p.hazeMax * Math.pow(Math.max(0, air), p.hazePow));
  }
  return { lift, haze, sky, unitU: PARAMS.apertureW / n, n, band: p.band, canopy, rowMerge, mergeMode,
    count: { canopy: canopyCells, canopyTop, ground } };
}

/** 四个方案：现状 / 新管线逐行 / 合并2格均值 / 合并2格取大。 */
const COLUMNS = ['old', 'fresh', 'mergedMean', 'mergedMax'];
const COLUMN_SPEC = { old: null, fresh: [1, 'mean'], mergedMean: [2, 'mean'], mergedMax: [2, 'max'] };

function renderRow(world, cells, px0, py0, panelW, panelH, canvas, canvasW) {
  const out = {};
  COLUMNS.forEach((column, index) => {
    const spec = COLUMN_SPEC[column];
    const plan = spec === null ? pipelineOld(cells) : pipelineFresh(cells, spec[0], spec[1]);
    const ox = px0 + index * (panelW + 6);
    drawPanel(world, cells, plan, ox, py0, panelW, panelH, canvas, canvasW);
    out[column] = plan;
  });
  return out;
}

function drawPanel(world, cells, plan, ox, oy, w, h, canvas, canvasW) {
  const n = plan.n;
  const merge = plan.rowMerge || 1;
  const rows = Math.ceil(n / merge);
  const scale = Math.min(w / PARAMS.apertureW, h / PARAMS.apertureH);
  const pitch = Math.atan(plan.band / PARAMS.depth);
  const put = (px, py, rgb) => {
    px |= 0; py |= 0;
    if (px < 0 || py < 0 || px >= canvasW) return;
    const at = (py * canvasW + px) * 3;
    if (at < 0 || at + 2 >= canvas.length) return;
    canvas[at] = rgb[0]; canvas[at + 1] = rgb[1]; canvas[at + 2] = rgb[2];
  };
  const quad = (pts, rgb) => {
    const ys = pts.map((p) => p[1]);
    const yMin = Math.max(0, Math.ceil(Math.min(...ys))), yMax = Math.min(oy + h - 1, Math.floor(Math.max(...ys)));
    for (let y = yMin; y <= yMax; y++) {
      const xs = [];
      for (let k = 0; k < pts.length; k++) {
        const a = pts[k], b = pts[(k + 1) % pts.length];
        if ((a[1] <= y && b[1] > y) || (b[1] <= y && a[1] > y)) xs.push(a[0] + (y - a[1]) / (b[1] - a[1]) * (b[0] - a[0]));
      }
      if (xs.length < 2) continue;
      xs.sort((p, q) => p - q);
      for (let x = Math.max(ox, Math.ceil(xs[0])); x <= Math.min(ox + w - 1, Math.floor(xs[xs.length - 1])); x++) put(x, y, rgb);
    }
  };
  const sx = (x) => ox + w / 2 + x * scale;
  const sy = (y, z) => oy + h - (y * Math.cos(pitch) - z * Math.sin(pitch)) * scale;

  // 天幕：地平线在画面中段，往上过渡到天顶色。
  const horizonY = oy + h * 0.42;
  for (let y = oy; y < oy + h; y++) {
    const t = Math.min(1, Math.max(0, (horizonY - y) / Math.max(1, horizonY - oy)));
    const rgb = shade(mix(plan.sky.horizon, plan.sky.top, Math.pow(t, 0.72)), plan.sky.dim);
    for (let x = ox; x < ox + w; x++) put(x, y, rgb);
  }

  // 先按绘制行算出「台地高度」：合并行取均值或最大值，保证落差面比较的是真正画出来的那一行。
  const half = PARAMS.apertureW * 0.5, unitU = plan.unitU;
  const unitZ = PARAMS.depth / n, unitY = plan.band / n, base = PARAMS.baseY, nearZ = PARAMS.nearZ;
  const terr = [];
  for (let row = 0; row < rows; row++) {
    const band = [];
    for (let gx = 0; gx < n; gx++) {
      let sum = 0, count = 0, best = 0, near = 0;
      for (let k = 0; k < merge; k++) {
        const gz = n - 1 - row * merge - k;
        if (gz < 0) continue;
        const v = plan.lift[gz * n + gx];
        sum += v; count++;
        if (k === 0) near = v;
        best = Math.max(best, v);
      }
      band.push(plan.mergeMode === 'max' ? best : (count ? sum / count : near));
    }
    terr.push(band);
  }

  for (let row = rows - 1; row >= 0; row--) {                    // 远 -> 近
    const zN = nearZ - row * unitZ * merge;
    const zF = zN - unitZ * merge;
    const yBaseN = base + row * unitY * merge;
    const yBaseF = yBaseN + unitY * merge;
    for (let gx = 0; gx < n; gx++) {
      const gz = n - 1 - row * merge;
      if (gz < 0) continue;
      const i = gz * n + gx, mat = cells.material[i];
      const x0 = -half + gx * unitU, x1 = x0 + unitU;
      const lift = terr[row][gx];
      const yN = yBaseN + lift, yF = yBaseF + lift;
      let rgb = COLORS[mat] || COLORS.grass;
      if (mat === 'grass' || mat === 'leaves') rgb = mix(rgb, TINT[cells.kind] || TINT.plains, 0.45);
      if (mat === 'water') rgb = mix(COLORS.water, plan.sky.haze, 0.15);
      rgb = shade(rgb, 0.84 + 0.16 * (cells.light[i] / 15));
      const haz = plan.haze[i];
      const topRgb = mix(rgb, shade(plan.sky.haze, plan.sky.dim), haz);

      for (const side of [-1, 1]) {                              // 左右纵向崖面
        const nb = side < 0 ? (gx > 0 ? terr[row][gx - 1] : -1) : (gx + 1 < n ? terr[row][gx + 1] : -1);
        if (nb >= 0 && lift <= nb + 0.004) continue;
        const bx = side < 0 ? x0 : x1;
        const bottomN = nb < 0 ? base - 0.34 : yBaseN + nb, bottomF = nb < 0 ? base - 0.34 : yBaseF + nb;
        quad([[sx(bx), sy(bottomN, zN)], [sx(bx), sy(bottomF, zF)], [sx(bx), sy(yF, zF)], [sx(bx), sy(yN, zN)]],
          shade(topRgb, 0.66));
      }
      quad([[sx(x0), sy(yN, zN)], [sx(x1), sy(yN, zN)], [sx(x1), sy(yF, zF)], [sx(x0), sy(yF, zF)]], topRgb);
      const frontLift = row > 0 ? terr[row - 1][gx] : -1;        // 前方＝更近的那一绘制行
      if (frontLift < 0 || lift > frontLift + 0.004) {
        const bottom = frontLift < 0 ? base - 0.34 : yBaseN + frontLift;
        quad([[sx(x0), sy(bottom, zN)], [sx(x1), sy(bottom, zN)], [sx(x1), sy(yN, zN)], [sx(x0), sy(yN, zN)]],
          shade(topRgb, 0.60));
      }
      if (plan.canopy && plan.canopy[i] > 0) {                   // 树冠层：离地小盒
        const cy0 = yBaseN + lift + 0.045, cy1 = cy0 + plan.canopy[i];
        const canRgb = shade(mix(COLORS.leaves, TINT[cells.kind] || TINT.plains, 0.35), 0.92);
        const canRgbH = mix(canRgb, shade(plan.sky.haze, plan.sky.dim), haz * 0.5);
        quad([[sx(x0), sy(cy0, zN)], [sx(x1), sy(cy0, zN)], [sx(x1), sy(cy0, zF)], [sx(x0), sy(cy0, zF)]], shade(canRgbH, 0.7));
        quad([[sx(x0), sy(cy0, zN)], [sx(x1), sy(cy0, zN)], [sx(x1), sy(cy1, zN)], [sx(x0), sy(cy1, zN)]], shade(canRgb, 0.58));
        quad([[sx(x0), sy(cy1, zN)], [sx(x1), sy(cy1, zN)], [sx(x1), sy(cy1, zF)], [sx(x0), sy(cy1, zF)]], canRgbH);
        quad([[sx(x0), sy(cy1, zF)], [sx(x1), sy(cy1, zF)], [sx(x1), sy(cy0, zF)], [sx(x0), sy(cy0, zF)]], shade(canRgb, 0.72));
      }
    }
  }
  // 门洞边框与「天空不该糊住地面」的对照线
  const bg = [12, 16, 20];
  for (let x = ox - 2; x < ox + w + 2; x++) { put(x, oy - 2, bg); put(x, oy + h + 1, bg); }
  for (let y = oy - 2; y < oy + h + 2; y++) { put(ox - 2, y, bg); put(ox + w + 1, y, bg); }
}

// ---------------------------------------------------------------- 主流程
function main() {
  fs.mkdirSync(OUT_DIR, { recursive: true });
  const worlds = ['forest', 'plains', 'flatland', 'mountain', 'void'].map((kind) => {
    const world = buildWorld(kind);
    return { world, cells: survey(world, CENTER, CENTER) };
  });
  const panelW = 380, panelH = 260, padX = 12, padY = 10, gapY = 8;
  const canvasW = padX * 2 + panelW * 4 + 18;
  const canvasH = padY * 2 + (panelH + gapY) * worlds.length;
  const canvas = Buffer.alloc(canvasW * canvasH * 3, 18);

  const report = { params: PARAMS, worlds: {}, identity: {} };
  worlds.forEach((entry, index) => {
    const py = padY + index * (panelH + gapY);
    const drawn = renderRow(entry.world, entry.cells, padX, py, panelW, panelH, canvas, canvasW);
    const std = (arr, sel) => {
      const vals = [];
      for (let i = 0; i < arr.length; i++) if (sel(i)) vals.push(arr[i]);
      if (!vals.length) return 0;
      const mean = vals.reduce((a, b) => a + b, 0) / vals.length;
      return Math.sqrt(vals.reduce((a, b) => a + (b - mean) * (b - mean), 0) / vals.length);
    };
    const range = (arr, sel) => {
      let lo = Infinity, hi = -Infinity;
      for (let i = 0; i < arr.length; i++) if (sel(i)) { lo = Math.min(lo, arr[i]); hi = Math.max(hi, arr[i]); }
      return Number.isFinite(lo) ? hi - lo : 0;
    };
    const isGround = (i) => entry.cells.material[i] !== 'air';
    let hazeMax = 0, hazeSum = 0, hazeN = 0;
    for (const v of drawn.fresh.haze) { hazeMax = Math.max(hazeMax, v); hazeSum += v; hazeN++; }
    report.worlds[entry.world.kind] = {
      reliefRangeOld: +range(drawn.old.lift, isGround).toFixed(4),
      reliefRangeFresh: +range(drawn.fresh.lift, isGround).toFixed(4),
      reliefStdFresh: +std(drawn.fresh.lift, isGround).toFixed(4),
      oldScalePerBlock: +drawn.old.scale.toFixed(4),
      hazeMaxOld: +Math.max(...drawn.old.haze).toFixed(3),
      hazeMaxFresh: +hazeMax.toFixed(3),
      hazeMeanFresh: +(hazeSum / hazeN).toFixed(3),
      canopyCells: drawn.fresh.count.canopy,
      canopyTop: +(drawn.fresh.count.canopyTop || 0).toFixed(3),
      skyTop: drawn.fresh.sky.top, skyHorizon: drawn.fresh.sky.horizon, skyHaze: drawn.fresh.sky.haze,
      oldSkyTop: drawn.old.sky.top,
    };
  });

  // 画面统计：门内地形带的亮度对比度（被雾洗掉多少）与世界之间的像素差（标识度）。
  const panelRect = (kind, column) => ({
    ox: padX + COLUMNS.indexOf(column) * (panelW + 6),
    oy: padY + worlds.findIndex((w) => w.world.kind === kind) * (panelH + gapY),
  });
  const panelStats = (kind, column) => {
    const { ox, oy } = panelRect(kind, column);
    const luma = [];
    let rSum = 0, gSum = 0, bSum = 0, satSum = 0, n = 0;
    for (let y = oy + Math.round(panelH * 0.45); y < oy + panelH; y++) for (let x = ox; x < ox + panelW; x++) {
      const at = (y * canvasW + x) * 3;
      const r = canvas[at], g = canvas[at + 1], b = canvas[at + 2];
      luma.push(0.299 * r + 0.587 * g + 0.114 * b);
      satSum += Math.max(r, g, b) - Math.min(r, g, b);
      rSum += r; gSum += g; bSum += b; n++;
    }
    const mean = luma.reduce((a, b) => a + b, 0) / luma.length;
    const sd = Math.sqrt(luma.reduce((a, b) => a + (b - mean) * (b - mean), 0) / luma.length);
    return {
      lumaMean: +mean.toFixed(1), lumaSd: +sd.toFixed(1), saturation: +(satSum / n).toFixed(1),
      rgb: [Math.round(rSum / n), Math.round(gSum / n), Math.round(bSum / n)],
    };
  };
  for (const { world } of worlds) {
    report.worlds[world.kind].panels = {};
    for (const column of COLUMNS) report.worlds[world.kind].panels[column] = panelStats(world.kind, column);
  }
  const panelPixels = (kind, column) => {
    const { ox, oy } = panelRect(kind, column);
    const pixels = [];
    for (let y = oy; y < oy + panelH; y++) for (let x = ox; x < ox + panelW; x++) {
      const at = (y * canvasW + x) * 3;
      pixels.push(canvas[at], canvas[at + 1], canvas[at + 2]);
    }
    return pixels;
  };
  const diff = (a, b) => {
    let changed = 0;
    for (let i = 0; i < a.length; i += 3) {
      if (Math.abs(a[i] - b[i]) > 24 || Math.abs(a[i + 1] - b[i + 1]) > 24 || Math.abs(a[i + 2] - b[i + 2]) > 24) changed++;
    }
    return +(changed / (a.length / 3) * 100).toFixed(1);
  };
  for (const [a, b] of [['forest', 'plains'], ['forest', 'mountain'], ['plains', 'mountain'], ['forest', 'void']]) {
    const entry = {};
    for (const column of COLUMNS) entry[column + 'Pct'] = diff(panelPixels(a, column), panelPixels(b, column));
    report.identity[a + ' vs ' + b] = entry;
  }
  const flat = report.worlds.plains, hilly = report.worlds.mountain;
  report.identity['reliefRangeRatio_mountain_over_plains'] = {
    old: +(hilly.reliefRangeOld / Math.max(0.0001, flat.reliefRangeOld)).toFixed(2),
    fresh: +(hilly.reliefRangeFresh / Math.max(0.0001, flat.reliefRangeFresh)).toFixed(2),
  };
  const flatland = report.worlds.flatland;
  report.identity['reliefRangeRatio_mountain_over_flatland'] = {
    old: +(hilly.reliefRangeOld / Math.max(0.0001, flatland.reliefRangeOld)).toFixed(2),
    fresh: +(hilly.reliefRangeFresh / Math.max(0.0001, flatland.reliefRangeFresh)).toFixed(2),
    flatlandRangeFresh: flatland.reliefRangeFresh, flatlandRangeOld: flatland.reliefRangeOld,
  };
  report.identity['contrast'] = Object.fromEntries(['forest', 'plains', 'flatland', 'mountain'].map((k) => [k,
    Object.fromEntries(COLUMNS.map((c) => [c, { sd: report.worlds[k].panels[c].lumaSd, sat: report.worlds[k].panels[c].saturation }]))]));

  writePng(path.join(OUT_DIR, 'compare.png'), canvasW, canvasH, canvas);
  fs.writeFileSync(path.join(OUT_DIR, 'metrics.json'), JSON.stringify(report, null, 2));
  console.log(JSON.stringify({ out: path.join(OUT_DIR, 'compare.png'), identity: report.identity,
    worlds: Object.fromEntries(Object.entries(report.worlds).map(([k, v]) => [k, {
      reliefRangeOld: v.reliefRangeOld, reliefRangeFresh: v.reliefRangeFresh, hazeMaxOld: v.hazeMaxOld,
      hazeMaxFresh: v.hazeMaxFresh, canopyCells: v.canopyCells, skyTop: v.skyTop,
      sd: Object.fromEntries(COLUMNS.map((c) => [c, v.panels[c].lumaSd])),
      sat: Object.fromEntries(COLUMNS.map((c) => [c, v.panels[c].saturation])),
    }])) }, null, 2));
}

main();
