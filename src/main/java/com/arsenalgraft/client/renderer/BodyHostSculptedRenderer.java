package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 三大宿体生物的立体雕塑多关节渲染器（完全脱离扁平史蒂夫方盒！）。
 *
 * <p>坐标系约定：Y=0 为脚底地面，+Y 向上，+Z 为实体正前方，-X 为实体右侧，+X 为实体左侧。
 * 所有材质严格限定为正方 32×32 高清像素贴图与自发光晶面，并按 RenderType 严格分 Pass 提交。</p>
 */
public final class BodyHostSculptedRenderer {
    private static final ResourceLocation MECH_HULL = texture("textures/rift_core/monuments/mech_hull_dark.png");
    private static final ResourceLocation MECH_CAST = texture("textures/rift_core/monuments/mech_cast_iron.png");
    private static final ResourceLocation MECH_RIB = texture("textures/rift_core/monuments/mech_steel_rib.png");
    private static final ResourceLocation COPPER_CLAMP = texture("textures/rift_core/monuments/flesh_copper_clamp.png");
    private static final ResourceLocation OSSIFIED_BONE = texture("textures/rift_core/monuments/flesh_ossified_bone.png");
    private static final ResourceLocation MAGIC_OBSIDIAN = texture("textures/rift_core/monuments/magic_obsidian_stone.png");
    private static final ResourceLocation MAGIC_GOLD = texture("textures/rift_core/monuments/magic_arcane_gold.png");
    private static final ResourceLocation TEX_FACET = texture("textures/rift_core/glowing_facet.png");

    private static final int FULL_BRIGHT = 0x00F000F0;
    private final BodyHostEntity entity;
    private final int light;
    private final float age;
    private final float limbSwing;
    private final float limbSwingAmount;
    private final float headYaw;
    private final float headPitch;
    private final float hurtFlash;
    private final Vector3f normal = new Vector3f();

    private BodyHostSculptedRenderer(BodyHostEntity entity, int light, float age, float limbSwing,
                                     float limbSwingAmount, float headYaw, float headPitch, float hurtFlash) {
        this.entity = entity;
        this.light = light;
        this.age = age;
        this.limbSwing = limbSwing;
        this.limbSwingAmount = Mth.clamp(limbSwingAmount, 0.0F, 1.0F);
        this.headYaw = headYaw;
        this.headPitch = headPitch;
        this.hurtFlash = Mth.clamp(hurtFlash, 0.0F, 1.0F);
    }

    public static void render(BodyHostEntity entity, PoseStack pose, MultiBufferSource buffers, int packedLight,
                              float partialTick, float age, float limbSwing, float limbSwingAmount,
                              float headYaw, float headPitch, float hurtFlash) {
        BodyHostSculptedRenderer sculpt = new BodyHostSculptedRenderer(entity, packedLight, age, limbSwing,
                limbSwingAmount, headYaw, headPitch, hurtFlash);
        switch (entity.bodyHostSpec().hostType()) {
            case MECHANICAL_AUTOMATON -> sculpt.mechanical(pose, buffers);
            case FLESH_GOLEM, PLAYER_BODY -> sculpt.flesh(pose, buffers);
            case MAGIC_GOLEM -> sculpt.magic(pose, buffers);
        }
    }

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", path);
    }

    private float action(BodyHostEntity.AnimState wanted, float duration) {
        return entity.animState() == wanted
                ? Mth.clamp(entity.animAge(age - entity.tickCount) / duration, 0.0F, 1.0F) : 0.0F;
    }

    private float stagePulse() {
        return switch (entity.healthStage()) {
            case NORMAL -> 1.0F;
            case ENRAGED -> 1.28F;
            case DESPERATE -> 1.55F;
        };
    }

    private int tint(int color) {
        if (hurtFlash <= 0.001F) return color;
        int r = Mth.clamp(Math.round(Mth.lerp(hurtFlash, (color >> 16) & 0xFF, 255.0F)), 0, 255);
        int g = Mth.clamp(Math.round(Mth.lerp(hurtFlash, (color >> 8) & 0xFF, 86.0F)), 0, 255);
        int b = Mth.clamp(Math.round(Mth.lerp(hurtFlash, color & 0xFF, 76.0F)), 0, 255);
        return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    // ==================== 1. 重型液压工程机兵 (MECHANICAL_AUTOMATON) ====================

    private void mechanical(PoseStack pose, MultiBufferSource buffers) {
        // 使用中亮铸铁/钢肋贴图配近白顶点色，完整展现 32×32 像素金属拉丝与铆钉细节（杜绝二次乘暗变黑！）
        VertexConsumer hull = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        mechanicalHull(pose, hull);
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_RIB));
        mechanicalCast(pose, cast);
        VertexConsumer rib = buffers.getBuffer(RenderType.entitySolid(MECH_HULL));
        mechanicalRib(pose, rib);
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        mechanicalCopper(pose, copper);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        mechanicalGlow(pose, glow);
    }

    private void mechanicalRoot(PoseStack pose) {
        float walkBob = Math.abs(Mth.sin(limbSwing * 0.72F)) * 0.04F * limbSwingAmount;
        float sway = Mth.sin(limbSwing * 0.36F) * 3.5F * limbSwingAmount;
        float slam = action(BodyHostEntity.AnimState.SLAM, 7.0F);
        pose.translate(0.0F, walkBob - 0.16F * slam, 0.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(sway));
    }

    private void mechanicalTorsoPivot(PoseStack pose) {
        float windup = action(BodyHostEntity.AnimState.WINDUP, 10.0F);
        float slam = action(BodyHostEntity.AnimState.SLAM, 7.0F);
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        pose.translate(0.0F, 0.96F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(-14.0F * windup + 12.0F * slam));
        pose.mulPose(Axis.YP.rotationDegrees(18.0F * Mth.sin(strike * Mth.PI)));
    }

    private float mechArmPitch(float side) {
        float walk = Mth.sin(limbSwing * 0.72F + (side < 0 ? Mth.PI : 0.0F)) * 22.0F * limbSwingAmount;
        float windup = action(BodyHostEntity.AnimState.WINDUP, 10.0F);
        float slam = action(BodyHostEntity.AnimState.SLAM, 7.0F);
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        // 绕 X 轴负旋将双臂向前高举过头顶，正旋向后；砸地时前压至 -42°
        float pitch = walk + Mth.lerp(windup, 0.0F, -155.0F) + Mth.lerp(slam, 0.0F, -48.0F);
        if (side < 0.0F) pitch += -78.0F * Mth.sin(strike * Mth.PI); // 右打桩拳猛击
        return pitch;
    }

    private void mechanicalHull(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        mechanicalRoot(pose);
        mechanicalLegParts(pose, vc, -1.0F, 0);
        mechanicalLegParts(pose, vc, 1.0F, 0);

        pose.pushPose();
        mechanicalTorsoPivot(pose);
        // 宽阔梯形装甲胸腔 + 背部反应舱（近白着色直出铸铁原色细节）
        box(pose, vc, 0xFFE2ECF4, 0.0F, 0.42F, 0.0F, 0.90F, 0.72F, 0.54F);
        box(pose, vc, 0xFFC6D4E0, 0.0F, 0.74F, -0.04F, 0.74F, 0.28F, 0.48F);
        box(pose, vc, 0xFFCFDCE8, 0.0F, 0.46F, -0.34F, 0.62F, 0.56F, 0.24F);
        mechanicalArmParts(pose, vc, -1.0F, 0);
        mechanicalArmParts(pose, vc, 1.0F, 0);
        // 宽幅单目传感器炮塔头
        pose.pushPose();
        pose.translate(0.0F, 1.06F, 0.04F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw + Mth.sin(age * 0.04F) * 7.0F));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        box(pose, vc, 0xFFD8E4EE, 0.0F, 0.0F, 0.0F, 0.58F, 0.34F, 0.46F);
        box(pose, vc, 0xFFAEBCCA, 0.0F, -0.18F, 0.02F, 0.36F, 0.14F, 0.36F);
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    private void mechanicalCast(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        mechanicalRoot(pose);
        mechanicalLegParts(pose, vc, -1.0F, 1);
        mechanicalLegParts(pose, vc, 1.0F, 1);

        pose.pushPose();
        mechanicalTorsoPivot(pose);
        // 胸前铆钉装甲板与腰带（亮钛钢肋原色高亮分缝）
        box(pose, vc, 0xFFF2F7FC, 0.0F, 0.26F, 0.285F, 0.72F, 0.14F, 0.08F);
        box(pose, vc, 0xFFFFFFFF, 0.0F, 0.62F, 0.285F, 0.78F, 0.14F, 0.08F);
        box(pose, vc, 0xFFE2ECF4, -0.43F, 0.44F, 0.0F, 0.12F, 0.50F, 0.58F);
        box(pose, vc, 0xFFE2ECF4, 0.43F, 0.44F, 0.0F, 0.12F, 0.50F, 0.58F);
        mechanicalArmParts(pose, vc, -1.0F, 1);
        mechanicalArmParts(pose, vc, 1.0F, 1);
        pose.popPose();
        pose.popPose();
    }

    private void mechanicalRib(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        mechanicalRoot(pose);
        pose.pushPose();
        mechanicalTorsoPivot(pose);
        for (int i = 0; i < 3; i++) {
            box(pose, vc, 0xFFE8F0F8, 0.0F, 0.14F + i * 0.18F, 0.30F, 0.56F - i * 0.06F, 0.055F, 0.06F);
        }
        // 背部旋转飞轮散热片
        pose.pushPose();
        pose.translate(0.0F, 0.46F, -0.48F);
        pose.mulPose(Axis.ZP.rotationDegrees(age * 4.5F * stagePulse()));
        box(pose, vc, 0xFFFFFFFF, 0.0F, 0.0F, 0.0F, 0.46F, 0.10F, 0.065F);
        box(pose, vc, 0xFFFFFFFF, 0.0F, 0.0F, 0.0F, 0.10F, 0.46F, 0.065F);
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    private void mechanicalCopper(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        mechanicalRoot(pose);
        mechanicalLegParts(pose, vc, -1.0F, 2);
        mechanicalLegParts(pose, vc, 1.0F, 2);

        pose.pushPose();
        mechanicalTorsoPivot(pose);
        // 背部双竖直暖铜排汽烟囱（近白直出精铜原色）
        float ventBob = Mth.sin(age * 0.14F * stagePulse()) * 0.025F;
        box(pose, vc, 0xFFFFE6C8, -0.30F, 0.86F + ventBob, -0.34F, 0.13F, 0.56F, 0.13F);
        box(pose, vc, 0xFFFFE6C8, 0.30F, 0.86F - ventBob, -0.34F, 0.13F, 0.56F, 0.13F);
        mechanicalArmParts(pose, vc, -1.0F, 2);
        mechanicalArmParts(pose, vc, 1.0F, 2);
        // 头部双倾斜铜天线
        pose.pushPose();
        pose.translate(0.0F, 1.06F, 0.04F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw + Mth.sin(age * 0.04F) * 7.0F));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        box(pose, vc, 0xFFFFF0D8, -0.32F, 0.20F, -0.04F, 0.045F, 0.34F, 0.045F, 0.0F, 0.0F, 18.0F);
        box(pose, vc, 0xFFFFF0D8, 0.32F, 0.20F, -0.04F, 0.045F, 0.34F, 0.045F, 0.0F, 0.0F, -18.0F);
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    private void mechanicalLegParts(PoseStack pose, VertexConsumer vc, float side, int pass) {
        float stride = Mth.sin(limbSwing * 0.72F + (side < 0 ? 0.0F : Mth.PI)) * 22.0F * limbSwingAmount;
        float squat = action(BodyHostEntity.AnimState.SLAM, 7.0F) * 16.0F;
        pose.pushPose();
        pose.translate(side * 0.27F, 0.96F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(stride - squat));
        if (pass == 0) {
            box(pose, vc, 0xFFD8E4EE, 0.0F, -0.22F, 0.0F, 0.32F, 0.44F, 0.34F);
        } else if (pass == 2) {
            box(pose, vc, 0xFFFFEAD0, side * 0.18F, -0.22F, -0.04F, 0.075F, 0.42F, 0.09F);
        }
        pose.translate(0.0F, -0.44F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(Math.max(0.0F, -stride * 0.65F) + squat * 1.4F));
        if (pass == 0) {
            box(pose, vc, 0xFFC4D2DE, 0.0F, -0.20F, 0.0F, 0.34F, 0.40F, 0.36F);
        } else if (pass == 1) {
            // 随膝盖与小腿同步运动的铸铁护膝与厚重机械足掌（脚底严丝合缝贴地 y=0！）
            box(pose, vc, 0xFFFFFFFF, 0.0F, 0.02F, 0.19F, 0.30F, 0.20F, 0.10F);
            box(pose, vc, 0xFFE6EEF6, 0.0F, -0.44F, 0.08F, 0.40F, 0.16F, 0.54F);
        }
        pose.popPose();
    }

    private void mechanicalArmParts(PoseStack pose, VertexConsumer vc, float side, int pass) {
        float pitch = mechArmPitch(side);
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        float pistonPush = side < 0.0F ? 0.20F * Mth.sin(strike * Mth.PI) : 0.0F;
        pose.pushPose();
        pose.translate(side * 0.62F, 0.62F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        if (pass == 0) {
            box(pose, vc, 0xFFD4E0EC, 0.0F, -0.22F, 0.0F, 0.26F, 0.44F, 0.28F);
            pose.translate(0.0F, -0.46F - pistonPush, 0.04F);
            // 右臂(side<0)：超大液压打桩拳套；左臂(side>0)：重甲护盾钳臂
            box(pose, vc, 0xFFC0CEDC, 0.0F, -0.22F, 0.0F,
                    side < 0.0F ? 0.38F : 0.30F, 0.46F, side < 0.0F ? 0.42F : 0.32F);
        } else if (pass == 1) {
            box(pose, vc, 0xFFFFFFFF, 0.0F, 0.06F, 0.0F, 0.42F, 0.22F, 0.46F);
            if (side > 0.0F) {
                box(pose, vc, 0xFFECF4FC, 0.18F, -0.64F, 0.12F, 0.10F, 0.48F, 0.36F);
            }
        } else if (pass == 2) {
            box(pose, vc, 0xFFFFEED6, side * 0.14F, 0.04F, 0.0F, 0.18F, 0.14F, 0.50F);
            box(pose, vc, 0xFFFFE2C0, side * 0.18F, -0.36F - pistonPush * 0.6F, -0.02F, 0.08F, 0.44F, 0.09F);
            if (side < 0.0F) {
                box(pose, vc, 0xFFFFEED6, 0.0F, -0.66F - pistonPush, 0.06F, 0.42F, 0.14F, 0.46F);
            }
        }
        pose.popPose();
    }

    private void mechanicalGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        mechanicalRoot(pose);
        pose.pushPose();
        mechanicalTorsoPivot(pose);
        float windup = action(BodyHostEntity.AnimState.WINDUP, 10.0F);
        float pulse = 0.86F + 0.18F * Mth.sin(age * 0.18F * stagePulse()) + windup * 0.28F;
        // 胸口高温熔炉核心
        glowBox(pose, vc, windup > 0.3F ? 0xFFFFE082 : 0xFFFF8C2E, 0.0F, 0.44F, 0.30F,
                0.26F * pulse, 0.24F * pulse, 0.08F);
        // 头部单目横条扫描眼
        pose.pushPose();
        pose.translate(0.0F, 1.06F, 0.04F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw + Mth.sin(age * 0.04F) * 7.0F));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        glowBox(pose, vc, 0xFF5CE6F5, 0.0F, 0.02F, 0.245F, 0.40F, 0.08F, 0.04F);
        pose.popPose();
        // 右打桩拳发光指节灯
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        float pistonPush = 0.20F * Mth.sin(strike * Mth.PI);
        pose.pushPose();
        pose.translate(-0.62F, 0.62F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(mechArmPitch(-1.0F)));
        pose.translate(0.0F, -0.78F - pistonPush, 0.24F);
        glowBox(pose, vc, 0xFFFFA83A, 0.0F, 0.0F, 0.0F, 0.26F, 0.08F, 0.05F);
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    // ==================== 2. 畸变骨脊巨兽 (FLESH_GOLEM) ====================

    private void flesh(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer bone = buffers.getBuffer(RenderType.entitySolid(OSSIFIED_BONE));
        fleshBodyAndLimbs(pose, bone);
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        fleshCopper(pose, copper);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        fleshGlow(pose, glow);
    }

    private void fleshTorsoPivot(PoseStack pose) {
        float bob = Math.abs(Mth.sin(limbSwing * 0.60F)) * 0.035F * limbSwingAmount;
        float rush = action(BodyHostEntity.AnimState.RUSH, 12.0F);
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        // 腿部保持扎地，腰部向上天然前倾 22°（冲锋深俯冲至 38°！）
        pose.translate(0.0F, 0.86F + bob, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(22.0F + rush * 16.0F));
        pose.mulPose(Axis.YP.rotationDegrees(26.0F * Mth.sin(strike * Mth.PI)));
    }

    private float fleshArmPitch(float side) {
        float walk = Mth.sin(limbSwing * 0.65F + (side < 0 ? Mth.PI : 0.0F)) * 24.0F * limbSwingAmount;
        float rush = action(BodyHostEntity.AnimState.RUSH, 12.0F);
        float strike = action(BodyHostEntity.AnimState.STRIKE, 9.0F);
        float pitch = walk - rush * 38.0F;
        if (side < 0.0F) pitch += -125.0F * Mth.sin(strike * Mth.PI); // 巨型右骨镰狂暴斩击
        return pitch;
    }

    private void fleshBodyAndLimbs(PoseStack pose, VertexConsumer vc) {
        // 扎地双腿（不随上身驼背倾斜）
        fleshLeg(pose, vc, -1.0F);
        fleshLeg(pose, vc, 1.0F);

        pose.pushPose();
        fleshTorsoPivot(pose);
        // 暗红肌腱胸腹躯干（提升肌束明暗层级，凸显雕塑筋肉感）
        box(pose, vc, 0xFF962C34, 0.0F, 0.42F, 0.0F, 0.68F, 0.84F, 0.46F);
        box(pose, vc, 0xFFB23842, -0.22F, 0.72F, -0.02F, 0.34F, 0.36F, 0.44F);
        box(pose, vc, 0xFFB23842, 0.22F, 0.72F, -0.02F, 0.34F, 0.36F, 0.44F);

        // 4 对随活体呼吸同步起伏的外露弯骨肋笼
        float breath = Mth.sin(age * 0.14F * stagePulse()) * 0.032F * stagePulse();
        for (int i = 0; i < 4; i++) {
            float y = 0.18F + i * 0.17F;
            float w = 0.30F - i * 0.02F;
            box(pose, vc, 0xFFF2E2C0, -0.24F - breath, y, 0.24F + breath * 0.8F, w, 0.065F, 0.10F, 0.0F, -18.0F, -12.0F);
            box(pose, vc, 0xFFF2E2C0, 0.24F + breath, y, 0.24F + breath * 0.8F, w, 0.065F, 0.10F, 0.0F, 18.0F, 12.0F);
        }
        // 背脊 4 枚向上翘起的锯齿骨棘
        for (int i = 0; i < 4; i++) {
            box(pose, vc, 0xFFF4E6C8, 0.0F, 0.24F + i * 0.18F, -0.27F, 0.10F, 0.18F, 0.14F, -24.0F, 0.0F, 0.0F);
        }

        // 不对称双臂（右臂巨大肿胀骨镰斩爪）
        fleshArm(pose, vc, -1.0F);
        fleshArm(pose, vc, 1.0F);

        // 骨盔双角兽首（后颅完整骨壳包裹，避免背面露肉缝）
        pose.pushPose();
        pose.translate(0.0F, 0.96F, 0.08F);
        pose.mulPose(Axis.XP.rotationDegrees(-16.0F + headPitch));
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        box(pose, vc, 0xFF7D242C, 0.0F, -0.05F, 0.0F, 0.44F, 0.34F, 0.44F);
        box(pose, vc, 0xFFF0DFBA, 0.0F, 0.06F, 0.01F, 0.50F, 0.28F, 0.49F);
        box(pose, vc, 0xFFF4E6C8, -0.24F, 0.16F, 0.10F, 0.09F, 0.12F, 0.32F, 16.0F, -18.0F, 0.0F);
        box(pose, vc, 0xFFF4E6C8, 0.24F, 0.16F, 0.10F, 0.09F, 0.12F, 0.32F, 16.0F, 18.0F, 0.0F);
        pose.popPose();
        pose.popPose();
    }

    private void fleshLeg(PoseStack pose, VertexConsumer vc, float side) {
        float stride = Mth.sin(limbSwing * 0.65F + (side < 0 ? 0.0F : Mth.PI)) * 20.0F * limbSwingAmount;
        pose.pushPose();
        pose.translate(side * 0.23F, 0.86F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(stride));
        box(pose, vc, 0xFF6E222A, 0.0F, -0.20F, 0.0F, 0.28F, 0.40F, 0.30F);
        pose.translate(0.0F, -0.40F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(Math.max(0.0F, -stride * 0.55F)));
        box(pose, vc, 0xFF5D1D24, 0.0F, -0.18F, 0.0F, 0.28F, 0.36F, 0.30F);
        box(pose, vc, 0xFFE4D1A8, 0.0F, 0.02F, 0.16F, 0.16F, 0.16F, 0.10F); // 骨化膝棘
        box(pose, vc, 0xFF4D181E, 0.0F, -0.39F, 0.08F, 0.34F, 0.14F, 0.46F); // 贴地兽足 (y=0!)
        pose.popPose();
    }

    private void fleshArm(PoseStack pose, VertexConsumer vc, float side) {
        float rush = action(BodyHostEntity.AnimState.RUSH, 12.0F);
        float pitch = fleshArmPitch(side);
        pose.pushPose();
        pose.translate(side * 0.48F, 0.72F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(side * (10.0F + rush * 26.0F)));
        boolean cleaver = side < 0.0F;
        box(pose, vc, 0xFF7C242C, 0.0F, -0.22F, 0.0F, cleaver ? 0.34F : 0.22F, 0.46F, cleaver ? 0.34F : 0.22F);
        pose.translate(0.0F, -0.46F, 0.03F);
        box(pose, vc, 0xFF661E26, 0.0F, -0.24F, 0.0F, cleaver ? 0.38F : 0.20F, 0.50F, cleaver ? 0.38F : 0.22F);
        if (cleaver) {
            // 三根硕大外伸象牙骨镰巨爪
            for (int i = -1; i <= 1; i++) {
                box(pose, vc, 0xFFECDCB8, i * 0.11F, -0.60F, 0.10F, 0.065F, 0.36F, 0.10F, 22.0F, 0.0F, 0.0F);
            }
        }
        pose.popPose();
    }

    private void fleshCopper(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        fleshTorsoPivot(pose);
        // 脊柱与肩部手术固定铜夹（彰显“生物工程改造”质感）
        box(pose, vc, 0xFFD0833E, -0.36F, 0.46F, -0.10F, 0.10F, 0.44F, 0.12F);
        box(pose, vc, 0xFFD0833E, 0.36F, 0.46F, -0.10F, 0.10F, 0.44F, 0.12F);
        box(pose, vc, 0xFFD8924C, -0.46F, 0.72F, 0.0F, 0.16F, 0.12F, 0.32F);
        box(pose, vc, 0xFFD8924C, 0.46F, 0.72F, 0.0F, 0.16F, 0.12F, 0.32F);
        pose.popPose();
    }

    private void fleshGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        fleshTorsoPivot(pose);
        float beat = 0.85F + 0.22F * (float) Math.pow(Math.max(0.0F, Mth.sin(age * 0.22F * stagePulse())), 2.0D);
        // 胸腔内跳动的猩红活体心脏
        glowBox(pose, vc, 0xFFFF303C, 0.0F, 0.44F, 0.26F, 0.18F * beat, 0.22F * beat, 0.10F);
        // 兽首琥珀发光双目（随 headYaw/headPitch 同步转动！）
        pose.pushPose();
        pose.translate(0.0F, 0.96F, 0.08F);
        pose.mulPose(Axis.XP.rotationDegrees(-16.0F + headPitch));
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        glowBox(pose, vc, 0xFFFFA83A, -0.13F, 0.02F, 0.255F, 0.08F, 0.06F, 0.04F);
        glowBox(pose, vc, 0xFFFFA83A, 0.13F, 0.02F, 0.255F, 0.08F, 0.06F, 0.04F);
        pose.popPose();
        pose.popPose();
    }

    // ==================== 3. 浮空公理构装体 (MAGIC_GOLEM) ====================

    private void magic(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer obsidian = buffers.getBuffer(RenderType.entitySolid(MAGIC_OBSIDIAN));
        magicObsidian(pose, obsidian);
        VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
        magicGold(pose, gold);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        magicGlow(pose, glow);
    }

    private float magicLift() {
        float bob = Mth.sin(age * 0.085F * stagePulse()) * 0.08F;
        float cast = action(BodyHostEntity.AnimState.CAST_BEAM, 10.0F);
        return 0.42F + bob + cast * 0.18F;
    }

    private void magicRoot(PoseStack pose) {
        pose.translate(0.0F, magicLift(), 0.0F);
        float forwardTilt = limbSwingAmount * 12.0F;
        float cast = action(BodyHostEntity.AnimState.CAST_BEAM, 10.0F);
        pose.mulPose(Axis.XP.rotationDegrees(forwardTilt - cast * 8.0F));
    }

    private void magicObsidian(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        magicRoot(pose);
        float cast = action(BodyHostEntity.AnimState.CAST_BEAM, 10.0F);
        float tailBob = Mth.sin(age * 0.11F + 1.2F) * 0.04F;
        // 三段悬浮靛紫黑曜岩方尖碑躯干（近白着色直出紫岩原画纹理，不乘黑！）
        box(pose, vc, 0xFFD0C4F0, 0.0F, 0.14F + tailBob, 0.0F, 0.24F, 0.34F, 0.24F, 0.0F, age * 0.9F, 0.0F);
        box(pose, vc, 0xFFE4D8FF, 0.0F, 0.56F, 0.0F, 0.44F, 0.34F, 0.38F);
        box(pose, vc, 0xFFF0E8FF, 0.0F, 1.04F, 0.0F, 0.68F, 0.38F, 0.48F);
        // 浮空无面黑曜石面具头
        pose.pushPose();
        pose.translate(0.0F, 1.56F, 0.02F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        box(pose, vc, 0xFFDCD0F8, 0.0F, 0.0F, 0.0F, 0.38F, 0.38F, 0.38F);
        pose.popPose();
        // 左右分离浮空黑曜石符文双掌
        magicPalm(pose, vc, -1.0F, cast);
        magicPalm(pose, vc, 1.0F, cast);
        pose.popPose();
    }

    private void magicGold(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        magicRoot(pose);
        // 辉金肩翼、三段方尖碑金边与冠冕（纯白直出圣金像素贴图光泽！）
        box(pose, vc, 0xFFFFF4D2, -0.44F, 1.16F, 0.0F, 0.13F, 0.42F, 0.20F, 0.0F, 0.0F, 18.0F);
        box(pose, vc, 0xFFFFF4D2, 0.44F, 1.16F, 0.0F, 0.13F, 0.42F, 0.20F, 0.0F, 0.0F, -18.0F);
        box(pose, vc, 0xFFFFFFFF, 0.0F, 1.28F, 0.0F, 0.72F, 0.065F, 0.52F);
        box(pose, vc, 0xFFFFF0C4, 0.0F, 0.76F, 0.0F, 0.48F, 0.055F, 0.42F);
        // 头部日冕冠翼
        pose.pushPose();
        pose.translate(0.0F, 1.56F, 0.02F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        for (int side : new int[]{-1, 1}) {
            box(pose, vc, 0xFFFFFFFF, side * 0.25F, 0.10F, 0.0F, 0.065F, 0.28F, 0.075F, 0.0F, 0.0F, side * -24.0F);
        }
        pose.popPose();
        // 双层交叉逆旋连续 12 边形 3D 星仪轨道环（严格切向衔接成完整圆环！）
        magicOrbitalRing(pose, vc, 0.86F, 26.0F, 14.0F, age * 1.4F * stagePulse(), 0.94F, false);
        magicOrbitalRing(pose, vc, 0.66F, -24.0F, -16.0F, -age * 2.1F * stagePulse(), 1.04F, false);
        pose.popPose();
    }

    private void magicPalm(PoseStack pose, VertexConsumer vc, float side, float cast) {
        float x = Mth.lerp(cast, side * 0.68F, side * 0.44F);
        float z = Mth.lerp(cast, 0.08F, 0.46F);
        float y = 0.98F + Mth.sin(age * 0.12F + side * 1.5F) * 0.055F;
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(side * -22.0F));
        box(pose, vc, 0xFFE6DCFF, 0.0F, 0.0F, 0.0F, 0.22F, 0.32F, 0.16F, 0.0F, 0.0F, side * -14.0F);
        pose.popPose();
    }

    private void magicOrbitalRing(PoseStack pose, VertexConsumer vc, float radius, float tiltZ, float tiltX,
                                  float spinDeg, float centerY, boolean emissive) {
        float cast = action(BodyHostEntity.AnimState.CAST_BEAM, 10.0F);
        float r = Mth.lerp(cast, radius, radius * 0.80F);
        int segments = 12;
        float chord = 2.0F * r * Mth.sin(Mth.PI / segments) * 1.14F;
        pose.pushPose();
        pose.translate(0.0F, centerY, 0.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(tiltZ));
        pose.mulPose(Axis.XP.rotationDegrees(tiltX));
        pose.mulPose(Axis.YP.rotationDegrees(spinDeg * (1.0F + cast * 1.6F)));
        for (int i = 0; i < segments; i++) {
            float angle = i * Mth.TWO_PI / segments;
            float rx = Mth.cos(angle) * r;
            float rz = Mth.sin(angle) * r;
            if (emissive) {
                if (i % 3 == 0) {
                    glowBox(pose, vc, (i % 6 == 0) ? 0xFFA6F2FF : 0xFFD8AEFF,
                            rx, 0.0F, rz, 0.10F, 0.10F, 0.10F, 0.0F, -angle * Mth.RAD_TO_DEG, 45.0F);
                }
            } else {
                // sz 沿切向衔接，sx 为薄径向厚度 -> 丝滑连续 12 边形辉金星仪环！
                box(pose, vc, 0xFFFFFFFF, rx, 0.0F, rz,
                        0.048F, 0.048F, chord, 0.0F, -angle * Mth.RAD_TO_DEG, 0.0F);
            }
        }
        pose.popPose();
    }

    private void magicGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        magicRoot(pose);
        float cast = action(BodyHostEntity.AnimState.CAST_BEAM, 10.0F);
        float pulse = 0.88F + 0.18F * Mth.sin(age * 0.16F * stagePulse());
        // 胸腔前方显眼自旋八面星晶核（前移至 z=0.27 避免被方尖碑遮挡！）
        pose.pushPose();
        pose.translate(0.0F, 1.02F, 0.27F);
        pose.mulPose(Axis.YP.rotationDegrees(age * 3.5F * stagePulse()));
        pose.mulPose(Axis.XP.rotationDegrees(45.0F));
        float coreS = 0.25F * (pulse + cast * 0.35F);
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, tint(0xFFD6AEFF), coreS, coreS, coreS, normal, true);
        pose.popPose();
        // 面具竖直发光星瞳（随头部转动）
        pose.pushPose();
        pose.translate(0.0F, 1.56F, 0.02F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        glowBox(pose, vc, 0xFFE2C2FF, 0.0F, 0.0F, 0.205F, 0.06F, 0.20F, 0.04F);
        pose.popPose();
        // 浮空双掌发光晶心
        for (int side : new int[]{-1, 1}) {
            float x = Mth.lerp(cast, side * 0.68F, side * 0.44F);
            float z = Mth.lerp(cast, 0.08F, 0.46F);
            float y = 0.98F + Mth.sin(age * 0.12F + side * 1.5F) * 0.055F;
            glowBox(pose, vc, 0xFF9BE8FF, x, y, z + 0.09F, 0.10F * pulse, 0.10F * pulse, 0.05F);
        }
        // 星环发光节点
        magicOrbitalRing(pose, vc, 0.88F, 28.0F, 14.0F, age * 1.4F * stagePulse(), 0.92F, true);
        magicOrbitalRing(pose, vc, 0.66F, -26.0F, -18.0F, -age * 2.1F * stagePulse(), 1.04F, true);
        pose.popPose();
    }

    private void box(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                     float sx, float sy, float sz) {
        box(pose, vc, color, x, y, z, sx, sy, sz, 0.0F, 0.0F, 0.0F);
    }

    private void glowBox(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                         float sx, float sy, float sz) {
        glowBox(pose, vc, color, x, y, z, sx, sy, sz, 0.0F, 0.0F, 0.0F);
    }

    private void glowBox(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                         float sx, float sy, float sz, float rx, float ry, float rz) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, tint(color), sx, sy, sz, normal, true);
        pose.popPose();
    }

    private void box(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                     float sx, float sy, float sz, float rx, float ry, float rz) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, light, tint(color), sx, sy, sz, normal, true);
        pose.popPose();
    }
}
