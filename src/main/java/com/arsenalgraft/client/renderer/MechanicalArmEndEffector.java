package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class MechanicalArmEndEffector {
    private static final float EPSILON = 0.000001f;
    private static final float PALM_TOP_PX = 3.0f;
    private static final float CUSTOM_WEAPON_END_GRIP_OFFSET_PX = 6.0f;
    private static final float TRIDENT_MODEL_TAIL_Y = 27.5f / 16.0f;
    private static final float TRIDENT_ITEM_ORIGIN = 0.5f;
    /**
     * GripProfile 只取决于物品的烘焙模型,按 {@link Item} 缓存(P2):
     * 避免每帧 2 次 getItemRenderer().getModel。资源重载时由
     * {@link MechanicalArmRenderCaches#clearAfterModelReload()} 清空。
     */
    private static final Map<Item, GripProfile> GRIP_PROFILES = new ConcurrentHashMap<>();

    private final Quaternionf baseRotation;
    private final GripProfile grip;

    private MechanicalArmEndEffector(Quaternionf baseRotation, GripProfile grip) {
        this.baseRotation = baseRotation;
        this.grip = grip;
    }

    static MechanicalArmEndEffector from(MechanicalArmKinematics.ArmSolution solution, ItemStack weapon) {
        return new MechanicalArmEndEffector(
                rotationFromPositiveY(solution.bladeForward(), solution.gripUp()),
                cachedGripProfile(weapon));
    }

    /** 模型重载后清空按物品缓存的握持姿态。 */
    static void clearCache() {
        GRIP_PROFILES.clear();
    }

    private static GripProfile cachedGripProfile(ItemStack weapon) {
        if (weapon.isEmpty()) {
            return GripProfile.EMPTY;
        }
        // level 为空时模型判定会走保守分支,结果不可靠 —— 不缓存,直接现算。
        if (Minecraft.getInstance().level == null) {
            return GripProfile.from(weapon);
        }
        return GRIP_PROFILES.computeIfAbsent(weapon.getItem(), item -> GripProfile.from(weapon));
    }

    void applyBasePose(PoseStack poseStack) {
        poseStack.mulPose(new Quaternionf(baseRotation));
    }

    void applyClawPose(PoseStack poseStack) {
        if (grip.rotateClawIntoWeaponPlane) {
            poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
        }
    }

    void applyWeaponPose(PoseStack poseStack, ItemStack weapon, float itemScale) {
        grip.applyWeaponPose(poseStack, weapon, itemScale);
    }

    boolean hasWeapon() {
        return grip.hasWeapon;
    }

    float palmTop() {
        return px(PALM_TOP_PX);
    }

    float fingerLength() {
        return px(grip.fingerLengthPx);
    }

    float clawGap(float slash) {
        return grip.clawGap(slash);
    }

    ItemDisplayContext itemDisplayContext() {
        return grip.itemDisplayContext;
    }

    private static float px(float pixels) {
        return MechanicalArmRenderUnits.px(pixels);
    }

    private static Quaternionf rotationFromPositiveY(Vector3f direction, Vector3f upHint) {
        Vector3f yAxis = new Vector3f(direction);
        if (yAxis.lengthSquared() < EPSILON) {
            yAxis.set(0.0f, 1.0f, 0.0f);
        } else {
            yAxis.normalize();
        }

        Vector3f zAxis = new Vector3f(upHint).sub(new Vector3f(yAxis).mul(upHint.dot(yAxis)));
        if (zAxis.lengthSquared() < EPSILON) {
            zAxis.set(0.0f, 0.0f, 1.0f).sub(new Vector3f(yAxis).mul(yAxis.z));
        }
        if (zAxis.lengthSquared() < EPSILON) {
            zAxis.set(1.0f, 0.0f, 0.0f).sub(new Vector3f(yAxis).mul(yAxis.x));
        }
        zAxis.normalize();

        Vector3f xAxis = new Vector3f(yAxis).cross(zAxis).normalize();
        zAxis = new Vector3f(xAxis).cross(yAxis).normalize();
        Matrix3f matrix = new Matrix3f();
        matrix.setColumn(0, xAxis);
        matrix.setColumn(1, yAxis);
        matrix.setColumn(2, zAxis);
        return matrix.getNormalizedRotation(new Quaternionf());
    }

    private enum GripProfile {
        EMPTY(false, false, 5.0f, ItemDisplayContext.NONE),
        SOCKET_WEAPON(true, true, 5.0f, ItemDisplayContext.NONE),
        TRIDENT_WEAPON_3D(true, true, 5.0f, ItemDisplayContext.NONE),
        SOCKET_WEAPON_3D(true, true, 5.0f, ItemDisplayContext.GUI),
        BLOCK(true, false, 5.6f, ItemDisplayContext.FIXED);

        private final boolean hasWeapon;
        private final boolean rotateClawIntoWeaponPlane;
        private final float fingerLengthPx;
        private final ItemDisplayContext itemDisplayContext;

        GripProfile(boolean hasWeapon, boolean rotateClawIntoWeaponPlane,
                    float fingerLengthPx, ItemDisplayContext itemDisplayContext) {
            this.hasWeapon = hasWeapon;
            this.rotateClawIntoWeaponPlane = rotateClawIntoWeaponPlane;
            this.fingerLengthPx = fingerLengthPx;
            this.itemDisplayContext = itemDisplayContext;
        }

        static GripProfile from(ItemStack weapon) {
            if (weapon.isEmpty()) {
                return EMPTY;
            }
            if (isBlockGrip(weapon)) {
                return BLOCK;
            }
            if (weapon.is(Items.TRIDENT)) {
                return TRIDENT_WEAPON_3D;
            }
            // Other custom-rendered weapons do not use the generated 2D item
            // quads in NONE. GUI keeps their authored inventory origin and
            // symmetric long-axis pose, so they behave like sword-like weapons.
            return isCustomRenderer(weapon) ? SOCKET_WEAPON_3D : SOCKET_WEAPON;
        }

        private static boolean isCustomRenderer(ItemStack weapon) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return false;
            }
            return mc.getItemRenderer().getModel(weapon, mc.level, null, 0).isCustomRenderer();
        }

        float clawGap(float slash) {
            return switch (this) {
                case EMPTY -> px(2.6f) + slash * px(0.9f);
                case BLOCK -> px(2.7f);
                case SOCKET_WEAPON, TRIDENT_WEAPON_3D, SOCKET_WEAPON_3D ->
                        Math.max(px(0.5f), px(0.66f) - slash * px(0.18f));
            };
        }

        void applyWeaponPose(PoseStack poseStack, ItemStack weapon, float itemScale) {
            switch (this) {
                case EMPTY -> {
                }
                case BLOCK -> {
                    poseStack.translate(0.0f, px(6.0f), 0.0f);
                    poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0f));
                    poseStack.scale(0.46f, 0.46f, 0.46f);
                }
                case SOCKET_WEAPON -> {
                    MechanicalArmWeaponShape shape = MechanicalArmWeaponShape.of(weapon);
                    poseStack.translate(0.0f, px(8.8f), 0.0f);
                    // Rotate the analyzed item shaft onto end-effector +Y.
                    poseStack.mulPose(Axis.ZP.rotationDegrees(shape.rollDegrees));
                    float scale = itemScale * 1.02f;
                    poseStack.translate(scale * shape.centerOffsetX, scale * shape.centerOffsetY, 0.0f);
                    poseStack.scale(scale, scale, scale);
                }
                case TRIDENT_WEAPON_3D -> {
                    float scale = itemScale * 0.66f;
                    poseStack.translate(
                            scale * TRIDENT_ITEM_ORIGIN,
                            px(8.8f) + scale * (TRIDENT_MODEL_TAIL_Y + TRIDENT_ITEM_ORIGIN),
                            scale * TRIDENT_ITEM_ORIGIN);
                    poseStack.scale(scale, scale, scale);
                }
                case SOCKET_WEAPON_3D -> {
                    poseStack.translate(
                            px(CUSTOM_WEAPON_END_GRIP_OFFSET_PX),
                            px(8.8f),
                            0.0f);
                    float scale = itemScale * 1.02f;
                    poseStack.scale(scale, scale, scale);
                }
            }
        }

        private static boolean isBlockGrip(ItemStack weapon) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return weapon.getItem() instanceof BlockItem;
            }
            BakedModel model = mc.getItemRenderer().getModel(weapon, mc.level, null, 0);
            return weapon.getItem() instanceof BlockItem && model.isGui3d();
        }

    }
}
