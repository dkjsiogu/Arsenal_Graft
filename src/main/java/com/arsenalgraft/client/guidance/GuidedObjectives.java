package com.arsenalgraft.client.guidance;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.client.gui.SurgicalTableProximityCache;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 目标清单:按玩家进度驱动一条「下一步」引导链,把零散的系统串成一条清晰的游玩路径。
 *
 * <p>会话内存(不存档)——目的是让新玩家知道下一步该干嘛,不是做任务系统。每完成一步
 * 弹一次 toast;当前目标在概览标签与 HUD 显示。目标链:
 * 获得芯片 → 植入 → 装武器 → 造种核 → 展开巨构 → 首胜扫荡 → 中期改造 → S2。
 */
public final class GuidedObjectives {
    private static final int MAX_OBJECTIVES = 8;
    private static final String PREFIX = "objective.arsenalgraft.";

    private static boolean[] done = new boolean[MAX_OBJECTIVES];
    private static boolean seeded = false;
    private static boolean openingToastPending = false;
    private static boolean modificationsReady;

    private GuidedObjectives() {
    }

    public static final ResourceLocation ALTAR_BLOCK =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_mechanical_altar");

    /** 每 tick 评估目标完成度;新完成弹 toast。 */
    public static void tick(LocalPlayer player) {
        if (!seeded) {
            if (!modificationsReady || ClientModificationCatalog.size() == 0
                    || !ClientConquestState.snapshot().getString("Dimension").equals(player.level().dimension().location().toString())) return;
            seeded = true;
            done = new boolean[MAX_OBJECTIVES];
            for (int i = 0; i < MAX_OBJECTIVES; i++) done[i] = isComplete(player, i);
            ArsenalGuidance.seed(player);
            openingToastPending = true;
        } else {
            for (int i = 0; i < MAX_OBJECTIVES; i++) {
                if (!done[i] && isComplete(player, i)) {
                    done[i] = true;
                    Minecraft mc = Minecraft.getInstance();
                    // 终端开着时不弹 toast:原版 toast 固定在右上角且盖在界面之上,会压住面板文字
                    // (实机反馈的"很多文字重叠")。此时引导由 GuidanceSidebar 与终端同层绘制。
                    if (mc.screen == null) {
                        mc.getToasts().addToast(new ArsenalGuidanceToast(
                                Component.translatable(PREFIX + i + ".title"),
                                Component.translatable(PREFIX + i + ".body")));
                    }
                }
            }
        }
        pushOpeningToast();
    }

    /**
     * 开局进世界就把"下一步"推给玩家,而不是等他做完了才弹。
     *
     * <p>原来引导只在目标<b>完成</b>时弹 toast,第一个目标因此永远不出现——试玩实测"前 30 分钟
     * 纯原版"就是这么来的。这里在引导就绪的那一 tick 补上首个目标;若此刻还压着加载/暂停界面,
     * 就先攒着等画面交回玩家再弹,免得提示落在看不见的地方白白浪费。</p>
     *
     * <p>正文用专门的一句短文案,不挂目标长正文:toast 高 48、只画得下两行正文,
     * 目标正文实测会被截在半句话上("…按 J" 就没了),而这条恰好是玩家看到的第一句话。</p>
     */
    private static void pushOpeningToast() {
        if (!openingToastPending) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        openingToastPending = false;
        int idx = currentObjective();
        if (idx == -1) return;
        mc.getToasts().addToast(new ArsenalGuidanceToast(
                Component.translatable(PREFIX + idx + ".title"),
                Component.translatable(idx <= GATHERING_HINT_UNTIL ? "toast.arsenalgraft.opening.body" : "toast.arsenalgraft.opening.next")));
    }

    private static boolean isComplete(LocalPlayer player, int objective) {
        var snapshot = ClientConquestState.snapshot();
        var dimension = RiftPanel.currentDimension(snapshot);
        boolean firstVictory = dimension != null && dimension.qualified(player.getUUID());
        boolean built = snapshot.getCompound("Core").getString("Status").equals("READY") || firstVictory;
        return switch (objective) {
            case 0 -> hasGraft(player) || installedCount(player) > 0 || firstVictory;
            case 1 -> installedCount(player) >= 1;
            case 2 -> hasConfiguredItem(player) || firstVictory;
            case 3 -> hasItem(player, "rift_mechanical_altar") || !snapshot.getCompound("Core").isEmpty() || firstVictory;
            case 4 -> built;
            case 5 -> firstVictory;
            case 6 -> firstVictory && hasMidgameModification(player);
            case 7 -> firstVictory && dimension.stage() >= 2;
            default -> false;
        };
    }

    /** 当前进行中的目标索引,或 -1 表示全部完成。 */
    public static int currentObjective() {
        for (int i = 0; i < MAX_OBJECTIVES; i++) {
            if (!done[i]) {
                return i;
            }
        }
        return -1;
    }

    public static boolean allComplete() {
        return currentObjective() == -1;
    }

    public static String currentTitle() {
        int idx = currentObjective();
        if (idx == -1) {
            return Component.translatable(PREFIX + "done.title").getString();
        }
        return Component.translatable(PREFIX + idx + ".title").getString();
    }

    public static String currentBody() {
        int idx = currentObjective();
        if (idx == -1) {
            return Component.translatable(PREFIX + "done.body").getString();
        }
        return objectiveBody(idx).getString();
    }

    /** 目标正文:第 1 步(植入)在手术台旁时换成已连接版本,免得玩家对着台子还被告知去找台子。 */
    private static Component objectiveBody(int objective) {
        LocalPlayer player = objective == 1 ? Minecraft.getInstance().player : null;
        return Component.translatable(objectiveBodyKey(objective,
                player != null && SurgicalTableProximityCache.isNearby(player)));
    }

    public static String objectiveBodyKey(int objective, boolean tableNearby) {
        return PREFIX + objective + (objective == 1 && tableNearby ? ".body.connected" : ".body");
    }

    private static boolean hasGraft(LocalPlayer player) {
        for (var tier : com.arsenalgraft.api.GraftTier.values())
            if (ClientConquestState.count(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(tier.item())) > 0) return true;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack stack = player.getInventory().getItem(i);
            if (com.arsenalgraft.api.GraftTier.countUsable(java.util.List.of(stack),
                    com.arsenalgraft.api.GraftTier.BASIC) > 0) {
                return true;
            }
        }
        return false;
    }

    private static int installedCount(LocalPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getInstalledCount();
    }

    /** 引导检查实际配置的组件物品，单纯拥有一个空武器槽还没有准备好。 */
    private static boolean hasConfiguredItem(LocalPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (var modification : data.getAllModifications()) {
            if (!modification.isActive()) continue;
            for (var component : modification.getComponents().values()) {
                if (component instanceof InventoryComponent inventory)
                    for (int slot = 0; slot < inventory.getSlotCount(); slot++) if (!inventory.getItem(slot).isEmpty()) return true;
                if (component instanceof HeterograftComponent arms)
                    for (int slot = 0; slot < arms.getTotalSlots(); slot++) if (!arms.getItem(slot).isEmpty()) return true;
            }
        }
        return false;
    }

    private static boolean hasMidgameModification(LocalPlayer player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications().stream().anyMatch(mod -> {
            var template = ClientModificationCatalog.get(mod.getTemplateId());
            return template != null && template.bodyProfile().stage() != BodyStage.EARLY;
        });
    }

    private static boolean hasItem(LocalPlayer player, String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (id.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                return true;
            }
        }
        return false;
    }

    public static void resetSession() {
        seeded = false;
        modificationsReady = false;
        openingToastPending = false;
        done = new boolean[MAX_OBJECTIVES];
    }

    public static void modificationsSynced() { modificationsReady = true; }

    public static boolean ready() { return seeded; }

    /** 侧栏一次显示几条:当前目标 + 后面两条预告。再多就变成任务列表了。 */
    private static final int SIDEBAR_LOOKAHEAD = 2;

    /** 采集指引挂到哪一步为止:0=凑芯片、1=装首件,两段都在教"材料从哪来"。 */
    private static final int GATHERING_HINT_UNTIL = 1;

    /**
     * 供 {@code GuidanceSidebar} 用的短列表:当前目标(带标题+正文)加上后续两条的标题预告。
     *
     * <p>只给"下一步 + 看得见的前方",不列全链——引导的作用是让人知道现在干嘛,
     * 不是做任务清单。全部完成时返回收尾语。</p>
     *
     * <p>首个改造之前额外挂一段采集指引:试玩实测的卡点不是"不知道要铜煤铁",
     * 而是"不知道去哪挖",所以这几行要挂在玩家真在凑料的那两步上,装完首件就收起来。</p>
     */
    public static java.util.List<Component> currentSteps() {
        int idx = currentObjective();
        java.util.List<Component> out = new java.util.ArrayList<>();
        if (idx == -1) {
            out.add(Component.translatable(PREFIX + "done.title"));
            return out;
        }
        out.add(Component.translatable(PREFIX + idx + ".title"));
        out.add(objectiveBody(idx));
        if (idx <= GATHERING_HINT_UNTIL) {
            out.add(Component.translatable("gui.arsenalgraft.gathering_hints"));
            MaterialSources.OPENING_KEYS.forEach(key -> out.add(Component.translatable(key)));
        }
        for (int i = idx + 1; i < Math.min(MAX_OBJECTIVES, idx + 1 + SIDEBAR_LOOKAHEAD); i++) {
            out.add(Component.translatable(PREFIX + i + ".title"));
        }
        return out;
    }

    /** 侧栏步骤卡：当前步（序号、标题、正文）、凑料阶段的采集指引、后面两步的标题；全部完成时只有收尾标题。 */
    public record SidebarCard(int step, int total, Component title, Component body,
                              java.util.List<Component> hints, java.util.List<Component> upcoming) {
        public boolean finished() { return step == 0; }
    }

    public static SidebarCard sidebarCard() {
        int idx = currentObjective();
        if (idx == -1) {
            return new SidebarCard(0, MAX_OBJECTIVES, Component.translatable(PREFIX + "done.title"),
                    Component.empty(), java.util.List.of(), java.util.List.of());
        }
        java.util.List<Component> hints = idx <= GATHERING_HINT_UNTIL
                ? MaterialSources.OPENING_KEYS.stream().<Component>map(Component::translatable).toList() : java.util.List.of();
        java.util.List<Component> upcoming = new java.util.ArrayList<>();
        for (int i = idx + 1; i < Math.min(MAX_OBJECTIVES, idx + 1 + SIDEBAR_LOOKAHEAD); i++) {
            upcoming.add(Component.translatable(PREFIX + i + ".title"));
        }
        return new SidebarCard(idx + 1, MAX_OBJECTIVES, Component.translatable(PREFIX + idx + ".title"),
                objectiveBody(idx), hints, upcoming);
    }

}
