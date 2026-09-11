package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 存档格式合同。
 *
 * <p>镇守仪式从"登出即丢的内存演示"变成了要投 graft 芯片的生存产线,存档格式因此成了
 * 承重结构。这里锁三件事:字段不能在往返中丢失、损坏的存档必须退回安全默认值而不是
 * 炸掉登录流程、以及已收取量必须真的跨会话存活(它是防重开刷取的账本)。
 */
class RiftRitualSnapshotTest {

    private static RiftRitualSnapshot sample() {
        return new RiftRitualSnapshot(
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.STRAINED,
                ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"),
                new BlockPos(-318, 71, 2044),
                640, 12, 8, 30, 45, 60,
                0.42F, 0.48F);
    }

    @Test
    void roundTripPreservesEveryField() {
        RiftRitualSnapshot original = sample();
        assertEquals(original, RiftRitualSnapshot.fromTag(original.toTag()));
    }

    @Test
    void altarAnchorSurvivesRoundTrip() {
        RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(sample().toTag());
        assertEquals(new BlockPos(-318, 71, 2044), restored.altarPos());
        assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"),
                restored.dimensionKey());
    }

    @Test
    void missingAltarStaysNullInsteadOfCollapsingToOrigin() {
        RiftRitualSnapshot noAltar = new RiftRitualSnapshot(
                RiftRitualRoute.MAGIC, RiftRitualPhase.PRIMING, null, null,
                0, 0, 0, 0, 0, 0, 0.0F, 0.0F);
        RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(noAltar.toTag());
        assertNull(restored.altarPos(), "锚点缺失不能回读成 (0,0,0)");
        assertNull(restored.dimensionKey());
    }

    /** 已收取量是防「重开清账」的账本,必须跨会话存活。 */
    @Test
    void claimedFillSurvivesRestart() {
        RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(sample().toTag());
        assertEquals(0.48F, restored.vesselClaimedFill(), 1e-6F);
        assertEquals(0.42F, restored.altarDamage(), 1e-6F);
    }

    @Test
    void corruptTagFallsBackInsteadOfThrowing() {
        CompoundTag broken = new CompoundTag();
        broken.putString("Route", "NOT_A_ROUTE");
        broken.putString("Phase", "");
        broken.putString("Dimension", "这不是合法 id");
        broken.putFloat("AltarDamage", Float.NaN);
        broken.putFloat("VesselClaimed", 99.0F);
        broken.putInt("Ticks", -50);

        RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(broken);
        assertEquals(RiftRitualRoute.MECHANICAL, restored.route());
        assertEquals(RiftRitualPhase.INACTIVE, restored.phase());
        assertNull(restored.dimensionKey());
        assertEquals(0.0F, restored.altarDamage(), 1e-6F);
        assertEquals(1.0F, restored.vesselClaimedFill(), 1e-6F);
        assertEquals(0, restored.ticks());
    }

    @Test
    void emptyTagLoadsAsInactiveEntry() {
        RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(new CompoundTag());
        assertEquals(RiftRitualPhase.INACTIVE, restored.phase());
        assertEquals(RiftRitualRoute.MECHANICAL, restored.route());
        assertNull(restored.altarPos());
        assertEquals(0, restored.ticks());
    }

    @Test
    void everyRouteAndPhaseRoundTrips() {
        for (RiftRitualRoute route : RiftRitualRoute.values()) {
            for (RiftRitualPhase phase : RiftRitualPhase.values()) {
                RiftRitualSnapshot snapshot = new RiftRitualSnapshot(route, phase, null,
                        BlockPos.ZERO, 1, 0, 0, 0, 0, 0, 0.1F, 0.2F);
                RiftRitualSnapshot restored = RiftRitualSnapshot.fromTag(snapshot.toTag());
                assertEquals(route, restored.route());
                assertEquals(phase, restored.phase());
            }
        }
    }
}
