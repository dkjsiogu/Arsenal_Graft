/*
 * mechanical-arm-kinematics.js — Java MechanicalArmKinematics 的忠实 JS 镜像。
 *
 * 角度真源:ArmAngles(baseYaw, shoulderPitch, elbowBend, wristPitch, gripRoll)。
 * fk(角→点) 与 aimAngles(点→角) 严格互逆;attackAngles 在瞄准角上叠加 劈/砍/刺
 * 角度关键帧。供浏览器关键帧编辑器与 node 离线渲染/校验共用。
 *
 * 与 Java 的同步:数学结构稳定(由 verify-kinematics.cjs 用 Java 同款不变量校验);
 * 可调常量 KEYFRAMES / IDLE / CONFIG 是设计旋钮——在编辑器里调好后用"导出 Java"
 * 写回 MechanicalArmKinematics / MechanicalArmRenderConfig。
 *
 * UMD:浏览器 → window.MArmKin;node → module.exports。
 */
(function (root, factory) {
    const mod = factory();
    if (typeof module !== 'undefined' && module.exports) {
        module.exports = mod;
    } else {
        root.MArmKin = mod;
    }
})(typeof window !== 'undefined' ? window : globalThis, function () {
    'use strict';

    const EPS = 1e-4;
    const PI = Math.PI;

    // ==================== 可调参数(MechanicalArmRenderConfig 默认值快照) ====================
    const CONFIG = {
        ANCHOR_X: 0.305, ANCHOR_Y: 0.100, ANCHOR_Z: 0.145,
        SIDE_SPACING: 0.100, VERTICAL_SPACING: -0.025, DEPTH_SPACING: 0.075,
        YAW_SPREAD: 50.0, OUTER_YAW_STEP: 12.0,
        ROLL: 0.0, OUTER_ROLL_STEP: 0.0,
        ARM_SCALE: 0.90,
        UPPER_LENGTH: 1.150, FOREARM_LENGTH: 1.050, WRIST_LENGTH: 0.250,
        TARGET_REACH: 2.200, TARGET_SIDE_LIMIT: 1.050, BODY_CLEARANCE: 0.360,
        STRIKE_SIDE_OFFSET: 0.258, STRIKE_SIDE_LANE: 0.070,
        STRIKE_VERTICAL_LANE: 0.022, STRIKE_DEPTH_LANE: 0.084,
    };

    function dims() {
        const s = CONFIG.ARM_SCALE;
        return {
            upper: CONFIG.UPPER_LENGTH * s,
            forearm: CONFIG.FOREARM_LENGTH * s,
            wrist: CONFIG.WRIST_LENGTH * s,
            reach: CONFIG.TARGET_REACH * s,
        };
    }

    // ==================== 攻击关键帧常量(每轴 [蓄力, 命中, 跟随]) ====================
    // attackAngles 的设计旋钮:在瞄准角上叠加的角度增量(弧度)。
    const KEYFRAMES = {
        chop:   { shoulder: [1.20, -0.34, -0.413], elbow: [-0.72, 0.72, -0.178], wrist: [0.58, -0.38, -0.172], yaw: [0, 0, 0] },
        slash:  { yaw: [1.02, -0.18, -0.589], shoulder: [0.28, -0.06, 0.138], elbow: [-0.80, 0.58, 0.100], wrist: [0.34, -0.16, -0.328] },
        thrust: { elbow: [-1.05, 0.94, -0.28], shoulder: [0.52, -0.20, 0.08], wrist: [0.24, -0.18, -0.10], yaw: [0, 0, 0] },
    };
    const ATTACK_STYLES = [
        { id: 0, key: 'chop', yawMirrorsBySide: false, rollMode: 'jaw_world_up', allowOppositeGripAxis: true },
        { id: 1, key: 'slash', yawMirrorsBySide: true, rollMode: 'jaw_derived_cutting_plane', allowOppositeGripAxis: false },
        { id: 2, key: 'thrust', yawMirrorsBySide: false, rollMode: 'none', allowOppositeGripAxis: true },
    ];
    // 待机姿态:[基值, 随 sideIndex 递增]。
    const IDLE = { baseYaw: [0.0, 0.0], shoulder: [2.75, 0.04], elbow: [-2.45, -0.03], wrist: 0.50 };

    // 挥击节奏分段(与 Java swingKnots 一致)。
    const PHASE = { windup: 0.40, contact: 0.50, follow: 0.72 };

    // ==================== 向量工具 ====================
    const v = (x, y, z) => ({ x, y, z });
    const add = (a, b) => v(a.x + b.x, a.y + b.y, a.z + b.z);
    const sub = (a, b) => v(a.x - b.x, a.y - b.y, a.z - b.z);
    const mul = (a, s) => v(a.x * s, a.y * s, a.z * s);
    const dot = (a, b) => a.x * b.x + a.y * b.y + a.z * b.z;
    const cross = (a, b) => v(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
    const len = (a) => Math.hypot(a.x, a.y, a.z);
    const clamp = (x, a, b) => Math.max(a, Math.min(b, x));
    const lerp = (t, a, b) => a + (b - a) * t;
    const smoothStep = (t) => { t = clamp(t, 0, 1); return t * t * (3 - 2 * t); };

    function norm(a, fb) {
        const l = len(a);
        if (l < EPS) { return fb ? norm(fb) : v(0, 1, 0); }
        return mul(a, 1 / l);
    }
    const rotX = (p, a) => { const c = Math.cos(a), s = Math.sin(a); return v(p.x, p.y * c - p.z * s, p.y * s + p.z * c); };
    const rotY = (p, a) => { const c = Math.cos(a), s = Math.sin(a); return v(p.x * c + p.z * s, p.y, -p.x * s + p.z * c); };
    const angleYZ = (p) => Math.atan2(p.z, p.y);

    function rotAxis(p, axis, a) {
        if (Math.abs(a) < EPS) { return v(p.x, p.y, p.z); }
        const k = norm(axis);
        const c = Math.cos(a), s = Math.sin(a);
        const cr = cross(k, p);
        const d = dot(k, p);
        return add(add(mul(p, c), mul(cr, s)), mul(k, d * (1 - c)));
    }

    function perpendicularFallback(side, blade) {
        const f = sub(v(side, 0, 0), mul(blade, dot(v(side, 0, 0), blade)));
        return norm(f, v(0, 1, 0));
    }

    function orthogonalGripUp(g, blade, side) {
        let adj = norm(g, v(side, 0, 0));
        adj = sub(adj, mul(blade, dot(adj, blade)));
        if (len(adj) < EPS) {
            let f = sub(v(side, 0, 0), mul(blade, dot(v(side, 0, 0), blade)));
            return norm(f, v(0, 1, 0));
        }
        return norm(adj);
    }

    function orthogonalAxis(axis, blade, fallback) {
        let adj = sub(axis, mul(blade, dot(axis, blade)));
        if (len(adj) < EPS) adj = sub(fallback, mul(blade, dot(fallback, blade)));
        return norm(adj, perpendicularFallback(1, blade));
    }

    function signedAngleAroundAxis(from, to, axis) {
        const f = norm(from, v(1, 0, 0));
        const t = norm(to, v(1, 0, 0));
        return Math.atan2(dot(axis, cross(f, t)), dot(f, t));
    }

    function lerpAngle(a, b, t) {
        let d = b - a;
        while (d > PI) d -= 2 * PI;
        while (d < -PI) d += 2 * PI;
        return a + d * clamp(t, 0, 1);
    }

    // ==================== 根点布局 / 风格 ====================
    function rootState(armIndex, totalArms) {
        if (totalArms <= 1) {
            return { root: v(CONFIG.ANCHOR_X * 0.72, CONFIG.ANCHOR_Y, CONFIG.ANCHOR_Z), isLeft: false, sideIndex: 0, side: 1 };
        }
        const isLeft = armIndex % 2 === 0;
        const sideIndex = Math.floor(armIndex / 2);
        const side = isLeft ? -1 : 1;
        const root = v(
            side * (CONFIG.ANCHOR_X + sideIndex * CONFIG.SIDE_SPACING),
            CONFIG.ANCHOR_Y + sideIndex * CONFIG.VERTICAL_SPACING,
            CONFIG.ANCHOR_Z + sideIndex * CONFIG.DEPTH_SPACING
        );
        return { root, isLeft, sideIndex, side };
    }

    function attackStyle(rs) {
        const off = rs.isLeft ? 0 : 1;
        return (rs.sideIndex * 2 + off) % 3;
    }

    function configuredYawSpread(rs) {
        return rs.side * (CONFIG.YAW_SPREAD + rs.sideIndex * CONFIG.OUTER_YAW_STEP) * PI / 180;
    }

    function configuredGripRoll(rs) {
        return rs.side * (CONFIG.ROLL + rs.sideIndex * CONFIG.OUTER_ROLL_STEP) * PI / 180;
    }

    // ==================== 前向运动学:角 → 刚性点链 ====================
    function fk(rootPt, side, a) {
        const d = dims();
        const upperDir = v(0, Math.sin(a.shoulderPitch), -Math.cos(a.shoulderPitch));
        const elbow0 = mul(upperDir, d.upper);
        const foreDir = rotX(upperDir, a.elbowBend);
        const wrist0 = add(elbow0, mul(foreDir, d.forearm));
        const endDir = rotX(foreDir, a.wristPitch);
        const end0 = add(wrist0, mul(endDir, d.wrist));

        const elbow = add(rotY(elbow0, a.baseYaw), rootPt);
        const wrist = add(rotY(wrist0, a.baseYaw), rootPt);
        const end = add(rotY(end0, a.baseYaw), rootPt);

        const bladeForward = norm(rotY(endDir, a.baseYaw), v(0, 0, -1));
        const gripHint = rotAxis(rotY(v(side, 0, 0), a.baseYaw), bladeForward, a.gripRoll);
        const gripUp = orthogonalGripUp(gripHint, bladeForward, side);
        return { elbow, wrist, end, bladeForward, gripUp };
    }

    // ==================== 逆解:目标点 → 角(与 fk 互逆) ====================
    function aimAngles(rootPt, side, target) {
        const d = dims();
        const dir = norm(sub(target, rootPt), v(side * 0.2, 0.1, -1));
        const wristTarget = sub(target, mul(dir, d.wrist));
        const diff = sub(wristTarget, rootPt);

        const baseYaw = Math.atan2(-diff.x, -diff.z);
        const horiz = Math.hypot(diff.x, diff.z);
        const vert = diff.y;
        const minR = Math.abs(d.upper - d.forearm) + EPS;
        const maxR = d.upper + d.forearm - EPS;
        const r = clamp(Math.hypot(horiz, vert), minR, maxR);
        const alpha = Math.atan2(vert, horiz);

        const cosS = clamp((d.upper * d.upper + r * r - d.forearm * d.forearm) / (2 * d.upper * r), -1, 1);
        const shoulderPitch = alpha + Math.acos(cosS);
        const cosI = clamp((d.upper * d.upper + d.forearm * d.forearm - r * r) / (2 * d.upper * d.forearm), -1, 1);
        const elbowBend = Math.acos(cosI) - PI;

        const upperDir = v(0, Math.sin(shoulderPitch), -Math.cos(shoulderPitch));
        const foreDir = rotX(upperDir, elbowBend);
        const dirLocal = rotY(dir, -baseYaw);
        const wristPitch = angleYZ(dirLocal) - angleYZ(foreDir);

        return { baseYaw, shoulderPitch, elbowBend, wristPitch, gripRoll: 0 };
    }

    // ==================== 攻击关键帧 ====================
    function knots(p, k) {
        const w = k[0], c = k[1], f = k[2];
        if (p < PHASE.windup) return lerp(smoothStep(p / PHASE.windup), 0, w);
        // 命中段加速,让接触点更有力度。
        if (p < PHASE.contact) { const t = clamp((p - PHASE.windup) / (PHASE.contact - PHASE.windup), 0, 1); return lerp(t * t, w, c); }
        // 命中后减速,形成短促跟随。
        if (p < PHASE.follow) { const t = clamp((p - PHASE.contact) / (PHASE.follow - PHASE.contact), 0, 1); return lerp(1 - (1 - t) * (1 - t), c, f); }
        return lerp(smoothStep((p - PHASE.follow) / (1 - PHASE.follow)), f, 0);
    }

    function attackProfile(style) {
        return ATTACK_STYLES.find(s => s.id === style) || ATTACK_STYLES[2];
    }

    function styleKeys(style) {
        return KEYFRAMES[attackProfile(style).key];
    }

    function attackAngles(rs, aim, style, progress) {
        const profile = attackProfile(style);
        const kf = styleKeys(style);
        const dYaw = (profile.yawMirrorsBySide ? rs.side : 1) * knots(progress, kf.yaw);
        const dS = knots(progress, kf.shoulder);
        const dE = knots(progress, kf.elbow);
        const dW = knots(progress, kf.wrist);
        const baseYaw = aim.baseYaw + dYaw;
        const shoulderPitch = aim.shoulderPitch + dS;
        const elbowBend = aim.elbowBend + dE;
        const wristPitch = aim.wristPitch + dW;
        return {
            baseYaw,
            shoulderPitch,
            elbowBend,
            wristPitch,
            gripRoll: aim.gripRoll + configuredGripRoll(rs)
                + attackGripRoll(rs, style, progress, baseYaw, shoulderPitch, elbowBend, wristPitch),
        };
    }

    function attackGripRoll(rs, style, progress, baseYaw, shoulderPitch, elbowBend, wristPitch) {
        const profile = attackProfile(style);
        if (profile.rollMode === 'none') return 0;
        const blade = bladeForwardFor(baseYaw, shoulderPitch, elbowBend, wristPitch);
        const preferredJaw = profile.rollMode === 'jaw_world_up' ? v(0, 1, 0) : v(rs.side, 0, 0);
        const fallbackJaw = profile.rollMode === 'jaw_world_up' ? v(rs.side, 0, 0) : v(0, 1, 0);
        const desiredJaw = orthogonalAxis(preferredJaw, blade, fallbackJaw);
        const desiredGripUp = profile.rollMode === 'jaw_derived_cutting_plane'
            ? norm(cross(desiredJaw, blade), perpendicularFallback(rs.side, blade))
            : desiredJaw;
        const baseGripUp = orthogonalGripUp(rotY(v(rs.side, 0, 0), baseYaw), blade, rs.side);
        let roll = signedAngleAroundAxis(baseGripUp, desiredGripUp, blade);
        if (profile.allowOppositeGripAxis) {
            const opposite = signedAngleAroundAxis(baseGripUp, mul(desiredGripUp, -1), blade);
            if (Math.abs(opposite) < Math.abs(roll)) roll = opposite;
        }
        return roll * attackGripWeight(progress);
    }

    function bladeForwardFor(baseYaw, shoulderPitch, elbowBend, wristPitch) {
        const upperDir = v(0, Math.sin(shoulderPitch), -Math.cos(shoulderPitch));
        const foreDir = rotX(upperDir, elbowBend);
        const endDir = rotX(foreDir, wristPitch);
        return norm(rotY(endDir, baseYaw), v(0, 0, -1));
    }

    function attackGripWeight(progress) {
        if (progress < 0.34) return smoothStep(progress / 0.34);
        if (progress < 0.74) return 1;
        return 1 - smoothStep((progress - 0.74) / 0.26);
    }

    // ==================== 自由挥击 / 待机 / 展开混合 ====================
    function freeSwingAngles(rs, progress) {
        const d = dims();
        const nominal = add(rs.root, v(rs.side * (0.45 + rs.sideIndex * 0.06), 0.15, -d.reach * 0.78));
        return attackAngles(rs, aimAngles(rs.root, rs.side, nominal), attackStyle(rs), progress);
    }

    function strikeLaneTarget(rs, target) {
        const lane = rs.sideIndex;
        return add(target, v(
            rs.side * (CONFIG.STRIKE_SIDE_OFFSET + lane * CONFIG.STRIKE_SIDE_LANE),
            lane * CONFIG.STRIKE_VERTICAL_LANE,
            -lane * CONFIG.STRIKE_DEPTH_LANE
        ));
    }

    function idleAngles(rs, armIndex, age) {
        const lane = rs.sideIndex;
        const tr = Math.sin(age * 0.05 + armIndex * 1.7);
        return {
            baseYaw: configuredYawSpread(rs) + rs.side * (IDLE.baseYaw[0] + lane * IDLE.baseYaw[1]) + tr * 0.015,
            shoulderPitch: IDLE.shoulder[0] + lane * IDLE.shoulder[1] + tr * 0.020,
            elbowBend: IDLE.elbow[0] + lane * IDLE.elbow[1],
            wristPitch: IDLE.wrist,
            gripRoll: configuredGripRoll(rs),
        };
    }

    function blendAngles(a, b, t) {
        return {
            baseYaw: lerpAngle(a.baseYaw, b.baseYaw, t),
            shoulderPitch: lerp(t, a.shoulderPitch, b.shoulderPitch),
            elbowBend: lerp(t, a.elbowBend, b.elbowBend),
            wristPitch: lerp(t, a.wristPitch, b.wristPitch),
            gripRoll: lerp(t, a.gripRoll, b.gripRoll),
        };
    }

    // ==================== 主求解 ====================
    function solve(armIndex, totalArms, swingProgress, age, targetLocal, deployProgress) {
        if (targetLocal === undefined) targetLocal = null;
        if (deployProgress === undefined) deployProgress = 1;
        const rs = rootState(armIndex, totalArms);
        const progress = clamp(swingProgress, 0, 1);
        const dp = smoothStep(clamp(deployProgress, 0, 1));

        const active = targetLocal == null
            ? freeSwingAngles(rs, progress)
            : attackAngles(rs, aimAngles(rs.root, rs.side, strikeLaneTarget(rs, targetLocal)), attackStyle(rs), progress);
        const idle = idleAngles(rs, armIndex, age);
        const finalA = dp >= 0.999 ? active : blendAngles(idle, active, dp);

        const f = fk(rs.root, rs.side, finalA);
        const slash = Math.sin(progress * PI);
        return {
            root: v(rs.root.x, rs.root.y, rs.root.z),
            elbow: f.elbow, wrist: f.wrist, end: f.end,
            target: v(f.end.x, f.end.y, f.end.z),
            forward: f.bladeForward, bladeForward: f.bladeForward, gripUp: f.gripUp,
            isLeft: rs.side < 0, sideIndex: rs.sideIndex, side: rs.side,
            swingTravel: smoothStep(progress), slash,
            angles: finalA,
        };
    }

    function workToVanillaBodyModel(p) {
        return v(-p.x, -p.y, p.z);
    }

    function toVanillaBodyModelLocal(s) {
        return {
            ...s,
            root: workToVanillaBodyModel(s.root),
            elbow: workToVanillaBodyModel(s.elbow),
            wrist: workToVanillaBodyModel(s.wrist),
            end: workToVanillaBodyModel(s.end),
            target: workToVanillaBodyModel(s.target),
            forward: workToVanillaBodyModel(s.forward),
            bladeForward: workToVanillaBodyModel(s.bladeForward),
            gripUp: workToVanillaBodyModel(s.gripUp),
        };
    }

    // 直接对目标点求解(对应 Java solveIk),返回带 fkError/reachable。
    function solveIk(rootPt, target, side) {
        const aim = aimAngles(rootPt, side, target);
        const f = fk(rootPt, side, aim);
        const d = dims();
        const dist = len(sub(target, rootPt));
        const maxReach = d.upper + d.forearm, minReach = Math.abs(d.upper - d.forearm);
        const reachable = dist <= maxReach + EPS && dist >= minReach - EPS;
        const fkError = len(sub(f.end, target));
        return { root: rootPt, elbow: f.elbow, wrist: f.wrist, end: f.end, target,
            bladeForward: f.bladeForward, gripUp: f.gripUp, side, fkError, reachable };
    }

    return {
        CONFIG, KEYFRAMES, IDLE, PHASE, dims,
        v, add, sub, mul, dot, cross, len, norm, clamp, lerp, smoothStep, rotX, rotY, rotAxis, angleYZ,
        rootState, attackStyle, configuredYawSpread, configuredGripRoll, attackGripRoll, fk, aimAngles, attackAngles, knots, styleKeys,
        freeSwingAngles, strikeLaneTarget, idleAngles, blendAngles, solve, solveIk,
        workToVanillaBodyModel, toVanillaBodyModelLocal,
    };
});
