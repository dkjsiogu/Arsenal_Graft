/*
 * 机械臂挥击运动分析工具。
 * 复用 mechanical-arm-kinematics.js,采样末端轨迹并输出速度/加速度指标。
 */
const K = require('./mechanical-arm-kinematics.js');

const N = 1200;                       // 采样点数(够密以数值微分)
const dp = 1 / N;
const STYLES = ['劈(chop)', '砍(slash)', '刺(thrust)'];  // style 0/1/2 = armIndex 0/1/2

function sample(style) {
    const armIndex = style;           // attackStyle: armIndex 0/1/2 → 0/1/2
    const pts = [];
    for (let i = 0; i <= N; i++) {
        const p = i / N;
        const s = K.solve(armIndex, 6, p, 0, null, 1);  // freeSwing,deploy=1
        pts.push({ p, end: s.end });
    }
    // 速度 = d(end)/dp (单位:方块/挥击进度); 加速度 = d²(end)/dp²
    const vel = [], acc = [];
    for (let i = 0; i <= N; i++) {
        const prev = pts[Math.max(0, i - 1)].end, next = pts[Math.min(N, i + 1)].end;
        const vx = (next.x - prev.x) / (2 * dp), vy = (next.y - prev.y) / (2 * dp), vz = (next.z - prev.z) / (2 * dp);
        vel.push({ p: pts[i].p, v: Math.hypot(vx, vy, vz), dir: norm3(vx, vy, vz), vx, vy, vz });
    }
    for (let i = 0; i <= N; i++) {
        const prev = vel[Math.max(0, i - 1)], next = vel[Math.min(N, i + 1)];
        const ax = (next.vx - prev.vx) / (2 * dp), ay = (next.vy - prev.vy) / (2 * dp), az = (next.vz - prev.vz) / (2 * dp);
        acc.push({ p: pts[i].p, a: Math.hypot(ax, ay, az) });
    }
    return { pts, vel, acc };
}

function norm3(x, y, z) { const l = Math.hypot(x, y, z); return l < 1e-9 ? [0, 0, 0] : [x / l, y / l, z / l]; }
function dot3(a, b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
function angleBetween(a, b) { const d = Math.max(-1, Math.min(1, dot3(a, b))); return Math.acos(d) * 180 / Math.PI; }

// 在 progress 处取最近采样索引
function idxAt(p) { return Math.round(p * N); }
function nodeAccJump(acc, nodeP) {
    // 节点处加速度跳变 = |a(node+ε) - a(node-ε)|
    const i = idxAt(nodeP);
    const before = acc[Math.max(0, i - 2)].a, after = acc[Math.min(N, i + 2)].a;
    return Math.abs(after - before);
}

// 末端轨迹总弧长
function arcLen(pts) {
    let L = 0;
    for (let i = 1; i < pts.length; i++) L += Math.hypot(pts[i].end.x - pts[i - 1].end.x, pts[i].end.y - pts[i - 1].end.y, pts[i].end.z - pts[i - 1].end.z);
    return L;
}

const data = STYLES.map((_, s) => sample(s));

console.log('=== 机械臂挥击运动分析 (freeSwing, deploy=1) ===\n');

// 各风格指标
const hitDirs = [];
data.forEach((d, s) => {
    const vmax = d.vel.reduce((m, x) => Math.max(m, x.v), 0);
    const pPeak = d.vel.reduce((m, x) => x.v > m.v ? x : m, d.vel[0]).p;
    const vHit = d.vel[idxAt(0.50)].v;
    const vStart = d.vel[idxAt(0.0)].v, vEnd = d.vel[idxAt(1.0)].v;
    const aStart = d.acc[idxAt(0.0)].a, aEnd = d.acc[idxAt(1.0)].a;
    const aJumpWindup = nodeAccJump(d.acc, 0.40);
    const aJumpContact = nodeAccJump(d.acc, 0.50);
    const aJumpFollow = nodeAccJump(d.acc, 0.72);
    const hitDir = d.vel[idxAt(0.50)].dir;
    hitDirs.push(hitDir);
    // follow 段中点速度方向 vs contact 命中方向
    const followDir = d.vel[idxAt(0.61)].dir;
    const penetration = dot3(followDir, hitDir);  // >0 穿透, <0 回弹

    console.log('--- ' + STYLES[s] + ' ---');
    console.log('  末端轨迹弧长         : ' + arcLen(d.pts).toFixed(3) + ' 方块');
    console.log('  全程峰值速度 v_max   : ' + vmax.toFixed(2) + '  @ p=' + pPeak.toFixed(3));
    console.log('  命中点速度 v(0.50)   : ' + vHit.toFixed(2) + '   比值 v_hit/v_max = ' + (vHit / vmax).toFixed(3) + (vHit / vmax > 0.85 ? '  ✓峰值化' : '  ✗力度错位'));
    console.log('  起手速度 v(0)        : ' + vStart.toFixed(3) + '   起手加速度 a(0)    : ' + aStart.toFixed(2));
    console.log('  收尾速度 v(1)        : ' + vEnd.toFixed(3) + '   收尾加速度 a(1)    : ' + aEnd.toFixed(2));
    console.log('  加速度节点跳变       : windup@0.40=' + aJumpWindup.toFixed(1) + '  contact@0.50=' + aJumpContact.toFixed(1) + '  follow@0.72=' + aJumpFollow.toFixed(1));
    console.log('  穿透/回弹(follow·hit): ' + penetration.toFixed(3) + (penetration > 0.2 ? '  穿透感' : penetration < -0.2 ? '  回弹' : '  中性'));
    console.log('  命中瞬间速度方向     : [' + hitDir.map(x => x.toFixed(2)).join(', ') + ']');
    console.log('');
});

// 三风格区分度
console.log('--- 三风格命中方向区分度 ---');
console.log('  劈-砍 夹角: ' + angleBetween(hitDirs[0], hitDirs[1]).toFixed(1) + '°');
console.log('  劈-刺 夹角: ' + angleBetween(hitDirs[0], hitDirs[2]).toFixed(1) + '°');
console.log('  砍-刺 夹角: ' + angleBetween(hitDirs[1], hitDirs[2]).toFixed(1) + '°');
console.log('  (越接近120°越区分; <30° 几乎看不出差异)');
