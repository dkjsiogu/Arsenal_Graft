package com.arsenalgraft.sim;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.SlotCapacity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 流式枚举所有合法构筑（模板多重集）。
 *
 * <p>合法性 = PlayerModificationData.installModification 三条件：
 * 全局 ≤ maxInstallCount(10) + 每模板 ≤ maxInstallCount + 每槽 ≤ 容量。
 * 六臂是唯一扩容耦合点：heterograft_six_arms(CHEST, TORSO 归一) 的
 * expandsSlots.hand=4 使 HAND 容量 2→6，递归里按是否装了六臂传 HAND 容量。</p>
 *
 * <p>合法的多重集都存在安装序（expandsSlots 只加容量不减），所以按"槽位分组的
 * 模板多重集"枚举即可，不必枚举安装顺序。</p>
 */
public final class BuildEnumerator {

    private static final SlotType[] ORDER = {
            SlotType.HEAD, SlotType.CHEST, SlotType.INTERNAL,
            SlotType.BACK, SlotType.LEGS, SlotType.HAND,
            SlotType.FEET, SlotType.UNIVERSAL};

    private final Map<SlotType, List<ModificationTemplate>> bySlot = new EnumMap<>(SlotType.class);

    public BuildEnumerator(List<ModificationTemplate> templates) {
        for (ModificationTemplate template : templates) {
            bySlot.computeIfAbsent(template.getSlotType(), k -> new ArrayList<>()).add(template);
        }
        bySlot.values().forEach(list -> list.sort((a, b) -> a.getId().getPath().compareTo(b.getId().getPath())));
    }

    /** 枚举所有合法构筑，每个构筑作为"模板多重集"交给 consumer。 */
    public void forEachBuild(Consumer<List<ModificationTemplate>> consumer) {
        List<ModificationTemplate> build = new ArrayList<>();
        dfs(0, SimConstants.MAX_INSTALLS, SlotCapacity.baseCapacity(SlotType.HAND), build, consumer);
    }

    /** 枚举并计数（调试用，不存全量）。 */
    public long countBuilds() {
        long[] count = {0};
        forEachBuild(build -> count[0]++);
        return count[0];
    }

    private void dfs(int slotIndex, int remaining, int handCapacity,
                     List<ModificationTemplate> build, Consumer<List<ModificationTemplate>> consumer) {
        if (slotIndex >= ORDER.length) {
            if (!build.isEmpty()) {
                consumer.accept(new ArrayList<>(build));
            }
            return;
        }
        SlotType slot = ORDER[slotIndex];
        List<ModificationTemplate> candidates = bySlot.getOrDefault(slot, List.of());
        int capacity = slot == SlotType.HAND ? handCapacity : SlotCapacity.baseCapacity(slot);
        int budget = Math.min(capacity, remaining);

        List<ModificationTemplate> selection = new ArrayList<>();
        generateSelections(candidates, 0, budget, selection,
                slotIndex, remaining, handCapacity, build, consumer);
    }

    private void generateSelections(List<ModificationTemplate> candidates, int candidateIndex,
                                    int budget, List<ModificationTemplate> selection,
                                    int slotIndex, int remaining, int handCapacity,
                                    List<ModificationTemplate> build, Consumer<List<ModificationTemplate>> consumer) {
        if (candidateIndex >= candidates.size()) {
            // 本槽位选法定稿,推进到下一槽位
            List<ModificationTemplate> next = new ArrayList<>(build);
            next.addAll(selection);
            boolean hasSixArms = slotIndex == indexOf(SlotType.CHEST)
                    && selection.stream().anyMatch(t -> t.getId().getPath().equals("heterograft_six_arms"));
            int nextHandCapacity = hasSixArms ? handCapacity + 4 : handCapacity;
            dfs(slotIndex + 1, remaining - selection.size(), nextHandCapacity, next, consumer);
            return;
        }
        ModificationTemplate template = candidates.get(candidateIndex);
        int max = Math.min(template.getMaxInstallCount(), budget);
        for (int k = 0; k <= max; k++) {
            for (int j = 0; j < k; j++) {
                selection.add(template);
            }
            generateSelections(candidates, candidateIndex + 1, budget - k, selection,
                    slotIndex, remaining, handCapacity, build, consumer);
            for (int j = 0; j < k; j++) {
                selection.remove(selection.size() - 1);
            }
        }
    }

    private static int indexOf(SlotType slot) {
        for (int i = 0; i < ORDER.length; i++) {
            if (ORDER[i] == slot) {
                return i;
            }
        }
        return -1;
    }
}
