/*
 * render-arm.cjs — 机械臂离线 PNG 渲染器(node,零依赖,用内置 zlib 编码 PNG)。
 *
 * 复用 mechanical-arm-kinematics.js + mechanical-arm-model.js(与游戏同款数学/几何),
 * 正交相机 + z-buffer 三角光栅 + lambert 着色,把姿态画成 PNG 供离线视觉评估。
 *
 * 用法示例:
 *   node tools/render-arm.cjs                       # 默认:劈(chop)整段挥击连环画
 *   node tools/render-arm.cjs mode=sheet style=1    # 砍(slash)连环画
 *   node tools/render-arm.cjs mode=rig arms=6 progress=0.45   # 全部臂同一姿态
 *   node tools/render-arm.cjs mode=rig deploy=0     # 全部臂待机
 * 参数: mode(sheet|rig) style(0劈/1砍/2刺) arm arms frames progress deploy age
 *        yaw pitch W H out torso
 */
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const K = require('./mechanical-arm-kinematics.js');
const M = require('./mechanical-arm-model.js');

// ---------- CLI ----------
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
const num = (k, d) => (args[k] !== undefined ? parseFloat(args[k]) : d);
const str = (k, d) => (args[k] !== undefined ? args[k] : d);

const MODE = str('mode', 'sheet');
const STYLE = num('style', 0) | 0;
const ARMS = num('arms', 6) | 0;
const ARM = args.arm !== undefined ? (args.arm | 0) : STYLE; // sheet 默认 arm=style(劈0/砍1/刺2)
const FRAMES = num('frames', 6) | 0;
const PROGRESS = num('progress', 0.45);
const DEPLOY = num('deploy', 1);
const AGE = num('age', 0);
const YAW = num('yaw', 35) * Math.PI / 180;
const PITCH = num('pitch', 20) * Math.PI / 180;
const TILE_W = num('W', 460) | 0;
const TILE_H = num('H', 460) | 0;
const TORSO = num('torso', 1) | 0;
const SPACE = str('space', 'work');
const BG = str('bg', 'dark');            // dark|bright|magenta —— magenta 让中空穿孔一眼可见
const WEAPON = str('weapon', 'sword');   // sword|axe|spear|block|none —— 仅 hand/sheet/rig 的末端代理
const HAS_VIEW = args.yaw !== undefined || args.pitch !== undefined;
const OUT = str('out', 'build/model-preview/arm-' + MODE
    + (MODE === 'sheet' ? '-style' + STYLE : MODE === 'hand' ? '-' + WEAPON : '') + '.png');

const { v, add, sub, mul, dot, cross, len, norm } = K;

// ---------- 相机(正交) ----------
function camera(yaw, pitch) {
    const d = norm(v(Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw))); // center→eye
    const right = norm(cross(v(0, 1, 0), d));
    const up = norm(cross(d, right));
    return { d, right, up };
}
const LIGHT = norm(v(0.45, 0.82, -0.40)); // 右-上-前

// 参考躯干(半透明灰),帮助判断臂相对身体的位置
function torsoBox() {
    if (SPACE === 'vanilla') {
        return { c: v(0, 0.375, 0), ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [0.25, 0.375, 0.125], col: [60, 66, 72], emissive: false, ref: true };
    }
    return { c: v(0, -0.18, 0.12), ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [0.26, 0.52, 0.15], col: [60, 66, 72], emissive: false, ref: true };
}
// 半透明参考盒(不剔背面、alpha 叠加),用于身体拟合overlay
function refBox(cx, cy, cz, hx, hy, hz, col) {
    return { c: v(cx, cy, cz), ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [hx, hy, hz], col, emissive: false, ref: true };
}
// 精确 vanilla 玩家模型(block 单位;body 轴心=颈,+Y 下 / +Z 后)。标准 Steve:
// 头 8³ / 躯干 8×12×4 / 双臂 4×12×4 / 双腿 4×12×4(px ÷16 → block)。
// 用于离线拟合臂根贴合、遮挡与穿模——这是 vanilla 翻转后臂所在的同一坐标系。
function playerBoxes() {
    const SKIN = [205, 155, 115], SHIRT = [150, 170, 180], PANTS = [70, 58, 88];
    return [
        refBox(0, -0.25, 0, 0.25, 0.25, 0.25, SKIN),         // 头(颈上方)
        refBox(0, 0.375, 0, 0.25, 0.375, 0.125, SHIRT),      // 躯干
        refBox(-0.375, 0.375, 0, 0.125, 0.375, 0.125, SKIN), // 右臂(玩家右 = −X)
        refBox(0.375, 0.375, 0, 0.125, 0.375, 0.125, SKIN),  // 左臂
        refBox(-0.125, 1.125, 0, 0.125, 0.375, 0.125, PANTS),// 右腿
        refBox(0.125, 1.125, 0, 0.125, 0.375, 0.125, PANTS), // 左腿
    ];
}
// 身体参考:vanilla 用精确玩家模型,work 用粗略躯干
function bodyRefBoxes() {
    return SPACE === 'vanilla' ? playerBoxes() : [torsoBox()];
}
// 目标标记(绿色发光小方块):判断爪是否对准目标
function targetMarker(pos) {
    return { c: pos, ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [0.06, 0.06, 0.06], col: [70, 210, 110], emissive: true };
}

// 盒子 → 8 角点
function corners(b) {
    const out = [];
    for (let sx = -1; sx <= 1; sx += 2)
        for (let sy = -1; sy <= 1; sy += 2)
            for (let sz = -1; sz <= 1; sz += 2)
                out.push(add(b.c, add(add(mul(b.ax, sx * b.h[0]), mul(b.ay, sy * b.h[1])), mul(b.az, sz * b.h[2]))));
    return out; // 索引: bit0=z, bit1=y, bit2=x
}
// 6 个面(每面 4 角索引 + 外法线轴)
const FACES = [
    { idx: [4, 6, 7, 5], n: [1, 0, 0] }, { idx: [0, 1, 3, 2], n: [-1, 0, 0] },
    { idx: [2, 3, 7, 6], n: [0, 1, 0] }, { idx: [0, 4, 5, 1], n: [0, -1, 0] },
    { idx: [1, 5, 7, 3], n: [0, 0, 1] }, { idx: [0, 2, 6, 4], n: [0, 0, -1] },
];

// ---------- 光栅化到一个 tile ----------
function renderTile(boxes, W, H, cam, center, scale) {
    const buf = new Uint8Array(W * H * 4);
    const zbuf = new Float32Array(W * H).fill(-Infinity);
    // 背景:dark=暗渐变(默认),bright=亮灰(近似游戏白天),magenta=刺眼品红(中空穿孔诊断:任何透到背景的孔=品红一眼可见)
    for (let y = 0; y < H; y++) {
        let r, g, b;
        if (BG === 'magenta') { r = 255; g = 0; b = 220; }
        else if (BG === 'bright') { const t = y / H; r = (150 + t * 40) | 0; g = (175 + t * 35) | 0; b = (205 + t * 30) | 0; }
        else { const t = y / H; r = (13 + t * 6) | 0; g = (17 + t * 7) | 0; b = (20 + t * 9) | 0; }
        for (let x = 0; x < W; x++) { const o = (y * W + x) * 4; buf[o] = r; buf[o + 1] = g; buf[o + 2] = b; buf[o + 3] = 255; }
    }
    const cx = W / 2, cy = H / 2;
    const project = (p) => {
        const rel = sub(p, center);
        return { x: cx + scale * dot(rel, cam.right), y: cy - scale * dot(rel, cam.up), z: dot(rel, cam.d) };
    };
    for (const b of boxes) {
        const cs = corners(b);
        for (const f of FACES) {
            const nWorld = norm(add(add(mul(b.ax, f.n[0]), mul(b.ay, f.n[1])), mul(b.az, f.n[2])));
            if (dot(nWorld, cam.d) <= 0.02 && !b.ref) continue; // 背面剔除
            let shade = b.emissive ? 1 : 0.32 + 0.68 * Math.max(0, dot(nWorld, LIGHT));
            if (b.ref) shade = 0.5;
            const col = [Math.min(255, b.col[0] * shade), Math.min(255, b.col[1] * shade), Math.min(255, b.col[2] * shade)];
            const alpha = b.ref ? 0.45 : 1;
            const p = f.idx.map((i) => project(cs[i]));
            tri(buf, zbuf, W, H, p[0], p[1], p[2], col, alpha);
            tri(buf, zbuf, W, H, p[0], p[2], p[3], col, alpha);
        }
    }
    return buf;
}

function tri(buf, zbuf, W, H, a, b, c, col, alpha) {
    const minX = Math.max(0, Math.floor(Math.min(a.x, b.x, c.x)));
    const maxX = Math.min(W - 1, Math.ceil(Math.max(a.x, b.x, c.x)));
    const minY = Math.max(0, Math.floor(Math.min(a.y, b.y, c.y)));
    const maxY = Math.min(H - 1, Math.ceil(Math.max(a.y, b.y, c.y)));
    const area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
    if (Math.abs(area) < 1e-6) return;
    for (let y = minY; y <= maxY; y++) {
        for (let x = minX; x <= maxX; x++) {
            const px = x + 0.5, py = y + 0.5;
            const w0 = ((b.x - px) * (c.y - py) - (b.y - py) * (c.x - px)) / area;
            const w1 = ((c.x - px) * (a.y - py) - (c.y - py) * (a.x - px)) / area;
            const w2 = 1 - w0 - w1;
            if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) continue;
            const z = w0 * a.z + w1 * b.z + w2 * c.z;
            const o = y * W + x;
            if (z <= zbuf[o]) continue;
            zbuf[o] = z;
            const q = o * 4;
            if (alpha >= 1) { buf[q] = col[0]; buf[q + 1] = col[1]; buf[q + 2] = col[2]; }
            else { buf[q] = col[0] * alpha + buf[q] * (1 - alpha); buf[q + 1] = col[1] * alpha + buf[q + 1] * (1 - alpha); buf[q + 2] = col[2] * alpha + buf[q + 2] * (1 - alpha); }
        }
    }
}

// 自动取景:对一组盒子算 bbox → center + scale
function frameFit(boxesGroups, W, H, cam) {
    let min = v(1e9, 1e9, 1e9), max = v(-1e9, -1e9, -1e9);
    for (const boxes of boxesGroups) for (const b of boxes) for (const p of corners(b)) {
        min = v(Math.min(min.x, p.x), Math.min(min.y, p.y), Math.min(min.z, p.z));
        max = v(Math.max(max.x, p.x), Math.max(max.y, p.y), Math.max(max.z, p.z));
    }
    const center = mul(add(min, max), 0.5);
    // 投影范围
    let exX = 0, exY = 0;
    const probe = [min, max, v(min.x, min.y, max.z), v(min.x, max.y, min.z), v(max.x, min.y, min.z), v(min.x, max.y, max.z), v(max.x, min.y, max.z), v(max.x, max.y, min.z)];
    for (const p of probe) { const rel = sub(p, center); exX = Math.max(exX, Math.abs(dot(rel, cam.right))); exY = Math.max(exY, Math.abs(dot(rel, cam.up))); }
    const scale = 0.86 * Math.min(W / (2 * exX + 1e-6), H / (2 * exY + 1e-6));
    return { center, scale };
}

function blit(dst, DW, sub_, SW, SH, ox, oy) {
    for (let y = 0; y < SH; y++) for (let x = 0; x < SW; x++) {
        const s = (y * SW + x) * 4, d = ((oy + y) * DW + (ox + x)) * 4;
        dst[d] = sub_[s]; dst[d + 1] = sub_[s + 1]; dst[d + 2] = sub_[s + 2]; dst[d + 3] = 255;
    }
}

// ---------- PNG 编码 ----------
function crc32(buf) {
    let c, crc = 0xffffffff;
    for (let n = 0; n < buf.length; n++) { c = (crc ^ buf[n]) & 0xff; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; crc = (crc >>> 8) ^ c; }
    return (crc ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
    const len = Buffer.alloc(4); len.writeUInt32BE(data.length, 0);
    const t = Buffer.from(type, 'ascii');
    const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(Buffer.concat([t, data])), 0);
    return Buffer.concat([len, t, data, crc]);
}
function writePNG(file, W, H, rgba) {
    const sig = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
    const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(H, 4); ihdr[8] = 8; ihdr[9] = 6;
    const raw = Buffer.alloc((W * 4 + 1) * H);
    for (let y = 0; y < H; y++) { raw[y * (W * 4 + 1)] = 0; rgba.copy ? rgba.copy(raw, y * (W * 4 + 1) + 1, y * W * 4, y * W * 4 + W * 4) : Buffer.from(rgba.buffer, y * W * 4, W * 4).copy(raw, y * (W * 4 + 1) + 1); }
    const idat = zlib.deflateSync(raw, { level: 9 });
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', idat), chunk('IEND', Buffer.alloc(0))]));
}

// ---------- 组装场景 ----------
const cam = camera(YAW, PITCH);

function armBoxes(armIndex, totalArms, progress, target, deploy, age) {
    let s = K.solve(armIndex, totalArms, progress, age, target, deploy);
    if (SPACE === 'vanilla') {
        s = K.toVanillaBodyModelLocal(s);
    }
    return M.boxesFor(s, { weapon: WEAPON });
}

function markerPosition(pos) {
    return SPACE === 'vanilla' ? K.workToVanillaBodyModel(pos) : pos;
}

if (MODE === 'hand') {
    // 末端执行器特写:贴着"手"取景,多视角并排,直观判断爪/握持/武器朝向。
    const rs = K.rootState(ARM, ARMS);
    const target = add(rs.root, v(rs.side * num('tx', 0.42), num('ty', -0.02), num('tz', -1.55)));
    let s = K.solve(ARM, ARMS, PROGRESS, AGE, target, DEPLOY);
    if (SPACE === 'vanilla') s = K.toVanillaBodyModelLocal(s);
    const full = M.boxesFor(s, { weapon: WEAPON });
    const hand = M.handBoxesFor(s, WEAPON);          // 取景只盯手部簇
    if (WEAPON !== 'none') hand.push(targetMarker(markerPosition(s.end)));  // 标出 end(应在掌心)

    const views = HAS_VIEW
        ? [{ name: 'custom', yaw: num('yaw', 35), pitch: num('pitch', 20) }]
        : [{ name: 'side', yaw: 90, pitch: 6 },
           { name: '3/4', yaw: 40, pitch: 22 },
           { name: 'top', yaw: 90, pitch: 84 },
           { name: 'front', yaw: 4, pitch: 6 }];
    const cols = views.length, DW = TILE_W * cols, DH = TILE_H;
    const out = new Uint8Array(DW * DH * 4);
    for (let i = 0; i < views.length; i++) {
        const camI = camera(views[i].yaw * Math.PI / 180, views[i].pitch * Math.PI / 180);
        const fit = frameFit([hand], TILE_W, TILE_H, camI);
        const tile = renderTile(full, TILE_W, TILE_H, camI, fit.center, fit.scale * 0.82);
        blit(out, DW, tile, TILE_W, TILE_H, i * TILE_W, 0);
    }
    writePNG(OUT, DW, DH, Buffer.from(out.buffer));
    console.log('wrote ' + OUT + ' (hand weapon=' + WEAPON + ' arm=' + ARM + ' progress=' + PROGRESS
        + ' views=' + views.map((x) => x.name).join('/') + ')');
} else if (MODE === 'rig') {
    // 全部臂同一姿态(有目标=攻击中段,deploy<1=待机)
    const rs0 = K.rootState(0, ARMS);
    const target = DEPLOY > 0.5 ? K.v(0, 0.35, -1.6) : null;
    const armGroups = [];
    if (SPACE === 'vanilla') armGroups.push(M.bodyHarnessBoxes(ARMS));
    for (let a = 0; a < ARMS; a++) armGroups.push(armBoxes(a, ARMS, PROGRESS, target, DEPLOY, AGE));
    if (target) armGroups.push([targetMarker(markerPosition(target))]);
    const fit = frameFit(armGroups, TILE_W, TILE_H, cam); // 仅按臂取景,身体只渲不框
    const groups = armGroups.slice();
    if (TORSO) groups.push(bodyRefBoxes());
    const all = [].concat(...groups);
    const buf = renderTile(all, TILE_W, TILE_H, cam, fit.center, fit.scale);
    writePNG(OUT, TILE_W, TILE_H, buf);
    console.log('wrote ' + OUT + ' (rig, ' + ARMS + ' arms, progress=' + PROGRESS + ', deploy=' + DEPLOY + ', space=' + SPACE + ')');
} else {
    // sheet:一条臂整段挥击的连环画
    const rs = K.rootState(ARM, ARMS);
    const target = add(rs.root, v(rs.side * num('tx', 0.45), num('ty', -0.10), num('tz', -1.75)));
    const frameGroups = [];
    for (let i = 0; i < FRAMES; i++) {
        const p = FRAMES === 1 ? PROGRESS : i / (FRAMES - 1);
        frameGroups.push(armBoxes(ARM, ARMS, p, target, 1, AGE));
    }
    const fit = frameFit(frameGroups, TILE_W, TILE_H, cam); // 统一取景,避免帧间缩放跳动
    const cols = FRAMES, DW = TILE_W * cols, DH = TILE_H;
    const out = new Uint8Array(DW * DH * 4);
    for (let i = 0; i < FRAMES; i++) {
        const p = FRAMES === 1 ? PROGRESS : i / (FRAMES - 1);
        const groups = [frameGroups[i]];
        groups.push([targetMarker(markerPosition(target))]);
        if (TORSO) groups.push([torsoBox()]);
        const tile = renderTile([].concat(...groups), TILE_W, TILE_H, cam, fit.center, fit.scale);
        blit(out, DW, tile, TILE_W, TILE_H, i * TILE_W, 0);
    }
    writePNG(OUT, DW, DH, Buffer.from(out.buffer));
    console.log('wrote ' + OUT + ' (sheet style=' + STYLE + ' arm=' + ARM + ', ' + FRAMES + ' frames 0→1, space=' + SPACE + ')');
}
