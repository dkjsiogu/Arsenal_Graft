package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * 玩家背部动态光翼渲染层（支持虚空之翼、奥术之翼与血肉翼膜肩胛）。
 *
 * <p>三节铰接翼骨配次级相位延迟：地面贴背轻呼吸、疾跑后掠微展、起飞弹性舒张、
 * 悬停深拍波浪、高速巡航掠翼收尖，彻底告别纯粒子占位。</p>
 */
public final class ArcaneWingsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final ResourceLocation VOID_WINGS = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "void_wings");
    private static final ResourceLocation ARCANE_WINGS = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "arcane_wings");
    private static final ResourceLocation FLESH_WINGS = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "wing_membrane_scapula");

    private static final ResourceLocation TEX_VANE = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/vfx/wing_feather_vane.png");
    private static final ResourceLocation TEX_BONE = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_hull_dark.png");
    private static final int FULL_BRIGHT = 0x00F000F0;

    private static final Map<Integer, WingPoseState> STATES = new HashMap<>();

    private static final class WingPoseState {
        float openness = 0.22F;
        float sweep = 0.0F;
        float flapPhase = 0.0F;
        float lastAge = -1.0F;
    }

    private enum WingPalette {
        VOID(0xFF282040, 128, 178, 255, 198, 134, 255),
        ARCANE(0xFF3E3524, 255, 214, 124, 132, 232, 255),
        FLESH(0xFF421C1E, 214, 58, 70, 236, 172, 128);

        final int strutArgb;
        final int r1, g1, b1;
        final int r2, g2, b2;

        WingPalette(int strutArgb, int r1, int g1, int b1, int r2, int g2, int b2) {
            this.strutArgb = strutArgb;
            this.r1 = r1; this.g1 = g1; this.b1 = b1;
            this.r2 = r2; this.g2 = g2; this.b2 = b2;
        }
    }

    private final Vector3f normal = new Vector3f();

    public ArcaneWingsLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    public static void clearStates() {
        STATES.clear();
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || player.isSpectator()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) return;

        WingPalette palette = detectWingPalette(player);
        if (palette == null) return;

        WingPoseState state = STATES.computeIfAbsent(player.getId(), ignored -> new WingPoseState());
        float dt = state.lastAge < 0.0F ? 0.5F : Mth.clamp(ageInTicks - state.lastAge, 0.0F, 3.0F);
        state.lastAge = ageInTicks;

        boolean flying = player.getAbilities().flying || player.isFallFlying();
        boolean airborne = !player.onGround() && !player.isInWater();
        double horizSpeed = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);

        // 目标展开度与后掠角（平滑插值 + 速度响应）
        float targetOpen = flying ? 1.0F : (airborne ? 0.84F : (player.isSprinting() ? 0.54F : 0.24F));
        float targetSweep = flying ? (float) Mth.clamp(horizSpeed * 1.8D, 0.0D, 1.0D)
                : (player.isSprinting() ? 0.45F : 0.12F);
        float blend = 1.0F - (float) Math.pow(0.5D, dt / 3.2D);
        state.openness += (targetOpen - state.openness) * blend;
        state.sweep += (targetSweep - state.sweep) * blend;

        // 翼拍频率：悬停有力深拍、高速巡航转为紧绷微颤、地面极慢呼吸
        float flapRate = flying ? Mth.lerp(state.sweep, 0.26F, 0.11F)
                : (airborne ? 0.34F : 0.065F);
        state.flapPhase += dt * flapRate;
        float flapAmp = flying ? Mth.lerp(state.sweep, 26.0F, 6.5F)
                : (airborne ? 28.0F : 3.5F);

        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        // 锚定肩胛骨后侧，避开背部机械臂中轴
        pose.translate(0.0F, 0.18F, 0.19F);

        // 分两遍绘制（先全部翼骨、再全部羽膜），避免 BufferSource 共享缓冲切换触发 Not building!
        VertexConsumer boneVc = buffers.getBuffer(RenderType.entitySolid(TEX_BONE));
        for (int side = -1; side <= 1; side += 2) {
            renderOneWing(pose, boneVc, null, packedLight, palette, state, flapAmp, side);
        }
        VertexConsumer vaneVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("wing_vane_" + palette.name(), TEX_VANE));
        for (int side = -1; side <= 1; side += 2) {
            renderOneWing(pose, null, vaneVc, packedLight, palette, state, flapAmp, side);
        }

        pose.popPose();
    }

    private void renderOneWing(PoseStack pose, VertexConsumer boneVc, VertexConsumer vaneVc,
                               int light, WingPalette palette, WingPoseState state, float flapAmp, int side) {
        // 三节次级延迟翼拍波（肩枢 -> 中折 -> 外主羽尖）
        float stroke0 = VfxEasings.wingStroke(state.flapPhase, 0.0F);
        float stroke1 = VfxEasings.wingStroke(state.flapPhase, 0.45F);
        float stroke2 = VfxEasings.wingStroke(state.flapPhase, 0.90F);

        float open = state.openness;
        float sweep = state.sweep;

        // 1. 肩关节（基节骨）
        pose.pushPose();
        pose.translate(side * 0.14F, 0.02F, 0.02F);
        float rootYaw = side * (Mth.lerp(open, 62.0F, 18.0F) + sweep * 26.0F + stroke0 * flapAmp);
        float rootRoll = side * (Mth.lerp(open, -38.0F, -10.0F) + stroke0 * flapAmp * 0.35F);
        pose.mulPose(Axis.YP.rotationDegrees(rootYaw));
        pose.mulPose(Axis.ZP.rotationDegrees(rootRoll));
        pose.mulPose(Axis.XP.rotationDegrees(8.0F + sweep * 14.0F));

        if (boneVc != null) {
            pose.pushPose();
            pose.translate(side * 0.22F, -0.04F, 0.0F);
            CuboidMeshEmitter.cube(pose.last(), boneVc, light, palette.strutArgb, 0.46F, 0.055F, 0.055F, normal, true);
            pose.popPose();
        }
        int innerAlpha = (int) (135 + open * 85);
        if (vaneVc != null) {
            emitWingVane(pose.last().pose(), vaneVc, side, 0.04F, -0.02F, 0.56F, 0.46F,
                    palette.r2, palette.g2, palette.b2, innerAlpha);
        }

        // 2. 中翼节（肘折关节：滞后 0.45 rad 产生柔性波浪拍打）
        pose.translate(side * 0.44F, -0.06F, 0.0F);
        float midYaw = side * (-Mth.lerp(open, 35.0F, 4.0F) + sweep * 16.0F + stroke1 * flapAmp * 0.55F);
        float midRoll = side * (Mth.lerp(open, 28.0F, 6.0F) + stroke1 * flapAmp * 0.28F);
        pose.mulPose(Axis.YP.rotationDegrees(midYaw));
        pose.mulPose(Axis.ZP.rotationDegrees(midRoll));

        if (boneVc != null) {
            pose.pushPose();
            pose.translate(side * 0.30F, -0.02F, 0.0F);
            CuboidMeshEmitter.cube(pose.last(), boneVc, light, palette.strutArgb, 0.62F, 0.045F, 0.045F, normal, true);
            pose.popPose();
        }
        int mainAlpha = (int) (165 + open * 80);
        if (vaneVc != null) {
            emitWingVane(pose.last().pose(), vaneVc, side, 0.02F, 0.0F, 0.78F, 0.56F,
                    palette.r1, palette.g1, palette.b1, mainAlpha);
        }

        // 3. 外翼飞羽尖（滞后 0.90 rad，尾羽鞭梢延迟余韵）
        pose.translate(side * 0.58F, -0.02F, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(side * (sweep * 14.0F + stroke2 * flapAmp * 0.65F)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * (8.0F + stroke2 * flapAmp * 0.30F)));
        if (vaneVc != null) {
            emitWingVane(pose.last().pose(), vaneVc, side, -0.04F, 0.02F, 0.72F * (0.65F + 0.35F * open), 0.40F,
                    palette.r1, palette.g1, palette.b1, (int) (mainAlpha * 0.92F));
        }

        pose.popPose();
    }

    private static void emitWingVane(Matrix4f m, VertexConsumer vc, int side,
                                     float startX, float startY, float length, float height,
                                     int r, int g, int b, int a) {
        float x0 = side * startX;
        float x1 = side * (startX + length);
        // 轻微 Z 弧度让羽面有 3D 立体纵深感
        float zTip = 0.08F;
        vtx(m, vc, x0, startY, 0.0F, 0.0F, 0.0F, r, g, b, a);
        vtx(m, vc, x1, startY - height * 0.14F, zTip, 1.0F, 0.0F, r, g, b, a);
        vtx(m, vc, x1, startY + height * 0.86F, zTip + 0.04F, 1.0F, 1.0F, r, g, b, a);
        vtx(m, vc, x0, startY + height, 0.02F, 0.0F, 1.0F, r, g, b, a);
    }

    private static void vtx(Matrix4f m, VertexConsumer vc, float x, float y, float z,
                            float u, float v, int r, int g, int b, int a) {
        vc.addVertex(m, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0.0F, 0.0F, 1.0F);
    }

    private static WingPalette detectWingPalette(AbstractClientPlayer player) {
        PlayerModificationData data = RemotePlayerModifications.view(player);
        if (data == null) return null;
        boolean hasArcane = false;
        boolean hasFlesh = false;
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) continue;
            ResourceLocation id = mod.getTemplateId();
            if (VOID_WINGS.equals(id)) return WingPalette.VOID;
            if (ARCANE_WINGS.equals(id)) hasArcane = true;
            if (FLESH_WINGS.equals(id)) hasFlesh = true;
        }
        if (hasArcane) return WingPalette.ARCANE;
        return hasFlesh ? WingPalette.FLESH : null;
    }
}
