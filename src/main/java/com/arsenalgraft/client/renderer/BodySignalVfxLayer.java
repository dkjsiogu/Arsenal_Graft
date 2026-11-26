package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.ClientBodyPressureState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 身体压力信号世界内特效层。
 *
 * <p>把服务端同步过来的四种压力信号(过热/排异/奥压/神经过载)可视化成玩家身体上的
 * 世界内特效。复用 {@link EnergyVfxPrimitives} 的低级发射原语,不引入原版粒子系统。
 * 特效强度随压力值线性驱动,压力归零时特效完全消失。</p>
 *
 * <p>渲染所有在场玩家(压力快照按 playerId 广播,附近玩家也能看到其过热/奥压);
 * 本地玩家第一人称视角下身体不可见,跳过自身。</p>
 */
@OnlyIn(Dist.CLIENT)
public class BodySignalVfxLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    /** 压力值 → 特效强度的归一化上限:超过此值视为满强度。 */
    private static final float MAX_PRESSURE = 8.0f;

    public BodySignalVfxLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        var snapshot = ClientBodyPressureState.of(player.getId());
        float heat = normalized(snapshot.heat());
        float rejection = normalized(snapshot.rejection());
        float arcane = normalized(snapshot.arcanePressure());
        float neural = normalized(snapshot.neuralOverload());
        int assimilated = assimilatedCount(player);
        if (heat <= 0.0f && rejection <= 0.0f && arcane <= 0.0f && neural <= 0.0f && assimilated <= 0) {
            return;
        }

        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());

        if (assimilated > 0) {
            renderAssimilationVeins(matrix, consumer, assimilated, ageInTicks);
        }
        if (heat > 0.0f) {
            renderHeatVapor(matrix, consumer, heat, ageInTicks);
        }
        if (rejection > 0.0f) {
            renderRejectionPulse(matrix, consumer, rejection, ageInTicks);
        }
        if (arcane > 0.0f) {
            renderArcaneRing(matrix, consumer, arcane, ageInTicks);
        }
        if (neural > 0.0f) {
            renderNeuralArc(matrix, consumer, neural, ageInTicks);
        }

        poseStack.popPose();
    }

    /** 过热:橙红热浪,从躯干两侧向上飘散。 */
    private static void renderHeatVapor(Matrix4f matrix, VertexConsumer consumer, float strength, float age) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.rgb(1.0f, 0.45f, 0.20f);
        int count = 4 + Math.round(strength * 6.0f);
        for (int i = 0; i < count; i++) {
            float seed = i * 1.6180339f;
            float rise = ((age * 0.045f + seed) % 1.0f);
            float x = Mth.sin(seed * 3.1f + age * 0.03f) * 0.24f;
            float z = Mth.cos(seed * 2.3f + age * 0.025f) * 0.16f;
            float y = 0.25f + rise * 1.15f;
            float alpha = (1.0f - rise) * 0.55f * strength;
            float radius = 0.045f + rise * 0.05f;
            EnergyVfxPrimitives.spark(matrix, consumer, x, y, z, glow, alpha, radius);
        }
    }

    /** 排异:暗红血肉色脉冲,贴身体表面低频明暗。 */
    private static void renderRejectionPulse(Matrix4f matrix, VertexConsumer consumer, float strength, float age) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.rgb(0.75f, 0.12f, 0.10f);
        float pulse = 0.5f + 0.5f * Mth.sin(age * 0.35f);
        float alpha = 0.28f * strength * (0.4f + 0.6f * pulse);
        // 躯干四周一圈暗红点,呼吸式缩放。
        int count = 6;
        for (int i = 0; i < count; i++) {
            float ang = (i / (float) count) * Mth.TWO_PI;
            float x = Mth.cos(ang) * 0.34f;
            float z = Mth.sin(ang) * 0.22f;
            float y = 0.85f + 0.18f * Mth.sin(ang * 2.0f);
            EnergyVfxPrimitives.spark(matrix, consumer, x, y, z, glow, alpha, 0.05f + 0.03f * pulse);
        }
    }

    /** 奥压:紫色符文微光,绕身体缓慢旋转。 */
    private static void renderArcaneRing(Matrix4f matrix, VertexConsumer consumer, float strength, float age) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.rgb(0.62f, 0.42f, 0.95f);
        int count = 5 + Math.round(strength * 5.0f);
        for (int i = 0; i < count; i++) {
            float ang = (i / (float) count) * Mth.TWO_PI + age * 0.04f;
            float y = 1.02f + 0.12f * Mth.sin(age * 0.06f + i);
            float radius = 0.42f;
            float x = Mth.cos(ang) * radius;
            float z = Mth.sin(ang) * radius;
            float twinkle = 0.6f + 0.4f * Mth.sin(age * 0.09f + i * 2.1f);
            float alpha = 0.5f * strength * twinkle;
            EnergyVfxPrimitives.spark(matrix, consumer, x, y, z, glow, alpha, 0.045f);
        }
    }

    /** 神经过载:蓝白电弧,在肩颈附近短促跳动。 */
    private static void renderNeuralArc(Matrix4f matrix, VertexConsumer consumer, float strength, float age) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.rgb(0.55f, 0.80f, 1.0f);
        int count = 3 + Math.round(strength * 3.0f);
        for (int i = 0; i < count; i++) {
            float seed = i * 2.3999632f;
            float flicker = 0.5f + 0.5f * Mth.sin(age * 0.5f + seed * 5.0f);
            float alpha = 0.6f * strength * flicker;
            // 以颈/头为锚点,向外打一条短促折线。
            float ax = Mth.sin(seed * 4.0f) * 0.12f;
            float az = Mth.cos(seed * 3.0f) * 0.10f;
            float ay = 1.42f;
            float bx = ax + Mth.sin(seed * 7.0f + age * 0.4f) * 0.30f;
            float by = ay + (Mth.sin(age * 0.35f + seed) * 0.5f - 0.1f) * 0.5f;
            float bz = az + Mth.cos(seed * 5.0f + age * 0.38f) * 0.24f;
            EnergyVfxPrimitives.flatSegment(matrix, consumer, ax, ay, az, bx, by, bz, glow, alpha, 0.012f);
            EnergyVfxPrimitives.spark(matrix, consumer, bx, by, bz, glow, alpha * 0.8f, 0.06f);
        }
    }

    private static int assimilatedCount(AbstractClientPlayer player) {
        var data = com.arsenalgraft.capability.RemotePlayerModifications.view(player);
        if (data == null) return 0;
        int count = 0;
        for (var mod : data.getAllModifications()) {
            if (mod.isAssimilated()) count++;
        }
        return count;
    }

    private static void renderAssimilationVeins(Matrix4f matrix, VertexConsumer consumer, int assimilated, float age) {
        EnergyVfxPrimitives.GlowColor cyan = EnergyVfxPrimitives.rgb(0.32f, 0.94f, 0.98f);
        EnergyVfxPrimitives.GlowColor gold = EnergyVfxPrimitives.rgb(0.98f, 0.80f, 0.34f);
        float pulse = 0.65f + 0.35f * Mth.sin(age * 0.14f);
        int strands = Math.min(8, 2 + assimilated * 2);
        for (int i = 0; i < strands; i++) {
            float side = (i % 2 == 0) ? -1.0f : 1.0f;
            float tier = (i / 2) * 0.14f;
            float ax = side * 0.05f;
            float ay = 0.22f + tier;
            float az = -0.14f;
            float bx = side * (0.24f + 0.03f * Mth.sin(age * 0.12f + i));
            float by = ay + 0.22f;
            float bz = 0.14f;
            EnergyVfxPrimitives.GlowColor color = (i % 3 == 0) ? gold : cyan;
            EnergyVfxPrimitives.flatSegment(matrix, consumer, ax, ay, az, bx, by, bz, color, 0.42f * pulse, 0.011f);
            EnergyVfxPrimitives.spark(matrix, consumer, bx, by, bz, color, 0.52f * pulse, 0.032f);
        }
    }

    /** 压力值归一化到 [0,1],随强度线性增长并封顶。 */
    private static float normalized(float raw) {
        if (raw <= 0.0f) {
            return 0.0f;
        }
        return Mth.clamp(raw / MAX_PRESSURE, 0.0f, 1.0f);
    }
}
