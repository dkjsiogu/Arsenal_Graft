package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 机械臂装配模型 —— 把 IK 姿态、部件资源模板和持械物品组合成一整条机械臂。
 *
 * <p>本类从 {@link MechanicalArmKinematics.ArmSolution}(姿态唯一真源)计算每个部件的
 * 局部变换和模板变量;具体盒子形状由
 * {@code assets/arsenalgraft/mechanical_arm/parts/default.json} 定义,并由
 * {@link MechanicalArmPartLibrary} 渲染。</p>
 *
 * <p>自洽不变量:末端执行器(夹爪)与握持武器在
 * {@link #renderEndEffectorAndWeapon} 里共用同一个由 {@code end()} +
 * {@code bladeForward()}/{@code gripUp()} 构成的末端变换,武器永远落在夹爪内。</p>
 *
 * <p>本类不直接发射 cuboid 顶点,也不持有姿态/动画状态;战斗与动画编排见
 * {@link MechanicalArmLayer}。</p>
 */
@OnlyIn(Dist.CLIENT)
public final class MechanicalArmModel {

    private MechanicalArmModel() {}

    /** 像素 → 方块单位,对齐 1/16 网格并随 armScale 缩放。 */
    private static float px(float pixels) {
        return MechanicalArmRenderUnits.px(pixels);
    }

    /**
     * 从一个 IK 解装配并渲染完整机械臂 + 握持武器。
     *
     * <p>装配顺序:肩座 → 上臂段(root→elbow) → 前臂段(elbow→wrist) → 三处关节
     * → 腕部活塞插槽 → 末端执行器 + 武器(同一末端 pose)。</p>
     */
    public static void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                              MechanicalArmKinematics.ArmSolution solution, ItemStack weapon,
                              float weaponScale) {
        MechanicalArmCuboidRenderer boxes = MechanicalArmCuboidRenderer.metal(poseStack, buffer, packedLight);
        float slash = solution.slash();

        renderShoulderMount(poseStack, boxes, solution);
        renderArmSegment(poseStack, boxes, solution.root(), solution.elbow(), true);
        renderArmSegment(poseStack, boxes, solution.elbow(), solution.wrist(), false);
        renderJoint(poseStack, boxes, solution.root(), 5.5f);
        renderJoint(poseStack, boxes, solution.elbow(), 5.0f);
        renderJoint(poseStack, boxes, solution.wrist(), 4.5f);
        renderToolSocket(poseStack, boxes, solution);
        renderEndEffectorAndWeapon(poseStack, boxes, buffer, packedLight, solution,
                weapon, weaponScale);
    }

    /** 贴在玩家上背部的承力背板。每个玩家只渲染一次，具体机械臂仍各自渲染肩座。 */
    public static void renderBodyHarness(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                         int armCount) {
        if (armCount <= 0) {
            return;
        }
        MechanicalArmCuboidRenderer boxes = MechanicalArmCuboidRenderer.metal(poseStack, buffer, packedLight);
        float rows = Math.max(1.0f, (armCount + 1) / 2.0f);
        float extraRows = Math.min(2.0f, rows - 1.0f);
        MechanicalArmPartLibrary.render("back_harness", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("harnessWidth", px(8.6f + extraRows * 0.8f))
                        .set("harnessHeight", px(8.4f + extraRows * 1.35f))
                        .set("harnessY", px(1.25f + extraRows * 0.6f))
                        .set("harnessZ", px(2.55f)));
    }

    /** 锻铁肩座:背板、轴托与电源灯。 */
    private static void renderShoulderMount(PoseStack poseStack, MechanicalArmCuboidRenderer boxes,
                                            MechanicalArmKinematics.ArmSolution solution) {
        poseStack.pushPose();
        translateTo(poseStack, solution.root());
        float side = solution.isLeft() ? -1.0f : 1.0f;
        float si = solution.sideIndex();
        float strutLen = px(4.5f + si * 1.5f);
        float plateY = strutLen + px(0.3f);
        float plateZ = px(2.35f + si * 0.35f);

        MechanicalArmPartLibrary.render("shoulder_mount", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("sideX15", side * px(1.5f))
                        .set("sideX17", side * px(1.7f))
                        .set("sideX20", side * px(2.0f))
                        .set("sideX25", side * px(2.5f))
                        .set("sideX33", side * px(3.3f))
                        .set("strutLen", strutLen)
                        .set("plateY", plateY)
                        .set("plateZ", plateZ));

        poseStack.popPose();
    }

    /**
     * 锻铁臂段:核心、导轨、活塞带与端盖。
     * 段在 -Y 局部系内从 from 延伸到 to。
     */
    private static void renderArmSegment(PoseStack poseStack, MechanicalArmCuboidRenderer boxes,
                                         Vector3f from, Vector3f to, boolean upper) {
        Vector3f delta = new Vector3f(to).sub(from);
        float length = delta.length();
        if (length < 0.001f) {
            return;
        }

        poseStack.pushPose();
        translateTo(poseStack, from);
        poseStack.mulPose(rotationFromNegativeY(delta));

        float w = upper ? px(4.0f) : px(3.0f);
        float d = upper ? px(4.0f) : px(3.0f);
        MechanicalArmPartLibrary.render("arm_segment", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("segmentLength", length)
                        .set("segmentWidth", w)
                        .set("segmentDepth", d));

        poseStack.popPose();
    }

    /** 赭石关节:轴承、缝隙与钢轴销。 */
    private static void renderJoint(PoseStack poseStack, MechanicalArmCuboidRenderer boxes,
                                    Vector3f point, float sizePx) {
        poseStack.pushPose();
        translateTo(poseStack, point);
        MechanicalArmPartLibrary.render("joint", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("jointSize", px(sizePx)));
        poseStack.popPose();
    }

    /** 腕部活塞插槽(wrist→end):钢活塞杆 + 赭石环箍 + 暗铁根。 */
    private static void renderToolSocket(PoseStack poseStack, MechanicalArmCuboidRenderer boxes,
                                         MechanicalArmKinematics.ArmSolution solution) {
        Vector3f delta = new Vector3f(solution.end()).sub(solution.wrist());
        float length = delta.length();
        if (length < 0.001f) {
            return;
        }

        poseStack.pushPose();
        translateTo(poseStack, solution.wrist());
        poseStack.mulPose(rotationFromNegativeY(delta));
        MechanicalArmPartLibrary.render("tool_socket", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("socketLength", length));
        poseStack.popPose();
    }

    /**
     * 末端执行器 + 武器:掌毂、作动灯、双指夹爪与工具卡口套筒。
     * 武器插入套筒、刃沿 bladeForward 前伸——"插着"而非"夹着"。
     */
    private static void renderEndEffectorAndWeapon(PoseStack poseStack, MechanicalArmCuboidRenderer boxes,
                                                   MultiBufferSource buffer, int packedLight,
                                                   MechanicalArmKinematics.ArmSolution solution, ItemStack weapon,
                                                   float weaponScale) {
        MechanicalArmEndEffector effector = MechanicalArmEndEffector.from(solution, weapon);
        poseStack.pushPose();
        translateTo(poseStack, solution.end());
        effector.applyBasePose(poseStack);

        boolean hasWeapon = effector.hasWeapon();
        float gap = effector.clawGap(solution.slash());
        float palmTop = effector.palmTop();
        float fingerLen = effector.fingerLength();

        poseStack.pushPose();
        effector.applyClawPose(poseStack);
        MechanicalArmPartLibrary.render("end_effector_frame", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("palmTop", palmTop));
        renderEndEffectorSleeve(boxes, fingerLen, palmTop, hasWeapon);
        renderEndEffectorJaw(boxes, 1.0f, gap, fingerLen, palmTop);
        renderEndEffectorJaw(boxes, -1.0f, gap, fingerLen, palmTop);
        renderEndEffectorClamp(boxes, fingerLen, palmTop, hasWeapon);

        poseStack.popPose();

        // 武器插入套筒(非夹持)。
        renderHeldWeapon(weapon, poseStack, buffer, packedLight, effector, weaponScale);
        poseStack.popPose();
    }

    private static void renderEndEffectorJaw(MechanicalArmCuboidRenderer boxes,
                                             float sx, float gap, float fingerLen, float palmTop) {
        MechanicalArmPartLibrary.render("end_effector_jaw", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("jawBodyX", sx * (gap + px(2.3f)))
                        .set("jawOuterFaceX", sx * (gap + px(3.48f)))
                        .set("jawInnerFaceX", sx * (gap + px(1.12f)))
                        .set("jawTipX", sx * (gap + px(1.0f)))
                        .set("jawPadX", sx * (gap + px(0.45f)))
                        .set("palmTop", palmTop)
                        .set("fingerLen", fingerLen));
    }

    private static void renderEndEffectorSleeve(MechanicalArmCuboidRenderer boxes,
                                                float fingerLen, float palmTop, boolean hasWeapon) {
        float sleeveLen = fingerLen * (hasWeapon ? 0.82f : 0.58f);
        float sleeveWidth = px(hasWeapon ? 2.2f : 1.5f);
        MechanicalArmPartLibrary.render("end_effector_center_sleeve", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("sleeveLen", sleeveLen)
                        .set("sleeveWidth", sleeveWidth)
                        .set("sleeveY", palmTop + fingerLen * 0.52f));
    }

    private static void renderEndEffectorClamp(MechanicalArmCuboidRenderer boxes,
                                               float fingerLen, float palmTop, boolean hasWeapon) {
        MechanicalArmPartLibrary.render("end_effector_center_clamp", boxes,
                MechanicalArmPartTemplate.variables()
                        .set("clampY", palmTop + fingerLen + px(0.25f))
                        .set("clampWidth", px(hasWeapon ? 3.0f : 2.2f)));
    }

    private static Quaternionf rotationFromNegativeY(Vector3f direction) {
        Vector3f normalized = new Vector3f(direction);
        if (normalized.lengthSquared() < 0.000001f) {
            normalized.set(0.0f, -1.0f, 0.0f);
        } else {
            normalized.normalize();
        }
        return new Quaternionf().rotationTo(0.0f, -1.0f, 0.0f,
                normalized.x, normalized.y, normalized.z);
    }

    private static void translateTo(PoseStack poseStack, Vector3f point) {
        poseStack.translate(point.x, point.y, point.z);
    }

    private static void renderHeldWeapon(ItemStack weapon, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                         MechanicalArmEndEffector effector, float scale) {
        if (weapon.isEmpty()) {
            return;
        }

        poseStack.pushPose();
        effector.applyWeaponPose(poseStack, weapon, scale);
        renderItem(weapon, poseStack, buffer, packedLight, effector.itemDisplayContext());
        poseStack.popPose();
    }

    private static void renderItem(ItemStack weapon, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                   ItemDisplayContext displayContext) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        mc.getItemRenderer().renderStatic(
                weapon,
                displayContext,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                buffer,
                mc.level,
                0
        );
    }

}
