package com.arsenalgraft.entity;

import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.integration.spell.SpellDamageAmplifier;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

/** 术式实体具有可见前摇和有限存续期，实际命中仍受视线、阵营与原改造状态约束。 */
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
    private UUID ownerId = new UUID(0, 0), sourceId = ownerId, casterId = ownerId, targetId;
    private float damage;
    private int age;
    private boolean manual;

    public ArcaneSpellEntity(EntityType<? extends ArcaneSpellEntity> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, 0); builder.define(TIER, 1); builder.define(AGE, 0); builder.define(END, new Vector3f());
    }

    public void configure(ServerPlayer owner, LivingEntity caster, UUID source, Spell spell, Vec3 at,
                          LivingEntity target, int tier, float damage, boolean manual) {
        ownerId = owner.getUUID(); sourceId = source; casterId = caster.getUUID();
        targetId = target == null ? null : target.getUUID(); this.damage = damage; this.manual = manual;
        entityData.set(KIND, spell.ordinal()); entityData.set(TIER, tier);
        setPos(spell == Spell.LANCE ? caster.getEyePosition() : at);
        entityData.set(END, at.subtract(position()).toVector3f());
    }

    public UUID ownerId() { return ownerId; }
    public UUID sourceId() { return sourceId; }
    public UUID casterId() { return casterId; }
    public Spell spell() { return Spell.values()[entityData.get(KIND)]; }
    public int tier() { return entityData.get(TIER); }
    public int age() { return age; }
    public Vector3f end() { return entityData.get(END); }
    public double radius() { return spell() == Spell.CATACLYSM ? 4 + tier() : 3.2 + tier() * 0.65; }

    @Override public AABB getBoundingBoxForCulling() {
        if (spell() == Spell.LANCE) return new AABB(position(), position().add(new Vec3(end()))).inflate(0.4);
        double radius = radius();
        return new AABB(getX() - radius, getY(), getZ() - radius,
                getX() + radius, getY() + (spell() == Spell.CATACLYSM ? 38 : radius + 2), getZ() + radius);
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
        if (owner == null || !owner.isAlive() || owner.level() != level || caster == null || !caster.isAlive()
                || ArcaneArts.find(owner, sourceId) == null || age >= spell().lifetime()) { discard(); return; }
        if (spell() == Spell.LANCE) {
            if (age == spell().windup()) lance(owner, caster);
        } else if (age >= spell().windup()) {
            if (spell() == Spell.GRAVITY && age % 2 == 0) area(owner, caster, age % 20 == spell().windup() % 20);
            else if (age == spell().windup()) area(owner, caster, true);
        }
        if (age == spell().windup()) level.playSound(null, blockPosition(), spell() == Spell.CATACLYSM
                        ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, spell() == Spell.CATACLYSM ? 1.8f : 0.65f, spell() == Spell.GRAVITY ? 0.65f : 1.2f);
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
        double height = spell() == Spell.CATACLYSM ? 36 : 4;
        var targets = level().getEntitiesOfClass(LivingEntity.class,
                new AABB(getX() - radius, getY() - 2, getZ() - radius, getX() + radius, getY() + height, getZ() + radius),
                target -> valid(owner, target));
        targets.sort(Comparator.comparingDouble(target -> target.distanceToSqr(position())));
        for (LivingEntity target : targets.stream().limit(32).toList()) {
            Vec3 delta = target.position().subtract(position());
            if (delta.horizontalDistanceSqr() > radius * radius
                    || !ArcaneRuntime.clearLine(caster, position().add(0, 0.65, 0), target.getBoundingBox().getCenter())) continue;
            if (spell() == Spell.GRAVITY) {
                Vec3 pull = position().add(0, 0.3, 0).subtract(target.position());
                if (pull.lengthSqr() > 0.1) target.setDeltaMovement(target.getDeltaMovement().multiply(0.64, 0.9, 0.64)
                        .add(pull.normalize().scale(Math.min(0.16, pull.length() * 0.04))));
                target.hurtMarked = true;
            }
            if (damaging && hit(owner, caster, target) && spell() == Spell.CATACLYSM) {
                target.push(delta.x * 0.08, 0.45, delta.z * 0.08); target.hurtMarked = true;
            }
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
