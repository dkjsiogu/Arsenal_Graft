package com.arsenalgraft.body.genetic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.GeneticStatePacket;
import com.arsenalgraft.rift.conquest.WorldPartBenefits;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.arsenalgraft.combat.RangedWeaponRuntime;

/** 人形器官通过安装实例和普通动作工作，共用食物补给并记录恢复债务，等级倍率收敛至 1.32^(level - 1)。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class GeneticRuntime {
    public static final double MAX_GENETIC_LEVEL_GROWTH = 1.32D;

    private GeneticRuntime() {}

    public static InstalledModification find(Player player, GeneticComponent.Kind kind) {
        InstalledModification best = null;
        for (InstalledModification mod : ModificationRegistry.getPlayerModifications(player)) {
            if (mod.isActive() && mod.getComponent(GeneticComponent.TYPE) instanceof GeneticComponent gene
                    && gene.isActive() && gene.kind() == kind && (best == null || mod.getLevel() > best.getLevel())) best = mod;
        }
        return best;
    }

    public static GeneticComponent component(Player player, GeneticComponent.Kind kind) {
        var mod = find(player, kind);
        return mod == null ? null : (GeneticComponent) mod.getComponent(GeneticComponent.TYPE);
    }

    public static void tick(ServerPlayer player, GeneticComponent gene) {
        var mod = find(player, gene.kind());
        if (mod == null || mod.getComponent(GeneticComponent.TYPE) != gene) return;
        boolean bovineBlessing = WorldPartBenefits.active(player, "bovine_life");
        boolean fed = bovineBlessing || player.getFoodData().getFoodLevel() > 6;
        boolean flying = GeneticMovement.controlsFlight(player) && player.getAbilities().flying;
        gene.advance(!flying && gene.cooldown() == 0, fed);
        if (!player.isAlive()) return;
        int level = Math.max(1, mod.getLevel());
        if (gene.kind() == GeneticComponent.Kind.INERTIA) {
            GeneticMovement.refresh(player);
            GeneticCombat.motion(player, gene, level);
            if (flying) {
                boolean cruising = GeneticCombat.cruising(player);
                if (!bovineBlessing) {
                    gene.spend(cruising ? 0.22f : 0.035f, 0);
                    player.causeFoodExhaustion(cruising ? 0.025f : 0.006f);
                }
                // Lv4~Lv5 高速掠过敌群时拉出真空音爆气流牵引周围敌人
                if (cruising && level >= 4 && player.tickCount % 6 == 0) {
                    pullSlipstreamEnemies(player);
                }
                if (player.tickCount % 5 == 0 && cruising)
                    sync(player, gene, GeneticStatePacket.Action.FLIGHT, player.position(),
                            (float) Math.min(GeneticMovement.maxSpeed(level), GeneticCombat.speed(player)));
            }
        } else if (gene.kind() == GeneticComponent.Kind.RECONSTRUCTION && gene.ready(player.getFoodData().getFoodLevel())) {
            // Lv3+ 细胞重建：消耗微量饱食度自动净化凋零/中毒/迟缓等负面体征
            if (level >= 3 && player.tickCount % 20 == 0 && cleanseNegativeEffects(player, bovineBlessing)) {
                player.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0,
                        player.getZ(), 8, 0.35, 0.45, 0.35, 0.02);
            }
            if (player.getHealth() < player.getMaxHealth() && player.tickCount % 20 == 0) {
                float before = player.getHealth();
                player.heal(Math.min(player.getMaxHealth() - before, player.getMaxHealth() * gene.healingFraction(level)));
                float healed = player.getHealth() - before;
                if (healed > 0) {
                    float fraction = healed / player.getMaxHealth();
                    if (!bovineBlessing) {
                        gene.spend(fraction * 200, 20);
                        player.causeFoodExhaustion(0.1f + fraction * 12);
                        strain(player, fraction * 12, "cellular_reconstruction");
                    }
                    sync(player, gene, GeneticStatePacket.Action.REPAIR, player.position().add(0, 0.9, 0), fraction);
                    if (player.tickCount % 60 == 0) player.serverLevel().playSound(null, player.blockPosition(),
                            SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.3f, 0.65f);
                }
            }
        }
        if (player.tickCount % 5 == 0) sync(player, gene, GeneticStatePacket.Action.NONE, player.position(), 0);
    }

    private static void pullSlipstreamEnemies(ServerPlayer player) {
        Vec3 pos = player.position();
        AABB wake = player.getBoundingBox().inflate(3.8D, 2.5D, 3.8D);
        boolean pulled = false;
        for (LivingEntity target : player.serverLevel().getEntitiesOfClass(LivingEntity.class, wake,
                e -> e != player && e.isAlive() && RangedWeaponRuntime.canDamage(player, e, false, false))) {
            Vec3 pull = pos.subtract(target.position());
            if (pull.lengthSqr() > 0.2D) {
                target.setDeltaMovement(target.getDeltaMovement().add(pull.normalize().scale(0.28D)).add(0, 0.12D, 0));
                target.hurtMarked = true;
                pulled = true;
            }
        }
        if (pulled) {
            player.serverLevel().sendParticles(ParticleTypes.CLOUD, pos.x, pos.y + 0.8, pos.z, 10, 0.5, 0.3, 0.5, 0.08);
        }
    }

    private static boolean cleanseNegativeEffects(ServerPlayer player, boolean freeMetabolism) {
        boolean cleansed = false;
        for (var effect : java.util.List.of(MobEffects.WITHER, MobEffects.POISON, MobEffects.MOVEMENT_SLOWDOWN, MobEffects.WEAKNESS)) {
            if (player.hasEffect(effect)) {
                player.removeEffect(effect);
                cleansed = true;
            }
        }
        if (cleansed && !freeMetabolism) {
            player.causeFoodExhaustion(1.2F);
        }
        return cleansed;
    }

    public static float damage(Player player, GeneticComponent.Kind kind) {
        var mod = find(player, kind);
        if (mod == null) return 0;
        GeneticComponent gene = (GeneticComponent) mod.getComponent(GeneticComponent.TYPE);
        var template = mod.getTemplate();
        double rawGrowth = template == null ? 1.0D : template.getLevelable().growth();
        double effectiveGrowth = rawGrowth > 1.0D ? Math.min(MAX_GENETIC_LEVEL_GROWTH, rawGrowth) : 1.0D;
        return (float) (gene.damage() * Math.pow(effectiveGrowth, Math.max(0, mod.getLevel() - 1)));
    }

    public static void strain(ServerPlayer player, double amount, String source) {
        var network = PlayerBodySignalRuntime.network(player);
        double current = network.read(BodySignal.REJECTION).map(value -> value.strength()).orElse(0.0);
        network.setState(BodySignal.REJECTION, current + amount, source, null);
    }

    public static void deactivate(ServerPlayer player, GeneticComponent gene) {
        if (gene.kind() == GeneticComponent.Kind.INERTIA) GeneticMovement.release(player);
        GeneticCombat.clear(player.getUUID());
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new GeneticStatePacket(player.level().dimension().location(),
                player.getId(), gene.kind(), gene.debt(), gene.cooldown(), gene.injuryTicks(), false, false, gene.fatigued(),
                GeneticStatePacket.Action.NONE, player.position(), 0));
    }

    public static void sync(ServerPlayer player, GeneticComponent gene, GeneticStatePacket.Action action, Vec3 origin, float strength) {
        boolean flying = GeneticMovement.controlsFlight(player) && player.getAbilities().flying;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new GeneticStatePacket(player.level().dimension().location(),
                player.getId(), gene.kind(), gene.debt(), gene.cooldown(), gene.injuryTicks(), true,
                flying, gene.fatigued(), action, origin, strength));
    }

    private static void release(Player player) {
        GeneticMovement.release(player);
        GeneticCombat.clear(player.getUUID());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { release(event.getEntity()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { GeneticCombat.clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) release(player);
    }
}
