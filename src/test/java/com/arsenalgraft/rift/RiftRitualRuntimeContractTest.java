package com.arsenalgraft.rift;

import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 镇守运行时的纯函数合同:维度产率结算口径与归还闭环判定。
 *
 * <p>产率倍率必须按祭坛所在维度结算,而不是玩家领取时所处的维度——否则
 * 主世界安全区攒满、末地祭坛前领取就能白拿 1.5×。运行时通过锚定
 * {@code dimensionKey} 保证这一点,本组断言锁的是倍率表本身。
 */
class RiftRitualRuntimeContractTest {

    private static ResourceLocation dim(String path) {
        return ResourceLocation.fromNamespaceAndPath("minecraft", path);
    }

    @Test
    void altarIdentityIncludesDimensionAndExactPosition() {
        BlockPos altar = new BlockPos(40, 128, 40);
        assertTrue(RiftRitualRuntime.sameAltar(dim("overworld"), altar, dim("overworld"), altar));
        assertFalse(RiftRitualRuntime.sameAltar(dim("overworld"), altar, dim("the_nether"), altar));
        assertFalse(RiftRitualRuntime.sameAltar(dim("overworld"), altar, dim("overworld"), altar.east()));
        assertFalse(RiftRitualRuntime.sameAltar(dim("overworld"), null, dim("overworld"), null));
    }

    @Test
    void existingOverThresholdDamageStillRequiresInterruption() {
        for (RiftRitualPhase phase : new RiftRitualPhase[]{RiftRitualPhase.PRIMING,
                RiftRitualPhase.RUNNING, RiftRitualPhase.STRAINED, RiftRitualPhase.CRITICAL}) {
            assertFalse(RiftRitualRuntime.shouldInterruptFromBacklash(phase, 0.619F));
            assertTrue(RiftRitualRuntime.shouldInterruptFromBacklash(phase, 0.62F));
            assertTrue(RiftRitualRuntime.shouldInterruptFromBacklash(phase, 1.0F));
        }
        assertFalse(RiftRitualRuntime.shouldInterruptFromBacklash(RiftRitualPhase.RETURNING, 1.0F));
    }

    @Test
    void dimensionYieldFollowsDanger() {
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(dim("overworld")), 1e-6F);
        assertEquals(1.25F, RiftRitualRuntime.dimensionYieldMultiplier(dim("the_nether")), 1e-6F);
        assertEquals(1.5F, RiftRitualRuntime.dimensionYieldMultiplier(dim("the_end")), 1e-6F);
    }

    @Test
    void unknownAndNullDimensionsFallBackToOverworldRate() {
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(null), 1e-6F);
        assertEquals(1.0F, RiftRitualRuntime.dimensionYieldMultiplier(
                ResourceLocation.fromNamespaceAndPath("someothermod", "twilight")), 1e-6F);
    }

    @Test
    void returnCycleCompletesOnlyAfterTerrainIsRestored() {
        // 还有节点没还回去 -> 不算完成,哪怕时间够了。
        assertFalse(RiftRitualRuntime.returnCycleComplete(
                RiftRitualPhase.RETURNING, true, RiftRitualRuntime.RETURN_COMPLETE_MIN_TICKS * 4));
        // 节点还完了但相位刚切,先让 RETURNING 可见一小段。
        assertFalse(RiftRitualRuntime.returnCycleComplete(RiftRitualPhase.RETURNING, false, 1));
        assertTrue(RiftRitualRuntime.returnCycleComplete(
                RiftRitualPhase.RETURNING, false, RiftRitualRuntime.RETURN_COMPLETE_MIN_TICKS));
    }

    @Test
    void otherPhasesNeverCompleteTheReturnCycle() {
        for (RiftRitualPhase phase : RiftRitualPhase.values()) {
            if (phase == RiftRitualPhase.RETURNING) {
                continue;
            }
            assertFalse(RiftRitualRuntime.returnCycleComplete(phase, false, 10_000),
                    phase + " 不应触发归还收尾");
        }
    }

    /** 维护倍率:满配等于历史平衡值,缺维护台减半。 */
    @Test
    void maintenanceRepairScalesWithTable() {
        float damaged = 1.0F;
        float full = RiftRitualRuntime.maintainedDamage(damaged, 1.0F);
        float halved = RiftRitualRuntime.maintainedDamage(damaged, 0.5F);
        assertTrue(halved > full, "缺维护台修得更少,残留损伤更高");
        assertEquals(damaged - (damaged - full) / 2.0F, halved, 1e-6F);
    }

    /**
     * 地形节点逐节点异常隔离:一个节点坏 BlockState 只丢这一个坑,
     * 不能把整个登录回读(以及玩家的标量进度)一起陪葬。
     */
    @Test
    void corruptExtractionNodeIsSkippedInsteadOfFailingRestore() {
        CompoundTag tag = new CompoundTag();
        ListTag nodes = new ListTag();

        // 好节点:真实方块状态,完整字段。
        CompoundTag good = new CompoundTag();
        good.putInt("X", 10);
        good.putInt("Y", 64);
        good.putInt("Z", -20);
        good.put("State", NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        good.putInt("Age", 7);
        good.putBoolean("Depleted", true);
        nodes.add(good);

        // 坏节点:BlockState 指向不存在的方块,readBlockState 会抛异常。
        CompoundTag bad = new CompoundTag();
        bad.putInt("X", 11);
        bad.putInt("Y", 64);
        bad.putInt("Z", -20);
        CompoundTag badState = new CompoundTag();
        badState.putString("Name", "minecraft:definitely_not_a_real_block");
        bad.put("State", badState);
        nodes.add(bad);

        tag.put("Nodes", nodes);

        Map<BlockPos, RiftRitualBlockExtraction.Node> out = new LinkedHashMap<>();
        int loaded = RiftRitualRuntime.loadNodes(tag, blocks(), out);

        assertEquals(1, loaded, "坏节点应被跳过,好节点照常装入");
        assertEquals(1, out.size());
        assertTrue(out.containsKey(new BlockPos(10, 64, -20)), "好节点位置应保留");
    }

    /** 全坏节点:方法不抛,返回 0,容器保持空。 */
    @Test
    void allCorruptNodesLeaveNothingLoadedButDoNotThrow() {
        CompoundTag tag = new CompoundTag();
        ListTag nodes = new ListTag();
        for (int i = 0; i < 3; i++) {
            CompoundTag bad = new CompoundTag();
            bad.putInt("X", i);
            bad.putInt("Y", 64);
            bad.putInt("Z", 0);
            CompoundTag badState = new CompoundTag();
            badState.putString("Name", "minecraft:not_a_block_either");
            bad.put("State", badState);
            nodes.add(bad);
        }
        tag.put("Nodes", nodes);

        Map<BlockPos, RiftRitualBlockExtraction.Node> out = new LinkedHashMap<>();
        int loaded = RiftRitualRuntime.loadNodes(tag, blocks(), out);

        assertEquals(0, loaded);
        assertTrue(out.isEmpty());
    }

    private static HolderGetter<Block> blocks() {
        return McBootstrap.provider().lookupOrThrow(Registries.BLOCK);
    }
}
