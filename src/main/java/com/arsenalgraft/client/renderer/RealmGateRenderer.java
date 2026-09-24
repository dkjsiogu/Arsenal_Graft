package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.render.RealmSandboxMesh;
import com.arsenalgraft.entity.RealmGateEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 界门：一座用真实方块搭的石拱（基座／叠石柱身／白色束腰／柱头／拱下托石／门楣／压顶／拱心石／门槛），
 * 柱身走深板岩系、线脚与拱心石走方解石，深浅分明，门洞里的沙盘才抢得住视线。
 *
 * <p>开口里是界域沙盘（{@link RealmSandboxMesh}），门洞内缘一圈细亮线、柱身刻纹与上浮碎光说明「这是活的」，
 * 门前只留一层极薄的雾。所有发光都走加色渲染状态，并且排在地形之后提交——否则不写深度的亮线会被地形盖掉。</p>
 */
public final class RealmGateRenderer extends EntityRenderer<RealmGateEntity> {
    /** 开口净宽的一半（沙盘宽度与亮线都按它换算）。 */
    private static final float OPENING_HALF = 2.03f;
    /** 立柱内缘所在的横向位置：沙盘正好嵌在两柱之间。 */
    private static final float INNER = OPENING_HALF + 0.04f;
    /** 开口净高：与沙盘上沿一致，正好顶到门楣下缘。 */
    private static final float OPENING_TOP = 2.90f;
    private static final int READY_GLOW = 0xB6F2E4;
    private static final int FORMING_GLOW = 0xFFC77A;
    private static final int RUNE_GLOW = 0x8FE8FF;
    private static final int VEIL = 0xCFE9FF;
    private static final Map<BlockState, TextureAtlasSprite[]> FACE_SPRITES = new HashMap<>();
    private static final RandomSource QUAD_RANDOM = RandomSource.create(42L);
    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    public RealmGateRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public ResourceLocation getTextureLocation(RealmGateEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/block/calcite.png");
    }

    @Override public void render(RealmGateEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var player = Minecraft.getInstance().player;
        if (player == null || !entity.visibleTo(player.getUUID())) return;
        float progress = Mth.clamp(entity.progress() / 100f, 0f, 1f);
        float time = entity.tickCount + partial;
        boolean ready = entity.ready();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        stonework(pose, buffers, light, progress);
        if (ready) RealmSandboxMesh.render(pose, buffers, entity.display(), progress);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer glow = buffers.getBuffer(EnergyRenderTypes.GLOW);
        int tint = ready ? READY_GLOW : FORMING_GLOW;
        var color = EnergyVfxPrimitives.argb(tint);
        float pulse = ready ? 0.55f + 0.18f * (float) Math.sin(time * 0.09f) : 0.26f + 0.30f * progress;
        rim(glow, matrix, color, ready ? 1f : progress, pulse);
        runes(glow, matrix, time, ready ? 1f : progress);
        motes(glow, matrix, time, ready ? 1f : progress * 0.4f, ready);
        veil(buffers, pose, color, ready, progress, time);
        pose.popPose();
    }

    /** 石构件：全部按原始方块尺寸摆放，未就绪时按高度自下而上长大。柱身宽 1.10，门楣只比柱身外缘宽一点，头重脚轻的观感就没了。 */
    private void stonework(PoseStack pose, MultiBufferSource buffers, int light, float progress) {
        float grow = 0.30f + 0.70f * progress;
        BlockState dark = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState brick = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        BlockState light_ = Blocks.CALCITE.defaultBlockState();
        piece(pose, buffers, light, -INNER, -0.30f, -0.34f, INNER * 2f, 0.36f, 0.78f, dark, grow);
        for (int side = -1; side <= 1; side += 2) {
            piece(pose, buffers, light, minX(side, INNER, 1.30f), -0.34f, -0.60f, 1.30f, 0.46f, 1.20f, light_, grow);
            piece(pose, buffers, light, minX(side, INNER, 1.10f), 0.12f, -0.52f, 1.10f, 1.30f, 1.06f, dark, grow);
            piece(pose, buffers, light, minX(side, INNER, 1.18f), 1.42f, -0.57f, 1.18f, 0.26f, 1.14f, light_, grow);
            piece(pose, buffers, light, minX(side, INNER, 1.10f), 1.68f, -0.52f, 1.10f, 0.82f, 1.06f, brick, grow);
            piece(pose, buffers, light, minX(side, INNER, 1.14f), 2.50f, -0.54f, 1.14f, 0.10f, 1.10f, light_, grow);
            piece(pose, buffers, light, minX(side, INNER, 1.22f), 2.60f, -0.58f, 1.22f, 0.24f, 1.18f, light_, grow);
            piece(pose, buffers, light, minX(side, INNER - 0.34f, 0.34f), 2.84f, -0.50f, 0.34f, 0.10f, 1.00f, light_, grow);
        }
        piece(pose, buffers, light, -3.27f, 2.94f, -0.54f, 6.54f, 0.50f, 1.08f, brick, grow);
        piece(pose, buffers, light, -3.43f, 3.44f, -0.60f, 6.86f, 0.16f, 1.20f, light_, grow);
        piece(pose, buffers, light, -0.26f, 2.78f, -0.56f, 0.52f, 0.72f, 1.12f, light_, grow);
    }

    /** 构件的最小角横坐标：side＝-1 时从内缘往外量，保证两侧严格镜像。 */
    private static float minX(int side, float inner, float width) {
        return side > 0 ? inner : inner - width;
    }

    /**
     * 一块石头：六个面自己发顶点。
     *
     * <p>不再走 {@code BlockRenderDispatcher.renderSingleBlock}——同一次渲染里它与本模组自己提交的沙盘顶点
     * 落点对不上（实机对照：纯色盒精确落在预测位置，方块模型却整体偏出），而且自己发顶点还能逐面给明暗，
     * 石块之间的转折比整块同亮时清楚得多。</p>
     */
    private void piece(PoseStack pose, MultiBufferSource buffers, int light, float x, float y, float z,
                       float w, float h, float d, BlockState state, float grow) {
        float scale = Mth.clamp((grow - y * 0.055f) * 3.2f, 0f, 1f);
        if (scale <= 0.02f) return;
        stone(pose, buffers, light, x + w * 0.5f, y + h * 0.5f, z + d * 0.5f,
                w * scale * 0.5f, h * scale * 0.5f, d * scale * 0.5f, faceSprites(state));
    }

    /** 取一个方块六个面（上下北南东西）的图集贴图；某个面没有就退回粒子图标。 */
    private static TextureAtlasSprite[] faceSprites(BlockState state) {
        return FACE_SPRITES.computeIfAbsent(state, key -> {
            BakedModel model = Minecraft.getInstance().getModelManager().getBlockModelShaper().getBlockModel(key);
            TextureAtlasSprite[] out = new TextureAtlasSprite[6];
            int index = 0;
            for (Direction face : new Direction[]{Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH,
                    Direction.EAST, Direction.WEST}) {
                List<BakedQuad> quads = model.getQuads(key, face, QUAD_RANDOM);
                out[index++] = quads.isEmpty() ? model.getParticleIcon() : quads.getFirst().getSprite();
            }
            return out;
        });
    }

    /** 一个石块：顶面最亮、东西两面最暗，配上门框自己的光照明暗，六面读得出体积。 */
    private static void stone(PoseStack pose, MultiBufferSource buffers, int light, float cx, float cy, float cz,
                              float hw, float hh, float hd, TextureAtlasSprite[] sprites) {
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.TERRAIN);
        PoseStack.Pose entry = pose.last();
        int packed = LightTexture.pack(Math.max(8, LightTexture.block(light)), LightTexture.sky(light));
        quad(out, entry, sprites[0], packed, 1.00f, cx - hw, cy + hh, cz + hd, cx + hw, cy + hh, cz + hd,
                cx + hw, cy + hh, cz - hd, cx - hw, cy + hh, cz - hd, 0f, 1f, 0f);
        quad(out, entry, sprites[1], packed, 0.52f, cx - hw, cy - hh, cz - hd, cx + hw, cy - hh, cz - hd,
                cx + hw, cy - hh, cz + hd, cx - hw, cy - hh, cz + hd, 0f, -1f, 0f);
        quad(out, entry, sprites[2], packed, 0.80f, cx + hw, cy - hh, cz - hd, cx - hw, cy - hh, cz - hd,
                cx - hw, cy + hh, cz - hd, cx + hw, cy + hh, cz - hd, 0f, 0f, -1f);
        quad(out, entry, sprites[3], packed, 0.80f, cx - hw, cy - hh, cz + hd, cx + hw, cy - hh, cz + hd,
                cx + hw, cy + hh, cz + hd, cx - hw, cy + hh, cz + hd, 0f, 0f, 1f);
        quad(out, entry, sprites[4], packed, 0.64f, cx + hw, cy - hh, cz + hd, cx + hw, cy - hh, cz - hd,
                cx + hw, cy + hh, cz - hd, cx + hw, cy + hh, cz + hd, 1f, 0f, 0f);
        quad(out, entry, sprites[5], packed, 0.64f, cx - hw, cy - hh, cz - hd, cx - hw, cy - hh, cz + hd,
                cx - hw, cy + hh, cz + hd, cx - hw, cy + hh, cz - hd, -1f, 0f, 0f);
    }

    private static void quad(VertexConsumer out, PoseStack.Pose entry, TextureAtlasSprite sprite, int light,
                             float brightness, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz) {
        float u0 = sprite.getU(0f), u1 = sprite.getU(1f);
        float vTop = sprite.getV(0f), vBottom = sprite.getV(1f);
        Vector3f normal = entry.normal().transform(NORMAL_SCRATCH.set(nx, ny, nz)).normalize();
        int rgb = brightness >= 1f ? 0xFFFFFF : shade(0xFFFFFF, brightness);
        vertex(out, entry, x0, y0, z0, u0, vBottom, rgb, light, normal);
        vertex(out, entry, x1, y1, z1, u1, vBottom, rgb, light, normal);
        vertex(out, entry, x2, y2, z2, u1, vTop, rgb, light, normal);
        vertex(out, entry, x3, y3, z3, u0, vTop, rgb, light, normal);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, float u, float v,
                               int rgb, int light, Vector3f normal) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(normal.x(), normal.y(), normal.z());
    }

    private static int shade(int rgb, float factor) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * factor);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.min(255, (rgb & 0xFF) * factor);
        return (r << 16) | (g << 8) | b;
    }

    /** 开口内缘四条细亮线：门框与沙盘的交界，靠它把「里面是另一个世界」说清楚。 */
    private void rim(VertexConsumer glow, Matrix4f matrix, EnergyVfxPrimitives.GlowColor color, float open, float alpha) {
        float half = INNER - 0.008f;
        float top = Mth.lerp(open, 0.22f, OPENING_TOP - 0.06f);
        float bottom = 0.10f;
        float z = 0.12f;
        float width = 0.017f;
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, bottom, z, -half, top, z, color, alpha * 0.55f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, half, bottom, z, half, top, z, color, alpha * 0.55f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, top, z, half, top, z, color, alpha * 0.45f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, bottom, z, half, bottom, z, color, alpha * 0.45f, width);
    }

    /** 两侧柱身内缘的刻纹：自下而上亮起来，未就绪时是进度条，就绪后是呼吸的符文。 */
    private void runes(VertexConsumer glow, Matrix4f matrix, float time, float open) {
        var color = EnergyVfxPrimitives.argb(RUNE_GLOW);
        for (int side = -1; side <= 1; side += 2) {
            float x = side * (INNER - 0.012f);
            for (int mark = 0; mark < 3; mark++) {
                float lit = Mth.clamp(open * 3.4f - mark, 0f, 1f);
                if (lit <= 0.02f) continue;
                float y = 0.62f + mark * 0.74f;
                float breath = 0.55f + 0.35f * (float) Math.sin(time * 0.11f + mark * 1.3f);
                float alpha = lit * (0.38f + 0.28f * breath);
                glyph(glow, matrix, x, y, 0.26f, 0.14f, 0.028f, color, alpha);
                glyph(glow, matrix, x, y - 0.13f, 0.30f, 0.07f, 0.018f, color, alpha * 0.7f);
            }
        }
    }

    /** 柱面上的一个小刻纹：贴在 x＝±内缘的竖直平面上。 */
    private void glyph(VertexConsumer glow, Matrix4f matrix, float x, float y, float z, float halfY, float halfZ,
                       EnergyVfxPrimitives.GlowColor color, float alpha) {
        EnergyVfxPrimitives.quad(matrix, glow,
                new org.joml.Vector3f(x, y + halfY, z - halfZ), new org.joml.Vector3f(x, y + halfY, z + halfZ),
                new org.joml.Vector3f(x, y - halfY, z + halfZ), new org.joml.Vector3f(x, y - halfY, z - halfZ),
                color, alpha);
    }

    /** 门洞里缓缓上浮的碎光：给静止的石拱一点「活着」的动静。 */
    private void motes(VertexConsumer glow, Matrix4f matrix, float time, float open, boolean ready) {
        if (open <= 0.05f) return;
        var color = EnergyVfxPrimitives.argb(ready ? 0xD9FFF4 : 0xFFD9A8);
        for (int i = 0; i < 7; i++) {
            float phase = (time * 0.014f + i * 0.37f) % 1f;
            float y = 0.15f + phase * 2.5f;
            float swing = (float) Math.sin(time * 0.03f + i * 1.7f);
            float x = swing * (1.55f - 0.55f * phase);
            float alpha = open * 0.42f * (1f - Math.abs(phase - 0.5f) * 1.3f);
            EnergyVfxPrimitives.spark(matrix, glow, x, y, -0.06f + 0.30f * swing, color, alpha, 0.022f);
        }
    }

    /** 能量帘：开口上一层极薄的雾，边缘略浓、底部带一点浮雾，未就绪时偏琥珀。 */
    private void veil(MultiBufferSource buffers, PoseStack pose, EnergyVfxPrimitives.GlowColor color,
                      boolean ready, float progress, float time) {
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.VEIL);
        Matrix4f matrix = pose.last().pose();
        int cols = 6, rows = 6;
        float halfW = OPENING_HALF;
        float top = OPENING_TOP;
        float z = 0.30f;
        float base = ready ? 0.014f : 0.009f + 0.014f * progress;
        float sway = 0.006f * (float) Math.sin(time * 0.05f);
        var tint = EnergyVfxPrimitives.argb(VEIL);
        for (int cx = 0; cx < cols; cx++) for (int cy = 0; cy < rows; cy++) {
            float x0 = -halfW + 2f * halfW * cx / cols, x1 = -halfW + 2f * halfW * (cx + 1) / cols;
            float y0 = top * cy / rows, y1 = top * (cy + 1) / rows;
            float edge = Math.max(Math.abs((cx + 0.5f) / cols * 2f - 1f),
                    Math.abs((cy + 0.5f) / rows * 2f - 1f));
            float mist = cy == 0 ? 0.020f * (1f - edge * 0.4f) : 0f;
            float alpha = base * (0.40f + 1.60f * edge) + mist;
            float zz = z + sway * (1f - edge);
            netherQuad(out, matrix, x0, y0, zz, x1, y0, zz, x1, y1, zz, x0, y1, zz, ready ? color : tint, alpha);
        }
    }

    private void netherQuad(VertexConsumer out, Matrix4f matrix, float x0, float y0, float z0, float x1, float y1, float z1,
                            float x2, float y2, float z2, float x3, float y3, float z3,
                            EnergyVfxPrimitives.GlowColor color, float alpha) {
        EnergyVfxPrimitives.quad(matrix, out, new org.joml.Vector3f(x0, y0, z0), new org.joml.Vector3f(x1, y1, z1),
                new org.joml.Vector3f(x2, y2, z2), new org.joml.Vector3f(x3, y3, z3), color, alpha);
    }
}
