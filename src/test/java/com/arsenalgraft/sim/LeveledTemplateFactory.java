package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;

import java.util.List;

/**
 * 等级化模板展开工厂(深度构筑框架 §4.3)。
 *
 * <p>目标:levelable 模板展开为 L 个虚拟模板({@code id_lvL},L=1..maxLevel)——
 * chipCost×L、amplifies 按 growth^(L-1) 缩放——枚举/决斗/健康度零改动,
 * 它们只看见普通模板多重集(BuildDpsModel.evaluate 对虚拟模板的 amplifies
 * 经 AmplifierSolver 结算,不需要枚举器任何改动)。</p>
 *
 * <p><b>默认关闭(当前真实)</b>:运行时 {@code upgradeModification} 已落地,但默认构筑仍按未升级基线模拟,
 * 玩家在游戏里拿不到 lv&gt;1 放大器——模拟器默认必须模拟玩家玩得到的游戏。
 * 用 {@code -PsimLeveled} 显式开启等级化预演(设计意图模型,报告会标注),
 * 与 HEAT 开/关双版本同一哲学:默认 = 现状,开关 = 设计预演。</p>
 *
 * <p>落地时实现要点(与框架 §1.3/§3 对齐):</p>
 * <ul>
 *   <li>仅 levelable 模板参与展开(判断来自 bodyProfile 的 levelable 数据);
 *       普通模板原样保留</li>
 *   <li>每个 levelable 模板生成 L 份虚拟模板:同组件/同槽位/同 maxInstallCount,
 *       id = 原 id + "_lv" + L,chipCost = 原 chipCost × L(经济层),</li>
 *   <li>amplifies 速率 × growth^(L-1),等级 L 写入模板(供 AmplifierEntry.level 使用);
 *       level 上限由 maxLevel(≤ {@link SimConstants#AMP_LEVEL_MAX})约束</li>
 * </ul>
 */
public final class LeveledTemplateFactory {

    private LeveledTemplateFactory() {
    }

    /**
     * 展开等级模板:所有放大器模板(amplifies 非空)生成 Lv1..maxLevel 虚拟模板。
     * 虚拟模板:同组件/槽位/maxInstall,chipCost×L,amplifies 速率 ×growth^(L-1),
     * id = 原id + "_lv" + L。等级化是"几千几万 DPS"的钥匙——单个放大器 5 级 ×1.5⁴≈5 倍,
     * 专精乘区流叠满乘区可到几万;同时 chipCost×L 让"全能流"装不起高级放大器。
     */
    public static List<ModificationTemplate> expand(List<ModificationTemplate> templates) {
        if (!Boolean.getBoolean("arsenalgraft.sim.levels")) {
            return templates; // 默认不展开:模拟器按未升级基线;玩家可通过 /arsenal upgrade 获取 Lv>1 放大器
        }
        List<ModificationTemplate> result = new java.util.ArrayList<>();
        for (ModificationTemplate template : templates) {
            result.add(template);
            com.arsenalgraft.body.ModificationBodyProfile profile = template.getBodyProfile();
            if (profile.amplifies().isEmpty()) {
                continue; // 非放大器模板不等级化
            }
            int maxLevel = SimConstants.AMP_LEVEL_MAX;
            for (int level = 2; level <= maxLevel; level++) {
                result.add(leveled(template, level));
            }
        }
        return result;
    }

    /** 构造一个 L 级虚拟模板:amplifies 速率 ×growth^(L-1),chipCost×L。 */
    private static ModificationTemplate leveled(ModificationTemplate base, int level) {
        com.arsenalgraft.body.ModificationBodyProfile p = base.getBodyProfile();
        double growth = SimConstants.AMP_LEVEL_GROWTH_DEFAULT;
        double scale = Math.pow(growth, level - 1);
        java.util.Map<String, Double> scaled = new java.util.HashMap<>();
        for (var entry : p.amplifies().entrySet()) {
            scaled.put(entry.getKey(), Math.min(1.0, entry.getValue() * scale)); // rate ≤ 1.0 封顶
        }
        com.arsenalgraft.body.ModificationBodyProfile leveledProfile =
                new com.arsenalgraft.body.ModificationBodyProfile(
                        p.route(), p.stage(), p.role(), p.resources(), p.governors(),
                        p.listens(), p.outputs(), p.consumes(), scaled, p.selfClass());
        return ModificationTemplate.builder(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                "arsenalgraft", base.getId().getPath() + "_lv" + level))
                .slotType(base.getSlotType())
                .maxInstallCount(base.getMaxInstallCount())
                .chipCost(base.getChipCost() + (level - 1))
                .requirements(base.getRequirements())
                .bodyProfile(leveledProfile)
                .tags(base.getTags())
                .build();
    }
}
