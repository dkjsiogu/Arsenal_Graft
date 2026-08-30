package com.arsenalgraft.client.guidance;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.rift.RiftRitualPhase;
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
 * 获得 graft → 装改造 → 配置 → 装 Sensor → 造祭坛 → 布置满配 → 撑过反击 → 领 echo_shard。
 */
public final class GuidedObjectives {
    private static final int MAX_OBJECTIVES = 8;
    private static final String PREFIX = "objective.arsenalgraft.";

    private static boolean[] done = new boolean[MAX_OBJECTIVES];
    private static int currentIndex = 0;
    private static boolean seeded = false;

    private GuidedObjectives() {
    }

    public static final ResourceLocation SENSOR_TEMPLATE =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "bone_stethoscope_array");
    public static final ResourceLocation ALTAR_BLOCK =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_mechanical_altar");

    /** 每 tick 评估目标完成度;新完成弹 toast。 */
    public static void tick(LocalPlayer player) {
        if (!seeded) {
            seeded = true;
            done = new boolean[MAX_OBJECTIVES];
            currentIndex = 0;
        }
        for (int i = currentIndex; i < MAX_OBJECTIVES; i++) {
            if (!done[i] && isComplete(player, i)) {
                done[i] = true;
                Minecraft mc = Minecraft.getInstance();
                // 终端开着时不弹 toast:原版 toast 固定在右上角且盖在界面之上,会压住面板文字
                // (实机反馈的"很多文字重叠")。此时引导由 GuidanceSidebar 与终端同层绘制。
                if (!(mc.screen instanceof com.arsenalgraft.client.gui.ArsenalTerminalScreen)) {
                    mc.getToasts().addToast(new ArsenalGuidanceToast(
                            Component.translatable(PREFIX + i + ".title"),
                            Component.translatable(PREFIX + i + ".body")));
                }
                currentIndex = i + 1;
            }
        }
    }

    private static boolean isComplete(LocalPlayer player, int objective) {
        return switch (objective) {
            case 0 -> hasGraft(player);
            case 1 -> installedCount(player) >= 1;
            case 2 -> hasConfigurable(player); // 已装改造中存在可配置组件(异质移植/虚相/储物),而非恒真。
            case 3 -> hasModification(player, SENSOR_TEMPLATE);
            case 4 -> hasItem(player, "rift_mechanical_altar");
            case 5 -> ClientRiftRitualState.current().structure().completeStronghold();
            case 6 -> {
                var state = ClientRiftRitualState.current();
                yield state.phase() == RiftRitualPhase.RUNNING && state.altarIntegrity() > 0.5F;
            }
            case 7 -> hasItem(player, "echo_shard");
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
        return Component.translatable(PREFIX + idx + ".body").getString();
    }

    private static boolean hasGraft(LocalPlayer player) {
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

    private static boolean hasModification(LocalPlayer player, ResourceLocation templateId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.hasModification(templateId);
    }

    /** 已装且激活的改造里是否存在可配置组件(与终端"配置"按钮同一判定)。 */
    private static boolean hasConfigurable(LocalPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (var modification : data.getAllModifications()) {
            if (modification.isActive()
                    && com.arsenalgraft.menu.ModificationComponentMenu.hasConfigurableComponent(modification)) {
                return true;
            }
        }
        return false;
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
    }

    /** 侧栏一次显示几条:当前目标 + 后面两条预告。再多就变成任务列表了。 */
    private static final int SIDEBAR_LOOKAHEAD = 2;

    /**
     * 供 {@code GuidanceSidebar} 用的短列表:当前目标(带标题+正文)加上后续两条的标题预告。
     *
     * <p>只给"下一步 + 看得见的前方",不列全链——引导的作用是让人知道现在干嘛,
     * 不是做任务清单。全部完成时返回收尾语。</p>
     */
    public static java.util.List<Component> currentSteps() {
        int idx = currentObjective();
        java.util.List<Component> out = new java.util.ArrayList<>();
        if (idx == -1) {
            out.add(Component.translatable(PREFIX + "done.title"));
            return out;
        }
        out.add(Component.translatable(PREFIX + idx + ".title"));
        out.add(Component.translatable(PREFIX + idx + ".body"));
        for (int i = idx + 1; i < Math.min(MAX_OBJECTIVES, idx + 1 + SIDEBAR_LOOKAHEAD); i++) {
            out.add(Component.translatable(PREFIX + i + ".title"));
        }
        return out;
    }

}
