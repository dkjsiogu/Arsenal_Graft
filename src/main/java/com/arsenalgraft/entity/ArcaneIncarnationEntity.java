package com.arsenalgraft.entity;

import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

/** 玩家外形的非物质法身：不持有实物或改造副本，寻路、目标与消耗均由服务端处理。 */
public final class ArcaneIncarnationEntity extends PathfinderMob {
    public enum Command { FOLLOW, GUARD, FOCUS, RETURN }
    private static final UUID NONE = new UUID(0, 0);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(ArcaneIncarnationEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Optional<UUID>> SOURCE = SynchedEntityData.defineId(ArcaneIncarnationEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> COMMAND = SynchedEntityData.defineId(ArcaneIncarnationEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CASTING = SynchedEntityData.defineId(ArcaneIncarnationEntity.class, EntityDataSerializers.INT);
    private BlockPos guard = BlockPos.ZERO;
    private UUID marked;
    private int blockedTicks, unfundedTicks;
    private Vec3 lastProgress = Vec3.ZERO;

    public ArcaneIncarnationEntity(EntityType<? extends ArcaneIncarnationEntity> type, Level level) {
        super(type, level);
        setCanPickUpLoot(false);
        getNavigation().setCanFloat(true);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.ARMOR, 4).add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty()); builder.define(SOURCE, Optional.empty());
        builder.define(COMMAND, Command.FOLLOW.ordinal()); builder.define(CASTING, 0);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    public void bind(ServerPlayer owner, UUID source, int tier) {
        entityData.set(OWNER, Optional.of(owner.getUUID())); entityData.set(SOURCE, Optional.of(source));
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.max(40, owner.getMaxHealth() * (0.35 + tier * 0.05)));
        getAttribute(Attributes.ARMOR).setBaseValue(4 + tier * 2);
        setHealth(getMaxHealth());
        setCustomName(Component.translatable("entity.arsenalgraft.arcane_incarnation.owner", owner.getDisplayName())
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        setCustomNameVisible(true);
        guard = owner.blockPosition();
    }

    public UUID ownerId() { return entityData.get(OWNER).orElse(NONE); }
    public UUID sourceId() { return entityData.get(SOURCE).orElse(NONE); }
    public Command command() { return Command.values()[entityData.get(COMMAND)]; }
    public int castingTicks() { return entityData.get(CASTING); }
    public BlockPos guardPosition() { return guard; }
    public void beginCast(int ticks) { entityData.set(CASTING, ticks); getNavigation().stop(); }

    public void command(Command command, BlockPos at, LivingEntity target) {
        entityData.set(COMMAND, command.ordinal()); guard = at.immutable();
        marked = target == null ? null : target.getUUID();
        setTarget(null); getNavigation().stop(); blockedTicks = 0; lastProgress = position();
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId());
        if (owner == null || !owner.isAlive() || owner.level() != level || ArcaneArts.find(owner, sourceId()) == null
                || distanceToSqr(owner) > 128 * 128) { dissolve(null, null); return; }
        if (castingTicks() > 0) entityData.set(CASTING, castingTicks() - 1);
        if (tickCount % 20 == 0) {
            if (ArcaneEnergy.current(owner) >= 6) { ArcaneEnergy.consume(owner, 6); unfundedTicks = 0; }
            else unfundedTicks += 20;
            if (unfundedTicks >= 100) { dissolve(owner, "message.arsenalgraft.arcane.projection_no_energy"); return; }
        }
        if (command() == Command.RETURN) {
            if (distanceToSqr(owner) < 4) { dissolve(null, null); return; }
            approach(owner, owner.position()); return;
        }
        if (castingTicks() > 0) {
            getNavigation().stop();
            if (getTarget() != null) getLookControl().setLookAt(getTarget(), 40, 40);
            return;
        }
        Vec3 center = command() == Command.GUARD ? Vec3.atBottomCenterOf(guard) : owner.position();
        LivingEntity target = getTarget();
        if (tickCount % 10 == 0 || !valid(owner, target, center)) {
            Entity specified = marked == null ? null : level.getEntity(marked);
            if (command() == Command.FOCUS && specified instanceof LivingEntity living && valid(owner, living, center)) target = living;
            else {
                if (command() == Command.FOCUS) { marked = null; entityData.set(COMMAND, Command.FOLLOW.ordinal()); }
                target = level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(24),
                                candidate -> valid(owner, candidate, center))
                        .stream().min(Comparator.comparingDouble(candidate -> priority(candidate, center))).orElse(null);
            }
            setTarget(target);
        }
        if (target != null) {
            getLookControl().setLookAt(target, 40, 40);
            if (distanceToSqr(target) > 22 * 22 || !hasLineOfSight(target)) approach(owner, target.position());
            else {
                getNavigation().stop(); blockedTicks = 0;
                if (unfundedTicks == 0) tryCast(owner, target);
            }
        } else if (position().distanceToSqr(center) > (command() == Command.GUARD ? 2.25 : 9)) approach(owner, center);
        else { getNavigation().stop(); blockedTicks = 0; }
    }

    private boolean valid(ServerPlayer owner, LivingEntity target, Vec3 center) {
        boolean explicit = target != null && command() == Command.FOCUS && target.getUUID().equals(marked);
        return target != null && target != this && target.distanceToSqr(center) <= 24 * 24
                && RangedWeaponRuntime.canDamage(owner, target, explicit, explicit)
                && (hasLineOfSight(target) || target == getTarget());
    }

    private double priority(LivingEntity target, Vec3 center) {
        return target.distanceToSqr(center) - (target.getPersistentData().hasUUID("ConquestBattle") ? 576
                : target instanceof Mob mob && mob.getTarget() != null ? 144 : 0);
    }

    private void tryCast(ServerPlayer owner, LivingEntity target) {
        var selected = ArcaneArts.selected(owner);
        if (selected != null && selected.entry() != null
                && !selected.entry().modification().getSlotId().equals(sourceId())
                && ArcaneRuntime.cast(owner, this, selected.entry(), new ArcaneRuntime.Aim(target.position().add(0, 0.15, 0), target), true)) return;
        var own = ArcaneArts.find(owner, sourceId());
        if (own != null) ArcaneRuntime.cast(owner, this, own, new ArcaneRuntime.Aim(target.getEyePosition(), target), true);
    }

    private void approach(ServerPlayer owner, Vec3 goal) {
        if (tickCount % 10 == 0) getNavigation().moveTo(goal.x, goal.y, goal.z, 1.25);
        if (position().distanceToSqr(lastProgress) > 0.16) { lastProgress = position(); blockedTicks = 0; }
        else blockedTicks++;
        if (blockedTicks < 100) return;
        if (command() == Command.GUARD || command() == Command.FOCUS) {
            ArcaneRuntime.message(owner, "message.arsenalgraft.arcane.projection_no_path");
            command(Command.RETURN, owner.blockPosition(), null);
        } else dissolve(owner, "message.arsenalgraft.arcane.projection_no_path");
    }

    private void dissolve(ServerPlayer owner, String reason) {
        if (owner != null && reason != null) ArcaneRuntime.message(owner, reason);
        ((ServerLevel) level()).sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1, getZ(), 20, 0.4, 0.7, 0.4, 0.03);
        discard();
    }

    @Override public PlayerTeam getTeam() {
        var owner = level().getPlayerByUUID(ownerId());
        return owner == null ? super.getTeam() : owner.getTeam();
    }

    @Override public boolean isAlliedTo(Entity other) {
        if (other.getUUID().equals(ownerId()) || other instanceof ArcaneIncarnationEntity projection && projection.ownerId().equals(ownerId())) return true;
        var owner = level().getPlayerByUUID(ownerId());
        return owner != null && (owner.isAlliedTo(other) || other.isAlliedTo(owner)) || super.isAlliedTo(other);
    }

    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide()) ArcaneRuntime.removed(this);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); discard(); }
}
