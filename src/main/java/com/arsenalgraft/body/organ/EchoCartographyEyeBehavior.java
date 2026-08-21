package com.arsenalgraft.body.organ;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nonnull;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** SENSE:回声制图眼记录最近破坏/放置的方块位置,玩家停留且靠近活动残影时把空间轮廓拓印成 echo_trace 衰减状态。 */
public final class EchoCartographyEyeBehavior implements OrganBehavior {

    private static final String SOURCE = "echo_cartography_eye";
    private static final int MAX_TRACES = 20;
    private static final double TRACE_RADIUS = 16.0D;
    private static final double RADIUS_SQ = TRACE_RADIUS * TRACE_RADIUS;
    private static final double STRENGTH_PER_TRACE = 0.2D;
    private static final double MAX_STRENGTH = 2.0D;
    private static final double LOW_MOVEMENT = 0.1D;

    private static final Map<UUID, Deque<BlockPos>> TRACES = new ConcurrentHashMap<>();
    private static final Map<UUID, Vec3> LAST_POSITION = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 25;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.ECHO_TRACE);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        BodySignalNetwork network = context.network();
        UUID playerId = player.getUUID();
        Vec3 position = player.position();
        Vec3 previous = LAST_POSITION.put(playerId, position);
        if (previous == null || horizontalDelta(previous, position) > LOW_MOVEMENT) {
            return;
        }
        Deque<BlockPos> traces = TRACES.get(playerId);
        if (traces == null || traces.isEmpty()) {
            return;
        }
        BlockPos origin = player.blockPosition();
        int nearby = 0;
        BlockPos nearest = null;
        for (BlockPos trace : traces) {
            if (trace.distSqr(origin) <= RADIUS_SQ) {
                nearby++;
                if (nearest == null || trace.distSqr(origin) < nearest.distSqr(origin)) {
                    nearest = trace;
                }
            }
        }
        if (nearby <= 0 || nearest == null) {
            return;
        }
        double strength = Math.min(MAX_STRENGTH, nearby * STRENGTH_PER_TRACE);
        network.setDecayingState(BodySignal.ECHO_TRACE, strength, SOURCE, subjectFor(player, nearest));
    }

    private static void recordBlockActivity(@Nonnull ServerPlayer player, @Nonnull BlockPos pos) {
        if (!PlayerBodySignalRuntime.hasActiveSignalOutput(
                PlayerBodySignalRuntime.activeProfiles(player), BodySignal.ECHO_TRACE)) {
            return;
        }
        Deque<BlockPos> traces = TRACES.computeIfAbsent(player.getUUID(), ignored -> new ArrayDeque<>());
        traces.addLast(pos.immutable());
        while (traces.size() > MAX_TRACES) {
            traces.removeFirst();
        }
    }

    private static double horizontalDelta(Vec3 from, Vec3 to) {
        return Math.hypot(to.x - from.x, to.z - from.z);
    }

    private static String subjectFor(ServerPlayer player, BlockPos pos) {
        return player.level().dimension().location().toString()
                + ":" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("EchoCartographyEyeBehavior", EchoCartographyEyeBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        TRACES.remove(playerId);
        LAST_POSITION.remove(playerId);
    }

    @EventBusSubscriber(modid = ArsenalGraft.MODID)
    private static final class BlockActivityListener {

        private BlockActivityListener() {}

        @SubscribeEvent
        static void onBlockBreak(BlockEvent.BreakEvent event) {
            if (event.getPlayer() instanceof ServerPlayer player) {
                recordBlockActivity(player, event.getPos());
            }
        }

        @SubscribeEvent
        static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                recordBlockActivity(player, event.getPos());
            }
        }
    }
}
