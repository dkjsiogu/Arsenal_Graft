package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArrowGripClient;
import com.arsenalgraft.client.renderer.BodySilhouetteLayer.SignatureGraft;
import com.arsenalgraft.client.renderer.BodySilhouetteLayer.SilhouetteCategory;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import org.joml.Vector3f;

import java.util.Set;

/**
 * 第一人称活体改造前臂外显渲染器（机械伸缩活塞、电弧线圈电容条、血肉搏动脉络与奥术旋转符环）。
 *
 * <p>全部使用正方 32×32 高清材质与满亮自发光晶面，随挥拳、接箭与血量实时律动，让第一人称
 * 空手视角拥有鲜明而克制的“换躯”临场感。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class FirstPersonGraftSleeveRenderer {
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    private FirstPersonGraftSleeveRenderer() {}

    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        if (player == null || player.isInvisible() || player.isSpectator()) {
            return;
        }
        var mods = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        Set<SilhouetteCategory> categories = BodySilhouetteLayer.classify(mods);
        Set<SignatureGraft> signatures = BodySilhouetteLayer.classifySignatures(mods);
        if (categories.isEmpty() && signatures.isEmpty()) {
            return;
        }

        boolean right = event.getArm() == HumanoidArm.RIGHT;
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        float pivotX = right ? -5.0F : 5.0F;
        float pivotY = slim ? 2.5F : 2.0F;
        float armCenterX = right ? (slim ? -0.5F : -1.0F) : (slim ? 0.5F : 1.0F);
        float armW = slim ? 3.0F : 4.0F;
        float outerSign = right ? -1.0F : 1.0F;

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        float age = player.tickCount;
        boolean gripping = ArrowGripClient.isReaching(player) || ArrowGripClient.isHoldingArrow(player);
        float recoil = ArrowGripClient.throwRecoilProgress(player, 0.0F);
        float hpRatio = player.getMaxHealth() > 0 ? Mth.clamp(player.getHealth() / player.getMaxHealth(), 0.0F, 1.0F) : 1.0F;
        float pistonSlide = (gripping ? 0.85F : 0.0F) + (player.swinging ? Mth.sin(player.attackAnim * Mth.PI) * 1.1F : 0.0F);

        pose.pushPose();
        if (gripping) {
            float hum = 0.004F * Mth.sin(age * 0.45F);
            pose.translate(outerSign * -0.024F, -0.032F + hum, -0.065F);
        } else if (recoil > 0.001F) {
            pose.translate(0.0F, 0.025F * recoil, 0.055F * recoil);
        }
        pose.translate(pivotX / 16.0F, pivotY / 16.0F, 0.0F);

        // Pass 1: 暗钢前臂护袖
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MECH));
            box(pose, vc, light, 0xFF333B42, armCenterX, 5.2F, 0.0F, armW + 0.65F, 5.2F, 4.65F);
            box(pose, vc, light, 0xFF424B54, armCenterX, 8.9F, -2.15F, armW + 0.35F, 1.6F, 0.65F);
        }

        // Pass 2: 暖铜双箍圈与可伸缩液压活塞连杆
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                || signatures.contains(SignatureGraft.TESLA_COILS)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_COPPER));
            box(pose, vc, light, 0xFFE39A4A, armCenterX, 7.6F, 0.0F, armW + 0.95F, 1.35F, 4.95F);
            box(pose, vc, light, 0xFFC47832, armCenterX, 2.7F, 0.0F, armW + 0.85F, 1.15F, 4.85F);
            // 随挥拳/接箭实打实前推的外侧液压活塞杆
            box(pose, vc, light, 0xFFD9954A, armCenterX + outerSign * (armW * 0.5F + 0.45F),
                    5.6F + pistonSlide, -0.3F, 0.70F, 6.2F, 1.05F);
        }

        // Pass 3: 血肉骨脊与肌腱束带
        if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_FLESH));
            box(pose, vc, light, 0xFFE4D4B8, armCenterX + outerSign * (armW * 0.5F + 0.25F), 5.8F, 0.0F, 0.85F, 5.8F, 1.7F);
            box(pose, vc, light, 0xFF8E2428, armCenterX, 6.5F, 0.0F, armW + 0.55F, 1.1F, 4.55F);
            box(pose, vc, light, 0xFF8E2428, armCenterX, 4.1F, 0.0F, armW + 0.55F, 1.0F, 4.55F);
        }

        // Pass 4: 奥术暗金浮空旋腕环
        if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ECHO_HALO)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MAGIC));
            pose.pushPose();
            pose.translate(armCenterX / 16.0F, 7.0F / 16.0F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(age * 2.4F * (right ? 1.0F : -1.0F)));
            CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFD4B254,
                    (armW + 1.1F) / 16.0F, 0.9F / 16.0F, 5.1F / 16.0F, NORMAL_SCRATCH);
            pose.popPose();
        }

        // Pass 5: 立体满亮自发光导轨/电容条/血脉/静滞条（白天同样清晰醒目）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(BodySilhouetteLayer.TEX_EMISSIVE, true));
        if (categories.contains(SilhouetteCategory.MECHANICAL) || gripping) {
            int col = gripping ? 0xFF5CE6F5 : 0xFFFFB248;
            glowBox(pose, glow, col, armCenterX, 7.6F, -2.55F, 1.5F, 0.75F, 0.40F);
        }
        if (signatures.contains(SignatureGraft.TESLA_COILS)) {
            float arc = 0.85F + 0.25F * Math.abs(Mth.sin(age * 0.40F));
            glowBox(pose, glow, 0xFF66F0FF,
                    armCenterX + outerSign * (armW * 0.5F + 0.58F), 5.4F, -0.3F, 0.45F * arc, 3.8F, 0.55F * arc);
        }
        if (signatures.contains(SignatureGraft.PLEURA_RIBSHIELD)) {
            glowBox(pose, glow, 0xFF5CE89A, armCenterX, 8.9F, -2.45F, armW * 0.65F, 0.55F, 0.35F);
        }
        if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)) {
            float rate = hpRatio < 0.60F ? 0.36F : 0.18F;
            float beat = 0.85F + 0.25F * Math.max(0.0F, Mth.sin(age * rate));
            glowBox(pose, glow, 0xFFFF4858, armCenterX, 5.3F, -2.42F, 0.75F * beat, 2.4F, 0.35F);
        }
        if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ECHO_HALO)) {
            glowBox(pose, glow, 0xFFD2A8FF, armCenterX, 6.2F, -2.52F, 1.25F, 0.65F, 0.35F);
        }

        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, int light, int color,
                            float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        CuboidMeshEmitter.cube(pose.last(), vc, light, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, NORMAL_SCRATCH);
        pose.popPose();
    }

    private static void glowBox(PoseStack pose, VertexConsumer vc, int color,
                                float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, NORMAL_SCRATCH, true);
        pose.popPose();
    }
}
