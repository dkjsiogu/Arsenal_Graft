package com.arsenalgraft.rift;

import net.minecraft.core.BlockPos;

/**
 * 祭坛锚点的节流状态机。
 *
 * <p>镇守仪式每 tick 都要确认"我的祭坛还在不在"。锚点仍成立时这是一次方块查询,
 * 但锚点失效时唯一的回落手段是范围扫描,单次约 1.2 万次 {@code getBlockState}。
 * 祭坛被拆、被爆炸掀掉,或玩家离开后再没回来,这个回落就会每 tick 触发一次——
 * 一个玩家足以吃掉整个服务器的 tick 预算。
 *
 * <p>把决策从 {@code ServerLevel} 里剥出来有两个好处:规则集中在一处,
 * 并且这条每 tick 都要走的热路径可以离线断言,不必开真实客户端。
 */
public final class RiftAltarAnchor {
    private BlockPos pos;
    private int rescanCooldown;

    public RiftAltarAnchor(BlockPos pos) {
        this.pos = pos == null ? null : pos.immutable();
    }

    public BlockPos pos() {
        return pos;
    }

    public int rescanCooldown() {
        return rescanCooldown;
    }

    /**
     * 本 tick 该怎么处理锚点。
     *
     * @param chunkLoaded   锚点所在区块是否已加载。未加载时保留锚点:此时既不该重扫,
     *                      也不该把仪式判定成"祭坛没了"——它只是暂时不可及。
     * @param anchorIsAltar 锚点坐标上是否仍然是祭坛方块(仅在区块已加载时有意义)。
     */
    public Decision decide(boolean chunkLoaded, boolean anchorIsAltar) {
        if (pos != null && !chunkLoaded) {
            return Decision.KEEP;
        }
        if (pos != null && anchorIsAltar) {
            rescanCooldown = 0;
            return Decision.KEEP;
        }
        if (rescanCooldown > 0) {
            rescanCooldown--;
            pos = null;
            return Decision.THROTTLED;
        }
        return Decision.SCAN;
    }

    /**
     * 汇报一次范围扫描的结果。扫到就恢复锚点并清冷却;扫不到则进入冷却,
     * 下一 tick 直接走 {@link Decision#THROTTLED} 而不再付出扫描代价。
     */
    public BlockPos acceptScan(BlockPos found, int cooldownTicks) {
        pos = found == null ? null : found.immutable();
        rescanCooldown = found == null ? Math.max(0, cooldownTicks) : 0;
        return pos;
    }

    /** 直接落一个已知锚点(启动仪式时用),清空冷却。 */
    public void set(BlockPos anchor) {
        pos = anchor == null ? null : anchor.immutable();
        rescanCooldown = 0;
    }

    public enum Decision {
        /** 锚点可直接复用,本 tick 不做任何扫描。 */
        KEEP,
        /** 锚点已失效,但仍在重扫冷却内——本 tick 不扫描。 */
        THROTTLED,
        /** 允许做一次范围扫描,结果需通过 {@link #acceptScan} 回报。 */
        SCAN
    }
}
