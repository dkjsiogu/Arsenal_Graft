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
| 镇守系统 | 血肉、机械、魔法三种真实巨构，六档征服，S1–2 工地 80×80，S3–4 为 112×112，S5–6 为 144×144，分别占 25、49、81 个区块。 |
| AxiomCore 联动 | 已移除，不再作为开发方向或改造前置。 |
| 自有维度 | 已封存：现有功能保留，暂不继续开发。 |

独立主动技能系统及 C/X 技能槽已移除。现行主线是“首件改造 → 首场镇守 → 产物回投改造 → 下一对抗目标”。首胜后在该维度的有限储量内持续扫荡，多人分享同一份产能。后期可献祭维度的一部分来强化持久改造实例。通用功能优先组合现有模组，缺口采用轻量整合。

![安装在玩家背部的机械臂](.github/images/mechanical-arms-back.png)

## 主世界 S1 试玩

新建普通生存世界，按 **J → S1 · 启程**。开局没有指定职业，三种核心也不限制改造路线。

1. **看配方，选第一件。** 在「行程与配方」查看工作台摆法。基础移植芯片用 2 铜锭、2 煤、1 铁锭。临床手术台的垫料可混用纸、皮革和任意羊毛。手术台要一枚芯片，第一件改造还要另备芯片。在「初次植入」选目标，指向材料看来源，可以追踪取材进度。
2. **带着身体去试。** 在主世界激活任意改造，采矿、潜泳、落地、收获、交锋任选两种。打开「野外试制」，在手术台旁用一枚基础芯片和原配方每种材料各一件，植入一件中期改造。每人一次，可以先看材料再出门。普通工坊照常制造，不消耗这次机会。
3. **留足空间。** 远离家和仓库放置镇守种核，右键选核心，检查当前和最终施工范围，长按确认后撤离。施工会清理范围内的方块和容器。带好食物与护甲，装有武器槽的改造先在工坊配置武器。
4. **保住节点。** 在核心附近开始 S1，跟着 HUD 的方位与距离找前线。封锁时可以直接打晶核，也能带着生效的改造，在能看见晶核的 3.5 格内连续潜行 3 秒拆解。离开或松手要重新计时。临界阶段可以守到 100%，也能击败主宰。失守可以再挑战。
5. **把首胜变成新能力。** 回到临床手术台，打开「首胜回投」。用 16 铁锭、16 铜锭、8 煤任选一件中期改造，或把一件支持升级的已装一级改造升到二级。优先扣仓库，余额不足可用背包补。个人回投和维度首批产量分开计算，重放不能重复领取。

想试飞，可以先试制惯性控制，再用首胜回投升到二级，吃饱后双击跳跃。也可以带着法衣去找晶洞，或给战斗臂逐个装上自己打造的武器。完成回投即为本轮 S1 的试玩终点。

## 主世界 S2 突破

S1 首胜后继续用旧核心挑战 S2。第二阶段不要求指定路线，但需要身体先具备一条动力回路、一条感知通道，并在资源仓库定标两种浅层晶脉。主世界 S2 会加入会切换前线的生态反扑、铁傀儡与本土生灵协同，以及更强的晶核封锁。

S2 首胜后，按 **J → S2 · 突破**。每名玩家获得一次独立选择，支付 32 铁、32 铜、16 煤、16 红石和 8 青金石，从中期改造里选择一件。普通工坊制造不受影响，重放 S2 不会重复领取。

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

## 身体构筑与镇守

- 强化手臂和战斗臂装上武器后即可跟随主手攻击。以太相引擎每刻输出有限功率，热能锅炉核心把功率转为蒸汽，肩载导弹舱和液压粉碎肢会消耗同一份蒸汽。
- 镇守有一至四条战线。守住节点可加速同化，30%、60%、85% 会出现晶核封锁。临界阶段击碎全部晶核后可继续坚守至 100%，也可以击败主宰直接取胜。下界与末地的低阶难度承接前一维度的中高阶战斗。
- 稀有资源要先用实物定标。仓库和祭坛查验带附魔、命名或损耗的装备时会保留原物。普通材料仍按数量入账。
- 同类产线共享有限储量，首胜、扫荡和主动抽取都会扣除余额。储量耗尽后，已经获得的库存仍能使用。升级、迁址和重新登录不会重置资源池。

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

单独执行 `testFast` 可快速检查服务端、数据、网络与规则。与 `test`、`check` 或 `build` 一起执行时保留完整测试。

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
| `R` / `G` | 施放原生术式或虚相法术书 |
| `Shift + R` / `G` | 打开原生术式与法身指令面板 |
| `[` / `]` | 切换术式或法术 |
| `B` | 切换战斗／索敌模式（`Shift + B` 切换触发方式） |
| `Ctrl + B` | 切换自动索敌范围（仅敌对／放开中立与玩家） |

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

向 `main` 推送代码、运行资源或工作流改动，会自动运行 `.github/workflows/release.yml`：当根目录 [CHANGELOG.md](CHANGELOG.md) 的 `## [Unreleased]` 段非空时，补丁版本号自动加一、执行 `./gradlew build`、保存 JAR 制品、推送版本标签并发布 GitHub Release；若 `[Unreleased]` 段为空，则仅执行完整构建与测试校验、跳过自动发版而不报错。

仅涉及 Markdown（`COMPONENTS.md` 除外）、`.github/images/**`、`.gitignore` 或许可证的改动不会触发该工作流；提交信息包含 `[skip release]` 或 `[skip ci]` 也会跳过。

## 许可证

Arsenal Graft 使用 [MIT License](LICENSE) 开源。
