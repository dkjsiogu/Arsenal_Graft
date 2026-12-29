package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.RemotePlayerModifications;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * 玩家第三人称身体改造 3D 轮廓层。
 *
 * <p>基于已激活改造的路线/部位/职责自动在玩家躯干、肩背与头部叠加像素对齐的 3D 体素改造部件
 * （机械重甲肩背、血肉骨脊脉络、头部感官目镜与铜触须、背部双推进器、奥术肩环），让玩家安装
 * 首件改造后即可在第三人称一眼看出“身体已被工程化改造”。</p>
 *
 * <p>严格按 RenderType 分批获取 {@link VertexConsumer} 并立即写完，避免 {@code BufferSource}
 * 交替切换触发 {@code Not building!} 异常。</p>
 */
public final class BodySilhouetteLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public enum SilhouetteCategory { MECHANICAL, FLESH, SENSOR, MOBILITY, ARCANE }

    private static final ResourceLocation MECH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_hull_dark.png");
    private static final ResourceLocation FLESH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/flesh_ossified_bone.png");
    private static final ResourceLocation MAGIC = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/magic_arcane_gold.png");

    private final Vector3f normalScratch = new Vector3f();

    public BodySilhouetteLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    public static Set<SilhouetteCategory> classify(InstalledModification mod) {
        EnumSet<SilhouetteCategory> categories = EnumSet.noneOf(SilhouetteCategory.class);
        if (mod == null || !mod.isActive()) return categories;
        String id = mod.getTemplateId().getPath().toLowerCase(Locale.ROOT);
        var template = mod.getTemplate();
        BodyRoute route = template == null ? BodyRoute.GENERAL : template.getBodyProfile().route();
        BodyOrganRole role = template == null ? BodyOrganRole.SUPPORT : template.getBodyProfile().role();
        SlotType slot = mod.getSlotType();
        if (slot == SlotType.HEAD || role == BodyOrganRole.SENSOR
                || id.contains("owl_eye") || id.contains("whisker") || id.contains("stethoscope")
                || id.contains("combat_intelligence") || id.contains("neural")) {
            categories.add(SilhouetteCategory.SENSOR);
        }
        if (route == BodyRoute.MECHANICAL || (slot == SlotType.HAND && (role == BodyOrganRole.ACTUATOR || id.contains("arm")))
                || id.contains("mountain_mover") || id.contains("bulwark") || id.contains("furnace")
                || id.contains("pulverizer") || id.contains("drill_spine")) {
            categories.add(SilhouetteCategory.MECHANICAL);
        }
        if (route == BodyRoute.FLESH || id.contains("muscl") || id.contains("blood_") || id.contains("bone_clutch")
                || id.contains("ossified") || id.contains("suture")) {
            categories.add(SilhouetteCategory.FLESH);
        }
        if (id.contains("inertial") || id.contains("antigravity") || id.contains("arcane_sprint")
                || id.contains("pendulum") || id.contains("propulsion")) {
            categories.add(SilhouetteCategory.MOBILITY);
        }
        if (route == BodyRoute.MAGIC || id.contains("arcane") || id.contains("gravity_weave")
                || id.contains("heaven_fall") || id.contains("aether_phase") || id.contains("conduit")) {
            categories.add(SilhouetteCategory.ARCANE);
        }
        return categories;
    }

    public static EnumSet<SilhouetteCategory> classify(Iterable<InstalledModification> modifications) {
        EnumSet<SilhouetteCategory> categories = EnumSet.noneOf(SilhouetteCategory.class);
        for (InstalledModification mod : modifications) categories.addAll(classify(mod));
        return categories;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || player.isSpectator()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) return;
        Set<SilhouetteCategory> categories = classify(RemotePlayerModifications.view(player).getAllModifications());
        if (categories.isEmpty()) return;

        // Pass 1: 暗钢机械体素（机械肩甲/背板 + 推进器共用 MECH 材质，单批绘制不交叉切换缓冲）
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)) {
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            VertexConsumer mechVc = buffers.getBuffer(RenderType.entitySolid(MECH));
            if (categories.contains(SilhouetteCategory.MECHANICAL)) {
                renderMechanical(pose, mechVc, packedLight);
            }
            if (categories.contains(SilhouetteCategory.MOBILITY)) {
                renderMobility(pose, mechVc, packedLight);
            }
            pose.popPose();
        }

        // Pass 2: 血肉骨脊与肌腱绑带（独立批次）
        if (categories.contains(SilhouetteCategory.FLESH)) {
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            VertexConsumer fleshVc = buffers.getBuffer(RenderType.entitySolid(FLESH));
            renderFlesh(pose, fleshVc, packedLight);
            pose.popPose();
        }

        // Pass 3: 奥术肩环与头部目镜/铜须（共用 MAGIC 暗金材质，单批完成）
        if (categories.contains(SilhouetteCategory.ARCANE) || categories.contains(SilhouetteCategory.SENSOR)) {
            VertexConsumer magicVc = buffers.getBuffer(RenderType.entitySolid(MAGIC));
            if (categories.contains(SilhouetteCategory.ARCANE)) {
                pose.pushPose();
                getParentModel().body.translateAndRotate(pose);
                renderArcane(pose, magicVc, packedLight, ageInTicks);
                pose.popPose();
            }
            if (categories.contains(SilhouetteCategory.SENSOR)) {
                pose.pushPose();
                getParentModel().head.translateAndRotate(pose);
                renderSensorSolid(pose, magicVc, packedLight);
                pose.popPose();
            }
        }

        // Pass 4: 所有自发光能量核心与光学镜片（统一走 lightning 批）
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        Matrix4f bodyMatrix = pose.last().pose();
        if (categories.contains(SilhouetteCategory.MECHANICAL)) {
            float pulse = 0.72F + 0.22F * Mth.sin(ageInTicks * 0.14F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, 0.0F, 4.8F / 16.0F, 3.05F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFFFFA844), pulse, 0.065F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, -5.6F / 16.0F, 1.2F / 16.0F, 0.0F,
                    EnergyVfxPrimitives.argb(0xFFD98A42), pulse * 0.85F, 0.045F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, 5.6F / 16.0F, 1.2F / 16.0F, 0.0F,
                    EnergyVfxPrimitives.argb(0xFFD98A42), pulse * 0.85F, 0.045F);
        }
        if (categories.contains(SilhouetteCategory.FLESH)) {
            float beat = 0.65F + 0.30F * Mth.sin(ageInTicks * 0.22F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, 0.0F, 4.6F / 16.0F, 2.95F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFFE2523C), beat, 0.055F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, 0.0F, 4.0F / 16.0F, -2.35F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFFFF684A), beat * 0.75F, 0.05F);
        }
        if (categories.contains(SilhouetteCategory.MOBILITY)) {
            float thrust = 0.75F + 0.20F * Mth.sin(ageInTicks * 0.35F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, -2.7F / 16.0F, 9.6F / 16.0F, 3.2F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFF5DE7FF), thrust, 0.065F);
            EnergyVfxPrimitives.spark(bodyMatrix, glow, 2.7F / 16.0F, 9.6F / 16.0F, 3.2F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFF5DE7FF), thrust, 0.065F);
        }
        if (categories.contains(SilhouetteCategory.ARCANE)) {
            float pulse = 0.68F + 0.24F * Mth.sin(ageInTicks * 0.14F);
            float ang = ageInTicks * 0.04F;
            float rad = 5.8F / 16.0F;
            for (int i = 0; i < 2; i++) {
                float a = ang + i * Mth.PI;
                EnergyVfxPrimitives.spark(bodyMatrix, glow,
                        Mth.cos(a) * rad, 3.0F / 16.0F, 2.8F / 16.0F + Mth.sin(a) * rad * 0.35F,
                        EnergyVfxPrimitives.argb(0xFFC29BFF), pulse, 0.055F);
            }
        }
        int activeSynergies = com.arsenalgraft.synergy.SynergyBehavior.activeSynergyIds(player).size();
        pose.popPose();

        // Pass 5: 跨路线器官共振（>=2 项）双肩浮空自发光 3D 菱形晶棱（白天/夜间、前后视角皆清晰可辨）
        if (activeSynergies >= 2) {
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            VertexConsumer crystalVc = buffers.getBuffer(
                    com.arsenalgraft.client.rift.RiftVfxRenderTypes.emissiveSolid(WorldVfxRenderer.TEX_FACET, true));
            int resColor = activeSynergies >= 4 ? 0xFFFFD86B : 0xFF5CE6F5;
            float bob = Mth.sin(ageInTicks * 0.12F) * (0.65F / 16.0F);
            float spin = ageInTicks * 3.2F;
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pose.translate((side * 6.8F) / 16.0F, (-1.0F) / 16.0F + side * bob, 2.6F / 16.0F);
                pose.mulPose(Axis.YP.rotationDegrees(spin * side));
                pose.mulPose(Axis.ZP.rotationDegrees(side * 18.0F));
                CuboidMeshEmitter.cube(pose.last(), crystalVc, 0x00F000F0, resColor,
                        1.7F / 16.0F, 3.0F / 16.0F, 1.7F / 16.0F, normalScratch, true);
                pose.popPose();
            }
            pose.popPose();
        }

        if (categories.contains(SilhouetteCategory.SENSOR)) {
            pose.pushPose();
            getParentModel().head.translateAndRotate(pose);
            Matrix4f headMatrix = pose.last().pose();
            float scan = 0.75F + 0.20F * Mth.sin(ageInTicks * 0.18F);
            EnergyVfxPrimitives.spark(headMatrix, glow, -1.8F / 16.0F, -4.3F / 16.0F, -4.72F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFF5CE6F5), scan, 0.042F);
            EnergyVfxPrimitives.spark(headMatrix, glow, 1.8F / 16.0F, -4.3F / 16.0F, -4.72F / 16.0F,
                    EnergyVfxPrimitives.argb(0xFF5CE6F5), scan, 0.042F);
            pose.popPose();
        }
    }

    /** 机械路线：背脊反应板 + 左右对称铜橙外骨骼重肩甲（PlayerModel body 坐标系：Y=0 肩颈，Y=+12 腰部，Z=+2 后背）。 */
    private void renderMechanical(PoseStack pose, VertexConsumer vc, int light) {
        // 上背主承力钢板与反应舱
        box(pose, vc, light, 0xFF343A40, 0.0F, 4.8F, 2.45F, 6.4F, 7.6F, 0.9F);
        box(pose, vc, light, 0xFF4C555E, 0.0F, 0.7F, 2.7F, 3.4F, 1.4F, 1.0F);
        box(pose, vc, light, 0xFF4C555E, 0.0F, 8.8F, 2.6F, 3.2F, 1.8F, 1.1F);
        // 左右对称锻钢重肩甲 + 暖铜橙装甲箍
        box(pose, vc, light, 0xFF394148, -5.3F, 1.3F, 0.0F, 2.8F, 2.8F, 4.8F);
        box(pose, vc, light, 0xFF394148, 5.3F, 1.3F, 0.0F, 2.8F, 2.8F, 4.8F);
        box(pose, vc, light, 0xFFD98A42, -5.65F, 1.2F, 0.0F, 2.3F, 1.1F, 5.1F);
        box(pose, vc, light, 0xFFD98A42, 5.65F, 1.2F, 0.0F, 2.3F, 1.1F, 5.1F);
    }

    /** 血肉路线：背部骨化棘突与三对肋骨脊 + 胸前暗红肌腱束带。 */
    private void renderFlesh(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFFE4D4B8, 0.0F, 5.2F, 2.35F, 1.8F, 8.6F, 0.85F);
        box(pose, vc, light, 0xFFD6C3A1, -2.5F, 2.0F, 2.4F, 2.8F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, 2.5F, 2.0F, 2.4F, 2.8F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, -2.2F, 4.6F, 2.4F, 2.4F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, 2.2F, 4.6F, 2.4F, 2.4F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, -1.8F, 7.2F, 2.4F, 1.8F, 0.9F, 0.75F);
        box(pose, vc, light, 0xFFD6C3A1, 1.8F, 7.2F, 2.4F, 1.8F, 0.9F, 0.75F);
        // 胸前暗红肌腱绑带（正面第三人称同样直观可见）
        box(pose, vc, light, 0xFF8E2428, -3.1F, 2.6F, -2.18F, 1.4F, 4.6F, 0.4F);
        box(pose, vc, light, 0xFF8E2428, 3.1F, 2.6F, -2.18F, 1.4F, 4.6F, 0.4F);
    }

    /** 机动/飞行路线：下背对称双推进舱 + 铜色进气箍（避开上方机械臂背板与光翼锚点）。 */
    private void renderMobility(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFF323E46, -2.7F, 7.4F, 3.1F, 2.2F, 3.8F, 1.8F);
        box(pose, vc, light, 0xFF323E46, 2.7F, 7.4F, 3.1F, 2.2F, 3.8F, 1.8F);
        box(pose, vc, light, 0xFFD98A42, -2.7F, 5.6F, 3.1F, 2.4F, 0.8F, 2.0F);
        box(pose, vc, light, 0xFFD98A42, 2.7F, 5.6F, 3.1F, 2.4F, 0.8F, 2.0F);
    }

    /** 奥术路线：倾斜悬浮的暗金四节点肩背符文环。 */
    private void renderArcane(PoseStack pose, VertexConsumer vc, int light, float age) {
        pose.pushPose();
        pose.translate(0.0F, 3.0F / 16.0F, 2.8F / 16.0F);
        pose.mulPose(Axis.XP.rotation(0.28F));
        pose.mulPose(Axis.YP.rotation(age * 0.04F));
        box(pose, vc, light, 0xFFD4B254, -5.8F, 0.0F, 0.0F, 1.4F, 1.4F, 0.7F);
        box(pose, vc, light, 0xFFD4B254, 5.8F, 0.0F, 0.0F, 1.4F, 1.4F, 0.7F);
        box(pose, vc, light, 0xFF7A56B8, 0.0F, 0.0F, -5.8F, 1.1F, 1.1F, 0.7F);
        box(pose, vc, light, 0xFF7A56B8, 0.0F, 0.0F, 5.8F, 1.1F, 1.1F, 0.7F);
        pose.popPose();
    }

    /** 感官路线：贴合双眼位置（head Y=-4.3px, Z=-4.25px）的光学护目镜 + 太阳穴对称铜质感应须。 */
    private void renderSensorSolid(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFF202E38, 0.0F, -4.3F, -4.25F, 8.4F, 1.9F, 0.7F);
        box(pose, vc, light, 0xFFD98A42, -4.45F, -5.2F, -1.6F, 0.55F, 0.55F, 4.6F);
        box(pose, vc, light, 0xFFD98A42, 4.45F, -5.2F, -1.6F, 0.55F, 0.55F, 4.6F);
    }

    private void box(PoseStack pose, VertexConsumer vc, int light, int color,
                     float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        CuboidMeshEmitter.cube(pose.last(), vc, light, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, normalScratch);
        pose.popPose();
    }
}
