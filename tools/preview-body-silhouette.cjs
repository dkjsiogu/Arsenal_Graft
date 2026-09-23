/*
 * preview-body-silhouette.cjs — 躯体图离线预览:把 BodySilhouette.java 里的画法数据与落位表
 * 原样读出来,在 Node 里画成放大 PNG,给"改图-识图"这条迭代回路用(不开游戏就能看版式)。
 *
 * 为什么从源码里读:画在哪儿必须只有一份。几何算式 layout() 在这里是 Java 的镜像,
 * Java 侧由 RiftLayoutAuditTest 把同样的数字钉住;最终仍以实机截图
 * (tools/run-client-headless.sh workshopGuiShot + tools/crop-png.cjs)为准。
 *
 * 用法:
 *   node tools/preview-body-silhouette.cjs
 *   node tools/preview-body-silhouette.cjs scale=6 out=build/body-preview/body.png \
 *        used="chest=2,head=1,hand=3,internal=6" selected=CHEST
 */
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const args = {};
for (const s of process.argv.slice(2)) { const i = s.indexOf('='); if (i > 0) args[s.slice(0, i)] = s.slice(i + 1); }
const ROOT = path.resolve(__dirname, '..');
const JAVA = path.join(ROOT, 'src/main/java/com/arsenalgraft/client/gui/panel/BodySilhouette.java');
const STYLE_JAVA = path.join(ROOT, 'src/main/java/com/arsenalgraft/client/gui/ArsenalScreenStyle.java');
const OUT = args.out || 'build/body-preview/body-preview.png';
const SCALE = args.scale ? parseInt(args.scale, 10) : 5;

function read(file) { return fs.readFileSync(file, 'utf8'); }

function colorTable(source) {
    const out = {};
    const re = /(?:public|private) static final int (\w+)\s*=\s*(0x[0-9A-Fa-f]{8})\s*;/g;
    let m;
    while ((m = re.exec(source)) !== null) out[m[1]] = parseInt(m[2].slice(2), 16);
    return out;
}

function parseJava() {
    const source = read(JAVA);
    const style = colorTable(read(STYLE_JAVA));

    const figureBlock = source.match(/String\[\] FIGURE = \{(.*?)\n    \};/s);
    if (!figureBlock) throw new Error('FIG_COLS/FIGURE 解析失败');
    const FIGURE = [];
    const rowRe = /"([^"]*)"/g;
    let m;
    while ((m = rowRe.exec(figureBlock[1])) !== null) FIGURE.push(m[1]);
    const COLORS = colorTable(source);
    for (const key of ['PLATE', 'LEAD']) {
        const ref = source.match(new RegExp(key + '\\s*=\\s*([\\w.]+);'));
        if (!ref) continue;
        const value = ref[1];
        if (value.includes('.')) COLORS[key] = style[value.split('.')[1]];
        else if (COLORS[value] !== undefined) COLORS[key] = COLORS[value];
    }
    const dims = {};
    const dimRe = /private static final int (\w+)\s*=\s*(\d+);/g;
    while ((m = dimRe.exec(source)) !== null) dims[m[1]] = parseInt(m[2], 10);

    const parts = {};
    const enumBlock = source.match(/private enum Part \{(.*?)\n    \}/s);
    if (!enumBlock) throw new Error('Part 枚举解析失败');
    const partRe = /(\w+)\((\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)/g;
    while ((m = partRe.exec(enumBlock[1])) !== null) {
        parts[m[1]] = { col0: +m[2], row0: +m[3], col1: +m[4], row1: +m[5] };
    }

    const placements = {};
    const placeRe = /PLACEMENTS\.put\(SlotType\.(\w+),\s*new Placement\((-?\d+),\s*(\d+),\s*(\d+),\s*Side\.(\w+)\)\)/g;
    while ((m = placeRe.exec(source)) !== null) {
        placements[m[1]] = { relY: +m[2], perRow: +m[3], maxRows: +m[4], side: m[5] };
    }

    const highlight = {};
    const hiRe = /HIGHLIGHT\.put\(SlotType\.(\w+),\s*List\.of\(([^)]*)\)\)/g;
    while ((m = hiRe.exec(source)) !== null) {
        highlight[m[1]] = m[2].split(',').map(s => s.trim().replace('Part.', '')).filter(Boolean);
    }

    if (Object.keys(placements).length !== 7) throw new Error('落位表只解析到 ' + Object.keys(placements).length + ' 条,应为 7');
    for (const [name, p] of Object.entries(parts)) { if (!p) throw new Error('部位 ' + name + ' 解析失败'); }
    if (FIGURE.length !== dims.FIG_ROWS) throw new Error('像素图行数 ' + FIGURE.length + ' != FIG_ROWS ' + dims.FIG_ROWS);
    for (const row of FIGURE) if (row.length !== dims.FIG_COLS) throw new Error('像素图列数 ' + row.length + ' != FIG_COLS ' + dims.FIG_COLS);

    return { FIGURE, COLORS, STYLE: style, dims, parts, placements, highlight };
}

const J = parseJava();
const { FIGURE, COLORS, STYLE, dims, parts, placements } = J;
const W = dims.FIG_COLS * dims.CELL;
const H = dims.FIG_ROWS * dims.CELL;

/* ---- 下面是 BodySilhouette.layout() 的镜像 ---- */
function layout(slot, x, y, w, h, used, cap) {
    const p = placements[slot];
    const labelWidth = (args.metrics === 'en' ? 30 : 18);
    const shown = Math.min(Math.max(cap, used), p.perRow * p.maxRows);
    const rows = Math.min(p.maxRows, Math.max(1, Math.ceil(shown / p.perRow)));
    const cols = Math.min(shown, p.perRow);
    const blockW = cols * dims.DOT + Math.max(0, cols - 1) * dims.DOT_GAP;
    const blockH = rows * dims.DOT + Math.max(0, rows - 1) * dims.DOT_GAP;
    const gutter = Math.max(0, Math.floor((w - W) / 2));
    const cx = x + Math.floor(w / 2);
    const leftX = x + Math.max(0, Math.floor((gutter - blockW) / 2));
    const rightX = x + w - gutter + Math.max(0, Math.floor((gutter - blockW) / 2));
    let dotsX = p.side === 'LEFT' ? leftX : p.side === 'RIGHT' ? rightX
        : p.side === 'ON_BODY' ? cx - Math.floor(blockW / 2) : x + 2;
    let dotsY = y + p.relY;
    dotsX = Math.max(x, Math.min(dotsX, x + w - blockW));
    dotsY = Math.min(dotsY, y + h - blockH);
    const lines = 2;
    const textW = Math.max(labelWidth, 27);
    let textY = dotsY + blockH + dims.LABEL_GAP;
    if (p.side === 'ON_BODY') textY = dotsY + Math.floor((blockH - lines * dims.LINE_H) / 2);
    const textX = p.side === 'ON_BODY' ? x + w - gutter + Math.floor(gutter / 2)
        : p.side === 'BOTTOM_LEFT' ? x + 2 + Math.floor(blockW / 2)
            : dotsX + Math.floor(blockW / 2);
    const labelLeft = Math.max(x, Math.min(textX - Math.floor(textW / 2), x + w - textW));
    const top = Math.min(dotsY, textY);
    const bottom = Math.max(dotsY + blockH, textY + lines * dims.LINE_H);
    const left = Math.min(dotsX, labelLeft);
    const right = Math.max(dotsX + blockW, labelLeft + textW);
    return {
        dots: [dotsX, dotsY, blockW, blockH], perRow: p.perRow, shown, rows, cols,
        labelY: textY, labelLines: lines, labelCenterX: labelLeft + Math.floor(textW / 2),
        content: [left, top, right - left, bottom - top], side: p.side
    };
}

/* ---- 画布 ---- */
function canvas(w, h, argb) {
    const buf = Buffer.alloc(w * h * 4);
    for (let i = 0; i < w * h; i++) {
        buf[i * 4] = (argb >> 16) & 0xff; buf[i * 4 + 1] = (argb >> 8) & 0xff;
        buf[i * 4 + 2] = argb & 0xff; buf[i * 4 + 3] = (argb >>> 24) & 0xff;
    }
    return { w, h, buf };
}
function fill(c, x0, y0, x1, y1, argb) {
    const r = (argb >> 16) & 0xff, g = (argb >> 8) & 0xff, b = argb & 0xff, a = (argb >>> 24) & 0xff;
    const sx = Math.max(0, Math.min(x0, x1)), ex = Math.min(c.w, Math.max(x0, x1));
    const sy = Math.max(0, Math.min(y0, y1)), ey = Math.min(c.h, Math.max(y0, y1));
    for (let y = sy; y < ey; y++) for (let x = sx; x < ex; x++) {
        const d = (y * c.w + x) * 4;
        c.buf[d] = r; c.buf[d + 1] = g; c.buf[d + 2] = b; c.buf[d + 3] = a;
    }
}
function ring(c, x, y, w, h, argb) {
    fill(c, x, y, x + w, y + 1, argb); fill(c, x, y + h - 1, x + w, y + h, argb);
    fill(c, x, y, x + 1, y + h, argb); fill(c, x + w - 1, y, x + w, y + h, argb);
}

/* ---- 文字:按 MC 字体宽度占位(ASCII 6px/字符、空格 4px、CJK 9px),真实字形以实机截图为准 ---- */
function textWidth(text) {
    let w = 0;
    for (const ch of text) w += ch.charCodeAt(0) > 0x2e80 ? 9 : ch === ' ' ? 4 : 6;
    return w;
}
function drawText(c, text, cx, y, argb) {
    let x = Math.round(cx - textWidth(text) / 2);
    for (const ch of text) {
        const w = ch.charCodeAt(0) > 0x2e80 ? 9 : ch === ' ' ? 4 : 6;
        if (ch !== ' ') {
            fill(c, x, y + 2, x + w - 1, y + 7, argb);
            fill(c, x + 1, y + 3, x + w - 2, y + 4, (argb & 0xff000000) | 0x000000);
        }
        x += w;
    }
}

function partAt(col, row) {
    if (col < 0 || col >= dims.FIG_COLS || row < 0 || row >= dims.FIG_ROWS) return null;
    for (const [name, p] of Object.entries(parts)) {
        if (col >= p.col0 && col < p.col1 && row >= p.row0 && row < p.row1) return name;
    }
    return null;
}
function tone(ch) {
    return ch === 'l' ? COLORS.TONE_LIGHT : ch === 'b' ? COLORS.TONE_BASE : ch === 'd' ? COLORS.TONE_DARK : 0;
}

function drawFigure(c, fx, fy, selected) {
    for (let row = 0; row < dims.FIG_ROWS; row++) {
        for (let col = 0; col < dims.FIG_COLS; col++) {
            const t = tone(FIGURE[row][col]);
            if (!t) continue;
            const px = fx + col * dims.CELL, py = fy + row * dims.CELL, cell = dims.CELL;
            fill(c, px, py, px + cell, py + cell, t);
            const here = partAt(col, row);
            if (partAt(col, row - 1) !== here) fill(c, px, py, px + cell, py + 1, COLORS.TONE_LIGHT);
            if (partAt(col, row + 1) !== here) fill(c, px, py + cell - 1, px + cell, py + cell, COLORS.INK);
            if (partAt(col - 1, row) !== here) fill(c, px, py, px + 1, py + cell, COLORS.TONE_LIGHT);
            if (partAt(col + 1, row) !== here) fill(c, px + cell - 1, py, px + cell, py + cell, COLORS.INK);
        }
    }
    for (const name of (J.highlight[selected] || [])) {
        const p = parts[name];
        ring(c, fx + p.col0 * dims.CELL, fy + p.row0 * dims.CELL,
            (p.col1 - p.col0) * dims.CELL, (p.row1 - p.row0) * dims.CELL, STYLE.OK);
    }
}

function drawLead(c, slot, at, fx) {
    const midY = at.dots[1] + Math.floor(at.dots[3] / 2);
    const figureLeft = fx, figureRight = fx + W;
    if (at.side === 'LEFT' && at.dots[0] + at.dots[2] < figureLeft) {
        fill(c, at.dots[0] + at.dots[2] + 1, midY, figureLeft - 2, midY + 1, COLORS.LEAD);
    } else if (at.side === 'RIGHT' && at.dots[0] > figureRight) {
        fill(c, figureRight + 2, midY, at.dots[0] - 1, midY + 1, COLORS.LEAD);
    } else if (at.side === 'ON_BODY') {
        const textLeft = at.labelCenterX - dims.LINE_H * 2;
        fill(c, figureRight - 4, midY, Math.max(figureRight + 2, textLeft), midY + 1, COLORS.LEAD);
    }
}

function drawDots(c, at, used, highlight, onBody) {
    for (let i = 0; i < at.shown; i++) {
        const dx = at.dots[0] + (i % at.perRow) * (dims.DOT + dims.DOT_GAP);
        const dy = at.dots[1] + Math.floor(i / at.perRow) * (dims.DOT + dims.DOT_GAP);
        if (onBody) fill(c, dx - 1, dy - 1, dx + dims.DOT + 1, dy + dims.DOT + 1, COLORS.PLATE);
        const color = i < used ? STYLE.ACCENT : STYLE.LINE_SOFT;
        if (i < used) {
            fill(c, dx, dy, dx + dims.DOT, dy + dims.DOT, color);
        } else {
            fill(c, dx, dy, dx + dims.DOT, dy + 1, color);
            fill(c, dx, dy + dims.DOT - 1, dx + dims.DOT, dy + dims.DOT, color);
            fill(c, dx, dy, dx + 1, dy + dims.DOT, color);
            fill(c, dx + dims.DOT - 1, dy, dx + dims.DOT, dy + dims.DOT, color);
        }
    }
    if (highlight) ring(c, at.dots[0] - 2, at.dots[1] - 2, at.dots[2] + 4, at.dots[3] + 4, STYLE.OK);
}

const SLOT_NAMES = { HEAD: '头部', CHEST: '躯干', HAND: '手部', LEGS: '腿部', FEET: '足部', BACK: '背部', INTERNAL: '内置' };

function drawLabel(c, at, slot, used, cap, highlight) {
    const name = SLOT_NAMES[slot] || slot;
    const count = used + '/' + cap;
    const nameColor = highlight ? STYLE.OK : STYLE.TEXT_DIM;
    const countColor = highlight ? STYLE.OK : used > 0 ? STYLE.ACCENT : STYLE.TEXT_FAINT;
    if (at.labelLines <= 1) {
        const tw = textWidth(name) + 4 + textWidth(count);
        let x = Math.round(at.labelCenterX - tw / 2);
        drawText(c, name, x + textWidth(name) / 2, at.labelY, nameColor);
        x += textWidth(name) + 4;
        drawText(c, count, x + textWidth(count) / 2, at.labelY, countColor);
        return;
    }
    drawText(c, name, at.labelCenterX, at.labelY, nameColor);
    drawText(c, count, at.labelCenterX, at.labelY + dims.LINE_H, countColor);
}

function parseUsed(spec) {
    const out = {};
    for (const token of (spec || '').split(',')) {
        const [k, v] = token.split('=');
        if (k && v) out[k.trim().toUpperCase()] = parseInt(v, 10);
    }
    return out;
}

function main() {
    const used = parseUsed(args.used || 'chest=2,head=1,hand=3,internal=6');
    const selected = (args.selected || '').toUpperCase() || null;
    const w = dims.FIG_COLS * dims.CELL + 76;
    const bodyH = args.h ? parseInt(args.h, 10) : 150;
    const h = bodyH + 4;
    const c = canvas(w, h, STYLE.BG_CONTENT);
    ring(c, 0, 0, w, h, STYLE.LINE);
    const fx = Math.floor((w - W) / 2), fy = 4;
    drawFigure(c, fx, fy, selected);

    const rowsLog = [];
    for (const slot of Object.keys(placements)) {
        const cap = 10;
        const u = used[slot] || 0;
        const at = layout(slot, 0, 0, w, bodyH + 4, u, cap);
        drawLead(c, slot, at, fx);
        drawDots(c, at, u, slot === selected, at.side === 'ON_BODY');
        drawLabel(c, at, slot, u, cap, slot === selected);
        rowsLog.push({ slot, dots: at.dots, content: at.content, labelY: at.labelY, lines: at.labelLines, shown: at.shown });
    }

    const ow = w * SCALE, oh = h * SCALE;
    const big = Buffer.alloc(ow * oh * 4);
    for (let y = 0; y < oh; y++) for (let x = 0; x < ow; x++) {
        const s = (Math.floor(y / SCALE) * w + Math.floor(x / SCALE)) * 4, d = (y * ow + x) * 4;
        c.buf.copy(big, d, s, s + 4);
    }
    fs.mkdirSync(path.dirname(OUT), { recursive: true });
    writePNG(OUT, ow, oh, big);

    const overlaps = [];
    const keys = Object.keys(rowsLog);
    for (let i = 0; i < keys.length; i++) for (let j = i + 1; j < keys.length; j++) {
        const a = rowsLog[i].content, b = rowsLog[j].content;
        if (a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3]) {
            overlaps.push(rowsLog[i].slot + '×' + rowsLog[j].slot);
        }
    }
    const outside = rowsLog.filter(r => r.content[1] < 0 || r.content[1] + r.content[3] > h
        || r.content[0] < 0 || r.content[0] + r.content[2] > w).map(r => r.slot);
    console.log('预览: ' + OUT + '  (' + ow + 'x' + oh + ', ' + SCALE + 'x)');
    console.log('画布: ' + w + 'x' + h + '  人形 ' + W + 'x' + H + ' @ ' + fx + ',' + fy
        + '  格边长 ' + dims.CELL + '  点 ' + dims.DOT + '/' + dims.DOT_GAP);
    for (const r of rowsLog) console.log('  ' + r.slot.padEnd(9) + '点阵 ' + JSON.stringify(r.dots)
        + ' 显示 ' + r.shown + ' 标签行 ' + r.lines + ' 内容 ' + JSON.stringify(r.content));
    console.log(overlaps.length ? '✗ 内容框互相重叠: ' + overlaps.join(', ') : '✓ 内容框互不重叠');
    console.log(outside.length ? '✗ 内容框出界: ' + outside.join(', ') : '✓ 内容框都在画布内');
}

function crc32(buf) { let c, crc = 0xffffffff; for (let n = 0; n < buf.length; n++) { c = (crc ^ buf[n]) & 0xff; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; crc = (crc >>> 8) ^ c; } return (crc ^ 0xffffffff) >>> 0; }
function chunk(type, data) { const len = Buffer.alloc(4); len.writeUInt32BE(data.length, 0); const t = Buffer.from(type, 'ascii'); const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(Buffer.concat([t, data])), 0); return Buffer.concat([len, t, data, crc]); }
function writePNG(file, W2, H2, rgba) {
    const sig = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
    const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(W2, 0); ihdr.writeUInt32BE(H2, 4); ihdr[8] = 8; ihdr[9] = 6;
    const raw = Buffer.alloc((W2 * 4 + 1) * H2);
    for (let y = 0; y < H2; y++) { raw[y * (W2 * 4 + 1)] = 0; rgba.copy(raw, y * (W2 * 4 + 1) + 1, y * W2 * 4, y * W2 * 4 + W2 * 4); }
    fs.writeFileSync(file, Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

main();
