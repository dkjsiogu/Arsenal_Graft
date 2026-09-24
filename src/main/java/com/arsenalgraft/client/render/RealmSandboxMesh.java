package com.arsenalgraft.client.render;

import com.arsenalgraft.client.SandboxClientCache;
import com.arsenalgraft.client.renderer.EnergyRenderTypes;
import com.arsenalgraft.realm.RealmSurvey;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.List;

/**
 * 门框里的世界沙盘：门洞里嵌一个凹龛，凹龛里摊着一幅俯视的微缩地形——取样窗按真实俯角往后铺开
 * （近沿低、远沿高），每格是一根有厚度的方块柱：柱顶按高度铺出连续地表，柱与柱之间的落差画成崖面，
 * 越远的行越淡（大气雾），最后在地平线处化进天幕。于是正面看是有纵深的风景，侧看仍是真的立体。
 *
 * <p>剖面上的关键比例：整幅地图只往后铺 {@code DEPTH}、只抬高 {@code BAND}，两者之比决定俯视角，
 * 旧实现把 24 行抬到 2.8 格却只退 0.74 格（≈75°），正面看就成了挂起来的贴图拼布——这是本类最需要守住的量。</p>
 *
 * <p>柱顶取方块正上方贴图（草方块给草皮而不是泥土）、柱身取侧面贴图下半段并压暗、水面半透明加波光、
 * 发光格满亮度；未勘测格铺暗底网格、已勘测空列铺暗底板，两者都不冒充地形。凹龛左右各有一面阴影壁、
 * 背后是天幕，整幅沙盘（含天幕）都不越出门框内沿，因此不会被门后的世界方块顶穿。</p>
 *
 * <p>几何只在快照或展开度变化时重建一次，逐帧只提交顶点；开门动画把压在地面的扁托盘抬成立体地形。</p>
 */
public final class RealmSandboxMesh {
    /** 门框内净宽（两侧立柱内缘之间）。 */
    public static final float OPENING_WIDTH = 4.06f;
    /** 门框内净高：沙盘与天幕的上沿，正好顶到门楣下缘。 */
    public static final float OPENING_HEIGHT = 2.90f;
    /** 沙盘在门框局部坐标里的纵向跨度（光点换算与旧断言沿用这个名字）。 */
    public static final float PLANE_LENGTH = 5.0f;
    /** 近沿所在的门框局部深度（反算世界坐标用）。 */
    private static final float NEAR_Z = -0.30f;
    /** 整幅地图往后铺多远：与门框自身厚度同量级，避免伸进门后的世界方块里。 */
    private static final float DEPTH = 1.15f;
    /** 整幅地图近沿到远沿的高差：与 DEPTH 一起决定俯视角（≈37°），也决定地平线落在洞口多高。 */
    private static final float BAND = 0.88f;
    /** 地形起伏相对「地图平面」最多抬多少（垂直夸张的上限）。 */
    private static final float MAX_RELIEF = 0.62f;
    /** 一个世界方块按多高抬起来（还要被 MAX_RELIEF 封顶，取小者）。 */
    private static final float VERTICAL_EXAGGERATION = 18f;
    private static final float BASE_Y = 0.14f;
    /** 天幕所在的深度：贴在地图远沿后面一点。 */
    private static final float SKY_Z = NEAR_Z - DEPTH - 0.14f;
    /** 崖面相对柱顶的亮度：落差面要压暗，起伏才读得出来。 */
    private static final float SIDE_SHADE = 0.62f;
    /** 柱身只取侧面贴图偏下的一段：草方块那类「上缘一圈草」不该被拉成整面墙的花纹。 */
    private static final float BODY_V0 = 0.30f;
    /** 远沿最淡时往天幕色里兑多少：大气雾，整幅地图的纵深全靠它。 */
    private static final float HAZE = 0.62f;
    /** 取样窗最外圈再额外兑多少雾：没有这一层，地图边界就是一刀切的直边，读起来像桌上摆的模型板。 */
    private static final float EDGE_HAZE = 0.80f;
    /** 外圈按几格宽度渐隐。 */
    private static final float EDGE_FADE = 2.2f;
    /** 外沿切面（沙盘侧面与近沿）压到这个暗色上：切面读成阴影，不要读成一堵绿墙。 */
    private static final int SKIRT_SHADE = 0x0B0F14;
    private static final int DARK_BASE = 0x161C25;
    private static final int DARK_TILE = 0x2B3644;
    private static final int EMPTY_TILE = 0x20262F;
    private static final int SKY_MID = 0xA3C3E6;
    private static final int SKY_LOW = 0xDCE6EE;
    private static final int HORIZON_TINT = 0xF0DDBE;
    private static final int HAZE_RGB = 0xC6D8E6;
    private static final int WATER_TINT = 0x3F76E4;
    private static final int SKY_TOP = 0x5B8FD4;
    private static final int MIN_LIGHT = 4;
    private static final RandomSource QUAD_RANDOM = RandomSource.create(42L);
    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    private static SandboxClientCache.Snapshot cachedSnapshot;
    private static Mesh cachedMesh;
    private static ResourceLocation cachedDimension;
    private static float cachedOpen = -1f;
    private static int builds;
    private static int renders;

    private RealmSandboxMesh() {}

    /** 指定维度当前缓存里的方块柱数量（自检与实机断言用）。 */
    public static int cachedCells(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.cells : 0;
    }

    /** 已缓存快照里的已勘测格数（自检与实机断言用）。 */
    public static int cachedSurveyed() { return cachedMesh == null ? 0 : cachedMesh.surveyed; }

    /** 门框里画成「未勘测暗网格」的格数（实机断言用）。 */
    public static int cachedDark(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.dark : 0;
    }

    /** 门框里画成「已勘测但为空」的格数（实机断言用）。 */
    public static int cachedEmpty(ResourceLocation dimension) {
        return cachedMesh != null && dimension != null && dimension.equals(cachedDimension) ? cachedMesh.empty : 0;
    }

    /** 几何重建次数与提交次数：同一份快照被多扇门共用时，重建次数不随门数增长（实机共享缓存断言用）。 */
    public static int builds() { return builds; }

    public static int renders() { return renders; }

    /** 采样格在沙盘局部坐标里的横向落点：0 在取样窗中心，与「采样点即格心」的换算一致。 */
    public static float cellLocalX(int cellX, int size) {
        return (cellX - (size - 1) * 0.5f) * (OPENING_WIDTH / size);
    }

    /** 采样格地基在沙盘局部坐标里的纵向落点：行号越大越靠近玩家的近沿。 */
    public static float cellLocalZ(int cellZ, int size) {
        return NEAR_Z - (size - 1 - cellZ) * (DEPTH / size);
    }

    /** 采样格地基带在沙盘局部坐标里的纵向落点（光点站着的那条带的底边）。 */
    public static float baseY(int cellZ, int size) {
        return BASE_Y + (size - 1 - cellZ) * (BAND / size);
    }

    /** 单格横向宽度（世界格 → 沙盘局部单位）。 */
    public static float cellUnitX(int size) { return OPENING_WIDTH / size; }

    /** 单格进深（世界格 → 沙盘局部单位）。 */
    public static float cellUnitZ(int size) { return DEPTH / size; }

    /** 单格行带的屏幕高度。 */
    public static float cellUnitY(int size) { return BAND / size; }

    /** 近沿所在的门框局部深度（反算世界坐标用）。 */
    public static float nearZ() { return NEAR_Z; }

    /** 世界 X 精确映射到沙盘局部 X（不做格心吸附，光点误差只来自采样本身）。 */
    public static float localX(SandboxClientCache.Snapshot snapshot, double worldX) {
        double cell = (worldX - snapshot.originX()) / snapshot.step();
        return (float) ((cell - (snapshot.size() - 1) * 0.5) * (OPENING_WIDTH / snapshot.size()));
    }

    /** 世界 Z 精确映射到沙盘局部 Z（同一条换算，门内外的地形与光点共用）。 */
    public static float localZ(SandboxClientCache.Snapshot snapshot, double worldZ) {
        double cell = (worldZ - snapshot.originZ()) / snapshot.step();
        return (float) (NEAR_Z - ((snapshot.size() - 1) - cell) * (DEPTH / snapshot.size()));
    }

    /** 丢掉缓存几何，强制下一次渲染重建（实机断言「此刻真的画在门框里」用）。 */
    public static void forget() { cachedMesh = null; cachedSnapshot = null; cachedDimension = null; cachedOpen = -1f; }

    public static void render(PoseStack pose, MultiBufferSource buffers, String dimension, float unfold) {
        if (dimension == null || dimension.isEmpty()) return;
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        if (id == null) return;
        SandboxClientCache.Snapshot snapshot = SandboxClientCache.get(id);
        if (snapshot == null) return;
        float open = Mth.clamp(unfold, 0f, 1f);
        Mesh mesh = mesh(snapshot, id, open);
        RealmSandboxMarkers.reset();
        if (mesh.cells == 0 && mesh.dark == 0) return;
        renders++;
        backdrop(pose, buffers, mesh);
        terrain(pose, buffers, mesh, open);
        dark(pose, buffers, mesh, open);
        RealmSandboxMarkers.render(pose, buffers, snapshot, mesh);
    }

    /** 天幕与凹龛：先铺地平线暖光与天空渐变，再用两侧阴影壁和远沿雾墙把整幅地形兜住。 */
    private static void backdrop(PoseStack pose, MultiBufferSource buffers, Mesh mesh) {
        PoseStack.Pose entry = pose.last();
        float halfW = OPENING_WIDTH * 0.5f + 0.05f;
        float yBot = BASE_Y - 0.34f;
        /** 顶到门楣下缘再往上一点：宁可被门楣盖住，也不要在楣下留一条能看见外面的缝。 */
        float yTop = OPENING_HEIGHT + 0.10f;
        float horizon = mesh.horizonY;
        float dim = mesh.skyDim;
        VertexConsumer sky = buffers.getBuffer(EnergyRenderTypes.SKY);
        int bands = 16;
        for (int i = 0; i < bands; i++) {
            float t0 = i / (float) bands, t1 = (i + 1) / (float) bands;
            float y0 = Mth.lerp(t0, yBot, yTop), y1 = Mth.lerp(t1, yBot, yTop);
            skyQuad(sky, entry, halfW, y0, y1, skyColor(y0, horizon, yTop, dim), skyColor(y1, horizon, yTop, dim));
        }
        VertexConsumer veil = buffers.getBuffer(EnergyRenderTypes.VEIL);
        float glowHalf = 0.26f;
        int glow = shade(HORIZON_TINT, dim);
        for (int i = 0; i < 4; i++) {
            float t0 = i / 4f, t1 = (i + 1) / 4f;
            float a0 = 0.30f * (1f - t0), a1 = 0.30f * (1f - t1);
            float y0 = horizon + Mth.lerp(t0, -glowHalf, glowHalf), y1 = horizon + Mth.lerp(t1, -glowHalf, glowHalf);
            float x0 = -halfW * (1f - 0.12f * t0), x1 = halfW * (1f - 0.12f * t1);
            veinQuad(veil, entry, x0, y0, x1, y1, glow, a0, a1);
        }
        VertexConsumer flat = buffers.getBuffer(EnergyRenderTypes.FLAT);
        float far = NEAR_Z - DEPTH;
        int haze = shade(HAZE_RGB, dim);
        for (int i = 0; i < mesh.farCells; i++) {
            float x = mesh.farX[i];
            float top = mesh.farY[i];
            float half = mesh.unitU * 0.5f;
            flatQuad(flat, entry, x - half, yBot, far, x + half, yBot, far, x + half, top, far,
                    x - half, top, far, haze, haze);
        }
    }

    /**
     * 地形本体：柱顶铺地表、落差画崖面；水面走半透明通道。
     *
     * <p>提交纪律：{@code MultiBufferSource} 里每取一个「共享」渲染类型都会立刻收口上一个共享缓冲，
     * 所以同一趟里只写一个渲染类型——不透明地形整趟写完，才切到水面那一趟，否则手里的顶点流会失效
     * （实机症状：{@code IllegalStateException: Not building!}）。</p>
     */
    private static void terrain(PoseStack pose, MultiBufferSource buffers, Mesh mesh, float open) {
        VertexConsumer solid = buffers.getBuffer(EnergyRenderTypes.TERRAIN);
        boolean water = false;
        for (int i = 0; i < mesh.cells; i++) {
            boolean fluid = (mesh.flags[i] & RealmSurvey.WATER) != 0;
            if (!fluid) cellTop(solid, pose.last(), mesh, i, open);
            cellRisers(solid, pose.last(), mesh, i, open);
            water |= fluid;
        }
        if (!water) return;
        VertexConsumer fluid = buffers.getBuffer(RenderType.translucent());
        for (int i = 0; i < mesh.cells; i++) {
            if ((mesh.flags[i] & RealmSurvey.WATER) != 0) cellTop(fluid, pose.last(), mesh, i, open);
        }
    }

    /** 一格柱顶。 */
    private static void cellTop(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open) {
        TextureAtlasSprite cap = mesh.sprites[mesh.sprite[i]];
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (cap == null) cap = side;
        if (cap == null) return;
        float half = mesh.unitU * 0.5f;
        float lift = mesh.lift[i] * open;
        int flags = mesh.flags[i];
        boolean glow = (flags & RealmSurvey.GLOW) != 0;
        int rgb = haze(mesh.color[i], glow ? 1.18f : 0.84f + 0.16f * mesh.lightLevel[i], mesh.haze[i]);
        topQuad(out, entry, cap, mesh.light[i], rgb, mesh.x[i] - half, mesh.x[i] + half,
                mesh.zN[i], mesh.zF[i], mesh.baseN[i] + lift, mesh.baseF[i] + lift,
                (flags & RealmSurvey.WATER) != 0);
    }

    /** 一格的落差面：前（含近沿裙边）／后／左（含外侧裙边）／右，只在真的比邻格高时才画。 */
    private static void cellRisers(VertexConsumer out, PoseStack.Pose entry, Mesh mesh, int i, float open) {
        TextureAtlasSprite side = mesh.sprites[mesh.sideSprite[i]];
        if (side == null) return;
        float half = mesh.unitU * 0.5f;
        float x = mesh.x[i];
        float zN = mesh.zN[i], zF = mesh.zF[i];
        float lift = mesh.lift[i] * open;
        float yN = mesh.baseN[i] + lift, yF = mesh.baseF[i] + lift;
        int light = mesh.light[i];
        int flags = mesh.flags[i];
        boolean glow = (flags & RealmSurvey.GLOW) != 0;
        int rgb = haze(mesh.color[i], glow ? 1.00f : SIDE_SHADE, mesh.haze[i]);
        int skirtRgb = mix(rgb, SKIRT_SHADE, 0.55f);
        float edge = 0.004f;
        int gx = mesh.gx[i], gz = mesh.gz[i];
        float liftFront = mesh.liftAt(gx, gz + 1) * open;
        if (gz + 1 >= mesh.width || lift > liftFront + edge) {
            float bottom = gz + 1 >= mesh.width ? BASE_Y - 0.34f : mesh.baseN[i] + liftFront;
            riser(out, entry, side, light, gz + 1 >= mesh.width ? skirtRgb : rgb,
                    x - half, x + half, zN, bottom, yN, 0f, 0f, 1f);
        }
        float liftBack = mesh.liftAt(gx, gz - 1) * open;
        if (gz - 1 >= 0 && lift > liftBack + edge) {
            riser(out, entry, side, light, rgb, x - half, x + half, zF, mesh.baseF[i] + liftBack, yF, 0f, 0f, -1f);
        }
        float liftLeft = mesh.liftAt(gx - 1, gz) * open;
        if (gx - 1 < 0 || lift > liftLeft + edge) {
            float bottom = gx - 1 < 0 ? BASE_Y - 0.34f : mesh.baseN[i] + liftLeft;
            float bottomFar = gx - 1 < 0 ? BASE_Y - 0.34f : mesh.baseF[i] + liftLeft;
            riserSpan(out, entry, side, light, gx - 1 < 0 ? skirtRgb : rgb, x - half, zN, zF, bottom, bottomFar,
                    yN, yF, -1f, 0f, 0f);
        }
        float liftRight = mesh.liftAt(gx + 1, gz) * open;
        if (gx + 1 >= mesh.width || lift > liftRight + edge) {
            float bottom = gx + 1 >= mesh.width ? BASE_Y - 0.34f : mesh.baseN[i] + liftRight;
            float bottomFar = gx + 1 >= mesh.width ? BASE_Y - 0.34f : mesh.baseF[i] + liftRight;
            riserSpan(out, entry, side, light, gx + 1 >= mesh.width ? skirtRgb : rgb, x + half, zN, zF, bottom,
                    bottomFar, yN, yF, 1f, 0f, 0f);
        }
    }

    /** 暗格：未勘测＝暗底板＋一块更亮的方形内嵌（读作网格），已勘测的空列＝单块暗底板（读作已知的虚空）。 */
    private static void dark(PoseStack pose, MultiBufferSource buffers, Mesh mesh, float open) {
        if (mesh.dark == 0) return;
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.FLAT);
        PoseStack.Pose entry = pose.last();
        float half = mesh.unitU * 0.5f;
        for (int i = 0; i < mesh.dark; i++) {
            float x = mesh.dx[i];
            float zN = mesh.darkZ[i], zF = mesh.darkZF[i];
            float baseN = mesh.darkY[i], baseF = mesh.darkYF[i];
            int top = mesh.darkKind[i] == 1 ? DARK_BASE : EMPTY_TILE;
            int bottom = mesh.darkKind[i] == 1 ? DARK_TILE : EMPTY_TILE;
            if (mesh.darkKind[i] == 1) {
                float inset = half * 0.72f, insetN = baseN + (baseF - baseN) * 0.22f;
                float insetF = baseF - (baseF - baseN) * 0.22f;
                flatQuad(out, entry, x - inset, insetN, zN, x + inset, insetN, zN, x + inset, insetF, zF,
                        x - inset, insetF, zF, bottom, bottom);
            }
            flatQuad(out, entry, x - half, baseN, zN, x + half, baseN, zN, x + half, baseF, zF,
                    x - half, baseF, zF, top, top);
            flatQuad(out, entry, x - half, BASE_Y - 0.34f, zN, x + half, BASE_Y - 0.34f, zN,
                    x + half, baseN, zN, x - half, baseN, zN, top, top);
        }
    }

    /** 一格柱顶：随行带前倾（近沿低、远沿高）的四边形，铺出连续地表。 */
    private static void topQuad(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                                int rgb, float x0, float x1, float zN, float zF, float yN, float yF, boolean water) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vN = sprite.getV(0f), vF = sprite.getV(1f);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(0f, DEPTH, BAND)).normalize();
        vertex(out, entry, x0, yN, zN, u0, vN, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x1, yN, zN, u1, vN, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x1, yF, zF, u1, vF, rgb, water ? 0xE0 : 0xFF, light, normal);
        vertex(out, entry, x0, yF, zF, u0, vF, rgb, water ? 0xE0 : 0xFF, light, normal);
    }

    /** 一道横向崖面：沿 z 平面从 bottom 拉到 top，用于前后落差与近沿／外侧裙边。 */
    private static void riser(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light, int rgb,
                              float x0, float x1, float z, float bottom, float top, float nx, float ny, float nz) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vBottom = sprite.getV(1f), vTop = sprite.getV(BODY_V0);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        vertex(out, entry, x0, bottom, z, u0, vBottom, rgb, 0xFF, light, normal);
        vertex(out, entry, x1, bottom, z, u1, vBottom, rgb, 0xFF, light, normal);
        vertex(out, entry, x1, top, z, u1, vTop, rgb, 0xFF, light, normal);
        vertex(out, entry, x0, top, z, u0, vTop, rgb, 0xFF, light, normal);
    }

    /** 一道纵向崖面：沿 x 平面，上缘与下缘各自随行带前倾（相邻两列的落差面）。 */
    private static void riserSpan(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                                  int rgb, float x, float zN, float zF, float bottomN, float bottomF,
                                  float topN, float topF, float nx, float ny, float nz) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vBottom = sprite.getV(1f), vTop = sprite.getV(BODY_V0);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        vertex(out, entry, x, bottomN, zN, u0, vBottom, rgb, 0xFF, light, normal);
        vertex(out, entry, x, bottomF, zF, u1, vBottom, rgb, 0xFF, light, normal);
        vertex(out, entry, x, topF, zF, u1, vTop, rgb, 0xFF, light, normal);
        vertex(out, entry, x, topN, zN, u0, vTop, rgb, 0xFF, light, normal);
    }

    private static void skyQuad(VertexConsumer out, PoseStack.Pose entry, float halfW,
                                float y0, float y1, int c0, int c1) {
        flatVertex(out, entry, -halfW, y0, SKY_Z, c0);
        flatVertex(out, entry, halfW, y0, SKY_Z, c0);
        flatVertex(out, entry, halfW, y1, SKY_Z, c1);
        flatVertex(out, entry, -halfW, y1, SKY_Z, c1);
    }

    /** 地平线暖光：上下两条边各带自己的透明度，叠出中间亮、上下淡的光带。 */
    private static void veinQuad(VertexConsumer out, PoseStack.Pose entry, float x0, float y0, float x1, float y1,
                                 int rgb, float a0, float a1) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        out.addVertex(entry.pose(), x0, y0, SKY_Z + 0.02f).setColor(r, g, b, a0);
        out.addVertex(entry.pose(), x1, y0, SKY_Z + 0.02f).setColor(r, g, b, a0);
        out.addVertex(entry.pose(), x1, y1, SKY_Z + 0.02f).setColor(r, g, b, a1);
        out.addVertex(entry.pose(), x0, y1, SKY_Z + 0.02f).setColor(r, g, b, a1);
    }

    private static int skyColor(float y, float horizon, float top, float dim) {
        if (y <= horizon) {
            float t = Mth.clamp((y - (horizon - 0.9f)) / 0.9f, 0f, 1f);
            return shade(mix(SKY_LOW, HORIZON_TINT, t * 0.7f), dim);
        }
        float t = Mth.clamp((y - horizon) / Math.max(0.05f, top - horizon), 0f, 1f);
        float rise = (float) Math.pow(t, 0.72f);
        int upper = rise < 0.55f ? mix(HORIZON_TINT, SKY_MID, rise / 0.55f)
                : mix(SKY_MID, SKY_TOP, (rise - 0.55f) / 0.45f);
        return shade(upper, dim);
    }

    private static void flatQuad(VertexConsumer out, PoseStack.Pose entry,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float x2, float y2, float z2, float x3, float y3, float z3, int c0, int c1) {
        flatVertex(out, entry, x0, y0, z0, c0);
        flatVertex(out, entry, x1, y1, z1, c0);
        flatVertex(out, entry, x2, y2, z2, c1);
        flatVertex(out, entry, x3, y3, z3, c1);
    }

    private static void flatVertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, int rgb) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f);
    }

    private static int haze(int rgb, float factor, float amount) {
        return mix(shade(rgb, factor), HAZE_RGB, amount);
    }

    private static Mesh mesh(SandboxClientCache.Snapshot snapshot, ResourceLocation dimension, float open) {
        if (snapshot == cachedSnapshot && cachedMesh != null && Math.abs(open - cachedOpen) < 0.002f) return cachedMesh;
        cachedMesh = build(snapshot, open);
        cachedSnapshot = snapshot;
        cachedDimension = dimension;
        cachedOpen = open;
        builds++;
        return cachedMesh;
    }

    private static Mesh build(SandboxClientCache.Snapshot snapshot, float open) {
        RealmSurvey.Grid grid = snapshot.grid();
        List<BlockState> palette = snapshot.palette();
        int size = grid.size(), step = snapshot.step();
        int minH = Integer.MAX_VALUE, maxH = Integer.MIN_VALUE;
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = grid.cell(gx, gz);
            if (!RealmSurvey.sampled(cell)) continue;
            int height = RealmSurvey.height(cell);
            if (height < minH) minH = height;
            if (height > maxH) maxH = height;
        }
        if (minH > maxH) { minH = 0; maxH = 0; }
        float unitU = OPENING_WIDTH / size;
        float unitZ = DEPTH / size;
        float unitY = BAND / size;
        float heightScale = Math.min(VERTICAL_EXAGGERATION * unitU / Math.max(1, step),
                MAX_RELIEF / Math.max(1, maxH - minH));
        float[] lift = new float[size * size];
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = grid.cell(gx, gz);
            lift[gz * size + gx] = RealmSurvey.sampled(cell) ? (RealmSurvey.height(cell) - minH) * heightScale : 0f;
        }
        smooth(lift, grid, size);
        Mesh mesh = new Mesh(unitU, unitZ, unitY, lift, size);
        mesh.sprites = new TextureAtlasSprite[Math.max(1, palette.size()) * 2 + 1];
        float lightSum = 0f;
        int lit = 0;
        for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
            int cell = grid.cell(gx, gz);
            int row = size - 1 - gz;
            float x = cellLocalX(gx, size);
            float zN = NEAR_Z - row * unitZ, zF = zN - unitZ;
            float baseN = BASE_Y + row * unitY, baseF = baseN + unitY;
            int material = RealmSurvey.sampled(cell) ? RealmSurvey.material(cell) : -1;
            BlockState state = material < 0 || material >= palette.size() ? null : palette.get(material);
            if (state == null || state.isAir()) {
                mesh.addDark(x, zN, zF, baseN, baseF, cell == 0 ? 1 : 0);
                continue;
            }
            int flags = RealmSurvey.flags(cell);
            int stored = Math.max(MIN_LIGHT, Math.min(15, RealmSurvey.light(cell)));
            int packed = LightTexture.pack(stored, 15);
            int capSprite = sprite(state, mesh.sprites, material * 2, true);
            int sideSprite = sprite(state, mesh.sprites, material * 2 + 1, false);
            float depth = row / (float) Math.max(1, size - 1);
            int edge = Math.min(Math.min(gx, size - 1 - gx), Math.min(gz, size - 1 - gz));
            float air = depth + EDGE_HAZE * Math.max(0f, 1f - edge / EDGE_FADE);
            mesh.add(x, zN, zF, baseN, baseF, lift[gz * size + gx], packed, tint(state, RealmSurvey.tint(cell), flags),
                    flags, stored / 15f, air, capSprite, sideSprite, gx, gz);
            lightSum += stored / 15f;
            lit++;
        }
        mesh.lightFactor = lit == 0 ? 1f : lightSum / lit;
        mesh.skyDim = 0.62f + 0.38f * mesh.lightFactor;
        mesh.horizon();
        return mesh;
    }

    /** 高度场轻度平滑：树冠那种单格尖刺会被抹成缓坡，微缩地形才读得出「地势」而不是一排针。 */
    private static void smooth(float[] lift, RealmSurvey.Grid grid, int size) {
        float[] copy = new float[lift.length];
        for (int pass = 0; pass < 2; pass++) {
            System.arraycopy(lift, 0, copy, 0, lift.length);
            for (int gz = 0; gz < size; gz++) for (int gx = 0; gx < size; gx++) {
                int idx = gz * size + gx;
                if (!RealmSurvey.sampled(grid.cell(gx, gz))) continue;
                float sum = 0f;
                int found = 0;
                if (gx > 0) { sum += copy[idx - 1]; found++; }
                if (gx < size - 1) { sum += copy[idx + 1]; found++; }
                if (gz > 0) { sum += copy[idx - size]; found++; }
                if (gz < size - 1) { sum += copy[idx + size]; found++; }
                if (found == 0) continue;
                lift[idx] = copy[idx] * 0.58f + (sum / found) * 0.42f;
            }
        }
    }

    private static int tint(BlockState state, int tint, int flags) {
        if ((flags & RealmSurvey.WATER) != 0) return WATER_TINT;
        boolean colored = state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.VINE) || state.is(Blocks.TALL_GRASS);
        return colored ? RealmSurvey.BIOME_TINTS[tint & 15] : 0xFFFFFF;
    }

    /** 材质贴图：柱顶取模型正上方的贴图（草方块给草皮而不是泥土），柱身取侧面贴图。 */
    private static int sprite(BlockState state, TextureAtlasSprite[] cache, int index, boolean up) {
        if (cache[index] != null) return index;
        BakedModel model = Minecraft.getInstance().getModelManager().getBlockModelShaper().getBlockModel(state);
        TextureAtlasSprite baked = null;
        if (up) {
            List<BakedQuad> quads = model.getQuads(state, Direction.UP, QUAD_RANDOM);
            if (!quads.isEmpty()) baked = quads.getFirst().getSprite();
        } else {
            for (Direction face : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                List<BakedQuad> quads = model.getQuads(state, face, QUAD_RANDOM);
                if (!quads.isEmpty()) { baked = quads.getFirst().getSprite(); break; }
            }
        }
        if (baked == null) baked = model.getParticleIcon();
        cache[index] = baked;
        return index;
    }

    private static int shade(int rgb, float factor) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * factor);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.min(255, (rgb & 0xFF) * factor);
        return (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, float t) {
        int r = (int) Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return (r << 16) | (g << 8) | bl;
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, float u, float v,
                               int rgb, int alpha, float light, Vector3f normal) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha / 255f)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight((int) light)
                .setNormal(normal.x(), normal.y(), normal.z());
    }

    /** 重建好的静态几何：每格的柱位、柱高、贴图、染色与雾化，以及未勘测／空列格的位置。 */
    static final class Mesh {
        private final float unitU;
        private final float unitZ;
        private final float unitY;
        private final int width;
        private final float[] lift;
        private float[] x = new float[64], zN = new float[64], zF = new float[64];
        private float[] baseN = new float[64], baseF = new float[64];
        private int[] light = new int[64];
        private float[] lightLevel = new float[64];
        private float[] haze = new float[64];
        private int[] color = new int[64], flags = new int[64], sprite = new int[64], sideSprite = new int[64];
        private int[] gx = new int[64], gz = new int[64];
        private float[] dx = new float[64], darkZ = new float[64], darkZF = new float[64];
        private float[] darkY = new float[64], darkYF = new float[64];
        private int[] darkKind = new int[64];
        private float[] farX = new float[64], farY = new float[64];
        private int cells;
        private int surveyed;
        private int dark;
        private int empty;
        private int unknown;
        private int farCells;
        private TextureAtlasSprite[] sprites;
        private float lightFactor = 1f;
        private float skyDim = 1f;
        private float horizonY = BASE_Y + BAND;
        private float peak = BASE_Y + BAND;

        private Mesh(float unitU, float unitZ, float unitY, float[] lift, int width) {
            this.unitU = unitU;
            this.unitZ = unitZ;
            this.unitY = unitY;
            this.lift = lift;
            this.width = width;
        }

        private void add(float px, float zNear, float zFar, float baseNear, float baseFar, float relief,
                         int packedLight, int rgb, int cellFlags, float level, float air,
                         int capSprite, int side, int cellX, int cellZ) {
            if (cells == x.length) grow();
            x[cells] = px; zN[cells] = zNear; zF[cells] = zFar;
            baseN[cells] = baseNear; baseF[cells] = baseFar; light[cells] = packedLight;
            haze[cells] = Math.min(0.92f, HAZE * (float) Math.pow(Math.max(0f, air), 1.35f));
            color[cells] = rgb; flags[cells] = cellFlags;
            sprite[cells] = capSprite; sideSprite[cells] = side;
            gx[cells] = cellX; gz[cells] = cellZ;
            cells++;
            surveyed++;
            peak = Math.max(peak, baseNear + relief);
            lightLevel[cells - 1] = level;
            if (cellZ == 0) {
                if (farCells == farX.length) {
                    farX = Arrays.copyOf(farX, farCells * 2);
                    farY = Arrays.copyOf(farY, farCells * 2);
                }
                farX[farCells] = px;
                farY[farCells] = baseNear;
                farCells++;
            }
        }

        private void addDark(float px, float zNear, float zFar, float baseNear, float baseFar, int kind) {
            if (dark == dx.length) {
                dx = Arrays.copyOf(dx, dark * 2);
                darkZ = Arrays.copyOf(darkZ, dark * 2); darkZF = Arrays.copyOf(darkZF, dark * 2);
                darkY = Arrays.copyOf(darkY, dark * 2); darkYF = Arrays.copyOf(darkYF, dark * 2);
                darkKind = Arrays.copyOf(darkKind, dark * 2);
            }
            dx[dark] = px; darkZ[dark] = zNear; darkZF[dark] = zFar;
            darkY[dark] = baseNear; darkYF[dark] = baseFar; darkKind[dark] = kind;
            dark++;
            if (kind == 1) unknown++; else empty++;
        }

        private void grow() {
            int next = x.length * 2;
            x = Arrays.copyOf(x, next); zN = Arrays.copyOf(zN, next); zF = Arrays.copyOf(zF, next);
            baseN = Arrays.copyOf(baseN, next); baseF = Arrays.copyOf(baseF, next);
            light = Arrays.copyOf(light, next); haze = Arrays.copyOf(haze, next);
            lightLevel = Arrays.copyOf(lightLevel, next);
            color = Arrays.copyOf(color, next); flags = Arrays.copyOf(flags, next);
            sprite = Arrays.copyOf(sprite, next); sideSprite = Arrays.copyOf(sideSprite, next);
            gx = Arrays.copyOf(gx, next); gz = Arrays.copyOf(gz, next);
        }

        /** 某一格相对地图平面抬起多少：未勘测／越界一律按 0（＝平面本身）。 */
        private float liftAt(int cellX, int cellZ) {
            if (cellX < 0 || cellZ < 0 || cellX >= width || cellZ >= width) return 0f;
            return lift[cellZ * width + cellX];
        }

        /** 远沿地平线高度：地形远排的平均地表，天幕渐变与暖光都围着它排。 */
        private void horizon() {
            float sum = 0f;
            int found = 0;
            for (int i = 0; i < farCells; i++) { sum += farY[i]; found++; }
            horizonY = found == 0 ? BASE_Y + BAND : sum / found + unitY * 0.3f;
        }

        /** 采样格柱顶（含行带底边与顶帽中线）在沙盘局部坐标里的高度；光点就站在它上面。 */
        float topAt(int cellX, int cellZ) {
            if (cellX < 0 || cellZ < 0 || cellX >= width || cellZ >= width) return BASE_Y;
            return BASE_Y + (width - 1 - cellZ) * unitY + lift[cellZ * width + cellX] + unitY * 0.5f;
        }

        /** 整张沙盘最高的那根方块柱：光点的柱顶要高过它，才不会被前排地形挡住。 */
        float relief() { return peak; }
    }
}
