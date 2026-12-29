package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 巨构战 85% 护界统御体与 S2+ 词条精英（疾风残影/岩脉护甲）的 3D 维度寄生义体外显渲染器。
 *
 * <p>零网络包、零 Mixin：直接复用服务端同步实体 customName 中的翻译键识别目标类型，在
 * {@link RenderLivingEvent.Post} 阶段叠加立体雕塑义体。全部贴图严格使用正方 32×32 素材，
 * 并按 {@link RenderType} 分 Pass 单趟提交。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class DimensionalConquestOverlayRenderer {

    public enum OverlayKind {
        SOVEREIGN,
        PULSE_HUNTER,
        RESONANCE_BEACON
    }

    static final ResourceLocation MECH_CAST = WildAnomalySculptedRenderer.MECH_CAST;
    static final ResourceLocation COPPER_CLAMP = WildAnomalySculptedRenderer.COPPER_CLAMP;
    static final ResourceLocation MAGIC_OBSIDIAN = WildAnomalySculptedRenderer.MAGIC_OBSIDIAN;
    static final ResourceLocation MAGIC_GOLD = WildAnomalySculptedRenderer.MAGIC_GOLD;
    static final ResourceLocation TEX_FACET = WildAnomalySculptedRenderer.TEX_FACET;

    private static final int FULL_BRIGHT = 0x00F000F0;

    private DimensionalConquestOverlayRenderer() {}

    static @Nullable OverlayKind detectKind(@Nullable Component customName) {
        if (customName == null || !(customName.getContents() instanceof TranslatableContents tc)) {
            return null;
        }
        return switch (tc.getKey()) {
            case "conquest.arsenalgraft.title.sovereign.overworld",
                 "conquest.arsenalgraft.title.sovereign.nether",
                 "conquest.arsenalgraft.title.sovereign.end",
                 "conquest.arsenalgraft.title.sovereign.custom" -> OverlayKind.SOVEREIGN;
            case "entity.arsenalgraft.conquest_pulse_hunter" -> OverlayKind.PULSE_HUNTER;
            case "entity.arsenalgraft.conquest_resonance_beacon",
                 "entity.arsenalgraft.conquest_resonance_beacon_shield",
                 "entity.arsenalgraft.conquest_resonance_beacon_overload" -> OverlayKind.RESONANCE_BEACON;
            default -> null;
        };
    }

    private static boolean isOverloadedBeacon(@Nullable Component customName) {
        return customName != null
                && customName.getContents() instanceof TranslatableContents tc
                && "entity.arsenalgraft.conquest_resonance_beacon_overload".equals(tc.getKey());
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (entity.isInvisible() || !entity.isAlive()) return;
        OverlayKind kind = detectKind(entity.getCustomName());
        if (kind == null) return;

        float pt = event.getPartialTick();
        float age = entity.tickCount + pt;
        float bodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
        float w = Math.max(0.5F, entity.getBbWidth());
        float h = Math.max(0.8F, entity.getBbHeight());
        int light = event.getPackedLight();

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        Vector3f normal = new Vector3f();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        switch (kind) {
            case SOVEREIGN -> renderSovereign(pose, buffers, light, age, w, h, normal);
            case PULSE_HUNTER -> renderPulseHunter(pose, buffers, light, age, entity.tickCount, w, h, normal);
            case RESONANCE_BEACON -> renderResonanceBeacon(pose, buffers, light, age, w, h,
                    isOverloadedBeacon(entity.getCustomName()), normal);
        }
        pose.popPose();
    }

    private static void renderSovereign(PoseStack pose, MultiBufferSource buffers, int light,
                                        float age, float w, float h, Vector3f normal) {
        float mountY = h * 0.80F;
        float spanX = w * 0.56F;
        float backZ = -w * 0.36F;
        float outerR = Math.max(1.05F, w * 0.84F);
        float innerR = Math.max(0.76F, w * 0.62F);
        float ringY = h + 0.08F;
        float ringZ = backZ - 0.16F;
        float pulse = 0.90F + 0.16F * Mth.sin(age * 0.22F);

        // Pass 1: 三联铸铁维度反制柱塔
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        box(pose, cast, light, 0xFFE2ECF4, 0.0F, mountY + 0.28F, backZ, 0.24F, 0.92F, 0.24F, 0.0F, 0.0F, 0.0F, normal);
        for (int side : new int[]{-1, 1}) {
            box(pose, cast, light, 0xFFD4E0EC, side * spanX, mountY + 0.12F, backZ + 0.06F,
                    0.20F, 0.68F, 0.20F, -10.0F, 0.0F, side * -14.0F, normal);
        }

        // Pass 2: 精铜箍带与塔冠
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        box(pose, copper, light, 0xFFFFE6C4, 0.0F, mountY + 0.58F, backZ, 0.30F, 0.14F, 0.30F, 0.0F, 0.0F, 0.0F, normal);
        box(pose, copper, light, 0xFFFFE6C4, 0.0F, mountY + 0.08F, backZ, 0.30F, 0.12F, 0.30F, 0.0F, 0.0F, 0.0F, normal);
        for (int side : new int[]{-1, 1}) {
            box(pose, copper, light, 0xFFFFE8C8, side * spanX, mountY + 0.36F, backZ + 0.04F,
                    0.26F, 0.12F, 0.26F, -10.0F, 0.0F, side * -14.0F, normal);
            box(pose, copper, light, 0xFFFFDEC0, side * (spanX * 0.52F), mountY + 0.18F, backZ + 0.02F,
                    spanX * 0.85F, 0.10F, 0.12F, 0.0F, 0.0F, side * -12.0F, normal);
        }

        // Pass 3: 外层辉金 12 边形镇界星环
        VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, gold, light, 0xFFFFFFFF, outerR, 8.0F, -10.0F, age * 1.9F, 0.068F, false, 0, normal);
        pose.popPose();

        // Pass 4: 内层紫曜石 12 边形逆旋星环
        VertexConsumer obsidian = buffers.getBuffer(RenderType.entitySolid(MAGIC_OBSIDIAN));
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ - 0.06F);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, obsidian, light, 0xFFE6DCFF, innerR, -12.0F, 14.0F, -age * 2.8F, 0.056F, false, 0, normal);
        pose.popPose();

        // Pass 5: 中央满亮星核 + 柱塔顶灯 + 星环节点（节点严格与各自实心环共面）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ - 0.03F);
        glowBox(pose, glow, 0xFFFFD86B, 0.0F, 0.0F, 0.0F,
                0.28F * pulse, 0.28F * pulse, 0.28F * pulse, 45.0F, age * 3.0F, 45.0F, normal);
        pose.popPose();
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, glow, FULL_BRIGHT, 0xFFFFE28A, outerR, 8.0F, -10.0F, age * 1.9F, 0.11F * pulse, true, 3, normal);
        pose.popPose();
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ - 0.06F);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, glow, FULL_BRIGHT, 0xFFC88EFF, innerR, -12.0F, 14.0F, -age * 2.8F, 0.095F * pulse, true, 4, normal);
        pose.popPose();
        glowBox(pose, glow, 0xFFFFAE38, 0.0F, mountY + 0.80F, backZ, 0.16F * pulse, 0.20F * pulse, 0.16F * pulse,
                0.0F, age * 2.0F, 0.0F, normal);
        for (int side : new int[]{-1, 1}) {
            glowBox(pose, glow, 0xFF5CEEFF, side * (spanX + 0.05F), mountY + 0.52F, backZ + 0.02F,
                    0.13F * pulse, 0.16F * pulse, 0.13F * pulse, -10.0F, 0.0F, side * -14.0F, normal);
        }
    }

    private static void renderPulseHunter(PoseStack pose, MultiBufferSource buffers, int light,
                                          float age, int tickCount, float w, float h, Vector3f normal) {
        int cycle = Math.floorMod(tickCount, 80);
        boolean telegraph = cycle >= 60;
        float mountY = h * 0.72F;
        float backZ = -w * 0.40F;
        float spanX = w * 0.54F;
        float spin = age * 3.8F;
        float pulse = telegraph ? (1.0F + 0.26F * Mth.sin(age * 0.72F)) : (0.92F + 0.12F * Mth.sin(age * 0.22F));
        float wingRadius = Math.max(0.70F, w * 0.84F);

        // Pass 1: 双侧倾斜铜脉冲感官翼鳍（加宽抬高，正面/背面均清晰可见）
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        for (int side : new int[]{-1, 1}) {
            box(pose, copper, light, 0xFFFFE6C4, side * spanX, mountY + 0.12F, backZ,
                    0.11F, 0.62F, 0.24F, -24.0F, side * -16.0F, side * -38.0F, normal);
        }

        // Pass 2: 铸铁背脊翼梁
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        for (int side : new int[]{-1, 1}) {
            box(pose, cast, light, 0xFFD8E4EE, side * (spanX * 0.74F), mountY, backZ - 0.06F,
                    0.095F, 0.44F, 0.12F, -18.0F, side * -12.0F, side * -28.0F, normal);
        }

        // Pass 3: 连续 12 边形青蓝相位发光细环（严格走 glowBox 匹配 emissiveSolid 顶点格式！）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        int ringColor = telegraph ? 0xFFE6FFFF : 0xFF3CE8FF;
        pose.pushPose();
        pose.translate(0.0F, mountY + 0.22F, backZ - 0.12F);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, glow, FULL_BRIGHT, ringColor, wingRadius, 0.0F, 0.0F, spin,
                (telegraph ? 0.072F : 0.052F) * pulse, false, 0, normal);
        pose.popPose();
        for (int side : new int[]{-1, 1}) {
            glowBox(pose, glow, telegraph ? 0xFFFFFFFF : 0xFF5CEEFF,
                    side * (spanX + 0.18F), mountY + 0.34F, backZ - 0.04F,
                    0.10F * pulse, 0.19F * pulse, 0.10F * pulse, -24.0F, side * -16.0F, side * -38.0F, normal);
        }
    }

    private static void renderResonanceBeacon(PoseStack pose, MultiBufferSource buffers, int light,
                                              float age, float w, float h, boolean overloaded, Vector3f normal) {
        float centerY = h * 0.55F;
        float orbitRadius = Math.max(0.72F, w * 0.72F) + (overloaded ? 0.18F : 0.0F);
        float orbitSpeed = overloaded ? 0.13F : 0.048F;
        float pulse = overloaded ? (1.0F + 0.25F * Mth.sin(age * 0.55F)) : (0.90F + 0.12F * Mth.sin(age * 0.18F));

        // Pass 1: 3 枚公转靛紫黑曜岩护盾棱板
        VertexConsumer obsidian = buffers.getBuffer(RenderType.entitySolid(MAGIC_OBSIDIAN));
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * orbitRadius;
            float oz = Mth.sin(a) * orbitRadius;
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            box(pose, obsidian, light, overloaded ? 0xFFBA84CC : 0xFFE2D4FF, ox, oy, oz,
                    0.12F, 0.74F, 0.42F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
        }

        // Pass 2: 护盾棱板辉金包边
        VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * orbitRadius;
            float oz = Mth.sin(a) * orbitRadius;
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            box(pose, gold, light, 0xFFFFF0C8, ox, oy + 0.36F, oz,
                    0.15F, 0.08F, 0.46F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
            box(pose, gold, light, 0xFFFFF0C8, ox, oy - 0.36F, oz,
                    0.15F, 0.08F, 0.46F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
        }

        // Pass 3: 中心紫红共振晶核 + 棱板发光芯
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        int coreColor = overloaded ? 0xFFFF9638 : 0xFFE048B8;
        glowBox(pose, glow, coreColor, 0.0F, h + 0.34F, 0.0F,
                0.24F * pulse, 0.32F * pulse, 0.24F * pulse, 45.0F, age * (overloaded ? 5.0F : 2.2F), 45.0F, normal);
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * (orbitRadius + 0.02F);
            float oz = Mth.sin(a) * (orbitRadius + 0.02F);
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            glowBox(pose, glow, overloaded ? 0xFFFFB248 : 0xFFD866FF, ox, oy, oz,
                    0.16F * pulse, 0.26F * pulse, 0.14F * pulse, 0.0F, -a * Mth.RAD_TO_DEG, 0.0F, normal);
        }
    }

    private static void continuousRing(PoseStack pose, VertexConsumer vc, int light, int color,
                                       float radius, float tiltZ, float tiltX, float spinDeg,
                                       float thickness, boolean emissiveNodes, int nodeStep, Vector3f normal) {
        int segments = 12;
        float chord = 2.0F * radius * Mth.sin(Mth.PI / segments) * 1.14F;
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(tiltZ));
        pose.mulPose(Axis.XP.rotationDegrees(tiltX));
        pose.mulPose(Axis.YP.rotationDegrees(spinDeg));
        for (int i = 0; i < segments; i++) {
            float angle = i * Mth.TWO_PI / segments;
            float rx = Mth.cos(angle) * radius;
            float rz = Mth.sin(angle) * radius;
            if (emissiveNodes) {
                if (nodeStep > 0 && i % nodeStep == 0) {
                    glowBox(pose, vc, color, rx, 0.0F, rz, thickness, thickness, thickness,
                            0.0F, -angle * Mth.RAD_TO_DEG, 45.0F, normal);
                }
            } else if (light == FULL_BRIGHT) {
                glowBox(pose, vc, color, rx, 0.0F, rz, thickness, thickness, chord,
                        0.0F, -angle * Mth.RAD_TO_DEG, 0.0F, normal);
            } else {
                box(pose, vc, light, color, rx, 0.0F, rz, thickness, thickness, chord,
                        0.0F, -angle * Mth.RAD_TO_DEG, 0.0F, normal);
            }
        }
        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, int light, int color,
                            float x, float y, float z, float sx, float sy, float sz,
                            float rx, float ry, float rz, Vector3f normal) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, light, color, sx, sy, sz, normal);
        pose.popPose();
    }

    private static void glowBox(PoseStack pose, VertexConsumer vc, int color,
                                float x, float y, float z, float sx, float sy, float sz,
                                float rx, float ry, float rz, Vector3f normal) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color, sx, sy, sz, normal, true);
        pose.popPose();
    }
}
