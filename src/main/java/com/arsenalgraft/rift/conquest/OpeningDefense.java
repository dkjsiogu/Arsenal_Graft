package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.progression.ArsenalProgression;
import com.arsenalgraft.progression.OpeningJourney;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 主世界前两档允许在火线中贴近晶核拆解。每个参战者独立计时，不把多人进度相加。 */
final class OpeningDefense {
    static final int HOLD_TICKS = 60;
    static final double REACH = 3.5;
    private static final ResourceLocation IRON = ResourceLocation.withDefaultNamespace("iron_ingot");
    private static final ResourceLocation COPPER = ResourceLocation.withDefaultNamespace("copper_ingot");
    private static final ResourceLocation COAL = ResourceLocation.withDefaultNamespace("coal");
    private final Map<UUID, Channel> channels = new HashMap<>();

    record Channel(UUID target, int tick, int held) {
        static Channel advance(Channel previous, UUID target, int tick) {
            boolean continuing = previous != null && previous.target.equals(target) && previous.tick + 1 == tick;
            return new Channel(target, tick, continuing ? previous.held + 1 : 1);
        }
        boolean complete() { return held >= HOLD_TICKS; }
    }

    static boolean enabled(ResourceLocation dimension, int stage) {
        return (stage == 1 || stage == 2) && dimension.equals(OpeningJourney.OVERWORLD);
    }

    Mob tick(ConquestBattle battle, Iterable<Mob> anchors) {
        int tick = battle.elapsed();
        for (ServerPlayer player : battle.participants()) {
            if (!player.isShiftKeyDown() || !battle.core().layout().challengeBounds().contains(player.position())) continue;
            Mob nearest = null;
            double best = REACH * REACH;
            for (var mob : anchors) {
                double distance = mob.distanceToSqr(player);
                if (distance <= best && mob.isAlive() && player.hasLineOfSight(mob)) {
                    best = distance;
                    nearest = mob;
                }
            }
            if (nearest == null || player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .getAllModifications().stream().noneMatch(InstalledModification::isActive)) continue;
            Channel next = Channel.advance(channels.get(player.getUUID()), nearest.getUUID(), tick);
            channels.put(player.getUUID(), next);
            if (next.held == 1 || next.held % 5 == 0) {
                player.displayClientMessage(Component.translatable("opening.arsenalgraft.channel",
                        next.held * 100 / HOLD_TICKS).withStyle(ChatFormatting.AQUA), true);
                var midpoint = player.getEyePosition().lerp(nearest.getBoundingBox().getCenter(), next.held / (double) HOLD_TICKS);
                player.serverLevel().sendParticles(ParticleTypes.END_ROD, midpoint.x, midpoint.y, midpoint.z,
                        3, 0.10, 0.10, 0.10, 0.015);
                if (next.held % 20 == 0) player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.7F, 0.7F + next.held / 60.0F);
            }
            if (next.complete()) {
                channels.clear();
                return nearest;
            }
        }
        return null;
    }

    record Stock(long iron, long copper, long coal) {
        static Stock read(ResourceAccount account) {
            return new Stock(account.count(IRON), account.count(COPPER), account.count(COAL));
        }

        Stock delta(Stock previous) {
            return new Stock(iron - previous.iron, copper - previous.copper, coal - previous.coal);
        }
    }

    static Map<UUID, Stock> beforeWin(ConquestSavedData data, List<UUID> players, int stage) {
        data.settleAll();
        Map<UUID, Stock> before = new HashMap<>();
        var home = data.dimension(OpeningJourney.OVERWORLD);
        for (var id : players) {
            boolean first = stage == 1 ? !home.qualified(id) : home.qualified(id) && !data.journey(id).s2Won();
            if (first) before.put(id, Stock.read(data.account(id)));
        }
        return before;
    }

    static void receipt(ConquestSavedData data, ServerPlayer player, Stock previous, int stage) {
        if (previous == null) return;
        if (stage == 2) {
            if (data.journey(player.getUUID()).available(OpeningJourney.Offer.S2)) {
                player.sendSystemMessage(Component.translatable("opening.arsenalgraft.s2_success")
                        .withStyle(ChatFormatting.GOLD));
            }
            return;
        }
        if (!data.journey(player.getUUID()).won()) return;
        var gain = Stock.read(data.account(player.getUUID())).delta(previous);
        player.sendSystemMessage(Component.translatable("opening.arsenalgraft.success").withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(gain.iron > 0 || gain.copper > 0 || gain.coal > 0
                ? Component.translatable("opening.arsenalgraft.receipt", gain.iron, gain.copper, gain.coal)
                : Component.translatable("opening.arsenalgraft.shared"));
        ArsenalProgression.recordFirstDefense(player);
    }
}
