// 机械臂离线渲染配色分析工具:统计 PNG 像素,检查新调色板、旧色残留与发光点数量。
/*
 * 机械臂离线渲染配色分析工具。
 * 统计 PNG 像素,检查新调色板、旧色残留与发光点数量。
 */
const fs = require('fs');
const zlib = require('zlib');

// ---------- PNG 解码(8-bit RGBA) ----------
function decodePNG(file) {
    const buf = fs.readFileSync(file);
    if (buf[0] !== 137 || buf[1] !== 80 || buf[2] !== 78 || buf[3] !== 71) throw new Error('not png');
    let W = 0, H = 0, idat = [];
    let off = 8;
    while (off < buf.length) {
        const len = buf.readUInt32BE(off); const type = buf.toString('ascii', off + 4, off + 8);
        const data = buf.subarray(off + 8, off + 8 + len);
        if (type === 'IHDR') { W = data.readUInt32BE(0); H = data.readUInt32BE(4); }
        else if (type === 'IDAT') idat.push(data);
        off += 12 + len;
    }
    const raw = zlib.inflateSync(Buffer.concat(idat));
    const bpp = 4, stride = W * bpp + 1;
    const out = Buffer.alloc(W * H * bpp);
    const prev = Buffer.alloc(W * bpp);
    const paeth = (a, b, c) => { const p = a + b - c; const pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); return pa <= pb && pa <= pc ? a : pb <= pc ? b : c; };
    for (let y = 0; y < H; y++) {
        const f = raw[y * stride]; const row = raw.subarray(y * stride + 1, y * stride + stride);
        const cur = out.subarray(y * W * bpp, (y + 1) * W * bpp);
        for (let x = 0; x < W * bpp; x++) {
            const i = x; const left = x >= bpp ? cur[i - bpp] : 0; const up = prev[i]; const ul = x >= bpp ? prev[i - bpp] : 0;
            let v = row[i];
            if (f === 1) v += left; else if (f === 2) v += up; else if (f === 3) v += ((left + up) >> 1); else if (f === 4) v += paeth(left, up, ul);
            cur[i] = v & 255;
        }
        cur.copy(prev);
    }
    return { W, H, data: out };
}

// 颜色距离
function dist(r, g, b, R, G, B) { return Math.sqrt((r - R) ** 2 + (g - G) ** 2 + (b - B) ** 2); }

// 连通域数发光点(emissive 像素聚类)
function countGlowRegions(data, W, H, match, thresh) {
    const seen = new Uint8Array(W * H);
    let regions = 0, totalPx = 0;
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        const o = (y * W + x) * 4;
        if (seen[y * W + x]) continue;
        if (!match(data[o], data[o + 1], data[o + 2], thresh)) continue;
        // BFS 该连通域
        const stack = [[x, y]]; let size = 0; seen[y * W + x] = 1;
        while (stack.length) {
            const [cx, cy] = stack.pop(); size++;
            for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
                const nx = cx + dx, ny = cy + dy;
                if (nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
                const k = ny * W + nx; if (seen[k]) continue;
                const oo = k * 4;
                if (match(data[oo], data[oo + 1], data[oo + 2], thresh)) { seen[k] = 1; stack.push([nx, ny]); }
            }
        }
        if (size >= 3) { regions++; totalPx += size; } // 过滤单像素噪点
    }
    return { regions, totalPx };
}

const FILES = process.argv.slice(2).length ? process.argv.slice(2) : [
    'build/model-preview/arm-rig.png',
    'build/model-preview/arm-hand-sword.png',
    'build/model-preview/arm-hand-none.png',
];

// 目标色板(渲染后未着色的名义色;实际像素经 lambert 着色会偏暗,故用宽松阈值)
const PALETTE = [
    { name: 'FORGE_IRON(锻铁)', hex: [0x6A, 0x5E, 0x58] },
    { name: 'IRON_DARK(暗铁)', hex: [0x45, 0x3E, 0x38] },
    { name: 'OCHRE(赭石)', hex: [0xB0, 0x6A, 0x2E] },
    { name: 'OCHRE_HI(赭石高光)', hex: [0xD8, 0x92, 0x4E] },
    { name: 'STEEL(钢)', hex: [0x7A, 0x74, 0x6E] },
    { name: 'EMBER(炉火橙·发光)', hex: [0xFF, 0x7A, 0x1A] },
];
const OLD = [
    { name: '旧红石红 REDSTONE', hex: [0xE0, 0x32, 0x2A] },
    { name: '旧铜橙 COPPER', hex: [0xC8, 0x74, 0x3C] },
    { name: '旧铜高光 COPPER_LIGHT', hex: [0xE0, 0xA0, 0x64] },
];
// 武器代理色(非臂调色板):剑刃 BLADE 近白、木柄 WOOD。单列一类,避免剑刃被误判为旧铜。
const WEAPON = [
    { name: 'WEAPON_BLADE(剑刃代理)', hex: [0xD8, 0xDE, 0xE2] },
    { name: 'WEAPON_WOOD(木柄代理)', hex: [0xB4, 0x7A, 0x45] },
];

for (const file of FILES) {
    if (!fs.existsSync(file)) { console.log('!! 缺失 ' + file); continue; }
    const { W, H, data } = decodePNG(file);
    console.log('\n=== ' + file + '  (' + W + 'x' + H + ') ===');

    // 背景判定:暗蓝灰渐变 ~ (13~19, 17~24, 20~29)。非背景 = 主体像素。
    const isBg = (r, g, b) => r < 30 && g < 35 && b < 40 && Math.abs(b - r) < 15;
    let bodyPx = 0;
    const palHits = PALETTE.map(() => 0);
    const oldHits = OLD.map(() => 0);
    const wpnHits = WEAPON.map(() => 0);
    // 最近色分类:每个像素在全部色(新6+旧3+武器2)中找最近,只有最近色是旧色才算真残留。
    // 武器代理色单列,避免剑刃近白被误判为旧铜;新色若最近则计入调色板。
    const ALL = [
        ...PALETTE.map((p, k) => ({ ...p, cat: 'new', k })),
        ...WEAPON.map((p, k) => ({ ...p, cat: 'wpn', k })),
        ...OLD.map((p, k) => ({ ...p, cat: 'old', k })),
    ];
    for (let i = 0; i < data.length; i += 4) {
        const r = data[i], g = data[i + 1], b = data[i + 2];
        if (isBg(r, g, b)) continue;
        bodyPx++;
        let best = null, bestD = 1e9;
        for (const c of ALL) {
            const d = dist(r, g, b, c.hex[0], c.hex[1], c.hex[2]);
            if (d < bestD) { bestD = d; best = c; }
        }
        if (best.cat === 'new') palHits[best.k]++;
        else if (best.cat === 'wpn') wpnHits[best.k]++;
        else oldHits[best.k]++;
    }
    console.log('  主体像素(非背景): ' + bodyPx);
    console.log('  --- 新调色板命中(最近色分类) ---');
    PALETTE.forEach((p, k) => {
        const pct = bodyPx ? (100 * palHits[k] / bodyPx).toFixed(1) : '0';
        console.log('    ' + p.name.padEnd(22) + palHits[k].toString().padStart(7) + ' px  (' + pct + '%)');
    });
    console.log('  --- 武器代理色(非臂调色板,参考) ---');
    WEAPON.forEach((p, k) => console.log('    ' + p.name.padEnd(22) + wpnHits[k] + ' px'));
    console.log('  --- 旧色真残留(最近色为旧色,应为 0) ---');
    OLD.forEach((p, k) => console.log('    ' + p.name.padEnd(22) + oldHits[k] + ' px'));

    // 发光点:EMBER 像素连通域(emissive 不着色,严格匹配)
    const glow = countGlowRegions(data, W, H, (r, g, b, t) => dist(r, g, b, 255, 122, 26) < t, 30);
    console.log('  --- 炉火橙发光点 ---');
    console.log('    连通域数(≥3px): ' + glow.regions + '   总发光像素: ' + glow.totalPx);
}
