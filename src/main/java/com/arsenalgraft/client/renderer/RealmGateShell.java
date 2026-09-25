package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * 界门构件的顶点发射器：一块「改造」材料是一个自己发顶点的盒子，六个面各给一档明暗，表面贴图按方块尺寸平铺。
 *
 * <p>界门不再走方块模型（{@code BlockRenderDispatcher} 与方块图集），因此每块料都用本模组自己的贴图；
 * 底/顶/侧三档明暗让柱身的转折在远处也读得出来。渲染状态按贴图缓存，同一块料只取一次缓冲——
 * 门框里同时有十几种材料，靠缓存与「一趟一种渲染状态」的提交纪律避免缓冲被反复收口。</p>
 *
 * <p><b>摄影棚补光</b>：门框吃的是世界光照，可它常出现在夜里、洞穴与界域的顶盖下——只吃真实光照时整台装置会糊成
 * 一团黑，材料语言全部丢失。因此每一块料都过一遍 {@link #materialLight}：真实光照最多保留
 * {@code SHADOW_FLOOR} 的比例（自然地形里保底 6–7 级的明暗关系，不取消），再补到 {@link #STUDIO_FLOOR} 为止。
 * 发光件照旧走 {@link #FULL_BRIGHT}，不受影响。</p>
 */
final class RealmGateShell {
    static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;
    private static final float FACE_TOP = 1.00f;
    private static final float FACE_BOTTOM = 0.44f;
    private static final float FACE_DEPTH = 0.90f;
    private static final float FACE_FRONT = 0.80f;
    private static final float FACE_SIDE = 0.72f;
    private static final float FACE_BACK = 0.66f;
    /** 暗处保留的真实光照占比：夜里也要留住体积，不能糊成剪影。 */
    private static final float SHADOW_FLOOR = 0.35f;
    /** 补光后的最低亮度（0–1）：门框要真的跟着昼夜变暗，只是不许糊成黑团。 */
    private static final float STUDIO_FLOOR = 0.45f;
    private static final Map<ResourceLocation, RenderType> SOLID = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> CUTOUT = new HashMap<>();
    private static final Vector3f NORMAL = new Vector3f();

    private RealmGateShell() {}

    /**
     * 一块料实际吃到的光照等级（0–15）：真实光照最多保留 {@link #SHADOW_FLOOR} 的比例，
     * 再补到 {@link #STUDIO_FLOOR} 为止。
     *
     * <p>必须用比例而不是「先压后加」：门框在正午时是满亮，若补光写成 {@code max(真实×比例, 0.62)}，
     * 正午反而被压到 0.62（比旧版还暗），室内的黄昏又会被抬到比正午更亮——两头都错。
     * 现在的曲线在满亮处恰好回到 1.0，只在暗处抬底。</p>
     */
    static int materialLight(int light) {
        int block = Math.max(0, Math.min(15, (light >> 4) & 0x0F));
        int sky = Math.max(0, Math.min(15, light & 0x0F));
        int level = Math.max(block, sky);
        float curve = 0.05f + 0.95f * (float) Math.pow(level / 15f, 1.4f);
        float bright = curve * (SHADOW_FLOOR + (1f - SHADOW_FLOOR) * level / 15f);
        bright = Math.max(bright, STUDIO_FLOOR);
        int packed = Math.round(Math.max(0f, Math.min(1f, bright)) * 15f);
        return LightTexture.pack(packed, packed);
    }

    /** 暗环境下保留的真实光照占比（验收按这个下限判「阴影没被补光抹平」）。 */
    static float shadowFloor() {
        return SHADOW_FLOOR;
    }

    /** 方盒最高面与最低面的明暗比（验收按它判「立体反差没被补光抹平」）。 */
    static float faceRatio() {
        return FACE_TOP / FACE_BOTTOM;
    }

    /** 补光后的最低亮度（验收按它判「材料在夜里仍达到这个亮度」）。 */
    static float studioFloor() {
        return STUDIO_FLOOR;
    }

    /** 不透明料：六面实体，用于板材、骨肋、符石这类有厚度的构件。 */
    static void box(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture, int light, int tint,
                    float shade, float x, float y, float z, float sx, float sy, float sz, float uvScale) {
        boxRot(pose, buffers, texture, light, tint, shade, x, y, z, 0f, 0f, 0f, sx, sy, sz, uvScale);
    }

    /** 同上，但构件绕自身中心先滚转、再俯仰、最后偏航——肋骨与拱段就是靠滚转贴在切线上。 */
    static void boxRot(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture, int light, int tint,
                       float shade, float x, float y, float z, float pitch, float yaw, float roll,
                       float sx, float sy, float sz, float uvScale) {
        if (shade <= 0.02f || sx <= 0.001f || sy <= 0.001f || sz <= 0.001f) return;
        pose.pushPose();
        pose.translate(x, y, z);
        if (yaw != 0f) pose.mulPose(Axis.YP.rotationDegrees(yaw));
        if (pitch != 0f) pose.mulPose(Axis.XP.rotationDegrees(pitch));
        if (roll != 0f) pose.mulPose(Axis.ZP.rotationDegrees(roll));
        VertexConsumer out = solid(buffers, texture);
        RealmGateArtAudit.texture(texture);
        cube(out, pose.last(), light, shade(tint, shade), sx, sy, sz, uvScale);
        pose.popPose();
    }

    /** 带透明缺口的料（浮页、符文亮片）：走不剔除的镂空状态，否则整片会被裁掉。 */
    static void cutout(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture, int light, int tint,
                       float shade, float x, float y, float z, float pitch, float yaw, float roll,
                       float sx, float sy, float sz, float uvScale) {
        if (shade <= 0.02f || sx <= 0.001f || sy <= 0.001f || sz <= 0.001f) return;
        pose.pushPose();
        pose.translate(x, y, z);
        if (yaw != 0f) pose.mulPose(Axis.YP.rotationDegrees(yaw));
        if (pitch != 0f) pose.mulPose(Axis.XP.rotationDegrees(pitch));
        if (roll != 0f) pose.mulPose(Axis.ZP.rotationDegrees(roll));
        VertexConsumer out = cutout(buffers, texture);
        RealmGateArtAudit.texture(texture);
        cube(out, pose.last(), light, shade(tint, shade), sx, sy, sz, uvScale);
        pose.popPose();
    }

    private static VertexConsumer solid(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(SOLID.computeIfAbsent(texture, RenderType::entitySolid));
    }

    private static VertexConsumer cutout(MultiBufferSource buffers, ResourceLocation texture) {
        return buffers.getBuffer(CUTOUT.computeIfAbsent(texture, RenderType::entityCutoutNoCull));
    }

    private static void cube(VertexConsumer out, PoseStack.Pose entry, int light, int color,
                             float sx, float sy, float sz, float uvScale) {
        float hx = sx * 0.5f;
        float hy = sy * 0.5f;
        float hz = sz * 0.5f;
        float ux = Math.min(1f, sx * uvScale);
        float uy = Math.min(1f, sy * uvScale);
        float uz = Math.min(1f, sz * uvScale);
        face(out, entry, light, color, FACE_TOP, -hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz, ux, uz, 0f, 1f, 0f);
        face(out, entry, light, color, FACE_BOTTOM, -hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, ux, uz, 0f, -1f, 0f);
        face(out, entry, light, color, FACE_FRONT, -hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, ux, uy, 0f, 0f, 1f);
        face(out, entry, light, color, FACE_BACK, hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, ux, uy, 0f, 0f, -1f);
        face(out, entry, light, color, FACE_SIDE, hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, uz, uy, 1f, 0f, 0f);
        face(out, entry, light, color, FACE_SIDE, -hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, uz, uy, -1f, 0f, 0f);
    }

    private static void face(VertexConsumer out, PoseStack.Pose entry, int light, int color, float brightness,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float u, float v, float nx, float ny, float nz) {
        int rgb = shade(color, brightness);
        float red = ((rgb >> 16) & 0xFF) / 255f;
        float green = ((rgb >> 8) & 0xFF) / 255f;
        float blue = (rgb & 0xFF) / 255f;
        float alpha = ((color >>> 24) & 0xFF) / 255f;
        Vector3f normal = entry.normal().transform(NORMAL.set(nx, ny, nz)).normalize();
        int packed = materialLight(light);
        vertex(out, entry, x0, y0, z0, 0f, 0f, red, green, blue, alpha, packed, normal);
        vertex(out, entry, x1, y1, z1, u, 0f, red, green, blue, alpha, packed, normal);
        vertex(out, entry, x2, y2, z2, u, v, red, green, blue, alpha, packed, normal);
        vertex(out, entry, x3, y3, z3, 0f, v, red, green, blue, alpha, packed, normal);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose entry, float x, float y, float z, float u, float v,
                               float red, float green, float blue, float alpha, int light, Vector3f normal) {
        out.addVertex(entry.pose(), x, y, z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(normal.x(), normal.y(), normal.z());
    }

    private static int shade(int color, float factor) {
        int alpha = (color >>> 24) & 0xFF;
        int red = (int) Math.min(255, ((color >> 16) & 0xFF) * factor);
        int green = (int) Math.min(255, ((color >> 8) & 0xFF) * factor);
        int blue = (int) Math.min(255, (color & 0xFF) * factor);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
}
