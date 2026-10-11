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
        return snapshot != null && snapshot.grid().surveyed() > 0 && RealmSandboxMesh.cachedCells(dimension) > 0
                && !com.arsenalgraft.client.render.RealmSandboxMesh.rebuildPending();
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

    /** 快照里已勘测格的真实世界跨度（格）：取景是不是真的把「这个世界」包住了，用它对照帧跨度。 */
    static int exploredSpan(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return -1;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = -1, maxZ = -1;
        for (int gz = 0; gz < snapshot.size(); gz++) for (int gx = 0; gx < snapshot.size(); gx++) {
            if (snapshot.grid().cell(gx, gz) == 0) continue;
            if (gx < minX) minX = gx;
            if (gx > maxX) maxX = gx;
            if (gz < minZ) minZ = gz;
            if (gz > maxZ) maxZ = gz;
        }
        if (maxX < 0) return 0;
        return Math.max(maxX - minX, maxZ - minZ) * snapshot.step();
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
        return difference(a, b, 0.375f, 0.625f, 0.333f, 0.667f);
    }

    /**
     * 两帧在**门洞中段**的像素差占比：模型现在浮在门洞正中（用户口径 2026-09-25），
     * 门洞里上下两圈是天空（本来就随视角变化极小），视差必须落在模型身上才有意义。
     */
    static double differenceLower(com.mojang.blaze3d.platform.NativeImage a,
                                  com.mojang.blaze3d.platform.NativeImage b) {
        return difference(a, b, 0.36f, 0.72f, 0.37f, 0.65f);
    }

    /** 两帧在给定相对窗口（画面宽高的比例，左上为 0）里的像素差占比。 */
    private static double difference(com.mojang.blaze3d.platform.NativeImage a,
                                     com.mojang.blaze3d.platform.NativeImage b,
                                     float fx0, float fx1, float fy0, float fy1) {
        if (a == null || b == null) return -1;
        int width = Math.min(a.getWidth(), b.getWidth()), height = Math.min(a.getHeight(), b.getHeight());
        int x0 = Math.max(0, Math.round(width * fx0)), x1 = Math.min(width, Math.round(width * fx1));
        int y0 = Math.max(0, Math.round(height * fy0)), y1 = Math.min(height, Math.round(height * fy1));
        int changed = 0, total = 0;
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++) {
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

    /**
     * 画面上一块区域的平均亮度（0–255）：{@code side} 取 {@code "frame"} 时段门框的左右立柱与门楣，
     * 取 {@code "opening"} 时只取门洞本身。
     *
     * <p>昼夜对照必须分开量、而且要量准：门洞里的沙盘自带天幕与小太阳，拨到午夜它也不变；
     * 门框两侧的画面里还有被门框照亮的草和树，取太宽会把地面算进门框的账上。立柱区域只覆盖门框构件。</p>
     */
    static double gateLuminance(com.mojang.blaze3d.platform.NativeImage image, String side) {
        if (image == null) return -1;
        int width = image.getWidth(), height = image.getHeight();
        if ("opening".equals(side)) {
            return meanLuminance(image, Math.round(width * 0.40f), Math.round(width * 0.60f),
                    Math.round(height * 0.38f), Math.round(height * 0.58f));
        }
        double left = meanLuminance(image, Math.round(width * 0.28f), Math.round(width * 0.33f),
                Math.round(height * 0.32f), Math.round(height * 0.60f));
        double right = meanLuminance(image, Math.round(width * 0.67f), Math.round(width * 0.72f),
                Math.round(height * 0.32f), Math.round(height * 0.60f));
        double beam = meanLuminance(image, Math.round(width * 0.32f), Math.round(width * 0.68f),
                Math.round(height * 0.25f), Math.round(height * 0.30f));
        double sum = 0;
        int found = 0;
        for (double value : new double[]{left, right, beam}) {
            if (value >= 0) { sum += value; found++; }
        }
        return found == 0 ? -1 : sum / found;
    }

    /** 一块矩形区域的平均亮度（0–255）；采样步长 2 像素。 */
    private static double meanLuminance(com.mojang.blaze3d.platform.NativeImage image,
                                        int left, int right, int top, int bottom) {
        int width = image.getWidth(), height = image.getHeight();
        int x0 = Math.max(0, Math.min(width, left)), x1 = Math.max(0, Math.min(width, right));
        int y0 = Math.max(0, Math.min(height, top)), y1 = Math.max(0, Math.min(height, bottom));
        double sum = 0;
        int count = 0;
        for (int y = y0; y < y1; y += 2) {
            for (int x = x0; x < x1; x += 2) {
                int pixel = image.getPixelRGBA(x, y);
                // getPixelRGBA 返回的是 ABGR 打包（R 在最低字节）：按「通道名」取，别按位次猜。
                sum += 0.299 * (pixel & 0xFF) + 0.587 * (pixel >> 8 & 0xFF) + 0.114 * (pixel >> 16 & 0xFF);
                count++;
            }
        }
        return count == 0 ? -1 : sum / count;
    }

    /**
     * 两帧在门框所在的整块画面上的像素差占比；-1 表示画面缺失。
     *
     * <p>取画面中央偏上的一大块（横向 15%–85%、纵向 5%–75%）：门框与它外面那层流派构件都在这一块里，
     * 而血量条那类 HUD 不在——换装会改血量，用全屏比会把 HUD 的差异算进门框的账上。</p>
     */
    static double gateDifference(com.mojang.blaze3d.platform.NativeImage a, com.mojang.blaze3d.platform.NativeImage b) {
        if (a == null || b == null) return -1;
        int width = Math.min(a.getWidth(), b.getWidth()), height = Math.min(a.getHeight(), b.getHeight());
        int left = Math.round(width * 0.15f), right = Math.round(width * 0.85f);
        int top = Math.round(height * 0.05f), bottom = Math.round(height * 0.75f);
        int changed = 0, total = 0;
        for (int y = top; y < bottom; y++)
            for (int x = left; x < right; x++) {
                int pa = a.getPixelRGBA(x, y), pb = b.getPixelRGBA(x, y);
                total++;
                if (Math.abs((pa & 255) - (pb & 255)) > 24
                        || Math.abs(((pa >> 8) & 255) - ((pb >> 8) & 255)) > 24
                        || Math.abs(((pa >> 16) & 255) - ((pb >> 16) & 255)) > 24) changed++;
            }
        return total == 0 ? -1 : changed / (double) total;
    }

    /**
     * 两帧在**门洞轮廓之外**的像素差占比：轮廓用渲染侧当帧投到屏幕上的那个四边形
     * （{@code RealmSandboxMesh.probeOpeningQuad()}，NDC），{@code margin} 是外放比例当容差。
     *
     * <p>轮廓之内是门里那套画面该在的地方；轮廓之外一格都不该被它改到——这就是「门洞不漏」的牙。
     * 两条都缺失时返回 -1。</p>
     */
    static double differenceOutsideOpening(com.mojang.blaze3d.platform.NativeImage a,
                                           com.mojang.blaze3d.platform.NativeImage b,
                                           float[] quad, float margin) {
        if (a == null || b == null || quad == null || quad.length < 8) return -1;
        int width = Math.min(a.getWidth(), b.getWidth()), height = Math.min(a.getHeight(), b.getHeight());
        int changed = 0, total = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (insideQuad(quad, x, y, width, height, margin)) continue;
                int pa = a.getPixelRGBA(x, y), pb = b.getPixelRGBA(x, y);
                total++;
                if (Math.abs((pa & 255) - (pb & 255)) > 24
                        || Math.abs(((pa >> 8) & 255) - ((pb >> 8) & 255)) > 24
                        || Math.abs(((pa >> 16) & 255) - ((pb >> 16) & 255)) > 24) changed++;
            }
        return total == 0 ? -1 : changed / (double) total;
    }

    /** NDC 四边形（左下→右下→右上→左上，逆时针）内的判定；{@code margin} 以形心为中心外放当容差。 */
    private static boolean insideQuad(float[] quad, int x, int y, int width, int height, float margin) {
        float px = (x + 0.5f) / width * 2f - 1f;
        float py = 1f - (y + 0.5f) / height * 2f;
        float cx = 0f, cy = 0f;
        for (int i = 0; i < 8; i += 2) { cx += quad[i]; cy += quad[i + 1]; }
        cx *= 0.25f; cy *= 0.25f;
        for (int i = 0; i < 8; i += 2) {
            int j = (i + 2) % 8;
            float ax = cx + (quad[i] - cx) * margin, ay = cy + (quad[i + 1] - cy) * margin;
            float bx = cx + (quad[j] - cx) * margin, by = cy + (quad[j + 1] - cy) * margin;
            if ((bx - ax) * (py - ay) - (by - ay) * (px - ax) < 0f) return false;
        }
        return true;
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

    /** 客户端此刻看到的那扇门同步下来的流派配比；-1 表示画面里没有属于本人的界门。 */
    static int gateStyle(net.minecraft.client.Minecraft mc) {
        if (mc.level == null || mc.player == null) return -1;
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof com.arsenalgraft.entity.RealmGateEntity gate
                    && gate.visibleTo(mc.player.getUUID())) return gate.style();
        }
        return -1;
    }

    /**
     * 最近**画出来**的那一帧门框用的是哪一套配比。
     *
     * <p>实体数据是包一到就变，画面要下一帧才跟上；判「门框已经画成机械侧」必须看这一份，
     * 否则会拿上一帧的构件数去对这一次的配比。</p>
     */
    static int gateRenderedStyle() {
        return com.arsenalgraft.client.renderer.RealmGateArtAudit.style();
    }

    /** 上一帧门框三套流派各自提交了多少个构件。 */
    static int gateParts(String school) {
        return switch (school) {
            case "mechanical" -> com.arsenalgraft.client.renderer.RealmGateArtAudit.mechanicalParts();
            case "flesh" -> com.arsenalgraft.client.renderer.RealmGateArtAudit.fleshParts();
            default -> com.arsenalgraft.client.renderer.RealmGateArtAudit.magicParts();
        };
    }

    /** 上一帧门框用到的贴图；验收据此证明它已经不再引用任何原版方块贴图。 */
    static java.util.List<String> gateTextures() {
        return com.arsenalgraft.client.renderer.RealmGateArtAudit.textures();
    }

    /** 门框是否只用本模组自己的贴图，并把所有原版命名空间挡在外面。 */
    static boolean gateTexturesAreModOwned() {
        var textures = gateTextures();
        if (textures.isEmpty()) return false;
        for (String texture : textures) if (!texture.startsWith("arsenalgraft:")) return false;
        return true;
    }

    /** 门内台地起伏的极差（沙盘单位）：判「绝对尺度」而不是「按窗内极差归一化」。 */
    static float reliefRange() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedReliefRange(); }

    /** 门内起伏极差折回「格」（软拐点以上是下限）：判「这个世界够不够起伏」。 */
    static float reliefBlocks() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedReliefBlocks(); }

    /** 门内台地行数：24 行取样按 2 行合并 ⇒ 12 行。 */
    static int rows() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedRows(); }

    /** 门内地形每一格切成几刀（subDiv × subDiv 根子柱）。 */
    static int subDiv() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSubDiv(); }

    /** 门内画出来的子柱根数（＝真格数 × 切分²）。 */
    static int subColumns() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSubColumns(); }

    /** 子柱网格自检：覆盖不重不漏（不重不漏＝没有两块面叠在一处）、顶高不越界、相邻落差有界。 */
    static boolean subGridOk() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSubGridOk(); }

    /** 子柱网格的读数：红的时候直接读它。 */
    static String subGridDetail() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSubGridDetail(); }

    /** 门内大气雾的最大值：旧版 0.92 会把半幅画面洗成灰蓝。 */
    static float hazeMax() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedHazeMax(); }

    /** 门内那一帧画出来的树冠层格数。 */
    static int canopy() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedCanopy(); }

    /** 当前这份网格自己的窗里有多少格树叶／原木（与 {@link #canopy()} 同源成对，不会跨数据更新比较）。 */
    static int cachedLeafyCells() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedLeafyCells(); }

    /** 当前这份网格里带水标记的绘制格数（与 {@link #waterSurfaces()} 同源成对）。 */
    static int cachedWaterCells() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedWaterCells(); }

    /** 分片重建是否已落定：先等它落定再读几何，免得读到半份网格。 */
    static boolean rebuildSettled() { return !com.arsenalgraft.client.render.RealmSandboxMesh.rebuildPending(); }

    /** 整轮累计重建次数：数据没变就不该重建，所以它应当远小于渲染帧数。 */
    static int rebuilds() { return com.arsenalgraft.client.render.RealmSandboxMesh.builds(); }

    /** 整轮渲染帧数：与重建次数对照用。 */
    static int renders() { return com.arsenalgraft.client.render.RealmSandboxMesh.renders(); }

    /** 一次重建每帧最多铺多少绘制格（分片预算）。 */
    static int rebuildCellBudget() { return com.arsenalgraft.client.render.RealmSandboxMesh.rebuildCellBudget(); }

    /** 单次重建跨过的最大帧数（>1 即证明重建真的被切成了几帧）。 */
    static int maxRebuildFrames() { return com.arsenalgraft.client.render.RealmSandboxMesh.maxRebuildFrames(); }

    /** 单帧最多铺过多少绘制格：超过预算就是分片被绕过了。 */
    static int maxSliceCells() { return com.arsenalgraft.client.render.RealmSandboxMesh.maxSliceCells(); }

    /** 当帧画出的崖面（子柱落差面）数。 */
    static int cliffFaces() { return com.arsenalgraft.client.render.RealmSandboxMesh.cliffFaces(); }

    /** 当帧画出的水面数。 */
    static int waterSurfaces() { return com.arsenalgraft.client.render.RealmSandboxMesh.waterSurfaces(); }

    /** 当帧画出的树冠层数。 */
    static int canopyBoxes() { return com.arsenalgraft.client.render.RealmSandboxMesh.canopyBoxes(); }

    /** 当帧画出的地台侧面（岩壁）数。 */
    static int hullQuads() { return com.arsenalgraft.client.render.RealmSandboxMesh.hullQuads(); }

    /** 门里那片天（由**门里那个世界**的时刻与天气算出来）的天顶色／地平线色／外沿暗边色。 */
    static int skyTop() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSkyTop(); }
    static int skyHorizon() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSkyHorizon(); }
    static int skyRim() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedSkyRim(); }

    /** 本帧那片天的来源：门里那个世界的时刻与雨／雷强度、以及该维度有没有天空。 */
    static int skyTime() { return com.arsenalgraft.client.render.RealmSandboxMesh.skyTime(); }
    static float skyRain() { return com.arsenalgraft.client.render.RealmSandboxMesh.skyRain(); }
    static float skyThunder() { return com.arsenalgraft.client.render.RealmSandboxMesh.skyThunder(); }
    static boolean skyCeiling() { return com.arsenalgraft.client.render.RealmSandboxMesh.skyCeiling(); }

    /** 当帧铺出去的天空幕布面数／累计帧数：0 就说明门里那片天又漏了。 */
    static int curtainQuads() { return com.arsenalgraft.client.render.RealmSandboxMesh.curtainQuads(); }
    static int curtains() { return com.arsenalgraft.client.render.RealmSandboxMesh.curtains(); }

    static int modelFrames() { return com.arsenalgraft.client.render.RealmSandboxMesh.modelFrames(); }

    static int behindFrames() { return com.arsenalgraft.client.render.RealmSandboxMesh.behindFrames(); }

    static int clippedFrames() { return com.arsenalgraft.client.render.RealmSandboxMesh.clippedFrames(); }

    static boolean sandboxWithinOpening() { return com.arsenalgraft.client.render.RealmSandboxMesh.sandboxWithinOpening(); }

    static String sandboxBounds() { return com.arsenalgraft.client.render.RealmSandboxMesh.sandboxBounds(); }

    /** 当帧门洞平面的深度缓冲值、地块那一段的深度宽度、压过多少次「近深度带」。 */
    static float mouthDepth() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedMouthDepth(); }
    static float bandWidth() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedBandWidth(); }
    static int bandPushes() { return com.arsenalgraft.client.render.RealmSandboxMesh.bandPushes(); }

    /** 近深度带的上沿与天空幕布最近一角的深度：判「地块永远压在整幅幕布之前」（斜机位下模型不能反被幕布盖掉）。 */
    static float bandHigh() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedBandHigh(); }
    static float curtainNear() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedCurtainNear(); }

    /** 地块自转扫过的半径（格）：判「四角转到哪都不越出门洞」。 */
    static float plateSweep() { return com.arsenalgraft.client.render.RealmSandboxMesh.plateSweep(); }

    /** 岛的包围盒（上沿／下沿／中心高度，门框局部）：判「浮在门洞正中且转起来也顶不出去」。 */
    static float plateTopY() { return com.arsenalgraft.client.render.RealmSandboxMesh.plateTopY(); }
    static float plateBottomY() { return com.arsenalgraft.client.render.RealmSandboxMesh.plateBottomY(); }
    static float plateCenterY() { return com.arsenalgraft.client.render.RealmSandboxMesh.plateCenterY(); }

    /** 当帧天上那个盘画出去没有、画的是不是太阳、落在门框局部哪儿、用掉几个面。 */
    static boolean discDrawn() { return com.arsenalgraft.client.render.RealmSandboxMesh.sunDrawn(); }
    static boolean discIsSun() { return com.arsenalgraft.client.render.RealmSandboxMesh.sunIsSun(); }
    static float discX() { return com.arsenalgraft.client.render.RealmSandboxMesh.sunX(); }
    static float discY() { return com.arsenalgraft.client.render.RealmSandboxMesh.sunY(); }
    static int discQuads() { return com.arsenalgraft.client.render.RealmSandboxMesh.sunQuads(); }

    /**
     * 按**门里那个世界**此刻的时刻算，天上那个盘该落在门框局部多高。
     *
     * <p>太阳与月亮反相，所以天上总有一个看得见；盘离地平线多远只由该时刻的太阳高度角决定，
     * 与门朝哪边无关——门外的维度是白天还是黄昏都改不了这个数，用错时刻就会露馅。</p>
     */
    static float expectedDiscY() {
        return com.arsenalgraft.client.render.RealmSandboxMesh.discY(
                com.arsenalgraft.client.render.SandboxSky.sunAltitude(skyTime()));
    }

    /** 最近一次建好几何的维度名。 */
    static String renderedDimension() { return com.arsenalgraft.client.render.RealmSandboxMesh.cachedDimension(); }

    /** 门里那块地累计转过的角度（度）：断言「它真的在转」。 */
    static float spunDegrees() { return com.arsenalgraft.client.render.RealmSandboxMesh.spunDegrees(); }

    /** 该世界的天与雾由哪些统计推出来（水／雪／沙／树占比 + 平均光照）。 */
    static float[] skyStats(ResourceLocation dimension) {
        var snapshot = SandboxClientCache.get(dimension);
        if (snapshot == null) return new float[0];
        float water = 0f, snow = 0f, sand = 0f, tree = 0f, light = 0f;
        int total = 0;
        for (int gz = 0; gz < snapshot.size(); gz++) for (int gx = 0; gx < snapshot.size(); gx++) {
            int cell = snapshot.grid().cell(gx, gz);
            if (!com.arsenalgraft.realm.RealmSurvey.sampled(cell)
                    || com.arsenalgraft.realm.RealmSurvey.empty(cell)) continue;
            total++;
            light += Math.max(4, Math.min(15, com.arsenalgraft.realm.RealmSurvey.light(cell))) / 15f;
            var state = materialState(snapshot, gx, gz);
            if ((com.arsenalgraft.realm.RealmSurvey.flags(cell) & com.arsenalgraft.realm.RealmSurvey.WATER) != 0) water++;
            else if (state != null && (state.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
                    || state.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)
                    || state.is(net.minecraft.world.level.block.Blocks.ICE))) snow++;
            else if (state != null && (state.is(net.minecraft.world.level.block.Blocks.SAND)
                    || state.is(net.minecraft.world.level.block.Blocks.RED_SAND))) sand++;
            if (state != null && (state.is(net.minecraft.tags.BlockTags.LEAVES)
                    || state.is(net.minecraft.tags.BlockTags.LOGS))) tree++;
        }
        float inverse = total == 0 ? 0f : 1f / total;
        return new float[]{water * inverse, snow * inverse, sand * inverse, tree * inverse,
                total == 0 ? 0.5f : light * inverse};
    }

    private static net.minecraft.world.level.block.state.BlockState materialState(
            SandboxClientCache.Snapshot snapshot, int gx, int gz) {
        int cell = snapshot.grid().cell(gx, gz);
        if (!com.arsenalgraft.realm.RealmSurvey.sampled(cell)
                || com.arsenalgraft.realm.RealmSurvey.empty(cell)) return null;
        int material = com.arsenalgraft.realm.RealmSurvey.material(cell);
        return material < 0 || material >= snapshot.palette().size() ? null : snapshot.palette().get(material);
    }

    /** 暗环境下保留的真实光照占比（门框补光公式的下限）。 */
    static float gateShadowFloor() {
        return com.arsenalgraft.client.renderer.RealmGateArtAudit.shadowFloor();
    }

    /** 门框方盒最高面与最低面的明暗比。 */
    static float gateFaceRatio() {
        return com.arsenalgraft.client.renderer.RealmGateArtAudit.faceRatio();
    }

    /** 补光后的最低亮度（0–1）：材料在夜里也至少到这个亮度。 */
    static float gateStudioFloor() {
        return com.arsenalgraft.client.renderer.RealmGateArtAudit.studioFloor();
    }

    /** 门框材料在给定光照下实际吃到的光照，按 15 分制返回（取两个通道里更亮的那个）。 */
    static int gateMaterialLight(int light) {
        int packed = com.arsenalgraft.client.renderer.RealmGateArtAudit.materialLight(light);
        return Math.max((packed >> 4) & 0x0F, packed & 0x0F);
    }
}
