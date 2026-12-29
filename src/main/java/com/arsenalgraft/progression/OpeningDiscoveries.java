package com.arsenalgraft.progression;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** 戴着任意改造去生活。只在实际发生两种不同经历时推进，不要求击杀、指定器官或固定顺序。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class OpeningDiscoveries {
    private OpeningDiscoveries() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)) return;
        var state = event.getState();
        if (state.is(Tags.Blocks.ORES) && player.hasCorrectToolForDrops(state)) {
            record(player, OpeningJourney.Discovery.ORE);
        } else if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            record(player, OpeningJourney.Discovery.HARVEST);
        }
    }

    @SubscribeEvent
    public static void swimming(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 5 == 0
                && player.isSwimming() && player.isUnderWater()) {
            record(player, OpeningJourney.Discovery.DIVE);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void landing(LivingFallEvent event) {
        if (!event.isCanceled() && event.getDistance() >= 3 && event.getEntity() instanceof ServerPlayer player) {
            record(player, OpeningJourney.Discovery.LAND);
        }
    }

    @SubscribeEvent
    public static void combat(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity() instanceof Mob
                && event.getSource().getEntity() instanceof ServerPlayer player) {
            record(player, OpeningJourney.Discovery.COMBAT);
        }
    }

    private static void record(ServerPlayer player, OpeningJourney.Discovery discovery) {
        if (player.isCreative() || player.isSpectator() || !player.isAlive()
                || !player.level().dimension().location().equals(OpeningJourney.OVERWORLD)) return;
        var ledger = ConquestSavedData.get(player.server);
        var id = player.getUUID();
        var before = ledger.journey(id);
        if (!before.researching() || before.seen(discovery)) return;
        if (!before.won() && ledger.dimension(OpeningJourney.OVERWORLD).qualified(id)) return;
        var body = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (body.getAllModifications().stream().noneMatch(InstalledModification::isActive)) return;
        if (!ledger.discover(id, discovery)) return;

        var after = ledger.journey(id);
        boolean ready = after.available(OpeningJourney.Offer.PROTOTYPE);
        if (ready && !before.available(OpeningJourney.Offer.PROTOTYPE)) {
            com.arsenalgraft.network.BodySignalEventPacket.send(player,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.PROTOTYPE_UNLOCKED, 1.0F);
        }
        var text = Component.translatable("opening.arsenalgraft.record",
                Component.translatable(discovery.key()), after.count(), OpeningJourney.REQUIRED)
                .withStyle(ChatFormatting.AQUA);
        player.displayClientMessage(text, true);
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.65F, ready ? 1.4F : 0.9F);
        if (ready) player.sendSystemMessage(Component.translatable("opening.arsenalgraft.prototype_ready")
                .withStyle(ChatFormatting.GOLD));
        ConquestRuntime.sync(player);
    }
}
