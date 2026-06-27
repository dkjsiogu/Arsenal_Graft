/*
 * verify-kinematics.cjs — 用 Java MechanicalArmKinematicsTest 的同款不变量校验 JS 移植。
 * 运行: node tools/verify-kinematics.cjs
 * JS 通过这些不变量 ⇒ 与 Java 行为一致(数学结构相同,绝对值亦同)。
 * 另解析 Java 配置文件,比对 CONFIG 快照,防常量漂移。
 */
const fs = require('fs');
const path = require('path');
const K = require('./mechanical-arm-kinematics.js');

let pass = 0, fail = 0;
function check(name, cond, detail) {
    if (cond) { pass++; }
    else { fail++; console.error('  FAIL: ' + name + (detail ? '  [' + detail + ']' : '')); }
}
function dist(a, b) { return K.len(K.sub(a, b)); }

const d = K.dims();

// 1) 段长恒定
{
    const rs = K.rootState(0, 6);
    const target = K.add(rs.root, K.v(rs.side * 0.4, -0.5, -1.2));
    const s = K.solveIk(rs.root, target, rs.side);
    check('segment.upper', Math.abs(dist(s.root, s.elbow) - d.upper) < 5e-4, dist(s.root, s.elbow).toFixed(5));
    check('segment.forearm', Math.abs(dist(s.elbow, s.wrist) - d.forearm) < 5e-4);
    check('segment.wrist', Math.abs(dist(s.wrist, s.end) - d.wrist) < 5e-4);
}

// 2) FK⟺aim 互逆(可达目标 fkError≈0)
{
    const rs = K.rootState(1, 6);
    const reach = d.upper + d.forearm;
    let hits = 0, maxErr = 0;
    for (let fwd = -1.6; fwd <= -0.6; fwd += 0.25) {
        for (let up = -0.6; up <= 0.8; up += 0.2) {
            for (let rt = 0.1; rt <= 0.9; rt += 0.2) {
                const target = K.add(rs.root, K.v(rs.side * rt, up, fwd));
                if (dist(target, rs.root) > reach - 0.05) continue;
                const s = K.solveIk(rs.root, target, rs.side);
                maxErr = Math.max(maxErr, s.fkError);
                hits++;
            }
        }
    }
    check('inverse.reachableHits', hits >= 6, 'hits=' + hits);
    check('inverse.fkError<0.02', maxErr < 0.02, 'maxErr=' + maxErr.toFixed(5));
}

// 3) 攻击全程无肘翻转 + 段长恒定
{
    const rs = K.rootState(0, 6);
    const target = K.add(rs.root, K.v(rs.side * 0.5, 0, -1.5));
    let prev = null, maxJump = 0;
    for (let p = 0; p <= 1.0001; p += 0.01) {
        const s = K.solve(0, 6, p, 0, target, 1);
        check('noflip.seg', Math.abs(dist(s.root, s.elbow) - d.upper) < 2e-3 && Math.abs(dist(s.elbow, s.wrist) - d.forearm) < 2e-3, 'p=' + p.toFixed(2));
        if (prev) maxJump = Math.max(maxJump, dist(prev, s.end));
        prev = s.end;
    }
    check('noflip.maxJump<1.0', maxJump < 1.0, 'maxJump=' + maxJump.toFixed(4));
}

// 4) 劈/砍/刺主轴幅度(对应 Java 方向测试)
{
    const rs0 = K.rootState(0, 6), rs1 = K.rootState(1, 6), rs2 = K.rootState(2, 6);
    const t0 = K.add(rs0.root, K.v(rs0.side * 0.5, 0, -1.5));
    const t1 = K.add(rs1.root, K.v(rs1.side * 0.5, 0, -1.5));
    const t2 = K.add(rs2.root, K.v(rs2.side * 0.5, 0, -1.5));
    const c0 = K.solve(0, 6, 0, 0, t0, 1), c1 = K.solve(0, 6, 0.66, 0, t0, 1);
    const s0 = K.solve(1, 6, 0, 0, t1, 1), s1 = K.solve(1, 6, 0.66, 0, t1, 1);
    const h0 = K.solve(2, 6, 0, 0, t2, 1), h1 = K.solve(2, 6, 0.66, 0, t2, 1);
    check('style0.isChop', K.attackStyle(rs0) === 0);
    check('style1.isSlash', K.attackStyle(rs1) === 1);
    check('style2.isThrust', K.attackStyle(rs2) === 2);
    check('chop.vertical>0.20', Math.abs(c1.target.y - c0.target.y) > 0.20, (c1.target.y - c0.target.y).toFixed(3));
    check('slash.horizontal>0.14', Math.abs(s1.target.x - s0.target.x) > 0.14, (s1.target.x - s0.target.x).toFixed(3));
    check('thrust.distinct>0.05', dist(h0.target, h1.target) > 0.05, dist(h0.target, h1.target).toFixed(3));
}

// 4.5) 肘部幅度:蓄力到命中必须有清楚的收肘/开肘,避免退回直杆平移
{
    for (let arm = 0; arm < 3; arm++) {
        const rs = K.rootState(arm, 6);
        const target = K.add(rs.root, K.v(rs.side * 0.5, 0, -1.5));
        const windup = K.solve(arm, 6, 0.40, 0, target, 1);
        const contact = K.solve(arm, 6, 0.50, 0, target, 1);
        const expansion = dist(contact.root, contact.wrist) - dist(windup.root, windup.wrist);
        const elbowTravel = dist(windup.elbow, contact.elbow);
        check('elbow.expansion.' + arm, expansion > 0.90, expansion.toFixed(3));
        check('elbow.travel.' + arm, elbowTravel > 0.60, elbowTravel.toFixed(3));
    }
}

// 5) blade/grip 正交单位
{
    for (let arm = 0; arm < 6; arm++) {
        const s = K.solve(arm, 6, 0.5, 0);
        check('ortho.bladeUnit.' + arm, Math.abs(K.len(s.bladeForward) - 1) < 5e-4);
        check('ortho.gripUnit.' + arm, Math.abs(K.len(s.gripUp) - 1) < 5e-4);
        check('ortho.dot.' + arm, Math.abs(K.dot(s.bladeForward, s.gripUp)) < 0.15);
    }
}

// 6) 可达半径:任意攻击姿态 wrist 不超 maxReach
{
    const maxReach = d.upper + d.forearm;
    const far = K.v(0, 0.4, -3.0);
    for (let arm = 0; arm < 6; arm++) {
        for (let p = 0; p <= 1; p += 0.1) {
            const s = K.solve(arm, 6, p, 0, far, 1);
            check('reach.wrist.' + arm, dist(s.root, s.wrist) <= maxReach + 1e-3);
        }
    }
}

// 7) CONFIG 快照与 Java 配置一致(防漂移)
{
    const cfgPath = path.join(__dirname, '..', 'src', 'main', 'java', 'com', 'arsenalgraft', 'client', 'renderer', 'MechanicalArmRenderConfig.java');
    try {
        const text = fs.readFileSync(cfgPath, 'utf8');
        const re = /DEFAULT_([A-Z_]+)\s*=\s*([0-9.\-]+)f?;/g;
        let m, checked = 0;
        const javaVals = {};
        while ((m = re.exec(text)) !== null) { javaVals[m[1]] = parseFloat(m[2]); }
        for (const key of Object.keys(K.CONFIG)) {
            if (key in javaVals) {
                check('config.' + key, Math.abs(javaVals[key] - K.CONFIG[key]) < 1e-6, 'java=' + javaVals[key] + ' js=' + K.CONFIG[key]);
                checked++;
            }
        }
        check('config.checkedSeveral', checked >= 8, 'checked=' + checked);
    } catch (e) {
        check('config.readJava', false, e.message);
    }
}

console.log(`\nverify-kinematics: ${pass} passed, ${fail} failed`);
process.exit(fail === 0 ? 0 : 1);
