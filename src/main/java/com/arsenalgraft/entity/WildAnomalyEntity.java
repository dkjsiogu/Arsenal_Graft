package com.arsenalgraft.entity;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.integration.spell.ManaAccess;
import com.arsenalgraft.item.SealedGraftPodItem;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.world.WildFieldSitePlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * 维度反制改造体（非人形）：维度感知到外来改造者的存在后，强行对本土生物/构装体植入反制器官
 * 而诞生的免疫猎手；精英个体会根据玩家的当前主力路线动态挂载可见的 3D 反制模块。
 */
public class WildAnomalyEntity extends Monster {
    public enum AnimState {
        IDLE,
        WINDUP,
        STRIKE,
        POUNCE,
        CAST_BEAM,
        COUNTER_GRAFT
    }

    /** 维度强行植入的四大针对性反制改造部件：专克机械、血肉、魔法与高机动飞行流派。 */
    public enum CounterModule {
        NONE("none"),
        SHATTER_CLAMP("shatter_clamp"),
        CLOT_NEEDLE("clot_needle"),
        ARCANE_DAMPENER("arcane_dampener"),
        WING_SHEAR("wing_shear");

        private final String id;

        CounterModule(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return "counter_module.arsenalgraft." + id;
        }
    }

    private static final EntityDataAccessor<Integer> DATA_ANIM_STATE =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ANIM_TICK =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_HOSTILE_LOCKED =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_COUNTER_MODULE =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_COUNTER_ELITE =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SHEAR_EXPOSED =
            SynchedEntityData.defineId(WildAnomalyEntity.class, EntityDataSerializers.BOOLEAN);

    private static final TagKey<DamageType> NEOFORGE_IS_MAGIC = TagKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("neoforge", "is_magic"));
    private static final int STRIDER_SPECIAL_INTERVAL = 85;
    private static final int STALKER_SPECIAL_INTERVAL = 95;
    private static final int SENTINEL_SPECIAL_INTERVAL = 85;
    private static final int CRAB_SPECIAL_INTERVAL = 80;
    private static final int RAY_SPECIAL_INTERVAL = 85;
    private final WildAnomalySpec spec;
    private int lastSpecialTick = -1000;
    private boolean pounceHitPending = false;
    private boolean adaptedToPlayer = false;
    private boolean eliteScaled = false;
    private int recoilCooldownTick = -100;
    private int shearExposedUntil = -100;
    private int clientAnimStartTick = 0;

    public WildAnomalyEntity(EntityType<? extends WildAnomalyEntity> type, Level level, WildAnomalySpec spec) {
        super(type, level);
        this.spec = spec;
        // Mob.<init> 会先回调 registerGoals()，因此依赖 spec 的战斗目标必须在 this.spec 赋值后注册！
        if (level != null && !level.isClientSide && !spec.hovering()) {
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15D, true));
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ANIM_STATE, AnimState.IDLE.ordinal());
        builder.define(DATA_ANIM_TICK, 0);
        builder.define(DATA_HOSTILE_LOCKED, false);
        builder.define(DATA_COUNTER_MODULE, CounterModule.NONE.ordinal());
        builder.define(DATA_COUNTER_ELITE, false);
        builder.define(DATA_SHEAR_EXPOSED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.85D));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public boolean fireImmune() {
        return spec == WildAnomalySpec.PYROCLAST_CRAB || super.fireImmune();
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (spec.hovering()) {
            tickHovering();
        }
        if (!level().isClientSide) {
            updateHostileLock();
            boolean exposed = tickCount <= shearExposedUntil;
            if (entityData.get(DATA_SHEAR_EXPOSED) != exposed) {
                entityData.set(DATA_SHEAR_EXPOSED, exposed);
            }
            if (animState() != AnimState.IDLE && tickCount - entityData.get(DATA_ANIM_TICK) > 20) {
                triggerAnim(AnimState.IDLE);
            }
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        updateHostileLock();
        ServerLevel level = (ServerLevel) level();
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }
        if (target instanceof ServerPlayer player) {
            var mods = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
            if (!adaptedToPlayer) {
                CounterModule counter = selectCounterForPlayer(player, mods, spec, isCounterElite());
                if (counter != CounterModule.NONE) {
                    adaptedToPlayer = true;
                    if (isCounterElite() || random.nextFloat() < 0.50F) {
                        applyCounterGraft(counter, true, player);
                    }
                }
            } else if (!isCounterElite() && counterModule() == CounterModule.NONE
                    && getHealth() <= getMaxHealth() * 0.65F) {
                // 战场半血紧急维度适应：原本开局抽签未觉醒反制的野生个体在跌破 65% 血量后当场爆环反制！
                CounterModule emergency = selectCounterForPlayer(player, mods, spec, false);
                if (emergency != CounterModule.NONE) {
                    applyCounterGraft(emergency, false, player);
                }
            }
        }
        getLookControl().setLookAt(target, 30.0F, 30.0F);
        switch (spec) {
            case SCRAP_STRIDER -> tickScrapStrider(level, target);
            case OSSUARY_STALKER -> tickOssuaryStalker(level, target);
            case ASTROLABE_SENTINEL -> tickAstrolabeSentinel(level, target);
            case PYROCLAST_CRAB -> tickPyroclastCrab(level, target);
            case PHASE_RAY -> tickPhaseRay(level, target);
        }
    }

    private void tickScrapStrider(ServerLevel level, LivingEntity target) {
        double distance = distanceTo(target);
        if (animState() == AnimState.WINDUP && animAge(0.0F) >= 10.0F) {
            triggerAnim(AnimState.STRIKE);
            Vec3 direction = horizontalDirectionTo(target);
            setDeltaMovement(getDeltaMovement().add(direction.x * 0.52D, 0.12D, direction.z * 0.52D));
            doHurtTarget(target);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                    getX() + direction.x, getY() + 0.9D, getZ() + direction.z,
                    12, 0.35D, 0.25D, 0.35D, 0.08D);
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.CHAIN_ARC,
                    getX(), getY() + 0.8D, getZ(), (float) direction.x, 0.05F, (float) direction.z,
                    1.8F, 0.8F, 0xE6953E, 1, 12);
            level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK,
                    SoundSource.HOSTILE, 0.75F, 1.15F);
            return;
        }
        if (animState() == AnimState.IDLE && distance <= 4.8D
                && tickCount - lastSpecialTick >= STRIDER_SPECIAL_INTERVAL) {
            lastSpecialTick = tickCount;
            triggerAnim(AnimState.WINDUP);
            level.playSound(null, blockPosition(), SoundEvents.COPPER_BULB_TURN_ON,
                    SoundSource.HOSTILE, 0.65F, 1.0F);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                    getX(), getY() + 0.8D, getZ(), 5, 0.24D, 0.3D, 0.24D, 0.04D);
        }
    }

    private void tickOssuaryStalker(ServerLevel level, LivingEntity target) {
        double distance = distanceTo(target);
        if (animState() == AnimState.POUNCE && pounceHitPending && distance <= 2.65D) {
            pounceHitPending = false;
            if (target.hurt(damageSources().mobAttack(this), (float) (spec.attackDamage() * 1.35D))) {
                applyCounterOnHit(level, target);
            }
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                    8, 0.35D, 0.25D, 0.35D, 0.08D);
        }
        if (animState() == AnimState.WINDUP && animAge(0.0F) >= 12.0F) {
            triggerAnim(AnimState.POUNCE);
            pounceHitPending = true;
            Vec3 direction = horizontalDirectionTo(target);
            setDeltaMovement(direction.x * 0.85D, 0.42D, direction.z * 0.85D);
            level.sendParticles(ParticleTypes.CRIMSON_SPORE,
                    getX(), getY() + 0.8D, getZ(), 10, 0.35D, 0.25D, 0.35D, 0.02D);
            level.playSound(null, blockPosition(), SoundEvents.WOLF_GROWL,
                    SoundSource.HOSTILE, 0.8F, 0.8F);
            return;
        }
        if (animState() == AnimState.IDLE) {
            pounceHitPending = false;
        }
        if (animState() == AnimState.IDLE && onGround() && distance >= 3.0D && distance <= 8.5D
                && tickCount - lastSpecialTick >= STALKER_SPECIAL_INTERVAL) {
            lastSpecialTick = tickCount;
            triggerAnim(AnimState.WINDUP);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR,
                    SoundSource.HOSTILE, 0.35F, 0.72F);
        }
    }

    private void tickAstrolabeSentinel(ServerLevel level, LivingEntity target) {
        double distance = distanceTo(target);
        if (distance < 5.0D) {
            Vec3 away = horizontalDirectionFrom(target);
            setDeltaMovement(getDeltaMovement().add(away.x * 0.035D, 0.0D, away.z * 0.035D));
        } else if (distance > 12.0D) {
            getNavigation().moveTo(target, 1.1D);
        }
        if (animState() == AnimState.WINDUP && animAge(0.0F) >= 14.0F) {
            triggerAnim(AnimState.CAST_BEAM);
            Vec3 origin = position().add(0.0D, getBbHeight() * 0.5D, 0.0D);
            Vec3 aimPos = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
            Vec3 direction = aimPos.subtract(origin);
            double fullLen = Math.min(14.5D, direction.length());
            Vec3 normalized = direction.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : direction.normalize();
            var blockHit = level.clip(new net.minecraft.world.level.ClipContext(
                    origin, origin.add(normalized.scale(fullLen)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, this));
            double beamLen = blockHit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    ? origin.distanceTo(blockHit.getLocation()) : fullLen;
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                    origin.x, origin.y, origin.z,
                    (float) normalized.x, (float) normalized.y, (float) normalized.z,
                    (float) beamLen, 1.0F, 0xA890FF, 1, 16);
            if (isBeamHitValid(target.isAlive(), distanceTo(target), hasLineOfSight(target))) {
                if (target.hurt(level.damageSources().indirectMagic(this, this), 5.5F)) {
                    applyCounterOnHit(level, target);
                }
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, true, true));
                level.sendParticles(ParticleTypes.ENCHANT,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        12, 0.45D, 0.45D, 0.45D, 0.15D);
            }
            return;
        }
        if (animState() == AnimState.IDLE && distance >= 5.0D && distance <= 12.0D
                && hasLineOfSight(target) && tickCount - lastSpecialTick >= SENTINEL_SPECIAL_INTERVAL) {
            lastSpecialTick = tickCount;
            triggerAnim(AnimState.WINDUP);
            level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.HOSTILE, 0.8F, 1.2F);
            level.sendParticles(ParticleTypes.ENCHANT,
                    getX(), getY() + getBbHeight() * 0.5D, getZ(),
                    10, 0.4D, 0.5D, 0.4D, 0.1D);
        }
    }

    private void tickPyroclastCrab(ServerLevel level, LivingEntity target) {
        double distance = distanceTo(target);
        if (animState() == AnimState.WINDUP && animAge(0.0F) >= 12.0F) {
            triggerAnim(AnimState.STRIKE);
            Vec3 forward = horizontalDirectionTo(target);
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                    getX(), getY() + 0.35D, getZ(), 0.0F, 1.0F, 0.0F,
                    4.5F, 1.0F, 0xFF6B24, 1, 18);
            level.sendParticles(ParticleTypes.FLAME,
                    getX() + forward.x * 0.9D, getY() + 0.45D, getZ() + forward.z * 0.9D,
                    22, 1.6D, 0.35D, 1.6D, 0.08D);
            level.sendParticles(ParticleTypes.LAVA,
                    getX(), getY() + 0.55D, getZ(), 10, 0.9D, 0.35D, 0.9D, 0.04D);
            level.playSound(null, blockPosition(), SoundEvents.BLAZE_SHOOT,
                    SoundSource.HOSTILE, 0.95F, 0.72F);
            level.playSound(null, blockPosition(), SoundEvents.ANVIL_LAND,
                    SoundSource.HOSTILE, 0.45F, 0.65F);
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                    getBoundingBox().inflate(4.5D, 2.0D, 4.5D),
                    e -> e.isAlive() && e != this && (e == target
                            || (e instanceof Player p && !p.isCreative() && !p.isSpectator())))) {
                if (distanceToSqr(victim) > 4.5D * 4.5D) continue;
                Vec3 toVictim = horizontalDirectionTo(victim);
                if (victim != target && forward.dot(toVictim) < -0.15D) continue;
                if (victim.hurt(level.damageSources().indirectMagic(this, this), (float) spec.attackDamage())) {
                    victim.igniteForSeconds(3.0F);
                    applyCounterOnHit(level, victim);
                }
            }
            return;
        }
        if (animState() == AnimState.IDLE && distance <= 5.5D
                && tickCount - lastSpecialTick >= CRAB_SPECIAL_INTERVAL) {
            lastSpecialTick = tickCount;
            triggerAnim(AnimState.WINDUP);
            level.playSound(null, blockPosition(), SoundEvents.BLAZE_AMBIENT,
                    SoundSource.HOSTILE, 0.85F, 0.80F);
            level.sendParticles(ParticleTypes.FLAME,
                    getX(), getY() + 0.65D, getZ(), 8, 0.45D, 0.3D, 0.45D, 0.04D);
        }
    }

    private void tickPhaseRay(ServerLevel level, LivingEntity target) {
        double distance = distanceTo(target);
        if (distance < 6.0D) {
            Vec3 away = horizontalDirectionFrom(target);
            setDeltaMovement(getDeltaMovement().add(away.x * 0.04D, 0.0D, away.z * 0.04D));
        } else if (distance > 13.0D) {
            Vec3 toward = horizontalDirectionTo(target);
            setDeltaMovement(getDeltaMovement().add(toward.x * 0.045D, 0.0D, toward.z * 0.045D));
        }
        if (animState() == AnimState.WINDUP && animAge(0.0F) >= 14.0F) {
            triggerAnim(AnimState.CAST_BEAM);
            Vec3 toTargetHoriz = horizontalDirectionTo(target);
            Vec3 sideDir = new Vec3(-toTargetHoriz.z, 0.0D, toTargetHoriz.x);
            double sign = ((tickCount / RAY_SPECIAL_INTERVAL) % 2 == 0) ? 1.0D : -1.0D;
            Vec3 firstShift = sideDir.scale(2.5D * sign);
            Vec3 altShift = sideDir.scale(-2.5D * sign);
            if (canPhaseBlinkTo(level, firstShift)) {
                teleportTo(getX() + firstShift.x, getY(), getZ() + firstShift.z);
            } else if (canPhaseBlinkTo(level, altShift)) {
                teleportTo(getX() + altShift.x, getY(), getZ() + altShift.z);
            }
            Vec3 origin = position().add(0.0D, getBbHeight() * 0.5D, 0.0D);
            Vec3 aimPos = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
            Vec3 direction = aimPos.subtract(origin);
            double fullLen = Math.min(14.5D, direction.length());
            Vec3 normalized = direction.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : direction.normalize();
            var blockHit = level.clip(new net.minecraft.world.level.ClipContext(
                    origin, origin.add(normalized.scale(fullLen)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, this));
            double beamLen = blockHit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    ? origin.distanceTo(blockHit.getLocation()) : fullLen;
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                    origin.x, origin.y, origin.z,
                    (float) normalized.x, (float) normalized.y, (float) normalized.z,
                    (float) beamLen, 1.0F, 0xC87AFF, 1, 16);
            if (isBeamHitValid(target.isAlive(), distanceTo(target), hasLineOfSight(target))) {
                if (target.hurt(level.damageSources().indirectMagic(this, this), (float) spec.attackDamage())) {
                    applyCounterOnHit(level, target);
                }
                // horizontalDirectionFrom(target) = (this - target).normalize()，即朝向鳐鱼的内向虚空牵引。
                Vec3 pull = horizontalDirectionFrom(target).scale(0.28D);
                target.push(pull.x, 0.04D, pull.z);
                target.hurtMarked = true;
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 0, true, true));
                level.sendParticles(ParticleTypes.PORTAL,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        14, 0.45D, 0.45D, 0.45D, 0.16D);
            } else if (counterModule() == CounterModule.WING_SHEAR) {
                // 玩家躲进掩体或拉出射程使光束落空 → 触发 40 tick 棱鳍过载暴露窗口（易伤 +25%！）
                shearExposedUntil = tickCount + 40;
                entityData.set(DATA_SHEAR_EXPOSED, true);
                level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK,
                        SoundSource.HOSTILE, 0.85F, 1.55F);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        getX(), getY() + getBbHeight() * 0.6D, getZ(), 14, 0.55D, 0.45D, 0.55D, 0.12D);
            }
            return;
        }
        if (animState() == AnimState.IDLE && distance >= 4.0D && distance <= 13.5D
                && hasLineOfSight(target) && tickCount - lastSpecialTick >= RAY_SPECIAL_INTERVAL) {
            lastSpecialTick = tickCount;
            triggerAnim(AnimState.WINDUP);
            level.playSound(null, blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.HOSTILE, 0.45F, 1.35F);
            level.sendParticles(ParticleTypes.PORTAL,
                    getX(), getY() + getBbHeight() * 0.5D, getZ(),
                    10, 0.45D, 0.45D, 0.45D, 0.12D);
        }
    }

    private boolean canPhaseBlinkTo(ServerLevel level, Vec3 shift) {
        BlockPos destPos = BlockPos.containing(getX() + shift.x, getY(), getZ() + shift.z);
        if (!level.hasChunkAt(destPos)) return false;
        if (!level.noCollision(this, getBoundingBox().move(shift))) return false;
        BlockPos.MutableBlockPos cursor = destPos.mutable();
        for (int i = 0; i < 10; i++) {
            cursor.move(0, -1, 0);
            if (!level.getBlockState(cursor).isAir()) {
                return true;
            }
        }
        return false;
    }

    private void tickHovering() {
        // 稳定浮空高度带（末地虚空鳐下探 6 格无实心方块时稳住当前高度，绝不坠入虚空）
        setNoGravity(true);
        if (spec == WildAnomalySpec.PHASE_RAY) {
            boolean foundFloor = false;
            double floorY = getY() - 1.85D;
            BlockPos.MutableBlockPos cursor = blockPosition().mutable();
            for (int i = 0; i < 6; i++) {
                cursor.move(0, -1, 0);
                if (!level().getBlockState(cursor).isAir()) {
                    floorY = cursor.getY() + 1.0D;
                    foundFloor = true;
                    break;
                }
            }
            double desiredY = foundFloor ? floorY + 1.85D : getY();
            double correction = foundFloor ? Mth.clamp((desiredY - getY()) * 0.08D, -0.10D, 0.10D) : 0.0D;
            Vec3 velocity = getDeltaMovement();
            setDeltaMovement(velocity.x * 0.98D, correction, velocity.z * 0.98D);
            fallDistance = 0.0F;
            return;
        }
        int surfaceY = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ());
        double floorY = surfaceY;
        if (getY() < surfaceY - 4.0D) {
            BlockPos.MutableBlockPos cursor = blockPosition().mutable();
            for (int i = 0; i < 6; i++) {
                if (!level().getBlockState(cursor).isAir()) {
                    floorY = cursor.getY() + 1.0D;
                    break;
                }
                cursor.move(0, -1, 0);
            }
        }
        double desiredY = floorY + 1.65D;
        double correction = Mth.clamp((desiredY - getY()) * 0.08D, -0.10D, 0.10D);
        Vec3 velocity = getDeltaMovement();
        setDeltaMovement(velocity.x * 0.98D, correction, velocity.z * 0.98D);
        fallDistance = 0.0F;
    }

    private Vec3 horizontalDirectionTo(LivingEntity target) {
        Vec3 direction = target.position().subtract(position());
        Vec3 horizontal = new Vec3(direction.x, 0.0D, direction.z);
        return horizontal.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : horizontal.normalize();
    }

    private Vec3 horizontalDirectionFrom(LivingEntity target) {
        Vec3 direction = position().subtract(target.position());
        Vec3 horizontal = new Vec3(direction.x, 0.0D, direction.z);
        return horizontal.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : horizontal.normalize();
    }

    private void updateHostileLock() {
        entityData.set(DATA_HOSTILE_LOCKED, getTarget() != null && getTarget().isAlive());
    }

    public WildAnomalySpec anomalySpec() {
        return spec;
    }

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

    public float animAge(float partialTick) {
        int start = level().isClientSide ? clientAnimStartTick : entityData.get(DATA_ANIM_TICK);
        return Math.max(0.0F, tickCount + partialTick - start);
    }

    public boolean isHostileLocked() {
        return entityData.get(DATA_HOSTILE_LOCKED);
    }

    public void triggerAnim(AnimState state) {
        entityData.set(DATA_ANIM_STATE, (state == null ? AnimState.IDLE : state).ordinal());
        entityData.set(DATA_ANIM_TICK, tickCount);
    }

    public CounterModule counterModule() {
        int ordinal = entityData.get(DATA_COUNTER_MODULE);
        CounterModule[] values = CounterModule.values();
        return ordinal < 0 || ordinal >= values.length ? CounterModule.NONE : values[ordinal];
    }

    public boolean isCounterElite() {
        return entityData.get(DATA_COUNTER_ELITE);
    }

    public boolean isShearExposed() {
        return level().isClientSide ? entityData.get(DATA_SHEAR_EXPOSED) : tickCount <= shearExposedUntil;
    }

    public static boolean isBeamHitValid(boolean targetAlive, double distance, boolean hasLineOfSight) {
        return targetAlive && distance <= 14.5D && hasLineOfSight;
    }

    public static ResourceLocation counterOrganTemplate(CounterModule module) {
        if (module == null) return null;
        return switch (module) {
            case SHATTER_CLAMP -> ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "counter_shatter_clamp");
            case CLOT_NEEDLE -> ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "counter_clot_needle");
            case ARCANE_DAMPENER -> ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "counter_arcane_dampener");
            case WING_SHEAR -> ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "counter_wing_shear");
            case NONE -> null;
        };
    }

    public static CounterModule defaultCounterFor(WildAnomalySpec spec) {
        if (spec == null) return CounterModule.SHATTER_CLAMP;
        if (spec == WildAnomalySpec.PHASE_RAY) return CounterModule.WING_SHEAR;
        return switch (spec.route()) {
            case MECHANICAL -> CounterModule.SHATTER_CLAMP;
            case FLESH -> CounterModule.CLOT_NEEDLE;
            case MAGIC -> CounterModule.ARCANE_DAMPENER;
            default -> CounterModule.SHATTER_CLAMP;
        };
    }

    public static boolean isFlightOrMobilityOrgan(ResourceLocation id, java.util.Set<String> tags) {
        String path = id == null ? "" : id.getPath().toLowerCase(Locale.ROOT);
        return path.equals("void_wings") || path.equals("arcane_wings")
                || path.equals("wing_membrane_scapula") || path.equals("aether_phase_engine")
                || path.equals("aether_phase_time_field") || path.equals("counter_wing_shear");
    }

    public static boolean shouldSelectWingShear(boolean isEndOrPhaseRay, boolean isFlyingOrGliding,
                                                boolean hasFlightOrMobilityLoadout, boolean highSpeed) {
        return isEndOrPhaseRay && (isFlyingOrGliding || hasFlightOrMobilityLoadout || highSpeed);
    }

    public CounterModule selectCounterForPlayer(ServerPlayer player,
                                                Iterable<InstalledModification> mods,
                                                WildAnomalySpec fallbackSpec,
                                                boolean forceElite) {
        boolean endOrRay = fallbackSpec == WildAnomalySpec.PHASE_RAY || level().dimension().equals(Level.END);
        boolean flying = player.getAbilities().flying || player.isFallFlying();
        boolean highSpeed = player.isSprinting() || player.getDeltaMovement().horizontalDistanceSqr() > 0.045D;
        boolean hasFlightOrgan = false;
        int mobilityTags = 0;
        if (mods != null) {
            for (InstalledModification mod : mods) {
                if (mod == null || !mod.isActive()) continue;
                var template = mod.getTemplate();
                var tags = template == null ? java.util.Set.<String>of() : template.getTags();
                if (isFlightOrMobilityOrgan(mod.getTemplateId(), tags)) {
                    hasFlightOrgan = true;
                    break;
                }
                if (tags.contains("mobility")) mobilityTags++;
            }
        }
        if (shouldSelectWingShear(endOrRay, flying, hasFlightOrgan || mobilityTags >= 2, highSpeed)) {
            return CounterModule.WING_SHEAR;
        }
        return selectCounterFor(mods, fallbackSpec, forceElite);
    }

    /** 根据玩家当前已植入器官的主导路线，决定维度应植入何种针对性反制模块。 */
    public static CounterModule selectCounterFor(Iterable<InstalledModification> mods,
                                                 WildAnomalySpec fallbackSpec,
                                                 boolean forceElite) {
        java.util.List<BodyRoute> routes = new java.util.ArrayList<>();
        if (mods != null) {
            for (InstalledModification mod : mods) {
                if (mod == null || !mod.isActive()) continue;
                var template = mod.getTemplate();
                routes.add(template == null ? BodyRoute.GENERAL : template.getBodyProfile().route());
            }
        }
        return selectCounterForRoutes(routes, fallbackSpec, forceElite);
    }

    public static CounterModule selectCounterForRoutes(Iterable<BodyRoute> activeRoutes,
                                                       WildAnomalySpec fallbackSpec,
                                                       boolean forceElite) {
        int mech = 0, flesh = 0, magic = 0;
        if (activeRoutes != null) {
            for (BodyRoute route : activeRoutes) {
                if (route == null) continue;
                if (route == BodyRoute.MECHANICAL) mech++;
                else if (route == BodyRoute.FLESH) flesh++;
                else if (route == BodyRoute.MAGIC) magic++;
            }
        }
        int total = mech + flesh + magic;
        if (!forceElite && total < 1) {
            return CounterModule.NONE;
        }
        if (mech > flesh && mech > magic) return CounterModule.SHATTER_CLAMP;
        if (flesh > mech && flesh > magic) return CounterModule.CLOT_NEEDLE;
        if (magic > mech && magic > flesh) return CounterModule.ARCANE_DAMPENER;
        return defaultCounterFor(fallbackSpec);
    }

    /** 由维度为个体强行植入反制改造器官：提升血量、刷新称号并触发粒子与玩家警报。 */
    public void applyCounterGraft(CounterModule module, boolean elite, @Nullable ServerPlayer triggerPlayer) {
        CounterModule chosen = (module == null || module == CounterModule.NONE)
                ? defaultCounterFor(spec) : module;
        adaptedToPlayer = true;
        if (counterModule() == chosen && isCounterElite() == elite) {
            return;
        }
        entityData.set(DATA_COUNTER_MODULE, chosen.ordinal());
        entityData.set(DATA_COUNTER_ELITE, elite);
        triggerAnim(AnimState.COUNTER_GRAFT);
        if (elite && !eliteScaled) {
            eliteScaled = true;
            AttributeInstance maxHp = getAttribute(Attributes.MAX_HEALTH);
            if (maxHp != null) {
                maxHp.setBaseValue(spec.maxHealth() * 1.45D);
                setHealth(getMaxHealth());
            }
        }
        if (elite) {
            setCustomName(Component.translatable("entity.arsenalgraft.counter_elite.title",
                    getType().getDescription(), Component.translatable(chosen.translationKey())));
            setCustomNameVisible(true);
        }
        if (level() instanceof ServerLevel serverLevel) {
            int colorRgb = switch (chosen) {
                case SHATTER_CLAMP -> 0xFFAE38;
                case CLOT_NEEDLE -> 0x3EF2C8;
                case ARCANE_DAMPENER -> 0xC88EFF;
                case WING_SHEAR -> 0xB87BFF;
                case NONE -> 0xFFFFFF;
            };
            WorldVfxPacket.broadcast(serverLevel, WorldVfxPacket.Kind.PULSE_RING,
                    getX(), getY() + getBbHeight() * 0.6D, getZ(),
                    0.0F, 1.0F, 0.0F, 2.2F, 1.0F, colorRgb, 1, 18);
            serverLevel.playSound(null, blockPosition(), SoundEvents.BEACON_ACTIVATE,
                    SoundSource.HOSTILE, 0.75F, 1.35F);
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    getX(), getY() + getBbHeight() * 0.6D, getZ(), 14, 0.45D, 0.45D, 0.45D, 0.06D);
        }
        if (triggerPlayer != null) {
            triggerPlayer.displayClientMessage(
                    Component.translatable("message.arsenalgraft.counter_graft.adapted." + chosen.id()), true);
        }
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && target instanceof LivingEntity living && level() instanceof ServerLevel serverLevel) {
            applyCounterOnHit(serverLevel, living);
        }
        return hit;
    }

    private void applyCounterOnHit(ServerLevel level, LivingEntity target) {
        switch (counterModule()) {
            case SHATTER_CLAMP -> {
                target.hurt(level.damageSources().indirectMagic(this, this), 2.0F);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        8, 0.3D, 0.3D, 0.3D, 0.06D);
            }
            case CLOT_NEEDLE -> {
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0, true, true));
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, true, true));
                if (target.getAbsorptionAmount() > 0.0F) {
                    target.setAbsorptionAmount(Math.max(0.0F, target.getAbsorptionAmount() - 3.0F));
                }
                level.sendParticles(ParticleTypes.CRIMSON_SPORE,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        10, 0.35D, 0.3D, 0.35D, 0.03D);
            }
            case ARCANE_DAMPENER -> {
                ManaAccess.consume(target, 18.0F);
                com.arsenalgraft.energy.ArcaneEnergy.consume(target, 12.0D);
                level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK,
                        SoundSource.HOSTILE, 0.65F, 0.85F);
                level.sendParticles(ParticleTypes.WITCH,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        10, 0.35D, 0.35D, 0.35D, 0.04D);
            }
            case WING_SHEAR -> {
                // 温和重力锚定压制：不剥夺飞行权限、绝不把玩家推入虚空
                if (!target.onGround()) {
                    Vec3 vel = target.getDeltaMovement();
                    target.setDeltaMovement(vel.x * 0.85D, Math.min(vel.y, -0.32D), vel.z * 0.85D);
                    target.hurtMarked = true;
                }
                target.removeEffect(MobEffects.SLOW_FALLING);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 0, true, true));
                level.playSound(null, target.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                        SoundSource.HOSTILE, 0.55F, 1.45F);
                level.sendParticles(ParticleTypes.PORTAL,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        10, 0.35D, 0.35D, 0.35D, 0.10D);
            }
            case NONE -> {
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        CounterModule module = counterModule();
        boolean isMagicDamage = source.is(DamageTypeTags.WITCH_RESISTANT_TO)
                || source.is(NEOFORGE_IS_MAGIC)
                || source.is(ArsenalDamageTypes.ARCANE);
        if (module == CounterModule.ARCANE_DAMPENER && isMagicDamage) {
            amount *= 0.65F;
            if (level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ENCHANT,
                        getX(), getY() + getBbHeight() * 0.6D, getZ(), 8, 0.35D, 0.35D, 0.35D, 0.08D);
            }
        }
        if (module == CounterModule.WING_SHEAR && isShearExposed()) {
            amount *= 1.25F;
        }
        boolean damaged = super.hurt(source, amount);
        if (damaged && module == CounterModule.SHATTER_CLAMP && !isMagicDamage && amount >= 6.0F
                && tickCount - recoilCooldownTick >= 30
                && source.getEntity() instanceof LivingEntity attacker && distanceTo(attacker) <= 4.5D
                && level() instanceof ServerLevel serverLevel) {
            recoilCooldownTick = tickCount;
            attacker.hurt(serverLevel.damageSources().indirectMagic(this, this), 2.5F);
            serverLevel.playSound(null, blockPosition(), SoundEvents.COPPER_BULB_TURN_ON,
                    SoundSource.HOSTILE, 0.7F, 1.3F);
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.5D, attacker.getZ(),
                    10, 0.35D, 0.25D, 0.35D, 0.08D);
        }
        return damaged;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("CounterModule", counterModule().id());
        tag.putBoolean("CounterElite", isCounterElite());
        tag.putBoolean("AdaptedToPlayer", adaptedToPlayer);
        tag.putBoolean("EliteScaled", eliteScaled);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        String moduleId = tag.getString("CounterModule");
        CounterModule parsed = CounterModule.NONE;
        for (CounterModule candidate : CounterModule.values()) {
            if (candidate.id().equals(moduleId)) {
                parsed = candidate;
                break;
            }
        }
        entityData.set(DATA_COUNTER_MODULE, parsed.ordinal());
        entityData.set(DATA_COUNTER_ELITE, tag.getBoolean("CounterElite"));
        adaptedToPlayer = tag.getBoolean("AdaptedToPlayer");
        eliteScaled = tag.getBoolean("EliteScaled");
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    protected ResourceKey<LootTable> getDefaultLootTable() {
        return ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "entities/" + spec.entityId()));
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            return;
        }
        boolean playerCredit = recentlyHit || source.getEntity() instanceof Player || getKillCredit() instanceof Player;
        if (!playerCredit) {
            return;
        }
        // 维度反制精英必掉对应的反制器官密封培养舱（所见即所得！），普通个体 22% 掉落路线池
        boolean elite = isCounterElite();
        if (!elite && level.random.nextFloat() >= 0.22F) {
            return;
        }
        ResourceLocation counterId = elite ? counterOrganTemplate(counterModule()) : null;
        boolean outerDimension = spec == WildAnomalySpec.PYROCLAST_CRAB || spec == WildAnomalySpec.PHASE_RAY;
        if (elite && counterId != null && ModificationRegistry.getTemplate(counterId) != null) {
            spawnAtLocation(SealedGraftPodItem.create(counterId, outerDimension ? 2 : 1));
        } else {
            var pool = WildFieldSitePlacer.podPool(spec.siteType());
            var valid = pool.stream().filter(id -> ModificationRegistry.getTemplate(id) != null).toList();
            if (!valid.isEmpty()) {
                ResourceLocation templateId = valid.get(level.random.nextInt(valid.size()));
                spawnAtLocation(SealedGraftPodItem.create(templateId, elite && level.random.nextInt(4) == 0 ? 2 : 1));
            }
        }
        if (elite && level.random.nextFloat() < (outerDimension ? 0.50F : 0.35F)) {
            spawnAtLocation(new ItemStack(ArsenalGraft.GRAFT_RESONANT.get()));
        }
    }

    public static AttributeSupplier.Builder createAttributes(WildAnomalySpec spec) {
        double knockbackResistance = switch (spec) {
            case SCRAP_STRIDER -> 0.35D;
            case OSSUARY_STALKER -> 0.20D;
            case ASTROLABE_SENTINEL -> 0.50D;
            case PYROCLAST_CRAB -> 0.65D;
            case PHASE_RAY -> 0.40D;
        };
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, spec.maxHealth())
                .add(Attributes.MOVEMENT_SPEED, spec.movementSpeed())
                .add(Attributes.ATTACK_DAMAGE, spec.attackDamage())
                .add(Attributes.ARMOR, spec.armor())
                .add(Attributes.FOLLOW_RANGE, 24.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, knockbackResistance);
    }

    public static boolean checkAnomalySpawnRules(EntityType<WildAnomalyEntity> type, ServerLevelAccessor level,
                                                  MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        WildAnomalySpec spec = specForType(type);
        Holder<Biome> biome = level.getBiome(pos);
        if (spec == null || !matchesBiomePath(spec, biomePath(biome), pos.getY())) return false;
        ServerLevel sl = level.getLevel();
        if (spec == WildAnomalySpec.PHASE_RAY && sl != null && sl.dimension().equals(Level.END)) {
            var dragonFight = sl.getDragonFight();
            boolean dragonAlive = !sl.getDragons().isEmpty()
                    || (dragonFight != null && !dragonFight.hasPreviouslyKilledDragon());
            if (blockedByActiveDragon(pos.getX(), pos.getZ(), dragonAlive)) {
                return false;
            }
        }
        if (sl != null
                && ConquestSavedData.get(sl.getServer()).dimension(sl.dimension().location()).stage() == 0) {
            double cx = pos.getX() + 0.5D;
            double cy = pos.getY() + 0.5D;
            double cz = pos.getZ() + 0.5D;
            boolean hasModifiedPlayer = sl.players().stream()
                    .anyMatch(p -> !p.isSpectator() && !p.isCreative()
                            && p.distanceToSqr(cx, cy, cz) <= 96.0D * 96.0D
                            && p.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications()
                                    .stream().anyMatch(InstalledModification::isActive));
            if (!hasModifiedPlayer) return false;
        }
        if (spec == WildAnomalySpec.PYROCLAST_CRAB || spec == WildAnomalySpec.PHASE_RAY) {
            return level.getDifficulty() != Difficulty.PEACEFUL
                    && Mob.checkMobSpawnRules(type, level, spawnType, pos, random);
        }
        boolean vanillaRules = Monster.checkMonsterSpawnRules(type, level, spawnType, pos, random);
        if (spec == WildAnomalySpec.OSSUARY_STALKER && isPlains(biome)) {
            long time = level.dayTime() % 24000L;
            if (time >= 0L && time < 13000L) return false;
        }
        if (vanillaRules) return true;
        if (spec != WildAnomalySpec.ASTROLABE_SENTINEL) return false;
        int light = level.getRawBrightness(pos, 0);
        long time = level.dayTime() % 24000L;
        boolean night = time >= 13000L || time < 1000L;
        String path = biomePath(biome);
        boolean highBiome = containsAny(path, "mountain", "peak", "slope", "windswept");
        return light <= 9 && (highBiome || night);
    }

    public static boolean matchesBiome(WildAnomalySpec spec, Holder<Biome> biome) {
        return spec != null && matchesBiomePath(spec, biomePath(biome), 64);
    }

    /** 末地主岛屠龙战保护门控：主岛 160 格半径内且末影龙存活时禁刷虚空棱镜鳐。 */
    public static boolean blockedByActiveDragon(int x, int z, boolean hasLiveDragon) {
        return hasLiveDragon && ((long) x * x + (long) z * z < 160L * 160L);
    }

    public static boolean matchesBiomePath(WildAnomalySpec spec, String biomePath, int y) {
        if (spec == null || biomePath == null) return false;
        String path = biomePath.toLowerCase(Locale.ROOT);
        return switch (spec) {
            case SCRAP_STRIDER -> containsAny(path, "mountain", "peak", "hill", "badlands", "mesa", "stony",
                    "savanna", "desert") || (y < 52 && containsAny(path, "dripstone", "cavern", "cave"));
            case OSSUARY_STALKER -> containsAny(path, "forest", "taiga", "jungle", "swamp", "mangrove",
                    "dark_forest", "pale_garden", "lush_caves", "plains");
            case ASTROLABE_SENTINEL -> containsAny(path, "mountain", "peak", "slope", "meadow", "cherry",
                    "grove", "birch", "snowy", "windswept", "mushroom", "end");
            case PYROCLAST_CRAB -> containsAny(path, "nether", "crimson", "warped", "soul_sand", "basalt");
            case PHASE_RAY -> containsAny(path, "the_end", "end_highlands", "end_midlands",
                    "end_barrens", "small_end_islands");
        };
    }

    private static WildAnomalySpec specForType(EntityType<?> type) {
        if (type == null) return null;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (key == null || !ArsenalGraft.MODID.equals(key.getNamespace())) return null;
        for (WildAnomalySpec candidate : WildAnomalySpec.values()) {
            if (candidate.entityId().equals(key.getPath())) return candidate;
        }
        return null;
    }

    private static String biomePath(Holder<Biome> biome) {
        return biome == null ? "" : biome.unwrapKey().map(key -> key.location().getPath()).orElse("");
    }

    private static boolean isPlains(Holder<Biome> biome) {
        return biomePath(biome).toLowerCase(Locale.ROOT).contains("plains");
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }
}
