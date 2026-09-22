#!/usr/bin/env node
// 改造图标生成器:生成首批 26 个 16x16 RGBA 改造图标(后续新增模板的图标由 py 版补齐)。
/*
 * 改造图标生成器:首批 26 个 16x16 RGBA 图标 → assets/arsenalgraft/textures/gui/modification/
 * 后续新增模板的图标由 tools/generate-modification-icons.py 补齐(只补缺失,不覆盖本批)。
 * 混搭(hybrid)4 件已整体迁往 py 版重绘,见那边的「混搭侧三相融合」四条规则,本文件不再产出它们。
 * 视觉规范:docs/rift-ritual-visual-spec.md §2 四侧色板 + 1px 近黑描边 + 透明背景。
 * 底座(makeImage/fillRect/fillDiamond/encodePng)复用 tools/generate-rift-rune-textures.cjs。
 *
 * 底框系统(按角色定家族剪影):
 *   sensor    → 圆环/眼形    actuator → 斜置肢体块链    reservoir → 罐/腔体+液位
 *   governor  → 盾形/稳定环  converter → 漏斗/汇聚箭头   support   → 支架/格栅
 */
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const OUT_DIR = 'src/main/resources/assets/arsenalgraft/textures/gui/modification';
const SIZE = 16;

// ---------- 色板(§2) ----------
const OUTLINE = 0xff101314;
const T = 0x00000000; // 透明
const MECH = { body: 0xff5f6362, energy: 0xffd36b2f, accent: 0xffd8b45a, deep: 0xff2a2d2e };
const MAGIC = { body: 0xff8f6ee8, energy: 0xffd8dcff, accent: 0xff5d7dff, deep: 0xff241c3a };
const BIO = { body: 0xff7b2633, energy: 0xffb86a70, accent: 0xff76b06a, deep: 0xff2b1218 };
// 材质亮面只覆盖受光边缘，保留路线主色与深色腔体。
const MECH_LIT = 0xff868b89;
const STEEL = 0xffa9b5b0;
const MAGIC_LIT = 0xffbba0f2;
const BIO_LIT = 0xffd99a9a;
const BONE = 0xffddd0b5;
const GHOST_PINK = 0x96b86a70; // 幻握:低 α 肉粉
const GHOST_DEEP = 0x962b1218;

// ---------- 图标清单 ----------
const ICONS = [
  // mechanical
  ['reinforced_arm', drawReinforcedArm],
  ['mechanical_arm', drawMechanicalArm],
  ['shield_arm', drawShieldArm],
  ['hydraulic_pulverizer', drawHydraulicPulverizer],
  ['combat_intelligence', drawCombatIntelligence],
  ['cooling_module', drawCoolingModule],
  ['kinetic_reservoir', drawKineticReservoir],
  ['inertial_flywheel_spine', drawInertialFlywheelSpine],
  // magic
  ['hex_core_prismatic_eye', drawPrismaticEye],
  ['hex_core_echo_chamber', drawEchoChamber],
  ['hex_core_custom', drawHexCoreCustom],
  ['arcane_stabilizer', drawArcaneStabilizer],
  ['arcane_targeting_circuit', drawArcaneTargeting],
  ['arcane_extractor', drawArcaneExtractor],
  ['hex_core_neural_link', drawNeuralLink],
  ['void_aspect', drawVoidAspect],
  // survival
  ['speed_boost', drawSpeedBoost],
  ['regeneration_module', drawRegenerationModule],
  ['extra_storage', drawExtraStorage],
  ['bone_stethoscope_array', drawBoneStethoscope],
  ['copper_lamp_memory_lung', drawCopperLampLung],
  ['rejection_suppressor', drawRejectionSuppressor],
  // flesh
  ['devouring_gullet', drawDevouringGullet],
  // heterograft
  ['heterograft_combat', drawHeterograftCombat],
  ['heterograft_phantom_grip', drawPhantomGrip],
  ['heterograft_six_arms', drawSixArms],
];

function main() {
  for (const [name, draw] of ICONS) {
    const image = makeImage(SIZE, SIZE, T);
    draw(image);
    outlineIcon(image);
    writeImage(path.join(OUT_DIR, `${name}.png`), image);
  }
  console.log(`[modIcons] done: ${ICONS.length} icons`);
}

/* ================= mechanical(锻铁灰/热橙红/淡金) ================= */

// 强化手臂:单条 L 形拳臂,肩甲在左上,拳头在右下(actuator 斜肢)
function drawReinforcedArm(g) {
  fillRect(g, 2, 2, 5, 4, MECH.body);
  fillRect(g, 2, 2, 5, 1, MECH_LIT);
  fillRect(g, 2, 3, 1, 2, STEEL);
  fillRect(g, 3, 5, 4, 1, MECH.deep);
  px(g, 5, 3, MECH.accent);
  fillRect(g, 4, 6, 3, 3, MECH.body);
  fillRect(g, 4, 6, 1, 2, MECH_LIT);
  fillRect(g, 6, 7, 3, 3, MECH.deep);
  px(g, 6, 7, MECH.accent);
  px(g, 7, 8, MECH.energy);
  fillRect(g, 8, 8, 3, 3, MECH.body);
  fillRect(g, 8, 8, 3, 1, MECH_LIT);
  fillRect(g, 9, 10, 5, 4, MECH.body);
  fillRect(g, 10, 9, 4, 1, MECH_LIT);
  fillRect(g, 9, 10, 1, 2, STEEL);
  fillRect(g, 13, 10, 1, 4, MECH.deep);
  fillRect(g, 10, 13, 3, 1, MECH.deep);
  px(g, 11, 10, MECH.deep);
  px(g, 12, 10, MECH_LIT);
  fillRect(g, 10, 12, 2, 1, MECH.deep);
}

// 战斗臂:两道平行斜臂(双持),各带钩爪(actuator)
function drawMechanicalArm(g) {
  // 两条独立的关节链保留间隙；亮面沿左上缘连续，爪尖保持张开。
  for (const [sx, sy] of [[6, 1], [1, 4]]) {
    for (let i = 0; i < 4; i++) {
      const x = sx + i * 2, y = sy + i * 2;
      fillRect(g, x, y, 2, 2, MECH.body);
      px(g, x, y, MECH_LIT);
      px(g, x + 1, y + 1, MECH.deep);
    }
    px(g, sx, sy, STEEL);
    px(g, sx + 2, sy + 2, MECH.accent);
    px(g, sx + 5, sy + 5, MECH.energy);
    fillRect(g, sx + 7, sy + 8, 2, 1, MECH_LIT);
    px(g, sx + 8, sy + 9, MECH.body);
    px(g, sx + 6, sy + 9, MECH_LIT);
    px(g, sx + 7, sy + 7, MECH.body);
  }
}

// 盾牌握持臂:右上斜臂 + 左下小盾(actuator)
function drawShieldArm(g) {
  fillRect(g, 11, 1, 3, 3, MECH.body);
  fillRect(g, 11, 1, 3, 1, MECH_LIT);
  px(g, 12, 2, MECH.accent);
  fillRect(g, 9, 3, 3, 3, MECH.deep);
  px(g, 10, 3, STEEL);
  fillRect(g, 8, 5, 3, 3, MECH.body);
  fillRect(g, 8, 5, 2, 1, MECH_LIT);
  fillRect(g, 3, 6, 8, 6, MECH.body);
  fillRect(g, 4, 12, 6, 1, MECH.body);
  fillRect(g, 5, 13, 4, 1, MECH.deep);
  fillRect(g, 6, 14, 2, 1, MECH.deep);
  fillRect(g, 3, 6, 8, 1, MECH.accent);
  fillRect(g, 3, 7, 1, 4, MECH_LIT);
  fillRect(g, 4, 7, 2, 4, MECH_LIT);
  fillRect(g, 6, 7, 1, 6, STEEL);
  fillRect(g, 7, 7, 1, 6, MECH.body);
  fillRect(g, 10, 7, 1, 5, MECH.deep);
  px(g, 4, 7, STEEL);
  px(g, 9, 7, MECH.deep);
  fillRect(g, 6, 9, 2, 2, MECH.deep);
  px(g, 6, 9, MECH.accent);
  px(g, 7, 10, MECH.energy);
}

// 液压粉碎肢:宽锤头 + 收窄液压杆(converter 漏斗) + 地裂
function drawHydraulicPulverizer(g) {
  fillRect(g, 3, 2, 10, 5, MECH.deep);
  fillRect(g, 3, 2, 10, 3, MECH.body);
  fillRect(g, 3, 2, 9, 1, MECH_LIT);
  fillRect(g, 3, 3, 1, 2, STEEL);
  fillRect(g, 12, 3, 1, 3, MECH.deep);
  fillRect(g, 4, 5, 8, 1, MECH_LIT);
  px(g, 5, 3, MECH.accent);
  px(g, 10, 3, MECH.accent);
  fillRect(g, 6, 7, 4, 2, MECH.body);
  fillRect(g, 6, 7, 4, 1, MECH.energy);
  fillRect(g, 7, 9, 2, 3, MECH.body);
  fillRect(g, 7, 9, 1, 3, STEEL);
  fillRect(g, 4, 13, 8, 1, MECH.deep);
  fillRect(g, 6, 13, 3, 1, MECH.body);
  px(g, 3, 11, MECH_LIT);
  px(g, 5, 12, MECH.body);
  px(g, 11, 11, MECH.accent);
  px(g, 12, 13, MECH.body);
}

// 战斗直觉:方芯片 + 金色准星刻线 + 橙色核心
function drawCombatIntelligence(g) {
  fillRect(g, 4, 4, 8, 8, MECH.body);
  fillRect(g, 4, 4, 7, 1, MECH_LIT);
  fillRect(g, 4, 5, 1, 6, MECH_LIT);
  fillRect(g, 11, 5, 1, 7, MECH.deep);
  fillRect(g, 5, 11, 6, 1, MECH.deep);
  fillRect(g, 6, 6, 4, 4, MECH.deep);
  fillRect(g, 7, 7, 2, 2, MECH.energy);
  px(g, 7, 7, MECH.accent);
  px(g, 5, 5, STEEL);
  px(g, 10, 10, MECH_LIT);
  for (const y of [6, 9]) {
    px(g, 3, y, MECH_LIT);
    px(g, 12, y, MECH.body);
  }
  fillRect(g, 7, 2, 2, 1, MECH.accent);
  fillRect(g, 7, 13, 2, 1, MECH.accent);
  fillRect(g, 2, 7, 1, 2, MECH.accent);
  fillRect(g, 13, 7, 1, 2, MECH.accent);
}

// 脊背散热鳍:竖排高低鳍片 + 稳定基座(governor)
function drawCoolingModule(g) {
  for (const [x, top] of [[3, 5], [6, 2], [9, 3], [12, 6]]) {
    fillRect(g, x, top, 2, 11 - top, MECH.body);
    fillRect(g, x, top, 1, 10 - top, MECH_LIT);
    px(g, x, top, STEEL);
    px(g, x + 1, 10, MECH.energy);
  }
  fillRect(g, 2, 11, 12, 1, MECH.accent);
  fillRect(g, 2, 12, 12, 2, MECH.body);
  fillRect(g, 2, 12, 1, 2, MECH_LIT);
  fillRect(g, 3, 13, 11, 1, MECH.deep);
  for (const x of [4, 7, 10]) px(g, x, 12, MECH.deep);
}

// 动能蓄压器:罐体+液位(金)+上升箭头(橙)(reservoir)
function drawKineticReservoir(g) {
  fillRect(g, 7, 1, 2, 1, MECH.accent);
  fillRect(g, 5, 2, 6, 1, MECH_LIT);
  fillRect(g, 4, 3, 8, 10, MECH.body);
  fillRect(g, 4, 3, 1, 9, MECH_LIT);
  fillRect(g, 11, 3, 1, 10, MECH.deep);
  fillRect(g, 4, 4, 8, 1, MECH.accent);
  px(g, 4, 4, STEEL);
  fillRect(g, 6, 5, 4, 7, MECH.deep);
  fillRect(g, 6, 10, 4, 2, MECH.energy);
  fillRect(g, 6, 10, 4, 1, MECH.accent);
  fillRect(g, 7, 7, 2, 2, MECH.energy);
  fillRect(g, 6, 7, 4, 1, MECH.energy);
  fillRect(g, 7, 6, 2, 1, MECH.accent);
  fillRect(g, 12, 6, 2, 3, MECH.body);
  px(g, 12, 6, STEEL);
  px(g, 12, 7, MECH.accent);
  fillRect(g, 4, 13, 2, 1, MECH.deep);
  fillRect(g, 10, 13, 2, 1, MECH.deep);
}

// 惯性飞轮脊:纵向脊柱 + 大飞轮盘(reservoir 腔体变体)
function drawInertialFlywheelSpine(g) {
  fillRect(g, 7, 1, 2, 14, MECH.body);
  for (const y of [1, 3, 12, 14]) px(g, 7, y, MECH_LIT);
  fillCircle(g, 8, 8, 4, MECH.body);
  fillCircle(g, 8, 8, 3, MECH.deep);
  for (const [x, y] of [[4, 6], [4, 7], [5, 5], [6, 4], [7, 4], [8, 4]]) px(g, x, y, MECH_LIT);
  px(g, 5, 5, STEEL);
  drawLine(g, 8, 5, 8, 11, MECH_LIT);
  drawLine(g, 5, 8, 11, 8, MECH.body);
  fillRect(g, 7, 7, 3, 3, MECH.body);
  px(g, 7, 7, MECH.accent);
  px(g, 8, 8, MECH.energy);
  px(g, 9, 9, MECH.deep);
  px(g, 11, 5, MECH.energy);
  px(g, 12, 3, MECH.accent);
}

/* ================= magic(紫晶/冷白/蓝紫) ================= */

// 灵视棱镜:菱形环眼 + 菱形瞳(sensor)
function drawPrismaticEye(g) {
  fillDiamond(g, 8, 8, 6, MAGIC.body);
  fillDiamond(g, 8, 8, 4, MAGIC.deep);
  drawLine(g, 8, 2, 2, 8, MAGIC_LIT);
  drawLine(g, 8, 2, 14, 8, MAGIC.accent);
  drawLine(g, 8, 14, 14, 8, MAGIC.deep);
  fillDiamond(g, 8, 8, 2, MAGIC.accent);
  drawLine(g, 8, 6, 6, 8, MAGIC_LIT);
  px(g, 8, 7, MAGIC.energy);
  px(g, 8, 8, MAGIC.energy);
  px(g, 9, 9, MAGIC.body);
  px(g, 7, 3, MAGIC.energy);
}

// 回响腔:烧瓶腔体 + 同心声环(reservoir)
function drawEchoChamber(g) {
  fillRect(g, 6, 2, 4, 2, MAGIC.body);
  fillRect(g, 6, 2, 4, 1, MAGIC_LIT);
  fillRect(g, 4, 4, 8, 8, MAGIC.body);
  fillRect(g, 5, 12, 6, 1, MAGIC.deep);
  px(g, 4, 4, T);
  px(g, 11, 4, T);
  fillRect(g, 4, 5, 1, 6, MAGIC_LIT);
  fillRect(g, 11, 5, 1, 7, MAGIC.deep);
  fillRect(g, 5, 6, 6, 5, MAGIC.deep);
  px(g, 5, 4, MAGIC.energy);
  px(g, 6, 5, MAGIC_LIT);
  px(g, 6, 8, MAGIC.energy);
  fillRect(g, 8, 7, 1, 3, MAGIC_LIT);
  px(g, 7, 6, MAGIC_LIT);
  px(g, 7, 10, MAGIC.body);
  fillRect(g, 10, 6, 1, 5, MAGIC.accent);
  px(g, 9, 5, MAGIC.accent);
  px(g, 9, 11, MAGIC.accent);
}

// 奥术导管·改:漏斗形导管 + 符文点(converter)
function drawHexCoreCustom(g) {
  fillRect(g, 4, 2, 8, 2, MAGIC.body);       // 宽口
  fillRect(g, 4, 2, 8, 1, MAGIC.accent);     // 口沿
  fillRect(g, 5, 4, 6, 2, MAGIC.body);       // 收窄
  fillRect(g, 6, 6, 4, 3, MAGIC.body);
  fillRect(g, 7, 4, 2, 5, MAGIC.deep);       // 内导流槽
  fillRect(g, 7, 9, 2, 4, MAGIC.body);       // 细管
  px(g, 7, 5, MAGIC.energy);                 // 符文点 x3
  px(g, 8, 7, MAGIC.energy);
  px(g, 8, 10, MAGIC.energy);
  fillRect(g, 7, 13, 2, 1, MAGIC.accent);    // 出口滴珠
}

// 奥术稳相器:陀螺环 + 水平相带 + 核心(governor)
function drawArcaneStabilizer(g) {
  ringCircle(g, 8, 8, 6, MAGIC.body);        // 外环
  fillRect(g, 3, 8, 10, 1, MAGIC.accent);    // 水平相带
  fillDiamond(g, 8, 8, 2, MAGIC.deep);       // 核腔
  px(g, 8, 8, MAGIC.energy);                 // 冷白核
  px(g, 8, 2, MAGIC.accent);                 // 上下枢轴
  px(g, 8, 14, MAGIC.accent);
}

// 灵视秘瞳:圆瞳 + 四角锁定框(sensor)
function drawArcaneTargeting(g) {
  fillRect(g, 1, 1, 4, 1, MAGIC.accent); fillRect(g, 1, 1, 1, 4, MAGIC.accent);     // 四角框
  fillRect(g, 11, 1, 4, 1, MAGIC.accent); fillRect(g, 14, 1, 1, 4, MAGIC.accent);
  fillRect(g, 1, 14, 4, 1, MAGIC.accent); fillRect(g, 1, 11, 1, 4, MAGIC.accent);
  fillRect(g, 11, 14, 4, 1, MAGIC.accent); fillRect(g, 14, 11, 1, 4, MAGIC.accent);
  fillCircle(g, 8, 8, 3, MAGIC.body);        // 瞳
  fillCircle(g, 8, 8, 1, MAGIC.accent);      // 虹膜
  px(g, 8, 8, MAGIC.energy);                 // 瞳心
  px(g, 7, 7, MAGIC.energy);                 // 高光
}

// 奥术摄取环:大吸取环 + 双叠上升箭头 + 矿粒(converter)
function drawArcaneExtractor(g) {
  fillCircle(g, 8, 5, 4, MAGIC.body);        // 环体(加大)
  fillCircle(g, 8, 5, 2, T);                 // 环孔(透明)
  px(g, 8, 1, MAGIC.accent);                 // 环顶宝石
  px(g, 8, 8, MAGIC.energy);                 // 内缘吸光
  chevronUp(g, 8, 10, 2, MAGIC.accent);      // 双叠人字箭头,向上汇入环
  chevronUp(g, 8, 13, 1, MAGIC.accent);
  px(g, 4, 12, MAGIC.energy);                // 矿粒(被吸起)
  px(g, 12, 12, MAGIC.energy);
}

// 神经链路:三叉神经线汇入节点(converter 多入一出)
function drawNeuralLink(g) {
  fillRect(g, 2, 1, 2, 2, MAGIC.body);       // 三个端子
  fillRect(g, 7, 1, 2, 2, MAGIC.body);
  fillRect(g, 12, 1, 2, 2, MAGIC.body);
  drawLine(g, 3, 3, 7, 8, MAGIC.body);       // 三叉线
  drawLine(g, 8, 3, 8, 8, MAGIC.body);
  drawLine(g, 12, 3, 9, 8, MAGIC.body);
  px(g, 5, 5, MAGIC.accent);                 // 突触点
  px(g, 11, 4, MAGIC.accent);
  fillDiamond(g, 8, 10, 2, MAGIC.body);      // 汇聚节点
  px(g, 8, 10, MAGIC.energy);                // 节点冷白核
  px(g, 8, 13, MAGIC.body);                  // 单一出线
}

// 虚相:悬浮摊开魔典(俯视双页)+ 下垂魔线(actuator)
function drawVoidAspect(g) {
  // 外侧书页上翘、下沿折向书脊，三根魔线从封皮下方垂落。
  fillRect(g, 2, 3, 5, 6, MAGIC.body);
  fillRect(g, 9, 3, 5, 6, MAGIC.body);
  fillRect(g, 3, 2, 3, 1, MAGIC_LIT);
  fillRect(g, 10, 2, 3, 1, MAGIC.body);
  fillRect(g, 3, 3, 3, 4, MAGIC.energy);
  fillRect(g, 6, 4, 1, 4, MAGIC_LIT);
  fillRect(g, 10, 3, 3, 4, MAGIC_LIT);
  fillRect(g, 9, 4, 1, 4, MAGIC.body);
  fillRect(g, 10, 3, 3, 1, MAGIC.energy);
  fillRect(g, 3, 7, 3, 1, MAGIC_LIT);
  fillRect(g, 10, 7, 3, 1, MAGIC.body);
  fillRect(g, 4, 9, 3, 1, MAGIC.accent);
  fillRect(g, 9, 9, 3, 1, MAGIC.deep);
  fillRect(g, 6, 10, 4, 1, MAGIC.body);
  fillRect(g, 7, 4, 2, 6, MAGIC.deep);
  px(g, 7, 9, MAGIC_LIT);
  fillRect(g, 3, 5, 2, 1, MAGIC.accent);
  px(g, 4, 6, MAGIC.body);
  fillRect(g, 10, 5, 2, 1, MAGIC.deep);
  px(g, 11, 6, MAGIC.accent);
  px(g, 1, 1, MAGIC_LIT);
  px(g, 14, 2, MAGIC.energy);
  fillRect(g, 4, 10, 1, 2, MAGIC.accent);
  px(g, 3, 12, MAGIC_LIT);
  px(g, 3, 13, MAGIC.energy);
  fillRect(g, 8, 11, 1, 3, MAGIC.body);
  px(g, 8, 14, MAGIC.energy);
  fillRect(g, 11, 10, 1, 2, MAGIC.accent);
  px(g, 12, 12, MAGIC.energy);
}

/* ================= survival / flesh / heterograft(暗红/肉粉/冷绿) ================= */

// 疾速:奔跑腿 + 速度线(actuator)
function drawSpeedBoost(g) {
  fillRect(g, 8, 2, 4, 3, BIO.body);         // 髋
  fillRect(g, 9, 3, 2, 1, BIO.energy);       // 肌肉高光
  fillRect(g, 7, 5, 3, 2, BIO.body);         // 大腿
  fillRect(g, 6, 7, 3, 2, BIO.body);         // 膝
  fillRect(g, 7, 9, 2, 2, BIO.body);         // 小腿
  fillRect(g, 8, 11, 2, 1, BIO.body);
  fillRect(g, 9, 12, 5, 2, BIO.body);        // 前伸脚(带脚尖)
  fillRect(g, 1, 4, 3, 1, BIO.accent);       // 速度线(冷绿)
  fillRect(g, 2, 7, 3, 1, BIO.accent);
  fillRect(g, 1, 10, 3, 1, BIO.accent);
}

// 再生模块:像素心形 + 冷绿再生十字(governor)
function drawRegenerationModule(g) {
  fillRect(g, 4, 3, 3, 1, BIO.body);
  fillRect(g, 9, 3, 3, 1, BIO.body);
  fillRect(g, 3, 4, 10, 4, BIO.body);
  px(g, 7, 4, BIO.deep);
  px(g, 8, 4, BIO.deep);
  fillRect(g, 4, 8, 8, 2, BIO.body);
  fillRect(g, 5, 10, 6, 1, BIO.body);
  fillRect(g, 6, 11, 4, 1, BIO.deep);
  fillRect(g, 7, 12, 2, 1, BIO.deep);
  fillRect(g, 4, 4, 2, 1, BIO_LIT);
  fillRect(g, 3, 5, 1, 2, BIO.energy);
  fillRect(g, 4, 5, 2, 3, BIO.energy);
  px(g, 5, 8, BIO.energy);
  px(g, 12, 7, BIO.deep);
  fillRect(g, 10, 8, 2, 1, BIO.deep);
  fillRect(g, 10, 4, 2, 6, BIO.accent);
  fillRect(g, 8, 6, 6, 2, BIO.accent);
  px(g, 10, 5, BONE);
}

// 内置空间:体腔格栅 2x2(support)
function drawExtraStorage(g) {
  fillRect(g, 6, 2, 4, 1, BIO.body);
  fillRect(g, 2, 3, 12, 10, BIO.body);
  for (const [x, y] of [[2, 3], [13, 3], [2, 12], [13, 12]]) px(g, x, y, T);
  fillRect(g, 3, 3, 9, 1, BIO.energy);
  fillRect(g, 2, 4, 1, 7, BIO.energy);
  px(g, 3, 3, BIO_LIT);
  fillRect(g, 3, 4, 10, 8, BIO.deep);
  fillRect(g, 7, 4, 2, 8, BIO.body);
  fillRect(g, 7, 4, 1, 8, BIO.energy);
  fillRect(g, 3, 7, 10, 2, BIO.body);
  fillRect(g, 3, 7, 9, 1, BIO.energy);
  fillRect(g, 4, 5, 2, 1, BONE);
  px(g, 5, 6, BIO.energy);
  fillRect(g, 10, 9, 2, 2, BIO.accent);
  px(g, 10, 9, BONE);
  fillRect(g, 4, 12, 8, 1, BIO.deep);
}

// 震骨听诊阵:侧颅 + 声波弧(sensor)
function drawBoneStethoscope(g) {
  fillCircle(g, 6, 6, 4, BIO.body);
  fillRect(g, 8, 8, 3, 2, BIO.body);
  fillRect(g, 3, 10, 5, 3, BIO.body);
  fillRect(g, 4, 3, 4, 1, BONE);
  fillRect(g, 3, 4, 3, 2, BIO_LIT);
  fillRect(g, 2, 5, 2, 3, BIO.energy);
  px(g, 3, 4, BONE);
  fillRect(g, 7, 5, 2, 2, BIO.deep);
  px(g, 9, 8, BIO_LIT);
  px(g, 10, 9, BIO.deep);
  fillRect(g, 4, 12, 3, 1, BIO.deep);
  for (const x of [5, 7, 9]) px(g, x, 10, BONE);
  px(g, 4, 8, BIO.deep);
  px(g, 3, 7, BIO.accent);
  px(g, 12, 4, BIO.accent);
  fillRect(g, 13, 5, 1, 3, BIO.accent);
  px(g, 12, 8, BIO.accent);
}

// 铜灯记忆肺:双肺叶 + 中央铜灯(reservoir)
function drawCopperLampLung(g) {
  fillRect(g, 7, 1, 2, 3, BIO.energy);
  px(g, 7, 1, BONE);
  for (const x of [2, 9]) {
    fillRect(g, x, 5, 5, 6, BIO.body);
    fillRect(g, x + 1, 4, 4, 1, BIO.body);
    fillRect(g, x + 1, 11, 3, 1, BIO.deep);
  }
  fillRect(g, 3, 5, 1, 5, BIO.energy);
  fillRect(g, 4, 4, 2, 1, BIO_LIT);
  fillRect(g, 10, 5, 1, 4, BIO.energy);
  px(g, 11, 4, BIO.energy);
  drawLine(g, 6, 4, 5, 8, BIO.deep);
  drawLine(g, 9, 4, 11, 8, BIO.deep);
  px(g, 4, 8, BIO.deep);
  px(g, 12, 8, BIO.deep);
  fillRect(g, 3, 10, 3, 1, BIO.energy);
  fillRect(g, 10, 10, 3, 1, BIO.energy);
  fillRect(g, 7, 5, 2, 1, MECH.deep);
  fillRect(g, 7, 6, 2, 4, MECH.energy);
  fillRect(g, 7, 7, 1, 2, MECH.accent);
  px(g, 8, 7, BONE);
  fillRect(g, 7, 10, 2, 1, MECH.deep);
}

// 排异抑制腺:盾形 + 腺体滴 + 冷绿点(governor)
function drawRejectionSuppressor(g) {
  fillRect(g, 3, 3, 10, 7, BIO.body);        // 盾身
  fillRect(g, 4, 10, 8, 1, BIO.body);        // 收窄
  fillRect(g, 5, 11, 6, 1, BIO.body);
  fillRect(g, 6, 12, 4, 1, BIO.body);
  fillRect(g, 7, 13, 2, 1, BIO.body);        // 盾尖
  fillRect(g, 4, 4, 8, 6, BIO.deep);         // 盾内
  fillRect(g, 5, 10, 6, 1, BIO.deep);
  fillRect(g, 6, 11, 4, 1, BIO.deep);
  px(g, 8, 5, BIO.energy);                   // 腺体滴
  fillRect(g, 7, 6, 3, 2, BIO.energy);
  px(g, 8, 8, BIO.energy);
  px(g, 5, 6, BIO.accent);                   // 抑制剂冷绿点
  px(g, 11, 7, BIO.accent);
  px(g, 8, 11, BIO.accent);
}

// 吞噬肠腔:肉粉唇环、四根长齿与深色喉腔(converter 漏斗口)
function drawDevouringGullet(g) {
  fillCircle(g, 8, 8, 6, BIO.body);
  fillRect(g, 5, 4, 6, 1, BIO.energy);
  fillRect(g, 3, 6, 2, 4, BIO.energy);
  fillRect(g, 5, 11, 6, 1, BIO.energy);
  fillRect(g, 11, 6, 2, 5, BIO.deep);
  fillRect(g, 5, 5, 6, 6, BIO.deep);
  px(g, 4, 5, BIO_LIT);
  px(g, 3, 7, BIO_LIT);
  // 四根长齿围住暗腔，避免均匀八齿把肉嘴读成齿轮。
  fillRect(g, 5, 5, 1, 3, BONE);
  fillRect(g, 10, 5, 1, 2, BONE);
  fillRect(g, 5, 9, 1, 2, BIO_LIT);
  fillRect(g, 10, 8, 1, 3, BONE);
  px(g, 7, 5, BIO.energy);
  px(g, 8, 10, BIO.energy);
  px(g, 8, 8, BIO.accent);
  px(g, 5, 12, BIO.deep);
  px(g, 11, 12, BIO.deep);
}

// 战斗机甲臂(异质):三指爪(actuator)
function drawHeterograftCombat(g) {
  fillRect(g, 6, 9, 5, 4, BIO.body);         // 掌
  fillRect(g, 7, 13, 3, 1, BIO.body);        // 腕
  fillRect(g, 6, 12, 5, 1, BIO.deep);        // 掌底阴影
  fillRect(g, 5, 7, 2, 2, BIO.body);         // 左爪
  fillRect(g, 4, 5, 2, 2, BIO.body);
  fillRect(g, 3, 4, 1, 2, BIO.body);
  px(g, 3, 3, BIO.energy);                   // 左爪尖(肉粉)
  fillRect(g, 7, 4, 2, 5, BIO.body);         // 中爪
  px(g, 8, 3, BIO.body);
  px(g, 8, 2, BIO.accent);                   // 中爪尖(冷绿毒光)
  fillRect(g, 9, 7, 2, 2, BIO.body);         // 右爪
  fillRect(g, 10, 5, 2, 2, BIO.body);
  fillRect(g, 12, 4, 1, 2, BIO.body);
  px(g, 12, 3, BIO.energy);                  // 右爪尖
  px(g, 7, 9, BIO.energy); px(g, 9, 9, BIO.energy);   // 指节
}

// 幻握之臂:半透明手(低α肉粉)+ 实色指尖(actuator)
function drawPhantomGrip(g) {
  fillRect(g, 5, 8, 6, 4, GHOST_PINK);       // 掌(半透明)
  fillRect(g, 5, 4, 1, 4, GHOST_PINK);       // 三指
  fillRect(g, 7, 3, 1, 5, GHOST_PINK);
  fillRect(g, 9, 4, 1, 4, GHOST_PINK);
  px(g, 4, 8, GHOST_PINK);                   // 拇指
  px(g, 3, 9, GHOST_PINK);
  px(g, 2, 10, GHOST_PINK);
  fillRect(g, 6, 12, 4, 2, GHOST_PINK);      // 腕
  fillRect(g, 6, 10, 4, 1, GHOST_DEEP);      // 掌纹
  px(g, 5, 3, 0xffb86a70);                   // 实色指尖光
  px(g, 7, 2, 0xffb86a70);
  px(g, 9, 3, 0xffb86a70);
}

// 六臂阿修罗:头 + 躯干核 + 六臂放射(actuator)
function drawSixArms(g) {
  fillRect(g, 7, 3, 2, 2, BIO.body);         // 头
  px(g, 8, 4, BIO.accent);                   // 眉心冷绿眼
  fillRect(g, 6, 6, 4, 4, BIO.body);         // 躯干核
  fillRect(g, 7, 7, 2, 2, BIO.energy);       // 核心肉粉
  fillRect(g, 4, 4, 2, 2, BIO.body); fillRect(g, 2, 2, 2, 2, BIO.body);   // 左上臂
  fillRect(g, 10, 4, 2, 2, BIO.body); fillRect(g, 12, 2, 2, 2, BIO.body); // 右上臂
  fillRect(g, 2, 7, 4, 2, BIO.body);         // 左平臂
  fillRect(g, 10, 7, 4, 2, BIO.body);        // 右平臂
  fillRect(g, 4, 10, 2, 2, BIO.body); fillRect(g, 2, 12, 2, 2, BIO.body); // 左下臂
  fillRect(g, 10, 10, 2, 2, BIO.body); fillRect(g, 12, 12, 2, 2, BIO.body); // 右下臂
  px(g, 3, 13, BIO.energy);                  // 下拳指节
  px(g, 12, 13, BIO.energy);
}

/* ================= 绘制基元 ================= */

function px(image, x, y, color) { fillRect(image, x, y, 1, 1, color); }

function drawLine(image, x0, y0, x1, y1, color) {
  let dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
  let dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
  let err = dx + dy;
  for (;;) {
    px(image, x0, y0, color);
    if (x0 === x1 && y0 === y1) break;
    const e2 = 2 * err;
    if (e2 >= dy) { err += dy; x0 += sx; }
    if (e2 <= dx) { err += dx; y0 += sy; }
  }
}

function fillCircle(image, cx, cy, r, color) {
  const lim = r * r + Math.max(1, r >> 1);
  for (let dy = -r; dy <= r; dy++) {
    for (let dx = -r; dx <= r; dx++) {
      if (dx * dx + dy * dy <= lim) px(image, cx + dx, cy + dy, color);
    }
  }
}

function ringCircle(image, cx, cy, r, color) {
  const hi = r * r + Math.max(1, r >> 1);
  const ri = r - 1;
  const lo = ri * ri + Math.max(1, ri >> 1);
  for (let dy = -r; dy <= r; dy++) {
    for (let dx = -r; dx <= r; dx++) {
      const d = dx * dx + dy * dy;
      if (d <= hi && d > lo) px(image, cx + dx, cy + dy, color);
    }
  }
}

function chevronUp(image, cx, y, half, color) {
  px(image, cx, y, color);
  for (let i = 1; i <= half; i++) {
    px(image, cx - i, y + i, color);
    px(image, cx + i, y + i, color);
  }
}

// 自动描边:α>0 像素的 4 邻接透明像素 → 近黑描边
function outlineIcon(image) {
  const opaque = new Uint8Array(image.w * image.h);
  for (let i = 0; i < image.w * image.h; i++) opaque[i] = image.data[i * 4 + 3] > 0 ? 1 : 0;
  for (let y = 0; y < image.h; y++) {
    for (let x = 0; x < image.w; x++) {
      if (opaque[y * image.w + x]) continue;
      const near = (x > 0 && opaque[y * image.w + x - 1])
        || (x < image.w - 1 && opaque[y * image.w + x + 1])
        || (y > 0 && opaque[(y - 1) * image.w + x])
        || (y < image.h - 1 && opaque[(y + 1) * image.w + x]);
      if (near) fillRect(image, x, y, 1, 1, OUTLINE);
    }
  }
}

/* ================= PNG 底座(复用 generate-rift-rune-textures.cjs) ================= */

function writeImage(out, image) {
  fs.mkdirSync(path.dirname(out), { recursive: true });
  fs.writeFileSync(out, encodePng(image));
  console.log(`[modIcons] wrote ${out} ${image.w}x${image.h}`);
}

function makeImage(w, h, bg) {
  const data = Buffer.alloc(w * h * 4);
  const image = { w, h, data };
  fillRect(image, 0, 0, w, h, bg);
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
