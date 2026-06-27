#!/usr/bin/env node
/*
 * Deterministic offline tuner for mechanical-arm pose parameters.
 *
 * This is not a replacement for in-game screenshots. It gives a repeatable
 * geometry score before committing to a hand-tuned change:
 * - vanilla body model coordinate envelope
 * - multi-arm screen-space overlap in back/front/side views
 * - elbow height range
 * - follow-through "vertical flag" penalty
 * - forward read and motion continuity
 */
const fs = require('fs');
const path = require('path');
const K = require('./mechanical-arm-kinematics.js');
const M = require('./mechanical-arm-model.js');

const args = Object.fromEntries(process.argv.slice(2).map((arg) => {
    const i = arg.indexOf('=');
    return i < 0 ? [arg, 'true'] : [arg.slice(0, i), arg.slice(i + 1)];
}));

const iterations = Number(args.iterations || 900);
const outDir = path.resolve(args.out || 'build/model-preview/mechanical-arm-auto-tune');
const target = K.v(0, 0.35, -1.60);
fs.mkdirSync(outDir, { recursive: true });

const base = snapshot();
let seed = 0x51f15eED;
let best = null;
const top = [];

for (let i = 0; i < iterations; i++) {
    const candidate = candidateParams(i);
    apply(candidate);
    const result = scoreCandidate(candidate);
    pushTop(top, result, 10);
    if (!best || result.score > best.score) {
        best = result;
    }
}

apply(base);

const report = {
    generatedAt: new Date().toISOString(),
    iterations,
    best,
    top,
};
const reportFile = path.join(outDir, 'report.json');
fs.writeFileSync(reportFile, JSON.stringify(report, null, 2));

console.log(`best score ${best.score.toFixed(3)}`);
console.log(JSON.stringify(best.params, null, 2));
console.log(`wrote ${reportFile}`);

function candidateParams(index) {
    if (index === 0) {
        return snapshot();
    }
    const p = snapshot();
    p.config.SIDE_SPACING = randRange(0.085, 0.108);
    p.config.VERTICAL_SPACING = randRange(0.102, 0.124);
    p.config.DEPTH_SPACING = randRange(0.025, 0.037);
    p.config.STRIKE_SIDE_OFFSET = randRange(0.135, 0.285);
    p.config.STRIKE_SIDE_LANE = randRange(0.025, 0.120);
    p.config.STRIKE_VERTICAL_LANE = randRange(0.020, 0.085);
    p.config.STRIKE_DEPTH_LANE = randRange(0.020, 0.105);

    p.keyframes.chop.shoulder[2] = randRange(-0.42, -0.05);
    p.keyframes.chop.elbow[2] = randRange(-0.18, 0.16);
    p.keyframes.chop.wrist[2] = randRange(-0.36, -0.04);

    p.keyframes.slash.yaw[2] = randRange(-0.82, -0.28);
    p.keyframes.slash.shoulder[2] = randRange(-0.08, 0.18);
    p.keyframes.slash.elbow[2] = randRange(-0.18, 0.12);
    p.keyframes.slash.wrist[2] = randRange(-0.34, -0.04);
    return roundParams(p);
}

function scoreCandidate(params) {
    const metrics = {
        rootPenalty: rootEnvelopePenalty(),
        overlap: overlapMetric(),
        verticalFlag: verticalFlagPenalty(),
        elbowPenalty: elbowHeightPenalty(),
        continuity: continuityPenalty(),
        forwardPenalty: forwardReadPenalty(),
        lanePenalty: laneSeparationPenalty(),
    };
    const score = 100
        - metrics.rootPenalty * 220
        - metrics.overlap * 65
        - metrics.verticalFlag * 55
        - metrics.elbowPenalty * 40
        - metrics.continuity * 20
        - metrics.forwardPenalty * 35
        - metrics.lanePenalty * 35;
    return { score, params: clone(params), metrics };
}

function rootEnvelopePenalty() {
    let penalty = 0;
    for (let arm = 0; arm < 6; arm++) {
        const root = K.rootState(arm, 6).root;
        penalty += outside(Math.abs(root.x), 0, 0.52);
        penalty += outside(root.y, 0.05, 0.45);
        penalty += outside(root.z, 0.12, 0.32);
    }
    return penalty;
}

function overlapMetric() {
    const views = [
        camera(180, 12),
        camera(90, 12),
        camera(0, 12),
    ];
    const frames = [0.34, 0.42, 0.55, 0.68];
    let sum = 0;
    let count = 0;
    for (const progress of frames) {
        const groups = [];
        for (let arm = 0; arm < 4; arm++) {
            const s = K.toVanillaBodyModelLocal(K.solve(arm, 4, progress, 0, target, 1));
            groups.push(M.boxesFor(s));
        }
        for (const view of views) {
            const rects = groups.map((boxes) => projectRect(boxes, view));
            for (let i = 0; i < rects.length; i++) {
                for (let j = i + 1; j < rects.length; j++) {
                    const a = area(rects[i]);
                    const b = area(rects[j]);
                    const inter = intersectionArea(rects[i], rects[j]);
                    if (Math.min(a, b) > 1e-6) {
                        sum += inter / Math.min(a, b);
                        count++;
                    }
                }
            }
        }
    }
    return count ? sum / count : 0;
}

function verticalFlagPenalty() {
    let penalty = 0;
    let count = 0;
    for (const arm of [0, 1]) {
        for (const progress of [0.60, 0.68, 0.78]) {
            const s = K.solve(arm, 4, progress, 0, target, 1);
            const tool = K.norm(K.sub(s.end, s.wrist));
            penalty += Math.max(0, Math.abs(tool.y) - 0.68);
            count++;
        }
    }
    return penalty / count;
}

function elbowHeightPenalty() {
    let penalty = 0;
    let count = 0;
    for (let arm = 0; arm < 4; arm++) {
        for (const progress of [0.0, 0.34, 0.42, 0.55, 0.68, 0.84]) {
            const s = K.solve(arm, 4, progress, 0, target, 1);
            const dy = s.elbow.y - s.root.y;
            penalty += outside(dy, 0.18, 1.18);
            count++;
        }
    }
    return penalty / count;
}

function continuityPenalty() {
    let penalty = 0;
    let count = 0;
    for (let arm = 0; arm < 4; arm++) {
        let prev = null;
        for (let i = 0; i <= 14; i++) {
            const s = K.solve(arm, 4, i / 14, 0, target, 1);
            if (prev) {
                penalty += Math.max(0, K.len(K.sub(s.end, prev)) - 0.55);
                count++;
            }
            prev = s.end;
        }
    }
    return count ? penalty / count : 0;
}

function forwardReadPenalty() {
    let penalty = 0;
    let count = 0;
    for (let arm = 0; arm < 4; arm++) {
        for (const progress of [0.42, 0.50, 0.62]) {
            const s = K.solve(arm, 4, progress, 0, target, 1);
            const dz = s.root.z - s.end.z;
            penalty += Math.max(0, 0.34 - dz);
            count++;
        }
    }
    return penalty / count;
}

function laneSeparationPenalty() {
    let penalty = 0;
    for (const progress of [0.40, 0.50]) {
        const ends = [];
        for (let arm = 0; arm < 4; arm++) {
            ends.push(K.solve(arm, 4, progress, 0, target, 1).end);
        }
        for (let i = 0; i < ends.length; i++) {
            for (let j = i + 1; j < ends.length; j++) {
                const dx = ends[i].x - ends[j].x;
                const dy = ends[i].y - ends[j].y;
                const d = Math.hypot(dx, dy);
                penalty += Math.max(0, 0.16 - d);
            }
        }
    }
    return penalty / 12;
}

function projectRect(boxes, cam) {
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (const box of boxes) {
        for (const c of corners(box)) {
            const x = K.dot(c, cam.right);
            const y = K.dot(c, cam.up);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
    }
    return { minX, minY, maxX, maxY };
}

function corners(box) {
    const result = [];
    for (const sx of [-1, 1]) {
        for (const sy of [-1, 1]) {
            for (const sz of [-1, 1]) {
                result.push(K.add(box.c, K.add(
                    K.add(K.mul(box.ax, sx * box.h[0]), K.mul(box.ay, sy * box.h[1])),
                    K.mul(box.az, sz * box.h[2])
                )));
            }
        }
    }
    return result;
}

function camera(yawDeg, pitchDeg) {
    const yaw = yawDeg * Math.PI / 180;
    const pitch = pitchDeg * Math.PI / 180;
    const d = K.norm(K.v(Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw)));
    const right = K.norm(K.cross(K.v(0, 1, 0), d));
    const up = K.norm(K.cross(d, right));
    return { d, right, up };
}

function area(r) {
    return Math.max(0, r.maxX - r.minX) * Math.max(0, r.maxY - r.minY);
}

function intersectionArea(a, b) {
    const w = Math.max(0, Math.min(a.maxX, b.maxX) - Math.max(a.minX, b.minX));
    const h = Math.max(0, Math.min(a.maxY, b.maxY) - Math.max(a.minY, b.minY));
    return w * h;
}

function outside(value, min, max) {
    if (value < min) return min - value;
    if (value > max) return value - max;
    return 0;
}

function snapshot() {
    return {
        config: {
            SIDE_SPACING: K.CONFIG.SIDE_SPACING,
            VERTICAL_SPACING: K.CONFIG.VERTICAL_SPACING,
            DEPTH_SPACING: K.CONFIG.DEPTH_SPACING,
            STRIKE_SIDE_OFFSET: K.CONFIG.STRIKE_SIDE_OFFSET,
            STRIKE_SIDE_LANE: K.CONFIG.STRIKE_SIDE_LANE,
            STRIKE_VERTICAL_LANE: K.CONFIG.STRIKE_VERTICAL_LANE,
            STRIKE_DEPTH_LANE: K.CONFIG.STRIKE_DEPTH_LANE,
        },
        keyframes: {
            chop: clone(K.KEYFRAMES.chop),
            slash: clone(K.KEYFRAMES.slash),
        },
    };
}

function apply(params) {
    Object.assign(K.CONFIG, params.config);
    for (const key of Object.keys(params.keyframes.chop)) {
        K.KEYFRAMES.chop[key] = [...params.keyframes.chop[key]];
    }
    for (const key of Object.keys(params.keyframes.slash)) {
        K.KEYFRAMES.slash[key] = [...params.keyframes.slash[key]];
    }
}

function roundParams(params) {
    const out = clone(params);
    for (const key of Object.keys(out.config)) {
        out.config[key] = round(out.config[key]);
    }
    for (const style of ['chop', 'slash']) {
        for (const key of Object.keys(out.keyframes[style])) {
            out.keyframes[style][key] = out.keyframes[style][key].map(round);
        }
    }
    return out;
}

function randRange(min, max) {
    return min + rand() * (max - min);
}

function rand() {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    return seed / 0x100000000;
}

function round(value) {
    return Math.round(value * 1000) / 1000;
}

function clone(value) {
    return JSON.parse(JSON.stringify(value));
}

function pushTop(list, value, limit) {
    list.push(value);
    list.sort((a, b) => b.score - a.score);
    if (list.length > limit) {
        list.length = limit;
    }
}
