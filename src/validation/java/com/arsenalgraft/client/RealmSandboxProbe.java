package com.arsenalgraft.client;

import com.arsenalgraft.client.render.RealmSandboxMesh;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** 实机验收用的沙盘探针：客户端是否收到快照、门框里是否真的画出了方块柱。 */
final class RealmSandboxProbe {
    private RealmSandboxProbe() {}

    static boolean ready(ResourceKey<Level> dimension) { return ready(dimension.location()); }
    static int cells(ResourceKey<Level> dimension) { return cells(dimension.location()); }
    static String detail(ResourceKey<Level> dimension) { return detail(dimension.location()); }

    static boolean ready(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        return snapshot != null && snapshot.grid().surveyed() > 0 && RealmSandboxMesh.cachedCells(dimension) > 0;
    }

    /** 丢掉已渲染的沙盘几何：之后只有真的把门框画进画面，ready 才会再次为真。 */
    static void forget() { RealmSandboxMesh.forget(); }

    /** 取样窗里已勘测格占比（截图前用它等到沙盘真的铺开）。 */
    static double coverage(ResourceKey<Level> dimension) { return coverage(dimension.location()); }

    static double coverage(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null || snapshot.size() <= 0) return 0;
        return snapshot.grid().surveyed() / (double) (snapshot.size() * snapshot.size());
    }

    /** 快照是否已经下发到客户端（此刻画没画在门框里都算）。 */
    static boolean cached(ResourceKey<Level> dimension) { return cached(dimension.location()); }

    static boolean cached(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        return snapshot != null && snapshot.grid().surveyed() > 0;
    }

    static int cells(ResourceLocation dimension) { return RealmSandboxMesh.cachedCells(dimension); }

    /** 门框里画成「未勘测暗网格」的格数；0 表示这一帧没有未勘测边界。 */
    static int dark(ResourceLocation dimension) { return RealmSandboxMesh.cachedDark(dimension); }

    /** 当前快照里「已勘测但为空」的格数：空世界的窗口应当整窗都是这种格，而不是被当成没采到。 */
    static int empty(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        int empty = 0;
        for (int gz = 0; gz < snapshot.size(); gz++)
            for (int gx = 0; gx < snapshot.size(); gx++)
                if (com.arsenalgraft.realm.RealmSurvey.empty(snapshot.grid().cell(gx, gz))) empty++;
        return empty;
    }

    /** 抓一帧当前画面（与截图同一来源），用于两个机位的像素对照。 */
    static com.mojang.blaze3d.platform.NativeImage frame(net.minecraft.client.Minecraft mc) {
        return net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget());
    }

    /** 两帧在门洞区域（画面中心）的像素差占比；-1 表示画面缺失。 */
    static double difference(com.mojang.blaze3d.platform.NativeImage a, com.mojang.blaze3d.platform.NativeImage b) {
        if (a == null || b == null) return -1;
        int width = Math.min(a.getWidth(), b.getWidth()), height = Math.min(a.getHeight(), b.getHeight());
        int halfW = Math.min(200, width / 2), halfH = Math.min(150, height / 2);
        int changed = 0, total = 0;
        for (int y = height / 2 - halfH; y < height / 2 + halfH; y++)
            for (int x = width / 2 - halfW; x < width / 2 + halfW; x++) {
                int pa = a.getPixelRGBA(x, y), pb = b.getPixelRGBA(x, y);
                total++;
                if (Math.abs((pa & 255) - (pb & 255)) > 24
                        || Math.abs(((pa >> 8) & 255) - ((pb >> 8) & 255)) > 24
                        || Math.abs(((pa >> 16) & 255) - ((pb >> 16) & 255)) > 24) changed++;
            }
        return total == 0 ? -1 : changed / (double) total;
    }

    /** 释放抓帧占用的本地内存。 */
    static void release(com.mojang.blaze3d.platform.NativeImage image) {
        if (image != null) image.close();
    }

    static String detail(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return "尚未收到 " + dimension + " 的沙盘快照";
        int cells = snapshot.size() * snapshot.size();
        return "沙盘快照已勘测 " + snapshot.grid().surveyed() + "/" + cells + " 格（取样窗 " + snapshot.size() + "×"
                + snapshot.size() + "、步长 " + snapshot.step() + "），门框内画出 "
                + RealmSandboxMesh.cachedCells(dimension) + " 根方块柱（材质 " + snapshot.palette().size() + " 种）"
                + "，" + markerDetail(dimension);
    }

    /** 快照里某一类光点的枚数；-1 表示还没有这个世界的快照。 */
    static int markers(ResourceLocation dimension, com.arsenalgraft.realm.RealmMarker.Kind kind) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        int count = 0;
        for (var marker : snapshot.markers()) if (marker.kind() == kind) count++;
        return count;
    }

    /** 最近一次门框渲染里真的画出去的光点数（先丢掉几何再等一帧，> 0 才说明光点在门框里画出来了）。 */
    static int drawnMarkers() { return com.arsenalgraft.client.render.RealmSandboxMarkers.drawn(); }

    /**
     * 光点在沙盘上的落点反算回世界坐标后与真实坐标的水平误差（格）：走的是渲染同一套「世界 → 沙盘」换算，
     * 反算则按取样窗自己写一遍，因此能抓出映射错位；-1 表示这一类还没有光点。
     */
    static double markerError(ResourceLocation dimension, com.arsenalgraft.realm.RealmMarker.Kind kind,
                              double trueX, double trueZ) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        double best = Double.MAX_VALUE;
        for (var marker : snapshot.markers()) {
            if (marker.kind() != kind) continue;
            float localX = com.arsenalgraft.client.render.RealmSandboxMarkers.localX(snapshot, marker.x());
            float localZ = com.arsenalgraft.client.render.RealmSandboxMarkers.localZ(snapshot, marker.z());
            double unitX = com.arsenalgraft.client.render.RealmSandboxMesh.cellUnitX(snapshot.size());
            double unitZ = com.arsenalgraft.client.render.RealmSandboxMesh.cellUnitZ(snapshot.size());
            double cellX = localX / unitX + (snapshot.size() - 1) * 0.5;
            double cellZ = (snapshot.size() - 1)
                    - (com.arsenalgraft.client.render.RealmSandboxMesh.nearZ() - localZ) / unitZ;
            double worldX = snapshot.originX() + cellX * snapshot.step();
            double worldZ = snapshot.originZ() + cellZ * snapshot.step();
            best = Math.min(best, Math.hypot(worldX - trueX, worldZ - trueZ));
        }
        return best == Double.MAX_VALUE ? -1 : best;
    }

    /** 光点所站那一列的地表高度与真实高度的差（格）；-1 表示这一类还没有光点。 */
    static double markerHeightError(ResourceLocation dimension, com.arsenalgraft.realm.RealmMarker.Kind kind, double trueY) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        double best = Double.MAX_VALUE;
        for (var marker : snapshot.markers()) {
            if (marker.kind() != kind) continue;
            int cell = snapshot.grid().cellAt(marker.x(), marker.z());
            if (!com.arsenalgraft.realm.RealmSurvey.sampled(cell)) continue;
            best = Math.min(best, Math.abs(com.arsenalgraft.realm.RealmSurvey.height(cell) - trueY));
        }
        return best == Double.MAX_VALUE ? -1 : best;
    }

    /** 这一类光点所站那一列在沙盘上记录的地表高度（诊断用）；-1 表示这一类还没有光点。 */
    static int markerHeight(ResourceLocation dimension, com.arsenalgraft.realm.RealmMarker.Kind kind) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        for (var marker : snapshot.markers()) {
            if (marker.kind() != kind) continue;
            int cell = snapshot.grid().cellAt(marker.x(), marker.z());
            if (com.arsenalgraft.realm.RealmSurvey.sampled(cell)) return com.arsenalgraft.realm.RealmSurvey.height(cell);
        }
        return -1;
    }

    static String markerDetail(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return "还没有光点";
        int self = 0, players = 0, structures = 0;
        for (var marker : snapshot.markers()) switch (marker.kind()) {
            case SELF -> self++;
            case PLAYER -> players++;
            case STRUCTURE -> structures++;
        }
        return "光点 " + snapshot.markers().size() + " 枚（自己 " + self + "、其他玩家 " + players + "、重要结构 "
                + structures + "），门框里画出 " + com.arsenalgraft.client.render.RealmSandboxMarkers.drawn() + " 枚";
    }
}
