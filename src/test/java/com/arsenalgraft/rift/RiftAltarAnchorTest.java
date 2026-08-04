package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 锚点节流合同。
 *
 * <p>这条路径每 tick 都要走,而它的失败模式是不可见的:锚点失效时唯一的回落是
 * 约 1.2 万次方块查询的范围扫描,一旦每 tick 触发就会静默吃掉服务器 tick 预算。
 * 因此"扫描次数"本身就是被断言的对象。
 */
class RiftAltarAnchorTest {

    private static final BlockPos ALTAR = new BlockPos(120, 64, -40);
    private static final int COOLDOWN = RiftRitualRuntime.ALTAR_RESCAN_COOLDOWN_TICKS;

    @Test
    void validAnchorIsReusedWithoutScanning() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(ALTAR);
        for (int i = 0; i < 100; i++) {
            assertEquals(RiftAltarAnchor.Decision.KEEP, anchor.decide(true, true));
        }
        assertEquals(ALTAR, anchor.pos());
        assertEquals(0, anchor.rescanCooldown());
    }

    @Test
    void unloadedChunkKeepsAnchorInsteadOfRescanning() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(ALTAR);
        // 区块没加载 ≠ 祭坛没了。此时重扫既无意义(扫不到)又昂贵。
        for (int i = 0; i < 50; i++) {
            assertEquals(RiftAltarAnchor.Decision.KEEP, anchor.decide(false, false));
        }
        assertEquals(ALTAR, anchor.pos());
    }

    @Test
    void brokenAnchorScansOnceThenThrottles() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(ALTAR);

        assertEquals(RiftAltarAnchor.Decision.SCAN, anchor.decide(true, false));
        assertNull(anchor.acceptScan(null, COOLDOWN));
        assertEquals(COOLDOWN, anchor.rescanCooldown());

        for (int i = 0; i < COOLDOWN; i++) {
            assertEquals(RiftAltarAnchor.Decision.THROTTLED, anchor.decide(true, false),
                    "冷却期内不得再扫描, tick=" + i);
        }
        assertEquals(RiftAltarAnchor.Decision.SCAN, anchor.decide(true, false));
    }

    @Test
    void rediscoveredAltarClearsCooldown() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(null);

        assertEquals(RiftAltarAnchor.Decision.SCAN, anchor.decide(true, false));
        anchor.acceptScan(null, COOLDOWN);
        assertTrue(anchor.rescanCooldown() > 0);

        // 冷却走完后重新扫到祭坛:锚点恢复,冷却清零,回到 O(1) 复用。
        for (int i = 0; i < COOLDOWN; i++) {
            anchor.decide(true, false);
        }
        assertEquals(RiftAltarAnchor.Decision.SCAN, anchor.decide(true, false));
        assertEquals(ALTAR, anchor.acceptScan(ALTAR, COOLDOWN));
        assertEquals(0, anchor.rescanCooldown());
        assertEquals(RiftAltarAnchor.Decision.KEEP, anchor.decide(true, true));
    }

    /**
     * 回归断言:祭坛被拆后仪式仍在跑的场景。修复前每 tick 一次全量扫描,
     * 200 tick = 200 次 × 约 1.2 万方块查询;修复后必须收敛到冷却决定的次数。
     */
    @Test
    void missingAltarDoesNotScanEveryTick() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(ALTAR);
        int ticks = 200;
        int scans = 0;
        for (int i = 0; i < ticks; i++) {
            if (anchor.decide(true, false) == RiftAltarAnchor.Decision.SCAN) {
                scans++;
                anchor.acceptScan(null, COOLDOWN);
            }
        }
        int allowed = ticks / (COOLDOWN + 1) + 1;
        assertTrue(scans <= allowed,
                "200 tick 内扫描 " + scans + " 次, 上限 " + allowed + " 次");
        assertTrue(scans < ticks / 10, "扫描频率必须远低于每 tick 一次");
    }

    @Test
    void setRestoresAnchorAndClearsThrottle() {
        RiftAltarAnchor anchor = new RiftAltarAnchor(null);
        anchor.decide(true, false);
        anchor.acceptScan(null, COOLDOWN);

        anchor.set(ALTAR);
        assertNotNull(anchor.pos());
        assertEquals(0, anchor.rescanCooldown());
        assertEquals(RiftAltarAnchor.Decision.KEEP, anchor.decide(true, true));
    }
}
