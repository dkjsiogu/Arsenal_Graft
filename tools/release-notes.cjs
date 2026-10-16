#!/usr/bin/env node
// 发布说明链路：把根目录 CHANGELOG.md 的 [Unreleased] 段接进 GitHub Release。
//
// 用法:
//   node tools/release-notes.cjs --unreleased        打印 [Unreleased] 段正文（发布说明正文）；段为空 ⇒ 退出 1
//   node tools/release-notes.cjs --check             只校验 [Unreleased] 段非空（发布前闸门，不输出正文）
//   node tools/release-notes.cjs --apply <x.y.z>     把 [Unreleased] 折成 "## [x.y.z] - 日期"，并在其上开一段新的 [Unreleased]
//   可选: --date YYYY-MM-DD 覆盖日期（默认取 Asia/Shanghai 当天）
//
// 段格式约定（本文件就是解析器，改 CHANGELOG 的分节方式前先读这里）:
//   · 段由行首 `## [名字]` 起头，到下一个 `## ` 行为止；`## [名字] - 日期` 里的日期可省。
//   · 段「非空」的判据 = 段内至少有一条 `- ` 列表项（标题、引用块、分隔线都不算内容）。
'use strict';

const fs = require('node:fs');
const path = require('node:path');

const DEFAULT_FILE = path.resolve(__dirname, '..', 'CHANGELOG.md');
const UNRELEASED = 'Unreleased';
const HEADING = /^## \[([^\]]+)\](?:\s*-\s*(.+?))?\s*$/;
const EMPTY_BLOCK = [
  '## [Unreleased]',
  '',
  '> 下一条变更写在这里；发布时本段会自动折成版本段，并在顶部换上新的一段。',
  '',
  '---',
  '',
].join('\n');

const { has, value } = parseArgs(process.argv.slice(2));
const FILE = value('file') ? path.resolve(value('file')) : DEFAULT_FILE;
const text = fs.readFileSync(FILE, 'utf8');

if (has('check')) {
  const body = sectionBody(text, UNRELEASED);
  if (body === null) fail(`CHANGELOG.md 里找不到 "## [${UNRELEASED}]" 段。`);
  if (isEmpty(body)) fail(emptyMessage());
  console.log('发布说明段非空 ✓');
  process.exit(0);
}

if (has('unreleased')) {
  const body = sectionBody(text, UNRELEASED);
  if (body === null) fail(`CHANGELOG.md 里找不到 "## [${UNRELEASED}]" 段。`);
  if (isEmpty(body)) fail(emptyMessage());
  process.stdout.write(stripSeparator(body) + '\n');
  process.exit(0);
}

if (has('apply')) {
  const version = value('apply');
  if (!/^\d+\.\d+\.\d+$/.test(version)) fail(`版本号要写成 x.y.z，收到: ${version}`);
  if (sectionBody(text, version) !== null) fail(`CHANGELOG.md 里已经有 [${version}] 段了，先核对再发。`);
  const body = sectionBody(text, UNRELEASED);
  if (body === null) fail(`CHANGELOG.md 里找不到 "## [${UNRELEASED}]" 段。`);
  if (isEmpty(body)) fail(emptyMessage());

  const date = value('date') || new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Shanghai' });
  const folded = `## [${version}] - ${date}\n\n${stripSeparator(body)}`;

  const heading = findHeading(text, UNRELEASED);
  const next = nextHeadingIndex(text, heading.end);
  const after = next < 0 ? '' : text.slice(next);
  const updated = text.slice(0, heading.start) + EMPTY_BLOCK + '\n' + folded + '\n\n---\n\n' + after;

  fs.writeFileSync(FILE, updated, 'utf8');
  console.log(`已将 [${UNRELEASED}] 折成 [${version}] - ${date}，并在顶部开了一段新的 [${UNRELEASED}]。`);
  process.exit(0);
}

console.log(`用法:
  node tools/release-notes.cjs --unreleased        打印 [Unreleased] 段（发布说明正文）
  node tools/release-notes.cjs --check             校验 [Unreleased] 非空
  node tools/release-notes.cjs --apply x.y.z       折成版本段（可加 --date YYYY-MM-DD）`);

function parseArgs(argv) {
  const map = new Map();
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (!arg.startsWith('--')) continue;
    const key = arg.slice(2);
    const next = argv[i + 1];
    if (next !== undefined && !next.startsWith('--')) {
      map.set(key, next);
      i++;
    } else {
      map.set(key, true);
    }
  }
  return { has: (key) => map.has(key), value: (key) => (map.get(key) === true ? '' : String(map.get(key) ?? '')) };
}

function findHeading(text, name) {
  let offset = 0;
  for (const line of text.split('\n')) {
    const match = HEADING.exec(line);
    if (match && match[1] === name) return { start: offset, end: offset + line.length };
    offset += line.length + 1;
  }
  return null;
}

function nextHeadingIndex(text, from) {
  const rest = text.slice(from);
  const match = /^## /m.exec(rest.slice(1));
  return match ? from + 1 + match.index : -1;
}

/** 段正文（含分隔线等尾随内容）；找不到该段返回 null。 */
function sectionBody(text, name) {
  const heading = findHeading(text, name);
  if (!heading) return null;
  const next = nextHeadingIndex(text, heading.end);
  return (next < 0 ? text.slice(heading.end) : text.slice(heading.end, next)).trim();
}

function isEmpty(body) {
  return !body.split('\n').some((line) => /^\s*-\s+\S/.test(line));
}

function stripSeparator(body) {
  return body.replace(/(\n\s*---\s*)+$/g, '').trim();
}

function emptyMessage() {
  return `CHANGELOG.md 的 [${UNRELEASED}] 段是空的：先在根目录 CHANGELOG.md 里写清楚这次改了什么（至少一条 "- " 条目）再发布。`;
}

function fail(message) {
  console.error(message);
  process.exit(1);
}
