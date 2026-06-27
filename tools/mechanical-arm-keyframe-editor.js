/* 机械臂关键帧编辑器 —— 应用逻辑(canvas 透视渲染 + 控件 + 导出) */
(function () {
  'use strict';
  const K = window.MArmKin, M = window.MArmModel;
  const { v, add, sub, mul, dot, cross, len, norm } = K;

  // 默认常量深拷贝(用于「恢复默认」)
  const DEFAULT_KF = JSON.parse(JSON.stringify(K.KEYFRAMES));
  const DEFAULT_IDLE = JSON.parse(JSON.stringify(K.IDLE));

  // ---------- DOM ----------
  const $ = (id) => document.getElementById(id);
  const stage = $('stage');
  const canvas = $('view'), ctx = canvas.getContext('2d');

  const state = {
    mode: 'attack', style: 0, rig: 'single', arms: 6,
    progress: 0.45, playing: false, deploy: 1, age: 0,
    target: { x: 0.5, y: 0.0, z: -1.5 },
    cam: { yaw: 0.62, pitch: 0.35, dist: 6.0, center: v(0, 0, -0.6) },
  };

  // ---------- 相机 / 投影 ----------
  function camBasis() {
    const c = state.cam;
    const e = norm(v(Math.cos(c.pitch) * Math.sin(c.yaw), Math.sin(c.pitch), Math.cos(c.pitch) * Math.cos(c.yaw)));
    const right = norm(cross(v(0, 1, 0), e));
    const up = norm(cross(e, right));
    return { e, right, up };
  }
  const LIGHT = norm(v(0.45, 0.82, -0.40));
  let W = 0, H = 0, focal = 600;

  function resize() {
    const r = canvas.getBoundingClientRect();
    const stageRect = stage.getBoundingClientRect();
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const fallbackW = window.innerWidth - $('left').offsetWidth - $('right').offsetWidth;
    W = Math.max(2, Math.round(r.width || stageRect.width || stage.clientWidth || fallbackW));
    H = Math.max(2, Math.round(r.height || stageRect.height || stage.clientHeight || window.innerHeight));
    canvas.width = W * dpr; canvas.height = H * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    focal = (H / 2) / Math.tan(35 * Math.PI / 360);
  }

  function project(P, B) {
    const rel = sub(P, state.cam.center);
    const zEye = state.cam.dist - dot(rel, B.e);
    if (zEye <= 0.05) return null;
    return { x: W / 2 + focal * dot(rel, B.right) / zEye, y: H / 2 - focal * dot(rel, B.up) / zEye, z: zEye };
  }

  // ---------- 盒子 → 角/面 ----------
  function corners(b) {
    const out = [];
    for (let sx = -1; sx <= 1; sx += 2) for (let sy = -1; sy <= 1; sy += 2) for (let sz = -1; sz <= 1; sz += 2)
      out.push(add(b.c, add(add(mul(b.ax, sx * b.h[0]), mul(b.ay, sy * b.h[1])), mul(b.az, sz * b.h[2]))));
    return out;
  }
  const FACES = [
    { idx: [4, 6, 7, 5], n: [1, 0, 0] }, { idx: [0, 1, 3, 2], n: [-1, 0, 0] },
    { idx: [2, 3, 7, 6], n: [0, 1, 0] }, { idx: [0, 4, 5, 1], n: [0, -1, 0] },
    { idx: [1, 5, 7, 3], n: [0, 0, 1] }, { idx: [0, 2, 6, 4], n: [0, 0, -1] },
  ];

  // ---------- 场景盒子 ----------
  function torsoBox() {
    return { c: v(0, -0.18, 0.12), ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [0.26, 0.52, 0.15], col: [60, 66, 72], emissive: false, ref: true };
  }
  function targetBox() {
    const t = state.target;
    return { c: v(t.x, t.y, t.z), ax: v(1, 0, 0), ay: v(0, 1, 0), az: v(0, 0, 1), h: [0.06, 0.06, 0.06], col: [70, 200, 110], emissive: true };
  }

  function sceneBoxes() {
    const boxes = [];
    const target = state.mode === 'attack' ? v(state.target.x, state.target.y, state.target.z) : null;
    const deploy = state.mode === 'free' ? 1 : state.deploy;
    const armList = state.rig === 'all' ? Array.from({ length: state.arms }, (_, i) => i) : [state.style];
    for (const a of armList) {
      const s = K.solve(a, state.arms, state.progress, state.age, target, deploy);
      for (const b of M.boxesFor(s)) boxes.push(b);
    }
    boxes.push(torsoBox());
    if (target) boxes.push(targetBox());
    return boxes;
  }

  // ---------- 渲染 ----------
  function render() {
    const B = camBasis();
    ctx.clearRect(0, 0, W, H);
    // 背景
    const g = ctx.createLinearGradient(0, 0, 0, H);
    g.addColorStop(0, '#131a20'); g.addColorStop(1, '#0b0f12');
    ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
    drawGrid(B);

    const faces = [];
    for (const b of sceneBoxes()) {
      const cs = corners(b);
      for (const f of FACES) {
        const nWorld = norm(add(add(mul(b.ax, f.n[0]), mul(b.ay, f.n[1])), mul(b.az, f.n[2])));
        if (!b.ref && dot(nWorld, B.e) <= 0.02) continue;
        const pts = f.idx.map((i) => project(cs[i], B));
        if (pts.some((p) => p === null)) continue;
        let shade = b.emissive ? 1 : 0.32 + 0.68 * Math.max(0, dot(nWorld, LIGHT));
        if (b.ref) shade = 0.5;
        const depth = (pts[0].z + pts[1].z + pts[2].z + pts[3].z) / 4;
        faces.push({ pts, col: b.col, shade, depth, alpha: b.ref ? 0.4 : 1, emissive: b.emissive });
      }
    }
    faces.sort((a, b) => b.depth - a.depth);
    for (const f of faces) {
      ctx.beginPath();
      ctx.moveTo(f.pts[0].x, f.pts[0].y);
      for (let i = 1; i < 4; i++) ctx.lineTo(f.pts[i].x, f.pts[i].y);
      ctx.closePath();
      const r = Math.min(255, f.col[0] * f.shade) | 0, gg = Math.min(255, f.col[1] * f.shade) | 0, bb = Math.min(255, f.col[2] * f.shade) | 0;
      ctx.globalAlpha = f.alpha;
      ctx.fillStyle = `rgb(${r},${gg},${bb})`;
      ctx.fill();
      if (!f.emissive && f.alpha >= 1) { ctx.globalAlpha = 0.18; ctx.strokeStyle = '#05080a'; ctx.lineWidth = 0.6; ctx.stroke(); }
    }
    ctx.globalAlpha = 1;
    updateReadout();
  }

  function drawGrid(B) {
    ctx.strokeStyle = 'rgba(70,198,216,0.10)'; ctx.lineWidth = 1;
    const y = -1.4, n = 8, step = 0.5;
    for (let i = -n; i <= n; i++) {
      const a = project(v(i * step, y, -n * step), B), b = project(v(i * step, y, n * step), B);
      const c = project(v(-n * step, y, i * step), B), d = project(v(n * step, y, i * step), B);
      if (a && b) { ctx.beginPath(); ctx.moveTo(a.x, a.y); ctx.lineTo(b.x, b.y); ctx.stroke(); }
      if (c && d) { ctx.beginPath(); ctx.moveTo(c.x, c.y); ctx.lineTo(d.x, d.y); ctx.stroke(); }
    }
  }

  function updateReadout() {
    const a = state.style;
    const s = K.solve(state.rig === 'all' ? 0 : a, state.arms, state.progress, state.age,
      state.mode === 'attack' ? v(state.target.x, state.target.y, state.target.z) : null,
      state.mode === 'free' ? 1 : state.deploy);
    const deg = (r) => (r * 180 / Math.PI).toFixed(1).padStart(7);
    $('readout').textContent =
      `progress ${state.progress.toFixed(2)}  slash ${s.slash.toFixed(2)}\n` +
      `baseYaw   ${deg(s.angles.baseYaw)}°\n` +
      `shoulder  ${deg(s.angles.shoulderPitch)}°\n` +
      `elbow     ${deg(s.angles.elbowBend)}°\n` +
      `wrist     ${deg(s.angles.wristPitch)}°\n` +
      `end  (${s.end.x.toFixed(2)}, ${s.end.y.toFixed(2)}, ${s.end.z.toFixed(2)})`;
  }

  // ---------- 控件 ----------
  function bindRange(id, key, fmt) {
    const el = $(id), out = $(id + 'V');
    const apply = () => { const val = parseFloat(el.value); setByPath(key, val); if (out) out.textContent = fmt ? fmt(val) : val; };
    el.addEventListener('input', apply); apply();
  }
  function setByPath(key, val) {
    if (key === 'arms') state.arms = val | 0;
    else if (key === 'progress') state.progress = val;
    else if (key === 'deploy') state.deploy = val;
    else if (key === 'age') state.age = val;
    else if (key === 'tx') state.target.x = val;
    else if (key === 'ty') state.target.y = val;
    else if (key === 'tz') state.target.z = val;
  }

  function buildKeyframeSliders() {
    const host = $('kfSliders'); host.innerHTML = '';
    const styleName = ['chop', 'slash', 'thrust'][state.style];
    const kf = K.KEYFRAMES[styleName];
    const axisLabel = { shoulder: '肩 shoulderPitch', elbow: '肘 elbowBend', wrist: '腕 wristPitch', yaw: '基座 baseYaw' };
    const knotName = ['蓄', '中', '随'];
    for (const axis of ['shoulder', 'elbow', 'wrist', 'yaw']) {
      const wrap = document.createElement('div'); wrap.className = 'kf-axis';
      wrap.innerHTML = `<div class="axis-name">${axisLabel[axis]}</div>`;
      for (let k = 0; k < 3; k++) {
        const row = document.createElement('div'); row.className = 'kf-row';
        const out = document.createElement('output'); out.textContent = kf[axis][k].toFixed(2);
        const inp = document.createElement('input');
        inp.type = 'range'; inp.min = -2.0; inp.max = 2.0; inp.step = 0.01; inp.value = kf[axis][k];
        inp.addEventListener('input', () => { kf[axis][k] = parseFloat(inp.value); out.textContent = parseFloat(inp.value).toFixed(2); });
        const span = document.createElement('span'); span.className = 'k'; span.textContent = knotName[k];
        row.append(span, inp, out); wrap.append(row);
      }
      host.append(wrap);
    }
  }

  function buildIdleSliders() {
    const host = $('idleSliders'); host.innerHTML = '';
    const defs = [
      ['baseYaw', 0, '基座·基值', -3.2, 3.2], ['baseYaw', 1, '基座·递增', -0.5, 0.5],
      ['shoulder', 0, '肩·基值', -3.2, 3.2], ['shoulder', 1, '肩·递增', -0.5, 0.5],
      ['elbow', 0, '肘·基值', -3.2, 3.2], ['elbow', 1, '肘·递增', -0.5, 0.5],
    ];
    for (const [field, idx, label, mn, mx] of defs) {
      const row = document.createElement('div'); row.className = 'kf-row';
      const out = document.createElement('output'); out.textContent = K.IDLE[field][idx].toFixed(2);
      const inp = document.createElement('input'); inp.type = 'range'; inp.min = mn; inp.max = mx; inp.step = 0.01; inp.value = K.IDLE[field][idx];
      inp.addEventListener('input', () => { K.IDLE[field][idx] = parseFloat(inp.value); out.textContent = parseFloat(inp.value).toFixed(2); });
      const span = document.createElement('span'); span.className = 'k'; span.style.width = '64px'; span.textContent = label;
      row.append(span, inp, out); host.append(row);
    }
    // wrist scalar
    const row = document.createElement('div'); row.className = 'kf-row';
    const out = document.createElement('output'); out.textContent = K.IDLE.wrist.toFixed(2);
    const inp = document.createElement('input'); inp.type = 'range'; inp.min = -3.2; inp.max = 3.2; inp.step = 0.01; inp.value = K.IDLE.wrist;
    inp.addEventListener('input', () => { K.IDLE.wrist = parseFloat(inp.value); out.textContent = parseFloat(inp.value).toFixed(2); });
    const span = document.createElement('span'); span.className = 'k'; span.style.width = '64px'; span.textContent = '腕 wrist';
    row.append(span, inp, out); host.append(row);
  }

  // ---------- 导出 Java ----------
  const f3 = (x) => (x >= 0 ? ' ' : '') + x.toFixed(3) + 'f';
  function exportJava() {
    const kf = K.KEYFRAMES, idle = K.IDLE;
    const line = (name, arr) => `                ${name} = swingKnots(progress, ${f3(arr[0])}, ${f3(arr[1])}, ${f3(arr[2])});`;
    const out = [
      '// ===== attackAngles(...) 三个 case 主体 =====',
      '            case 0 -> {   // 劈 chop:垂直',
      line('dShoulder', kf.chop.shoulder), line('dElbow', kf.chop.elbow), line('dWrist', kf.chop.wrist),
      '            }',
      '            case 1 -> {   // 砍 slash:水平',
      `                dYaw = side * swingKnots(progress, ${f3(kf.slash.yaw[0])}, ${f3(kf.slash.yaw[1])}, ${f3(kf.slash.yaw[2])});`,
      line('dShoulder', kf.slash.shoulder), line('dWrist', kf.slash.wrist),
      '            }',
      '            default -> {  // 刺 thrust:前突',
      line('dElbow', kf.thrust.elbow), line('dShoulder', kf.thrust.shoulder), line('dWrist', kf.thrust.wrist),
      '            }',
      '',
      '// ===== idleAngles(...) 返回值 =====',
      '        return new ArmAngles(',
      `                side * (${f3(idle.baseYaw[0])} + lane * ${f3(idle.baseYaw[1])}) + tremble * 0.015f,`,
      `                ${f3(idle.shoulder[0])} + lane * ${f3(idle.shoulder[1])} + tremble * 0.020f,`,
      `                ${f3(idle.elbow[0])} + lane * ${f3(idle.elbow[1])},`,
      `                ${f3(idle.wrist)},`,
      '                0.0f);',
      '',
      '// ===== 完整 JSON(导入用) =====',
      JSON.stringify({ KEYFRAMES: kf, IDLE: idle }),
    ].join('\n');
    $('out').value = out;
  }

  // ---------- 事件 ----------
  function wire() {
    $('mode').addEventListener('change', (e) => { state.mode = e.target.value; render(); });
    $('style').addEventListener('change', (e) => { state.style = e.target.value | 0; buildKeyframeSliders(); render(); });
    $('rig').addEventListener('change', (e) => { state.rig = e.target.value; render(); });
    bindRange('arms', 'arms', (x) => String(x | 0));
    bindRange('progress', 'progress', (x) => x.toFixed(2));
    bindRange('deploy', 'deploy', (x) => x.toFixed(2));
    bindRange('age', 'age', (x) => String(x | 0));
    bindRange('tx', 'tx', (x) => x.toFixed(2));
    bindRange('ty', 'ty', (x) => x.toFixed(2));
    bindRange('tz', 'tz', (x) => x.toFixed(2));

    $('play').addEventListener('click', () => { state.playing = !state.playing; $('play').textContent = state.playing ? '⏸ 暂停' : '▶ 播放'; });
    $('camReset').addEventListener('click', () => { state.cam.yaw = 0.62; state.cam.pitch = 0.35; state.cam.dist = 6.0; state.cam.center = v(0, 0, -0.6); render(); });
    $('export').addEventListener('click', exportJava);
    $('copy').addEventListener('click', () => { $('out').select(); document.execCommand && document.execCommand('copy'); });
    $('reset').addEventListener('click', () => {
      K.KEYFRAMES.chop = JSON.parse(JSON.stringify(DEFAULT_KF.chop));
      K.KEYFRAMES.slash = JSON.parse(JSON.stringify(DEFAULT_KF.slash));
      K.KEYFRAMES.thrust = JSON.parse(JSON.stringify(DEFAULT_KF.thrust));
      K.IDLE.baseYaw = DEFAULT_IDLE.baseYaw.slice(); K.IDLE.shoulder = DEFAULT_IDLE.shoulder.slice();
      K.IDLE.elbow = DEFAULT_IDLE.elbow.slice(); K.IDLE.wrist = DEFAULT_IDLE.wrist;
      buildKeyframeSliders(); buildIdleSliders(); render();
    });

    // 相机交互
    let drag = null;
    canvas.addEventListener('pointerdown', (e) => { drag = { x: e.clientX, y: e.clientY, btn: e.button }; canvas.setPointerCapture(e.pointerId); });
    canvas.addEventListener('pointerup', (e) => { drag = null; });
    canvas.addEventListener('pointermove', (e) => {
      if (!drag) return;
      const dx = e.clientX - drag.x, dy = e.clientY - drag.y; drag.x = e.clientX; drag.y = e.clientY;
      if (drag.btn === 2) {
        const B = camBasis(); const k = state.cam.dist / focal;
        state.cam.center = sub(state.cam.center, add(mul(B.right, dx * k), mul(B.up, -dy * k)));
      } else {
        state.cam.yaw -= dx * 0.01; state.cam.pitch = Math.max(-1.4, Math.min(1.4, state.cam.pitch + dy * 0.01));
      }
      render();
    });
    canvas.addEventListener('wheel', (e) => { e.preventDefault(); state.cam.dist = Math.max(1.5, Math.min(20, state.cam.dist * (1 + Math.sign(e.deltaY) * 0.1))); render(); }, { passive: false });
    canvas.addEventListener('contextmenu', (e) => e.preventDefault());
    window.addEventListener('resize', () => { resize(); render(); });
  }

  // ---------- 主循环 ----------
  let last = 0;
  function loop(t) {
    if (state.playing) {
      const dt = (t - last) / 1000;
      state.progress += dt * 0.6; if (state.progress > 1) state.progress -= 1;
      $('progress').value = state.progress; $('progressV').textContent = state.progress.toFixed(2);
      render();
    }
    last = t;
    requestAnimationFrame(loop);
  }

  // ---------- 启动 ----------
  resize();
  wire();
  buildKeyframeSliders();
  buildIdleSliders();
  render();
  requestAnimationFrame(() => { resize(); render(); });
  requestAnimationFrame(loop);
})();
