package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArrowGripClient;
import com.arsenalgraft.client.renderer.BodySilhouetteLayer.SilhouetteCategory;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Set;

/**
 * 第一人称手臂改造外骨骼/骨甲/符文护腕渲染器。
 *
 * <p>在玩家未持械（空手、强化臂准备接箭等）观察第一人称手臂时，于原版手臂模型空间之上叠加
 * 像素级贴合的 3D 工程护甲套袖与能量导轨：机械路线为锻钢铜橙液压护腕、血肉路线为骨化肌腱护臂、
 * 奥术路线为暗金紫辉符文环，让玩家装上首件改造后在第一人称立刻感受到“身体已被改造”。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class FirstPersonGraftSleeveRenderer {

    private static final ResourceLocation MECH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_hull_dark.png");
    private static final ResourceLocation FLESH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/flesh_ossified_bone.png");
    private static final ResourceLocation MAGIC = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/magic_arcane_gold.png");

    private static final Vector3f NORMAL_SCRATCH = new Vector3f();

    private FirstPersonGraftSleeveRenderer() {}

    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        if (player == null || player.isInvisible() || player.isSpectator()) {
            return;
        }
        Set<SilhouetteCategory> categories = BodySilhouetteLayer.classify(
                player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications());
        if (categories.isEmpty()) {
            return;
        }

        boolean right = event.getArm() == HumanoidArm.RIGHT;
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        // 对齐 HumanoidModel.rightArm / leftArm 局部基准（rightArm 枢轴 (-5, 2/2.5, 0)，盒子中心 X=-1/-0.5）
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

        pose.pushPose();
        if (gripping) {
            // 接箭待命或持箭时护腕略微前伸微震，给第一人称明确的力场接管反馈
            float hum = 0.004F * Mth.sin(age * 0.45F);
            pose.translate(outerSign * -0.024F, -0.032F + hum, -0.065F);
        } else if (recoil > 0.001F) {
            pose.translate(0.0F, 0.025F * recoil, 0.055F * recoil);
        }
        pose.translate(pivotX / 16.0F, pivotY / 16.0F, 0.0F);

        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(MECH));
            // 暗钢前臂外骨骼护袖（覆盖前臂中下段，留出指节层次）
            box(pose, vc, light, 0xFF333B42, armCenterX, 5.2F, 0.0F, armW + 0.65F, 5.2F, 4.65F);
            // 暖铜橙液压箍圈（腕部与肘部双环）
            box(pose, vc, light, 0xFFD98A42, armCenterX, 7.6F, 0.0F, armW + 0.95F, 1.35F, 4.95F);
            box(pose, vc, light, 0xFFB86B2E, armCenterX, 2.7F, 0.0F, armW + 0.85F, 1.15F, 4.85F);
            // 外侧液压活塞连杆与指背夹持护板
            box(pose, vc, light, 0xFF5A646E, armCenterX + outerSign * (armW * 0.5F + 0.45F), 5.6F, -0.3F, 0.65F, 6.2F, 1.1F);
            box(pose, vc, light, 0xFF424B54, armCenterX, 8.9F, -2.15F, armW + 0.35F, 1.6F, 0.65F);
        }

        if (categories.contains(SilhouetteCategory.FLESH)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(FLESH));
            // 骨化腕脊 + 暗红肌腱缠带
            box(pose, vc, light, 0xFFE4D4B8, armCenterX + outerSign * (armW * 0.5F + 0.25F), 5.8F, 0.0F, 0.85F, 5.8F, 1.7F);
            box(pose, vc, light, 0xFF8E2428, armCenterX, 6.5F, 0.0F, armW + 0.55F, 1.1F, 4.55F);
            box(pose, vc, light, 0xFF8E2428, armCenterX, 4.1F, 0.0F, armW + 0.55F, 1.0F, 4.55F);
        }

        if (categories.contains(SilhouetteCategory.ARCANE)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(MAGIC));
            // 暗金奥术护腕环
            box(pose, vc, light, 0xFFD4B254, armCenterX, 7.0F, 0.0F, armW + 0.9F, 1.0F, 4.9F);
            box(pose, vc, light, 0xFF6B4AA8, armCenterX, 5.4F, 0.0F, armW + 0.75F, 0.8F, 4.75F);
        }

        // 统一发光能量节点（机械接箭态转为高亮青铜脉冲）
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        Matrix4f matrix = pose.last().pose();
        if (categories.contains(SilhouetteCategory.MECHANICAL) || gripping) {
            float pulse = gripping ? 0.95F : (0.65F + 0.25F * Mth.sin(age * 0.16F));
            int glowColor = gripping ? 0xFF5CE6F5 : 0xFFFFA844;
            EnergyVfxPrimitives.spark(matrix, glow,
                    armCenterX / 16.0F, 7.6F / 16.0F, -2.55F / 16.0F,
                    EnergyVfxPrimitives.argb(glowColor), pulse, gripping ? 0.06F : 0.042F);
            EnergyVfxPrimitives.spark(matrix, glow,
                    (armCenterX + outerSign * (armW * 0.5F + 0.55F)) / 16.0F, 5.6F / 16.0F, -0.3F / 16.0F,
                    EnergyVfxPrimitives.argb(glowColor), pulse * 0.85F, 0.036F);
        } else if (categories.contains(SilhouetteCategory.ARCANE)) {
            float pulse = 0.70F + 0.22F * Mth.sin(age * 0.14F);
            EnergyVfxPrimitives.spark(matrix, glow,
                    armCenterX / 16.0F, 6.2F / 16.0F, -2.55F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFFC29BFF), pulse, 0.045F);
        } else if (categories.contains(SilhouetteCategory.FLESH)) {
            float beat = 0.65F + 0.28F * Mth.sin(age * 0.22F);
            EnergyVfxPrimitives.spark(matrix, glow,
                    armCenterX / 16.0F, 6.5F / 16.0F, -2.45F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFFFF684A), beat, 0.042F);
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
}
