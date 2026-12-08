package com.arsenalgraft.body.event;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bridges vanilla block breaking onto the MINE body-event bus. When a player breaks a block, this
 * dispatches a MINE {@link BodyEvent}; installed organs then manifest it per route (mechanical
 * smash, flesh devour). Removing the mining organ removes the manifestation — the bus is
 * load-bearing.
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class BodyMiningHandler {

    private static final Set<UUID> processing = ConcurrentHashMap.newKeySet();

    private BodyMiningHandler() {}

    public static boolean mayBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        UUID id = player.getUUID();
        boolean added = processing.add(id);
        try {
            return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player)).isCanceled();
        } finally {
            if (added) processing.remove(id);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (!processing.add(player.getUUID())) {
            return;
        }
        try {
            BodyContext context = BodyTickPipeline.contextFor(player);
            BodyEvent mine = new BodyEvent(BodyEventType.MINE, BodySourceArchetype.LIMB,
                    BodyRoute.GENERAL, 1.0, "block");
            mine.setOrigin(event.getPos().immutable());
            BodyEventDispatcher.dispatch(context, mine);
        } finally {
            processing.remove(player.getUUID());
        }
    }

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("BodyMiningHandler", BodyMiningHandler::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        processing.remove(playerId);
    }
}
