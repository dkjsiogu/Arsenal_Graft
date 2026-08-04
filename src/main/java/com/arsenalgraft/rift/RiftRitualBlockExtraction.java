package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Iterator;
import java.util.Map;

/** Tracks server-authored near-field block extraction for the rift ritual. */
public final class RiftRitualBlockExtraction {
    public static final BlockPos[] NEAR_OFFSETS = {
            new BlockPos(-3, -1, -2),
            new BlockPos(3, -1, -2),
            new BlockPos(-2, -1, 0),
            new BlockPos(2, -1, 0),
            new BlockPos(-4, -1, 2),
            new BlockPos(4, -1, 2)
    };

    public static final int MARK_TICKS = 10;
    public static final int STRIP_TICKS = 22;
    public static final int TARGET_STAGGER_TICKS = 9;
    static final int RETURN_INTERVAL_TICKS = 5;

    private RiftRitualBlockExtraction() {
    }

    public static void tick(ServerPlayer player, BlockPos altarPos, RiftRitualPhase phase, int phaseTicks,
                            Map<BlockPos, Node> nodes) {
        if (altarPos == null) {
            return;
        }
        if (phase == RiftRitualPhase.RETURNING) {
            restoreNext(player, phaseTicks, nodes);
            return;
        }
        if (!extractsBlocks(phase)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        int targetCount = targetCount(phase);
        for (int i = 0; i < targetCount; i++) {
            if (phaseTicks < startTick(i)) {
                continue;
            }
            BlockPos target = altarPos.offset(NEAR_OFFSETS[i]);
            Node node = nodes.get(target);
            if (node == null) {
                BlockState original = level.getBlockState(target);
                if (!canExtract(level, target, original)) {
                    continue;
                }
                node = new Node(original);
                nodes.put(target.immutable(), node);
                log(player, "marked", target, original);
            }
            node.age++;
            if (node.age == MARK_TICKS) {
                log(player, "stripping", target, node.originalState);
            }
            if (!node.depleted && node.age >= STRIP_TICKS) {
                level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
                node.depleted = true;
                log(player, "depleted", target, node.originalState);
            }
        }
    }

    static boolean extractsBlocks(RiftRitualPhase phase) {
        return phase == RiftRitualPhase.RUNNING
                || phase == RiftRitualPhase.STRAINED
                || phase == RiftRitualPhase.CRITICAL;
    }

    static int targetCount(RiftRitualPhase phase) {
        return switch (phase) {
            case RUNNING -> 4;
            case STRAINED -> 5;
            case CRITICAL -> 6;
            default -> 0;
        };
    }

    public static int startTick(int targetIndex) {
        return Math.max(0, targetIndex) * TARGET_STAGGER_TICKS;
    }

    public static ExtractionStage stageAt(int age, boolean depleted) {
        if (depleted) {
            return ExtractionStage.DEPLETED;
        }
        if (age >= MARK_TICKS) {
            return ExtractionStage.STRIPPING;
        }
        return ExtractionStage.MARKED;
    }

    private static void restoreNext(ServerPlayer player, int phaseTicks, Map<BlockPos, Node> nodes) {
        if (nodes.isEmpty() || (phaseTicks != 1 && phaseTicks % RETURN_INTERVAL_TICKS != 0)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        Iterator<Map.Entry<BlockPos, Node>> iterator = nodes.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, Node> entry = iterator.next();
            BlockPos pos = entry.getKey();
            Node node = entry.getValue();
            if (node.depleted && level.getBlockState(pos).isAir()) {
                level.setBlockAndUpdate(pos, node.originalState);
                log(player, "restored", pos, node.originalState);
            }
            iterator.remove();
            return;
        }
    }

    private static boolean canExtract(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || level.getBlockEntity(pos) != null) {
            return false;
        }
        if (state.is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())
                || state.is(ArsenalBlocks.RIFT_VESSEL.get())) {
            return false;
        }
        return state.getDestroySpeed(level, pos) >= 0.0F;
    }

    private static void log(ServerPlayer player, String stage, BlockPos pos, BlockState state) {
        ArsenalGraft.LOGGER.info("[riftExtraction] player={} stage={} pos={} block={}",
                player.getGameProfile().getName(), stage, pos, state.getBlock().builtInRegistryHolder().key().location());
    }

    public enum ExtractionStage {
        MARKED,
        STRIPPING,
        DEPLETED
    }

    public static final class Node {
        private final BlockState originalState;
        private int age;
        private boolean depleted;

        private Node(BlockState originalState) {
            this.originalState = originalState;
        }

        /** 存档回读用:直接重建一个已知进度的节点。 */
        public static Node restored(BlockState originalState, int age, boolean depleted) {
            Node node = new Node(originalState);
            node.age = Math.max(0, age);
            node.depleted = depleted;
            return node;
        }

        /** 归还地形时要写回的原始方块——存档丢了它,抽空的坑就再也填不回去。 */
        public BlockState originalState() {
            return originalState;
        }

        public int age() {
            return age;
        }

        public boolean depleted() {
            return depleted;
        }
    }
}
