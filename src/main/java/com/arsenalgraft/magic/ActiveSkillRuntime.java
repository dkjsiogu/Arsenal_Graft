package com.arsenalgraft.magic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.PlayerCleanupRegistry;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.ActiveSkillComponent;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.arsenalgraft.energy.ArcaneEnergy;
import com.arsenalgraft.network.ArcaneStatePacket;
import com.arsenalgraft.network.BodySignalEventPacket;
import com.arsenalgraft.network.WorldVfxPacket;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端权威的四路线主动技能运行时。
 *
 * <p>负责 8 个空间/物理主动动词的真实判定、资源优先扣除与压力兜底、双段技能状态管理
 * （琥珀静滞壳提前震碎、返途系绳二段回溯）、猛扑飞行碰撞窗口与狂嚎吸血窗口。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class ActiveSkillRuntime {
    private static final int RECAST_DEBOUNCE_TICKS = 8;

    private static final Map<UUID, Anchor> ANCHORS = new ConcurrentHashMap<>();
    private static final Map<UUID, ShellState> SHELLS = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<Projectile, Vec3>> FROZEN_PROJECTILES = new ConcurrentHashMap<>();
    private static final Map<UUID, LungeState> LUNGES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FALL_GRACE_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FRENZY_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, DodgeWindow> SIDESTEP_DODGE_UNTIL = new ConcurrentHashMap<>();

    private record DodgeWindow(ServerLevel level, long expiresAt) {}

    private record Anchor(ServerLevel level, Vec3 position, long expiresAt) {}
    private record ShellState(ServerLevel level, Vec3 fixedCenter, int ticksLeft, UUID sourceSlotId,
                              String protocolId, int fullCooldown, int colorRgb) {}
    private record LungeState(UUID sourceSlotId, String protocolId, float damage, long expiresAt) {}

    private enum CastResult { FAILED, FULL_COOLDOWN, EXTENDED_COOLDOWN, DEBOUNCE_ONLY }

    static {
        PlayerCleanupRegistry.register("active_skills", id -> {
            ANCHORS.remove(id);
            SHELLS.remove(id);
            FROZEN_PROJECTILES.remove(id);
            LUNGES.remove(id);
            FALL_GRACE_UNTIL.remove(id);
            FRENZY_UNTIL.remove(id);
            SIDESTEP_DODGE_UNTIL.remove(id);
            ActiveSkills.clearProtocolCooldowns(id);
        });
    }

    private ActiveSkillRuntime() {}

    public static boolean castKey(ServerPlayer player, String key) {
        if (player == null || key == null || key.isEmpty()) return false;
        for (ActiveSkills.Choice choice : ActiveSkills.choices(player)) {
            if (choice.key().equals(key)) {
                return castChoice(player, choice);
            }
        }
        return false;
    }

    static boolean castChoice(ServerPlayer player, ActiveSkills.Choice choice) {
        if (choice == null || !player.isAlive() || player.isSpectator()) return false;
        if (choice.entry() == null) {
            if (choice.protocol() != null) return ProtocolExecutor.execute(player, choice.protocol(), 1);
            var instance = VoidAspectAccess.findFirst(player).orElse(null);
            if (instance == null || !VoidAspectAccess.selectSpell(instance, choice.bookSlot(), choice.spellIndex())) {
                return false;
            }
            return VoidAspectAccess.castSelectedSpell(player, instance);
        }
        ActiveSkills.Entry entry = choice.entry();
        if (entry.arcaneArt() != null) {
            ArcaneArtComponent art = entry.arcaneArt();
            ArcaneArts.Entry legacy = new ArcaneArts.Entry(entry.modification(), art);
            return ArcaneRuntime.castArt(player, legacy);
        }
        ActiveSkillComponent skill = entry.activeSkill();
        if (skill == null) return false;
        return ProtocolExecutor.executeLegacy(player, skill, entry.level(), entry.modification().getSlotId());
    }

    /** Compatibility bridge used by ProtocolExecutor for the eight persisted legacy components. */
    static boolean castLegacySkill(ServerPlayer player, ActiveSkillComponent skill, int level, UUID slotId) {
        if (skill == null || !skill.ready()) {
            player.displayClientMessage(Component.translatable("message.arsenalgraft.skill.cooldown"), true);
            return true;
        }
        CastResult outcome = switch (skill.kind()) {
            case HYDRAULIC_WINCH -> hydraulicWinch(player, skill, level);
            case PREDATOR_LUNGE -> predatorLunge(player, skill, level, slotId);
            case PHASE_STEP -> phaseStep(player, skill, level);
            case SEISMIC_PING -> seismicPing(player, skill, level);
            case VENT_SLAM -> ventSlam(player, skill, level);
            case GRUDGE_ROAR -> grudgeRoar(player, skill, level);
            case AMBER_SHELL -> amberShell(player, skill, level, slotId);
            case RETURN_TETHER -> returnTether(player, skill, level);
            case PHASE_SIDESTEP -> phaseSidestep(player, skill, level);
        };
        if (outcome == CastResult.FAILED) return false;
        int cd = switch (outcome) {
            case DEBOUNCE_ONLY -> RECAST_DEBOUNCE_TICKS;
            case EXTENDED_COOLDOWN -> Math.round(effectiveMaxCooldown(skill, level) * 1.20F);
            case FULL_COOLDOWN -> effectiveMaxCooldown(skill, level);
            case FAILED -> 0;
        };
        if (cd > 0) {
            skill.spend(cd);
            PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
        }
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        BodySignalEventPacket.broadcast(player, pulseKindFor(skill.kind()), 1.0F);
        return true;
    }

    private static int effectiveMaxCooldown(ActiveSkillComponent skill, int level) {
        if (skill.kind() == ActiveSkillComponent.Kind.PHASE_SIDESTEP) {
            return phaseSidestepCooldown(skill.maxCooldown(), level);
        }
        return skill.maxCooldown();
    }

    public static int phaseSidestepCooldown(int baseTicks, int level) {
        return Math.max(60, Math.round(baseTicks * (1.0F - 0.15F * Math.max(0, level - 1))));
    }

    public static double phaseSidestepDistance(int level) {
        return 4.5D + 0.75D * Math.max(0, Math.min(3, level) - 1);
    }

    private static BodySignalEventPacket.EventKind pulseKindFor(ActiveSkillComponent.Kind kind) {
        return switch (kind) {
            case HYDRAULIC_WINCH, VENT_SLAM -> BodySignalEventPacket.EventKind.SKILL_CAST_MECH;
            case PREDATOR_LUNGE, GRUDGE_ROAR -> BodySignalEventPacket.EventKind.SKILL_CAST_FLESH;
            case PHASE_SIDESTEP -> BodySignalEventPacket.EventKind.SKILL_CAST_PHASE;
            default -> BodySignalEventPacket.EventKind.SKILL_CAST_ARCANE;
        };
    }

    public static void tick(ServerPlayer player) {
        if (player == null || !player.isAlive()) return;
        ActiveSkills.tickServerProtocolCooldowns(player);
        ProtocolExecutor.tick(player);
        UUID id = player.getUUID();
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();

        // 液压锚钩安全着陆保护窗（50 tick 内免摔伤）
        Long grace = FALL_GRACE_UNTIL.get(id);
        if (grace != null) {
            if (now <= grace) {
                player.resetFallDistance();
                if (player.onGround() && now > grace - 40) FALL_GRACE_UNTIL.remove(id);
            } else {
                FALL_GRACE_UNTIL.remove(id);
            }
        }

        // 捕食猛扑 12 tick 飞行撞击扫掠（命中首个目标触发击退/断引信/击杀返 CD）
        LungeState lunge = LUNGES.get(id);
        if (lunge != null) {
            if (now > lunge.expiresAt()) {
                LUNGES.remove(id);
            } else {
                LivingEntity hit = level.getEntitiesOfClass(LivingEntity.class,
                                player.getBoundingBox().inflate(1.65),
                                e -> e != player && e.isAlive())
                        .stream()
                        .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
                        .orElse(null);
                if (hit != null) {
                    LUNGES.remove(id);
                    resolveLungeImpact(player, hit, lunge);
                }
            }
        }

        // 返途系绳锚点存续与信标环
        Anchor anchor = ANCHORS.get(id);
        if (anchor != null) {
            if (anchor.expiresAt() <= now) {
                ANCHORS.remove(id);
            } else if (anchor.level() == level && now % 20 == 0) {
                fx(player, WorldVfxPacket.Kind.PULSE_RING, anchor.position().add(0, 0.2, 0),
                        Vec3.ZERO, 1.35F, 0.45F, 0x8CCBFF);
            }
        }

        // 琥珀静滞壳：冻结半径内敌方投射物，到期自动震碎并进入完整冷却
        ShellState shell = SHELLS.get(id);
        if (shell != null) {
            if (shell.level() != level) {
                SHELLS.remove(id);
                releaseFrozenProjectiles(id, player.position(), false);
            } else {
                Vec3 center = shell.fixedCenter() != null ? shell.fixedCenter() : player.position().add(0, 1.0, 0);
                Map<Projectile, Vec3> frozen = FROZEN_PROJECTILES.computeIfAbsent(id, ignored -> new ConcurrentHashMap<>());
                AABB box = new AABB(center, center).inflate(2.85);
                for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, box,
                        p -> p.isAlive() && p.getOwner() != player)) {
                    frozen.putIfAbsent(projectile, projectile.position());
                    projectile.setDeltaMovement(Vec3.ZERO);
                    projectile.setNoGravity(true);
                    projectile.hurtMarked = true;
                }
                if (shell.fixedCenter() != null) {
                    for (Mob mob : level.getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
                        mob.setDeltaMovement(Vec3.ZERO);
                        mob.hurtMarked = true;
                    }
                }
                if (shell.fixedCenter() == null) {
                    player.resetFallDistance();
                }
                if (shell.ticksLeft() <= 1) {
                    SHELLS.remove(id);
                    shatterShell(player, center, shell.colorRgb());
                    applyFullCooldown(player, shell.sourceSlotId(), shell.protocolId(), shell.fullCooldown());
                } else {
                    SHELLS.put(id, new ShellState(shell.level(), shell.fixedCenter(),
                            shell.ticksLeft() - 1, shell.sourceSlotId(), shell.protocolId(),
                            shell.fullCooldown(), shell.colorRgb()));
                }
            }
        }

        Long frenzy = FRENZY_UNTIL.get(id);
        if (frenzy != null && now > frenzy) {
            FRENZY_UNTIL.remove(id);
        }

        DodgeWindow dodge = SIDESTEP_DODGE_UNTIL.get(id);
        if (dodge != null && (dodge.level() != level || now > dodge.expiresAt())) {
            SIDESTEP_DODGE_UNTIL.remove(id);
        }
    }

    /** 侧闪短暂闪避窗只拦截常规战斗/弹射物/魔法伤害，绝不吞掉虚空、摔落、饥饿、溺水或破无敌真伤。 */
    public static boolean canDodgeDamage(net.minecraft.world.damagesource.DamageSource source) {
        if (source == null) return false;
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.FALL)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.STARVE)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.DROWN)
                && !source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event) {
        SIDESTEP_DODGE_UNTIL.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onSidestepDodge(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        DodgeWindow dodge = SIDESTEP_DODGE_UNTIL.get(player.getUUID());
        if (dodge == null) return;
        if (dodge.level() != player.serverLevel() || player.serverLevel().getGameTime() > dodge.expiresAt()) {
            SIDESTEP_DODGE_UNTIL.remove(player.getUUID());
            return;
        }
        if (!canDodgeDamage(event.getSource())) return;
        event.setCanceled(true);
        fx(player, WorldVfxPacket.Kind.PULSE_RING, player.position().add(0, 0.9, 0),
                Vec3.ZERO, 1.4F, 0.65F, 0xC87AFF);
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        Long until = FRENZY_UNTIL.get(player.getUUID());
        if (until == null || player.serverLevel().getGameTime() > until) return;
        float heal = Math.min(6.0F, event.getNewDamage() * 0.15F);
        if (heal >= 0.4F) {
            player.heal(heal);
        }
    }

    public static void clearAll() {
        ANCHORS.clear();
        SHELLS.clear();
        FROZEN_PROJECTILES.clear();
        LUNGES.clear();
        FALL_GRACE_UNTIL.clear();
        FRENZY_UNTIL.clear();
        SIDESTEP_DODGE_UNTIL.clear();
        ProtocolExecutor.clearAll();
        ActiveSkills.clearAllProtocolCooldowns();
    }

    private static void applyFullCooldown(ServerPlayer player, UUID sourceSlotId, String protocolId, int ticks) {
        if (ticks <= 0) return;
        if (protocolId != null && !protocolId.isEmpty()) {
            ActiveSkills.spendProtocolCooldown(player, protocolId, ticks);
            PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
            return;
        }
        if (sourceSlotId == null) return;
        for (ActiveSkills.Entry entry : ActiveSkills.entries(player)) {
            if (entry.modification().getSlotId().equals(sourceSlotId) && entry.activeSkill() != null) {
                entry.activeSkill().spend(ticks);
                PacketDistributor.sendToPlayer(player, ArcaneStatePacket.from(player));
                return;
            }
        }
    }

    private static void resolveLungeImpact(ServerPlayer p, LivingEntity target, LungeState lunge) {
        if (target instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
            creeper.setTarget(null);
        }
        Vec3 push = target.position().subtract(p.position());
        Vec3 dir = push.horizontalDistanceSqr() > 1e-4 ? new Vec3(push.x, 0, push.z).normalize() : p.getLookAngle();
        double kb = target instanceof Creeper ? 1.65 : 1.25;
        target.setDeltaMovement(dir.x * kb, 0.45, dir.z * kb);
        target.hurtMarked = true;
        hurt(p, target, lunge.damage(), false);
        fx(p, WorldVfxPacket.Kind.GROUND_SLAM, target.position(), dir, 2.8F, 1.05F, 0xE66A4B);
        fx(p, WorldVfxPacket.Kind.BLEED_BURST, target.position().add(0, 0.8, 0), dir, 2.2F, 0.9F, 0xC83A3A);
        p.serverLevel().playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                SoundSource.PLAYERS, 1.0F, 0.85F);
        if (!target.isAlive()) {
            // 击杀返还 50% 冷却并微回血与饱食
            if (lunge.protocolId() != null && !lunge.protocolId().isEmpty()) {
                int currentCd = ActiveSkills.protocolCooldown(p, lunge.protocolId());
                if (currentCd > 1) {
                    ActiveSkills.setProtocolCooldown(p, lunge.protocolId(), currentCd / 2);
                    PacketDistributor.sendToPlayer(p, ArcaneStatePacket.from(p));
                }
            } else if (lunge.sourceSlotId() != null) {
                for (ActiveSkills.Entry entry : ActiveSkills.entries(p)) {
                    if (entry.modification().getSlotId().equals(lunge.sourceSlotId()) && entry.activeSkill() != null) {
                        entry.activeSkill().syncCooldown(entry.activeSkill().cooldown() / 2);
                        PacketDistributor.sendToPlayer(p, ArcaneStatePacket.from(p));
                        break;
                    }
                }
            }
            p.heal(3.0F);
            p.getFoodData().eat(2, 0.4F);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS, 0.75F, 1.25F);
        }
    }

    private static BodySignalNetwork network(ServerPlayer player) { return PlayerBodySignalRuntime.network(player); }

    private static double signal(ServerPlayer player, BodySignal signal) {
        return network(player).read(signal).map(v -> v.strength()).orElse(0.0D);
    }

    /** 按信号生命周期安全累加（STATE 走 setState，DECAYING_STATE 走 addDecayingState，避免生命周期异常）。 */
    public static void addSignal(BodySignalNetwork net, BodySignal signal, double delta, String source) {
        if (net == null || signal == null || delta <= 0.0D) return;
        switch (signal.lifecycle()) {
            case STATE -> {
                double current = net.read(signal).map(v -> v.strength()).orElse(0.0D);
                net.setState(signal, current + delta, source, null);
            }
            case DECAYING_STATE -> net.addDecayingState(signal, delta, source, null);
            case PULSE -> net.pulse(signal, delta, source, null);
        }
    }

    private static double consume(ServerPlayer player, BodySignal signal, double amount) {
        BodySignalNetwork net = network(player);
        double current = signal(player, signal);
        double used = Math.min(current, amount);
        if (used <= 1e-6) return 0.0D;
        if (used >= current - 1e-6) net.clear(signal);
        else {
            switch (signal.lifecycle()) {
                case STATE -> net.setState(signal, current - used, "active_skill", null);
                case DECAYING_STATE -> net.setDecayingState(signal, current - used, "active_skill", null);
                case PULSE -> net.clear(signal);
            }
        }
        return used;
    }

    private static double consumeEither(ServerPlayer player, BodySignal first, BodySignal second, double amount) {
        double used = consume(player, first, amount);
        return used + consume(player, second, Math.max(0.0D, amount - used));
    }

    static double consumeProtocolSignal(ServerPlayer player, BodySignal signal, double amount) {
        return consume(player, signal, amount);
    }

    static void grantProtocolFallGrace(ServerPlayer player) {
        if (player != null) FALL_GRACE_UNTIL.put(player.getUUID(), player.serverLevel().getGameTime() + 50L);
    }

    static void armProtocolLunge(ServerPlayer player, String protocolId, float damage) {
        if (player == null) return;
        LUNGES.put(player.getUUID(), new LungeState(null, protocolId, damage, player.serverLevel().getGameTime() + 12L));
    }

    static void beginProtocolFrenzy(ServerPlayer player) {
        if (player == null) return;
        FRENZY_UNTIL.put(player.getUUID(), player.serverLevel().getGameTime() + 100L);
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 0, true, true));
    }

    private static void heat(ServerPlayer player, double amount) {
        addSignal(network(player), BodySignal.HEAT, amount, "active_skill");
    }

    private static void fx(ServerPlayer p, WorldVfxPacket.Kind kind, Vec3 pos, Vec3 dir,
                           float radius, float scale, int color) {
        WorldVfxPacket.broadcast(p.serverLevel(), kind, pos.x, pos.y, pos.z,
                (float) dir.x, (float) dir.y, (float) dir.z, radius, scale, color, 0, 14);
    }

    private static boolean hurt(ServerPlayer player, LivingEntity target, float damage, boolean arcane) {
        return RuleDamageDealer.dealWithOwnCooldown(player, target,
                arcane ? ArsenalDamageTypes.ARCANE : ArsenalDamageTypes.KINETIC, damage);
    }

    /** 1. 液压锚钩（Early · 机械）：拉怪断弓 / 锚定方块飞索越障 + 50 tick 免摔保护。 */
    private static CastResult hydraulicWinch(ServerPlayer p, ActiveSkillComponent skill, int level) {
        Vec3 start = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        LivingEntity target = p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                        p.getBoundingBox().expandTowards(look.scale(16)).inflate(1.2),
                        e -> e != p && e.isAlive() && e.position().distanceToSqr(start) <= 256)
                .stream()
                .filter(e -> e.getEyePosition().subtract(start).normalize().dot(look) >= 0.84)
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(p)))
                .orElse(null);

        if (target != null) {
            Vec3 pull = p.position().subtract(target.position());
            Vec3 dir = pull.lengthSqr() > 1e-4 ? pull.normalize() : look.scale(-1);
            target.stopUsingItem();
            target.setDeltaMovement(dir.x * 1.25, 0.38, dir.z * 1.25);
            target.hurtMarked = true;
            hurt(p, target, 6.0F + 2.0F * level, false);
            fx(p, WorldVfxPacket.Kind.CHAIN_ARC, start, dir.scale(-1), (float) pull.length(), 1.0F, 0xE6A23C);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PISTON_CONTRACT,
                    SoundSource.PLAYERS, 0.9F, 1.2F);
        } else {
            HitResult ray = p.pick(16.0D, 0.0F, false);
            if (ray.getType() != HitResult.Type.BLOCK || !(ray instanceof BlockHitResult block)) {
                p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.no_anchor"), true);
                return CastResult.FAILED;
            }
            Vec3 anchor = block.getLocation();
            Vec3 delta = anchor.subtract(p.position());
            double dist = Math.max(0.5, delta.length());
            Vec3 dir = delta.scale(1.0 / dist);
            double speed = Math.min(1.55, 0.55 + dist * 0.11);
            p.setDeltaMovement(dir.x * speed, Math.max(0.32, dir.y * speed + 0.25), dir.z * speed);
            p.hurtMarked = true;
            p.resetFallDistance();
            FALL_GRACE_UNTIL.put(p.getUUID(), p.serverLevel().getGameTime() + 50L);
            fx(p, WorldVfxPacket.Kind.CHAIN_ARC, start, dir, (float) dist, 1.0F, 0xE6A23C);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PISTON_EXTEND,
                    SoundSource.PLAYERS, 0.95F, 1.15F);
            p.serverLevel().playSound(null, BlockPos.containing(anchor), SoundEvents.CHAIN_PLACE,
                    SoundSource.PLAYERS, 0.8F, 1.2F);
        }
        boolean paid = consumeEither(p, BodySignal.HYDRAULIC_PRESSURE, BodySignal.CAPACITOR_CHARGE, 4.0) >= 3.9;
        if (!paid) {
            heat(p, 6.0);
            return CastResult.EXTENDED_COOLDOWN;
        }
        return CastResult.FULL_COOLDOWN;
    }

    /** 2. 捕食猛扑（Early · 血肉）：3D 俯冲跃击 + 12 tick 撞击扫掠 + 击杀返 50% 冷却。 */
    private static CastResult predatorLunge(ServerPlayer p, ActiveSkillComponent skill, int level, UUID slotId) {
        Vec3 look = p.getLookAngle();
        double vy = Math.max(0.24, Math.min(0.72, look.y * 0.65 + 0.36));
        p.setDeltaMovement(look.x * 1.38, vy, look.z * 1.38);
        p.hurtMarked = true;
        p.resetFallDistance();
        float damage = (float) (12.0 * Math.pow(1.32, Math.max(0, level - 1)));
        LUNGES.put(p.getUUID(), new LungeState(slotId, null, damage, p.serverLevel().getGameTime() + 12L));
        fx(p, WorldVfxPacket.Kind.PULSE_RING, p.position().add(0, 0.4, 0), look, 1.8F, 0.7F, 0xD94B43);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.RAVAGER_STEP,
                SoundSource.PLAYERS, 0.9F, 1.35F);
        p.causeFoodExhaustion(1.2F);
        double biomass = consume(p, BodySignal.BIOMASS, 2.0);
        addSignal(network(p), BodySignal.REJECTION, biomass >= 1.5 ? 2.0 : 4.0, "predator_lunge");
        return CastResult.FULL_COOLDOWN;
    }

    /** 3. 相位踏镜（Early · 法术）：安全 10 格视线折跃 + 沿光弦切伤（引力场内目标 ×1.5）。 */
    private static CastResult phaseStep(ServerPlayer p, ActiveSkillComponent skill, int level) {
        Vec3 origin = p.position();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 dest = findSafeBlinkDestination(p, origin, eye, look, 10.0);
        if (dest == null) {
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
            return CastResult.FAILED;
        }
        p.teleportTo(dest.x, dest.y, dest.z);
        p.resetFallDistance();
        Vec3 delta = dest.subtract(origin);
        double len = Math.max(0.5, delta.length());
        Vec3 dir = delta.scale(1.0 / len);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, origin.add(0, 0.6, 0), Vec3.ZERO, 1.8F, 0.9F, 0x5CE6F5);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, dest.add(0, 0.6, 0), Vec3.ZERO, 2.0F, 1.0F, 0x9F8CFF);
        fx(p, WorldVfxPacket.Kind.CHAIN_ARC, origin.add(0, 1.0, 0), dir, (float) len, 1.0F, 0xBDA8FF);
        p.serverLevel().playSound(null, BlockPos.containing(dest), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.85F, 1.25F);
        p.serverLevel().playSound(null, BlockPos.containing(dest), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.7F, 1.4F);

        AABB corridor = new AABB(origin, dest).inflate(1.6);
        float baseDamage = (float) (10.0 * Math.pow(1.32, Math.max(0, level - 1)));
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, corridor,
                x -> x != p && x.isAlive())) {
            if (distanceToSegmentSqr(e.position().add(0, e.getBbHeight() * 0.5, 0),
                    origin.add(0, 1.0, 0), dest.add(0, 1.0, 0)) <= 1.55 * 1.55) {
                double bonus = ArcaneRuntime.isInsideGravityField(e) ? 1.5D : 1.0D;
                hurt(p, e, (float) (baseDamage * bonus), true);
            }
        }
        if (ArcaneEnergy.current(p) >= 20) ArcaneEnergy.consume(p, 20);
        else addSignal(network(p), BodySignal.ARCANE_PRESSURE, 8.0, "phase_step");
        return CastResult.FULL_COOLDOWN;
    }

    private static Vec3 findSafeBlinkDestination(ServerPlayer p, Vec3 origin, Vec3 eye, Vec3 look, double maxDist) {
        AABB baseBox = p.getBoundingBox();
        for (double dist = maxDist; dist >= 2.0; dist -= 0.5) {
            Vec3 raw = origin.add(look.scale(dist));
            for (double yOff : new double[]{0.0, 0.6, 1.1, -0.5}) {
                Vec3 candidate = raw.add(0, yOff, 0);
                if (p.serverLevel().noCollision(p, baseBox.move(candidate.subtract(origin)))) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static double distanceToSegmentSqr(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSqr = ab.lengthSqr();
        if (lenSqr < 1e-6) return point.distanceToSqr(a);
        double t = Math.clamp(point.subtract(a).dot(ab) / lenSqr, 0.0, 1.0);
        return point.distanceToSqr(a.add(ab.scale(t)));
    }

    /** 4. 骨鸣震探（Early · 生存）：22 格穿墙透视敌人 + 扫描 12 格内最近矿脉方位与距离。 */
    private static CastResult seismicPing(ServerPlayer p, ActiveSkillComponent skill, int level) {
        fx(p, WorldVfxPacket.Kind.PULSE_RING, p.position().add(0, 0.3, 0), Vec3.ZERO, 22.0F, 1.0F, 0xF2C36B);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.9F, 0.85F);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 0.75F);
        int revealed = 0;
        for (Mob mob : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(22), Entity::isAlive)) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0, true, false));
            revealed++;
        }
        BlockPos nearest = null;
        double nearestDistSqr = Double.MAX_VALUE;
        BlockPos center = p.blockPosition();
        for (int x = -12; x <= 12; x += 2) {
            for (int y = -8; y <= 8; y += 2) {
                for (int z = -12; z <= 12; z += 2) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (p.serverLevel().getBlockState(candidate).is(Tags.Blocks.ORES)) {
                        double d = candidate.distSqr(center);
                        if (d < nearestDistSqr) {
                            nearest = candidate;
                            nearestDistSqr = d;
                        }
                    }
                }
            }
        }
        if (nearest != null) {
            long dist = Math.round(Math.sqrt(nearestDistSqr));
            String dirKey = compassKey(nearest.getX() - center.getX(), nearest.getZ() - center.getZ());
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.ore_dir",
                    Component.translatable("opening.arsenalgraft.dir." + dirKey), dist, revealed), true);
            Vec3 dir = Vec3.atCenterOf(nearest).subtract(p.getEyePosition()).normalize();
            for (int i = 1; i <= 3; i++) {
                p.serverLevel().sendParticles(ParticleTypes.END_ROD,
                        p.getX() + dir.x * (1.2 + i * 0.9),
                        p.getEyeY() + dir.y * (1.2 + i * 0.9),
                        p.getZ() + dir.z * (1.2 + i * 0.9),
                        3, 0.1, 0.1, 0.1, 0.01);
            }
        } else {
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.ping_mobs", revealed), true);
        }
        network(p).setState(BodySignal.VIBRATION_MAP, 1.0, "seismic_ping", null);
        p.causeFoodExhaustion(0.8F);
        addSignal(network(p), BodySignal.NEURAL_OVERLOAD, 3.0, "seismic_ping");
        return CastResult.FULL_COOLDOWN;
    }

    private static String compassKey(int dx, int dz) {
        if (Math.abs(dx) > Math.abs(dz) * 2) return dx > 0 ? "e" : "w";
        if (Math.abs(dz) > Math.abs(dx) * 2) return dz > 0 ? "s" : "n";
        return (dz < 0 ? "n" : "s") + (dx > 0 ? "e" : "w");
    }

    /** 5. 泄压炮拳（Mid · 机械）：扇形高压冲击、弹反锥内弹幕、撞墙追加眩晕重击。 */
    private static CastResult ventSlam(ServerPlayer p, ActiveSkillComponent skill, int level) {
        Vec3 look = p.getLookAngle();
        double stored = consume(p, BodySignal.STORED_IMPACT, 16.0);
        double steam = consume(p, BodySignal.STEAM_CHARGE, 12.0);
        double power = stored + steam;
        boolean fallbackHeat = power <= 0.01;
        if (fallbackHeat) heat(p, 10.0);

        fx(p, WorldVfxPacket.Kind.STEAM_BLAST, p.position().add(look.scale(1.8)).add(0, 1.0, 0),
                look, 7.5F, 1.25F, 0xBDEBFF);
        fx(p, WorldVfxPacket.Kind.GROUND_SLAM, p.position().add(look.scale(2.5)),
                look, 4.5F, 1.1F, 0xE6A23C);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.0F, 0.7F);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.55F, 1.35F);

        int reflected = 0;
        for (Projectile proj : p.serverLevel().getEntitiesOfClass(Projectile.class,
                p.getBoundingBox().inflate(7.5), pr -> pr.isAlive() && pr.getOwner() != p)) {
            Vec3 toProj = proj.position().subtract(p.getEyePosition());
            if (toProj.lengthSqr() > 1e-4 && toProj.normalize().dot(look) >= 0.42) {
                proj.setOwner(p);
                proj.setDeltaMovement(look.scale(1.9));
                proj.hurtMarked = true;
                reflected++;
            }
        }
        if (reflected > 0) {
            BodySignalEventPacket.send(p, BodySignalEventPacket.EventKind.ARROW_REDIRECT, reflected);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F, 1.3F);
        }

        float baseDamage = (float) ((16.0 + power * 1.4) * Math.pow(1.32, Math.max(0, level - 1)));
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(7.5), x -> x != p && x.isAlive())) {
            Vec3 d = e.position().subtract(p.position());
            if (d.lengthSqr() <= 1e-4) continue;
            Vec3 dir = d.normalize();
            if (dir.dot(look) >= 0.45) {
                e.setDeltaMovement(dir.x * 1.35, 0.38, dir.z * 1.35);
                e.hurtMarked = true;
                boolean wallBehind = !p.serverLevel().getBlockState(
                        BlockPos.containing(e.position().add(dir.x * 1.6, 0.5, dir.z * 1.6))).isAir();
                float totalDamage = wallBehind ? baseDamage + 14.0F : baseDamage;
                hurt(p, e, totalDamage, false);
                if (wallBehind) {
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 3, true, true));
                    p.serverLevel().playSound(null, e.blockPosition(), SoundEvents.ANVIL_LAND,
                            SoundSource.PLAYERS, 0.65F, 1.15F);
                }
            }
        }
        return fallbackHeat ? CastResult.EXTENDED_COOLDOWN : CastResult.FULL_COOLDOWN;
    }

    /** 6. 裂脊狂嚎（Mid · 血肉）：引爆怨恨、打断苦力怕、掀飞贴身怪群并开启 5 秒吸血狂热。 */
    private static CastResult grudgeRoar(ServerPlayer p, ActiveSkillComponent skill, int level) {
        double grudge = consume(p, BodySignal.GRUDGE, 60.0);
        if (grudge <= 0.01) {
            if (p.getHealth() > 6.0F) p.hurt(p.damageSources().generic(), 2.0F);
            p.causeFoodExhaustion(1.5F);
            addSignal(network(p), BodySignal.REJECTION, 6.0, "grudge_roar");
        }
        fx(p, WorldVfxPacket.Kind.BLEED_BURST, p.position().add(0, 0.8, 0), Vec3.ZERO, 8.0F, 1.3F, 0xA91F3D);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, p.position().add(0, 0.3, 0), Vec3.ZERO, 8.0F, 1.0F, 0xD7445D);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.95F, 0.9F);

        float damage = (float) ((14.0 + grudge * 1.4) * Math.pow(1.32, Math.max(0, level - 1)));
        for (Mob mob : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(8.0), Entity::isAlive)) {
            if (mob instanceof Creeper creeper) {
                creeper.setSwellDir(-1);
                creeper.setTarget(null);
            }
            Vec3 d = mob.position().subtract(p.position());
            Vec3 dir = d.lengthSqr() > 1e-4 ? d.normalize() : p.getLookAngle();
            double kb = mob instanceof Creeper ? 1.65 : 1.25;
            mob.setDeltaMovement(dir.x * kb, 0.45, dir.z * kb);
            mob.hurtMarked = true;
            hurt(p, mob, damage, false);
        }
        FRENZY_UNTIL.put(p.getUUID(), p.serverLevel().getGameTime() + 100L);
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 0, true, true));
        return CastResult.FULL_COOLDOWN;
    }

    /** 7. 琥珀静滞壳（Mid · 生存）：保护自身或远程护佑镇守核心，冻结弹幕；再按提前震碎反弹。 */
    private static CastResult amberShell(ServerPlayer p, ActiveSkillComponent skill, int level, UUID slotId) {
        ShellState existing = SHELLS.remove(p.getUUID());
        if (existing != null) {
            Vec3 center = existing.fixedCenter() != null ? existing.fixedCenter() : p.position().add(0, 1.0, 0);
            shatterShell(p, center, existing.colorRgb());
            return CastResult.FULL_COOLDOWN;
        }
        Vec3 coreCenter = null;
        HitResult ray = p.pick(18.0D, 0.0F, false);
        if (ray.getType() == HitResult.Type.BLOCK && ray instanceof BlockHitResult blockHit) {
            coreCenter = Vec3.atCenterOf(blockHit.getBlockPos());
        } else if (ray.getType() == HitResult.Type.ENTITY && ray.getLocation() != null) {
            coreCenter = ray.getLocation();
        }
        SHELLS.put(p.getUUID(), new ShellState(p.serverLevel(), coreCenter, 44, slotId, null, skill.maxCooldown(), 0xEBCB72));
        Vec3 center = coreCenter != null ? coreCenter : p.position().add(0, 1.0, 0);
        if (coreCenter == null) {
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 44, 2, true, false));
            p.extinguishFire();
            p.resetFallDistance();
        }
        WorldVfxPacket.broadcast(p.serverLevel(), WorldVfxPacket.Kind.DEFLECT_SHIELD,
                center.x, center.y, center.z, 0, 1, 0, 2.85F, 2.5F, 0xEBCB72, 1, 44);
        p.serverLevel().playSound(null, BlockPos.containing(center), SoundEvents.AMETHYST_BLOCK_PLACE,
                SoundSource.PLAYERS, 1.0F, 0.85F);
        p.causeFoodExhaustion(1.5F);
        addSignal(network(p), BodySignal.NEURAL_OVERLOAD, 5.0, "amber_shell");
        return CastResult.DEBOUNCE_ONLY;
    }

    /** 协议壳状态结果：若已有壳则提前震碎并返回受击生物列表，否则开启 3D 六边形静滞罩。 */
    record ProtocolShellOutcome(boolean shattered, Vec3 center, java.util.List<LivingEntity> hitEntities, float shatterDamage) {}

    static ProtocolShellOutcome beginOrShatterProtocolShell(ServerPlayer player, String protocolId,
                                                            Vec3 center, int ticks, int fullCooldown,
                                                            int colorRgb, float scale) {
        if (player == null || center == null) {
            return new ProtocolShellOutcome(false, Vec3.ZERO, java.util.List.of(), 0.0F);
        }
        ShellState existing = SHELLS.remove(player.getUUID());
        if (existing != null) {
            Vec3 shatterCenter = existing.fixedCenter() == null ? player.position().add(0, 1.0, 0) : existing.fixedCenter();
            java.util.List<LivingEntity> hit = shatterShell(player, shatterCenter, existing.colorRgb());
            float dealt = 0.0F;
            for (LivingEntity e : hit) {
                float before = e.getHealth();
                hurt(player, e, 6.0F * Math.max(0.5F, scale), true);
                dealt += Math.max(0.0F, before - e.getHealth());
            }
            return new ProtocolShellOutcome(true, shatterCenter, hit, dealt);
        }
        boolean self = center.distanceToSqr(player.position().add(0, 1.0, 0)) < 1.2D;
        int safeTicks = Math.max(10, ticks);
        SHELLS.put(player.getUUID(), new ShellState(player.serverLevel(), self ? null : center,
                safeTicks, null, protocolId, Math.max(0, fullCooldown), colorRgb));
        if (self) {
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, safeTicks, 2, true, false));
            player.extinguishFire();
            player.resetFallDistance();
        }
        WorldVfxPacket.broadcast(player.serverLevel(), WorldVfxPacket.Kind.DEFLECT_SHIELD,
                center.x, center.y, center.z, 0, 1, 0, 2.85F, Math.max(1.9F, 2.4F * scale), colorRgb, 1, safeTicks);
        player.serverLevel().playSound(null, BlockPos.containing(center), SoundEvents.AMETHYST_BLOCK_PLACE,
                SoundSource.PLAYERS, 1.0F, 0.90F);
        addSignal(network(player), BodySignal.NEURAL_OVERLOAD, 5.0, "protocol_stasis_shell");
        return new ProtocolShellOutcome(false, center, java.util.List.of(), 0.0F);
    }

    private static java.util.List<LivingEntity> shatterShell(ServerPlayer p, Vec3 center, int colorRgb) {
        fx(p, WorldVfxPacket.Kind.BLOCKER_SHATTER, center, Vec3.ZERO, 3.2F, 1.4F, colorRgb == 0 ? 0xFFD47C : colorRgb);
        p.serverLevel().playSound(null, BlockPos.containing(center), SoundEvents.GLASS_BREAK,
                SoundSource.PLAYERS, 1.0F, 0.9F);
        int deflected = releaseFrozenProjectiles(p.getUUID(), center, true);
        if (deflected > 0) {
            BodySignalEventPacket.send(p, BodySignalEventPacket.EventKind.ARROW_REDIRECT, deflected);
        }
        com.arsenalgraft.synergy.SynergyProcRuntime.onStasisShellShatter(p, center);
        java.util.List<LivingEntity> affected = new java.util.ArrayList<>();
        AABB box = new AABB(center, center).inflate(3.2);
        for (Mob mob : p.serverLevel().getEntitiesOfClass(Mob.class, box, Entity::isAlive)) {
            Vec3 d = mob.position().subtract(center);
            Vec3 dir = d.lengthSqr() > 1e-4 ? d.normalize() : p.getLookAngle();
            mob.setDeltaMovement(dir.x * 1.25, 0.38, dir.z * 1.25);
            mob.hurtMarked = true;
            affected.add(mob);
        }
        return affected;
    }

    private static int releaseFrozenProjectiles(UUID ownerId, Vec3 center, boolean blastOutward) {
        Map<Projectile, Vec3> frozen = FROZEN_PROJECTILES.remove(ownerId);
        if (frozen == null || frozen.isEmpty()) return 0;
        int count = 0;
        for (Projectile projectile : frozen.keySet()) {
            if (projectile.isRemoved()) continue;
            projectile.setNoGravity(false);
            if (blastOutward) {
                Vec3 d = projectile.position().subtract(center);
                Vec3 dir = d.lengthSqr() > 1e-4 ? d.normalize() : new Vec3(0, 0.5, 1).normalize();
                projectile.setDeltaMovement(dir.scale(1.9));
                projectile.hurtMarked = true;
                count++;
            }
        }
        return count;
    }

    /** 8. 返途系绳（Mid · 生存）：一按钉锚（30s），潜行按取消，二按 128 格内瞬间回溯。 */
    private static CastResult returnTether(ServerPlayer p, ActiveSkillComponent skill, int level) {
        UUID id = p.getUUID();
        long now = p.serverLevel().getGameTime();
        Anchor current = ANCHORS.get(id);
        if (p.isCrouching() && current != null) {
            ANCHORS.remove(id);
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_cleared"), true);
            return CastResult.DEBOUNCE_ONLY;
        }
        if (current == null || current.expiresAt() <= now) {
            ANCHORS.put(id, new Anchor(p.serverLevel(), p.position(), now + 600L));
            fx(p, WorldVfxPacket.Kind.PULSE_RING, p.position().add(0, 0.2, 0), Vec3.ZERO, 2.0F, 1.0F, 0x8CCBFF);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.9F, 1.2F);
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_set"), true);
            return CastResult.DEBOUNCE_ONLY;
        }
        if (current.level() != p.serverLevel() || current.position().distanceToSqr(p.position()) > 128.0 * 128.0) {
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.tether_far"), true);
            return CastResult.FAILED;
        }
        Vec3 target = current.position();
        AABB box = p.getBoundingBox();
        if (!p.serverLevel().noCollision(p, box.move(target.subtract(p.position())))) {
            Vec3 lifted = target.add(0, 1.0, 0);
            if (p.serverLevel().noCollision(p, box.move(lifted.subtract(p.position())))) {
                target = lifted;
            } else {
                p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
                return CastResult.FAILED;
            }
        }
        Vec3 origin = p.position();
        p.teleportTo(target.x, target.y, target.z);
        p.resetFallDistance();
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 1, true, false));
        fx(p, WorldVfxPacket.Kind.PULSE_RING, origin.add(0, 0.5, 0), Vec3.ZERO, 2.0F, 1.0F, 0x8CCBFF);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, target.add(0, 0.5, 0), Vec3.ZERO, 2.2F, 1.0F, 0x8CCBFF);
        p.serverLevel().playSound(null, BlockPos.containing(target), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.95F, 1.05F);
        p.causeFoodExhaustion(1.5F);
        addSignal(network(p), BodySignal.NEURAL_OVERLOAD, 5.0, "return_tether");
        ANCHORS.remove(id);
        return CastResult.FULL_COOLDOWN;
    }

    /** 9. 相位折翼侧闪（Mid · 魔/机动 · 维改·折翼棱鳍专属）：沿横向/当前移速安全瞬步折跃 + 虚空残影 + 短窗闪避。 */
    private static CastResult phaseSidestep(ServerPlayer p, ActiveSkillComponent skill, int level) {
        ServerLevel sLevel = p.serverLevel();
        Vec3 origin = p.position();
        Vec3 look = p.getLookAngle();
        Vec3 horizLook = new Vec3(look.x, 0.0D, look.z);
        Vec3 fwd = horizLook.lengthSqr() > 1e-4 ? horizLook.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        Vec3 vel = p.getKnownMovement();
        Vec3 horizVel = new Vec3(vel.x, 0.0D, vel.z);
        if (horizVel.lengthSqr() <= 0.0025D) {
            Vec3 fallback = p.getDeltaMovement();
            horizVel = new Vec3(fallback.x, 0.0D, fallback.z);
        }
        Vec3 sideDir;
        if (horizVel.lengthSqr() > 0.0025D) {
            sideDir = horizVel.normalize();
        } else {
            double sign = ((p.tickCount / 20) % 2 == 0) ? 1.0D : -1.0D;
            sideDir = right.scale(sign).add(fwd.scale(0.30D)).normalize();
        }
        double maxDist = phaseSidestepDistance(level);
        Vec3 dest = findSafeSidestepDestination(sLevel, p, sideDir, maxDist);
        if (dest == null) {
            dest = findSafeSidestepDestination(sLevel, p, sideDir.scale(-1.0D), maxDist);
        }
        if (dest == null) {
            p.displayClientMessage(Component.translatable("message.arsenalgraft.skill.blocked"), true);
            return CastResult.FAILED;
        }
        p.teleportTo(dest.x, dest.y, dest.z);
        p.resetFallDistance();
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 24, 1, true, false));
        SIDESTEP_DODGE_UNTIL.put(p.getUUID(), new DodgeWindow(sLevel, sLevel.getGameTime() + 8L));

        Vec3 from = origin.add(0.0D, 0.95D, 0.0D);
        Vec3 to = dest.add(0.0D, 0.95D, 0.0D);
        Vec3 delta = to.subtract(from);
        float len = (float) Math.max(0.5D, delta.length());
        WorldVfxPacket.broadcast(sLevel, WorldVfxPacket.Kind.PROTOCOL_BEAM,
                from.x, from.y, from.z,
                (float) (delta.x / len), (float) (delta.y / len), (float) (delta.z / len),
                len, 1.05F, 0xC87AFF, 1, 14);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, origin.add(0.0D, 0.5D, 0.0D), Vec3.ZERO, 1.7F, 0.85F, 0x5CE6F5);
        fx(p, WorldVfxPacket.Kind.PULSE_RING, dest.add(0.0D, 0.5D, 0.0D), Vec3.ZERO, 1.9F, 0.95F, 0xC87AFF);
        sLevel.playSound(null, BlockPos.containing(dest), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.80F, 1.45F);
        sLevel.playSound(null, BlockPos.containing(dest), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.70F, 1.65F);

        double cost = skill.resourceCost() > 0 ? skill.resourceCost() : 16.0D;
        if (ArcaneEnergy.current(p) >= cost) ArcaneEnergy.consume(p, cost);
        else addSignal(network(p), BodySignal.ARCANE_PRESSURE, 6.0D, "phase_sidestep");
        return CastResult.FULL_COOLDOWN;
    }

    private static Vec3 findSafeSidestepDestination(ServerLevel level, Entity entity, Vec3 dir, double maxDist) {
        Vec3 origin = entity.position();
        Vec3 rayStart = origin.add(0.0D, 0.9D, 0.0D);
        AABB baseBox = entity.getBoundingBox();
        for (double dist = maxDist; dist >= 1.5D; dist -= 0.5D) {
            Vec3 raw = origin.add(dir.scale(dist));
            for (double yOff : new double[]{0.0D, 0.6D, 1.1D, -0.5D}) {
                Vec3 candidate = raw.add(0.0D, yOff, 0.0D);
                BlockPos pos = BlockPos.containing(candidate);
                if (!level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) continue;
                // 禁止穿墙侧闪：起点胸口到终点胸口之间必须无实心碰撞体遮挡
                Vec3 rayEnd = candidate.add(0.0D, 0.9D, 0.0D);
                var wallHit = level.clip(new net.minecraft.world.level.ClipContext(
                        rayStart, rayEnd,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, entity));
                if (wallHit.getType() == HitResult.Type.BLOCK) continue;
                if (!level.noCollision(entity, baseBox.move(candidate.subtract(origin)))) continue;
                if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) continue;
                // 严格可站立地面：正下方 3 格内须有非空、无危险流体、有真实碰撞箱的坚固方块
                BlockPos.MutableBlockPos cursor = pos.mutable();
                boolean hasSolidFloor = false;
                for (int down = 0; down < 3; down++) {
                    cursor.move(0, -1, 0);
                    if (!level.getFluidState(cursor).isEmpty()) break;
                    if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
                        hasSolidFloor = true;
                        break;
                    }
                }
                if (hasSolidFloor) return candidate;
            }
        }
        return null;
    }
}
