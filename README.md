# Arsenal Graft

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-5B8731)
![NeoForge 21.1](https://img.shields.io/badge/NeoForge-21.1+-E04E14)
![Java 21](https://img.shields.io/badge/Java-21-007396)
![License MIT](https://img.shields.io/badge/License-MIT-blue)

Arsenal Graft 是一个 Minecraft NeoForge 模组，把机械、生物与奥术改造直接植入玩家身体。核心方向是用身体构筑参加裂隙镇守，再把镇守产物投入下一阶段改造。

版本变更见[更新日志](CHANGELOG.md)；内置组件契约见[组件清单](COMPONENTS.md)；当前版本号以 `gradle.properties` 的 `mod_version` 为准，本页不抄数字。

## 当前方向与完成度

| 内容 | 当前状态 |
| --- | --- |
| 生存流程 | 芯片与早期改造 → 三核心首胜 → 自动扫荡 → 大额制造与下一阶段。 |
| 战斗系统 | 已有可用基础：机械臂、多武器、被动改造、自动招架及法术联动。 |
| 镇守系统 | 血肉、机械、魔法三种真实巨构，六档征服，48×48 至 144×144，占据 9 至 81 个区块。 |
| AxiomCore 联动 | 已移除，不再作为开发方向或改造前置。 |
| 自有维度 | 已封存：现有功能保留，暂不继续开发。 |

独立主动技能系统及 C/X 技能槽已移除。现行主线是“首件改造 → 首场镇守 → 产物回投改造 → 下一对抗目标”。每档赢一次即可持续扫荡；多人分享唯一产能，后期可献祭维度的一部分来强化持久改造实例。通用功能优先组合现有模组，缺口采用轻量整合。

![安装在玩家背部的机械臂](.github/images/mechanical-arms-back.png)

## 核心特性

- 身体改造槽位：头部、躯干、手臂、腿部、足部、背部、内置、通用。
- 组件化改造模板：属性、被动效果、物品栏、异质移植机械臂、法术导管、自动战斗组件可以组合使用，见 [COMPONENTS.md](COMPONENTS.md)。
- 机械臂渲染系统：实体长方体部件、IK 姿态、展开动画、惯性、武器握持、第一/第三人称渲染共用同一套逻辑。
- 多武器战斗：复用原版攻击流程，保留附魔、暴击、击退、冷却、伤害计算和其他模组对原版攻击的兼容。
- 数据包驱动目录：`src/main/resources/data/arsenalgraft/arsenal_modifications/` 与 `arsenal_rules/`。
- 可选联动：Iron's Spells 法术书与 Curios 属性；对应模板使用通用依赖门槛。

## 游戏内效果

机械臂安装在玩家背部，末端会真实持有物品栈。剑、斧、三叉戟、工具和方块都走同一套基于物品形状的握持分析，而不是为每种物品硬编码角度。

![机械臂攻击时的顶视角](.github/images/mechanical-arms-top.png)

第一人称和第三人称使用相同的动画状态，因此调试截图、真实战斗和同步包里的挥击表现会保持一致。

## 离线工具链

仓库内置机械臂离线工具，用于在不反复启动游戏的情况下调整姿态、检查握持、分析运动轨迹和验证 Java/JS 数学镜像。

![离线剑握持预览](.github/images/tool-grip-sword.png)

![离线横斩动作序列](.github/images/offline-swing-sheet.png)

常用命令：

```bash
node tools/verify-kinematics.cjs
node tools/mechanical-arm-visual-check.cjs
node tools/render-arm.cjs mode=hand weapon=sword
node tools/render-arm.cjs mode=sheet style=1
node tools/analyze-arm-motion.cjs
node tools/analyze-arm-palette.cjs build/model-preview/arm-hand-sword.png
node tools/mechanical-arm-auto-tune.cjs iterations=900
```

## 攻击词条与数值体系

- **数据驱动攻击词条（25 件）**：13 件基础词条（百分比伤害、处刑、吸血、破甲、流血、灼烧、连锁电弧、屠坦咒、开膛手、巨人杀手、玻璃大炮、雷霆之心、猎手标记）、9 件触发型词条（静电甲壳反伤、链爆透镜、过充蓄能爆发、复仇缝合线、毒液滴腺、冰霜光晕、死绽孢子、碎甲脉冲、惩戒矩阵）与 3 件 Iron's Spells 联动件，全部由数据包规则驱动。
- **指数数值面**：放大器类目封顶 ×128、事件乘区封顶 ×16384；血量、制造门槛与六档征服均按当前版本数据驱动平衡。
- **战斗压力**：征服战使用固定的六档敌人预算，普通单位按该维度实际生物群系生成表取种类，保留原版 AI；下界与末地分别为主世界难度的 1.5、2 倍。

## 改造目录网页

全部改造的贴图与效果展示页由 `.github/workflows/pages.yml`（`tools/build-mod-catalog.cjs`）监听模板、贴图与语言文件变更自动重建并发布至 GitHub Pages：`https://dkjsiogu.github.io/Arsenal_Graft/`。

## 战斗模拟器

仓库内置战斗数值生态模拟器：加载真实模板、协同与规则，枚举合法构筑并输出健康度指标与对战估算：

```bash
./gradlew runCombatSimulator
./gradlew runCombatSimulator -PsimHeat
./gradlew runCombatSimulator -PsimLeveled
./gradlew runCombatSimulator --args="--evaluate mechanical_arm,combat_intelligence"
./gradlew runCombatSimulator --args="--duel 构筑A ;; 构筑B"
```

## 运行环境与构建

- Minecraft 1.21.1
- NeoForge 21.1.233 或更高版本
- Java 21

```bash
./gradlew build
```

构建产物位于 `build/libs/`。`build` 会同时编译验收源集 `src/validation/` 并执行全量 JUnit 回归测试，普通发行 JAR 不包含验收驱动。目录与征服同步协议随版本递增，联机双方需使用同版模组（协议号真源见 `network/ArsenalNetwork.PROTOCOL_VERSION`）。

无头实机验收入口位于 `tools/run-client-headless.sh`（场景清单以 `build.gradle` 中 `VALIDATION_SCENARIOS` 为准，判定以 `run/validation/<scenario>.json` 的 `status=PASS` 且 `completion=true` 为准）；云端验收可通过 `.github/workflows/hub-headless.yml` 触发。

## 命令与按键

```text
/arsenal grant <player> <template>          管理员按模板安装改造
/arsenal remove <player> <modificationId>  管理员移除指定的已安装改造
/arsenal list                              查看改造模板
/arsenal installed [player]                查看已安装改造及实例 ID
```

默认客户端按键：

| 按键 | 功能 |
| --- | --- |
| `J` | 打开改造终端：概览、工坊、宿主、镇守 |
| `R` / `G` | 虚相法术书施法 |
| `[` / `]` | 切换法术 |
| `B` | 切换战斗／索敌模式 |

## 数据包改造

在 `data/<namespace>/arsenal_modifications/` 下创建 JSON 模板（完整内置组件清单见 [COMPONENTS.md](COMPONENTS.md)）：

```json
{
  "displayName": "强化手臂",
  "slotType": "HAND",
  "components": [
    {
      "type": "attribute",
      "modifiers": {
        "minecraft:attack_damage": {
          "amount": 2.0,
          "operation": "ADDITION"
        }
      }
    }
  ]
}
```

## 自动构建与发布

向 `main` 推送代码、运行资源或工作流改动，会自动运行 `.github/workflows/release.yml`：补丁版本号自动加一、执行 `./gradlew build`、保存 JAR 制品、推送版本标签并发布 GitHub Release。发布说明取自根目录 [CHANGELOG.md](CHANGELOG.md) 的 `## [Unreleased]` 段（由 `tools/release-notes.cjs --check` 校验非空）。

仅涉及 Markdown（`COMPONENTS.md` 除外）、`.github/images/**`、`.gitignore` 或许可证的改动不会触发发布；提交信息包含 `[skip release]` 或 `[skip ci]` 也会跳过。

## 许可证

Arsenal Graft 使用 [MIT License](LICENSE) 开源。
