package com.arsenalgraft.body.event;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bridges a right-click-block onto the PLACE body-event bus, but only when the held item is one an
 * installed organ declares it {@code consumes}. That keeps the bus data-driven: the handler doesn't
 * know about compressed structures, it just dispatches PLACE when a consumption contract is relevant,
 * and the matching organ (e.g. {@code StructureRedeployOrgan}) decides what to do.
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class BodyPlacingHandler {

    private static final Set<UUID> processing = ConcurrentHashMap.newKeySet();

    private BodyPlacingHandler() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(held.getItem());
        BodyContext context = BodyTickPipeline.contextFor(player);
        boolean relevant = context.profiles().stream().anyMatch(profile -> profile.consumesItem(itemId));
        if (!relevant) {
            return;
        }
        if (!processing.add(player.getUUID())) {
            return;
        }
        try {
            BodyEvent place = new BodyEvent(BodyEventType.PLACE, BodySourceArchetype.CONDUIT,
                    BodyRoute.GENERAL, 1.0, "place");
            place.setOrigin(event.getPos().immutable());
            BodyEventDispatcher.dispatch(context, place);
            if (place.isSourced()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
        } finally {
            processing.remove(player.getUUID());
        }
    }

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("BodyPlacingHandler", BodyPlacingHandler::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        processing.remove(playerId);
    }
}
