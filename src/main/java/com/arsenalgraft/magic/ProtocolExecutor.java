package com.arsenalgraft.magic;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.ArcaneStatePacket;
import com.arsenalgraft.network.WorldVfxPacket;
import com.arsenalgraft.progression.ArsenalProgression;
import com.arsenalgraft.synergy.SynergyProcRuntime;
import com.arsenalgraft.world.WildFieldSitePlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static com.arsenalgraft.magic.ProtocolGrammar.Coupling;
import static com.arsenalgraft.magic.ProtocolGrammar.Delivery;
import static com.arsenalgraft.magic.ProtocolGrammar.Verb;

/**
 * 服务端权威的三段式躯体反射弧执行管线：投射(Delivery) → 动作(Verb) → 耦合(Coupling)。
 *
 * <p>严格遵守“1-Effect 特效预算”：每段只发 1 次高辨识度的 3D 几何/光效广播与层次音效，
 * 既让每种组合具备鲜明视听记忆点，又绝不产生遮挡视野的粒子雾墙。</p>
 */
public final class ProtocolExecutor {
    private static final int RECAST_DEBOUNCE_TICKS = 8;
    private static final long SPATIAL_ANCHOR_TTL_TICKS = 900L; // 45s

    private static final Map<UUID, List<ScheduledEcho>> ECHOES = new ConcurrentHashMap<>();
    private static final Map<UUID, RecallAnchor> RECALL_ANCHORS = new ConcurrentHashMap<>();
    private static final Map<UUID, SpatialAnchor> SPATIAL_ANCHORS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<GravityWell>> GRAVITY_WELLS = new ConcurrentHashMap<>();

    public enum CastResult { FAILED, FULL_COOLDOWN, EXTENDED_COOLDOWN, DEBOUNCE_ONLY }

    public record DeliveryContext(Delivery delivery, Vec3 origin, Vec3 center, LivingEntity targetEntity,
                                  Vec3 direction, BlockHitResult hitBlock, Vec3 rayEnd, double range) {
        public DeliveryContext(Vec3 origin, Vec3 center, LivingEntity targetEntity,
                               Vec3 direction, BlockHitResult hitBlock, Vec3 rayEnd, double range) {
            this(Delivery.AIM_POINT, origin, center, targetEntity, direction, hitBlock, rayEnd, range);
        }
    }

    public record VerbResult(List<LivingEntity> hitEntities, float totalDamage, Vec3 impactPos,
                             CastResult castResult) {
        public VerbResult {
            hitEntities = hitEntities == null ? List.of() : List.copyOf(hitEntities);
            impactPos = impactPos == null ? Vec3.ZERO : impactPos;
            castResult = castResult == null ? CastResult.FAILED : castResult;
        }
    }

    private record ScheduledEcho(BodyProtocol protocol, Delivery delivery, Vec3 target, long dueAt, int level, int color) {}
    private record RecallAnchor(ServerLevel level, Vec3 position, long expiresAt) {}
    private record SpatialAnchor(ServerLevel level, Vec3 position, long expiresAt, int color) {}
    private record GravityWell(ServerLevel level, Vec3 position, long expiresAt, int color) {}

    static {
        PlayerCleanupRegistry.register("protocol_executor", id -> {
            ECHOES.remove(id);
            RECALL_ANCHORS.remove(id);
            SPATIAL_ANCHORS.remove(id);
            GRAVITY_WELLS.remove(id);
        });
    }

    private ProtocolExecutor() {}

    /** 兼容既有 8 个单体主动组件（保持原有存盘与冷却语义）。 */
    public static boolean executeLegacy(ServerPlayer player, com.arsenalgraft.component.impl.ActiveSkillComponent skill,
                                        int level, UUID slotId) {
        return ActiveSkillRuntime.castLegacySkill(player, skill, level, slotId);
    }

    public static boolean execute(ServerPlayer player, BodyProtocol protocol, int level) {
        if (player == null || protocol == null || !player.isAlive() || player.isSpectator()) return false;
        ProtocolGrantResolver.GrantedCapabilities grants = ProtocolGrantResolver.resolve(player);
        BodyProtocol.Availability availability = protocol.availability(grants);
        if (!availability.castable()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.protocol.offline"), true);
            return false;
        }
        if (ActiveSkills.protocolCooldown(player, protocol.id()) > 0) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.cooldown"), true);
            return true;
        }
        BodyProtocol active = new BodyProtocol(protocol.id(), protocol.customName(),
                protocol.delivery(), protocol.verb(), availability.activeCouplings());
        ProtocolCost cost = ProtocolCost.compute(active, level, active.couplings());
        var routeSource = grants.sourceOf(active.verb());
        int routeColor = routeSource == null ? active.verb().accentColor()
                : ProtocolGrammar.routeAccent(routeSource.route());

        // 二段空间锚点投射：潜行按清除、首按钉锚（45 秒持续信标）、再按 128 格内穿墙隔空触发！
        DeliveryContext context;
        if (active.delivery() == Delivery.ANCHOR) {
            AnchorResolution anchorRes = resolveSpatialAnchor(player, routeColor);
            if (anchorRes.status() == AnchorStatus.CLEARED || anchorRes.status() == AnchorStatus.PLANTED) {
                ActiveSkills.spendProtocolCooldown(player, protocol.id(), RECAST_DEBOUNCE_TICKS);
                PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
                return true;
            }
            if (anchorRes.status() == AnchorStatus.TOO_FAR || anchorRes.context() == null) {
                return false;
            }
            context = anchorRes.context();
        } else {
            context = resolveDelivery(player, active.delivery(), routeColor);
        }
        if (context == null) return false;

        boolean coolingVent = active.couplings().contains(Coupling.COOLING_VENT);
        payFuel(player, cost.fuelAmount(), coolingVent);
        float powerScale = 1.0F + (active.couplings().contains(Coupling.OVERPRESSURE) ? 0.40F : 0.0F);
        VerbResult result = executeVerb(player, context, active.verb(), active.couplings(),
                powerScale, false, level, protocol.id(), cost.cooldownTicks(), routeColor);
        if (result.castResult() == CastResult.FAILED) return false;

        applyCouplings(player, context, result, active, false, level, routeColor);
        SynergyProcRuntime.onProtocolCast(player);
        if (result.hitEntities().size() >= 2) {
            SynergyProcRuntime.onMultiTargetOrChainArc(player, result.hitEntities().size());
        }
        if (active.couplings().size() >= 2) {
            ArsenalProgression.recordCrossRouteCoupling(player);
        }
        if (active.delivery() == Delivery.ANCHOR && context.range() >= 20.0D) {
            ArsenalProgression.recordRemoteAnchorCast(player);
        }
        int cd = result.castResult() == CastResult.DEBOUNCE_ONLY ? RECAST_DEBOUNCE_TICKS : cost.cooldownTicks();
        ActiveSkills.spendProtocolCooldown(player, protocol.id(), cd);
        PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        com.arsenalgraft.network.BodySignalEventPacket.EventKind pulseKind =
                switch (routeSource == null ? com.arsenalgraft.body.BodyRoute.GENERAL : routeSource.route()) {
                    case MECHANICAL -> com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_MECH;
                    case FLESH -> com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_FLESH;
                    case MAGIC -> com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_ARCANE;
                    default -> active.verb() == Verb.LUNGE_STEP
                            ? com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_PHASE
                            : com.arsenalgraft.network.BodySignalEventPacket.EventKind.SKILL_CAST_ARCANE;
                };
        com.arsenalgraft.network.BodySignalEventPacket.broadcast(player, pulseKind, 1.0F);
        return true;
    }

    private enum AnchorStatus { CLEARED, PLANTED, READY, TOO_FAR }
    private record AnchorResolution(AnchorStatus status, DeliveryContext context) {}

    private static AnchorResolution resolveSpatialAnchor(ServerPlayer player, int routeColor) {
        UUID id = player.getUUID();
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        SpatialAnchor current = SPATIAL_ANCHORS.get(id);
        if (player.isCrouching() && current != null) {
            SPATIAL_ANCHORS.remove(id);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.protocol.anchor_cleared"), true);
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK,
                    SoundSource.PLAYERS, 0.7F, 0.85F);
            return new AnchorResolution(AnchorStatus.CLEARED, null);
        }
        if (current == null || current.level() != level || current.expiresAt() <= now) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle().normalize();
            BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(24.0D)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 anchorPos = hit.getType() == HitResult.Type.BLOCK
                    ? Vec3.atCenterOf(hit.getBlockPos()).add(0.0D, 0.55D, 0.0D)
                    : player.position().add(0.0D, 0.35D, 0.0D);
            SPATIAL_ANCHORS.put(id, new SpatialAnchor(level, anchorPos, now + SPATIAL_ANCHOR_TTL_TICKS, routeColor));
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                    anchorPos.x, anchorPos.y, anchorPos.z, 0, 1, 0, 2.2F, 1.0F, routeColor, 2, 18);
            if (eye.distanceToSqr(anchorPos) > 6.25D) {
                Vec3 beamStart = eye.add(0, -0.15, 0);
                Vec3 delta = anchorPos.subtract(beamStart);
                WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                        beamStart.x, beamStart.y, beamStart.z,
                        (float) delta.x, (float) delta.y, (float) delta.z,
                        (float) delta.length(), 0.9F, routeColor, 0, 12);
            }
            level.playSound(null, BlockPos.containing(anchorPos), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.95F, 1.30F);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.protocol.anchor_planted"), true);
            return new AnchorResolution(AnchorStatus.PLANTED, null);
        }
        double distSqr = current.position().distanceToSqr(player.position());
        if (distSqr > 128.0D * 128.0D) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_far"), true);
            return new AnchorResolution(AnchorStatus.TOO_FAR, null);
        }
        Vec3 origin = player.getEyePosition();
        Vec3 anchorPos = current.position();
        Vec3 dir = anchorPos.subtract(origin);
        Vec3 normDir = dir.lengthSqr() > 1e-4 ? dir.normalize() : player.getLookAngle().normalize();
        double dist = Math.sqrt(distSqr);
        // 锚点远程触发：在锚点处闪现信标环；48 格内追加一道细空间导引弦
        WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                anchorPos.x, anchorPos.y, anchorPos.z, 0, 1, 0, 2.4F, 1.05F, routeColor, 2, 16);
        if (dist > 2.5D && dist <= 48.0D) {
            Vec3 beamStart = origin.add(0, -0.15, 0);
            Vec3 delta = anchorPos.subtract(beamStart);
            WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                    beamStart.x, beamStart.y, beamStart.z,
                    (float) delta.x, (float) delta.y, (float) delta.z,
                    (float) delta.length(), 0.85F, routeColor, 0, 12);
        }
        return new AnchorResolution(AnchorStatus.READY, new DeliveryContext(
                Delivery.ANCHOR, origin, anchorPos, null, normDir, null, anchorPos, dist));
    }

    /** 燃料扣除：优先吃身体蓄能/魔能库，绝不反向消耗“压力”信号；不足时才转入热量并受泄压冷却减免 30%。 */
    private static void payFuel(ServerPlayer player, float amount, boolean coolingVent) {
        double remaining = amount;
        for (BodySignal signal : List.of(
                BodySignal.STORED_IMPACT,
                BodySignal.STEAM_CHARGE,
                BodySignal.CAPACITOR_CHARGE,
                BodySignal.HYDRAULIC_PRESSURE,
                BodySignal.BIOMASS,
                BodySignal.GRUDGE,
                BodySignal.KINETIC_OUTPUT)) {
            if (remaining <= 0.01D) break;
            remaining -= ActiveSkillRuntime.consumeProtocolSignal(player, signal, remaining);
        }
        if (remaining > 0.01D && ArcaneEnergy.current(player) > 0.0D) {
            double manaNeed = remaining * 2.0D;
            double spent = Math.min(ArcaneEnergy.current(player), manaNeed);
            if (spent >= 0.5D) {
                ArcaneEnergy.consume(player, spent);
                remaining = Math.max(0.0D, remaining - spent * 0.5D);
            }
        }
        if (remaining > 0.01D) {
            double heatDelta = remaining * 0.5D * (coolingVent ? 0.70D : 1.0D);
            ActiveSkillRuntime.addSignal(PlayerBodySignalRuntime.network(player),
                    BodySignal.HEAT, heatDelta, "protocol_fuel");
        }
    }

    public static DeliveryContext resolveDelivery(ServerPlayer player, Delivery delivery) {
        return resolveDelivery(player, delivery, delivery == null ? 0xD8F5FF : delivery.accentColor());
    }

    public static DeliveryContext resolveDelivery(ServerPlayer player, Delivery delivery, int color) {
        if (player == null || delivery == null) return null;
        Vec3 origin = player.getEyePosition();
        Vec3 direction = player.getLookAngle().normalize();
        double range = switch (delivery) {
            case SELF -> 0.0D;
            case CONE -> 8.0D;
            case AIM_POINT -> 22.0D;
            case RAY_LINE -> 16.0D;
            case ANCHOR -> 24.0D;
        };
        Vec3 rayEnd = origin.add(direction.scale(Math.max(0.1D, range)));
        BlockHitResult block = player.serverLevel().clip(new ClipContext(origin, rayEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 blockEnd = block.getType() == HitResult.Type.MISS ? rayEnd : block.getLocation();
        LivingEntity entity = nearestEntity(player, origin, blockEnd);
        Vec3 center = switch (delivery) {
            case SELF -> player.position().add(0.0D, player.getBbHeight() * 0.5D, 0.0D);
            case CONE -> origin.add(direction.scale(3.6D));
            case AIM_POINT, RAY_LINE -> entity == null ? blockEnd : entity.position().add(0, entity.getBbHeight() * 0.5D, 0);
            case ANCHOR -> block.getType() == HitResult.Type.MISS ? blockEnd : Vec3.atCenterOf(block.getBlockPos());
        };
        double actualRange = Math.min(range, origin.distanceTo(center));
        emitTrajectory(player, delivery, origin, center, (float) Math.max(0.0D, actualRange), color);
        return new DeliveryContext(delivery, origin, center, entity, direction,
                block.getType() == HitResult.Type.BLOCK ? block : null, blockEnd, actualRange);
    }

    private static LivingEntity nearestEntity(ServerPlayer player, Vec3 start, Vec3 end) {
        double nearest = start.distanceToSqr(end);
        LivingEntity selected = null;
        for (LivingEntity target : player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new AABB(start, end).inflate(0.45D), entity -> entity != player && entity.isAlive() && entity.isPickable())) {
            var hit = target.getBoundingBox().inflate(0.20D).clip(start, end);
            if (hit.isPresent() && start.distanceToSqr(hit.get()) < nearest) {
                nearest = start.distanceToSqr(hit.get());
                selected = target;
            }
        }
        return selected;
    }

    /** 1-Effect 投射轨迹：仅在远距/穿刺投射时绘制干净光束与落点准星，近身投射留给动作本身。 */
    private static void emitTrajectory(ServerPlayer player, Delivery delivery, Vec3 origin, Vec3 center,
                                       float range, int color) {
        if (delivery == Delivery.SELF || delivery == Delivery.CONE) return;
        Vec3 start = origin.add(0.0D, -0.15D, 0.0D);
        Vec3 delta = center.subtract(start);
        if (delta.lengthSqr() < 0.25D) return;
        int variant = delivery == Delivery.RAY_LINE ? 1 : 0;
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PROTOCOL_BEAM,
                start.x, start.y, start.z,
                (float) delta.x, (float) delta.y, (float) delta.z,
                Math.max(1.0F, range), variant == 1 ? 1.15F : 0.95F, color, variant, 12);
    }

    public static VerbResult executeVerb(ServerPlayer player, DeliveryContext context, Verb verb,
                                         List<Coupling> couplings, float powerScale, boolean isEcho, int level) {
        return executeVerb(player, context, verb, couplings, powerScale, isEcho, level, "", 80,
                verb == null ? 0xD8F5FF : verb.accentColor());
    }

    public static VerbResult executeVerb(ServerPlayer player, DeliveryContext context, Verb verb,
                                         List<Coupling> couplings, float powerScale, boolean isEcho, int level,
                                         String protocolId, int fullCooldown, int routeColor) {
        if (player == null || context == null || verb == null) {
            return new VerbResult(List.of(), 0, Vec3.ZERO, CastResult.FAILED);
        }
        float scale = Math.max(0.1F, powerScale) * (isEcho ? 0.60F : 1.0F);
        List<LivingEntity> hits = new ArrayList<>();
        float damage = 0.0F;
        Vec3 center = context.center();
        ServerLevel sLevel = player.serverLevel();

        switch (verb) {
            case STASIS_SHELL -> {
                if (isEcho) {
                    // 回声重放静滞护壳：在残影位置二次爆开静滞震波，绝不误取消玩家当前护壳！
                    WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.BLOCKER_SHATTER,
                            center.x, center.y, center.z, 0, 1, 0, 2.8F, 1.1F, routeColor, 0, 14);
                    sLevel.playSound(null, BlockPos.containing(center), SoundEvents.GLASS_BREAK,
                            SoundSource.PLAYERS, 0.75F, 1.2F);
                    for (LivingEntity target : sLevel.getEntitiesOfClass(LivingEntity.class,
                            new AABB(center, center).inflate(3.0D), e -> e != player && e.isAlive())) {
                        Vec3 away = target.position().subtract(center);
                        Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : context.direction();
                        target.setDeltaMovement(dir.x * 0.95D, 0.32D, dir.z * 0.95D);
                        target.hurtMarked = true;
                        damage += damage(player, target, 5.0F * scale, true);
                        hits.add(target);
                    }
                    return new VerbResult(hits, damage, center, CastResult.FULL_COOLDOWN);
                }
                ActiveSkillRuntime.ProtocolShellOutcome outcome = ActiveSkillRuntime.beginOrShatterProtocolShell(
                        player, protocolId, center, 44, fullCooldown, routeColor, scale);
                if (outcome.shattered()) {
                    return new VerbResult(outcome.hitEntities(), outcome.shatterDamage(),
                            outcome.center(), CastResult.FULL_COOLDOWN);
                }
                if (context.targetEntity() != null && context.targetEntity() != player) {
                    LivingEntity target = context.targetEntity();
                    target.setDeltaMovement(Vec3.ZERO);
                    target.hurtMarked = true;
                    hits.add(target);
                } else {
                    for (LivingEntity e : sLevel.getEntitiesOfClass(LivingEntity.class,
                            new AABB(center, center).inflate(2.85D), x -> x != player && x.isAlive())) {
                        e.setDeltaMovement(Vec3.ZERO);
                        e.hurtMarked = true;
                        hits.add(e);
                    }
                }
                return new VerbResult(hits, 0.0F, center, CastResult.DEBOUNCE_ONLY);
            }
            case WINCH_PULL -> {
                if (!isEcho && context.targetEntity() == null && context.hitBlock() != null) {
                    Vec3 delta = center.subtract(player.position());
                    double distance = Math.max(0.5D, delta.length());
                    Vec3 pull = delta.scale(1.0D / distance);
                    double spd = Math.min(1.55D, 0.55D + distance * 0.11D);
                    player.setDeltaMovement(pull.x * spd, Math.max(0.32D, pull.y * 0.75D + 0.25D), pull.z * spd);
                    player.hurtMarked = true;
                    player.resetFallDistance();
                    ActiveSkillRuntime.grantProtocolFallGrace(player);
                }
                List<LivingEntity> targets = context.targetEntity() != null
                        ? List.of(context.targetEntity())
                        : sLevel.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(6.0D),
                        e -> e != player && e.isAlive());
                for (LivingEntity target : targets) {
                    Vec3 dest = context.delivery() == Delivery.ANCHOR ? center : player.position();
                    Vec3 delta = dest.subtract(target.position());
                    Vec3 pull = delta.lengthSqr() < 1.0E-4 ? context.direction().scale(-1) : delta.normalize();
                    target.stopUsingItem();
                    target.setDeltaMovement(pull.x * 1.25D, 0.38D, pull.z * 1.25D);
                    target.hurtMarked = true;
                    damage += damage(player, target, 6.5F * scale, false);
                    hits.add(target);
                }
                // 环境物理互动：未锁定敌人时，液压牵引会磁吸沿线/落点周围 6 格的掉落物与经验球直达手中！
                if (!isEcho && context.targetEntity() == null) {
                    AABB lootBox = new AABB(center, center).inflate(6.0D);
                    int reeled = 0;
                    for (ItemEntity item : sLevel.getEntitiesOfClass(ItemEntity.class, lootBox, Entity::isAlive)) {
                        item.setNoPickUpDelay();
                        item.teleportTo(player.getX(), player.getY() + 0.4D, player.getZ());
                        reeled++;
                    }
                    for (ExperienceOrb orb : sLevel.getEntitiesOfClass(ExperienceOrb.class, lootBox, Entity::isAlive)) {
                        orb.teleportTo(player.getX(), player.getY() + 0.4D, player.getZ());
                        reeled++;
                    }
                    if (reeled > 0) {
                        sLevel.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP,
                                SoundSource.PLAYERS, 0.80F, 1.35F);
                    }
                }
            }
            case KINETIC_BLAST -> {
                boolean isCone = context.delivery() == Delivery.CONE;
                Vec3 blastOrigin = isCone ? player.position().add(0.0D, 0.9D, 0.0D) : center;
                double blastRadius = isCone ? 7.5D : 5.5D;
                interactBlastEnvironment(sLevel, player, center, isCone ? 3 : 4, isEcho);
                AABB box = new AABB(blastOrigin, blastOrigin).inflate(blastRadius);
                for (Projectile projectile : sLevel.getEntitiesOfClass(Projectile.class, box,
                        p -> p.isAlive() && p.getOwner() != player)) {
                    Vec3 toProj = projectile.position().subtract(blastOrigin);
                    if (isCone && toProj.lengthSqr() > 1e-4 && toProj.normalize().dot(context.direction()) < 0.35D) continue;
                    projectile.setOwner(player);
                    projectile.setDeltaMovement(context.direction().scale(1.9D));
                    projectile.hurtMarked = true;
                }
                for (LivingEntity target : sLevel.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e != player && e.isAlive())) {
                    Vec3 away = target.position().subtract(blastOrigin);
                    Vec3 impulse = away.lengthSqr() < 1.0E-4 ? context.direction() : away.normalize();
                    if (isCone && impulse.dot(context.direction()) < 0.35D) continue;
                    target.setDeltaMovement(impulse.x * 1.35D, 0.42D, impulse.z * 1.35D);
                    target.hurtMarked = true;
                    float dealt = damage(player, target, 16.0F * scale, false);
                    BlockPos behind = BlockPos.containing(target.position().add(impulse.x * 1.6D, 0.5D, impulse.z * 1.6D));
                    if (!sLevel.getBlockState(behind).isAir()) {
                        dealt += damage(player, target, 12.0F * scale, false);
                        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 3, true, true));
                    }
                    damage += dealt;
                    hits.add(target);
                }
                if (!isEcho && context.delivery() == Delivery.SELF && player.getXRot() > 50.0F) {
                    player.setDeltaMovement(player.getDeltaMovement().x, 1.35D * scale, player.getDeltaMovement().z);
                    player.hurtMarked = true;
                    player.resetFallDistance();
                    ActiveSkillRuntime.grantProtocolFallGrace(player);
                }
            }
            case LUNGE_STEP -> {
                if (isEcho) {
                    // 回声重放猛扑：在残影位置炸裂一次高速斩击波而不强行拉走玩家本体
                    for (LivingEntity target : sLevel.getEntitiesOfClass(LivingEntity.class,
                            new AABB(center, center).inflate(3.5D), e -> e != player && e.isAlive())) {
                        damage += damage(player, target, 10.0F * scale, true);
                        hits.add(target);
                    }
                } else if (context.delivery() == Delivery.SELF || context.delivery() == Delivery.CONE) {
                    Vec3 look = context.direction();
                    player.setDeltaMovement(look.x * 1.38D, Math.max(0.24D, Math.min(0.72D, look.y * 0.65D + 0.36D)), look.z * 1.38D);
                    player.hurtMarked = true;
                    player.resetFallDistance();
                    ActiveSkillRuntime.armProtocolLunge(player, protocolId, 12.0F * scale);
                } else {
                    Vec3 destination = safeBlink(player, center);
                    if (destination == null) {
                        player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
                        return new VerbResult(List.of(), 0, center, CastResult.FAILED);
                    }
                    Vec3 origin = player.position();
                    player.teleportTo(destination.x, destination.y, destination.z);
                    player.resetFallDistance();
                    center = destination.add(0, 0.9, 0);
                    // 起落双环 + 光弦路径
                    Vec3 arcStart = origin.add(0, 1.0, 0);
                    Vec3 arcDelta = center.subtract(arcStart);
                    WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                            origin.x, origin.y + 0.4, origin.z, 0, 1, 0, 1.8F, 0.9F, routeColor, 2, 12);
                    WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.CHAIN_ARC,
                            arcStart.x, arcStart.y, arcStart.z,
                            (float) arcDelta.x, (float) arcDelta.y, (float) arcDelta.z,
                            (float) arcDelta.length(), 1.0F, routeColor, 0, 12);
                    AABB corridor = new AABB(origin, destination).inflate(1.6D);
                    for (LivingEntity target : sLevel.getEntitiesOfClass(LivingEntity.class, corridor, e -> e != player && e.isAlive())) {
                        if (target instanceof Creeper creeper) {
                            creeper.setSwellDir(-1);
                            creeper.setTarget(null);
                        }
                        Vec3 punt = target.position().subtract(player.position());
                        Vec3 puntDirection = punt.lengthSqr() < 1.0E-4 ? context.direction() : punt.normalize();
                        target.setDeltaMovement(puntDirection.x * (target instanceof Creeper ? 1.65D : 1.25D),
                                0.45D, puntDirection.z * (target instanceof Creeper ? 1.65D : 1.25D));
                        target.hurtMarked = true;
                        damage += damage(player, target, 10.0F * scale, true);
                        hits.add(target);
                        if (!target.isAlive()) {
                            player.heal(3.0F);
                            player.getFoodData().eat(2, 0.4F);
                        }
                    }
                }
            }
            case SONAR_PING -> {
                for (Mob mob : sLevel.getEntitiesOfClass(Mob.class, new AABB(center, center).inflate(22.0D), Entity::isAlive)) {
                    mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0, true, false));
                    hits.add(mob);
                }
                BlockPos scanCenter = BlockPos.containing(center);
                BlockPos nearest = null;
                double nearestDistance = Double.MAX_VALUE;
                for (int x = -12; x <= 12; x += 2) for (int y = -8; y <= 8; y += 2) for (int z = -12; z <= 12; z += 2) {
                    BlockPos candidate = scanCenter.offset(x, y, z);
                    if (sLevel.getBlockState(candidate).is(Tags.Blocks.ORES)) {
                        double distance = candidate.distSqr(scanCenter);
                        if (distance < nearestDistance) {
                            nearest = candidate;
                            nearestDistance = distance;
                        }
                    }
                }
                WildFieldSitePlacer.SitePing sitePing = WildFieldSitePlacer.findNearestUndiscovered(
                        sLevel, scanCenter, player.getUUID(), 180.0D);
                if (sitePing != null) {
                    int dx = sitePing.pos().getX() - scanCenter.getX();
                    int dz = sitePing.pos().getZ() - scanCenter.getZ();
                    player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.wild_site_dir",
                            Component.translatable("opening.arsenalgraft.dir." + compassKey(dx, dz)),
                            Math.round(sitePing.distance()), hits.size()), true);
                    Vec3 bearing = Vec3.atCenterOf(sitePing.pos()).subtract(player.getEyePosition()).normalize();
                    Vec3 eye = player.getEyePosition();
                    for (int i = 1; i <= 3; i++) {
                        sLevel.sendParticles(ParticleTypes.END_ROD, eye.x + bearing.x * (1.2 + i * 0.9),
                                eye.y + bearing.y * (1.2 + i * 0.9), eye.z + bearing.z * (1.2 + i * 0.9),
                                4, 0.08, 0.08, 0.08, 0.01);
                    }
                } else if (nearest != null) {
                    Vec3 bearing = Vec3.atCenterOf(nearest).subtract(player.getEyePosition()).normalize();
                    Vec3 eye = player.getEyePosition();
                    int dx = nearest.getX() - scanCenter.getX();
                    int dz = nearest.getZ() - scanCenter.getZ();
                    player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.ore_dir",
                            Component.translatable("opening.arsenalgraft.dir." + compassKey(dx, dz)),
                            Math.round(Math.sqrt(nearestDistance)), hits.size()), true);
                    sLevel.sendParticles(ParticleTypes.END_ROD, eye.x + bearing.x * 2.0,
                            eye.y + bearing.y * 2.0, eye.z + bearing.z * 2.0,
                            6, 0.08, 0.08, 0.08, 0.01);
                } else {
                    player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.ping_mobs", hits.size()), true);
                }
            }
            case BLOOD_ROAR -> {
                double grudge = isEcho ? 0.0D : ActiveSkillRuntime.consumeProtocolSignal(player, BodySignal.GRUDGE, 60.0D);
                double biomass = isEcho ? 0.0D : ActiveSkillRuntime.consumeProtocolSignal(player, BodySignal.BIOMASS, 30.0D);
                for (Mob mob : sLevel.getEntitiesOfClass(Mob.class, new AABB(center, center).inflate(8.0D), Entity::isAlive)) {
                    if (mob instanceof Creeper creeper) {
                        creeper.setSwellDir(-1);
                        creeper.setTarget(null);
                    }
                    Vec3 away = mob.position().subtract(center);
                    Vec3 impulse = away.lengthSqr() < 1.0E-4 ? context.direction() : away.normalize();
                    mob.setDeltaMovement(impulse.x * (mob instanceof Creeper ? 1.65D : 1.25D), 0.45D,
                            impulse.z * (mob instanceof Creeper ? 1.65D : 1.25D));
                    mob.hurtMarked = true;
                    damage += damage(player, mob, (float) ((14.0D + grudge * 1.4D + biomass * 0.6D) * scale), false);
                    hits.add(mob);
                }
                if (!isEcho) ActiveSkillRuntime.beginProtocolFrenzy(player);
            }
            case TETHER_RECALL -> {
                if (isEcho) return new VerbResult(hits, 0.0F, center, CastResult.FULL_COOLDOWN);
                CastResult result = context.delivery() == Delivery.ANCHOR
                        ? teleportToSpatialAnchor(player, center, routeColor)
                        : recall(player, routeColor);
                return new VerbResult(hits, damage, player.position().add(0, 0.6, 0), result);
            }
            case GRAVITY_WELL -> {
                GRAVITY_WELLS.computeIfAbsent(player.getUUID(), ignored -> new ArrayList<>())
                        .add(new GravityWell(sLevel, center, sLevel.getGameTime() + 100L, routeColor));
                for (LivingEntity target : sLevel.getEntitiesOfClass(LivingEntity.class,
                        new AABB(center, center).inflate(6.0D), e -> e != player && e.isAlive())) {
                    Vec3 pull = center.subtract(target.position());
                    Vec3 impulse = pull.lengthSqr() < 1.0E-4 ? Vec3.ZERO : pull.normalize().scale(0.36D * scale);
                    target.setDeltaMovement(target.getDeltaMovement().add(impulse));
                    target.hurtMarked = true;
                    damage += damage(player, target, 4.0F * scale, true);
                    hits.add(target);
                }
            }
        }
        emitImpact(player, context, verb, center, routeColor, scale);
        return new VerbResult(hits, damage, center, CastResult.FULL_COOLDOWN);
    }

    private static String compassKey(int dx, int dz) {
        if (Math.abs(dx) > Math.abs(dz) * 2) return dx > 0 ? "e" : "w";
        if (Math.abs(dz) > Math.abs(dx) * 2) return dz > 0 ? "s" : "n";
        return (dz < 0 ? "n" : "s") + (dx > 0 ? "e" : "w");
    }

    public static void applyCouplings(ServerPlayer player, DeliveryContext context, VerbResult result,
                                      BodyProtocol protocol, boolean isEcho, int level) {
        applyCouplings(player, context, result, protocol, isEcho, level, protocol == null ? 0xD8F5FF : protocol.verb().accentColor());
    }

    public static void applyCouplings(ServerPlayer player, DeliveryContext context, VerbResult result,
                                      BodyProtocol protocol, boolean isEcho, int level, int routeColor) {
        if (player == null || result == null || protocol == null) return;
        ServerLevel sLevel = player.serverLevel();
        List<Coupling> couplings = protocol.couplings();
        int hitCount = Math.max(1, result.hitEntities().size());
        float perTargetShare = result.totalDamage() / hitCount;
        boolean poisonedAny = false;

        for (LivingEntity target : result.hitEntities()) {
            if (!target.isAlive()) continue;
            if (couplings.contains(Coupling.ANTIGRAVITY)) {
                target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 55, 0, true, true));
                Vec3 vel = target.getDeltaMovement();
                target.setDeltaMovement(vel.x, Math.max(vel.y, 0.28D), vel.z);
                target.hurtMarked = true;
            }
            if (couplings.contains(Coupling.VENOM_MIST)) {
                target.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1, true, true));
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, true, true));
                poisonedAny = true;
            }
            if (couplings.contains(Coupling.PHASE_PIERCE)) {
                damage(player, target, Math.max(2.5F, perTargetShare * 0.45F), true);
            }
        }
        if (poisonedAny) {
            WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                    result.impactPos().x, result.impactPos().y, result.impactPos().z,
                    0, 1, 0, 2.8F, 0.85F, Coupling.VENOM_MIST.accentColor(), 0, 12);
        }
        if (couplings.contains(Coupling.CHAIN_ARC) && !result.hitEntities().isEmpty()) {
            LivingEntity source = result.hitEntities().getFirst();
            Vec3 srcPos = source.position().add(0.0D, source.getBbHeight() * 0.55D, 0.0D);
            float arcDmg = Math.max(4.0F, perTargetShare * 0.50F);
            var arcTargets = sLevel.getEntitiesOfClass(LivingEntity.class, source.getBoundingBox().inflate(6.0D),
                    e -> e != player && e != source && e.isAlive()).stream().limit(3).toList();
            for (LivingEntity target : arcTargets) {
                damage(player, target, arcDmg, true);
                Vec3 dstPos = target.position().add(0.0D, target.getBbHeight() * 0.55D, 0.0D);
                Vec3 delta = dstPos.subtract(srcPos);
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.CHAIN_ARC,
                        srcPos.x, srcPos.y, srcPos.z,
                        (float) delta.x, (float) delta.y, (float) delta.z,
                        (float) delta.length(), 0.85F, Coupling.CHAIN_ARC.accentColor(), 0, 12);
            }
            if (!arcTargets.isEmpty()) {
                SynergyProcRuntime.onMultiTargetOrChainArc(player, arcTargets.size() + 1);
            }
            sLevel.playSound(null, source.blockPosition(), SoundEvents.LIGHTNING_BOLT_IMPACT,
                    SoundSource.PLAYERS, 0.35F, 1.85F);
        }
        if (couplings.contains(Coupling.VAMPIRIC_SIPHON) && result.totalDamage() > 0.0F) {
            player.heal(Math.min(8.0F, result.totalDamage() * 0.15F));
            player.getFoodData().eat(1, 0.2F);
            if (!result.hitEntities().isEmpty()) {
                LivingEntity first = result.hitEntities().getFirst();
                Vec3 from = first.position().add(0, first.getBbHeight() * 0.5, 0);
                Vec3 to = player.position().add(0, 1.0, 0);
                Vec3 delta = to.subtract(from);
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.CHAIN_ARC,
                        from.x, from.y, from.z, (float) delta.x, (float) delta.y, (float) delta.z,
                        (float) delta.length(), 0.65F, Coupling.VAMPIRIC_SIPHON.accentColor(), 0, 10);
            }
        }
        if (couplings.contains(Coupling.COOLING_VENT) && !isEcho) {
            player.extinguishFire();
            quenchAndFrostEnvironment(sLevel, player.blockPosition());
            WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.STEAM_BLAST,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    0, 1, 0, 2.2F, 0.8F, Coupling.COOLING_VENT.accentColor(), 0, 10);
            sLevel.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 0.35F, 1.45F);
        }
        if (couplings.contains(Coupling.OVERPRESSURE) && !isEcho) {
            sLevel.playSound(null, BlockPos.containing(result.impactPos()), SoundEvents.ANVIL_LAND,
                    SoundSource.PLAYERS, 0.32F, 1.35F);
        }
        if (couplings.contains(Coupling.ECHO_REPLAY) && !isEcho) {
            ECHOES.computeIfAbsent(player.getUUID(), ignored -> new ArrayList<>())
                    .add(new ScheduledEcho(protocol, context.delivery(), result.impactPos(),
                            sLevel.getGameTime() + 28L, level, routeColor));
            WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.ECHO_GHOST,
                    result.impactPos().x, result.impactPos().y, result.impactPos().z,
                    0, 1, 0, 2.6F, 1.0F, Coupling.ECHO_REPLAY.accentColor(), 28, 28);
            sLevel.playSound(null, BlockPos.containing(result.impactPos()), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.70F, 1.55F);
        }
    }

    public static void tick(ServerPlayer player) {
        if (player == null) return;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();

        // 持续空间锚点定时信标环（每 18 tick 无缝续播一次清晰几何环，无雾无污染）
        SpatialAnchor anchor = SPATIAL_ANCHORS.get(player.getUUID());
        if (anchor != null) {
            if (anchor.expiresAt() <= now) {
                SPATIAL_ANCHORS.remove(player.getUUID());
            } else if (anchor.level() == level && now % 18L == 0L) {
                WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                        anchor.position().x, anchor.position().y, anchor.position().z,
                        0, 1, 0, 1.85F, 0.85F, anchor.color(), 2, 19);
            }
        }

        tickGravityWells(player);
        List<ScheduledEcho> scheduled = ECHOES.get(player.getUUID());
        if (scheduled == null || scheduled.isEmpty()) return;
        for (ScheduledEcho echo : new ArrayList<>(scheduled)) {
            if (now < echo.dueAt()) continue;
            scheduled.remove(echo);
            float echoBoost = SynergyProcRuntime.onEchoReplayScaleAndRefund(player, echo.protocol().id());
            DeliveryContext context = new DeliveryContext(echo.delivery(), player.getEyePosition(), echo.target(), null,
                    player.getLookAngle().normalize(), null, echo.target(),
                    player.getEyePosition().distanceTo(echo.target()));
            VerbResult result = executeVerb(player, context, echo.protocol().verb(), echo.protocol().couplings(),
                    0.6F * echoBoost, true, echo.level(), echo.protocol().id(), 0, echo.color());
            applyCouplings(player, context, result, echo.protocol(), true, echo.level(), echo.color());
        }
        if (scheduled.isEmpty()) ECHOES.remove(player.getUUID());
    }

    public static void clearAll() {
        ECHOES.clear();
        RECALL_ANCHORS.clear();
        SPATIAL_ANCHORS.clear();
        GRAVITY_WELLS.clear();
    }

    private static void tickGravityWells(ServerPlayer player) {
        List<GravityWell> wells = GRAVITY_WELLS.get(player.getUUID());
        if (wells == null || wells.isEmpty()) return;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        for (GravityWell well : new ArrayList<>(wells)) {
            if (well.level() != level || well.expiresAt() <= now) {
                wells.remove(well);
                continue;
            }
            if (now % 20L == 0L) {
                WorldVfxPacket.broadcast(level, WorldVfxPacket.Kind.PULSE_RING,
                        well.position().x, well.position().y, well.position().z,
                        0, 1, 0, 5.2F, 0.95F, well.color(), 2, 18);
            }
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(well.position(), well.position()).inflate(6.0D), e -> e != player && e.isAlive())) {
                Vec3 pull = well.position().subtract(target.position());
                if (pull.lengthSqr() > 1.0E-4) {
                    target.setDeltaMovement(target.getDeltaMovement().add(pull.normalize().scale(0.14D)));
                    target.hurtMarked = true;
                }
                if (now % 10L == 0L) damage(player, target, 2.0F, true);
            }
            // 引力井同时弯曲吸入敌方飞矢/弹幕（真实物理奇点！）
            for (Projectile proj : level.getEntitiesOfClass(Projectile.class,
                    new AABB(well.position(), well.position()).inflate(6.0D),
                    p -> p.isAlive() && p.getOwner() != player)) {
                Vec3 pull = well.position().subtract(proj.position());
                if (pull.lengthSqr() > 1.0E-4) {
                    proj.setDeltaMovement(proj.getDeltaMovement().scale(0.75D).add(pull.normalize().scale(0.28D)));
                    proj.hurtMarked = true;
                }
            }
        }
        if (wells.isEmpty()) GRAVITY_WELLS.remove(player.getUUID());
    }

    /** 动能爆破环境物理：清扫蛛网/藤蔓/浆果丛/明火，非回声态敲响钟、翻转铜灯与触发靶块（绝不破坏玩家墙体）。 */
    private static void interactBlastEnvironment(ServerLevel level, ServerPlayer player, Vec3 center,
                                                 int radius, boolean isEcho) {
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-radius, -1, -radius), origin.offset(radius, 2, radius))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.COBWEB) || state.is(Blocks.VINE)
                    || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.FIRE)) {
                level.destroyBlock(pos, true, player);
            } else if (!isEcho && state.getBlock() instanceof BellBlock bell) {
                bell.attemptToRing(player, level, pos, player.getDirection());
            } else if (!isEcho && state.is(Blocks.COPPER_BULB) && state.hasProperty(CopperBulbBlock.LIT)) {
                level.setBlock(pos, state.cycle(CopperBulbBlock.LIT), 3);
                level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.7F, 1.15F);
            } else if (!isEcho && state.is(Blocks.TARGET)) {
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.85F, 1.4F);
            }
        }
    }

    /** 泄压冷却环境物理：扑灭周边 3 格明火，并在水面施放时于脚下瞬结临时霜冰以便水上腾挪。 */
    private static void quenchAndFrostEnvironment(ServerLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, 2, 3))) {
            if (level.getBlockState(pos).is(Blocks.FIRE)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos below = center.offset(dx, -1, dz);
                BlockState state = level.getBlockState(below);
                if (state.is(Blocks.WATER) && state.getFluidState().isSource()
                        && level.getBlockState(below.above()).isAir()) {
                    level.setBlock(below, Blocks.FROSTED_ICE.defaultBlockState(), 3);
                    level.scheduleTick(below, Blocks.FROSTED_ICE, 45);
                }
            }
        }
    }

    private static Vec3 safeBlink(ServerPlayer player, Vec3 center) {
        Vec3 origin = player.position();
        Vec3 delta = center.subtract(origin);
        double distance = Math.min(16.0D, delta.length());
        Vec3 direction = distance < 0.01D ? player.getLookAngle() : delta.normalize();
        for (double dist = distance; dist >= 2.0D; dist -= 0.5D) {
            Vec3 base = origin.add(direction.scale(dist));
            for (double yOff : new double[]{0.0D, 0.6D, 1.1D, -0.5D}) {
                Vec3 candidate = base.add(0.0D, yOff, 0.0D);
                if (player.serverLevel().noCollision(player, player.getBoundingBox().move(candidate.subtract(origin)))) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static CastResult teleportToSpatialAnchor(ServerPlayer player, Vec3 anchorPos, int color) {
        Vec3 target = anchorPos;
        AABB box = player.getBoundingBox();
        if (!player.serverLevel().noCollision(player, box.move(target.subtract(player.position())))) {
            Vec3 lifted = target.add(0, 1.0, 0);
            if (player.serverLevel().noCollision(player, box.move(lifted.subtract(player.position())))) {
                target = lifted;
            } else {
                player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
                return CastResult.FAILED;
            }
        }
        Vec3 origin = player.position();
        player.teleportTo(target.x, target.y, target.z);
        player.resetFallDistance();
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 1, true, false));
        SPATIAL_ANCHORS.remove(player.getUUID());
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                origin.x, origin.y + 0.5, origin.z, 0, 1, 0, 2.2F, 1.0F, color, 2, 14);
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                target.x, target.y + 0.5, target.z, 0, 1, 0, 2.4F, 1.1F, color, 2, 16);
        player.serverLevel().playSound(null, BlockPos.containing(target), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.95F, 1.10F);
        return CastResult.FULL_COOLDOWN;
    }

    private static CastResult recall(ServerPlayer player, int color) {
        UUID id = player.getUUID();
        long now = player.serverLevel().getGameTime();
        RecallAnchor anchor = RECALL_ANCHORS.get(id);
        if (player.isCrouching() && anchor != null) {
            RECALL_ANCHORS.remove(id);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_cleared"), true);
            return CastResult.DEBOUNCE_ONLY;
        }
        if (anchor == null || anchor.expiresAt() <= now) {
            RECALL_ANCHORS.put(id, new RecallAnchor(player.serverLevel(), player.position(), now + 600L));
            WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                    player.getX(), player.getY() + 0.25, player.getZ(), 0, 1, 0, 2.0F, 1.0F, color, 2, 16);
            player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.9F, 1.2F);
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_set"), true);
            return CastResult.DEBOUNCE_ONLY;
        }
        if (anchor.level() != player.serverLevel() || anchor.position().distanceToSqr(player.position()) > 128.0D * 128.0D) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_far"), true);
            return CastResult.FAILED;
        }
        Vec3 target = anchor.position();
        if (!player.serverLevel().noCollision(player, player.getBoundingBox().move(target.subtract(player.position())))) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
            return CastResult.FAILED;
        }
        Vec3 origin = player.position();
        player.teleportTo(target.x, target.y, target.z);
        player.resetFallDistance();
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 1, true, false));
        RECALL_ANCHORS.remove(id);
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                origin.x, origin.y + 0.5, origin.z, 0, 1, 0, 2.0F, 1.0F, color, 2, 14);
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.PULSE_RING,
                target.x, target.y + 0.5, target.z, 0, 1, 0, 2.2F, 1.05F, color, 2, 16);
        player.serverLevel().playSound(null, BlockPos.containing(target), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.95F, 1.05F);
        return CastResult.FULL_COOLDOWN;
    }

    private static float damage(ServerPlayer player, LivingEntity target, float amount, boolean arcane) {
        float before = target.getHealth();
        RuleDamageDealer.dealWithOwnCooldown(player, target, arcane ? ArsenalDamageTypes.ARCANE : ArsenalDamageTypes.KINETIC, amount);
        return Math.max(0.0F, before - target.getHealth());
    }

    /** 每种动作专属 1-Effect 3D 视听反馈包（清晰鲜明、零视觉污染）。 */
    private static void emitImpact(ServerPlayer player, DeliveryContext context, Verb verb,
                                   Vec3 center, int color, float scale) {
        ServerLevel sLevel = player.serverLevel();
        BlockPos pos = BlockPos.containing(center);
        Vec3 dir = context.direction();
        switch (verb) {
            case WINCH_PULL -> {
                Vec3 start = player.getEyePosition().add(0, -0.15, 0);
                Vec3 delta = center.subtract(start);
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.CHAIN_ARC,
                        start.x, start.y, start.z, (float) delta.x, (float) delta.y, (float) delta.z,
                        (float) Math.max(1.5D, delta.length()), 1.0F, color, 0, 12);
                sLevel.playSound(null, player.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.9F, 1.15F);
                sLevel.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.75F, 1.2F);
            }
            case KINETIC_BLAST -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.STEAM_BLAST,
                        center.x, center.y, center.z, (float) dir.x, (float) dir.y, (float) dir.z,
                        5.2F * scale, 1.15F * scale, 0xBDEBFF, 0, 14);
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.GROUND_SLAM,
                        center.x, center.y - 0.5, center.z, (float) dir.x, (float) dir.y, (float) dir.z,
                        3.8F * scale, scale, color, 0, 14);
                sLevel.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.95F, 0.72F);
                sLevel.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.50F, 1.35F);
            }
            case LUNGE_STEP -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                        center.x, center.y, center.z, 0, 1, 0, 2.2F * scale, scale, color, 2, 14);
                sLevel.playSound(null, pos, context.delivery() == Delivery.SELF || context.delivery() == Delivery.CONE
                        ? SoundEvents.RAVAGER_STEP : SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 1.25F);
            }
            case SONAR_PING -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                        center.x, center.y + 0.15, center.z, 0, 1, 0, 18.0F, 1.1F, color, 2, 20);
                sLevel.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.9F, 0.85F);
                sLevel.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 0.78F);
            }
            case BLOOD_ROAR -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.BLEED_BURST,
                        center.x, center.y + 0.2, center.z, 0, 1, 0, 6.5F * scale, 1.2F * scale, color, 1, 16);
                sLevel.playSound(null, pos, SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.9F, 0.92F);
            }
            case GRAVITY_WELL -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                        center.x, center.y + 0.1, center.z, 0, 1, 0, 5.8F * scale, 1.1F, color, 2, 22);
                sLevel.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.65F, 0.70F);
            }
            default -> {
                WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PULSE_RING,
                        center.x, center.y, center.z, 0, 1, 0, Math.max(2.0F, 2.5F * scale), scale, color, 2, 14);
                sLevel.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.15F);
            }
        }
    }
}
