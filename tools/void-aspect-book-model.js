const MODEL = {
    halfWidth: 0.58,
    depth: 0.76,
    coverThickness: 0.034,
    pageInsetX: 0.150,
    pageInsetZ: 0.120,
    pageStack: 0.030,
    spineHalfWidth: 0.045,
    openDegrees: 18,
    pageFlipDegrees: 18,
    pageCurl: 0.055,
    coverUv: [[0.0, 0.125], [0.5, 0.125], [0.5, 0.4125], [0.0, 0.4125]],
};

function buildBook(age = 0, coverColor = [137, 91, 39]) {
    const flip = Math.sin(age * 0.08) * MODEL.pageFlipDegrees;
    const parts = [];
    parts.push(spine());
    parts.push(cover(-1, -MODEL.openDegrees, coverColor, 'left cover'));
    parts.push(cover(1, MODEL.openDegrees, coverColor, 'right cover'));
    parts.push(visibleCoverMargins(-1, -MODEL.openDegrees, 'left visible cover'));
    parts.push(visibleCoverMargins(1, MODEL.openDegrees, 'right visible cover'));
    parts.push(coverDetails(-1, -MODEL.openDegrees));
    parts.push(coverDetails(1, MODEL.openDegrees));
    parts.push(openPage(-1, -MODEL.openDegrees * 0.72, 'left open page'));
    parts.push(openPage(1, MODEL.openDegrees * 0.72, 'right open page'));
    parts.push(turningPage(-1, -MODEL.openDegrees * 0.22 + flip, 'turning page'));
    parts.push(pageLines(-1, -MODEL.openDegrees * 0.72));
    parts.push(pageLines(1, MODEL.openDegrees * 0.72));
    return parts.flat(2);
}

function cover(side, degrees, color, name) {
    const w0 = MODEL.spineHalfWidth * side;
    const w1 = MODEL.halfWidth * side;
    const z0 = -MODEL.depth * 0.5;
    const z1 = MODEL.depth * 0.5;
    return [
        panel(side, degrees, w0, w1, z0, z1, -MODEL.coverThickness, color, name + ' outer', true),
        panel(side, degrees, w0, w1, z0, z1, 0, shade(color, 0.72), name + ' inner', false),
        edgeBox(side, degrees, w1, z0, z1, color, name + ' fore edge'),
    ];
}

function visibleCoverMargins(side, degrees, name) {
    const coverX0 = MODEL.spineHalfWidth * side;
    const coverX1 = MODEL.halfWidth * side;
    const pageX1 = (MODEL.halfWidth - MODEL.pageInsetX) * side;
    const coverZ0 = -MODEL.depth * 0.5;
    const coverZ1 = MODEL.depth * 0.5;
    const pageZ0 = coverZ0 + MODEL.pageInsetZ;
    const pageZ1 = coverZ1 - MODEL.pageInsetZ;
    const y = 0.003;
    return [
        panel(side, degrees, pageX1, coverX1, coverZ0, coverZ1, y, [137, 91, 39], name + ' fore', true),
        panel(side, degrees, coverX0, pageX1, coverZ0, pageZ0, y, [137, 91, 39], name + ' top', true),
        panel(side, degrees, coverX0, pageX1, pageZ1, coverZ1, y, [137, 91, 39], name + ' bottom', true),
    ];
}

function coverDetails(side, degrees) {
    const y = -MODEL.coverThickness - 0.004;
    const z0 = -MODEL.depth * 0.42;
    const z1 = MODEL.depth * 0.42;
    const inner = (MODEL.spineHalfWidth + 0.055) * side;
    const outer = (MODEL.halfWidth - 0.030) * side;
    const clasp0 = (MODEL.halfWidth - 0.150) * side;
    const clasp1 = (MODEL.halfWidth - 0.055) * side;
    return [
        panel(side, degrees, inner, outer, z0, z0 + 0.018, y, [247, 223, 162], 'cover border north', false),
        panel(side, degrees, inner, outer, z1 - 0.018, z1, y, [247, 223, 162], 'cover border south', false),
        panel(side, degrees, clasp0, clasp1, -0.035, 0.035, y - 0.003, [236, 197, 107], 'cover clasp', false),
    ];
}

function spine() {
    const x0 = -MODEL.spineHalfWidth;
    const x1 = MODEL.spineHalfWidth;
    const z0 = -MODEL.depth * 0.5;
    const z1 = MODEL.depth * 0.5;
    return panel(1, 0, x0, x1, z0, z1, -MODEL.coverThickness * 0.55, [178, 124, 45], 'gold spine', false);
}

function openPage(side, degrees, name) {
    const x0 = MODEL.spineHalfWidth * side;
    const x1 = (MODEL.halfWidth - MODEL.pageInsetX) * side;
    const z0 = -MODEL.depth * 0.5 + MODEL.pageInsetZ;
    const z1 = MODEL.depth * 0.5 - MODEL.pageInsetZ;
    return [
        curvedPanel(side, degrees + side * 1.4, x0, x1, z0, z1, 0.014, [225, 201, 142], name + ' shadow', 0.018),
        curvedPanel(side, degrees, x0, x1, z0 + 0.020, z1 - 0.020, 0.045, [255, 239, 194], name, 0.026),
    ];
}

function turningPage(side, degrees, name) {
    const x0 = MODEL.spineHalfWidth * side;
    const x1 = (MODEL.halfWidth - MODEL.pageInsetX * 2.2) * side;
    const z0 = -MODEL.depth * 0.5 + MODEL.pageInsetZ * 1.8;
    const z1 = MODEL.depth * 0.5 - MODEL.pageInsetZ * 1.8;
    return curvedPanel(side, degrees, x0, x1, z0, z1, 0.090, [255, 239, 194], name, MODEL.pageCurl);
}

function pageLines(side, degrees) {
    const lines = [];
    const x0 = 0.115 * side;
    const x1 = 0.300 * side;
    for (let i = 0; i < 6; i++) {
        const z = -0.23 + i * 0.083;
        lines.push(panel(side, degrees, x0, 0.390 * side - side * i * 0.018, z, z + 0.010, 0.074,
            [83, 58, 118], 'ink line ' + side + ' ' + i, false));
    }
    return lines;
}

function panel(side, degrees, x0, x1, z0, z1, y, color, name, textured) {
    const points = transformQuad(degrees, [
        [x0, y, z0],
        [x1, y, z0],
        [x1, y, z1],
        [x0, y, z1],
    ]);
    let uv = side < 0
        ? [[1, 0], [0, 0], [0, 1], [1, 1]]
        : [[0, 0], [1, 0], [1, 1], [0, 1]];
    if (textured) {
        uv = side < 0
            ? [MODEL.coverUv[1], MODEL.coverUv[0], MODEL.coverUv[3], MODEL.coverUv[2]]
            : MODEL.coverUv;
    }
    return quad(points, color, name, textured, uv);
}

function curvedPanel(side, degrees, x0, x1, z0, z1, y, color, name, curl) {
    const mid = (x0 + x1) * 0.5;
    const points = [
        [x0, y, z0],
        [mid, y + curl, z0],
        [x1, y + curl * 0.25, z0],
        [x1, y + curl * 0.25, z1],
        [mid, y + curl, z1],
        [x0, y, z1],
    ];
    const t = points.map((p) => rotateY(p, degrees));
    return [
        quad([t[0], t[1], t[4], t[5]], color, name + ' inner', false),
        quad([t[1], t[2], t[3], t[4]], color, name + ' outer', false),
    ];
}

function edgeBox(side, degrees, x, z0, z1, color, name) {
    const width = 0.010 * side;
    return panel(side, degrees, x - width, x, z0, z1, -MODEL.coverThickness * 0.5, shade(color, 0.58), name, false);
}

function transformQuad(degrees, pts) {
    return pts.map((p) => rotateY(p, degrees));
}

function rotateY(p, degrees) {
    const r = degrees * Math.PI / 180;
    const c = Math.cos(r);
    const s = Math.sin(r);
    return [p[0] * c + p[2] * s, p[1], -p[0] * s + p[2] * c];
}

function quad(points, color, name, textured, uv) {
    return { points, color, name, textured, uv: uv || [[0, 0], [1, 0], [1, 1], [0, 1]] };
}

function shade(color, factor) {
    return color.map((c) => Math.max(0, Math.min(255, Math.round(c * factor))));
}

module.exports = { MODEL, buildBook, shade };
