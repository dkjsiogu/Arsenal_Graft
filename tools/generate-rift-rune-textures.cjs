#!/usr/bin/env node
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const RUNE_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/pylon_rune_slot.png';
const GLOWING_RUNE_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/pylon_glowing_rune.png';
const SHOULDER_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/pylon_shoulder_surface.png';
const FACET_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/glowing_facet.png';
const STATE_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/dynamic_state_layer.png';
const RING_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/ring_segment_runes.png';
const FLOATING_PAGE_OUT = 'src/main/resources/assets/arsenalgraft/textures/rift_core/floating_page_runes.png';
const W = 32;
const H = 96;

function main() {
  writeImage(RUNE_OUT, scaleImage(runeSlotImage(), 2));
  writeImage(GLOWING_RUNE_OUT, scaleImage(glowingRuneImage(), 2));
  writeImage(SHOULDER_OUT, scaleImage(shoulderSurfaceImage(), 2));
  writeImage(FACET_OUT, glowingFacetImage());
  writeImage(STATE_OUT, dynamicStateLayerImage());
  writeImage(RING_OUT, ringSegmentRunesImage());
  writeImage(FLOATING_PAGE_OUT, floatingPageRunesImage());
}

function runeSlotImage() {
  const image = makeImage(W, H, 0xff170b30);
  fillRect(image, 2, 0, 2, H, 0xff5d2fd6);
  fillRect(image, W - 4, 0, 2, H, 0xff5d2fd6);
  fillRect(image, 14, 0, 4, H, 0xff120c25);
  fillRect(image, 9, 2, 2, H - 4, 0xff8f55ff);
  fillRect(image, 21, 2, 2, H - 4, 0xff8f55ff);
  const glyphs = [
    [6, 8, 7, 2], [6, 8, 2, 10], [10, 16, 3, 2],
    [19, 10, 7, 2], [24, 10, 2, 10], [19, 18, 4, 2],
    [7, 27, 6, 2], [11, 27, 2, 9], [5, 34, 5, 2],
    [19, 29, 8, 2], [19, 29, 2, 9], [23, 36, 4, 2],
    [6, 47, 8, 2], [6, 47, 2, 10], [10, 55, 4, 2],
    [18, 49, 7, 2], [23, 49, 2, 11], [18, 58, 5, 2],
    [7, 68, 7, 2], [12, 68, 2, 9], [5, 75, 5, 2],
    [19, 70, 7, 2], [19, 70, 2, 10], [23, 78, 4, 2],
    [6, 86, 8, 2], [6, 86, 2, 6],
    [18, 84, 8, 2], [24, 84, 2, 8],
  ];
  for (const [x, y, w, h] of glyphs) {
    fillRect(image, x, y, w, h, 0xffedeaff);
  }
  for (let y = 4; y < H; y += 12) {
    fillRect(image, 4, y, 2, 3, 0xffd8dcff);
    fillRect(image, 14, y + 5, 1, 3, 0xffb986ff);
    fillRect(image, 17, y + 2, 1, 3, 0xffd8dcff);
    fillRect(image, W - 6, y + 6, 2, 3, 0xffb986ff);
  }
  return image;
}

function glowingRuneImage() {
  const image = makeImage(W, H, 0x00120922);
  fillRect(image, 15, 4, 2, H - 8, 0xffe9ecff);
  fillRect(image, 10, 10, 12, 2, 0xffb986ff);
  fillRect(image, 8, 18, 16, 2, 0xffedeaff);
  fillRect(image, 12, 18, 2, 16, 0xffd8dcff);
  fillRect(image, 18, 18, 2, 16, 0xff8b66ff);
  fillRect(image, 7, 40, 18, 2, 0xffedeaff);
  fillRect(image, 7, 40, 2, 14, 0xffb986ff);
  fillRect(image, 23, 40, 2, 14, 0xffb986ff);
  fillRect(image, 10, 54, 12, 2, 0xffedeaff);
  fillRect(image, 15, 62, 2, 22, 0xffe9ecff);
  fillRect(image, 8, 70, 16, 2, 0xff8b66ff);
  fillRect(image, 11, 80, 10, 2, 0xffedeaff);
  for (let y = 8; y < H - 8; y += 9) {
    fillRect(image, 5, y, 2, 2, 0xff7bb8ff);
    fillRect(image, 25, y + 4, 2, 2, 0xffd8dcff);
  }
  for (let y = 13; y < H - 12; y += 18) {
    fillRect(image, 2, y, 4, 1, 0xff5d2fd6);
    fillRect(image, 26, y + 6, 4, 1, 0xff5d2fd6);
  }
  return image;
}

function shoulderSurfaceImage() {
  const image = makeImage(48, 24, 0xff34294f);
  fillRect(image, 0, 0, 48, 2, 0xff171321);
  fillRect(image, 0, 22, 48, 2, 0xff171321);
  fillRect(image, 0, 0, 2, 24, 0xff171321);
  fillRect(image, 46, 0, 2, 24, 0xff171321);
  for (let x = 10; x < 46; x += 12) {
    fillRect(image, x, 3, 2, 18, 0xff1f1830);
  }
  for (let x = 4; x < 44; x += 8) {
    fillRect(image, x, 11, 5, 1, 0xff645187);
  }
  for (let x = 6; x < 44; x += 10) {
    fillRect(image, x, 5, 3, 2, 0xff8b66ff);
    fillRect(image, x + 2, 17, 3, 2, 0xffd8dcff);
  }
  fillRect(image, 5, 5, 4, 3, 0xff51426f);
  fillRect(image, 31, 16, 5, 3, 0xff221a32);
  return image;
}

function glowingFacetImage() {
  const image = makeImage(64, 64, 0xff120922);
  fillDiamond(image, 32, 32, 28, 0xff5b36e8);
  fillDiamond(image, 32, 32, 20, 0xff8b66ff);
  fillDiamond(image, 32, 32, 11, 0xffe8eaff);
  fillRect(image, 31, 5, 2, 54, 0xffd8dcff);
  fillRect(image, 5, 31, 54, 2, 0xffd8dcff);
  fillRect(image, 18, 18, 3, 28, 0xff3f2ea6);
  fillRect(image, 43, 18, 3, 28, 0xff3f2ea6);
  fillRect(image, 18, 18, 28, 3, 0xff7bb8ff);
  fillRect(image, 18, 43, 28, 3, 0xff7bb8ff);
  for (let y = 10; y < 56; y += 11) {
    fillRect(image, 9, y, 4, 2, 0xffedeaff);
    fillRect(image, 51, y + 3, 4, 2, 0xffb986ff);
  }
  return image;
}

function dynamicStateLayerImage() {
  const image = makeImage(128, 96, 0xff0f0920);
  fillRect(image, 58, 6, 12, 84, 0xff1a103a);
  for (let y = 10; y < 86; y += 10) {
    fillRect(image, 61, y, 6, 6, 0xffd8dcff);
    fillRect(image, 54, y + 4, 5, 2, 0xff7bb8ff);
    fillRect(image, 69, y + 6, 5, 2, 0xffb986ff);
  }
  fillRect(image, 14, 18, 38, 4, 0xffd8dcff);
  fillRect(image, 76, 18, 38, 4, 0xffd8dcff);
  fillRect(image, 14, 73, 38, 4, 0xff8b66ff);
  fillRect(image, 76, 73, 38, 4, 0xff8b66ff);
  fillRect(image, 20, 27, 6, 38, 0xff5b36e8);
  fillRect(image, 102, 27, 6, 38, 0xff5b36e8);
  fillRect(image, 34, 36, 12, 3, 0xffedeaff);
  fillRect(image, 82, 55, 12, 3, 0xffedeaff);
  fillDiamond(image, 64, 48, 14, 0xff5d7dff);
  fillDiamond(image, 64, 48, 7, 0xffedeaff);
  fillRect(image, 36, 47, 56, 2, 0xffd8dcff);
  fillRect(image, 63, 22, 2, 52, 0xffd8dcff);
  fillRect(image, 27, 44, 5, 5, 0xffd36b2f);
  fillRect(image, 96, 48, 5, 5, 0xffd36b2f);
  for (let i = 0; i < 6; i++) {
    const y = 18 + i * 12;
    fillRect(image, 42, y, 8, 2, 0xffb986ff);
    fillRect(image, 78, y + 5, 8, 2, 0xff7bb8ff);
  }
  return image;
}

function ringSegmentRunesImage() {
  const image = makeImage(128, 48, 0xff151022);
  fillRect(image, 0, 0, 128, 3, 0xff080611);
  fillRect(image, 0, 45, 128, 3, 0xff080611);
  fillRect(image, 4, 5, 120, 2, 0xff4b33a8);
  fillRect(image, 4, 41, 120, 2, 0xff4b33a8);
  for (let x = 8; x < 124; x += 16) {
    fillRect(image, x, 10, 10, 2, 0xffd8dcff);
    fillRect(image, x + 4, 10, 2, 10, 0xff8b66ff);
    fillRect(image, x + 1, 20, 8, 2, 0xffedeaff);
    fillRect(image, x + 9, 25, 8, 2, 0xffb986ff);
    fillRect(image, x + 9, 25, 2, 10, 0xffd8dcff);
    fillRect(image, x + 3, 35, 8, 2, 0xffedeaff);
    fillRect(image, x + 13, 14, 2, 4, 0xff5d7dff);
    fillRect(image, x - 3, 30, 2, 4, 0xff5d7dff);
  }
  for (let x = 12; x < 124; x += 24) {
    fillDiamond(image, x, 24, 4, 0xff5b36e8);
    fillRect(image, x - 1, 22, 2, 5, 0xffedeaff);
  }
  return image;
}

function floatingPageRunesImage() {
  const image = makeImage(64, 96, 0xffc7a16e);
  fillRect(image, 0, 0, 64, 96, 0xff8e5c39);
  fillRect(image, 4, 3, 56, 90, 0xffd4b97f);
  fillRect(image, 8, 7, 48, 82, 0xffbe8a55);
  fillRect(image, 10, 9, 44, 78, 0xffd8c28d);
  fillRect(image, 13, 13, 38, 70, 0xffead7a2);
  fillRect(image, 6, 6, 4, 84, 0xff5a2a4f);
  fillRect(image, 54, 6, 4, 84, 0xff5a2a4f);
  fillRect(image, 10, 7, 44, 3, 0xff3b1f3c);
  fillRect(image, 10, 86, 44, 3, 0xff3b1f3c);
  fillRect(image, 16, 17, 32, 3, 0xff5d2fd6);
  fillRect(image, 16, 76, 32, 3, 0xff5d2fd6);
  fillRect(image, 20, 23, 24, 2, 0xffedeaff);
  fillRect(image, 20, 70, 24, 2, 0xffedeaff);
  fillRect(image, 30, 24, 3, 46, 0xff6b37d6);
  const glyphs = [
    [18, 30, 9, 2], [18, 30, 2, 10], [24, 38, 8, 2],
    [37, 29, 8, 2], [43, 29, 2, 12], [35, 39, 9, 2],
    [19, 48, 8, 2], [25, 48, 2, 12], [18, 58, 10, 2],
    [37, 50, 9, 2], [37, 50, 2, 11], [41, 60, 8, 2],
  ];
  for (const [x, y, w, h] of glyphs) {
    fillRect(image, x, y, w, h, 0xff2e1a54);
    fillRect(image, x + 1, y, Math.max(1, w - 2), h, 0xff8b66ff);
  }
  for (let y = 18; y < 80; y += 12) {
    fillRect(image, 14, y, 2, 2, 0xffd8dcff);
    fillRect(image, 49, y + 5, 2, 2, 0xffb986ff);
  }
  fillDiamond(image, 32, 47, 7, 0xff5130bd);
  fillDiamond(image, 32, 47, 3, 0xffe9ecff);
  fillRect(image, 2, 14, 4, 12, 0xff6f3e30);
  fillRect(image, 58, 20, 4, 9, 0xff6f3e30);
  fillRect(image, 4, 67, 3, 11, 0xff6f3e30);
  fillRect(image, 57, 72, 4, 10, 0xff6f3e30);
  return image;
}

function writeImage(out, image) {
  fs.mkdirSync(path.dirname(out), { recursive: true });
  fs.writeFileSync(out, encodePng(image));
  console.log(`[riftRuneTexture] wrote ${out} ${image.w}x${image.h}`);
}

function makeImage(w, h, bg) {
  const data = Buffer.alloc(w * h * 4);
  const image = { w, h, data };
  fillRect(image, 0, 0, w, h, bg);
  return image;
}

function scaleImage(source, scale) {
  const image = makeImage(source.w * scale, source.h * scale, 0x00000000);
  for (let y = 0; y < source.h; y++) {
    for (let x = 0; x < source.w; x++) {
      const i = (y * source.w + x) * 4;
      const color = (source.data[i + 3] << 24)
        | (source.data[i] << 16)
        | (source.data[i + 1] << 8)
        | source.data[i + 2];
      fillRect(image, x * scale, y * scale, scale, scale, color >>> 0);
    }
  }
  return image;
}

function fillRect(image, x, y, w, h, color) {
  for (let yy = Math.max(0, y); yy < Math.min(image.h, y + h); yy++) {
    for (let xx = Math.max(0, x); xx < Math.min(image.w, x + w); xx++) {
      const i = (yy * image.w + xx) * 4;
      image.data[i] = (color >>> 16) & 0xff;
      image.data[i + 1] = (color >>> 8) & 0xff;
      image.data[i + 2] = color & 0xff;
      image.data[i + 3] = (color >>> 24) & 0xff;
    }
  }
}

function fillDiamond(image, cx, cy, radius, color) {
  for (let y = cy - radius; y <= cy + radius; y++) {
    for (let x = cx - radius; x <= cx + radius; x++) {
      if (Math.abs(x - cx) + Math.abs(y - cy) <= radius) {
        fillRect(image, x, y, 1, 1, color);
      }
    }
  }
}

function encodePng(image) {
  const raw = Buffer.alloc((image.w * 4 + 1) * image.h);
  for (let y = 0; y < image.h; y++) {
    const rowStart = y * (image.w * 4 + 1);
    raw[rowStart] = 0;
    image.data.copy(raw, rowStart + 1, y * image.w * 4, (y + 1) * image.w * 4);
  }
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr(image.w, image.h)),
    chunk('IDAT', zlib.deflateSync(raw)),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

function ihdr(w, h) {
  const b = Buffer.alloc(13);
  b.writeUInt32BE(w, 0);
  b.writeUInt32BE(h, 4);
  b[8] = 8;
  b[9] = 6;
  return b;
}

function chunk(type, data) {
  const typeBuf = Buffer.from(type);
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc(Buffer.concat([typeBuf, data])) >>> 0, 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function crc(buf) {
  let c = 0xffffffff;
  for (const byte of buf) {
    c ^= byte;
    for (let k = 0; k < 8; k++) {
      c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

main();
