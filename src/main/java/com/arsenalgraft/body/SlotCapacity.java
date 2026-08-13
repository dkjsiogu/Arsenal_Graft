package com.arsenalgraft.body;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/**
 * 槽位容量表:定义各身体区域可同时安装的改造数量上限,纯数据零 Minecraft 依赖。
 *
 * <p>这是"机会成本"的落地——玩家在单个槽位内必须在多个模板间选择。容量体现身体物理
 * 合理性(一颗头、一对臂),但"多肢体"改造(如三头六臂)可经 expandsSlots 授予额外容量。</p>
 */
public final class SlotCapacity {

    private static final Map<SlotType, Integer> BASE = new EnumMap<>(SlotType.class);

    static {
        BASE.put(SlotType.HEAD, 3);
        BASE.put(SlotType.CHEST, 5);
        BASE.put(SlotType.HAND, 6);
        BASE.put(SlotType.LEGS, 3);
        BASE.put(SlotType.FEET, 6);
        BASE.put(SlotType.BACK, 3);
        BASE.put(SlotType.INTERNAL, 10);
        // UNIVERSAL 不限(核心植入不占物理区域)
        // 30 件大构筑目标:五维(攻击/施法/防御/治理/机动)各 5-6 件,总容量 36。
    }

    private SlotCapacity() {
    }

    /** 某槽位的基础容量。 */
    public static int baseCapacity(SlotType slot) {
        return BASE.getOrDefault(slot, Integer.MAX_VALUE);
    }

    /**
     * 有效容量 = 基础容量 + 所有已装模板的 expandsSlots 授予。
     *
     * @param slot        目标槽位。
     * @param templates   当前已装的模板集合。
     * @return 该槽位当前可再装的改造数。
     */
    public static int effectiveCapacity(SlotType slot,
                                        @Nonnull Collection<ModificationTemplate> templates) {
        int granted = 0;
        for (ModificationTemplate template : templates) {
            granted += template.getExpandsSlots().getOrDefault(slot, 0);
        }
        int base = baseCapacity(slot);
        if (base == Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, base + granted);
    }
}
