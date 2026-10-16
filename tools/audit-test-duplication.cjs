#!/usr/bin/env node
// 测试重复度审计：为「先合并／参数化，还是抬预算」提供可复算读数（只读，不写任何文件）。
//
// 用法: node tools/audit-test-duplication.cjs [--threshold 0.90]
//
// 口径与 docs 里的测试预算闸门一致：按注解行计数（@Test / @ParameterizedTest / @RepeatedTest 各算 1），
// 源码目录 src/test/java/**/*Test.java。输出四段：
//   ① 类数 / 方法数总览（与 TestGrowthPolicyTest 的断言同口径）
//   ② 方法数 Top 类
//   ③ 规范化后**完全同形**的方法分组（字面量与数字已抹平）⇒ 参数化的直接候选
//   ④ 同文件内 token 相似度 ≥ 阈值的方法对 ⇒ 需人工核对语义是否真的重复
// 抬价前先跑它：若 ③④ 都空，说明合并路线已到顶，抬价才有依据（见 TestGrowthPolicyTest 的 2026-10-16 段）。
'use strict';

const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.resolve(__dirname, '..');
const TEST_ROOT = path.join(ROOT, 'src', 'test', 'java');
const ANN = /^\s*@(Test|ParameterizedTest|RepeatedTest)\s*$/gm;
const thresholdArg = process.argv.indexOf('--threshold');
const THRESHOLD = thresholdArg >= 0 ? Number(process.argv[thresholdArg + 1]) : 0.9;

function walk(dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const abs = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walk(abs));
    else if (entry.name.endsWith('Test.java')) out.push(abs);
  }
  return out.sort();
}

function extractMethods(src) {
  const out = [];
  ANN.lastIndex = 0;
  let match;
  while ((match = ANN.exec(src)) !== null) {
    const open = src.indexOf('{', match.index + match[0].length);
    if (open < 0) continue;
    const sig = src.slice(match.index + match[0].length, open);
    let depth = 0;
    let end = open;
    for (; end < src.length; end++) {
      if (src[end] === '{') depth++;
      else if (src[end] === '}') {
        depth--;
        if (depth === 0) break;
      }
    }
    const name = /(\w+)\s*\(/.exec(sig);
    out.push({ kind: match[1], name: name ? name[1] : '?', body: src.slice(open, end + 1) });
  }
  return out;
}

function strip(body) {
  return body
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/\/\/[^\n]*/g, '');
}

function normalize(body) {
  return strip(body)
    .replace(/"(?:\\.|[^"\\])*"/g, '"S"')
    .replace(/'(?:\\.|[^'\\])*'/g, "'C'")
    .replace(/\b\d+(?:\.\d+)?[fFdDlL]?\b/g, '#')
    .replace(/\s+/g, ' ')
    .trim();
}

function tokens(body) {
  return new Set(strip(body).match(/\w+|[^\s\w]/g) || []);
}

function jaccard(a, b) {
  if (!a.size || !b.size) return 0;
  let shared = 0;
  for (const t of a) if (b.has(t)) shared++;
  return shared / (a.size + b.size - shared);
}

const files = walk(TEST_ROOT);
const perClass = new Map();
const shapes = new Map();
const records = [];
let parameterized = 0;

for (const file of files) {
  const cls = path.basename(file, '.java');
  const ms = extractMethods(fs.readFileSync(file, 'utf8'));
  perClass.set(cls, ms.length);
  for (const m of ms) {
    if (m.kind === 'ParameterizedTest') parameterized++;
    const norm = normalize(m.body);
    if (!shapes.has(norm)) shapes.set(norm, []);
    shapes.get(norm).push(`${cls}.${m.name}`);
    records.push({ cls, ...m, norm, toks: tokens(m.body) });
  }
}

const total = [...perClass.values()].reduce((a, b) => a + b, 0);
console.log(`测试类 ${files.length} 个 / 方法（注解行）${total} 个，其中参数化 ${parameterized} 个`);
console.log(`口径: ${path.relative(ROOT, TEST_ROOT)}/**/*Test.java 的注解行计数`);
console.log('');

console.log('① 方法数 Top 15 的类');
for (const [cls, n] of [...perClass.entries()].sort((a, b) => b[1] - a[1]).slice(0, 15)) {
  console.log(`  ${String(n).padStart(4)}  ${cls}`);
}
console.log('');

const dupGroups = [...shapes.values()].filter((g) => g.length > 1);
const savings = dupGroups.reduce((a, g) => a + g.length - 1, 0);
console.log(`② 规范化后完全同形的分组: ${dupGroups.length} 组（${dupGroups.reduce((a, g) => a + g.length, 0)} 个方法）`);
console.log(`   每组压成 1 个参数化方法最多可省: ${savings} 个名额`);
for (const g of dupGroups.sort((a, b) => b.length - a.length)) console.log(`   x${g.length}  ${g.join(', ')}`);
console.log('');

const pairs = [];
const byClass = new Map();
for (const r of records) {
  if (!byClass.has(r.cls)) byClass.set(r.cls, []);
  byClass.get(r.cls).push(r);
}
for (const [cls, rs] of byClass) {
  for (let i = 0; i < rs.length; i++) {
    for (let j = i + 1; j < rs.length; j++) {
      const score = jaccard(rs[i].toks, rs[j].toks);
      if (score >= THRESHOLD) pairs.push({ score, cls, a: rs[i].name, b: rs[j].name });
    }
  }
}
console.log(`③ 同文件内 token 相似度 ≥ ${THRESHOLD} 的方法对: ${pairs.length} 对（需人工核对语义，形状相同 ≠ 行为重复）`);
for (const p of pairs.sort((x, y) => y.score - x.score)) {
  console.log(`   ${p.score.toFixed(3)}  ${p.cls}: ${p.a} ↔ ${p.b}`);
}
