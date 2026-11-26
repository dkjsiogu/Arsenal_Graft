package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** SENSE:嗅根鼻甲读 echo_trace,玩家低速站在可嗅方块旁时把土壤历史写成 structure_memory 状态,移动中清除。 */
public final class SnifferTurbinateBehavior implements OrganBehavior {

    public static final ResourceLocation BEHAVIOR_ID = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "sniffer_turbinate");

    private static final String SOURCE = "sniffer_turbinate";
    private static final double ECHO_SCALE = 0.5D;
    private static final double LOW_MOVEMENT = 0.1D;

    private static final Set<Block> SNIFFABLE = Set.of(
            Blocks.DIRT, Blocks.MOSS_BLOCK, Blocks.GRASS_BLOCK, Blocks.GRAVEL, Blocks.STONE);

    private static final Map<UUID, Vec3> LAST_POSITION = new ConcurrentHashMap<>();

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 26;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    @Nonnull
    @Override
    public ResourceLocation behaviorId() {
        return BEHAVIOR_ID;
    }

    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return ModificationBodyProfile.hasBehavior(profiles, BEHAVIOR_ID);
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        ServerPlayer player = context.player();
        BodySignalNetwork network = context.network();
        Vec3 position = player.position();
        Vec3 previous = LAST_POSITION.put(player.getUUID(), position);
        if (previous != null && horizontalDelta(previous, position) > LOW_MOVEMENT) {
            clearOwnState(network);
            return;
        }
        double echo = network.read(BodySignal.ECHO_TRACE).map(BodySignalValue::strength).orElse(0.0D);
        if (echo <= 0.0D || !sniffableNear(player)) {
            clearOwnState(network);
            return;
        }
        network.setState(BodySignal.STRUCTURE_MEMORY, echo * ECHO_SCALE, SOURCE,
                subjectFor(player, player.blockPosition()));
    }

    private static boolean sniffableNear(ServerPlayer player) {
        BlockPos center = player.blockPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (SNIFFABLE.contains(player.level().getBlockState(center.offset(dx, dy, dz)).getBlock())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void clearOwnState(BodySignalNetwork network) {
        network.read(BodySignal.STRUCTURE_MEMORY)
                .filter(value -> SOURCE.equals(value.source()))
                .ifPresent(ignored -> network.clear(BodySignal.STRUCTURE_MEMORY));
    }

    private static double horizontalDelta(Vec3 from, Vec3 to) {
        return Math.hypot(to.x - from.x, to.z - from.z);
    }

    private static String subjectFor(ServerPlayer player, BlockPos pos) {
        return player.level().dimension().location().toString()
                + ":" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("SnifferTurbinateBehavior", SnifferTurbinateBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        LAST_POSITION.remove(playerId);
    }
}
