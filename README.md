# Arsenal Graft

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-5B8731)
![NeoForge 21.1](https://img.shields.io/badge/NeoForge-21.1+-E04E14)
![Java 21](https://img.shields.io/badge/Java-21-007396)
![License MIT](https://img.shields.io/badge/License-MIT-blue)

Arsenal Graft 是一个 Minecraft NeoForge 模组，把机械、生物与奥术改造直接植入玩家身体。核心方向是用身体构筑参加裂隙镇守，再把镇守产物投入下一阶段改造。

版本变更见[更新日志](CHANGELOG.md)；当前版本号以 `gradle.properties` 的 `mod_version` 为准，本页不抄数字。

## 当前方向与完成度

| 内容 | 当前状态 |
| --- | --- |
| 生存流程 | 芯片与早期改造 → 三核心首胜 → 自动扫荡 → 大额制造与下一阶段；实测覆盖见本轮验收。 |
| 战斗系统 | 已有可用基础：机械臂、多武器、被动改造、自动招架及法术联动。 |
| 镇守系统 | 血肉、机械、魔法三种真实巨构，六档征服，48×48 至 144×144，占据 9 至 81 个区块。 |
| AxiomCore 联动 | 已移除，不再作为开发方向或改造前置。 |
| 自有维度 | 已封存：现有功能保留，暂不继续开发。见[项目方向](helloagents/modules/project-direction.md)。 |

独立主动技能系统及 C/X 技能槽已移除。现行主线是“首件改造 → 首场镇守 → 产物回投改造 → 下一对抗目标”。每档赢一次即可持续扫荡；多人分享唯一产能，后期可献祭维度的一部分来强化持久改造实例。通用功能优先组合现有模组，缺口采用轻量整合。范围约定见 [项目方向](helloagents/modules/project-direction.md)。

![安装在玩家背部的机械臂](docs/images/readme/mechanical-arms-back.png)

## 核心特性

- 身体改造槽位：头部、躯干、手臂、腿部、足部、背部、内置、通用。
- 组件化改造模板：属性、被动效果、物品栏、异质移植机械臂、法术导管、自动战斗组件可以组合使用。
- 机械臂渲染系统：实体长方体部件、IK 姿态、展开动画、惯性、武器握持、第一/第三人称渲染共用同一套逻辑。
- 多武器战斗：复用原版攻击流程，保留附魔、暴击、击退、冷却、伤害计算和其他模组对原版攻击的兼容。
- 数据包驱动目录：`data/arsenalgraft/arsenal_modifications/`。
- 可选联动：Iron's Spells 法术书与 Curios 属性；对应模板使用通用依赖门槛。

## 游戏内效果

机械臂安装在玩家背部，末端会真实持有物品栈。剑、斧、三叉戟、工具和方块都走同一套基于物品形状的握持分析，而不是为每种物品硬编码角度。

![机械臂攻击时的顶视角](docs/images/readme/mechanical-arms-top.png)

第一人称和第三人称使用相同的动画状态，因此调试截图、真实战斗和同步包里的挥击表现会保持一致。

界面提示：只要装了带自有维度的模组（例如 Iron's Spells），原版就会把每个世界判成「实验性设置」，在建世界和打开世界时各弹一次确认框。本模组默认静默这两个确认框（世界损坏、版本弃用类的提示不受影响），加 JVM 参数 `-Darsenalgraft.experimentalWarnings=true` 可恢复原提示。

## 离线工具链

仓库内置了一套机械臂离线工具，用来在不反复启动游戏的情况下调整姿态、检查握持、分析运动轨迹和验证 Java/JS 数学镜像。

![离线剑握持预览](docs/images/readme/tool-grip-sword.png)

![离线横斩动作序列](docs/images/readme/offline-swing-sheet.png)

常用命令：

```bash
node tools/verify-kinematics.cjs
node tools/render-arm.cjs mode=hand weapon=sword
node tools/render-arm.cjs mode=sheet style=1
node tools/analyze-arm-motion.cjs
node tools/analyze-arm-palette.cjs build/model-preview/arm-hand-sword.png
node tools/mechanical-arm-auto-tune.cjs iterations=900
```

完整说明见 [TOOLS.md](TOOLS.md) 和 [tools/MECHANICAL-ARM-TOOLS.md](tools/MECHANICAL-ARM-TOOLS.md)。

## 真实战斗测试平台

仓库内置真实对战平台(不是模拟器):在真实 NeoForge 服务器内创建真实虚拟玩家(ServerPlayer),
在 256 个虚空竞技场里高并发隔离 1v1,完整日志总线按场记录伤害/施法/信号。
历史报告记录了 400 个虚拟玩家(200 场)并发满 TPS；该结果取决于当时的构建和环境，
不代表当前改动已完成多人压力回归。详见 [docs/duel-test-platform.md](docs/duel-test-platform.md)。
实时 3D 观战页:服务器 `http://127.0.0.1:8123/`(公网需放行 8123,或用 SSH 隧道)。

```bash
# 容器(ssh -p 7006 root@<COMBAT_SERVER_HOST>):
printf "duel status\n" > /workspace/combat-server/console.in
printf "duel matrix mech_2arm,mech_deep|mage_deep,tank_shield|4\n" > /workspace/combat-server/console.in
```

## 匠魂系攻击词条(25 件)

13 件基础词条:百分比伤害、处刑、吸血、破甲、流血、灼烧、连锁电弧、屠坦咒、开膛手、
巨人杀手、玻璃大炮、雷霆之心、猎手标记;9 件触发型词条:静电甲壳反伤、链爆透镜
(规则伤害每深一层 +50%)、过充蓄能爆发、复仇缝合线、毒液滴腺、冰霜光晕、死绽孢子、
碎甲脉冲、惩戒矩阵;3 件铁魔法联动件:铁磁回响线圈(回声打击×2 / 充能+奥术)、
急速执行器(急速×1.3 攻速 / ×1.2 伤害)、坚毅锚点(坚毅+12 甲 / 承伤×0.7)。
全部数据规则,真实对战验证。
玩家试玩报告见 [docs/history/whale-girl-affix-playtest.md](docs/history/whale-girl-affix-playtest.md)。

## 指数数值面

放大器类目封顶 ×128、事件乘区封顶 ×16384;每件 vitality 血装让生命翻倍(2^n,上限 ×8192),
中阶血装另带 ×2 静态系数。征服使用固定阶段预算和分档构筑；基础生命、制造门槛及部分改造已随本轮收敛调整，
当前实战结果以 [本轮验收](helloagents/archive/2026-09/202609110122_playable-convergence/validation.md) 为准。
既有法术按 `SpellDamageEvent` 兑现乘区当量；旧完全体决斗的生命、DPS 和胜率属于当时的版本，
保留在 [历史构筑报告](docs/deep-build-framework.md)，不作为当前三路线平衡结论。

## 战斗压力

征服战使用固定的六档敌人预算，普通单位按该维度实际生物群系生成表取种类，单人一处、多人最多两处活动前线，三轮杂兵后挑战首领。原版 AI 保留，核心进攻只在没有原版攻击目标时接管。下界与末地分别为主世界难度的 1.5、2 倍。原先按世界天数与出生点距离增长的全局怪物压力默认关闭，保留数据配置入口；永久献祭后的生态变化由征服规则控制。

## 改造目录网页

全部改造的贴图与效果展示页,本机 `http://127.0.0.1:8099/`;
GitHub Pages 自动发布 `https://dkjsiogu.github.io/Arsenal_Graft/`(`.github/workflows/pages.yml`
监听模板/贴图/语言文件变更自动重建)。
见 [docs/mod-catalog-web.md](docs/mod-catalog-web.md)。

## 战斗模拟器

仓库内置战斗数值生态模拟器：加载真实模板/协同/规则，枚举合法构筑，输出构筑多样性、放大器垄断、决斗克制、死模板等健康度指标（玩家视角的 meta 快照见 `docs/combat-simulator.md`）。

```bash
./gradlew runCombatSimulator            # 当前真实 meta(默认:无 heat 惩罚、无等级放大器)
./gradlew runCombatSimulator -PsimHeat # heat 设计预演(方案三预热)
./gradlew runCombatSimulator -PsimLeveled  # 等级化设计预演
# 试构筑(玩家工具):
./gradlew runCombatSimulator --args="--evaluate mechanical_arm,combat_intelligence"  # DPS/合法性/协同激活
./gradlew runCombatSimulator --args="--duel 构筑A ;; 构筑B"  # 直接对战看胜率
```

## 文档

文档分类见 [docs/README.md](docs/README.md)。

## 运行环境

- Minecraft 1.21.1
- NeoForge 21.1.233 或更高版本
- Java 21

## 构建

```bash
./gradlew build
```

构建产物位于 `build/libs/`。

完整调试流程见 [验收标准](docs/validation-standards.md)：先构建及运行回归，再在复制存档中执行
AutoShot，检查本轮结构化结果，最后实看截图和动作序列。`build` 会编译验收源集，普通发行 jar
不包含验收驱动。构建与运行均不需要 AxiomCore。
目录与征服同步协议随版本递增，联机双方应使用同版模组（协议号真源 `network/ArsenalNetwork.PROTOCOL_VERSION`，本页不抄数字）。旧技能存档数据会被忽略，其他已安装组件继续读取。

三核心、制造经济、产权与献祭的规则见 [游玩指南](docs/playguide.md) 和 [生存闭环](docs/rift-survival-loop.md)。本轮源码、夹具边界、实机失败与回归记录见 [可玩收敛验收](helloagents/archive/2026-09/202609110122_playable-convergence/validation.md)；长期平衡与选址问题单列在 [设计问题](helloagents/archive/2026-09/202609110122_playable-convergence/design-questions.md)。

三种镇守核心沿用原始模型并随阶段等比放大，在主体上补充血肉组织、机械管线与魔法导流细节；[三核实机对照](helloagents/archive/2026-09/202609112125_core-art-closure/core-overview.jpg) 与 [美术验收](helloagents/archive/2026-09/202609112125_core-art-closure/validation.md) 记录当前效果。

## 命令

```text
/arsenal grant <player> <template>          管理员按模板安装改造
/arsenal remove <player> <modificationId>  管理员移除指定的已安装改造
/arsenal list                              查看改造模板
/arsenal installed [player]                查看已安装改造及实例 ID
```

`grant` 使用模板 ID（例如 `arsenalgraft:mechanical_arm`）；`remove` 使用 `installed` 列出的改造实例 ID。

默认客户端按键：

| 按键 | 功能 |
| --- | --- |
| `J` | 打开改造终端：概览、工坊、宿主、镇守 |
| `R` / `G` | 虚相法术书施法 |
| `[` / `]` | 切换法术 |
| `B` | 切换战斗／索敌模式 |

## 数据包改造

在下面目录创建 JSON 模板：

```text
data/arsenalgraft/arsenal_modifications/
```

最小示例：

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

## 构建与发布

向 `main` 推送代码、运行资源或工作流改动，会自动运行 `.github/workflows/release.yml` 并发布新版本：

- 将 `mod_version` 的补丁版本自动加一；
- 运行 `./gradlew build`；
- 保存本次版本的 jar 到 Actions Artifacts，保留 30 天；
- 构建成功后将版本提交与 `vX.Y.Z` 标签一起推送；
- 发布 GitHub Release，并上传构建出的 mod jar。

手动触发（`workflow_dispatch`）仍支持纯构建：`publish` 默认为 `false`，不升版，jar 同样可以从 Actions Artifacts 下载；设为 `true` 时从 `main` 发布。

**发布说明来自[更新日志](CHANGELOG.md)**：`main` 上根目录 `CHANGELOG.md` 的 `## [Unreleased]` 段就是 Release 说明的正文；该段为空时发布会被拒绝（`tools/release-notes.cjs --check`），发布成功后该段自动折成 `## [x.y.z] - 日期` 并随版本提交入库。所以**改完东西记得在 `[Unreleased]` 里写一条**。

仅涉及 Markdown、`docs/`、`helloagents/**/evidence/**`、`.gitignore` 或许可证的改动不会触发此流程；`.github/` 下工作流的改动会触发。提交信息里包含 `[skip release]` 或 `[skip ci]` 也会跳过。若构建期间 `main` 已前进，本次保留构建产物并跳过发布，避免给未经过本次构建的提交打标签。

## 许可证

Arsenal Graft 使用 [MIT License](LICENSE) 开源。
