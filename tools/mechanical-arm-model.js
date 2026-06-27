/*
 * mechanical-arm-model.js — 机械臂盒子几何的离线装配器。
 *
 * 给定一个 solve() 解,产出一组世界空间盒子 {c(center), ax/ay/az(单位轴), h(半尺寸),
 * col([r,g,b]), emissive},供渲染器(node PNG / 浏览器 canvas)画出真实机械臂外观。
 *
 * 盒子形状的**唯一真源** = Java 同款资源
 * assets/arsenalgraft/mechanical_arm/parts/default.json(由 MechanicalArmPartTemplate 解析)。
 * 本文件复刻该模板的 scalar 解析与变量替换,直接读同一份 JSON 装配,**不再硬编码盒子坐标**
 * ——这样改 default.json,游戏与离线渲染同步变化,消除"双真源"脱节。
 *
 * 仅离线独有的部分(不在 default.json 里)保留为 JS:武器轮廓代理 weaponProxy、
 * 末端基/夹爪持械平面、各部件的模板变量计算(对应 Java MechanicalArmModel 的装配逻辑)。
 *
 * UMD:浏览器 → window.MArmModel(需先加载 mechanical-arm-kinematics.js,并注入 window.MARM_PARTS);
 *      node → module.exports(自动从磁盘读 default.json)。
 */
(function (root, factory) {
    const kin = (typeof require !== 'undefined') ? require('./mechanical-arm-kinematics.js') : root.MArmKin;
    const mod = factory(kin);
    if (typeof module !== 'undefined' && module.exports) { module.exports = mod; }
    else { root.MArmModel = mod; }
})(typeof window !== 'undefined' ? window : globalThis, function (K) {
    'use strict';

    const PI = Math.PI;
    const { v, add, sub, mul, dot, cross, len, norm, clamp, rotAxis } = K;

    // 配色与 MechanicalArmCuboidRenderer 保持一致。
    const FORGE_IRON = 0x6A5E58, IRON_DARK = 0x453E38;
    const OCHRE = 0xB06A2E, OCHRE_HI = 0xD8924E;
    const STEEL = 0x7A746E, STEEL_DARK = 0x4A4540;
    const EMBER = 0xFF7A1A;
    const WOOD = 0xB47A45, BLADE = 0xD8DEE2;
    const rgb = (hex) => [(hex >> 16) & 255, (hex >> 8) & 255, hex & 255];

    function px(n) { return n / 16 * K.CONFIG.ARM_SCALE; }

    // ===== 部件模板系统:从 Java 同款 default.json 读盒子(形状唯一真源) =====
    // 复刻 MechanicalArmPartTemplate 的 scalar 解析:
    //   数字       → px(n)
    //   字符串     → 变量值(已是方块单位)
    //   数组       → 各项求和
    //   {var,scale}→ 变量值 * scale
    //   {px,scale} → px(px * scale)
    const COLOR_BY_NAME = {
        forge_iron: FORGE_IRON, iron_dark: IRON_DARK, ochre: OCHRE,
        ochre_hi: OCHRE_HI, steel: STEEL, ember: EMBER,
    };

    function loadTemplates() {
        if (typeof require !== 'undefined' && typeof __dirname !== 'undefined') {
            const fs = require('fs');
            const path = require('path');
            const file = path.join(__dirname, '..', 'src', 'main', 'resources',
                'assets', 'arsenalgraft', 'mechanical_arm', 'parts', 'default.json');
            return JSON.parse(fs.readFileSync(file, 'utf8')).templates;
        }
        if (typeof globalThis !== 'undefined' && globalThis.MARM_PARTS) {
            return globalThis.MARM_PARTS.templates;
        }
        throw new Error('mechanical arm part templates unavailable (need node fs or globalThis.MARM_PARTS)');
    }

    const TEMPLATES = loadTemplates();

    function varGet(vars, name) {
        const value = vars[name];
        if (value === undefined) throw new Error('missing part template variable: ' + name);
        return value;
    }

    function resolveScalar(el, vars) {
        if (typeof el === 'number') return px(el);
        if (typeof el === 'string') return varGet(vars, el);
        if (Array.isArray(el)) {
            let sum = 0;
            for (const term of el) sum += resolveScalar(term, vars);
            return sum;
        }
        const scale = el.scale !== undefined ? el.scale : 1;
        if (el.var !== undefined) return varGet(vars, el.var) * scale;
        if (el.px !== undefined) return px(el.px * scale);
        throw new Error('unknown scalar expression: ' + JSON.stringify(el));
    }

    // 在帧(原点 P + 基 B)内,按模板 name 用 vars 渲染该部件的全部盒子。
    function renderTemplate(out, P, B, name, vars) {
        const tmpl = TEMPLATES[name];
        if (!tmpl) throw new Error('missing part template: ' + name);
        for (const cub of tmpl) {
            const hex = COLOR_BY_NAME[cub.color];
            if (hex === undefined) throw new Error('unknown cuboid color: ' + cub.color);
            const x = resolveScalar(cub.at[0], vars);
            const y = resolveScalar(cub.at[1], vars);
            const z = resolveScalar(cub.at[2], vars);
            const sx = resolveScalar(cub.size[0], vars);
            const sy = resolveScalar(cub.size[1], vars);
            const sz = resolveScalar(cub.size[2], vars);
            boxAt(out, P, B, x, y, z, sx, sy, sz, hex, cub.light === 'full_bright');
        }
    }

    // 把 (0,-1,0) 最小弧旋到 dir,作用于 vec —— 复刻 joml rotationTo 的最小旋转。
    function rotateMinimal(from, to, vec) {
        const f = norm(from), t = norm(to);
        const dp = clamp(dot(f, t), -1, 1);
        if (dp > 0.9999) return v(vec.x, vec.y, vec.z);
        if (dp < -0.9999) {
            let axis = Math.abs(f.x) < 0.9 ? cross(f, v(1, 0, 0)) : cross(f, v(0, 1, 0));
            return rotAxis(vec, norm(axis), PI);
        }
        return rotAxis(vec, norm(cross(f, t)), Math.acos(dp));
    }

    // 段方向 dir(归一化)对应的局部基:ey = (0,1,0) 的像(= -dir 因 -Y 映射到 dir)。
    function basisFromNegativeY(dir) {
        const dn = norm(dir, v(0, -1, 0));
        return {
            ex: rotateMinimal(v(0, -1, 0), dn, v(1, 0, 0)),
            ey: rotateMinimal(v(0, -1, 0), dn, v(0, 1, 0)),
            ez: rotateMinimal(v(0, -1, 0), dn, v(0, 0, 1)),
        };
    }

    // 末端基:+Y → bladeForward,Z 由 gripUp 投影确定(复刻 rotationFromPositiveY)。
    function basisFromPositiveY(bladeForward, gripUp) {
        const y = norm(bladeForward, v(0, 1, 0));
        let z = sub(gripUp, mul(y, dot(gripUp, y)));
        if (len(z) < 1e-4) z = sub(v(0, 0, 1), mul(y, y.z));
        if (len(z) < 1e-4) z = sub(v(1, 0, 0), mul(y, y.x));
        z = norm(z);
        const x = norm(cross(y, z));
        z = norm(cross(x, y));
        return { ex: x, ey: y, ez: z };
    }

    // 持械时夹爪转进武器平面(复刻 EndEffector.applyClawPose 的 YP 90°)。
    function clawBasisForWeapon(B) {
        return { ex: B.ez, ey: B.ey, ez: mul(B.ex, -1) };
    }

    const GRIP_PROFILES = {
        none: {
            hasWeapon: false,
            rotateClawIntoWeaponPlane: false,
            fingerLengthPx: 5.0,
            gap: (slash) => px(2.6) + slash * px(0.9),
        },
        sword: {
            hasWeapon: true,
            rotateClawIntoWeaponPlane: true,
            fingerLengthPx: 5.0,
            gap: (slash) => Math.max(px(0.5), px(0.66) - slash * px(0.18)),
        },
        axe: {
            hasWeapon: true,
            rotateClawIntoWeaponPlane: true,
            fingerLengthPx: 5.0,
            gap: (slash) => Math.max(px(0.5), px(0.66) - slash * px(0.18)),
        },
        spear: {
            hasWeapon: true,
            rotateClawIntoWeaponPlane: true,
            fingerLengthPx: 5.0,
            gap: (slash) => Math.max(px(0.5), px(0.66) - slash * px(0.18)),
        },
        block: {
            hasWeapon: true,
            rotateClawIntoWeaponPlane: false,
            fingerLengthPx: 5.6,
            gap: () => px(2.7),
        },
    };

    function gripProfile(kind = 'sword') {
        return GRIP_PROFILES[kind] || GRIP_PROFILES.sword;
    }

    const IDENTITY = { ex: { x: 1, y: 0, z: 0 }, ey: { x: 0, y: 1, z: 0 }, ez: { x: 0, y: 0, z: 1 } };

    // 在帧(原点 P + 基 B)内放一个盒子:局部偏移 (x,y,z),尺寸 (sx,sy,sz)。
    function boxAt(out, P, B, x, y, z, sx, sy, sz, hex, emissive) {
        const c = add(add(add(P, mul(B.ex, x)), mul(B.ey, y)), mul(B.ez, z));
        out.push({ c, ax: B.ex, ay: B.ey, az: B.ez, h: [sx / 2, sy / 2, sz / 2], col: rgb(hex), emissive: !!emissive });
    }

    // ===== 部件装配(变量计算对应 Java MechanicalArmModel;盒子来自 default.json) =====

    function segment(out, from, to, upper) {
        const delta = sub(to, from);
        const L = len(delta);
        if (L < 1e-3) return;
        const B = basisFromNegativeY(delta);
        renderTemplate(out, from, B, 'arm_segment', {
            segmentLength: L,
            segmentWidth: upper ? px(4) : px(3),
            segmentDepth: upper ? px(4) : px(3),
        });
    }

    function joint(out, point, sizePx) {
        renderTemplate(out, point, IDENTITY, 'joint', { jointSize: px(sizePx) });
    }

    function shoulder(out, root, side, sideIndex) {
        const si = sideIndex || 0;
        const strutLen = px(4.5 + si * 1.5);
        renderTemplate(out, root, IDENTITY, 'shoulder_mount', {
            sideX15: side * px(1.5),
            sideX17: side * px(1.7),
            sideX20: side * px(2.0),
            sideX25: side * px(2.5),
            sideX33: side * px(3.3),
            strutLen,
            plateY: strutLen + px(0.3),
            plateZ: px(2.35 + si * 0.35),
        });
    }

    function bodyHarness(out, armCount) {
        if (!armCount) return;
        const rows = Math.max(1, (armCount + 1) / 2);
        const extraRows = Math.min(2, rows - 1);
        renderTemplate(out, v(0, 0, 0), IDENTITY, 'back_harness', {
            harnessWidth: px(8.6 + extraRows * 0.8),
            harnessHeight: px(8.4 + extraRows * 1.35),
            harnessY: px(1.25 + extraRows * 0.6),
            harnessZ: px(2.55),
        });
    }

    function toolSocket(out, wrist, end) {
        const delta = sub(end, wrist);
        const L = len(delta);
        if (L < 1e-3) return;
        const B = basisFromNegativeY(delta);
        renderTemplate(out, wrist, B, 'tool_socket', { socketLength: L });
    }

    // 夹持半开距(中线到指尖内缘):手柄夹紧、空手张开、方块撑大。slash 时空爪外扩、持械收紧。
    function clawGap(kind, slash) {
        return gripProfile(kind).gap(slash);
    }

    // 单片 L 形手指。
    function jaw(out, end, B, sx, gap, fingerLen, palmTop) {
        renderTemplate(out, end, B, 'end_effector_jaw', {
            jawBodyX: sx * (gap + px(2.3)),
            jawOuterFaceX: sx * (gap + px(3.48)),
            jawInnerFaceX: sx * (gap + px(1.12)),
            jawTipX: sx * (gap + px(1.0)),
            jawPadX: sx * (gap + px(0.45)),
            palmTop,
            fingerLen,
        });
    }

    function centerClamp(out, end, B, fingerLen, palmTop, hasWeapon) {
        renderTemplate(out, end, B, 'end_effector_center_clamp', {
            clampY: palmTop + fingerLen + px(0.25),
            clampWidth: px(hasWeapon ? 3.0 : 2.2),
        });
    }

    function centerSleeve(out, end, B, fingerLen, palmTop, hasWeapon) {
        renderTemplate(out, end, B, 'end_effector_center_sleeve', {
            sleeveLen: fingerLen * (hasWeapon ? 0.82 : 0.58),
            sleeveWidth: px(hasWeapon ? 2.2 : 1.5),
            sleeveY: palmTop + fingerLen * 0.52,
        });
    }

    // 武器代理:在末端系(+Y=bladeForward)画出"我们希望真实物品占据的轮廓"。
    // 离线独有标定物(default.json 无此项),真实物品渲染由 Java renderHeldWeapon 复现该轮廓。
    // 套筒式夹持:柄进入套筒,护手/斧头贴近指尖,刃/头沿 bladeForward 前伸。
    function weaponProxy(out, end, B, kind, palmTop) {
        if (kind === 'none') return;
        const grip = palmTop + px(3.2);   // 套筒口/指尖夹持中点
        if (kind === 'block') {
            boxAt(out, end, B, 0, grip + px(0.6), 0, px(5.0), px(5.0), px(5.0), STEEL);
            boxAt(out, end, B, 0, grip + px(0.6), 0, px(5.2), px(1.0), px(5.2), STEEL_DARK);
            return;
        }
        if (kind === 'axe') {
            boxAt(out, end, B, 0, grip + px(1.0), 0, px(1.2), px(11.0), px(1.2), WOOD);            // 长柄
            boxAt(out, end, B, px(2.6), grip + px(5.4), 0, px(3.8), px(4.4), px(1.0), STEEL);      // 斧头
            boxAt(out, end, B, px(4.2), grip + px(5.4), 0, px(1.0), px(5.2), px(0.8), BLADE, true);
            return;
        }
        if (kind === 'spear') {
            boxAt(out, end, B, 0, grip + px(4.0), 0, px(0.9), px(17.0), px(0.9), WOOD);            // 长杆
            boxAt(out, end, B, 0, grip + px(13.0), 0, px(1.2), px(3.4), px(0.5), BLADE, true);     // 矛尖
            return;
        }
        // sword(默认):木柄进入套筒,十字护手贴近指尖,刀身越过夹爪前伸
        boxAt(out, end, B, 0, grip, 0, px(1.0), px(6.0), px(1.0), WOOD);                           // 握柄
        boxAt(out, end, B, 0, grip + px(3.4), 0, px(3.2), px(0.8), px(1.2), STEEL_DARK);           // 护手
        boxAt(out, end, B, 0, grip + px(7.6), 0, px(1.4), px(7.6), px(0.5), BLADE, true);          // 刀身
        boxAt(out, end, B, 0, grip + px(11.8), 0, px(0.7), px(1.0), px(0.45), BLADE, true);        // 刀尖
    }

    function endEffector(out, end, bladeForward, gripUp, slash, kind = 'sword') {
        const profile = gripProfile(kind);
        const hasWeapon = profile.hasWeapon;
        const B = basisFromPositiveY(bladeForward, gripUp);
        const clawB = profile.rotateClawIntoWeaponPlane ? clawBasisForWeapon(B) : B;
        const palmTop = px(3.0);
        const fingerLen = px(profile.fingerLengthPx);
        const gap = profile.gap(slash);
        // 掌毂、安装环、作动灯、钢背件与工具卡口套筒(全部来自 end_effector_frame 模板)。
        renderTemplate(out, end, clawB, 'end_effector_frame', { palmTop });
        centerSleeve(out, end, clawB, fingerLen, palmTop, hasWeapon);
        // 双指夹爪
        jaw(out, end, clawB, +1, gap, fingerLen, palmTop);
        jaw(out, end, clawB, -1, gap, fingerLen, palmTop);
        centerClamp(out, end, clawB, fingerLen, palmTop, hasWeapon);
        if (hasWeapon) weaponProxy(out, end, B, kind, palmTop);
    }

    // 末端簇(腕插槽 + 末端执行器 + 武器):供特写取景。
    function handBoxesFor(s, kind = 'sword') {
        const out = [];
        toolSocket(out, s.wrist, s.end);
        endEffector(out, s.end, s.bladeForward, s.gripUp, s.slash, kind);
        return out;
    }

    // 整条臂的盒子列表(世界空间)。opts.weapon: sword|axe|spear|block|none。
    function boxesFor(s, opts) {
        const kind = (opts && opts.weapon) || 'sword';
        const out = [];
        const side = s.isLeft ? -1 : 1;
        shoulder(out, s.root, side, s.sideIndex);
        segment(out, s.root, s.elbow, true);
        segment(out, s.elbow, s.wrist, false);
        joint(out, s.root, 5.5);
        joint(out, s.elbow, 5.0);
        joint(out, s.wrist, 4.5);
        toolSocket(out, s.wrist, s.end);
        endEffector(out, s.end, s.bladeForward, s.gripUp, s.slash, kind);
        return out;
    }

    function bodyHarnessBoxes(armCount) {
        const out = [];
        bodyHarness(out, armCount);
        return out;
    }

    return { boxesFor, handBoxesFor, bodyHarnessBoxes, px, clawGap, gripProfile, basisFromPositiveY, COLORS: { FORGE_IRON, IRON_DARK, OCHRE, OCHRE_HI, STEEL, STEEL_DARK, EMBER, WOOD, BLADE } };
});
