package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.renderer.MechanicalArmAnimationManager;
import com.arsenalgraft.client.renderer.ManaShieldLayer;
import com.arsenalgraft.client.renderer.VoidAspectLayer;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.network.WeaponSwingPacket;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.network.SyncCatalogPacket;
import com.arsenalgraft.network.SyncModificationDataPacket;
import com.arsenalgraft.network.SyncVoidAspectTargetsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class ClientPayloadHandlers {
    public static void handleArcaneState(com.arsenalgraft.network.ArcaneStatePacket packet) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.level().dimension().location().equals(packet.dimension())) return;
        for (var recovery : packet.recoveries()) {
            com.arsenalgraft.magic.ActiveSkills.syncClientCooldown(recovery.source(), recovery.ticks());
            var entry = com.arsenalgraft.magic.ArcaneArts.find(player, recovery.source());
            if (entry != null) entry.art().syncCooldown(recovery.ticks());
            for (var skill : com.arsenalgraft.magic.ActiveSkills.entries(player)) {
                if (skill.modification().getSlotId().equals(recovery.source()) && skill.activeSkill() != null) {
                    skill.activeSkill().syncCooldown(recovery.ticks());
                }
            }
        }
    }
    public static void handleGeneticState(com.arsenalgraft.network.GeneticStatePacket packet) {
        GeneticClient.accept(packet);
    }
    public static void handleHeldArrow(com.arsenalgraft.network.HeldArrowPacket packet) {
        ArrowGripClient.accept(packet);
    }
    public static void handleRangedWeapon(com.arsenalgraft.network.RangedWeaponStatePacket packet) {
        RangedWeaponClient.accept(packet);
    }
    public static void handleConquest(com.arsenalgraft.network.SyncConquestPacket packet) {
        com.arsenalgraft.client.rift.ClientConquestState.accept(packet.snapshot());
    }
    public static void handleRealmState(com.arsenalgraft.network.RealmStatePacket packet) {
        ClientRealmState.accept(packet.state());
    }

    public static void handleRealmDimensions(com.arsenalgraft.network.SyncRealmDimensionsPacket packet) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        connection.levels().clear();
        packet.dimensions().forEach(id -> connection.levels().add(
                net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id)));
    }

    public static void handleRealmSandbox(com.arsenalgraft.network.RealmSandboxPacket packet) {
        SandboxClientCache.accept(packet);
    }
    private ClientPayloadHandlers() {
    }

    public static void handleSyncModificationData(SyncModificationDataPacket packet) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.deserializeNBT(player.registryAccess(), packet.data());
        com.arsenalgraft.client.guidance.GuidedObjectives.modificationsSynced();
        MechanicalArmWeaponCache.invalidate(player.getUUID());
        ClientEventHandler.invalidateLocalCaches();
        SpellBridge.invalidateCaches();
        ArsenalGraft.LOGGER.debug("Client modification data synced");
    }

    /** 远程玩家改造数据 → 客户端快照存储,机械臂/虚相书第三人称渲染即可见。 */
    public static void handleSyncTrackedModificationData(com.arsenalgraft.network.SyncTrackedModificationDataPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        java.util.UUID playerId = packet.playerId();
        // 用登录档案 ID 判定自己:mc.player 在换维度瞬间可能尚未就绪,误存会让 view() 永远读到旧快照。
        if (playerId.equals(mc.getUser().getProfileId())) {
            // 误收到自己的数据时按既有本地路径处理,避免两份数据分叉。
            handleSyncModificationData(new SyncModificationDataPacket(packet.data()));
            return;
        }
        RemotePlayerModifications.accept(playerId, mc.level.registryAccess(), packet.data());
        MechanicalArmWeaponCache.invalidate(playerId);
        VoidAspectLayer.invalidateCache();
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.level != null && mc.player.getId() == packet.playerId()) {
            float weight = Math.min(2.0F, 0.65F + packet.weapons().size() * 0.25F);
            com.arsenalgraft.client.chrono.CameraSpringShake.impulse(weight * 0.55F, weight * 0.25F, weight * 0.45F);
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    net.minecraft.sounds.SoundEvents.PISTON_EXTEND, net.minecraft.sounds.SoundSource.PLAYERS,
                    0.35F, 1.15F, false);
        }
    }

    public static void handleVoidAspectTargets(SyncVoidAspectTargetsPacket packet) {
        VoidAspectTargetingState.accept(packet);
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

    /** 身体信号关键时刻事件 → 战斗浮字 + 音效 + 护盾渲染 + 仪式演出。 */
    public static void handleBodySignalEvent(com.arsenalgraft.network.BodySignalEventPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        switch (packet.kind()) {
            case CLINICAL_TABLE_OPEN -> {
                com.arsenalgraft.client.gui.ArsenalTerminalScreen.open(
                        com.arsenalgraft.client.gui.ArsenalTerminalScreen.Tab.WORKSHOP);
                return;
            }
            case CLINICAL_TABLE_EXTRACT -> {
                com.arsenalgraft.client.gui.ArsenalTerminalScreen.open(
                        com.arsenalgraft.client.gui.ArsenalTerminalScreen.Tab.OVERVIEW);
                return;
            }
            case SURGERY_IMPLANT, SURGERY_EXTRACT -> {
                boolean implant = packet.kind() == com.arsenalgraft.network.BodySignalEventPacket.EventKind.SURGERY_IMPLANT;
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerSurgery(implant);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.85F, 0.35F, 0.60F);
            }
            case PROTOTYPE_UNLOCKED -> {
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerEdgePulse(0xE6A23C, 0.78F, 850L, 24);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.35F, 0.0F, 0.18F);
            }
            case OUTPOST_DISCOVERED -> {
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerEdgePulse(0xD98A42, 0.72F, 720L, 22);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.22F, 0.0F, 0.12F);
            }
            case ARROW_CATCH -> {
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerEdgePulse(0x55E8E5, 0.62F, 260L, 16);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.22F, 0.0F, 0.0F);
            }
            case ARROW_REDIRECT -> {
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerEdgePulse(0xE6A23C, 0.72F, 220L, 18);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.50F, 0.22F, 0.14F);
            }
            case OPERATION_BLOCKED, DEFENSE_FAILURE -> {
                com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerEdgePulse(0xE63F32, 0.82F, 520L, 28);
                com.arsenalgraft.client.chrono.CameraSpringShake.impulse(0.20F, 0.80F, 0.0F);
            }
            case ASSIMILATION_CEREMONY -> {
                if (mc.player != null && mc.player.getId() == packet.entityId()) {
                    com.arsenalgraft.client.chrono.AetherPhaseViewEffects.triggerAssimilationCeremony();
                    com.arsenalgraft.client.renderer.SurgeryVignetteRenderer.triggerAssimilation();
                    com.arsenalgraft.client.chrono.CameraSpringShake.impulse(1.80F, 0.90F, 1.40F);
                }
            }
            case AMPLIFIER_OVERHEAT ->
                    com.arsenalgraft.client.chrono.CameraSpringShake.impulse(1.10F, 0.55F, 0.80F);
            case CORE_EXPAND ->
                    com.arsenalgraft.client.chrono.CameraSpringShake.impulse(2.10F, 0.80F, 1.45F);
            case MANA_SHIELD_ABSORB -> {
                if (mc.level != null) {
                    net.minecraft.world.entity.Entity entity = mc.level.getEntity(packet.entityId());
                    if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
                        float ratio = com.arsenalgraft.integration.spell.ManaAccess.ratio(living);
                        ManaShieldLayer.onAbsorb(living.getUUID(), packet.amount(), ratio);
                    }
                }
            }
            case SKILL_CAST_MECH, SKILL_CAST_FLESH, SKILL_CAST_ARCANE, SKILL_CAST_PHASE, COUNTER_TRIGGER -> {
                ClientBodySignalTracker.record(packet.entityId(), packet.kind(), packet.amount());
                return;
            }
            default -> {}
        }
        com.arsenalgraft.client.renderer.CombatFeedbackRenderer.accept(packet.kind(), packet.amount());
    }

    /** 权威采掘结算 → 三路线短时过程反馈。 */
    public static void handleMiningManifest(com.arsenalgraft.network.MiningManifestPacket packet) {
        MiningManifestEffects.accept(packet);
    }

    public static void handleWorldVfx(com.arsenalgraft.network.WorldVfxPacket packet) {
        com.arsenalgraft.client.renderer.WorldVfxRenderer.accept(packet);
    }

    /** 魔能当前值 → HUD 缓存。 */
    public static void handleSyncArcaneEnergy(com.arsenalgraft.network.SyncArcaneEnergyPacket packet) {
        com.arsenalgraft.client.ArsenalHudRenderer.acceptArcaneEnergy(packet.current(), packet.max());
    }

    /** 以太相能量当前值 → HUD 缓存。 */
    public static void handleSyncAetherPhaseEnergy(com.arsenalgraft.network.SyncAetherPhaseEnergyPacket packet) {
        com.arsenalgraft.client.ArsenalHudRenderer.acceptAetherPhaseEnergy(packet.current(), packet.max());
    }

    /** 以太相时间场状态 → 客户端领域缓存。 */
    public static void handleSyncAetherPhaseField(com.arsenalgraft.network.SyncAetherPhaseFieldPacket packet) {
        com.arsenalgraft.client.chrono.AetherPhaseClientField.accept(packet);
    }

    /** 身体压力信号快照 → 更新客户端压力缓存,驱动身体特效。 */
    public static void handleSyncBodyPressure(com.arsenalgraft.network.SyncBodyPressurePacket packet) {
        com.arsenalgraft.client.ClientBodyPressureState.accept(packet);
    }

    public static void handleSyncWillWorld(com.arsenalgraft.network.SyncWillWorldPacket packet) {
        ClientWillWorldState.accept(packet);
    }
}
