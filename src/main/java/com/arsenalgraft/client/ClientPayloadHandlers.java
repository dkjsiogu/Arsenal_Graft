package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.renderer.MechanicalArmAnimationManager;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.combat.WeaponSwingPacket;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.network.SyncCatalogPacket;
import com.arsenalgraft.network.SyncModificationDataPacket;
import com.arsenalgraft.network.SyncRiftRitualStatePacket;
import com.arsenalgraft.network.SyncVoidAspectTargetsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {
    }

    public static void handleSyncModificationData(SyncModificationDataPacket packet) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.deserializeNBT(player.registryAccess(), packet.data());
        MechanicalArmWeaponCache.invalidate(player.getUUID());
        ClientEventHandler.invalidateLocalCaches();
        SpellBridge.invalidateCaches();
        ArsenalGraft.LOGGER.debug("Client modification data synced");
    }

    public static void handleSyncCatalog(SyncCatalogPacket packet) {
        ClientModificationCatalog.accept(packet.summaries());
    }

    public static void handleWeaponSwing(WeaponSwingPacket packet) {
        MechanicalArmAnimationManager.playSwingAnimation(
                packet.playerId(),
                packet.targetId(),
                new Vec3(packet.targetX(), packet.targetY(), packet.targetZ()),
                packet.weapons()
        );
    }

    public static void handleVoidAspectTargets(SyncVoidAspectTargetsPacket packet) {
        VoidAspectTargetingState.accept(packet);
    }

    public static void handleSyncRiftRitualState(SyncRiftRitualStatePacket packet) {
        ClientRiftRitualState.accept(packet.state());
    }

    /** 祭坛右键 → 服务端请求打开镇守控制台(RIFT 面板);结构状态已先行同步。 */
    public static void handleOpenRiftConsole(com.arsenalgraft.network.OpenRiftConsolePacket packet) {
        com.arsenalgraft.client.gui.ArsenalTerminalScreen.open(
                com.arsenalgraft.client.gui.ArsenalTerminalScreen.Tab.RIFT);
    }

    /** 部署点右键(空手)→ 打开终端宿主标签,并请求刷新附近宿主列表。 */
    public static void handleOpenHostConfig(com.arsenalgraft.network.OpenHostConfigPacket packet) {
        com.arsenalgraft.client.gui.ArsenalTerminalScreen.open(
                com.arsenalgraft.client.gui.ArsenalTerminalScreen.Tab.HOSTS);
        // 打开后请求服务端重发宿主列表,确保部署宿主区是最新的。
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.arsenalgraft.network.RefreshHostConfigRequestPacket());
    }

    /** 宿主改造后 → 宿主标签刷新附近宿主列表。 */
    public static void handleSyncHostConfig(com.arsenalgraft.network.SyncHostConfigPacket packet) {
        net.minecraft.client.gui.screens.Screen current = Minecraft.getInstance().screen;
        if (current instanceof com.arsenalgraft.client.gui.ArsenalTerminalScreen terminal
                && terminal.activePanel() instanceof com.arsenalgraft.client.gui.panel.HostsPanel hostsPanel) {
            hostsPanel.accept(packet);
        }
    }

    /** 身体信号关键时刻事件 → 战斗浮字 + 音效。 */
    public static void handleBodySignalEvent(com.arsenalgraft.network.BodySignalEventPacket packet) {
        com.arsenalgraft.client.renderer.CombatFeedbackRenderer.accept(packet.kind(), packet.amount());
    }

    /** 身体压力信号快照 → 更新客户端压力缓存,驱动身体特效。 */
    public static void handleSyncBodyPressure(com.arsenalgraft.network.SyncBodyPressurePacket packet) {
        com.arsenalgraft.client.ClientBodyPressureState.accept(packet);
    }
}
