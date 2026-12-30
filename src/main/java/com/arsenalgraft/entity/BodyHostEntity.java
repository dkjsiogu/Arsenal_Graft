package com.arsenalgraft.entity;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLink;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import com.arsenalgraft.combat.CombatTargeting;
import com.arsenalgraft.combat.StoredImpactFollowUp;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.world.WildFieldSitePlacer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;

/** A real non-player Body shell that owns a host profile and signal blackboard. */
public class BodyHostEntity extends PathfinderMob {
    /** Synchronized combat pose used by the sculpted renderer on both sides of the connection. */
    public enum AnimState {
        IDLE,
        WINDUP,
        STRIKE,
        SLAM,
        RUSH,
        CAST_BEAM
    }

    private static final String MODIFICATIONS_TAG = "BodyHostModifications";
    private static final double AUTONOMY_SCAN_RANGE = 12.0D;
    private static final double NEURAL_LINK_RANGE = 16.0D;
    private static final double AUTONOMY_MELEE_RANGE_SQR = 6.25D;
    private static final double AUTONOMY_NAVIGATION_SPEED = 1.0D;
    private static final int RELAY_VISUAL_INTERVAL_TICKS = 8;
    private static final int RELAY_VISUAL_LINGER_TICKS = 18;
    private static final int COMBAT_VISUAL_LINGER_TICKS = 28;
    private static final int RELAY_PULSE_ABSENT = -200;
    private static final int COMBAT_VISUAL_ABSENT = -200;
    private static final EntityDataAccessor<Integer> DATA_RELAY_PULSE_TICK =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_RELAY_SOURCE_ID =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_RELAY_COPIED =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_COMBAT_TARGET_ID =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_COMBAT_PULSE_TICK =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ROGUE_WILD =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_ANIM_STATE =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ANIM_TICK =
            SynchedEntityData.defineId(BodyHostEntity.class, EntityDataSerializers.INT);
    private static final List<BodySignal> NEURAL_LINK_SIGNALS =
            List.of(BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE);

    private final BodyHostEntitySpec spec;
    private final BodySignalNetwork signalNetwork = new BodySignalNetwork();
    private final BodyHostModificationInventory modificationInventory;
    private int lastCombatLogTargetId = Integer.MIN_VALUE;
    private long lastCombatLogTick = Long.MIN_VALUE;
    private int lastLinkLogTargetId = Integer.MIN_VALUE;
    private long lastLinkLogTick = Long.MIN_VALUE;
    private int clientAnimStartTick = 0;
    private java.util.UUID controller;

    public java.util.UUID controller() { return controller; }

    public boolean claimControl(java.util.UUID player) {
        if (controller == null) controller = player;
        return controller.equals(player);
    }

    public BodyHostEntity(EntityType<? extends BodyHostEntity> entityType, Level level, BodyHostEntitySpec spec) {
        super(entityType, level);
        this.spec = spec;
        this.modificationInventory = new BodyHostModificationInventory(spec.profile());
        setPersistenceRequired();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_RELAY_PULSE_TICK, RELAY_PULSE_ABSENT);
        builder.define(DATA_RELAY_SOURCE_ID, -1);
        builder.define(DATA_RELAY_COPIED, 0);
        builder.define(DATA_COMBAT_TARGET_ID, -1);
        builder.define(DATA_COMBAT_PULSE_TICK, COMBAT_VISUAL_ABSENT);
        builder.define(DATA_ROGUE_WILD, false);
        builder.define(DATA_ANIM_STATE, AnimState.IDLE.ordinal());
        builder.define(DATA_ANIM_TICK, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8D));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    /** 专精掉落表:data/arsenalgraft/loot_table/entities/<entityId>.json。 */
    @Override
    protected net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> getDefaultLootTable() {
        return net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.LOOT_TABLE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "entities/" + spec.entityId()));
    }

    public BodyHostEntitySpec bodyHostSpec() {
        return spec;
    }

    public BodyHostProfile bodyHostProfile() {
        return modificationInventory.hostProfile();
    }

    public BodySignalNetwork signalNetwork() {
        return signalNetwork;
    }

    public BodyHostModificationInventory modificationInventory() {
        return modificationInventory;
    }

    public InstalledModification installModification(ModificationTemplate template) {
        InstalledModification installed = modificationInventory.installModification(template);
        if (installed != null) {
            refreshInstalledLoad();
        }
        return installed;
    }

    public BodyLoadSnapshot bodyLoadSnapshot() {
        return modificationInventory.loadSnapshot();
    }

    public BodySignalNetwork refreshInstalledLoad() {
        return modificationInventory.refreshLoadSignals(signalNetwork);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (level() instanceof ServerLevel serverLevel) {
            tickAutonomousCombat(serverLevel);
        }
    }

    private void tickAutonomousCombat(ServerLevel level) {
        com.arsenalgraft.rift.conquest.WorldPartBenefits.refresh(this);
        Collection<ModificationBodyProfile> profiles = modificationInventory.activeProfiles();
        BodyContext context = BodyTickPipeline.contextForHost(signalNetwork, profiles, bodyHostProfile(),
                this, level.getGameTime());
        BodyTickPipeline.decayBody(context);
        BodyTickPipeline.tickPhase(context, BodyTickPhase.SENSE);
        relayNearbyPlayerSignals(level, profiles);

        HealthStage stage = healthStage();
        LivingEntity target = selectAutonomyTarget(profiles);
        if (target != null) {
            tickScheduledAnimTriggers(target);
        }
        String subject = target != null ? PlayerBodySignalRuntime.subject(target) : null;
        BodyHostCombatBrain.Result result = BodyHostCombatBrain.tick(signalNetwork,
                profiles, bodyHostProfile(), subject, threatScore(target), stage);
        double storedImpactConsumed = 0.0D;
        if (isRogueWild() && target != null) {
            markCombatVisual(target);
            setTarget(target);
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            getNavigation().moveTo(target, navigationSpeed(target, stage));
            tickRogueWildCombat(level, target);
        } else if (target != null && result.acted()) {
            markCombatVisual(target);
            setTarget(target);
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            if (result.attackRequests() > 0 || result.secondaryAttacks() > 0) {
                getNavigation().moveTo(target, navigationSpeed(target, stage));
                storedImpactConsumed = strikeIfInRange(target, result);
            }
        }
        BodyTickPipeline.tickPhases(context, BodyTickPhase.HUB, BodyTickPhase.GOVERN);
        logAutonomySnapshot(level, target, result, storedImpactConsumed);
    }

    /** 血量阶段:>60% 正常 / 30-60% 受压 / <30% 濒死。 */
    public HealthStage healthStage() {
        float max = getMaxHealth();
        return max <= 0.0F ? HealthStage.NORMAL
                : HealthStage.fromHealthFraction(getHealth() / max);
    }

    /** Current synchronized pose state. Invalid network values safely resolve to IDLE. */
    public AnimState animState() {
        int ordinal = entityData.get(DATA_ANIM_STATE);
        AnimState[] states = AnimState.values();
        return ordinal < 0 || ordinal >= states.length ? AnimState.IDLE : states[ordinal];
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level().isClientSide && DATA_ANIM_STATE.equals(key)) {
            clientAnimStartTick = tickCount;
        }
    }

    /** Age of the current action in ticks, including the renderer's partial tick. */
    public float animAge(float partialTick) {
        int start = level().isClientSide ? clientAnimStartTick : entityData.get(DATA_ANIM_TICK);
        return Math.max(0.0F, (tickCount + partialTick) - start);
    }

    /** Starts a synchronized action on the server. The client receives both state and start tick. */
    public void triggerAnim(AnimState state) {
        if (state == null) state = AnimState.IDLE;
        entityData.set(DATA_ANIM_STATE, state.ordinal());
        entityData.set(DATA_ANIM_TICK, tickCount);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && animState() != AnimState.IDLE && animAge(0.0F) >= 20.0F) {
            triggerAnim(AnimState.IDLE);
        }
    }

    /** 当前血量 / 最大血量(0..1),UI 共享。 */
    public float healthRatio() {
        float max = getMaxHealth();
        return max <= 0.0F ? 0.0F : getHealth() / max;
    }

    /**
     * 按宿主专精与战斗阶段决定接近速度:机械近战猛冲,生体群涌,魔法保持施法距离。
     * 受压/濒死阶段整体提速(多阶段战斗)。
     */
    private double navigationSpeed(LivingEntity target, HealthStage stage) {
        double base = AUTONOMY_NAVIGATION_SPEED;
        switch (spec.hostType()) {
            case MAGIC_GOLEM -> {
                // 远程型:保持 4-8 格施法带——中距离 0.85 减速、近身(<3 格)0.5 大减速避免贴脸。
                // 注意 moveTo 只会朝目标走,减速不等于后撤,近身时不会真正拉开距离。
                double dist = distanceToSqr(target);
                if (dist < 9.0D) {
                    base *= 0.5D;
                } else if (dist > 64.0D) {
                    base *= 0.85D;
                } else {
                    base *= 0.85D;
                }
            }
            case MECHANICAL_AUTOMATON -> base *= 1.3D; // 近战猛冲
            case FLESH_GOLEM -> base *= 1.1D; // 群涌
            default -> {
            }
        }
        if (stage == HealthStage.DESPERATE) {
            base *= 1.4D;
        } else if (stage == HealthStage.ENRAGED) {
            base *= 1.2D;
        }
        return Math.max(0.2D, Math.min(2.0D, base));
    }

    private void markCombatVisual(LivingEntity target) {
        entityData.set(DATA_COMBAT_TARGET_ID, target.getId());
        entityData.set(DATA_COMBAT_PULSE_TICK, tickCount);
    }

    private int relayNearbyPlayerSignals(ServerLevel level, Collection<ModificationBodyProfile> hostProfiles) {
        if (!BodySignalLink.supportsStableRelay(hostProfiles, BodySignal.TARGET_LOCK, NEURAL_LINK_SIGNALS)) {
            return 0;
        }
        int copied = 0;
        AABB searchBox = getBoundingBox().inflate(NEURAL_LINK_RANGE);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, searchBox,
                player -> player.isAlive() && !player.isRemoved() && hasLineOfSight(player))) {
            Collection<ModificationBodyProfile> playerProfiles = PlayerBodySignalRuntime.activeProfiles(player);
            if (!BodySignalLink.supportsStableRelay(playerProfiles, BodySignal.TARGET_LOCK, NEURAL_LINK_SIGNALS)) {
                continue;
            }
            BodySignalNetwork playerNetwork = PlayerBodySignalRuntime.network(player);
            int relayed = BodySignalLink.relayStates(playerNetwork, signalNetwork, NEURAL_LINK_SIGNALS,
                    "neural_link:" + player.getUUID());
            if (relayed > 0) {
                copied += relayed;
                markNeuralRelayPulse(player, relayed);
                logNeuralLinkSnapshot(level, player, relayed);
            }
        }
        return copied;
    }

    private void markNeuralRelayPulse(ServerPlayer player, int copied) {
        int previousTick = entityData.get(DATA_RELAY_PULSE_TICK);
        if (tickCount - previousTick < RELAY_VISUAL_INTERVAL_TICKS) {
            return;
        }
        entityData.set(DATA_RELAY_PULSE_TICK, tickCount);
        entityData.set(DATA_RELAY_SOURCE_ID, player.getId());
        entityData.set(DATA_RELAY_COPIED, Math.max(1, copied));
    }

    public int neuralRelayPulseAge() {
        int pulseTick = entityData.get(DATA_RELAY_PULSE_TICK);
        if (pulseTick <= RELAY_PULSE_ABSENT) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, tickCount - pulseTick);
    }

    public boolean hasRecentNeuralRelayPulse() {
        return neuralRelayPulseAge() <= RELAY_VISUAL_LINGER_TICKS;
    }

    public int neuralRelaySourceEntityId() {
        return entityData.get(DATA_RELAY_SOURCE_ID);
    }

    public int neuralRelayCopiedSignals() {
        return entityData.get(DATA_RELAY_COPIED);
    }

    public int combatVisualAge() {
        int pulseTick = entityData.get(DATA_COMBAT_PULSE_TICK);
        if (pulseTick <= COMBAT_VISUAL_ABSENT) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, tickCount - pulseTick);
    }

    public boolean hasRecentCombatVisual() {
        return combatVisualAge() <= COMBAT_VISUAL_LINGER_TICKS;
    }

    public int combatVisualTargetEntityId() {
        return entityData.get(DATA_COMBAT_TARGET_ID);
    }

    @Nullable
    private LivingEntity selectAutonomyTarget(Collection<ModificationBodyProfile> profiles) {
        if (isRogueWild()) {
            LivingEntity lastHurt = getLastHurtByMob();
            if (lastHurt instanceof Player player && rogueTarget(player)) return player;
            AABB searchBox = getBoundingBox().inflate(18.0D);
            return level().getEntitiesOfClass(Player.class, searchBox,
                            player -> rogueTarget(player) && hasLineOfSight(player))
                    .stream()
                    .sorted(java.util.Comparator.comparingDouble(this::distanceToSqr))
                    .findFirst().orElse(null);
        }
        boolean requireLineOfSight = !supportsVibrationHearing(profiles);
        LivingEntity current = getTarget();
        if (CombatTargeting.isAutonomousHostileTarget(this, current,
                AUTONOMY_SCAN_RANGE, requireLineOfSight)) {
            return current;
        }
        return CombatTargeting.findNearestAutonomousHostile(this,
                AUTONOMY_SCAN_RANGE, requireLineOfSight);
    }

    private boolean rogueTarget(Player player) {
        return player != null && player.isAlive() && !player.isRemoved()
                && !player.isCreative() && !player.isSpectator()
                && distanceToSqr(player) <= 18.0D * 18.0D;
    }

    private void tickRogueWildCombat(ServerLevel level, LivingEntity target) {
        double distance = Math.sqrt(distanceToSqr(target));
        switch (spec.hostType()) {
            case MAGIC_GOLEM -> {
                if (tickCount % 45 == 0 && distance >= 4.0D && distance <= 14.0D) {
                    target.hurt(damageSources().mobAttack(this), 5.0F);
                    double sx = getX(), sy = getY() + getBbHeight() * 0.65D, sz = getZ();
                    double tx = target.getX(), ty = target.getY() + target.getBbHeight() * 0.5D, tz = target.getZ();
                    WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                            sx, sy, sz, (float) (tx - sx), (float) (ty - sy), (float) (tz - sz),
                            (float) distance, 1.0F, 0xB6A0FF, 1, 16);
                }
            }
            case MECHANICAL_AUTOMATON -> {
                if (tickCount % 65 == 0) {
                    WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.GROUND_SLAM,
                            getX(), getY(), getZ(), 0.0F, 1.0F, 0.0F,
                            3.2F, 1.0F, 0xFFB15C, 0, 16);
                    if (distance <= 4.5D) {
                        target.hurt(damageSources().mobAttack(this), 3.0F);
                        Vec3 diff = target.position().subtract(position());
                        Vec3 push = diff.lengthSqr() > 1e-4 ? diff.normalize().scale(0.55D) : Vec3.ZERO;
                        target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.25D, push.z));
                        target.hurtMarked = true;
                    }
                }
                if (distanceToSqr(target) <= AUTONOMY_MELEE_RANGE_SQR && tickCount % 12 == 0) strikeRogueMelee(target);
            }
            case FLESH_GOLEM -> {
                if (tickCount % 28 == 0 && distance > 3.0D) {
                    Vec3 diff = target.position().subtract(position());
                    Vec3 rush = diff.lengthSqr() > 1e-4 ? diff.normalize().scale(0.52D) : Vec3.ZERO;
                    setDeltaMovement(getDeltaMovement().add(rush.x, 0.12D, rush.z));
                    hurtMarked = true;
                }
                if (distanceToSqr(target) <= AUTONOMY_MELEE_RANGE_SQR && tickCount % 10 == 0) {
                    if (strikeRogueMelee(target)) {
                        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.BLEED_BURST,
                                target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                                0.0F, 1.0F, 0.0F, 1.8F, 1.0F, 0xE05248, 0, 14);
                    }
                }
            }
            default -> {
                if (distanceToSqr(target) <= AUTONOMY_MELEE_RANGE_SQR && tickCount % 12 == 0) strikeRogueMelee(target);
            }
        }
    }

    private void tickScheduledAnimTriggers(LivingEntity target) {
        double distance = Math.sqrt(distanceToSqr(target));
        switch (spec.hostType()) {
            case MAGIC_GOLEM -> {
                if (tickCount % 45 == 35 && distance >= 4.0D && distance <= 14.0D) {
                    triggerAnim(AnimState.CAST_BEAM);
                }
            }
            case MECHANICAL_AUTOMATON -> {
                if (tickCount % 65 == 55) {
                    triggerAnim(AnimState.WINDUP);
                } else if (tickCount % 65 == 0) {
                    triggerAnim(AnimState.SLAM);
                }
            }
            case FLESH_GOLEM -> {
                if (tickCount % 28 == 0 && distance > 3.0D) {
                    triggerAnim(AnimState.RUSH);
                }
            }
            default -> {
            }
        }
    }

    private boolean strikeRogueMelee(LivingEntity target) {
        if (getAttackAnim(0.0F) > 0.0F) return false;
        triggerMeleeAnim();
        swing(InteractionHand.MAIN_HAND);
        return doHurtTarget(target);
    }

    private void triggerMeleeAnim() {
        triggerAnim(spec.hostType() == com.arsenalgraft.body.BodyHostType.MAGIC_GOLEM
                ? AnimState.CAST_BEAM : AnimState.STRIKE);
    }

    public boolean isRogueWild() {
        return entityData.get(DATA_ROGUE_WILD);
    }

    public void setRogueWild(boolean rogueWild) {
        entityData.set(DATA_ROGUE_WILD, rogueWild);
    }

    private static boolean supportsVibrationHearing(Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalContract(profiles, BodySignal.COMBAT_STANCE,
                BodySignal.VIBRATION_MAP, BodySignal.TARGET_LOCK, BodySignal.THREAT_SCORE);
    }

    private double threatScore(@Nullable LivingEntity target) {
        if (target == null) {
            return 0.0D;
        }
        double distance = Math.sqrt(distanceToSqr(target));
        return Math.max(0.0D, Math.min(1.0D, 1.0D - distance / AUTONOMY_SCAN_RANGE));
    }

    private double strikeIfInRange(LivingEntity target, BodyHostCombatBrain.Result result) {
        if (distanceToSqr(target) > AUTONOMY_MELEE_RANGE_SQR || getAttackAnim(0.0F) > 0.0F) {
            return 0.0D;
        }
        triggerMeleeAnim();
        swing(InteractionHand.MAIN_HAND);
        boolean hit = doHurtTarget(target);
        if (hit) {
            // 宿主近战命中反馈:金属撞击声。
            level().playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 0.7F, 1.2F);
        }
        if (!hit || result.secondaryAttacks() <= 0) {
            return 0.0D;
        }
        double storedImpact = PlayerBodySignalRuntime.recordSecondaryAttack(signalNetwork,
                result.secondaryAttacks(), PlayerBodySignalRuntime.subject(target), true);
        StoredImpactFollowUp.applyDamage(this, target, storedImpact);
        return storedImpact;
    }

    private void logNeuralLinkSnapshot(ServerLevel level, ServerPlayer player, int copied) {
        if (!Boolean.getBoolean("arsenalgraft.bodySignalDebug")) {
            return;
        }
        int targetId = PlayerBodySignalRuntime.targetEntityId(signalNetwork).orElse(-1);
        long gameTime = level.getGameTime();
        if (targetId == lastLinkLogTargetId && gameTime - lastLinkLogTick < 20L) {
            return;
        }
        lastLinkLogTargetId = targetId;
        lastLinkLogTick = gameTime;
        ArsenalGraft.LOGGER.info("[bodyHostLink] entity={} type={} player={} copied={} target={} threat={}",
                getId(), spec.hostType().id(), player.getGameProfile().getName(), copied,
                signalNetwork.read(BodySignal.TARGET_LOCK).map(BodySignalValue::subject).orElse("-"),
                signalNetwork.read(BodySignal.THREAT_SCORE).map(BodySignalValue::strength).orElse(0.0));
    }

    private void logAutonomySnapshot(ServerLevel level, @Nullable LivingEntity target,
                                     BodyHostCombatBrain.Result result,
                                     double storedImpactConsumed) {
        if (!Boolean.getBoolean("arsenalgraft.bodySignalDebug") || !result.acted()) {
            return;
        }
        int targetId = target != null ? target.getId() : -1;
        long gameTime = level.getGameTime();
        if (targetId == lastCombatLogTargetId && gameTime - lastCombatLogTick < 40L) {
            return;
        }
        lastCombatLogTargetId = targetId;
        lastCombatLogTick = gameTime;
        ArsenalGraft.LOGGER.info("[bodyHostCombat] entity={} type={} target={} stance={} targetLock={} "
                        + "targetSource={} vibration={} neuralOverload={} castPulses={} attackPulses={} "
                        + "secondaryPulses={} storedImpactConsumed={} spellSignature={} heat={} arcane={} "
                        + "coolingPulses={} suppressionPulses={} stabilizingPulses={}",
                getId(), spec.hostType().id(), targetId,
                result.stanceStrength(), result.targetLocked(),
                signalNetwork.read(BodySignal.TARGET_LOCK).map(BodySignalValue::source).orElse("-"),
                signalNetwork.read(BodySignal.VIBRATION_MAP).map(BodySignalValue::strength).orElse(0.0),
                signalNetwork.read(BodySignal.NEURAL_OVERLOAD).map(BodySignalValue::strength).orElse(0.0),
                signalNetwork.pulses(BodySignal.CAST_REQUEST).size(),
                signalNetwork.pulses(BodySignal.ATTACK_REQUEST).size(),
                signalNetwork.pulses(BodySignal.SECONDARY_ATTACK).size(),
                storedImpactConsumed,
                signalNetwork.read(BodySignal.SPELL_SIGNATURE).map(BodySignalValue::strength).orElse(0.0),
                signalNetwork.read(BodySignal.HEAT).map(BodySignalValue::strength).orElse(0.0),
                signalNetwork.read(BodySignal.ARCANE_PRESSURE).map(BodySignalValue::strength).orElse(0.0),
                signalNetwork.pulses(BodySignal.COOLING).size(),
                signalNetwork.pulses(BodySignal.SUPPRESSION).size(),
                signalNetwork.pulses(BodySignal.STABILIZING).size());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put(MODIFICATIONS_TAG, modificationInventory.serializeNBT(registryAccess()));
        if (controller != null) tag.putUUID("Controller", controller);
        tag.putBoolean("RogueWild", isRogueWild());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Controller")) controller = tag.getUUID("Controller");
        setRogueWild(tag.getBoolean("RogueWild"));
        if (tag.contains(MODIFICATIONS_TAG, Tag.TAG_COMPOUND)) {
            modificationInventory.deserializeNBT(registryAccess(), tag.getCompound(MODIFICATIONS_TAG));
            refreshInstalledLoad();
        }
    }

    @Override
    public void die(DamageSource source) {
        boolean rogue = isRogueWild();
        ServerLevel serverLevel = level() instanceof ServerLevel level ? level : null;
        ServerPlayer killer = source.getEntity() instanceof ServerPlayer player ? player : null;
        super.die(source);
        if (rogue && serverLevel != null) {
            WildFieldSitePlacer.onRogueHostDefeated(serverLevel, this, killer);
        }
    }

    public static AttributeSupplier.Builder createAttributes(BodyHostEntitySpec spec) {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.ATTACK_DAMAGE, 3.0D)
                .add(Attributes.MOVEMENT_SPEED, spec.movementSpeed())
                .add(Attributes.FOLLOW_RANGE, 24.0D);
    }
}
