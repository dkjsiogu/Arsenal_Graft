package com.arsenalgraft.entity;

import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.integration.spell.SpellDamageAmplifier;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import com.arsenalgraft.rift.conquest.ConquestEncounterMechanics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.UUID;

/** 术式实体：具备可见前摇、物理形态等级进化（震退/塌陷熔坑/禁飞下拽/收束对撞）及流形半径扩展。 */
public final class ArcaneSpellEntity extends Entity {
    public enum Spell {
        CATACLYSM(32, 58), GRAVITY(16, 156), LANCE(12, 22);
        private final int windup, lifetime;
        Spell(int windup, int lifetime) { this.windup = windup; this.lifetime = lifetime; }
        public int windup() { return windup; }
        public int lifetime() { return lifetime; }
    }

    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ArcaneSpellEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TIER = SynchedEntityData.defineId(ArcaneSpellEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(ArcaneSpellEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> END = SynchedEntityData.defineId(ArcaneSpellEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> MANIFOLD = SynchedEntityData.defineId(ArcaneSpellEntity.class, EntityDataSerializers.BOOLEAN);
    private UUID ownerId = new UUID(0, 0), sourceId = ownerId, casterId = ownerId, targetId;
    private float damage;
    private int age;
    private boolean manual;
    private boolean secondary;

    public ArcaneSpellEntity(EntityType<? extends ArcaneSpellEntity> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, 0);
        builder.define(TIER, 1);
        builder.define(AGE, 0);
        builder.define(END, new Vector3f());
        builder.define(MANIFOLD, false);
    }

    public void configure(ServerPlayer owner, LivingEntity caster, UUID source, Spell spell, Vec3 at,
                          LivingEntity target, int tier, float damage, boolean manual) {
        ownerId = owner.getUUID(); sourceId = source; casterId = caster.getUUID();
        targetId = target == null ? null : target.getUUID(); this.damage = damage; this.manual = manual;
        entityData.set(KIND, spell.ordinal()); entityData.set(TIER, tier);
        setPos(spell == Spell.LANCE ? caster.getEyePosition() : at);
        entityData.set(END, at.subtract(position()).toVector3f());
    }

    public void setManifoldState(boolean manifold, boolean secondaryPillar) {
        entityData.set(MANIFOLD, manifold);
        this.secondary = secondaryPillar;
    }

    public boolean isSecondary() { return secondary; }
    public boolean isManifold() { return entityData.get(MANIFOLD); }
    public UUID ownerId() { return ownerId; }
    public UUID sourceId() { return sourceId; }
    public UUID casterId() { return casterId; }
    public Spell spell() { return Spell.values()[entityData.get(KIND)]; }
    public int tier() { return entityData.get(TIER); }
    public int age() { return age; }
    public Vector3f end() { return entityData.get(END); }

    public double radius() {
        if (spell() == Spell.CATACLYSM) {
            return 4.0 + tier();
        }
        double base = 3.2 + tier() * 0.65;
        return isManifold() ? base * 1.6 : base;
    }

    private int effectiveLifetime() {
        if (spell() == Spell.CATACLYSM && tier() >= 3) {
            // Lv3+ 天柱落地后留下持续 3 秒（60 tick）的重力塌陷减速坑
            return spell().windup() + (tier() >= 5 ? 92 : 60);
        }
        return spell().lifetime();
    }

    @Override public AABB getBoundingBoxForCulling() {
        if (spell() == Spell.LANCE) return new AABB(position(), position().add(new Vec3(end()))).inflate(0.4);
        double radius = radius();
        return new AABB(getX() - radius, getY(), getZ() - radius,
                getX() + radius, getY() + (spell() == Spell.CATACLYSM ? 38 : radius + 4), getZ() + radius);
    }

    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 128 * 128; }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (data.equals(AGE)) age = entityData.get(AGE);
    }

    @Override public void tick() {
        super.tick(); age++;
        if (level().isClientSide()) return;
        if (age % 4 == 0) entityData.set(AGE, age);
        ServerLevel level = (ServerLevel) level();
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        Entity caster = level.getEntity(casterId);
        int maxAge = effectiveLifetime();
        if (owner == null || !owner.isAlive() || owner.level() != level || caster == null || !caster.isAlive()
                || ArcaneArts.find(owner, sourceId) == null || age >= maxAge) {
            if (owner != null && caster != null && spell() == Spell.GRAVITY && tier() >= 5 && age >= maxAge) {
                slamGravityCollapse(level, owner, caster);
            }
            discard();
            return;
        }
        if (spell() == Spell.LANCE) {
            if (age == spell().windup()) lance(owner, caster);
        } else if (age >= spell().windup()) {
            if (spell() == Spell.GRAVITY && age % 2 == 0) {
                area(owner, caster, age % 20 == spell().windup() % 20);
            } else if (spell() == Spell.CATACLYSM) {
                if (age == spell().windup()) {
                    area(owner, caster, true);
                } else if (tier() >= 3 && age % 5 == 0) {
                    tickCataclysmCrater(level, owner, caster, age % 20 == 0 && tier() >= 5);
                }
            }
        }
        if (age == spell().windup()) level.playSound(null, blockPosition(), spell() == Spell.CATACLYSM
                        ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, spell() == Spell.CATACLYSM ? (secondary ? 1.0f : 1.8f) : 0.65f,
                spell() == Spell.GRAVITY ? 0.65f : 1.2f);
    }

    private void lance(ServerPlayer owner, Entity caster) {
        Entity candidate = targetId == null ? null : ((ServerLevel) level()).getEntity(targetId);
        if (!(candidate instanceof LivingEntity target) || !valid(owner, target)
                || caster.distanceToSqr(target) > 32 * 32 || !ArcaneRuntime.clearLine(caster, caster.getEyePosition(), target.getEyePosition())) return;
        setPos(caster.getEyePosition());
        entityData.set(END, target.getEyePosition().subtract(position()).toVector3f());
        hit(owner, caster, target);
    }

    private void area(ServerPlayer owner, Entity caster, boolean damaging) {
        double radius = radius();
        double height = spell() == Spell.CATACLYSM ? 36 : (tier() >= 3 ? Math.max(12.0, radius * 1.6) : 4.5);
        var targets = level().getEntitiesOfClass(LivingEntity.class,
                new AABB(getX() - radius, getY() - 2, getZ() - radius, getX() + radius, getY() + height, getZ() + radius),
                target -> valid(owner, target));
        targets.sort(Comparator.comparingDouble(target -> target.distanceToSqr(position())));
        long now = level().getGameTime();
        for (LivingEntity target : targets.stream().limit(32).toList()) {
            Vec3 delta = target.position().subtract(position());
            if (delta.horizontalDistanceSqr() > radius * radius
                    || !ArcaneRuntime.clearLine(caster, position().add(0, 0.65, 0), target.getBoundingBox().getCenter())) continue;
            if (spell() == Spell.GRAVITY) {
                target.getPersistentData().putLong(ConquestEncounterMechanics.GRAVITY_LOCKED_UNTIL_KEY, now + 10L);
                Vec3 pull = position().add(0, 0.25, 0).subtract(target.position());
                if (pull.lengthSqr() > 0.08) {
                    Vec3 currentVel = target.getDeltaMovement();
                    double pullPower = Math.min(0.22, pull.length() * (isManifold() ? 0.055 : 0.04));
                    Vec3 nextVel = currentVel.multiply(0.62, 0.85, 0.62).add(pull.normalize().scale(pullPower));
                    // Lv3+ 强制拽落高空飞行怪禁飞接地
                    if (tier() >= 3 && !target.onGround()) {
                        nextVel = new Vec3(nextVel.x, Math.min(nextVel.y - 0.38, -0.35), nextVel.z);
                    }
                    target.setDeltaMovement(nextVel);
                }
                target.hurtMarked = true;
            }
            if (damaging) {
                if (spell() == Spell.CATACLYSM && target instanceof Mob mob) {
                    ConquestEncounterMechanics.shatterEliteShield(mob, owner, 120);
                }
                if (hit(owner, caster, target) && spell() == Spell.CATACLYSM) {
                    double kbScale = 0.08 + tier() * 0.035;
                    double lift = 0.42 + tier() * 0.07;
                    target.push(delta.x * kbScale, lift, delta.z * kbScale);
                    target.hurtMarked = true;
                }
            }
        }
    }

    /** Lv3+ 天坠余波：3 秒内牵引并减速熔坑内敌人（Lv5 附带余烬灼烧）。 */
    private void tickCataclysmCrater(ServerLevel level, ServerPlayer owner, Entity caster, boolean burnTick) {
        double craterRadius = radius() * 0.85;
        level.sendParticles(ParticleTypes.PORTAL, getX(), getY() + 0.25, getZ(), 8,
                craterRadius * 0.45, 0.15, craterRadius * 0.45, 0.08);
        if (tier() >= 5) {
            level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 0.2, getZ(), 3,
                    craterRadius * 0.35, 0.1, craterRadius * 0.35, 0.02);
        }
        var targets = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(getX() - craterRadius, getY() - 1.5, getZ() - craterRadius,
                        getX() + craterRadius, getY() + 3.5, getZ() + craterRadius),
                target -> valid(owner, target));
        for (LivingEntity target : targets) {
            Vec3 pull = position().subtract(target.position());
            if (pull.horizontalDistanceSqr() > craterRadius * craterRadius) continue;
            if (pull.horizontalDistanceSqr() > 0.15) {
                Vec3 horiz = new Vec3(pull.x, 0, pull.z).normalize().scale(0.09);
                target.setDeltaMovement(target.getDeltaMovement().add(horiz.x, -0.05, horiz.z));
                target.hurtMarked = true;
            }
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 1, true, false));
            if (burnTick) {
                RuleDamageDealer.dealWithOwnCooldown(owner, target, ArsenalDamageTypes.ARCANE, damage * 0.15F);
            }
        }
    }

    /** Lv5 引力织场收束：结束瞬间将聚拢怪群向中心猛烈对撞并眩晕 2 秒（40 tick）。 */
    private void slamGravityCollapse(ServerLevel level, ServerPlayer owner, Entity caster) {
        double radius = radius();
        level.sendParticles(ParticleTypes.SONIC_BOOM, getX(), getY() + 0.8, getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.6, getZ(), 24, 0.6, 0.4, 0.6, 0.12);
        level.playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 1.3F);

        var targets = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(getX() - radius, getY() - 2, getZ() - radius,
                        getX() + radius, getY() + Math.max(8.0, radius), getZ() + radius),
                target -> valid(owner, target));
        for (LivingEntity target : targets) {
            Vec3 pull = position().add(0, 0.2, 0).subtract(target.position());
            if (pull.horizontalDistanceSqr() > radius * radius) continue;
            Vec3 slam = pull.lengthSqr() > 0.05 ? pull.normalize().scale(0.55) : Vec3.ZERO;
            target.setDeltaMovement(slam.x, -0.25, slam.z);
            target.hurtMarked = true;
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 4, true, true));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 1, true, false));
            RuleDamageDealer.dealWithOwnCooldown(owner, target, ArsenalDamageTypes.ARCANE,
                    SpellDamageAmplifier.amplify(owner, target, damage * 0.65F));
        }
    }

    private boolean valid(ServerPlayer owner, LivingEntity target) {
        boolean primary = manual && target.getUUID().equals(targetId);
        return RangedWeaponRuntime.canDamage(owner, target, primary, primary);
    }

    private boolean hit(ServerPlayer owner, Entity caster, LivingEntity target) {
        boolean hit = RuleDamageDealer.dealWithOwnCooldown(owner, target, ArsenalDamageTypes.ARCANE,
                SpellDamageAmplifier.amplify(owner, target, damage));
        if (hit && caster instanceof ArcaneIncarnationEntity projection && target instanceof Mob mob) mob.setTarget(projection);
        return hit;
    }

    @Override public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide()) ArcaneRuntime.removed(this);
    }

    @Override public boolean isPickable() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
