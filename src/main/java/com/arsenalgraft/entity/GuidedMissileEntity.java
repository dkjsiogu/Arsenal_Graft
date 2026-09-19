package com.arsenalgraft.entity;

import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 有飞行、转向、实体拦截和遮挡爆破的导弹，不加载远处区块或破坏地形。 */
public final class GuidedMissileEntity extends Projectile {
    private UUID targetId;
    private float damage;
    private boolean targetPlayers;
    private boolean targetNeutral;

    public GuidedMissileEntity(EntityType<? extends GuidedMissileEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public void launch(ServerPlayer owner, LivingEntity target, Vec3 origin, float damage,
                       boolean targetPlayers, boolean targetNeutral) {
        setOwner(owner);
        targetId = target.getUUID();
        this.damage = damage;
        this.targetPlayers = targetPlayers;
        this.targetNeutral = targetNeutral;
        setPos(origin);
        setDeltaMovement(owner.getLookAngle().add(0, 0.28, 0).normalize().scale(0.8));
        updateRotation();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 motion = getDeltaMovement();
            level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), -motion.x * 0.1, -motion.y * 0.1, -motion.z * 0.1);
            level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), -motion.x * 0.05, -motion.y * 0.05, -motion.z * 0.05);
            setPos(position().add(motion));
            updateRotation();
            return;
        }
        if (!(getOwner() instanceof ServerPlayer owner) || !owner.isAlive() || owner.level() != level() || tickCount > 90) {
            discard();
            return;
        }
        Entity target = targetId == null ? null : ((ServerLevel) level()).getEntity(targetId);
        if (target instanceof LivingEntity living && living.isAlive()) {
            Vec3 desired = living.getBoundingBox().getCenter().subtract(position()).normalize().scale(0.9);
            setDeltaMovement(getDeltaMovement().lerp(desired, 0.16).normalize().scale(0.9));
        }
        Vec3 next = position().add(getDeltaMovement());
        if (!level().hasChunkAt(net.minecraft.core.BlockPos.containing(next))) { discard(); return; }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) {
            setPos(hit.getLocation());
            explode(owner);
            return;
        }
        setPos(next);
        updateRotation();
    }

    @Override protected boolean canHitEntity(Entity entity) {
        return !(entity instanceof GuidedMissileEntity) && super.canHitEntity(entity);
    }

    private void explode(ServerPlayer owner) {
        ServerLevel world = (ServerLevel) level();
        Vec3 blast = position().subtract(getDeltaMovement().normalize().scale(0.06));
        for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3.5),
                living -> RangedWeaponRuntime.canDamage(owner, living, targetPlayers, targetNeutral))) {
            double distance = target.getBoundingBox().getCenter().distanceTo(blast);
            if (distance > 3.5) continue;
            if (world.clip(new ClipContext(blast, target.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            float amount = (float) (damage * (1 - 0.65 * distance / 3.5));
            RuleDamageDealer.dealWithOwnCooldown(owner, target, ArsenalDamageTypes.KINETIC, amount);
            target.knockback(0.55, getX() - target.getX(), getZ() - target.getZ());
        }
        world.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 2, 0.35, 0.35, 0.35, 0);
        world.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8f, 1.3f);
        discard();
    }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public float getPickRadius() { return 0.25f; }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || amount <= 0) return false;
        ((ServerLevel) level()).sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 10, 0.15, 0.15, 0.15, 0.1);
        level().playSound(null, blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.6f, 1.6f);
        discard();
        return true;
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) { super.readAdditionalSaveData(tag); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { super.addAdditionalSaveData(tag); }
}
