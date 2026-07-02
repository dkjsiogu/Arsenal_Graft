package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MechanicalArmWeaponCache.WeaponSlotInfo;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.network.SyncModificationDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatIntelligenceController {
    private static final int MAIN_HAND_SLOT_INDEX = -1000;
    private static final String MAIN_HAND_MODIFICATION_ID = "player_mainhand";
    private static final int MIN_REQUEST_INTERVAL = 1;
    private static final int MAX_LINE_OF_SIGHT_CHECKS = 16;
    private static final float STORED_IMPACT_DAMAGE_MULTIPLIER = 1.5F;
    private static final float MAX_STORED_IMPACT_DAMAGE = 12.0F;
    private static final Map<UUID, Long> LAST_REQUEST_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ATTACK_DOWN_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, LockState> LOCK_STATES = new ConcurrentHashMap<>();

    private CombatIntelligenceController() {
    }

    public static void handlePrimaryAttack(ServerPlayer player, LivingEntity primaryTarget) {
        AutoAttackComponent autoAttack = findAutoAttackComponent(player);
        if (autoAttack == null || !autoAttack.isEnabled() || !autoAttack.isAuraEnabled()) {
            return;
        }

        processSmartAttack(
                player,
                autoAttack,
                primaryTarget.getId(),
                true,
                primaryTarget,
                false
        );
    }

    public static void handleRequest(ServerPlayer player, int preferredTargetId,
                                     boolean attackDown, boolean attackStarted, boolean release) {
        UUID playerId = player.getUUID();
        if (release) {
            cleanupPlayer(playerId);
            return;
        }

        boolean wasAttackDown = ATTACK_DOWN_STATES.getOrDefault(playerId, false);
        boolean serverAttackStarted = attackDown && !wasAttackDown;
        if (attackDown) {
            ATTACK_DOWN_STATES.put(playerId, true);
        } else {
            ATTACK_DOWN_STATES.remove(playerId);
        }

        AutoAttackComponent autoAttack = findAutoAttackComponent(player);
        if (autoAttack == null || !autoAttack.isEnabled() || !autoAttack.isAuraEnabled()) {
            return;
        }

        AutoAttackComponent.TriggerMode triggerMode = autoAttack.getTriggerMode();
        if (!shouldProcess(triggerMode, attackDown, serverAttackStarted)) {
            return;
        }

        boolean includeMainHand = !serverAttackStarted || triggerMode == AutoAttackComponent.TriggerMode.AUTO;
        processSmartAttack(player, autoAttack, preferredTargetId, attackDown, null, includeMainHand);
    }

    private static void processSmartAttack(ServerPlayer player, AutoAttackComponent autoAttack, int preferredTargetId,
                                           boolean attackDown, @Nullable LivingEntity primaryTarget,
                                           boolean includeMainHand) {
        UUID playerId = player.getUUID();
        int signalPreferredTargetId = PlayerBodySignalRuntime.preferredTargetId(player, preferredTargetId);
        PlayerBodySignalRuntime.refreshInstalledLoad(player);

        long currentTick = player.level().getGameTime();
        int minInterval = Math.max(MIN_REQUEST_INTERVAL, autoAttack.getAuraScanInterval());
        Long lastTick = LAST_REQUEST_TICK.get(playerId);
        if (lastTick != null && currentTick - lastTick < minInterval) {
            return;
        }
        LAST_REQUEST_TICK.put(playerId, currentTick);

        List<WeaponSlotInfo> readyWeapons = getReadyWeapons(player, autoAttack, currentTick, includeMainHand);
        if (readyWeapons.isEmpty()) {
            return;
        }

        if (autoAttack.getTargetMode() == AutoAttackComponent.TargetMode.LOCK) {
            LivingEntity target = resolveLockTarget(player, autoAttack, signalPreferredTargetId, attackDown);
            if (target != null) {
                PlayerBodySignalRuntime.recordAttackRequest(player, target, readyWeapons.size());
                AttackExecutionResult result = executeAssignments(player, autoAttack,
                        List.of(new AttackAssignment(target, readyWeapons)), currentTick);
                double storedImpact = PlayerBodySignalRuntime.recordSecondaryAttack(player, target,
                        result.attackCount(), result.canConsumeStoredImpact());
                applyStoredImpactDamage(player, result.firstTarget(), storedImpact);
                PlayerBodySignalRuntime.logSnapshot(player, "combat_intelligence_lock");
            }
            return;
        }

        List<LivingEntity> targets = findTargetsAroundPlayer(player, autoAttack, signalPreferredTargetId);
        if (targets.isEmpty()) {
            return;
        }

        Map<LivingEntity, List<WeaponSlotInfo>> assignments = new HashMap<>();
        int targetOffset = primaryTarget != null && primaryTarget.isAlive() && targets.size() > 1 ? 1 : 0;
        for (int i = 0; i < readyWeapons.size(); i++) {
            LivingEntity target = targets.get((i + targetOffset) % targets.size());
            assignments.computeIfAbsent(target, unused -> new ArrayList<>()).add(readyWeapons.get(i));
        }

        List<AttackAssignment> attackAssignments = assignments.entrySet().stream()
                .map(entry -> new AttackAssignment(entry.getKey(), entry.getValue()))
                .toList();
        for (AttackAssignment assignment : attackAssignments) {
            PlayerBodySignalRuntime.recordAttackRequest(player, assignment.target(), assignment.weapons().size());
        }
        AttackExecutionResult result = executeAssignments(player, autoAttack, attackAssignments, currentTick);
        LivingEntity signalTarget = result.firstTarget() != null ? result.firstTarget() : attackAssignments.getFirst().target();
        double storedImpact = PlayerBodySignalRuntime.recordSecondaryAttack(player, signalTarget,
                result.attackCount(), result.canConsumeStoredImpact());
        applyStoredImpactDamage(player, result.firstTarget(), storedImpact);
        PlayerBodySignalRuntime.logSnapshot(player, "combat_intelligence_aoe");
    }

    public static boolean hasActiveAutoAttack(ServerPlayer player) {
        AutoAttackComponent autoAttack = findAutoAttackComponent(player);
        return autoAttack != null && autoAttack.isEnabled() && autoAttack.isAuraEnabled();
    }

    public static void cycleMode(ServerPlayer player, boolean triggerMode) {
        AutoAttackComponent autoAttack = findAutoAttackComponent(player);
        if (autoAttack == null || !autoAttack.isEnabled()) {
            return;
        }

        if (triggerMode) {
            autoAttack.cycleTriggerMode();
            player.displayClientMessage(Component.translatable(
                    "message.arsenalgraft.combat_trigger_mode",
                    autoAttack.getTriggerMode().name()
            ), true);
        } else {
            autoAttack.cycleTargetMode();
            LOCK_STATES.remove(player.getUUID());
            player.displayClientMessage(Component.translatable(
                    "message.arsenalgraft.combat_target_mode",
                    autoAttack.getTargetMode().name()
            ), true);
        }

        PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
    }

    public static void cleanupPlayer(UUID playerId) {
        LAST_REQUEST_TICK.remove(playerId);
        ATTACK_DOWN_STATES.remove(playerId);
        LOCK_STATES.remove(playerId);
    }

    @Nullable
    public static AutoAttackComponent findAutoAttackComponent(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }

            for (var component : mod.getComponents().values()) {
                if (component instanceof AutoAttackComponent autoAttack && autoAttack.isActive()) {
                    return autoAttack;
                }
            }
        }
        return null;
    }

    private static boolean shouldProcess(AutoAttackComponent.TriggerMode triggerMode,
                                         boolean attackDown, boolean attackStarted) {
        return switch (triggerMode) {
            case LEFT_CLICK -> attackStarted;
            case HOLD -> attackDown;
            case AUTO -> true;
        };
    }

    private static List<WeaponSlotInfo> getReadyWeapons(ServerPlayer player, AutoAttackComponent autoAttack,
                                                        long currentTick, boolean includeMainHand) {
        List<WeaponSlotInfo> weapons = new ArrayList<>();
        ItemStack mainHand = player.getMainHandItem();
        if (includeMainHand
                && WeaponUtils.isWeapon(mainHand)
                && player.getAttackStrengthScale(0.5F) >= autoAttack.getMinCooldownPercent()) {
            weapons.add(new WeaponSlotInfo(
                    mainHand,
                    MAIN_HAND_SLOT_INDEX,
                    MAIN_HAND_MODIFICATION_ID,
                    GripType.WEAPON_ACTIVE
            ));
        }
        weapons.addAll(MechanicalArmWeaponCache.getWeapons(player));

        if (!autoAttack.isMultiWeaponEnabled() && weapons.size() > 1) {
            weapons = List.of(weapons.getFirst());
        }

        WeaponCooldownManager cooldownManager = WeaponCooldownManager.getForPlayer(player.getUUID());
        List<WeaponSlotInfo> ready = new ArrayList<>();
        for (WeaponSlotInfo weapon : weapons) {
            if (weapon.weapon().isEmpty()) {
                continue;
            }
            if (isMainHandWeapon(weapon)) {
                ready.add(weapon);
                continue;
            }
            String slotId = MultiWeaponAttackHandler.cooldownSlotId(weapon);
            float progress = cooldownManager.getCooldownProgress(slotId, currentTick);
            if (progress >= autoAttack.getMinCooldownPercent()) {
                ready.add(weapon);
            }
        }
        return ready;
    }

    private static boolean isMainHandWeapon(WeaponSlotInfo weaponInfo) {
        return weaponInfo.slotIndex() == MAIN_HAND_SLOT_INDEX
                && MAIN_HAND_MODIFICATION_ID.equals(weaponInfo.modificationId());
    }

    @Nullable
    private static LivingEntity resolveLockTarget(ServerPlayer player, AutoAttackComponent autoAttack,
                                                  int preferredTargetId, boolean attackDown) {
        if (!attackDown) {
            return findLockCandidate(player, autoAttack, preferredTargetId);
        }

        LockState state = LOCK_STATES.computeIfAbsent(player.getUUID(), unused -> new LockState());
        if (!state.acquired) {
            LivingEntity acquired = findLockCandidate(player, autoAttack, preferredTargetId);
            state.acquired = true;
            state.targetId = acquired != null ? acquired.getId() : -1;
            return acquired;
        }

        if (state.targetId < 0) {
            return null;
        }

        Entity entity = player.serverLevel().getEntity(state.targetId);
        if (entity instanceof LivingEntity locked && locked.isAlive()) {
            return locked;
        }

        state.targetId = -1;
        return null;
    }

    @Nullable
    private static LivingEntity findLockCandidate(ServerPlayer player, AutoAttackComponent autoAttack,
                                                  int preferredTargetId) {
        double range = Math.max(1.0, autoAttack.getMaxTargetDistance());
        Entity preferred = preferredTargetId >= 0 ? player.serverLevel().getEntity(preferredTargetId) : null;
        if (preferred instanceof LivingEntity living
                && isValidTarget(player, living, autoAttack, range, true)) {
            return living;
        }

        return findTargetsAroundPlayer(player, autoAttack, preferredTargetId).stream()
                .min(Comparator.comparingDouble(target -> crosshairScore(player, target)))
                .orElse(null);
    }

    private static List<LivingEntity> findTargetsAroundPlayer(ServerPlayer player, AutoAttackComponent autoAttack,
                                                              int preferredTargetId) {
        double range = Math.max(1.0, autoAttack.getMaxTargetDistance());
        AABB searchBox = player.getBoundingBox().inflate(range);
        List<LivingEntity> entities = player.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                entity -> isValidTarget(player, entity, autoAttack, range, false)
        );

        return entities.stream()
                .sorted(Comparator.comparingDouble(target -> targetScore(player, target, preferredTargetId)))
                .limit(MAX_LINE_OF_SIGHT_CHECKS)
                .filter(player::hasLineOfSight)
                .toList();
    }

    private static boolean isValidTarget(ServerPlayer player, LivingEntity target,
                                         AutoAttackComponent autoAttack, double range,
                                         boolean requireLineOfSight) {
        if (target == player || !target.isAlive() || target.isSpectator() || !target.isPickable()) {
            return false;
        }
        if (target.isAlliedTo(player) || target.isPassengerOfSameVehicle(player)) {
            return false;
        }
        if (player.distanceToSqr(target) > range * range) {
            return false;
        }
        if (requireLineOfSight && !player.hasLineOfSight(target)) {
            return false;
        }

        if (target instanceof Player targetPlayer) {
            return autoAttack.canTargetPlayers()
                    && !targetPlayer.isCreative()
                    && !targetPlayer.isSpectator()
                    && player.canHarmPlayer(targetPlayer);
        }

        if (target instanceof Enemy) {
            return true;
        }

        if (target instanceof Mob mob && mob.getTarget() == player) {
            return true;
        }

        return autoAttack.canTargetNeutralMobs();
    }

    private static double targetScore(ServerPlayer player, LivingEntity target, int preferredTargetId) {
        double score = player.distanceToSqr(target);
        if (target.getId() == preferredTargetId) {
            score -= 64.0;
        }
        if (target == player.getLastHurtMob()) {
            score -= 16.0;
        }
        if (target.getLastHurtByMob() == player) {
            score -= 8.0;
        }
        if (target instanceof Enemy) {
            score -= 4.0;
        }
        return score;
    }

    private static double crosshairScore(ServerPlayer player, LivingEntity target) {
        Vec3 eyes = player.getEyePosition(1.0F);
        Vec3 view = player.getViewVector(1.0F).normalize();
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(eyes);
        double distance = Math.max(0.001, toTarget.length());
        double alignment = view.dot(toTarget.scale(1.0 / distance));
        if (alignment <= 0.0) {
            return Double.MAX_VALUE;
        }
        return (1.0 - alignment) * 1024.0 + distance * 0.05;
    }

    private static AttackExecutionResult executeAssignments(ServerPlayer player, AutoAttackComponent autoAttack,
                                                            List<AttackAssignment> assignments, long currentTick) {
        WeaponCooldownManager cooldownManager = WeaponCooldownManager.getForPlayer(player.getUUID());
        Map<LivingEntity, List<WeaponSlotInfo>> attacked = new HashMap<>();

        MultiWeaponAttackHandler.runSecondaryAttack(player, () -> {
            for (AttackAssignment assignment : assignments) {
                LivingEntity target = assignment.target();
                if (!target.isAlive()) {
                    continue;
                }

                try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow damageWindow =
                             VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
                    for (WeaponSlotInfo weaponInfo : assignment.weapons()) {
                        ItemStack weapon = weaponInfo.weapon();
                        if (weapon.isEmpty() || !target.isAlive()) {
                            continue;
                        }

                        if (isMainHandWeapon(weaponInfo)) {
                            try {
                                damageWindow.openHit();
                                player.attack(target);
                                player.swing(InteractionHand.MAIN_HAND, true);
                                damageWindow.captureHitResult();
                                if (damageWindow.didHit()) {
                                    attacked.computeIfAbsent(target, unused -> new ArrayList<>()).add(weaponInfo);
                                }
                            } catch (Exception e) {
                                ArsenalGraft.LOGGER.warn("Combat chip main-hand attack failed for {}",
                                        weapon.getHoverName().getString(), e);
                            }
                            continue;
                        }

                        String slotId = MultiWeaponAttackHandler.cooldownSlotId(weaponInfo);
                        float cooldownProgress = cooldownManager.getCooldownProgress(slotId, currentTick);
                        if (cooldownProgress < autoAttack.getMinCooldownPercent()) {
                            continue;
                        }

                        try {
                            boolean didAttack = VanillaSecondaryAttackExecutor.attack(
                                    player,
                                    target,
                                    weapon,
                                    cooldownProgress,
                                    damageWindow
                            );
                            if (didAttack) {
                                int cooldownTicks = MultiWeaponAttackHandler.getWeaponCooldownTicks(player, weapon);
                                cooldownManager.useWeaponWithTicks(slotId, cooldownTicks, currentTick);
                                attacked.computeIfAbsent(target, unused -> new ArrayList<>()).add(weaponInfo);
                            }
                        } catch (Exception e) {
                            ArsenalGraft.LOGGER.warn("Combat chip attack failed for {}",
                                    weapon.getHoverName().getString(), e);
                        }
                    }
                }
            }
        });

        for (Map.Entry<LivingEntity, List<WeaponSlotInfo>> entry : attacked.entrySet()) {
            List<Integer> slots = entry.getValue().stream()
                    .map(WeaponSlotInfo::slotIndex)
                    .toList();
            MultiWeaponAttackHandler.sendWeaponSwingPacket(player, entry.getKey(), slots, entry.getValue());
        }
        int attackCount = attacked.values().stream().mapToInt(List::size).sum();
        boolean mechanicalAttack = attacked.values().stream()
                .flatMap(List::stream)
                .anyMatch(info -> MultiWeaponAttackHandler.isMechanicalArmSwingSlot(info.slotIndex()));
        LivingEntity firstTarget = attacked.keySet().stream()
                .filter(LivingEntity::isAlive)
                .findFirst()
                .orElse(null);
        return new AttackExecutionResult(attackCount, mechanicalAttack, firstTarget);
    }

    private static void applyStoredImpactDamage(ServerPlayer player, @Nullable LivingEntity target,
                                                double storedImpact) {
        if (target == null || !target.isAlive() || storedImpact <= 0.0) {
            return;
        }
        float bonusDamage = (float) Math.min(MAX_STORED_IMPACT_DAMAGE,
                storedImpact * STORED_IMPACT_DAMAGE_MULTIPLIER);
        MultiWeaponAttackHandler.runSecondaryAttack(player, () -> {
            try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow damageWindow =
                         VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
                damageWindow.openHit();
                target.hurt(player.damageSources().playerAttack(player), bonusDamage);
                damageWindow.captureHitResult();
            }
        });
    }

    private record AttackAssignment(LivingEntity target, List<WeaponSlotInfo> weapons) {
    }

    private record AttackExecutionResult(int attackCount, boolean mechanicalAttack,
                                         @Nullable LivingEntity firstTarget) {
        private boolean canConsumeStoredImpact() {
            return mechanicalAttack && firstTarget != null;
        }
    }

    private static final class LockState {
        private boolean acquired;
        private int targetId = -1;
    }
}
