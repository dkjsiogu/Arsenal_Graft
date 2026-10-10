package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/** SENSE：地脉根网扫描脚下环境写滋养锚定，高锚定时稳定身体。 */
public final class RootWeaveAnchorBehavior implements OrganBehavior {

    private static final java.util.Map<java.util.UUID, Long> LAST_SCAN_TICK =
            new java.util.concurrent.ConcurrentHashMap<>();

    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("RootWeaveAnchorBehavior", RootWeaveAnchorBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(java.util.UUID playerId) {
        LAST_SCAN_TICK.remove(playerId);
    }

    private static final String SOURCE = "root_weave";
    private static final double STABLE_MIN = 0.45D;
    private static final double RELIEF_PER_TICK = 0.5D;

    private static final Set<ResourceLocation> NOURISHING = Set.of(
            ResourceLocation.parse("minecraft:grass_block"),
            ResourceLocation.parse("minecraft:moss_block"),
            ResourceLocation.parse("minecraft:moss_carpet"),
            ResourceLocation.parse("minecraft:water"),
            ResourceLocation.parse("minecraft:vine"),
            ResourceLocation.parse("minecraft:mycelium"),
            ResourceLocation.parse("minecraft:podzol"),
            ResourceLocation.parse("minecraft:azure_bluet"),
            ResourceLocation.parse("minecraft:poppy"),
            ResourceLocation.parse("minecraft:dandelion"),
            ResourceLocation.parse("minecraft:oak_leaves"),
            ResourceLocation.parse("minecraft:birch_leaves"));

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 22;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && matchesContract(context.profiles());
    }

    /** 契约门槛：任一激活 profile 声明输出 environment_anchor。 */
    static boolean matchesContract(@Nonnull Collection<ModificationBodyProfile> profiles) {
        return PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.ENVIRONMENT_ANCHOR);
    }

    /** 27 格方块扫描的节流间隔(tick):环境锚是 STATE 信号,无需每 tick 重扫。 */
    private static final int SCAN_INTERVAL_TICKS = 10;

    @Override
    public void tick(@Nonnull BodyContext context) {
        BodySignalNetwork network = context.network();
        // 哨兵不能用 Long.MIN_VALUE:gameTime - Long.MIN_VALUE 溢出成负数,判据恒真 ⇒ 一次都不扫,
        // 环境锚永远是 0(2026-10-10 实机场景 internalOrganShot 抓到的真缺陷)。缺键 = 没扫过。
        Long last = LAST_SCAN_TICK.get(context.player().getUUID());
        if (last != null && context.gameTime() - last < SCAN_INTERVAL_TICKS) {
            return;
        }
        LAST_SCAN_TICK.put(context.player().getUUID(), context.gameTime());
        BlockPos base = context.player().blockPosition();
        int nourishing = 0;
        int scanned = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Block block = context.player().serverLevel().getBlockState(base.offset(dx, dy, dz)).getBlock();
                    scanned++;
                    if (isNourishing(block)) {
                        nourishing++;
                    }
                }
            }
        }
        double anchor = scanned == 0 ? 0.0D : (double) nourishing / scanned;
        network.setState(BodySignal.ENVIRONMENT_ANCHOR, anchor, SOURCE, null);
        if (anchor < STABLE_MIN) {
            return;
        }
        relieve(network, BodySignal.REJECTION, BodySignal.SUPPRESSION);
        relieve(network, BodySignal.ARCANE_PRESSURE, BodySignal.STABILIZING);
    }

    private static boolean isNourishing(Block block) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        return id != null && NOURISHING.contains(id);
    }

    private static void relieve(BodySignalNetwork network, BodySignal pressure, BodySignal governor) {
        Optional<BodySignalValue> current = network.read(pressure);
        if (current.isEmpty()) {
            return;
        }
        double relief = Math.min(RELIEF_PER_TICK, current.get().strength());
        network.pulse(governor, Math.max(0.1D, relief), SOURCE, null);
        double reduced = Math.max(0.0D, current.get().strength() - relief);
        if (reduced <= 0.0D) {
            network.clear(pressure);
        } else if (pressure.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
            network.setDecayingState(pressure, reduced, current.get().source(), current.get().subject());
        } else {
            network.setState(pressure, reduced, current.get().source(), current.get().subject());
        }
    }
}
