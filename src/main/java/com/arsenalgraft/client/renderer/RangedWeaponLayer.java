package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.RangedWeaponClient;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** 共用玩家真实姿态的折叠炮臂与三联肩舱，两种视角使用同一模型。 */
public final class RangedWeaponLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ResourceLocation TEXTURE = ResourceLocation.parse("arsenalgraft:textures/entity/armament.png");
    private final boolean firstPerson;
    private final Vector3f normal = new Vector3f();

    public RangedWeaponLayer(PlayerRenderer renderer) { this(renderer, false); }
    public RangedWeaponLayer(PlayerRenderer renderer, boolean firstPerson) { super(renderer); this.firstPerson = firstPerson; }

    @Override public void render(PoseStack pose, MultiBufferSource buffer, int light, AbstractClientPlayer player,
                                 float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
        if (player.isInvisible() || player.isSpectator()) return;
        if (!firstPerson && player == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson()) return;
        for (var kind : RangedWeaponComponent.Kind.values()) {
            var frame = RangedWeaponClient.frame(player, kind);
            if (frame == null) continue;
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            boolean laser = kind == RangedWeaponComponent.Kind.LASER;
            box(pose, buffer, light, 0xFF39434C, laser ? -0.26f : 0.27f, 0.18f,
                    laser ? 0.16f : 0.33f, 0.18f, 0.40f, laser ? 0.22f : 0.56f);
            pose.mulPose(Axis.YP.rotation(getParentModel().head.yRot));
            pose.translate(laser ? -0.58 : 0.55, laser ? 0.16 : -0.22, laser ? 0 : 0.45);
            pose.mulPose(Axis.XP.rotation(getParentModel().head.xRot));
            if (laser) cannon(pose, buffer, light, frame.packet().charge());
            else pod(pose, buffer, light, frame.packet().state() == RangedWeaponComponent.State.CHARGING);
            pose.popPose();
        }
    }

    private void cannon(PoseStack pose, MultiBufferSource buffer, int light, float charge) {
        box(pose, buffer, light, 0xFF747E83, 0.11f, 0.06f, 0.14f, 0.34f, 0.10f, 0.14f);
        box(pose, buffer, light, 0xFF1D2A35, 0, 0, -0.12f, 0.24f, 0.26f, 0.46f);
        box(pose, buffer, light, 0xFF9DA8AF, 0, 0, -0.41f, 0.17f, 0.18f, 0.34f);
        for (int i = 0; i < 3; i++) {
            box(pose, buffer, light, 0xFFBD925C, 0, 0, -0.28f - i * 0.12f, 0.23f, 0.23f, 0.035f);
            box(pose, buffer, light, 0xFF475E6B, 0, 0.16f, -0.10f - i * 0.10f, 0.27f, 0.035f, 0.045f);
        }
        box(pose, buffer, light, 0xFF15202A, 0, 0, -0.6f, 0.26f, 0.26f, 0.10f);
        box(pose, buffer, charge > 0 ? 0xF000F0 : light, 0xFF72DEEA, 0, 0, -0.655f, 0.13f, 0.13f, 0.016f);
        box(pose, buffer, 0xF000F0, charge > 0 ? 0xFFBCECF4 : 0xFF205964, -0.125f, -0.04f, -0.12f, 0.016f, 0.05f, 0.21f);
    }

    private void pod(PoseStack pose, MultiBufferSource buffer, int light, boolean charging) {
        box(pose, buffer, light, 0xFF646C70, -0.12f, 0.26f, 0.14f, 0.32f, 0.14f, 0.15f);
        box(pose, buffer, light, 0xFF25323C, 0, 0, -0.2f, 0.39f, 0.4f, 0.65f);
        for (int i = 0; i < 3; i++) {
            float y = -0.13f + i * 0.13f;
            box(pose, buffer, light, 0xFF121C25, 0, y, -0.54f, 0.27f, 0.11f, 0.05f);
            box(pose, buffer, light, 0xFFD7D9C8, 0, y, -0.57f, 0.16f, 0.075f, 0.075f);
            box(pose, buffer, 0xF000F0, 0xFFEB674E, 0, y, -0.613f, 0.055f, 0.05f, 0.02f);
        }
        pose.pushPose();
        pose.translate(0.2, -0.21, -0.13);
        pose.mulPose(Axis.ZP.rotationDegrees(charging ? -65 : -18));
        box(pose, buffer, light, 0xFFAF8758, -0.2f, 0, 0, 0.45f, 0.035f, 0.72f);
        pose.popPose();
    }

    private void box(PoseStack pose, MultiBufferSource buffer, int light, int color,
                     float x, float y, float z, float sx, float sy, float sz) {
        pose.pushPose(); pose.translate(x, y, z);
        if (firstPerson) {
            var matrix = pose.last().pose();
            float opacity = FirstPersonArmBuffer.weaponVisibility(matrix.m30(), matrix.m31(), matrix.m32());
            color = (color & 0x00FFFFFF) | (Math.round((color >>> 24) * opacity) << 24);
        }
        if ((color >>> 24) >= 25) {
            CuboidMeshEmitter.cube(pose.last(), buffer.getBuffer(RenderType.entitySolid(TEXTURE)), light, color, sx, sy, sz, normal, true);
        }
        pose.popPose();
    }
}
