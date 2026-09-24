#!/usr/bin/env node
// 界门沙盘离线预览：按 helloagents/plan/202609230545_realm-sandbox 的采样与渲染约定，
// 用合成地形渲染 4 格 1 样本的俯瞰立体模型，输出垂直夸张多档对照 PNG（零依赖）。
// 用途：在写 Java 渲染前先定"细节够不够"与垂直夸张系数，避免实机反复试。

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

function arg(name, fallback) {
    const at = process.argv.indexOf('--' + name);
    return at >= 0 && process.argv[at + 1] ? process.argv[at + 1] : fallback;
}

const OUT_DIR = arg('out', 'build/realm-sandbox-preview');
const GRID = Number(arg('grid', '192'));
const EXAGS = arg('exag', '1,3,6').split(',').map(Number);
const CELL = 2;
const WATER = 52;
const BASE = 44;

function crc32(bytes) {
    let table = crc32.table;
    if (!table) {
        table = crc32.table = new Int32Array(256);
        for (let n = 0; n < 256; n++) {
            let c = n;
            for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1;
            table[n] = c;
        }
    }
    let crc = ~0;
    for (const byte of bytes) crc = table[(crc ^ byte) & 0xFF] ^ (crc >>> 8);
    return ~crc >>> 0;
}

function chunk(type, data) {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(data.length);
    const head = Buffer.from(type, 'ascii');
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(Buffer.concat([head, data])));
    return Buffer.concat([length, head, data, crc]);
}

function writePng(file, width, height, rgb) {
    const raw = Buffer.alloc((width * 3 + 1) * height);
    for (let y = 0; y < height; y++) {
        raw[y * (width * 3 + 1)] = 0;
        rgb.copy(raw, y * (width * 3 + 1) + 1, y * width * 3, (y + 1) * width * 3);
    }
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(width, 0);
    ihdr.writeUInt32BE(height, 4);
    ihdr[8] = 8;
    ihdr[9] = 2;
    fs.writeFileSync(file, Buffer.concat([
        Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
        chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

const GLYPHS = {
    '1': ['00100', '01100', '00100', '00100', '00100', '00100', '01110'],
    '3': ['01110', '10001', '00001', '00110', '00001', '10001', '01110'],
    '6': ['00110', '01000', '10000', '11110', '10001', '10001', '01110'],
    'x': ['00000', '10001', '01010', '00100', '01010', '10001', '00000'],
};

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
        total += amplitude;
        amplitude *= 0.5;
        frequency *= 2;
    }
    return value / total;
}

const PALETTE = {
    water: [63, 118, 228], sand: [219, 211, 160], grass: [106, 155, 60], forest: [78, 122, 42],
    stone: [138, 138, 138], snow: [240, 248, 255], plank: [176, 138, 90], path: [156, 138, 110],
};

function buildTerrain() {
    const height = new Float32Array(GRID * GRID);
    const material = new Array(GRID * GRID);
    const homeX = GRID - 44, homeZ = GRID - 44;
    for (let z = 0; z < GRID; z++) {
        for (let x = 0; x < GRID; x++) {
            const at = z * GRID + x;
            const continent = fbm(x / 40, z / 40, 7, 4);
            const ridge = fbm(x / 26, z / 26, 31, 3);
            let h = 42 + continent * 30 + Math.max(0, ridge - 0.6) * 40;
            const river = Math.abs(fbm(x / 18, z / 18, 53, 2) - 0.5);
            const forest = fbm(x / 9, z / 9, 71, 2);
            if (river < 0.022) h = WATER - 1.5;
            if (forest > 0.62 && h > WATER + 2) h += 1.5;
            const toHome = Math.hypot(x - homeX, z - homeZ);
            if (toHome < 15) h = 58;
            height[at] = h;
            if (h < WATER) material[at] = 'water';
            else if (h < WATER + 2) material[at] = 'sand';
            else if (toHome < 15) material[at] = 'path';
            else if (toHome < 26 && forest > 0.5) material[at] = 'plank';
            else if (h > 80) material[at] = 'snow';
            else if (ridge > 0.72 && h > 70) material[at] = 'stone';
            else if (forest > 0.62) material[at] = 'forest';
            else material[at] = 'grass';
        }
    }
    for (let i = 0; i < 6; i++) {
        for (let j = 0; j < 4; j++) {
            const bx = homeX - 5 + i * 2, bz = homeZ - 4 + j * 2;
            const at = bz * GRID + bx;
            height[at] = 62;
            material[at] = 'plank';
        }
    }
    return { height, material, homeX, homeZ };
}

function tint(rgb, cell) {
    const jitter = (hash2(cell, cell * 31, 5) - 0.5) * 14;
    return rgb.map((c) => Math.max(0, Math.min(255, Math.round(c + jitter))));
}

function shade(rgb, factor) {
    return rgb.map((c) => Math.max(0, Math.round(c * factor)));
}

function buildPanel(terrain, exag, originX, originY, canvas, width, height) {
    const { height: heights, material, homeX, homeZ } = terrain;
    const vscale = (CELL / 4) * exag;
    const order = [];
    for (let i = 0; i < GRID * GRID; i++) order.push(i);
    order.sort((a, b) => ((a % GRID) + Math.floor(a / GRID)) - ((b % GRID) + Math.floor(b / GRID)));
    const put = (px, py, r, g, b) => {
        if (px < 0 || py < 0 || px >= width || py >= height) return;
        const at = (py * width + px) * 3;
        canvas[at] = r; canvas[at + 1] = g; canvas[at + 2] = b;
    };
    const rect = (px, py, w, h, rgb) => {
        for (let y = Math.max(0, py | 0); y < Math.min(height, (py + h) | 0); y++)
            for (let x = Math.max(0, px | 0); x < Math.min(width, (px + w) | 0); x++)
                put(x, y, rgb[0], rgb[1], rgb[2]);
    };
    for (const index of order) {
        const x = index % GRID, z = Math.floor(index / GRID);
        const h = heights[index];
        const color = tint(PALETTE[material[index]], index);
        const px = originX + (x - z) * CELL * 0.5 + GRID * CELL * 0.5;
        const py = originY + (x + z) * CELL * 0.25 - (h - BASE) * vscale;
        const frontX = x + 1 < GRID ? heights[index + 1] : h;
        const frontZ = z + 1 < GRID ? heights[index + GRID] : h;
        const drop = Math.max(0, h - Math.min(frontX, frontZ)) * vscale;
        rect(px, py, CELL, CELL, color);
        if (drop > 0) rect(px, py + CELL, CELL, drop, shade(color, 0.55));
    }
    const marker = (x, z, rgb, size) => {
        const h = heights[z * GRID + x];
        const px = originX + (x - z) * CELL * 0.5 + GRID * CELL * 0.5;
        const py = originY + (x + z) * CELL * 0.25 - (h - BASE) * vscale;
        rect(px - 1, py - size - 2, size + 2, size + 2, [20, 20, 20]);
        rect(px, py - size - 1, size, size, rgb);
    };
    marker(homeX, homeZ, [255, 224, 96], 3);
    marker(Math.floor(GRID / 2), Math.floor(GRID / 2), [120, 240, 230], 2);
    const label = 'x' + exag;
    let lx = originX + 6;
    for (const glyph of label) {
        const rows = GLYPHS[glyph];
        for (let y = 0; y < rows.length; y++)
            for (let x = 0; x < rows[y].length; x++)
                if (rows[y][x] === '1') rect(lx + x * 2, originY + 8 + y * 2, 2, 2, [245, 245, 245]);
        lx += 14;
    }
    return { vscale: Number(vscale.toFixed(3)), panel: [originX, originY] };
}

function main() {
    const terrain = buildTerrain();
    const panelW = Math.ceil(GRID * CELL * 1.1) + 20;
    const panelH = Math.ceil(GRID * CELL * 0.25 + 120) + 30;
    const width = panelW * EXAGS.length;
    const height = panelH;
    const canvas = Buffer.alloc(width * height * 3);
    for (let i = 0; i < canvas.length; i += 3) { canvas[i] = 12; canvas[i + 1] = 14; canvas[i + 2] = 20; }
    const panels = EXAGS.map((exag, i) => buildPanel(terrain, exag, i * panelW + 10, 16, canvas.subarray(0), width, height));
    fs.mkdirSync(OUT_DIR, { recursive: true });
    const file = path.join(OUT_DIR, 'sandbox-preview.png');
    writePng(file, width, height, canvas);
    const report = {
        file, grid: GRID, blocksPerCell: 4, cellPixels: CELL, waterLevel: WATER, baseLevel: BASE,
        panels, sampledBlocks: GRID * GRID * 16,
        note: '合成地形，仅用于验证采样密度、垂直夸张与侧面/水体/光点观感；实机数据由服务端俯视快照提供',
    };
    fs.writeFileSync(path.join(OUT_DIR, 'sandbox-preview.json'), JSON.stringify(report, null, 2));
    console.log('preview=' + file + ' size=' + width + 'x' + height + ' cells=' + GRID * GRID);
    console.log('exag=' + EXAGS.join(',') + ' vscale=' + panels.map((p) => p.vscale).join(','));
}

main();
