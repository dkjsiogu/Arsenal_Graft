#!/usr/bin/env node
// 界门照明离线预览：把「门框在夜里糊成黑团」这件事变成可量化的对照图与数字。
//
// 为什么需要它：门框的明暗是三家相乘的结果——世界光照 × 六面明暗 × 材料色调。只改其中一家，
// 在白天看不出差别、在夜里又可能改过头，而跑一次无头实机要几分钟。这个脚本直接读真实贴图，
// 按两侧（旧版 / 本轮）各自的公式算出**每个材料每个面的最终像素亮度**，出对照图与比值表，
// 让「夜里能不能读出材料」在改代码之前就有数字，改完之后还能复核有没有改过头。
//
// 口径（与 Java 侧同源，改动必须两边一起改）：
//   旧版 = 世界光照 × 面明暗(顶1.00/底0.50/前后0.82/侧0.62) × 色调
//   新版 = 世界光照 × 面明暗(顶1.00/底0.44/前后0.90·0.80/侧0.72·0.66) × 色调，
//          且世界光照先过 materialLight()：真实光照按比例最多保留 0.35，再补到 0.45 为止。
//   Minecraft 的亮度曲线：光照等级 L 的亮度 ≈ 0.05 + (L/15)^1.4 × 0.95（近似，用于比较相对量级）。
//
// 用法：node tools/preview-gate-lighting.cjs [--out build/gate-lighting-preview]

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const arg = (name, fallback) => {
    const i = process.argv.indexOf('--' + name);
    return i >= 0 && process.argv[i + 1] ? process.argv[i + 1] : fallback;
};
const OUT_DIR = arg('out', 'build/gate-lighting-preview');
const TEX_ROOT = 'src/main/resources/assets/arsenalgraft/textures';

// ---------- PNG 解码（8 位 RGBA / RGB，非隔行） ----------
function decodePng(file) {
    const buf = fs.readFileSync(file);
    let pos = 8, width = 0, height = 0, colorType = 6;
    const idat = [];
    while (pos < buf.length) {
        const len = buf.readUInt32BE(pos);
        const type = buf.toString('ascii', pos + 4, pos + 8);
        const body = buf.subarray(pos + 8, pos + 8 + len);
        if (type === 'IHDR') {
            width = body.readUInt32BE(0);
            height = body.readUInt32BE(4);
            colorType = body[9];
        } else if (type === 'IDAT') idat.push(body);
        pos += 12 + len;
    }
    const channels = colorType === 6 ? 4 : colorType === 2 ? 3 : (() => {
        throw new Error('只支持 RGB/RGBA 贴图: ' + file);
    })();
    const raw = zlib.inflateSync(Buffer.concat(idat));
    const stride = width * channels;
    const out = Buffer.alloc(width * height * 4);
    let prev = Buffer.alloc(stride);
    let p = 0;
    for (let y = 0; y < height; y++) {
        const filter = raw[p++];
        const line = Buffer.from(raw.subarray(p, p + stride));
        p += stride;
        for (let x = 0; x < stride; x++) {
            const a = x >= channels ? line[x - channels] : 0;
            const b = prev[x];
            const c = x >= channels ? prev[x - channels] : 0;
            let value = line[x];
            if (filter === 1) value += a;
            else if (filter === 2) value += b;
            else if (filter === 3) value += (a + b) >> 1;
            else if (filter === 4) {
                const pa = Math.abs(b - c), pb = Math.abs(a - c), pc = Math.abs(a + b - 2 * c);
                value += pa <= pb && pa <= pc ? a : (pb <= pc ? b : c);
            }
            line[x] = value & 0xFF;
        }
        prev = line;
        for (let x = 0; x < width; x++) {
            const src = x * channels, dst = (y * width + x) * 4;
            out[dst] = line[src];
            out[dst + 1] = line[src + 1];
            out[dst + 2] = line[src + 2];
            out[dst + 3] = channels === 4 ? line[src + 3] : 255;
        }
    }
    return { width, height, pixels: out };
}

// ---------- PNG 编码（RGBA，无过滤） ----------
function encodePng(width, height, rgba) {
    const stride = width * 4;
    const raw = Buffer.alloc((stride + 1) * height);
    for (let y = 0; y < height; y++) {
        raw[y * (stride + 1)] = 0;
        rgba.copy(raw, y * (stride + 1) + 1, y * stride, y * stride + stride);
    }
    const chunk = (type, body) => {
        const head = Buffer.alloc(8);
        head.writeUInt32BE(body.length, 0);
        head.write(type, 4, 'ascii');
        const crcBuf = Buffer.concat([head.subarray(4), body]);
        const crc = Buffer.alloc(4);
        crc.writeUInt32BE(crc32(crcBuf) >>> 0, 0);
        return Buffer.concat([head, body, crc]);
    };
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(width, 0);
    ihdr.writeUInt32BE(height, 4);
    ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
    return Buffer.concat([
        Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]),
        chunk('IHDR', ihdr),
        chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
        chunk('IEND', Buffer.alloc(0)),
    ]);
}

let CRC_TABLE = null;
function crc32(buf) {
    if (!CRC_TABLE) {
        CRC_TABLE = new Int32Array(256);
        for (let n = 0; n < 256; n++) {
            let c = n;
            for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1;
            CRC_TABLE[n] = c;
        }
    }
    let c = 0xFFFFFFFF;
    for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xFF] ^ (c >>> 8);
    return c ^ 0xFFFFFFFF;
}

// ---------- 亮度模型 ----------
const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
/** MC 光照等级 → 亮度（近似曲线，仅用于比较相对量级）。 */
const lightCurve = (level) => 0.05 + Math.pow(clamp(level, 0, 15) / 15, 1.4) * 0.95;

const OLD_FACES = { top: 1.00, bottom: 0.50, front: 0.82, back: 0.82, left: 0.62, right: 0.62 };
const NEW_FACES = { top: 1.00, bottom: 0.44, front: 0.90, back: 0.80, left: 0.72, right: 0.66 };
const SHADOW_FLOOR = 0.35;
const STUDIO_FLOOR = 0.45;

/** 新版 materialLight：真实光照最多保留 SHADOW_FLOOR 的比例，再补到 STUDIO_FLOOR（返回 0–1 亮度）。 */
function newLight(level) {
    const brightness = lightCurve(level) * (SHADOW_FLOOR + (1 - SHADOW_FLOOR) * level / 15);
    return Math.max(brightness, STUDIO_FLOOR);
}

const MATERIALS = [
    { key: 'plated_hull', label: '铆接钢板', tex: 'realm_gate/plated_hull.png', tint: 0xD2D9DE },
    { key: 'piston_body', label: '液压缸身', tex: 'realm_gate/piston_body.png', tint: 0xD2D9DE },
    { key: 'cast_alloy', label: '铸合金', tex: 'rift_core/conquest/cast_alloy.png', tint: 0x98A1AA },
    { key: 'dark_alloy', label: '暗合金', tex: 'rift_core/conquest/dark_alloy.png', tint: 0x98A1AA },
    { key: 'machined_steel', label: '机加工钢', tex: 'rift_core/conquest/machined_steel.png', tint: 0xF2F2F2 },
    { key: 'aged_brass', label: '熟黄铜', tex: 'rift_core/conquest/aged_brass.png', tint: 0xE6C68C },
    { key: 'rib_bone', label: '骨肋', tex: 'realm_gate/rib_bone.png', tint: 0xE8D2CC },
    { key: 'sinew', label: '肌腱', tex: 'realm_gate/sinew.png', tint: 0xE8D2CC },
    { key: 'myocardium', label: '心肌膜', tex: 'realm_gate/myocardium.png', tint: 0xE8D2CC },
    { key: 'rune_band', label: '符石面板', tex: 'realm_gate/rune_band.png', tint: 0xD6CDF6 },
];

const LEVELS = [
    { label: '白天', light: 15 },
    { label: '黄昏', light: 9 },
    { label: '夜里', light: 4 },
    { label: '洞穴', light: 0 },
];

function meanLuminance(sprite, tint, face, brightness) {
    let sum = 0, count = 0;
    for (let i = 0; i < sprite.pixels.length; i += 4) {
        if (sprite.pixels[i + 3] === 0) continue;
        const r = sprite.pixels[i] / 255 * ((tint >> 16 & 0xFF) / 255) * face * brightness;
        const g = sprite.pixels[i + 1] / 255 * ((tint >> 8 & 0xFF) / 255) * face * brightness;
        const b = sprite.pixels[i + 2] / 255 * (tint & 0xFF) / 255 * face * brightness;
        sum += 0.299 * r + 0.587 * g + 0.114 * b;
        count++;
    }
    return count === 0 ? 0 : 100 * sum / count;
}

function main() {
    const sprites = {};
    for (const material of MATERIALS) {
        sprites[material.key] = decodePng(path.join(TEX_ROOT, material.tex));
    }
    const rows = [];
    for (const material of MATERIALS) {
        for (const level of LEVELS) {
            const oldLight = lightCurve(level.light);
            const newBright = newLight(level.light);
            const record = { material: material.key, label: material.label, level: level.label, faces: {} };
            for (const face of Object.keys(OLD_FACES)) {
                record.faces[face] = {
                    old: meanLuminance(sprites[material.key], material.tint, OLD_FACES[face], oldLight),
                    now: meanLuminance(sprites[material.key], material.tint, NEW_FACES[face], newBright),
                };
            }
            rows.push(record);
        }
    }

    // ---------- 出图：按光照分四段，每段十种材料各一行；每行左旧右新，六面依次排开 ----------
    const PAD = 10, LABEL_W = 150, SWATCH_W = 20, SWATCH_H = 16, GAP = 5, ROW_H = 26;
    const imgW = LABEL_W + PAD * 3 + (SWATCH_W * 2 + GAP) * 6;
    const imgH = PAD + 24 + LEVELS.length * (18 + MATERIALS.length * ROW_H) + 20;
    const canvas = Buffer.alloc(imgW * imgH * 4, 0);
    const put = (x, y, r, g, b) => {
        if (x < 0 || y < 0 || x >= imgW || y >= imgH) return;
        const o = (y * imgW + x) * 4;
        canvas[o] = r; canvas[o + 1] = g; canvas[o + 2] = b; canvas[o + 3] = 255;
    };
    const rect = (x, y, w, h, r, g, b) => {
        for (let yy = Math.max(0, y); yy < Math.min(imgH, y + h); yy++)
            for (let xx = Math.max(0, x); xx < Math.min(imgW, x + w); xx++) put(xx, yy, r, g, b);
    };
    const FONT = {
        '0': ['01110', '10001', '10011', '10101', '11001', '10001', '01110'],
        '1': ['00100', '01100', '00100', '00100', '00100', '00100', '01110'],
        '2': ['01110', '10001', '00001', '00010', '00100', '01000', '11111'],
        '3': ['11110', '00001', '00001', '01110', '00001', '00001', '11110'],
        '4': ['00010', '00110', '01010', '10010', '11111', '00010', '00010'],
        '5': ['11111', '10000', '11110', '00001', '00001', '10001', '01110'],
        '6': ['00110', '01000', '10000', '11110', '10001', '10001', '01110'],
        '7': ['11111', '00001', '00010', '00100', '01000', '01000', '01000'],
        '8': ['01110', '10001', '10001', '01110', '10001', '10001', '01110'],
        '9': ['01110', '10001', '10001', '01111', '00001', '00010', '01100'],
        '.': ['00000', '00000', '00000', '00000', '00000', '01100', '01100'],
        '/': ['00001', '00010', '00010', '00100', '01000', '01000', '10000'],
        ' ': ['00000', '00000', '00000', '00000', '00000', '00000', '00000'],
    };
    const text = (x, y, str, r, g, b) => {
        let cx = x;
        for (const ch of str) {
            const glyph = FONT[ch] || FONT[' '];
            for (let gy = 0; gy < 7; gy++) for (let gx = 0; gx < 5; gx++)
                if (glyph[gy][gx] === '1') put(cx + gx, y + gy, r, g, b);
            cx += 6;
        }
    };
    rect(0, 0, imgW, imgH, 14, 16, 20);
    text(PAD, PAD, 'GATE FRAME LIGHTING / LEFT=OLD RIGHT=NOW / FACES: TOP FRONT LEFT BACK RIGHT BOTTOM', 232, 238, 250);
    const FACES = ['top', 'front', 'left', 'back', 'right', 'bottom'];
    let y = PAD + 16;
    for (const level of LEVELS) {
        text(PAD, y, `LIGHT ${level.light}`, 255, 214, 140);
        y += 18;
        for (const record of rows.filter((r) => r.level === level.label)) {
            text(PAD, y + 4, record.material, 186, 202, 222);
            let x = LABEL_W;
            for (const face of FACES) {
                const pair = record.faces[face];
                const oldValue = Math.round(255 * clamp(pair.old / 100, 0, 1));
                const nowValue = Math.round(255 * clamp(pair.now / 100, 0, 1));
                rect(x, y, SWATCH_W, SWATCH_H, oldValue, oldValue, oldValue);
                rect(x + SWATCH_W + GAP, y, SWATCH_W, SWATCH_H, nowValue, nowValue, nowValue);
                x += (SWATCH_W * 2 + GAP) + 8;
            }
            y += ROW_H;
        }
        y += 4;
    }

    fs.mkdirSync(OUT_DIR, { recursive: true });
    fs.writeFileSync(path.join(OUT_DIR, 'gate-lighting.png'), encodePng(imgW, imgH, canvas));

    // ---------- 文本报告 ----------
    const lines = [];
    lines.push('# 界门照明对照（离线，读真实贴图算出的平均像素亮度，0–100）');
    lines.push('');
    lines.push('| 光照 | 材料 | 顶面 旧→新 | 正面 旧→新 | 侧面 旧→新 | 底面 旧→新 | 侧/顶 旧 | 侧/顶 新 |');
    lines.push('| --- | --- | --- | --- | --- | --- | --- | --- |');
    let worstOld = { value: Infinity, where: '' };
    let worstNew = { value: Infinity, where: '' };
    for (const record of rows) {
        const f = record.faces;
        lines.push(`| ${record.level} | ${record.label} | ${f.top.old.toFixed(1)}→${f.top.now.toFixed(1)} `
            + `| ${f.front.old.toFixed(1)}→${f.front.now.toFixed(1)} | ${f.left.old.toFixed(1)}→${f.left.now.toFixed(1)} `
            + `| ${f.bottom.old.toFixed(1)}→${f.bottom.now.toFixed(1)} `
            + `| ${(f.left.old / f.top.old).toFixed(2)} | ${(f.left.now / f.top.now).toFixed(2)} |`);
        for (const face of Object.keys(f)) {
            if (f[face].old < worstOld.value) worstOld = { value: f[face].old, where: `${record.level}/${record.label}/${face}` };
            if (f[face].now < worstNew.value) worstNew = { value: f[face].now, where: `${record.level}/${record.label}/${face}` };
        }
    }
    lines.push('');
    lines.push(`最暗的一格：旧版 ${worstOld.value.toFixed(1)}（${worstOld.where}）→ 本轮 ${worstNew.value.toFixed(1)}（${worstNew.where}）`);
    lines.push(`新的「顶/底」明暗比：${(NEW_FACES.top / NEW_FACES.bottom).toFixed(2)}` +
        `（旧版 ${(OLD_FACES.top / OLD_FACES.bottom).toFixed(2)}；低于 2 就说明补光把立体感抹平了）`);
    fs.writeFileSync(path.join(OUT_DIR, 'gate-lighting.md'), lines.join('\n') + '\n');
    fs.writeFileSync(path.join(OUT_DIR, 'gate-lighting.json'), JSON.stringify({
        oldFaces: OLD_FACES, newFaces: NEW_FACES, shadowFloor: SHADOW_FLOOR, studioFloor: STUDIO_FLOOR,
        worstOld, worstNew, rows,
    }, null, 2) + '\n');

    console.log(`最暗的一格: 旧 ${worstOld.value.toFixed(1)} (${worstOld.where}) → 新 ${worstNew.value.toFixed(1)} (${worstNew.where})`);
    console.log(`顶/底明暗比: 旧 ${(OLD_FACES.top / OLD_FACES.bottom).toFixed(2)} → 新 ${(NEW_FACES.top / NEW_FACES.bottom).toFixed(2)}`);
    console.log(`产出: ${path.join(OUT_DIR, 'gate-lighting.png')} / .md / .json`);
}

main();
