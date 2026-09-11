package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** 巨构区段分批编译后，合并重算可见性；不重建网格或改变原版遮挡规则。 */
public final class ConquestTerrainVisibility {
    private static volatile Coverage coverage = new Coverage(null, List.of());
    private static final RefreshBatch BATCH = new RefreshBatch();

    private ConquestTerrainVisibility() {}

    static void accept(CompoundTag snapshot) {
        var level = Minecraft.getInstance().level;
        if (level == null || !snapshot.getString("Dimension").equals(level.dimension().location().toString())) {
            clear();
            return;
        }
        List<AABB> bounds = new ArrayList<>();
        for (Tag entry : snapshot.getList("NearbyCores", Tag.TAG_COMPOUND)) {
            bounds.add(CoreRecord.loadLayout(((CompoundTag) entry).getCompound("Layout")).bounds());
        }
        coverage = new Coverage(level, List.copyOf(bounds));
    }

    /** 此回调可能来自编译线程；只读快照，将合并计时交回客户端线程。 */
    public static void compiled(ClientLevel level, BlockPos origin) {
        Coverage watched = coverage;
        if (level == null || watched.level != level || watched.bounds.stream().noneMatch(box ->
                box.intersects(origin.getX(), origin.getY(), origin.getZ(),
                        origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16))) return;
        var mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.level == level && coverage.level == level) BATCH.completed(level.getGameTime());
        });
    }

    static void tick(Minecraft mc) {
        if (!BATCH.pending()) return;
        var dispatcher = mc.levelRenderer.getSectionRenderDispatcher();
        if (dispatcher != null && BATCH.take(mc.level.getGameTime(),
                dispatcher.isQueueEmpty() && mc.level.isLightUpdateQueueEmpty())) {
            // 增量传播可能跳过依赖尚未编译邻段的远处路径；整批结束后重走可见性图。
            mc.levelRenderer.needsUpdate();
        }
    }

    static void clear() {
        coverage = new Coverage(null, List.of());
        BATCH.clear();
    }

    private record Coverage(ClientLevel level, List<AABB> bounds) {}

    /** 完成通知只续期一项请求；静止场景不重复刷新，迟到的完成通知仍能触发下一批。 */
    static final class RefreshBatch {
        private long refreshAt = -1;

        void completed(long gameTime) { refreshAt = gameTime + 20; }
        boolean pending() { return refreshAt >= 0; }
        void clear() { refreshAt = -1; }

        boolean take(long gameTime, boolean idle) {
            if (!pending() || !idle || gameTime < refreshAt) return false;
            clear();
            return true;
        }
    }
}
