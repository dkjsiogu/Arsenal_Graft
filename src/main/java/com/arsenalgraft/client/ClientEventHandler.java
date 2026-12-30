package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.MechanicalArmDebugScreen;
import com.arsenalgraft.client.gui.SurgicalTableProximityCache;
import com.arsenalgraft.client.renderer.CombatFeedbackRenderer;
import com.arsenalgraft.client.guidance.ArsenalGuidance;
import com.arsenalgraft.client.rift.ClientRiftRitualState;
import com.arsenalgraft.client.rift.RiftRitualSoundscape;
import com.arsenalgraft.client.renderer.MechanicalArmDebug;
import com.arsenalgraft.client.ArcaneMovementVfx;
import com.arsenalgraft.client.renderer.MechanicalArmInertia;
import com.arsenalgraft.client.renderer.MechanicalArmLayer;
import com.arsenalgraft.client.renderer.MechanicalArmAnimationManager;
import com.arsenalgraft.client.renderer.ManaShieldLayer;
import com.arsenalgraft.client.renderer.VoidAspectBookInertia;
import com.arsenalgraft.client.renderer.VoidAspectLayer;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.network.CastVoidAspectSpellPacket;
import com.arsenalgraft.network.ChangeVoidAspectSpellPacket;
import com.arsenalgraft.network.AutoAttackPacket;
import com.arsenalgraft.network.CombatModePacket;
import com.arsenalgraft.network.MagicTargetingPacket;
import com.arsenalgraft.rift.RiftDebugPreviewState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public class ClientEventHandler {

    private static AutoAttackComponent cachedAutoAttack = null;
    private static MagicTargetingComponent cachedMagicTargeting = null;
    private static long lastAutoAttackCacheUpdate = 0;
    private static long lastMagicTargetingCacheUpdate = 0;
    private static long lastAutoAttackPacketTick = -1;
    private static long lastMagicTargetingPacketTick = -1;
    private static boolean lastAttackDown = false;
    private static boolean lastCastDown = false;
    /** 每 tick 复用的在场玩家 id 集合(P7:避免逐 tick new HashSet)。仅客户端 tick 线程使用。 */
    private static final Set<Integer> ACTIVE_PLAYER_IDS = new HashSet<>();
    private static final Set<java.util.UUID> ACTIVE_PLAYER_UUIDS = new HashSet<>();

    private static boolean isWatchClient() {
        String watchServer = System.getProperty("arsenalgraft.watchServer");
        return watchServer != null && !watchServer.isBlank();
    }

    static void invalidateLocalCaches() {
        cachedAutoAttack = null;
        cachedMagicTargeting = null;
        lastAutoAttackCacheUpdate = 0;
        lastMagicTargetingCacheUpdate = 0;
        lastAutoAttackPacketTick = -1;
        lastMagicTargetingPacketTick = -1;
        ArsenalHudRenderer.invalidateModifications();
        SpellBridge.invalidateCaches();
        VoidAspectTargetingState.clear();
        ClientRiftRitualState.clear();
        RiftRitualSoundscape.reset();
        VoidAspectLayer.invalidateCache();
        MechanicalArmInertia.clearAll();
        MechanicalArmAnimationManager.clearAll();
        MechanicalArmLayer.clearWeaponListCache();
        ManaShieldLayer.clear();
    }

    /** 客户端仅对已同步且尚未抢修的真实外勤营地压力板取消挥手，避免机械遗迹装饰板假响应。 */
    @SubscribeEvent
    public static void onRightClickOutpostPlateClient(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide
                || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || event.getEntity().isSpectator()
                || !event.getLevel().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            return;
        }
        if (!event.getLevel().getBlockState(event.getPos())
                .is(net.minecraft.world.level.block.Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)
                || !event.getItemStack().is(ArsenalGraft.GRAFT.get())) {
            return;
        }
        net.minecraft.core.BlockPos outpost = com.arsenalgraft.client.rift.ClientConquestState.fieldOutpostPos();
        if (outpost != null
                && !com.arsenalgraft.client.rift.ClientConquestState.fieldOutpostTableRepaired()
                && event.getPos().equals(outpost.offset(0, 1, -3))) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearLevelCaches();
        SandboxClientCache.clear();
        ClientWillWorldState.reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) clearLevelCaches();
    }

    private static void clearLevelCaches() {
        ArrowGripClient.clear();
        ClientBodyPressureState.clearAll();
        ClientBodySignalTracker.clear();
        CombatFeedbackRenderer.clear();
        SurgicalTableProximityCache.clear();
        com.arsenalgraft.client.renderer.WorldVfxRenderer.clear();
        com.arsenalgraft.client.renderer.ArcaneWingsLayer.clearStates();
        com.arsenalgraft.client.renderer.ArcaneSpellRenderer.clearShakeCache();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            ArrowGripClient.clear();
            invalidateLocalCaches();
            com.arsenalgraft.client.rift.ClientConquestState.clear();
            ClientRealmState.clear();
            // 远程玩家改造快照随会话失效;不能放进 invalidateLocalCaches,
            // 那条路径在每次收到自己的同步包时也会走,会误清其他玩家的数据。
            RemotePlayerModifications.clear();
            // 武器缓存是双端共用静态表,单机断线=集成服也在停,清空无损。
            MechanicalArmWeaponCache.invalidateAll();
            RiftDebugPreviewState.clear();
            VoidAspectBookInertia.clear();
            ArsenalGuidance.resetSession();
            com.arsenalgraft.client.guidance.GuidedObjectives.resetSession();
            return;
        }

        // 无头观战端强制隐藏 HUD：F1 在 Xvfb 下不可靠，直接每 tick 锁定 hideGui。
        if (isWatchClient()) {
            mc.options.hideGui = true;
        }

        MechanicalArmAnimationManager.updateTick(mc.level.getGameTime());
        com.arsenalgraft.magic.ActiveSkills.tickClientCooldowns();
        MechanicalArmAnimationManager.tick();
        // 推进每个玩家的机械臂运动惯性(随玩家加速度被甩、阻尼回稳)。
        ACTIVE_PLAYER_IDS.clear();
        ACTIVE_PLAYER_UUIDS.clear();
        for (AbstractClientPlayer levelPlayer : mc.level.players()) {
            ACTIVE_PLAYER_IDS.add(levelPlayer.getId());
            ACTIVE_PLAYER_UUIDS.add(levelPlayer.getUUID());
            MechanicalArmInertia.tick(levelPlayer);
            VoidAspectBookInertia.tick(levelPlayer);
        }
        MechanicalArmInertia.retainOnly(ACTIVE_PLAYER_IDS);
        VoidAspectBookInertia.retainOnly(ACTIVE_PLAYER_IDS);
        MechanicalArmLayer.retainWeaponLists(ACTIVE_PLAYER_IDS);
        ClientBodyPressureState.retainOnly(ACTIVE_PLAYER_IDS);
        RemotePlayerModifications.retain(ACTIVE_PLAYER_UUIDS);
        // 驱逐退出视野后不再被读取的武器缓存条目(服务端靠登出/重生钩子清理)。
        com.arsenalgraft.combat.MechanicalArmWeaponCache.prune(mc.level.getGameTime());
        ArcaneMovementVfx.tick(mc.player);
        ArsenalGuidance.tick(mc.player);
        com.arsenalgraft.client.guidance.GuidedObjectives.tick(mc.player);
        RiftRitualSoundscape.tick(mc);
        CombatFeedbackRenderer.tick();
        ArrowGripClient.tick(mc);
        ManaShieldLayer.tick();
        for (var art : com.arsenalgraft.magic.ArcaneArts.entries(mc.player)) art.art().tick(mc.player);
        for (var skill : com.arsenalgraft.magic.ActiveSkills.entries(mc.player)) {
            if (skill.activeSkill() != null) skill.activeSkill().tick(mc.player);
        }

        if (mc.screen != null) {
            handleAttackReleaseOnly(mc);
            handleMagicTargetingReleaseOnly(mc);
            return;
        }

        if (ArsenalKeyBindings.OPEN_MODIFICATIONS.consumeClick()) {
            ArsenalTerminalScreen.open();
            ArsenalGuidance.trigger(ArsenalGuidance.TERMINAL_OPENED);
        }

        if (ArsenalKeyBindings.ACTIVE_SKILL_WHEEL.consumeClick()) {
            PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
            lastCastDown = false;
            mc.setScreen(new com.arsenalgraft.client.gui.ActiveSkillWheelScreen());
            return;
        }

        boolean slot0Clicked = ArsenalKeyBindings.CAST_VOID_ASPECT.consumeClick();
        boolean slot1Clicked = ArsenalKeyBindings.CAST_VOID_ASPECT_ALT.consumeClick();
        if (slot0Clicked && mc.player.isShiftKeyDown()) {
            PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
            lastCastDown = false;
            mc.setScreen(new com.arsenalgraft.client.gui.ArcaneArtsScreen());
            return;
        }
        boolean magicTargetingHandled = handleMagicTargeting(mc, mc.player, slot0Clicked);
        if (slot0Clicked && !magicTargetingHandled) {
            PacketDistributor.sendToServer(new CastVoidAspectSpellPacket());
        }
        if (slot1Clicked) {
            PacketDistributor.sendToServer(new com.arsenalgraft.network.ArcaneCommandPacket(
                    com.arsenalgraft.network.ArcaneCommandPacket.Action.CAST_SLOT, "1"));
        }
        if (ArsenalKeyBindings.ACTIVE_SKILL_SLOT_3.consumeClick()) {
            PacketDistributor.sendToServer(new com.arsenalgraft.network.ArcaneCommandPacket(
                    com.arsenalgraft.network.ArcaneCommandPacket.Action.CAST_SLOT, "2"));
        }
        if (ArsenalKeyBindings.ACTIVE_SKILL_SLOT_4.consumeClick()) {
            PacketDistributor.sendToServer(new com.arsenalgraft.network.ArcaneCommandPacket(
                    com.arsenalgraft.network.ArcaneCommandPacket.Action.CAST_SLOT, "3"));
        }

        if (ArsenalKeyBindings.VOID_ASPECT_PREVIOUS.consumeClick()) {
            PacketDistributor.sendToServer(new ChangeVoidAspectSpellPacket(-1, mc.player.isShiftKeyDown()));
        }

        if (ArsenalKeyBindings.VOID_ASPECT_NEXT.consumeClick()) {
            PacketDistributor.sendToServer(new ChangeVoidAspectSpellPacket(1, mc.player.isShiftKeyDown()));
        }

        if (ArsenalKeyBindings.TARGET_SCOPE.consumeClick()) {
            PacketDistributor.sendToServer(new CombatModePacket(CombatModePacket.Change.SCOPE));
            lastAutoAttackCacheUpdate = 0;
        }

        if (ArsenalKeyBindings.COMBAT_MODE.consumeClick()) {
            PacketDistributor.sendToServer(new CombatModePacket(mc.player.isShiftKeyDown()
                    ? CombatModePacket.Change.TRIGGER_MODE : CombatModePacket.Change.TARGET_MODE));
            lastAutoAttackCacheUpdate = 0;
        }

        if (!net.neoforged.fml.loading.FMLEnvironment.production
                && ArsenalKeyBindings.MECHANICAL_ARM_DEBUG.consumeClick()) {
            MechanicalArmDebugScreen.open();
        }

        handleAutoAttack(mc, mc.player);
    }

    private static void handleAutoAttack(Minecraft mc, LocalPlayer player) {
        boolean attackDown = mc.options.keyAttack.isDown();
        boolean attackStarted = attackDown && !lastAttackDown;
        boolean attackReleased = !attackDown && lastAttackDown;
        lastAttackDown = attackDown;

        if (attackReleased) {
            PacketDistributor.sendToServer(AutoAttackPacket.createRelease());
        }

        AutoAttackComponent autoAttack = getAutoAttackComponent(player);
        boolean rangedWeapon = com.arsenalgraft.combat.RangedWeaponRuntime.hasWeapon(player);
        if (autoAttack == null || !autoAttack.isEnabled()) {
            if (rangedWeapon && attackDown && (attackStarted || player.tickCount % 4 == 0)) {
                PacketDistributor.sendToServer(AutoAttackPacket.create(pickAimTarget(player, 64), true, attackStarted, false));
            }
            return;
        }

        int targetEntityId = getCrosshairTargetId(mc);
        long currentTick = player.level().getGameTime();
        boolean shouldSend = autoAttack.shouldSendClientRequest(
                attackDown,
                attackStarted,
                currentTick,
                lastAutoAttackPacketTick
        );

        boolean miningWithWideScope = autoAttack.getTriggerMode() != AutoAttackComponent.TriggerMode.AUTO
                && autoAttack.getTargetScope() != com.arsenalgraft.api.TargetScope.HOSTILE
                && mc.gameMode != null && mc.gameMode.isDestroying();
        if (!miningWithWideScope && (shouldSend || rangedWeapon && attackDown && player.tickCount % 4 == 0)) {
            if (autoAttack.getTriggerMode() == AutoAttackComponent.TriggerMode.AUTO) {
                lastAutoAttackPacketTick = currentTick;
            }
            PacketDistributor.sendToServer(AutoAttackPacket.create(
                    targetEntityId,
                    attackDown,
                    attackStarted,
                    false
            ));
        }
    }

    private static boolean handleMagicTargeting(Minecraft mc, LocalPlayer player, boolean castClicked) {
        boolean castDown = castClicked
                || ArsenalKeyBindings.CAST_VOID_ASPECT.isDown()
                || ArsenalKeyBindings.CAST_VOID_ASPECT_ALT.isDown();
        boolean castStarted = castDown && !lastCastDown;
        boolean castReleased = !castDown && lastCastDown;
        lastCastDown = castDown;

        if (castReleased) {
            PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
        }

        MagicTargetingComponent targeting = getMagicTargetingComponent(player);
        if (targeting == null || !targeting.isEnabled() || com.arsenalgraft.magic.ArcaneArts.nativeSelected(player)) {
            return false;
        }

        int targetEntityId = pickAimTarget(player, targeting.getMaxTargetDistance());
        long currentTick = player.level().getGameTime();
        boolean shouldSend = targeting.shouldSendClientRequest(
                castDown,
                castStarted,
                currentTick,
                lastMagicTargetingPacketTick
        );

        if (shouldSend) {
            lastMagicTargetingPacketTick = currentTick;
            PacketDistributor.sendToServer(MagicTargetingPacket.create(
                    targetEntityId,
                    castDown,
                    castStarted,
                    false
            ));
        }
        return true;
    }

    private static void handleAttackReleaseOnly(Minecraft mc) {
        boolean attackDown = mc.options.keyAttack.isDown();
        if (!attackDown && lastAttackDown) {
            PacketDistributor.sendToServer(AutoAttackPacket.createRelease());
        }
        lastAttackDown = attackDown;
    }

    private static void handleMagicTargetingReleaseOnly(Minecraft mc) {
        boolean castDown = ArsenalKeyBindings.CAST_VOID_ASPECT.isDown();
        if (!castDown && lastCastDown) {
            PacketDistributor.sendToServer(MagicTargetingPacket.createRelease());
        }
        lastCastDown = castDown;
    }

    private static int getCrosshairTargetId(Minecraft mc) {
        HitResult hitResult = mc.hitResult;
        if (hitResult != null && hitResult.getType() == HitResult.Type.ENTITY) {
            Entity target = ((EntityHitResult) hitResult).getEntity();
            if (target instanceof LivingEntity living && living.isAlive()) {
                return target.getId();
            }
        }
        return -1;
    }

    /**
     * 沿玩家视线在 maxRange 内拾取瞄准的生物目标(带容差),用于魔法自动索敌。
     * 取代 mc.hitResult(仅交互距离约 3 格)——让最大索敌距离内的远敌也能被准星锁定。
     * 仅做实体拾取、不判方块遮挡;遮挡由服务端软 LOS 兜底。
     */
    private static int pickAimTarget(LocalPlayer player, double maxRange) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 reach = player.getViewVector(1.0F).normalize().scale(maxRange);
        Vec3 end = eye.add(reach);
        AABB searchBox = player.getBoundingBox().expandTowards(reach).inflate(1.0);
        double bestSqr = maxRange * maxRange;
        Entity best = null;
        for (Entity entity : player.level().getEntities(player, searchBox,
                e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator())) {
            AABB box = entity.getBoundingBox().inflate(0.35);
            if (box.contains(eye)) {
                return entity.getId();
            }
            Optional<Vec3> clip = box.clip(eye, end);
            if (clip.isPresent()) {
                double distSqr = eye.distanceToSqr(clip.get());
                if (distSqr < bestSqr) {
                    bestSqr = distSqr;
                    best = entity;
                }
            }
        }
        return best != null ? best.getId() : -1;
    }

    private static AutoAttackComponent getAutoAttackComponent(LocalPlayer player) {
        long now = System.currentTimeMillis();
        if (now - lastAutoAttackCacheUpdate > 500) {
            cachedAutoAttack = null;

            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            for (InstalledModification mod : data.getAllModifications()) {
                if (!mod.isActive()) {
                    continue;
                }

                for (var component : mod.getComponents().values()) {
                    if (component instanceof AutoAttackComponent autoAttackComp && autoAttackComp.isActive()) {
                        cachedAutoAttack = autoAttackComp;
                        break;
                    }
                }
                if (cachedAutoAttack != null) {
                    break;
                }
            }

            lastAutoAttackCacheUpdate = now;
        }

        return cachedAutoAttack;
    }

    private static MagicTargetingComponent getMagicTargetingComponent(LocalPlayer player) {
        long now = System.currentTimeMillis();
        if (now - lastMagicTargetingCacheUpdate > 500) {
            cachedMagicTargeting = null;

            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            for (InstalledModification mod : data.getAllModifications()) {
                if (!mod.isActive()) {
                    continue;
                }

                for (var component : mod.getComponents().values()) {
                    if (component instanceof MagicTargetingComponent targeting && targeting.isActive()) {
                        cachedMagicTargeting = targeting;
                        break;
                    }
                }
                if (cachedMagicTargeting != null) {
                    break;
                }
            }

            lastMagicTargetingCacheUpdate = now;
        }

        return cachedMagicTargeting;
    }

    public static VoidAspectComponent getVoidAspectComponent(LocalPlayer player) {
        return VoidAspectAccess.findFirst(player).map(VoidAspectAccess.Instance::aspect).orElse(null);
    }
}
