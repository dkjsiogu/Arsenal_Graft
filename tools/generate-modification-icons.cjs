#!/usr/bin/env node
/*
 * 改造图标生成器:首批 30 个 16x16 RGBA 图标 → assets/arsenalgraft/textures/gui/modification/
 * 后续新增模板的图标由 tools/generate-modification-icons.py 补齐(只补缺失,不覆盖本批)。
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
  // hybrid
  ['neural_interface', drawNeuralInterface],
  ['neural_signal_relay', drawNeuralSignalRelay],
  ['variable_neural_stack', drawVariableNeuralStack],
  ['arcane_warframe', drawArcaneWarframe],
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
  fillRect(g, 2, 2, 5, 4, MECH.body);        // 肩甲
  fillRect(g, 2, 2, 5, 1, MECH.accent);      // 肩甲金边
  px(g, 3, 4, MECH.deep);                    // 铆钉
  fillRect(g, 4, 5, 3, 3, MECH.body);        // 大臂
  fillRect(g, 6, 7, 3, 3, MECH.body);        // 小臂
  px(g, 7, 8, MECH.energy);                  // 肘部能量点
  fillRect(g, 9, 9, 5, 5, MECH.body);        // 拳头
  px(g, 10, 9, MECH.deep);                   // 指缝
  px(g, 12, 9, MECH.deep);
  fillRect(g, 9, 11, 2, 1, MECH.deep);       // 拇指缝
  fillRect(g, 10, 13, 4, 1, MECH.deep);      // 底部阴影
  px(g, 8, 8, MECH.accent);                  // 腕部金环
}

// 战斗臂:两道平行斜臂(双持),各带钩爪(actuator)
function drawMechanicalArm(g) {
  for (let i = 0; i < 4; i++) fillRect(g, 6 + i * 2, 1 + i * 2, 2, 2, MECH.body); // 上臂链
  fillRect(g, 13, 9, 2, 1, MECH.body);       // 上爪
  px(g, 14, 10, MECH.body);
  px(g, 12, 10, MECH.body);                  // 爪齿(张开)
  px(g, 13, 8, MECH.energy);                 // 上臂能量点
  px(g, 6, 1, MECH.accent);                  // 肩关节金点
  for (let i = 0; i < 4; i++) fillRect(g, 1 + i * 2, 4 + i * 2, 2, 2, MECH.body); // 下臂链
  fillRect(g, 8, 12, 2, 1, MECH.body);       // 下爪
  px(g, 9, 13, MECH.body);
  px(g, 7, 13, MECH.body);                   // 爪齿(张开)
  px(g, 8, 11, MECH.energy);                 // 下臂能量点
  px(g, 1, 4, MECH.accent);                  // 肩关节金点
}

// 盾牌握持臂:右上斜臂 + 左下小盾(actuator)
function drawShieldArm(g) {
  fillRect(g, 11, 1, 3, 3, MECH.body);       // 肩
  fillRect(g, 9, 3, 3, 3, MECH.body);        // 臂
  fillRect(g, 8, 5, 3, 3, MECH.body);
  px(g, 12, 2, MECH.accent);                 // 肩金点
  // 盾(前景)
  fillRect(g, 3, 6, 8, 6, MECH.body);        // 盾身
  fillRect(g, 4, 12, 6, 2, MECH.body);       // 收窄
  fillRect(g, 5, 14, 4, 1, MECH.body);       // 盾尖 — y14,描边落在 15
  fillRect(g, 3, 6, 8, 1, MECH.accent);      // 盾沿金边
  fillRect(g, 10, 7, 1, 5, MECH.deep);       // 右缘阴影
  fillRect(g, 6, 9, 2, 1, MECH.energy);      // 盾心能量铆钉
}

// 液压粉碎肢:宽锤头 + 收窄液压杆(converter 漏斗) + 地裂
function drawHydraulicPulverizer(g) {
  fillRect(g, 3, 2, 10, 4, MECH.body);       // 锤头
  fillRect(g, 3, 6, 10, 1, MECH.deep);       // 打击面
  px(g, 4, 3, MECH.accent);                  // 螺栓
  px(g, 11, 3, MECH.accent);
  fillRect(g, 6, 7, 4, 2, MECH.deep);        // 液压环
  fillRect(g, 7, 8, 2, 1, MECH.energy);      // 液压亮橙
  fillRect(g, 7, 9, 2, 3, MECH.body);        // 冲杆(变窄=漏斗)
  fillRect(g, 4, 13, 8, 1, MECH.deep);       // 被砸地面
  px(g, 5, 12, MECH.body);                   // 飞溅碎屑
  px(g, 10, 12, MECH.body);
}

// 战斗直觉:方芯片 + 金色准星刻线 + 橙色核心
function drawCombatIntelligence(g) {
  fillRect(g, 4, 4, 8, 8, MECH.body);        // 芯片
  fillRect(g, 6, 6, 4, 4, MECH.deep);        // 内窗
  fillRect(g, 7, 7, 2, 2, MECH.energy);      // 目标核心(橙)
  px(g, 5, 5, MECH.deep); px(g, 10, 5, MECH.deep); // 角螺丝
  px(g, 5, 10, MECH.deep); px(g, 10, 10, MECH.deep);
  px(g, 3, 6, MECH.body); px(g, 3, 9, MECH.body);  // 侧引脚
  px(g, 12, 6, MECH.body); px(g, 12, 9, MECH.body);
  fillRect(g, 7, 2, 2, 1, MECH.accent);      // 准星刻线(金)
  fillRect(g, 7, 13, 2, 1, MECH.accent);
  fillRect(g, 2, 7, 1, 2, MECH.accent);
  fillRect(g, 13, 7, 1, 2, MECH.accent);
}

// 脊背散热鳍:竖排高低鳍片 + 稳定基座(governor)
function drawCoolingModule(g) {
  fillRect(g, 3, 5, 2, 6, MECH.body);        // 鳍片 x4,高低错落
  fillRect(g, 6, 2, 2, 9, MECH.body);
  fillRect(g, 9, 3, 2, 8, MECH.body);
  fillRect(g, 12, 6, 2, 5, MECH.body);
  fillRect(g, 6, 2, 2, 1, MECH.accent);      // 最高鳍金顶
  px(g, 7, 10, MECH.energy);                 // 根部热点
  px(g, 10, 10, MECH.energy);
  fillRect(g, 2, 11, 12, 1, MECH.accent);    // 基座金沿
  fillRect(g, 2, 12, 12, 2, MECH.body);      // 基座
  px(g, 4, 13, MECH.deep); px(g, 7, 13, MECH.deep); px(g, 10, 13, MECH.deep); // 通风槽
}

// 动能蓄压器:罐体+液位(金)+上升箭头(橙)(reservoir)
function drawKineticReservoir(g) {
  fillRect(g, 5, 2, 6, 1, MECH.body);        // 罐顶
  fillRect(g, 4, 3, 8, 10, MECH.body);       // 罐身
  fillRect(g, 4, 4, 8, 1, MECH.accent);      // 金箍
  fillRect(g, 5, 5, 6, 7, MECH.deep);        // 观察窗
  fillRect(g, 5, 9, 6, 3, MECH.accent);      // 蓄能液位(金)
  px(g, 7, 5, MECH.energy); px(g, 8, 5, MECH.energy); // 箭头尖
  px(g, 6, 6, MECH.energy); px(g, 9, 6, MECH.energy); // 箭头翼
  fillRect(g, 7, 6, 2, 3, MECH.energy);      // 箭杆(升压)
  fillRect(g, 4, 13, 2, 1, MECH.body);       // 罐脚
  fillRect(g, 10, 13, 2, 1, MECH.body);
}

// 惯性飞轮脊:纵向脊柱 + 大飞轮盘(reservoir 腔体变体)
function drawInertialFlywheelSpine(g) {
  fillRect(g, 7, 1, 2, 14, MECH.body);       // 脊柱
  fillRect(g, 7, 2, 2, 1, MECH.deep);        // 椎节缝
  fillRect(g, 7, 13, 2, 1, MECH.deep);
  fillCircle(g, 8, 8, 4, MECH.body);         // 飞轮
  fillCircle(g, 8, 8, 2, MECH.deep);         // 轮腔
  px(g, 8, 8, MECH.accent);                  // 金轮毂
  px(g, 11, 5, MECH.energy);                 // 轮缘火花
  px(g, 12, 3, MECH.energy);                 // 旋转拖尾
}

/* ================= magic(紫晶/冷白/蓝紫) ================= */

// 灵视棱镜:菱形环眼 + 菱形瞳(sensor)
function drawPrismaticEye(g) {
  fillDiamond(g, 8, 8, 6, MAGIC.body);       // 棱镜环
  fillDiamond(g, 8, 8, 4, MAGIC.deep);       // 内腔
  fillDiamond(g, 8, 8, 2, MAGIC.accent);     // 菱瞳(蓝紫)
  px(g, 8, 8, MAGIC.energy);                 // 瞳心冷白
  px(g, 7, 7, MAGIC.energy);                 // 高光
  px(g, 8, 2, MAGIC.accent);                 // 顶棱标记
}

// 回响腔:烧瓶腔体 + 同心声环(reservoir)
function drawEchoChamber(g) {
  fillRect(g, 6, 2, 4, 2, MAGIC.body);       // 瓶颈
  fillRect(g, 6, 2, 4, 1, MAGIC.accent);     // 颈口蓝紫沿
  fillRect(g, 4, 4, 8, 9, MAGIC.body);       // 腔体
  px(g, 4, 4, T); px(g, 11, 4, T);           // 圆角
  px(g, 4, 12, T); px(g, 11, 12, T);
  fillRect(g, 5, 5, 6, 7, MAGIC.deep);       // 腔内
  ringCircle(g, 8, 9, 2, MAGIC.accent);      // 声环
  px(g, 8, 9, MAGIC.energy);                 // 声源冷白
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
  fillRect(g, 2, 3, 12, 6, MAGIC.body);      // 书壳
  fillRect(g, 3, 4, 4, 4, MAGIC.energy);     // 左页(冷白)
  fillRect(g, 9, 4, 4, 4, MAGIC.energy);     // 右页
  px(g, 4, 5, MAGIC.accent);                 // 页面符文
  px(g, 11, 6, MAGIC.accent);
  px(g, 1, 1, MAGIC.energy);                 // 悬浮微光
  px(g, 14, 2, MAGIC.energy);
  // 下垂魔线三缕,末端光珠
  px(g, 4, 9, MAGIC.accent); px(g, 4, 10, MAGIC.accent); px(g, 3, 11, MAGIC.accent);
  px(g, 3, 12, MAGIC.energy);
  fillRect(g, 8, 9, 1, 4, MAGIC.body);
  px(g, 8, 13, MAGIC.energy);
  px(g, 11, 9, MAGIC.accent); px(g, 11, 10, MAGIC.accent); px(g, 12, 11, MAGIC.accent);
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
  fillRect(g, 4, 3, 2, 1, BIO.body); fillRect(g, 10, 3, 2, 1, BIO.body);
  fillRect(g, 3, 4, 4, 1, BIO.body); fillRect(g, 9, 4, 4, 1, BIO.body);
  fillRect(g, 3, 5, 10, 3, BIO.body);
  fillRect(g, 4, 8, 8, 1, BIO.body);
  fillRect(g, 5, 9, 6, 1, BIO.body);
  fillRect(g, 6, 10, 4, 1, BIO.body);
  fillRect(g, 7, 11, 2, 1, BIO.body);
  px(g, 4, 4, BIO.energy); px(g, 3, 5, BIO.energy);        // 心尖高光
  fillRect(g, 9, 6, 3, 1, BIO.accent);       // 再生十字
  fillRect(g, 10, 5, 1, 3, BIO.accent);
}

// 内置空间:体腔格栅 2x2(support)
function drawExtraStorage(g) {
  fillRect(g, 2, 3, 12, 10, BIO.body);       // 腔框
  px(g, 2, 3, T); px(g, 13, 3, T);           // 圆角
  px(g, 2, 12, T); px(g, 13, 12, T);
  fillRect(g, 3, 4, 10, 8, BIO.deep);        // 腔内
  fillRect(g, 7, 4, 2, 8, BIO.body);         // 竖梁
  fillRect(g, 3, 7, 10, 2, BIO.body);        // 横梁
  fillRect(g, 4, 5, 2, 1, BIO.energy);       // 已存物(肉粉)
  fillRect(g, 10, 10, 2, 1, BIO.accent);     // 已存物(冷绿)
}

// 震骨听诊阵:侧颅 + 声波弧(sensor)
function drawBoneStethoscope(g) {
  fillCircle(g, 6, 6, 4, BIO.body);          // 颅顶
  fillRect(g, 8, 8, 3, 2, BIO.body);         // 面部前突
  fillRect(g, 3, 10, 5, 3, BIO.body);        // 颌骨
  fillRect(g, 7, 5, 2, 2, BIO.deep);         // 眼窝
  px(g, 10, 9, BIO.deep);                    // 鼻腔
  px(g, 8, 11, BIO.energy);                  // 牙(肉粉)
  px(g, 6, 11, BIO.energy);
  fillRect(g, 4, 12, 3, 1, BIO.deep);        // 颌底阴影
  px(g, 3, 5, BIO.energy);                   // 颅侧听诊节点
  px(g, 12, 4, BIO.accent);                  // 声波弧 "("
  px(g, 13, 5, BIO.accent);
  px(g, 13, 6, BIO.accent);
  px(g, 13, 7, BIO.accent);
  px(g, 12, 8, BIO.accent);
}

// 铜灯记忆肺:双肺叶 + 中央铜灯(reservoir)
function drawCopperLampLung(g) {
  fillRect(g, 7, 1, 2, 3, BIO.body);         // 气管
  fillRect(g, 2, 4, 5, 8, BIO.body);         // 左肺叶
  px(g, 2, 4, T); px(g, 2, 11, T);           // 圆角
  fillRect(g, 9, 4, 5, 8, BIO.body);         // 右肺叶
  px(g, 13, 4, T); px(g, 13, 11, T);
  drawLine(g, 6, 4, 4, 8, BIO.deep);         // 支气管
  drawLine(g, 9, 4, 11, 8, BIO.deep);
  fillRect(g, 3, 10, 3, 1, BIO.energy);      // 记忆液位(肉粉)
  fillRect(g, 10, 10, 3, 1, BIO.energy);
  px(g, 8, 4, BIO.deep); px(g, 8, 5, BIO.deep); // 灯绳
  fillRect(g, 7, 6, 2, 2, 0xffd36b2f);       // 铜灯壳
  fillRect(g, 7, 8, 2, 1, 0xffd8b45a);       // 灯光(淡金)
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

// 吞噬肠腔:齿轮嘴 — 肉环+肉粉唇环+8 颗向内齿(converter 漏斗口)
function drawDevouringGullet(g) {
  fillCircle(g, 8, 8, 6, BIO.body);          // 肉环
  fillCircle(g, 8, 8, 4, BIO.energy);        // 唇环(肉粉)
  fillCircle(g, 8, 8, 3, BIO.deep);          // 喉腔
  px(g, 8, 5, BIO.energy);                   // 8 颗向内齿尖
  px(g, 8, 11, BIO.energy);
  px(g, 5, 8, BIO.energy);
  px(g, 11, 8, BIO.energy);
  px(g, 6, 6, BIO.energy);
  px(g, 10, 6, BIO.energy);
  px(g, 6, 10, BIO.energy);
  px(g, 10, 10, BIO.energy);
  px(g, 8, 8, BIO.accent);                   // 喉底冷绿微光
  px(g, 4, 4, BIO.deep);                     // 肉环褶皱
  px(g, 12, 11, BIO.deep);
  px(g, 3, 10, BIO.deep);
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

/* ================= hybrid(三相:机械灰/紫晶/暗红 120° 分相) ================= */

// 神经接枝:接口插头 — 上红缆 / 左灰右紫头 / 金引脚(governor)
function drawNeuralInterface(g) {
  fillRect(g, 7, 1, 2, 3, BIO.body);         // 神经缆(红)
  fillRect(g, 4, 4, 4, 7, MECH.body);        // 插头左半(灰)
  fillRect(g, 8, 4, 4, 7, MAGIC.body);       // 插头右半(紫)
  px(g, 5, 5, MECH.deep);                    // 螺点
  px(g, 10, 5, MAGIC.deep);
  fillRect(g, 7, 6, 2, 1, 0xffd8dcff);       // 中缝指示灯(冷白)
  fillRect(g, 4, 10, 8, 1, MECH.deep);       // 底部护套
  fillRect(g, 5, 11, 2, 3, 0xffd8b45a);      // 金引脚
  fillRect(g, 9, 11, 2, 3, 0xffd8b45a);
}

// 神经信号中继器:天线塔 — 紫波纹 / 灰桅杆 / 红基座(support)
function drawNeuralSignalRelay(g) {
  fillDiamond(g, 8, 3, 1, MAGIC.body);       // 天线节点
  px(g, 8, 3, 0xffd8dcff);                   // 节点冷白
  px(g, 4, 2, MAGIC.accent); px(g, 3, 3, MAGIC.accent); px(g, 3, 4, MAGIC.accent); px(g, 4, 5, MAGIC.accent);     // 左波纹 "("
  px(g, 11, 2, MAGIC.accent); px(g, 12, 3, MAGIC.accent); px(g, 12, 4, MAGIC.accent); px(g, 11, 5, MAGIC.accent); // 右波纹 ")"
  fillRect(g, 7, 5, 2, 7, MECH.body);        // 桅杆(灰)
  px(g, 5, 11, MECH.body);                   // 支架撑角
  px(g, 10, 11, MECH.body);
  fillRect(g, 4, 12, 8, 2, BIO.body);        // 基座(红)
  px(g, 6, 13, BIO.deep);                    // 基座格栅
  px(g, 9, 13, BIO.deep);
}

// 变量神经栈:三层寄存槽(灰/紫/红)+ 选择箭头(converter)
function drawVariableNeuralStack(g) {
  fillRect(g, 3, 2, 10, 3, MECH.body);       // 顶槽(灰)
  fillRect(g, 4, 3, 6, 1, MECH.deep);
  px(g, 11, 3, MECH.accent);                 // 金指示
  fillRect(g, 3, 6, 10, 3, MAGIC.body);      // 中槽(紫)
  fillRect(g, 4, 7, 6, 1, MAGIC.deep);
  px(g, 11, 7, MAGIC.energy);                // 冷白指示
  fillRect(g, 3, 10, 10, 3, BIO.body);       // 底槽(红)
  fillRect(g, 4, 11, 6, 1, BIO.deep);
  px(g, 11, 11, BIO.accent);                 // 冷绿指示
  px(g, 1, 6, 0xffd8dcff);                   // 选择箭头 ">"
  px(g, 2, 7, 0xffd8dcff);
  px(g, 1, 8, 0xffd8dcff);
}

// 奥术战甲:宽肩胸甲三相纹 — 左灰 / 右紫 / 下摆红(actuator)
function drawArcaneWarframe(g) {
  fillRect(g, 1, 3, 4, 2, MECH.body);        // 左肩甲(灰,外扩)
  fillRect(g, 11, 3, 4, 2, MAGIC.body);      // 右肩甲(紫,外扩)
  px(g, 2, 5, MECH.body);                    // 臂甲垂饰
  px(g, 13, 5, MAGIC.body);
  fillRect(g, 5, 3, 3, 2, MECH.body);        // 领胸(左灰右紫)
  fillRect(g, 8, 3, 3, 2, MAGIC.body);
  fillRect(g, 4, 5, 4, 4, MECH.body);        // 左胸板
  fillRect(g, 8, 5, 4, 4, MAGIC.body);       // 右胸板
  fillRect(g, 7, 5, 2, 1, MAGIC.deep);       // 导槽上口
  fillRect(g, 7, 6, 2, 2, 0xffd8dcff);       // 冷白核心
  fillRect(g, 7, 8, 2, 1, MAGIC.deep);       // 导槽下口
  fillRect(g, 4, 9, 8, 2, BIO.body);         // 下腹甲(红)
  fillRect(g, 5, 11, 6, 1, BIO.body);        // 束腰渐收
  fillRect(g, 6, 12, 4, 1, BIO.body);
  fillRect(g, 7, 13, 2, 1, BIO.body);
  px(g, 6, 10, BIO.deep); px(g, 9, 10, BIO.deep);      // 腹甲纹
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
