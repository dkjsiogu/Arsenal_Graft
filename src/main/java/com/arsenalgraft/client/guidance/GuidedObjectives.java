package com.arsenalgraft.client.guidance;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.client.ClientModificationCatalog;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.client.gui.SurgicalTableProximityCache;
import com.arsenalgraft.client.gui.panel.RiftPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** 根据真实身体、个人经历和主世界资格派生当前建议。界面只给指引，不拦截玩家跳步。 */
public final class GuidedObjectives {
    private static final int MAX_OBJECTIVES = 9;
    private static final String PREFIX = "objective.arsenalgraft.";

    private static int current;
    private static int priorSeedTick;
    private static boolean chipSeen;
    private static boolean seeded = false;
    private static boolean openingToastPending = false;
    private static boolean modificationsReady;

    private GuidedObjectives() {
    }

    public static final ResourceLocation ALTAR_BLOCK =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_mechanical_altar");

    public static OpeningJourney journey() {
        return OpeningJourney.load(ClientConquestState.snapshot().getCompound(OpeningJourney.KEY));
    }

    public static void tick(LocalPlayer player) {
        var snapshot = ClientConquestState.snapshot();
        if (!modificationsReady || ClientModificationCatalog.size() == 0
                || !snapshot.getString("Dimension").equals(player.level().dimension().location().toString())) return;
        if (!OpeningJourney.OVERWORLD.equals(player.level().dimension().location())) return;
        var state = journey();
        OpeningPlan.tick(player, state);
        var dimension = RiftPanel.currentDimension(snapshot);
        boolean legacy = dimension != null && dimension.qualified(player.getUUID()) && !state.won();
        var core = snapshot.getCompound("Core");
        boolean implanted = installedCount(player) > 0;
        boolean hasSeed = snapshot.contains("SelectedSeed") || !core.isEmpty() || hasItem(player, "rift_mechanical_altar");
        if (hasSeed) priorSeedTick = player.tickCount;
        if (!chipSeen && !implanted) chipSeen = hasGraft(player)
                || hasItem(player, "clinical_surgical_table") || SurgicalTableProximityCache.isNearby(player);
        int next = state.objective(chipSeen, implanted,
                hasSeed || priorSeedTick > 0 && player.tickCount >= priorSeedTick && player.tickCount - priorSeedTick < 30,
                core.getString("Status").equals("READY"), legacy);
        if (!seeded) {
            seeded = true;
            ArsenalGuidance.seed(player);
            openingToastPending = true;
        } else if (next != current && next > 0) {
            openingToastPending = true;
        }
        current = next;
        pushOpeningToast();
    }

    private static void pushOpeningToast() {
        if (!openingToastPending) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        openingToastPending = false;
        if (current == -1) return;
        mc.getToasts().addToast(new ArsenalGuidanceToast(
                title(current),
                Component.translatable(current <= GATHERING_HINT_UNTIL ? "toast.arsenalgraft.opening.body"
                        : current >= 7 ? "toast.arsenalgraft.opening.s2" : "toast.arsenalgraft.opening.next")));
    }

    public static int currentObjective() { return current; }

    private static Component title(int objective) {
        if (objective == 3 && journey().available(OpeningJourney.Offer.PROTOTYPE)) {
            return Component.translatable(PREFIX + "3.title.prototype");
        }
        return Component.translatable(PREFIX + objective + ".title");
    }

    public static boolean allComplete() {
        return currentObjective() == -1;
    }

    public static boolean samplingActive() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                .getAllModifications().stream().anyMatch(com.arsenalgraft.api.InstalledModification::isActive);
    }

    public static Component chapter(OpeningJourney state, boolean banner) {
        String key = state.available(OpeningJourney.Offer.S2) ? "banner_s2"
                : state.s2Graduated() ? "banner_done"
                : state.graduated() ? "banner_prepare"
                : banner && state.available(OpeningJourney.Offer.REINVEST) ? "banner_return"
                : banner && state.available(OpeningJourney.Offer.PROTOTYPE) ? "banner_field" : "title";
        return Component.translatable("opening.arsenalgraft." + key);
    }

    public static String currentTitle() {
        int idx = currentObjective();
        if (idx == -1) {
            return Component.translatable(PREFIX + "done.title").getString();
        }
        return title(idx).getString();
    }

    public static String currentBody() {
        int idx = currentObjective();
        if (idx == -1) {
            return Component.translatable(PREFIX + "done.body").getString();
        }
        return objectiveBody(idx).getString();
    }

    public static Component fieldOutpostBearing() {
        LocalPlayer player = Minecraft.getInstance().player;
        BlockPos outpost = ClientConquestState.fieldOutpostPos();
        if (player == null || outpost == null || ClientConquestState.fieldOutpostDiscovered()
                || currentObjective() > 3) return Component.empty();
        int dx = outpost.getX() - player.blockPosition().getX();
        int dz = outpost.getZ() - player.blockPosition().getZ();
        String dirKey;
        if (Math.abs(dx) > Math.abs(dz) * 2) dirKey = dx > 0 ? "e" : "w";
        else if (Math.abs(dz) > Math.abs(dx) * 2) dirKey = dz > 0 ? "s" : "n";
        else dirKey = (dz < 0 ? "n" : "s") + (dx > 0 ? "e" : "w");
        int distance = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
        return Component.translatable("opening.arsenalgraft.field_outpost_bearing",
                Component.translatable("opening.arsenalgraft.dir." + dirKey), distance);
    }

    /** 目标正文:第 1 步(植入)在手术台旁时换成已连接版本,免得玩家对着台子还被告知去找台子。 */
    private static Component objectiveBody(int objective) {
        if (objective == 2) return samplingActive()
                ? Component.translatable(PREFIX + "2.body", journey().count(), OpeningJourney.REQUIRED)
                : Component.translatable("opening.arsenalgraft.need_active");
        if (objective == 7 && ClientConquestState.snapshot().getCompound("Core").isEmpty()) {
            return Component.translatable(PREFIX + "7.body.no_core");
        }
        if (objective == 7 && journey().support().isEmpty()) {
            return journey().available(OpeningJourney.Offer.SUPPORT)
                    ? Component.translatable(PREFIX + "7.body.ready")
                    : Component.translatable(PREFIX + "7.body.samples", journey().samples(), OpeningJourney.SAMPLE_GOAL);
        }
        if (objective == 3 && journey().available(OpeningJourney.Offer.PROTOTYPE)) {
            return Component.translatable(PREFIX + "3.body.prototype");
        }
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
        OpeningPlan.reset();
        seeded = false;
        modificationsReady = false;
        openingToastPending = false;
        current = 0;
        priorSeedTick = 0;
        chipSeen = false;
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
        out.add(title(idx));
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
        if (OpeningPlan.tracked() != null) {
            return new SidebarCard(idx == -1 ? MAX_OBJECTIVES : idx + 1, MAX_OBJECTIVES,
                    Component.translatable("opening.arsenalgraft.pinned"), OpeningPlan.summary(),
                    List.of(), List.of());
        }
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
        return new SidebarCard(idx + 1, MAX_OBJECTIVES, title(idx),
                objectiveBody(idx), hints, upcoming);
    }

}
