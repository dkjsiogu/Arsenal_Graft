#!/usr/bin/env node
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const { spawnSync } = require('child_process');
const { buildBook } = require('./void-aspect-book-model.js');

const args = {};
for (const arg of process.argv.slice(2)) {
    const i = arg.indexOf('=');
    if (i > 0) {
        args[arg.slice(0, i)] = arg.slice(i + 1);
    }
}

const W = numberArg('W', 720);
const H = numberArg('H', 520);
const OUT = args.out || 'build/model-preview/void-aspect-book.png';
const AGE = numberArg('age', 40);
const YAW = numberArg('yaw', 35) * Math.PI / 180;
const PITCH = numberArg('pitch', 34) * Math.PI / 180;
const SCALE = numberArg('scale', 520);
const cover = (args.cover || '143,91,38').split(',').map((v) => Number(v.trim()));
const texture = args.texture ? readTexture(args.texture) : null;

const quads = buildBook(AGE, cover);
const cam = camera(YAW, PITCH);
const frame = frameFit(quads, cam, W, H, SCALE);
const rgba = render(quads, cam, frame.center, frame.scale, W, H);
writePNG(OUT, W, H, rgba);

const report = {
    ok: true,
    output: OUT,
    age: AGE,
    cover,
    views: { yaw: degrees(YAW), pitch: degrees(PITCH) },
    checks: [
        { name: 'has textured cover surfaces', ok: quads.some((q) => q.textured), detail: String(quads.filter((q) => q.textured).length) },
        { name: 'has readable open pages', ok: quads.filter((q) => q.name.includes('open page')).length >= 4, detail: String(quads.filter((q) => q.name.includes('open page')).length) },
        { name: 'has turning page', ok: quads.some((q) => q.name.includes('turning page')), detail: 'animated curl quad present' },
    ],
};
fs.writeFileSync(OUT.replace(/\.png$/i, '.json'), JSON.stringify(report, null, 2));
for (const check of report.checks) {
    console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name}: ${check.detail}`);
}
console.log(`wrote ${OUT}`);

if (report.checks.some((check) => !check.ok)) {
    process.exit(1);
}

function camera(yaw, pitch) {
    const d = normalize([Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw)]);
    const right = normalize(cross([0, 1, 0], d));
    const up = normalize(cross(d, right));
    return { d, right, up };
}

function frameFit(quads, cam, w, h, fallbackScale) {
    const all = quads.flatMap((q) => q.points);
    const center = [
        (Math.min(...all.map((p) => p[0])) + Math.max(...all.map((p) => p[0]))) * 0.5,
        (Math.min(...all.map((p) => p[1])) + Math.max(...all.map((p) => p[1]))) * 0.5,
        (Math.min(...all.map((p) => p[2])) + Math.max(...all.map((p) => p[2]))) * 0.5,
    ];
    let ex = 0;
    let ey = 0;
    for (const p of all) {
        const r = sub(p, center);
        ex = Math.max(ex, Math.abs(dot(r, cam.right)));
        ey = Math.max(ey, Math.abs(dot(r, cam.up)));
    }
    const scale = Math.min(fallbackScale, 0.82 * Math.min(w / (2 * ex + 1e-6), h / (2 * ey + 1e-6)));
    return { center, scale };
}

function render(quads, cam, center, scale, w, h) {
    const buf = new Uint8Array(w * h * 4);
    const zbuf = new Float32Array(w * h).fill(-Infinity);
    for (let y = 0; y < h; y++) {
        const t = y / h;
        for (let x = 0; x < w; x++) {
            const o = (y * w + x) * 4;
            buf[o] = 18 + t * 14;
            buf[o + 1] = 20 + t * 16;
            buf[o + 2] = 28 + t * 20;
            buf[o + 3] = 255;
        }
    }

    const sorted = quads.slice().sort((a, b) => avgDepth(a, cam, center) - avgDepth(b, cam, center));
    for (const q of sorted) {
        const pts = q.points.map((p) => project(p, cam, center, scale, w, h));
        drawQuad(buf, zbuf, w, h, pts, q);
    }
    return buf;
}

function project(p, cam, center, scale, w, h) {
    const r = sub(p, center);
    return {
        x: w * 0.5 + dot(r, cam.right) * scale,
        y: h * 0.54 - dot(r, cam.up) * scale,
        z: dot(r, cam.d),
    };
}

function drawQuad(buf, zbuf, w, h, pts, quad) {
    if (pts.length === 4) {
        tri(buf, zbuf, w, h, pts[0], pts[1], pts[2], quad, quad.uv[0], quad.uv[1], quad.uv[2]);
        tri(buf, zbuf, w, h, pts[0], pts[2], pts[3], quad, quad.uv[0], quad.uv[2], quad.uv[3]);
    }
}

function tri(buf, zbuf, w, h, a, b, c, quad, auv, buv, cuv) {
    const minX = Math.max(0, Math.floor(Math.min(a.x, b.x, c.x)));
    const maxX = Math.min(w - 1, Math.ceil(Math.max(a.x, b.x, c.x)));
    const minY = Math.max(0, Math.floor(Math.min(a.y, b.y, c.y)));
    const maxY = Math.min(h - 1, Math.ceil(Math.max(a.y, b.y, c.y)));
    const area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    if (Math.abs(area) < 1e-6) {
        return;
    }
    for (let y = minY; y <= maxY; y++) {
        for (let x = minX; x <= maxX; x++) {
            const px = x + 0.5;
            const py = y + 0.5;
            const w0 = ((b.x - px) * (c.y - py) - (b.y - py) * (c.x - px)) / area;
            const w1 = ((c.x - px) * (a.y - py) - (c.y - py) * (a.x - px)) / area;
            const w2 = 1 - w0 - w1;
            if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) {
                continue;
            }
            const z = w0 * a.z + w1 * b.z + w2 * c.z;
            const io = y * w + x;
            if (z <= zbuf[io]) {
                continue;
            }
            zbuf[io] = z;
            const color = sampleQuadColor(quad, [
                w0 * auv[0] + w1 * buv[0] + w2 * cuv[0],
                w0 * auv[1] + w1 * buv[1] + w2 * cuv[1],
            ]);
            const o = io * 4;
            buf[o] = color[0];
            buf[o + 1] = color[1];
            buf[o + 2] = color[2];
        }
    }
}

function sampleQuadColor(quad, uv) {
    if (!quad.textured || !texture) {
        return quad.color;
    }
    const x = Math.max(0, Math.min(texture.w - 1, Math.floor(uv[0] * texture.w)));
    const y = Math.max(0, Math.min(texture.h - 1, Math.floor(uv[1] * texture.h)));
    const o = (y * texture.w + x) * 4;
    const a = texture.data[o + 3] / 255;
    if (a < 0.1) {
        return quad.color;
    }
    return [
        Math.round(texture.data[o] * a + quad.color[0] * (1 - a)),
        Math.round(texture.data[o + 1] * a + quad.color[1] * (1 - a)),
        Math.round(texture.data[o + 2] * a + quad.color[2] * (1 - a)),
    ];
}

function readTexture(file) {
    const identify = spawnSync('identify', ['-format', '%w %h', file], { encoding: 'utf8' });
    if (identify.status !== 0) {
        throw new Error(`identify failed for ${file}: ${identify.stderr}`);
    }
    const [w, h] = identify.stdout.trim().split(/\s+/).map(Number);
    const convert = spawnSync('convert', [file, 'rgba:-'], { encoding: null });
    if (convert.status !== 0) {
        throw new Error(`convert failed for ${file}: ${convert.stderr}`);
    }
    return { w, h, data: convert.stdout };
}

function avgDepth(q, cam, center) {
    return q.points.reduce((sum, p) => sum + dot(sub(p, center), cam.d), 0) / q.points.length;
}

function crc32(buf) {
    let crc = 0xffffffff;
    for (let n = 0; n < buf.length; n++) {
        let c = (crc ^ buf[n]) & 0xff;
        for (let k = 0; k < 8; k++) {
            c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
        }
        crc = (crc >>> 8) ^ c;
    }
    return (crc ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
    const len = Buffer.alloc(4);
    len.writeUInt32BE(data.length, 0);
    const t = Buffer.from(type, 'ascii');
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(Buffer.concat([t, data])), 0);
    return Buffer.concat([len, t, data, crc]);
}

function writePNG(file, w, h, rgba) {
    const sig = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
    const ihdr = Buffer.alloc(13);
    ihdr.writeUInt32BE(w, 0);
    ihdr.writeUInt32BE(h, 4);
    ihdr[8] = 8;
    ihdr[9] = 6;
    const raw = Buffer.alloc((w * 4 + 1) * h);
    for (let y = 0; y < h; y++) {
        raw[y * (w * 4 + 1)] = 0;
        Buffer.from(rgba.buffer, y * w * 4, w * 4).copy(raw, y * (w * 4 + 1) + 1);
    }
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

function numberArg(name, fallback) {
    return args[name] === undefined ? fallback : Number(args[name]);
}

function degrees(radians) {
    return Math.round(radians * 180 / Math.PI);
}

function sub(a, b) {
    return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

function dot(a, b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function cross(a, b) {
    return [
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    ];
}

function normalize(v) {
    const l = Math.hypot(v[0], v[1], v[2]) || 1;
    return [v[0] / l, v[1] / l, v[2] / l];
}
