#!/usr/bin/env node
/*
 * Cross-platform mechanical-arm visual check.
 *
 * Zero external dependencies: uses Node's child_process/fs/path only and the
 * repo-local PNG renderer. It validates the same render-boundary coordinate
 * mapping used by MechanicalArmLayer:
 *   work space:    +X player right, +Y up,   -Z forward
 *   vanilla model: +X player left,  +Y down, -Z forward
 */
const fs = require('fs');
const path = require('path');
const { spawnSync } = require('child_process');
const K = require('./mechanical-arm-kinematics.js');

const args = Object.fromEntries(process.argv.slice(2).map((arg) => {
    const i = arg.indexOf('=');
    return i < 0 ? [arg, 'true'] : [arg.slice(0, i), arg.slice(i + 1)];
}));

const outDir = path.resolve(args.out || 'build/model-preview/mechanical-arm-visual-check');
const arms = numberArg('arms', 4);
const progress = numberArg('progress', 0.40);
const width = numberArg('W', 760);
const height = numberArg('H', 760);
const target = K.v(0.0, 0.35, -1.60);

fs.mkdirSync(outDir, { recursive: true });

const views = [
    { name: 'back', yaw: 180, pitch: 12 },
    { name: 'side', yaw: 90, pitch: 12 },
    { name: 'front', yaw: 0, pitch: 12 },
];

const images = [];
for (const view of views) {
    const file = path.join(outDir, `vanilla-${view.name}.png`);
    runNode('render-arm.cjs', [
        'mode=rig',
        'space=vanilla',
        `arms=${arms}`,
        `progress=${progress}`,
        'deploy=1',
        `yaw=${view.yaw}`,
        `pitch=${view.pitch}`,
        `W=${width}`,
        `H=${height}`,
        'torso=1',
        `out=${file}`,
    ]);
    const stat = fs.statSync(file);
    images.push({ view: view.name, file, bytes: stat.size });
}

const checks = geometryChecks();
const report = {
    ok: checks.every((check) => check.ok),
    generatedAt: new Date().toISOString(),
    coordinateMapping: {
        work: '+X player right, +Y up, -Z forward',
        vanillaBodyModel: '+X player left, +Y down, -Z forward',
        transform: 'model = {-x, -y, z}',
    },
    params: { arms, progress, target },
    images,
    checks,
};

const reportFile = path.join(outDir, 'report.json');
fs.writeFileSync(reportFile, JSON.stringify(report, null, 2));

for (const check of checks) {
    console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name}: ${check.detail}`);
}
console.log(`wrote ${reportFile}`);
for (const image of images) {
    console.log(`wrote ${image.file}`);
}

if (!report.ok) {
    process.exit(1);
}

function geometryChecks() {
    const solved = [];
    for (let arm = 0; arm < arms; arm++) {
        const work = K.solve(arm, arms, progress, 0, target, 1);
        const model = K.toVanillaBodyModelLocal(work);
        solved.push({ arm, work, model });
    }

    const left = solved.find((s) => s.work.isLeft);
    const right = solved.find((s) => !s.work.isLeft);
    const elbowUp = solved.map((s) => s.work.elbow.y - s.work.root.y);
    const modelElbowUp = solved.map((s) => s.model.elbow.y - s.model.root.y);
    const forward = solved.map((s) => s.model.end.z - s.model.root.z);
    const nonBlankImages = images.every((image) => image.bytes > 8192);

    return [
        {
            name: 'left root maps to vanilla +X',
            ok: !!left && left.work.root.x < 0 && left.model.root.x > 0,
            detail: left ? `work.x=${fmt(left.work.root.x)} model.x=${fmt(left.model.root.x)}` : 'no left arm',
        },
        {
            name: 'right root maps to vanilla -X',
            ok: !!right && right.work.root.x > 0 && right.model.root.x < 0,
            detail: right ? `work.x=${fmt(right.work.root.x)} model.x=${fmt(right.model.root.x)}` : 'no right arm',
        },
        {
            name: 'upper-back work +Y maps to vanilla negative Y',
            ok: solved.every((s) => s.work.root.y > 0 && s.model.root.y < 0),
            detail: solved.map((s) => `a${s.arm}:${fmt(s.work.root.y)}->${fmt(s.model.root.y)}`).join(' '),
        },
        {
            name: 'elbows bend upward in work space',
            ok: elbowUp.every((dy) => dy > 0.10),
            detail: elbowUp.map(fmt).join(', '),
        },
        {
            name: 'upward work bend appears as negative vanilla Y',
            ok: modelElbowUp.every((dy) => dy < -0.10),
            detail: modelElbowUp.map(fmt).join(', '),
        },
        {
            name: 'end effectors extend forward in vanilla -Z',
            ok: forward.every((dz) => dz < -0.25),
            detail: forward.map(fmt).join(', '),
        },
        {
            name: 'rendered PNGs are non-empty',
            ok: nonBlankImages,
            detail: images.map((image) => `${image.view}:${image.bytes}b`).join(' '),
        },
    ];
}

function runNode(script, scriptArgs) {
    const result = spawnSync(process.execPath, [path.join(__dirname, script), ...scriptArgs], {
        cwd: path.resolve(__dirname, '..'),
        encoding: 'utf8',
        stdio: ['ignore', 'pipe', 'pipe'],
    });
    if (result.status !== 0) {
        process.stdout.write(result.stdout || '');
        process.stderr.write(result.stderr || '');
        throw new Error(`${script} failed with exit ${result.status}`);
    }
    if (args.verbose === 'true') {
        process.stdout.write(result.stdout || '');
        process.stderr.write(result.stderr || '');
    }
}

function numberArg(name, fallback) {
    return args[name] === undefined ? fallback : Number(args[name]);
}

function fmt(value) {
    return Number(value).toFixed(3);
}
