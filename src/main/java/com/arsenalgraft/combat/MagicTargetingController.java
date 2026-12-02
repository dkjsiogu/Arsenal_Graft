package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TargetMode;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyCastEvents;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import com.arsenalgraft.network.SyncVoidAspectTargetsPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 服务端魔法目标演算：为虚相施法提供锁定、AOE 分配和朝向。 */
public final class MagicTargetingController {
    private static final int MIN_REQUEST_INTERVAL = 1;
    private static final int TARGET_STATE_TICKS = 30;
    private static final Map<UUID, Long> LAST_REQUEST_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> CAST_DOWN_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, LockState> LOCK_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_SUCCESSFUL_CAST_COUNTS = new ConcurrentHashMap<>();

    private MagicTargetingController() {
    }

    public static void handleRequest(ServerPlayer player, int preferredTargetId,
                                     boolean castDown, boolean castStarted, boolean release) {
        UUID playerId = player.getUUID();
        if (release) {
            CAST_DOWN_STATES.remove(playerId);
            LOCK_STATES.remove(playerId);
            LAST_REQUEST_TICK.remove(playerId);
            LAST_SUCCESSFUL_CAST_COUNTS.remove(playerId);
            PlayerBodySignalRuntime.clearTargeting(player);
            syncTargets(player, List.of(), player.level().getGameTime());
            return;
        }

        boolean wasCastDown = CAST_DOWN_STATES.getOrDefault(playerId, false);
        boolean serverCastStarted = castDown && !wasCastDown;
        if (castDown) {
            CAST_DOWN_STATES.put(playerId, true);
        } else {
            CAST_DOWN_STATES.remove(playerId);
            // 松键即弃锁,下次按下从准星重新取目标。
            LOCK_STATES.remove(playerId);
            return;
        }

        MagicTargetingComponent component = findMagicTargetingComponent(player);
        if (component == null || !component.isEnabled()) {
            return;
        }

        long currentTick = player.level().getGameTime();
        int minInterval = Math.max(MIN_REQUEST_INTERVAL, component.getScanInterval());
        Long lastTick = LAST_REQUEST_TICK.get(playerId);
        // 节流对"新按下"不豁免:客户端交替发 castDown=true/false 会让每个包都算新按下,
        // 每包一次完整目标演算(AABB 扫描 + 射线采样)可白嫖服务器 CPU。战斗芯片侧同规则。
        if (lastTick != null && currentTick - lastTick < minInterval) {
            return;
        }
        LAST_REQUEST_TICK.put(playerId, currentTick);

        int castCount = processTargeting(player, component, preferredTargetId, castDown);
        if (castCount > 0) {
            LAST_SUCCESSFUL_CAST_COUNTS.put(playerId, castCount);
            ArsenalGraft.LOGGER.debug("[magicTargeting] {} released {} Void Aspect channel(s) in {} mode",
                    player.getGameProfile().getName(), castCount, component.getTargetMode());
        } else if (serverCastStarted) {
            LAST_SUCCESSFUL_CAST_COUNTS.remove(playerId);
        }
    }

    public static void cycleMode(ServerPlayer player) {
        MagicTargetingComponent component = findMagicTargetingComponent(player);
        if (component == null || !component.isEnabled()) {
            return;
        }
        component.cycleTargetMode();
        LOCK_STATES.remove(player.getUUID());
        player.displayClientMessage(Component.translatable(
                "message.arsenalgraft.magic_target_mode",
                Component.translatable("targeting.arsenalgraft.mode."
                        + component.getTargetMode().name().toLowerCase(java.util.Locale.ROOT))
        ), true);
        com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "魔法索敌模式切换");
    }

    public static void cleanupPlayer(UUID playerId) {
        LAST_REQUEST_TICK.remove(playerId);
        CAST_DOWN_STATES.remove(playerId);
        LOCK_STATES.remove(playerId);
        LAST_SUCCESSFUL_CAST_COUNTS.remove(playerId);
    }

    public static int lastSuccessfulCastCount(UUID playerId) {
        return LAST_SUCCESSFUL_CAST_COUNTS.getOrDefault(playerId, 0);
    }

    @Nullable
    public static MagicTargetingComponent findMagicTargetingComponent(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof MagicTargetingComponent targeting && targeting.isActive()) {
                    return targeting;
                }
            }
        }
        return null;
    }

    private static int processTargeting(ServerPlayer player, MagicTargetingComponent component,
                                        int preferredTargetId, boolean castDown) {
        PlayerBodySignalRuntime.refreshInstalledLoad(player);
        VoidAspectAccess.Instance instance = VoidAspectAccess.findFirst(player).orElse(null);

        if (component.getTargetMode() == TargetMode.LOCK) {
            LivingEntity target = resolveLockTarget(player, component, preferredTargetId, castDown);
            if (target == null) {
                // 索敌可靠化后仍找不到目标 = 真无目标:不再朝准星方向空放(用户反馈"朝指向位置放"是误判)。
                PlayerBodySignalRuntime.clearTargeting(player);
                syncTargets(player, List.of(), player.level().getGameTime());
                return 0;
            }
            PlayerBodySignalRuntime.recordTargetLock(player, target,
                    PlayerBodySignalRuntime.threatScore(player, target, component.getMaxTargetDistance()));
            if (instance == null) {
                PlayerBodySignalRuntime.logSnapshot(player, "magic_targeting_sensor_only");
                return 0;
            }
            int channels = Math.min(orderedBookSlots(instance).size(), instance.aspect().getMaxConcurrentCasts());
            BodyEvent castEvent = beginCast(player, channels, target);
            List<TargetAssignment> assignments = lockAssignments(instance, target);
            syncTargets(player, assignments, player.level().getGameTime() + TARGET_STATE_TICKS);
            int castCount = 0;
            for (TargetAssignment assignment : assignments) {
                if (castTowardTarget(player, instance, component, assignment.bookSlot(), assignment.target())) {
                    castCount++;
                }
            }
            recordVoidAspectOutcome(player, castEvent, castCount);
            PlayerBodySignalRuntime.logSnapshot(player, "magic_targeting_lock");
            return castCount;
        }

        List<LivingEntity> targets = findTargetsAroundPlayer(player, component, preferredTargetId);
        if (targets.isEmpty()) {
            PlayerBodySignalRuntime.clearTargeting(player);
            syncTargets(player, List.of(), player.level().getGameTime());
            return 0;
        }

        LivingEntity primaryTarget = targets.getFirst();
        PlayerBodySignalRuntime.recordTargetLock(player, primaryTarget,
                PlayerBodySignalRuntime.threatScore(player, primaryTarget, component.getMaxTargetDistance()));
        if (instance == null) {
            PlayerBodySignalRuntime.logSnapshot(player, "magic_targeting_sensor_only");
            return 0;
        }

        List<Integer> slots = orderedBookSlots(instance);
        int limit = Math.min(Math.min(slots.size(), targets.size()), instance.aspect().getMaxConcurrentCasts());
        BodyEvent castEvent = beginCast(player, limit, primaryTarget);
        List<TargetAssignment> assignments = new ArrayList<>(limit);
        int castCount = 0;
        for (int i = 0; i < limit; i++) {
            LivingEntity target = targets.get(i);
            int slot = slots.get(i);
            assignments.add(new TargetAssignment(slot, target));
            if (castTowardTarget(player, instance, component, slot, target)) {
                castCount++;
            }
        }
        syncTargets(player, assignments, player.level().getGameTime() + TARGET_STATE_TICKS);
        recordVoidAspectOutcome(player, castEvent, castCount);
        PlayerBodySignalRuntime.logSnapshot(player, "magic_targeting_aoe");
        return castCount;
    }

    private static BodyEvent beginCast(ServerPlayer player, int channels, LivingEntity subject) {
        return BodyCastEvents.begin(BodyTickPipeline.contextFor(player), channels,
                PlayerBodySignalRuntime.subject(subject));
    }

    private static void recordVoidAspectOutcome(ServerPlayer player, BodyEvent castEvent, int castCount) {
        BodyCastEvents.resolve(BodyTickPipeline.contextFor(player), castEvent, castCount);
        if (castCount > 0) {
            ArsenalGraft.LOGGER.debug("[magicTargeting] {} resolved {} cast(s) through the CAST bus",
                    player.getGameProfile().getName(), castCount);
        }
    }

    private static boolean castTowardTarget(ServerPlayer player, VoidAspectAccess.Instance instance,
                                            MagicTargetingComponent component, int bookSlot, LivingEntity target) {
        RotationSnapshot snapshot = RotationSnapshot.capture(player);
        try {
            if (component.shouldAutoFaceTarget()) {
                faceTargetServerOnly(player, target);
            }
            return VoidAspectAccess.castSpellFromInventorySlot(player, instance, bookSlot, true);
        } finally {
            snapshot.restore(player);
        }
    }

    private static List<TargetAssignment> lockAssignments(VoidAspectAccess.Instance instance, LivingEntity target) {
        List<Integer> slots = orderedBookSlots(instance);
        int limit = Math.min(slots.size(), instance.aspect().getMaxConcurrentCasts());
        List<TargetAssignment> assignments = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            assignments.add(new TargetAssignment(slots.get(i), target));
        }
        return assignments;
    }

    private static void syncTargets(ServerPlayer player, List<TargetAssignment> assignments, long expireGameTime) {
        List<SyncVoidAspectTargetsPacket.Target> targets = new ArrayList<>(assignments.size());
        for (TargetAssignment assignment : assignments) {
            Vec3 center = assignment.target().getBoundingBox().getCenter();
            targets.add(new SyncVoidAspectTargetsPacket.Target(
                    assignment.bookSlot(),
                    assignment.target().getId(),
                    center.x,
                    center.y,
                    center.z
            ));
        }
        SyncVoidAspectTargetsPacket packet = targets.isEmpty()
                ? SyncVoidAspectTargetsPacket.clear(player.getId())
                : new SyncVoidAspectTargetsPacket(player.getId(), expireGameTime, targets);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, packet);
    }

    @Nullable
    private static LivingEntity resolveLockTarget(ServerPlayer player, MagicTargetingComponent component,
                                                  int preferredTargetId, boolean castDown) {
        if (!castDown) {
            return findLockCandidate(player, component, preferredTargetId);
        }

        LockState state = LOCK_STATES.computeIfAbsent(player.getUUID(), unused -> new LockState());
        if (!state.acquired) {
            LivingEntity acquired = findLockCandidate(player, component, preferredTargetId);
            state.acquired = true;
            state.targetId = acquired != null ? acquired.getId() : -1;
            return acquired;
        }

        if (state.targetId < 0) {
            return null;
        }

        Entity entity = player.serverLevel().getEntity(state.targetId);
        if (entity instanceof LivingEntity locked && locked.isAlive()
                && CombatTargeting.isValidTarget(player, locked,
                        CombatTargeting.forMagic(component), true)) {
            return locked;
        }

        // 锁定失效(死亡/超距/失去视线):丢锁,与战斗芯片侧同规则,防止维持锁变无限射程。
        state.targetId = -1;
        return null;
    }

    @Nullable
    private static LivingEntity findLockCandidate(ServerPlayer player, MagicTargetingComponent component,
                                                  int preferredTargetId) {
        return CombatTargeting.findLockCandidate(player, preferredTargetId,
                CombatTargeting.forMagic(component));
    }

    private static List<LivingEntity> findTargetsAroundPlayer(ServerPlayer player,
                                                              MagicTargetingComponent component,
                                                              int preferredTargetId) {
        return CombatTargeting.findTargetsAroundPlayer(player, preferredTargetId,
                CombatTargeting.forMagic(component));
    }

    private static List<Integer> orderedBookSlots(VoidAspectAccess.Instance instance) {
        List<Integer> slots = VoidAspectAccess.availableBookSlots(instance.inventory());
        int selected = clamp(instance.aspect().getActiveBookIndex(), 0, Math.max(0, slots.size() - 1));
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingInt(i -> i == selected ? -1 : Math.floorMod(i - selected, slots.size())));
        return order.stream().map(slots::get).toList();
    }

    private static void faceTargetServerOnly(ServerPlayer player, LivingEntity target) {
        Vec3 eyes = player.getEyePosition(1.0F);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 delta = targetCenter.subtract(eyes);
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) (-(Mth.atan2(delta.y, horizontal) * Mth.RAD_TO_DEG));
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yHeadRot = yaw;
        player.yBodyRot = yaw;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class LockState {
        private boolean acquired;
        private int targetId = -1;
    }

    private record TargetAssignment(int bookSlot, LivingEntity target) {
    }

    private record RotationSnapshot(float yaw, float pitch, float headYaw, float bodyYaw) {
        private static RotationSnapshot capture(ServerPlayer player) {
            return new RotationSnapshot(player.getYRot(), player.getXRot(), player.yHeadRot, player.yBodyRot);
        }

        private void restore(ServerPlayer player) {
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yHeadRot = headYaw;
            player.yBodyRot = bodyYaw;
        }
    }
}
