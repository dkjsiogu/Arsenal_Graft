#!/usr/bin/env node
// 生成 Arsenal Graft 改造目录页:全部模板 + 贴图(base64 内嵌) + 中文描述 + 规则效果可读化。
// 输出: mod-catalog.html(自包含单文件)
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const tplDir = path.join(root, 'src/main/resources/data/arsenalgraft/arsenal_modifications');
const zh = JSON.parse(fs.readFileSync(path.join(root, 'src/main/resources/assets/arsenalgraft/lang/zh_cn.json'), 'utf8'));
const texDir = path.join(root, 'src/main/resources/assets/arsenalgraft/textures/gui/modification');

const ROUTE_ZH = { mechanical: '机械', magic: '魔法', flesh: '血肉', heterograft: '异质移植', survival: '生存', hybrid: '混搭', general: '通用' };
const STAGE_ZH = { early: '早期', mid: '中期', late: '后期', endgame: '终局' };
const ROLE_ZH = { actuator: '执行器', sensor: '传感器', reservoir: '储库', converter: '转换器', governor: '调控器', support: '支持' };
const SLOT_ZH = { HEAD: '头部', CHEST: '躯干', HAND: '手臂', LEGS: '腿部', FEET: '足部', BACK: '背部', INTERNAL: '内置', UNIVERSAL: '通用', TORSO: '躯干' };

function effectSummary(then) {
  const parts = [];
  for (const e of then) {
    if (e.multiply_event) parts.push('输出乘区 ×' + exprText(e.multiply_event));
    else if (e.add_bonus) parts.push('追加吸收 +' + exprText(e.add_bonus));
    else if (e.set_magnitude) parts.push('覆写强度 ' + exprText(e.set_magnitude));
    else if (e.cancel_event) parts.push('取消事件');
    else if (e.emit_signal) parts.push('写信号 ' + e.emit_signal.signal + ' ' + exprText(e.emit_signal.amount || 1));
    else if (e.add_signal) parts.push('累加信号 ' + e.add_signal.signal + ' +' + exprText(e.add_signal.amount || 1));
    else if (e.consume_signal) parts.push('消耗信号 ' + e.consume_signal.signal + ' ' + exprText(e.consume_signal.amount || 1));
    else if (e.consume_stored_impact) parts.push('消耗全部蓄能冲击并入本次攻击');
    else if (e.store_absorbed_impact) parts.push('把招架吸收量存入蓄能');
    else if (e.reactive_parry) parts.push('触发式招架:威胁脉冲→招架+吸收');
    else if (e.record_cast) parts.push('记录施法(施法计数/奥压)');
    else if (e.store_impulse) parts.push('在飞事件幅度存入蓄能');
    else if (e.attribute) parts.push('属性 ' + e.attribute.id + ' +' + exprText(e.attribute.amount) + (e.attribute.durationTicks ? `(${e.attribute.durationTicks}t)` : '(本tick)'));
    else if (e.heal) parts.push('治疗 ' + exprText(e.heal));
    else if (e.grant_absorption) parts.push('赋予吸收护盾 ' + exprText(e.grant_absorption));
    else if (e.spend_health) parts.push('消耗生命 ' + exprText(e.spend_health));
    else if (e.consume_mana) parts.push('消耗魔力 ' + exprText(e.consume_mana));
    else if (e.restore_mana) parts.push('回复魔力 ' + exprText(e.restore_mana));
    else if (e.mana_shield) parts.push(`魔力护盾(每点${e.mana_shield.resource === 'arcane_energy' ? '奥能' : '魔力'}吸收${exprText(e.mana_shield.absorb_per_mana)}，上限${Math.round(Number(e.mana_shield.max_absorb_ratio) * 100 || 0)}%)`);
    else if (e.scale_damage) parts.push('伤害 ×' + exprText(e.scale_damage));
    else if (e.set_damage) parts.push('覆写伤害 ' + exprText(e.set_damage));
    else if (e.armor_pierce !== undefined) parts.push('护甲穿透 ' + (e.armor_pierce * 100) + '%(绕甲重投)');
    else if (e.convert_damage) parts.push('伤害全额转 ' + e.convert_damage);
    else if (e.damage) parts.push('追加 ' + e.damage.type.split(':')[1] + ' 伤害 ' + exprText(e.damage.amount) + (e.damage.target === 'victim' ? '(命中目标)' : '(反击)'));
    else if (e.apply_effect) parts.push(`附加状态 ${e.apply_effect.effect.split(':')[1]}×${exprText(e.apply_effect.amplifier)}+1/${e.apply_effect.durationTicks}t(${e.apply_effect.target === 'attacker' ? '反击目标' : '命中目标'})`);
    else if (e.burst_signal) parts.push(`释放信号[${e.burst_signal.signal}]×${exprText(e.burst_signal.ratio)} 为 ${e.burst_signal.type.split(':')[1]} 伤害并清空`);
    else if (e.damage_area) parts.push(`以${e.damage_area.center === 'attacker' ? '攻击者' : '目标'}为心,半径${exprText(e.damage_area.radius)}内最多${e.damage_area.max_targets || 6}目标 ${e.damage_area.type.split(':')[1]} 伤害${exprText(e.damage_area.amount)}`);
    else if (e.blade_wave) parts.push(`破空气刃：伤害${exprText(e.blade_wave.amount)}、射程${exprText(e.blade_wave.range ?? 6)}格、宽${exprText(e.blade_wave.width ?? 1.6)}格`);
    else if (e.ground_slam) parts.push(`碎地震击：半径${exprText(e.ground_slam.radius ?? 5)}格伤害${exprText(e.ground_slam.amount)}(撞墙追加${exprText(e.ground_slam.wallBonus ?? 25)})`);
    else if (e.steam_blast) parts.push(`蒸汽爆破：半径${exprText(e.steam_blast.radius ?? 3.5)}格伤害${exprText(e.steam_blast.amount)}并吹散弹幕`);
    else if (e.chain_arc) parts.push(`链式电弧：伤害${exprText(e.chain_arc.amount)}、弹跳${exprText(e.chain_arc.jumps ?? 4)}次(距${exprText(e.chain_arc.range ?? 6)}格)`);
    else if (e.pulse_ring) parts.push(`${e.pulse_ring.style === 'thermal' ? '灼热气浪环' : '奥能脉冲环'}：半径${exprText(e.pulse_ring.radius ?? 5)}格${e.pulse_ring.amount ? '伤害' + exprText(e.pulse_ring.amount) : '震退'}${e.pulse_ring.levitateTicks ? '+浮空' : ''}`);
    else if (e.deflect_field) parts.push(`偏转力场：半径${exprText(e.deflect_field.radius ?? 4)}格反弹弹幕并震退近战`);
    else if (e.bleed_stack) parts.push(`动脉撕裂：每层${exprText(e.bleed_stack.perStack ?? 6)}伤，满${e.bleed_stack.maxStacks ?? 5}层引爆${exprText(e.bleed_stack.burstAmount ?? 28)}范围伤`);
    else if (e.guillotine_execute) parts.push(`断头台处决：斩杀线${exprText(e.guillotine_execute.executeThreshold ?? 80)}血(首领封顶${exprText(e.guillotine_execute.bossCap ?? 120)})`);
    else if (e.siphon_buff) parts.push(`窃取目标增益状态(${exprText(e.siphon_buff)}t)`);
    else parts.push(JSON.stringify(e).slice(0, 60));
  }
  return parts.join('；');
}
function exprText(v) {
  if (typeof v === 'number') return String(v);
  if (!v || typeof v !== 'object') return '';
  const k = Object.keys(v)[0];
  const val = v[k];
  switch (k) {
    case 'mul': return Array.isArray(val) ? val.map(exprText).join('×') : exprText(val);
    case 'add': return Array.isArray(val) ? '(' + val.map(exprText).join('+') + ')' : exprText(val);
    case 'sub': case 'div': return Array.isArray(val) ? val.map(exprText).join(k === 'sub' ? '−' : '÷') : exprText(val);
    case 'clamp': {
      const value = exprText(val.value);
      if (val.min === undefined) return val.max === undefined ? value : `min(${value},${exprText(val.max)})`;
      if (val.max === undefined) return `max(${value},${exprText(val.min)})`;
      return `clamp(${value},${exprText(val.min)},${exprText(val.max)})`;
    }
    case 'signal': return typeof val === 'string' ? `信号[${val}]` : `信号[${val.id}${val.excludeSource ? '，排除 ' + val.excludeSource : ''}]`;
    case 'curios': return typeof val === 'string' ? (val === 'equipped_count' ? 'Curios 装备数' : `Curios[${val}]`) : `Curios 属性合计[${val.attribute}]`;
    case 'vitality_multiplier': return '生命乘区';
    case 'amp_multiplier': return '放大器乘区';
    case 'self': return `自身[${val}]`;
    case 'victim': return `目标[${val}]`;
    case 'event': return `事件[${val}]`;
    case 'effect': return typeof val === 'string' ? `效果[${val}]` : `效果[${val.id || val.target || '?'}]`;
    case 'count': return typeof val === 'string' ? `计数[${val}]` : `计数[${val.organs_wired || val.organs_outputting || val.organs_with_tag || '?'}]`;
    case 'attribute': return `属性[${val}]`;
    case 'min': return Array.isArray(val) ? `min(${val.map(exprText).join(',')})` : '';
    case 'max': return Array.isArray(val) ? `max(${val.map(exprText).join(',')})` : '';
    default: return String(val);
  }
}
function condText(c) {
  if (!c) return '恒真';
  const ks = Object.keys(c);
  if (ks.includes('all')) return c.all.map(condText).join(' 且 ');
  if (ks.includes('any')) return '(' + c.any.map(condText).join(' 或 ') + ')';
  if (ks.includes('not')) return '非(' + condText(c.not) + ')';
  if (ks.includes('damage_type')) return c.damage_type === '#minecraft:is_projectile' ? '投射物伤害' : '伤害类型 ' + c.damage_type;
  const lhs = ks.filter(k => !['<', '>', '<=', '>=', '==', '!='].includes(k))[0];
  const cmp = ks.find(k => ['<', '>', '<=', '>=', '==', '!='].includes(k));
  const lv = c[lhs];
  const lhsTxt = exprText({ [lhs]: lv });
  const rhsTxt = typeof c[cmp] === 'object' ? exprText(c[cmp]) : c[cmp];
  return `${lhsTxt} ${cmp} ${rhsTxt}`;
}
function compSummary(t) {
  const parts = [];
  for (const c of t.components || []) {
    if (c.type === 'attribute') {
      for (const [attr, m] of Object.entries(c.modifiers || {})) {
        const op = m.operation === 'MULTIPLY_TOTAL' ? '×' : m.operation === 'MULTIPLY_BASE' ? '×基' : '+';
        parts.push(`${attr.split(':')[1]} ${op}${m.amount}`);
      }
    } else if (c.type === 'inventory') parts.push(`储物×${c.slots}(${c.slotFilter || 'ANY'})`);
    else if (c.type === 'heterograft') parts.push(`机械臂${c.preset ? ':' + c.preset : ''}×${c.slots || c.arms?.length || ''}`);
    else if (c.type === 'regen') parts.push(`再生${c.healPerPulse}/每${c.intervalTicks}t`);
    else if (c.type === 'void_aspect') parts.push(`虚相导管(并发${c.maxConcurrentCasts || 1})`);
    else if (c.type === 'hex_core') parts.push(`咒核${c.preset ? ':' + c.preset : ''}(并发${c.maxConcurrentCasts || 1})`);
    else if (c.type === 'auto_attack') parts.push(`战斗芯片(${c.targetMode || 'AOE'})`);
    else if (c.type === 'spell_targeting') parts.push(`索敌芯片(${c.targetMode || 'AOE'})`);
    else if (c.type === 'genetic') parts.push(`基因飞升:${c.kind === 'muscle' ? '高密肌骨' : c.kind === 'inertia' ? '惯性控制' : c.kind === 'reconstruction' ? '细胞重建' : c.kind}`);
    else if (c.type === 'arcane_art') parts.push(`原生术式:${c.kind === 'cataclysm' ? '天坠' : c.kind === 'gravity' ? '引力' : c.kind === 'incarnation' ? '法身' : c.kind}`);
    else if (c.type === 'ranged_weapon') parts.push(`机械兵器:${c.kind === 'laser' ? '聚束臂炮' : c.kind === 'missile' ? '三联导弹' : c.kind}(射程${c.range || '?'})`);
    else if (c.type === 'effect') parts.push(`效果×${c.effects?.length || 0}`);
    else parts.push(c.type);
  }
  return parts.join(' · ') || '纯身体契约';
}

const mods = [];
for (const f of fs.readdirSync(tplDir)) {
  if (!f.endsWith('.json')) continue;
  const t = JSON.parse(fs.readFileSync(path.join(tplDir, f), 'utf8'));
  const id = t.id || f.replace('.json', '');
  const b = t.body || {};
  const rules = t.rules || [];
  const imgPath = path.join(texDir, id + '.png');
  const icon = fs.existsSync(imgPath)
    ? 'data:image/png;base64,' + fs.readFileSync(imgPath).toString('base64')
    : null;
  const reqs = (t.requirements || []).map(r => `${r.item.split(':')[1]}×${r.count}`).join(', ');
  mods.push({
    id,
    name: zh['modification.arsenalgraft.' + id] || id,
    desc: zh['modification.arsenalgraft.' + id + '.desc'] || '',
    slot: SLOT_ZH[t.slotType] || t.slotType,
    slotRaw: t.slotType,
    chip: t.chipCost || 0,
    max: t.maxInstallCount || 1,
    reqs,
    route: b.route || 'general',
    routeZh: ROUTE_ZH[b.route] || b.route,
    stage: b.stage || '',
    stageZh: STAGE_ZH[b.stage] || '',
    role: b.role || '',
    roleZh: ROLE_ZH[b.role] || '',
    resources: Object.entries(b.resources || {}).map(([k, v]) => `${k}:${v}`).join(' · '),
    listens: b.listens || [],
    outputs: b.outputs || [],
    tags: t.tags || [],
    components: compSummary(t),
    rules: rules.map(r => ({
      when: r.when.damage ? (r.when.damage === 'dealt' ? '造成伤害时' : '承受伤害时')
        : r.when.tick ? `每tick(${r.when.tick})`
        : r.when.bus ? `${r.when.bus}总线:${r.when.role}`
        : r.when.lifecycle ? r.when.lifecycle : JSON.stringify(r.when),
      cond: condText(r.if),
      then: effectSummary(r.then || []),
    })),
    icon,
  });
}
mods.sort((a, b) => a.routeZh.localeCompare(b.routeZh, 'zh') || a.id.localeCompare(b.id));

const dataJson = JSON.stringify(mods);
const html = `<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Arsenal Graft 改造目录 · ${mods.length} 件</title>
<link rel="icon" type="image/png" href="${mods.find(m => m.icon)?.icon || 'data:,'}">
<style>
:root{--bg:#0b0e14;--panel:#11161f;--line:#243044;--text:#c8d4e8;--dim:#6d7d99;--accent:#4dd8c0;--magic:#b48cff;--flesh:#ff8c9e;--mech:#ffb84d;--kinetic:#ffb84d;--arc:#b48cff}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--text);font:14px/1.5 "Segoe UI","PingFang SC","Microsoft YaHei",sans-serif}
header{padding:18px 22px;border-bottom:1px solid var(--line);position:sticky;top:0;background:rgba(11,14,20,.94);backdrop-filter:blur(6px);z-index:9}
h1{font-size:20px;margin:0 0 10px}.accent{color:var(--accent)}
.filters{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
.filters input{background:#0e131c;border:1px solid var(--line);color:var(--text);padding:6px 10px;border-radius:6px;width:220px;max-width:100%}
#routeChips{display:flex;flex-wrap:wrap;gap:6px}
.chip{background:#0e131c;border:1px solid var(--line);color:var(--dim);padding:5px 10px;border-radius:20px;cursor:pointer;font-size:12px}
.chip.on{border-color:var(--accent);color:var(--accent)}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,290px),1fr));gap:14px;padding:18px 22px}
.card{background:var(--panel);border:1px solid var(--line);border-radius:10px;padding:12px;position:relative;display:flex;flex-direction:column;gap:8px;min-width:0;overflow-wrap:anywhere}
.card:hover{border-color:#3a4d6b}
.card .head{display:flex;gap:10px;align-items:flex-start}
.card .head>div{min-width:0}
.card img,.card .ph{box-sizing:content-box;width:64px;height:64px;border-radius:6px;image-rendering:pixelated;background:#0d1219;border:1px solid var(--line);flex:0 0 64px}
.ph{display:flex;align-items:center;justify-content:center;font-size:22px;font-weight:700}
.card h3{margin:0;font-size:15px}.card .id{color:var(--dim);font-size:11px}
.meta{display:flex;flex-wrap:wrap;gap:4px;font-size:11px}
.badge{border:1px solid var(--line);border-radius:4px;padding:1px 6px;color:var(--dim)}
.badge.slot{color:var(--accent)}.badge.chipc{color:#ffd76a}
.route-m{color:var(--mech)}.route-a{color:var(--arc)}.route-f{color:var(--flesh)}
.desc{color:#aebbd2;font-size:13px}
.sig{font-size:11px;color:var(--dim)}
.sig b{color:#8fd6ff}.sig i{color:#ff9d9d;font-style:normal}
.rules{border-top:1px dashed var(--line);padding-top:8px;font-size:12px;color:#9fb4d8}
.rule{margin:4px 0}.rule .w{color:var(--accent)}.rule .c{color:#e8c06a}
.comp{font-size:11px;color:var(--dim)}
footer{color:var(--dim);text-align:center;padding:18px;font-size:12px}
.route-mech{border-top:2px solid #ffb84d}.route-magic{border-top:2px solid #b48cff}.route-flesh{border-top:2px solid #ff8c9e}.route-other{border-top:2px solid #4dd8c0}
</style></head><body>
<header><h1><span class="accent">Arsenal Graft</span> 改造目录 · ${mods.length} 件(贴图 ${mods.filter(m=>m.icon).length} 件)</h1>
<div class="filters">
<input id="q" aria-label="搜索改造" placeholder="搜索名称/描述/效果/信号…">
<span id="routeChips"></span>
</div></header>
<div class="grid" id="grid"></div>
<footer>数据来自真实数据包 arsenal_modifications + 语言包 · Arsenal Duel 目录页</footer>
<script>
const MODS=${dataJson};
const ROUTES=[...new Set(MODS.map(m=>m.routeZh))];
const routeChips=document.getElementById('routeChips');
const allChip=el('button','全部','chip on');allChip.setAttribute('aria-pressed','true');allChip.onclick=()=>setRoute(null);routeChips.appendChild(allChip);
for(const r of ROUTES){const c=el('button',r,'chip');c.setAttribute('aria-pressed','false');c.onclick=()=>setRoute(r);routeChips.appendChild(c);}
let route=null;
function el(tag,txt,cls){const e=document.createElement(tag);e.textContent=txt;e.className=cls||'';return e;}
function setRoute(r){route=r;[...routeChips.children].forEach(c=>{const active=c.textContent===(r||'全部');c.classList.toggle('on',active);c.setAttribute('aria-pressed',String(active));});render();}
function routeClass(m){return m.route==='mechanical'?'route-mech':m.route==='magic'?'route-magic':m.route==='flesh'?'route-flesh':'route-other';}
function ph(m){const colors={'机械':'#ffb84d','魔法':'#b48cff','血肉':'#ff8c9e','异质移植':'#ffb84d','生存':'#4dd8c0','混搭':'#7fe3ff','通用':'#8b9bb8'};return colors[m.routeZh]||'#8b9bb8';}
function render(){
 const q=document.getElementById('q').value.toLowerCase();
 const grid=document.getElementById('grid');grid.innerHTML='';
 let n=0;
 for(const m of MODS){
  if(route&&m.routeZh!==route)continue;
  const hay=(m.name+' '+m.id+' '+m.desc+' '+m.components+' '+m.rules.map(r=>r.then+' '+r.cond+' '+r.when).join(' ')).toLowerCase();
  if(q&&!hay.includes(q))continue;n++;
  const card=document.createElement('div');card.className='card '+routeClass(m);
  const head=document.createElement('div');head.className='head';
  if(m.icon){const img=document.createElement('img');img.src=m.icon;img.alt=m.name;head.appendChild(img);}
  else{const d=document.createElement('div');d.className='ph';d.style.color=ph(m);d.textContent=m.slot.slice(0,1);head.appendChild(d);}
  const hd=document.createElement('div');
  const h=document.createElement('h3');h.textContent=m.name;hd.appendChild(h);
  const id=document.createElement('div');id.className='id';id.textContent=m.id;hd.appendChild(id);
  head.appendChild(hd);card.appendChild(head);
  const meta=document.createElement('div');meta.className='meta';
  meta.appendChild(badge(m.routeZh,'badge route-'+({机械:'m',魔法:'a',血肉:'f'}[m.routeZh]||'m')));
  if(m.stageZh)meta.appendChild(badge(m.stageZh+'·'+m.roleZh));
  meta.appendChild(badge(m.slot,'badge slot'));
  meta.appendChild(badge(m.chip+'芯片','badge chipc'));
  if(m.max>1)meta.appendChild(badge('×'+m.max));
  for(const t of m.tags.slice(0,3))meta.appendChild(badge(t));
  card.appendChild(meta);
  if(m.desc){const d=document.createElement('div');d.className='desc';d.textContent=m.desc;card.appendChild(d);}
  if(m.resources){const r=document.createElement('div');r.className='comp';r.textContent='负载 '+m.resources+(m.reqs?' · 材料 '+m.reqs:'');card.appendChild(r);}
  if(m.components){const c=document.createElement('div');c.className='comp';c.textContent=m.components;card.appendChild(c);}
  if(m.listens.length||m.outputs.length){const s=document.createElement('div');s.className='sig';
   s.innerHTML='听 <b>'+m.listens.join('</b>·<b>')+'</b> → 写 <i>'+m.outputs.join('</i>·<i>')+'</i>';card.appendChild(s);}
  if(m.rules.length){const rw=document.createElement('div');rw.className='rules';
   for(const r of m.rules){const d=document.createElement('div');d.className='rule';
    d.innerHTML='<span class="w">['+r.when+']</span> <span class="c">'+r.cond+'</span> → '+r.then;rw.appendChild(d);}
   card.appendChild(rw);}
  grid.appendChild(card);
 }
 document.querySelector('h1').innerHTML='<span class="accent">Arsenal Graft</span> 改造目录 · 显示 '+n+' / '+MODS.length+' 件(贴图 '+MODS.filter(m=>m.icon).length+' 件)';
}
function badge(t,cls){const b=document.createElement('span');b.className='badge '+(cls||'');b.textContent=t;return b;}
document.getElementById('q').addEventListener('input',render);
render();
</script></body></html>`;
fs.mkdirSync(path.join(root, '.web-catalog'), { recursive: true });
fs.writeFileSync(path.join(root, '.web-catalog', 'mod-catalog.html'), html);
console.log('written mod-catalog.html', (html.length / 1024).toFixed(0) + 'KB', 'mods=' + mods.length, 'icons=' + mods.filter(m => m.icon).length);
