package com.arsenalgraft.body.genetic;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.network.GeneticStatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** 人形器官通过安装实例和普通动作工作，共用食物补给并记录恢复债务。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class GeneticRuntime {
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
        boolean fed = player.getFoodData().getFoodLevel() > 6;
        boolean flying = GeneticMovement.controlsFlight(player) && player.getAbilities().flying;
        gene.advance(!flying && gene.cooldown() == 0, fed);
        if (!player.isAlive()) return;
        if (gene.kind() == GeneticComponent.Kind.INERTIA) {
            GeneticMovement.refresh(player);
            GeneticCombat.motion(player, gene, mod.getLevel());
            if (flying) {
                boolean cruising = GeneticCombat.cruising(player);
                gene.spend(cruising ? 0.22f : 0.035f, 0);
                player.causeFoodExhaustion(cruising ? 0.025f : 0.006f);
                if (player.tickCount % 5 == 0 && cruising)
                    sync(player, gene, GeneticStatePacket.Action.FLIGHT, player.position(),
                            (float) Math.min(GeneticMovement.maxSpeed(mod.getLevel()), GeneticCombat.speed(player)));
            }
        } else if (gene.kind() == GeneticComponent.Kind.RECONSTRUCTION && gene.ready(player.getFoodData().getFoodLevel())
                && player.getHealth() < player.getMaxHealth() && player.tickCount % 20 == 0) {
            float before = player.getHealth();
            player.heal(Math.min(player.getMaxHealth() - before, player.getMaxHealth() * gene.healingFraction(mod.getLevel())));
            float healed = player.getHealth() - before;
            if (healed > 0) {
                float fraction = healed / player.getMaxHealth();
                gene.spend(fraction * 200, 20);
                player.causeFoodExhaustion(0.1f + fraction * 12);
                strain(player, fraction * 12, "cellular_reconstruction");
                sync(player, gene, GeneticStatePacket.Action.REPAIR, player.position().add(0, 0.9, 0), fraction);
                if (player.tickCount % 60 == 0) player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.3f, 0.65f);
            }
        }
        if (player.tickCount % 5 == 0) sync(player, gene, GeneticStatePacket.Action.NONE, player.position(), 0);
    }

    public static float damage(Player player, GeneticComponent.Kind kind) {
        var mod = find(player, kind);
        if (mod == null) return 0;
        GeneticComponent gene = (GeneticComponent) mod.getComponent(GeneticComponent.TYPE);
        return (float) (gene.damage() * Math.pow(mod.getTemplate().getLevelable().growth(), mod.getLevel() - 1));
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
