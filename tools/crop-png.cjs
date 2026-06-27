/*
 * crop-png.cjs — 零依赖 PNG 裁剪/放大器。把 1600x900 游戏截图里的机械臂区域抠出放大,供离线自查。
 * 用法: node tools/crop-png.cjs in=run/screenshots/arm_front_rest.png x=400 y=80 w=800 h=760 scale=2 out=build/model-preview/crop.png
 */
const fs = require('fs');
const zlib = require('zlib');

const a = {};
for (const s of process.argv.slice(2)) { const i = s.indexOf('='); if (i > 0) a[s.slice(0, i)] = s.slice(i + 1); }
const IN = a.in, OUT = a.out || 'build/model-preview/crop.png';
const SCALE = a.scale ? parseInt(a.scale, 10) : 2;

function decodePNG(file) {
    const buf = fs.readFileSync(file);
    let p = 8; // skip signature
    let W = 0, H = 0, bitDepth = 8, colorType = 6;
    const idat = [];
    while (p < buf.length) {
        const len = buf.readUInt32BE(p); const type = buf.toString('ascii', p + 4, p + 8);
        const data = buf.subarray(p + 8, p + 8 + len);
        if (type === 'IHDR') { W = data.readUInt32BE(0); H = data.readUInt32BE(4); bitDepth = data[8]; colorType = data[9]; }
        else if (type === 'IDAT') idat.push(data);
        else if (type === 'IEND') break;
        p += 12 + len;
    }
    const raw = zlib.inflateSync(Buffer.concat(idat));
    const ch = colorType === 6 ? 4 : colorType === 2 ? 3 : colorType === 0 ? 1 : 4;
    const stride = W * ch;
    const out = Buffer.alloc(H * stride);
    let pos = 0;
    const prevRow = Buffer.alloc(stride);
    for (let y = 0; y < H; y++) {
        const filter = raw[pos++];
        const row = raw.subarray(pos, pos + stride); pos += stride;
        const cur = out.subarray(y * stride, y * stride + stride);
        for (let x = 0; x < stride; x++) {
            const rawB = row[x];
            const aB = x >= ch ? cur[x - ch] : 0;
            const bB = y > 0 ? prevRow[x] : 0;
            const cB = (x >= ch && y > 0) ? prevRow[x - ch] : 0;
            let val;
            switch (filter) {
                case 0: val = rawB; break;
                case 1: val = rawB + aB; break;
                case 2: val = rawB + bB; break;
                case 3: val = rawB + ((aB + bB) >> 1); break;
                case 4: { const pa = Math.abs(bB - cB), pb = Math.abs(aB - cB), pc = Math.abs(aB + bB - 2 * cB); const pr = (pa <= pb && pa <= pc) ? aB : (pb <= pc ? bB : cB); val = rawB + pr; break; }
                default: val = rawB;
            }
            cur[x] = val & 0xff;
        }
        cur.copy(prevRow);
    }
    return { W, H, ch, data: out };
}

function crc32(buf) { let c, crc = 0xffffffff; for (let n = 0; n < buf.length; n++) { c = (crc ^ buf[n]) & 0xff; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; crc = (crc >>> 8) ^ c; } return (crc ^ 0xffffffff) >>> 0; }
function chunk(type, data) { const len = Buffer.alloc(4); len.writeUInt32BE(data.length, 0); const t = Buffer.from(type, 'ascii'); const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(Buffer.concat([t, data])), 0); return Buffer.concat([len, t, data, crc]); }
function writePNG(file, W, H, rgba) {
    const sig = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
    const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(H, 4); ihdr[8] = 8; ihdr[9] = 6;
    const raw = Buffer.alloc((W * 4 + 1) * H);
    for (let y = 0; y < H; y++) { raw[y * (W * 4 + 1)] = 0; rgba.copy(raw, y * (W * 4 + 1) + 1, y * W * 4, y * W * 4 + W * 4); }
    fs.writeFileSync(file, Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

const img = decodePNG(IN);
const x = a.x ? parseInt(a.x, 10) : 0, y = a.y ? parseInt(a.y, 10) : 0;
const w = a.w ? parseInt(a.w, 10) : img.W, h = a.h ? parseInt(a.h, 10) : img.H;
const ow = w * SCALE, oh = h * SCALE;
const out = Buffer.alloc(ow * oh * 4);
for (let j = 0; j < oh; j++) {
    const sy = Math.min(img.H - 1, y + Math.floor(j / SCALE));
    for (let i = 0; i < ow; i++) {
        const sx = Math.min(img.W - 1, x + Math.floor(i / SCALE));
        const s = (sy * img.W + sx) * img.ch, d = (j * ow + i) * 4;
        out[d] = img.data[s]; out[d + 1] = img.data[s + 1]; out[d + 2] = img.data[s + 2]; out[d + 3] = img.ch === 4 ? img.data[s + 3] : 255;
    }
}
writePNG(OUT, ow, oh, out);
console.log('wrote ' + OUT + ' (' + ow + 'x' + oh + ' from ' + IN + ' crop ' + x + ',' + y + ' ' + w + 'x' + h + ')');
