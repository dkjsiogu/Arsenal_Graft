package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.entity.WildAnomalyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * 三大野外非人形改造异兽的立体雕塑多关节渲染器：
 * <ul>
 *   <li>{@code SCRAP_STRIDER}（铁蛛侦察机）：六足交替三角步态液压机械蛛 + 旋转雷达盘 + 双钳夹 + 锁敌变色独眼；</li>
 *   <li>{@code OSSUARY_STALKER}（骨翼嗜血兽）：四足伏地骨肋凶兽 + 四节摆动骨尾 + 扑击展开双骨翼 + 咬合颚颅；</li>
 *   <li>{@code ASTROLABE_SENTINEL}（星仪哨灯）：无腿浮空三层连续 12 边形辉金陀螺仪星环 + 盯人星瞳 + 四棱晶导能翼。</li>
 * </ul>
 *
 * <p>严格遵守两点渲染铁律：所有贴图均为正方 32×32 高清像素图（杜绝 32×256 条带拉伸），且金属/黑曜石
 * 顶点色采用近白直出防止二次乘暗；同一生物按 {@link RenderType} 严格分 Pass 单趟提交。</p>
 */
public final class WildAnomalySculptedRenderer {
    static final ResourceLocation MECH_CAST = tex("textures/rift_core/monuments/mech_cast_iron.png");
    static final ResourceLocation MECH_RIB = tex("textures/rift_core/monuments/mech_steel_rib.png");
    static final ResourceLocation COPPER_CLAMP = tex("textures/rift_core/monuments/flesh_copper_clamp.png");
    static final ResourceLocation OSSIFIED_BONE = tex("textures/rift_core/monuments/flesh_ossified_bone.png");
    static final ResourceLocation MAGIC_OBSIDIAN = tex("textures/rift_core/monuments/magic_obsidian_stone.png");
    static final ResourceLocation MAGIC_GOLD = tex("textures/rift_core/monuments/magic_arcane_gold.png");
    static final ResourceLocation TEX_FACET = tex("textures/rift_core/glowing_facet.png");

    private static final int FULL_BRIGHT = 0x00F000F0;

    private final WildAnomalyEntity entity;
    private final int light;
    private final float age;
    private final float partialTick;
    private final float limbSwing;
    private final float limbSwingAmount;
    private final float headYaw;
    private final float headPitch;
    private final float hurtFlash;
    private final Vector3f normal = new Vector3f();

    private WildAnomalySculptedRenderer(WildAnomalyEntity entity, int light, float partialTick, float age,
                                        float limbSwing, float limbSwingAmount,
                                        float headYaw, float headPitch, float hurtFlash) {
        this.entity = entity;
        this.light = light;
        this.partialTick = partialTick;
        this.age = age;
        this.limbSwing = limbSwing;
        this.limbSwingAmount = Mth.clamp(limbSwingAmount, 0.0F, 1.0F);
        this.headYaw = headYaw;
        this.headPitch = headPitch;
        this.hurtFlash = Mth.clamp(hurtFlash, 0.0F, 1.0F);
    }

    public static void render(WildAnomalyEntity entity, PoseStack pose, MultiBufferSource buffers, int packedLight,
                              float partialTick, float age, float limbSwing, float limbSwingAmount,
                              float headYaw, float headPitch, float hurtFlash) {
        WildAnomalySculptedRenderer r = new WildAnomalySculptedRenderer(entity, packedLight, partialTick, age,
                limbSwing, limbSwingAmount, headYaw, headPitch, hurtFlash);
        switch (entity.anomalySpec()) {
            case SCRAP_STRIDER -> r.renderScrapStrider(pose, buffers);
            case OSSUARY_STALKER -> r.renderOssuaryStalker(pose, buffers);
            case ASTROLABE_SENTINEL -> r.renderAstrolabeSentinel(pose, buffers);
        }
        if (entity.counterModule() != WildAnomalyEntity.CounterModule.NONE) {
            r.renderCounterOrganOverlay(pose, buffers, entity.counterModule());
        }
    }

    private static ResourceLocation tex(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", path);
    }

    private float action(WildAnomalyEntity.AnimState wanted, float duration) {
        return entity.animState() == wanted
                ? Mth.clamp(entity.animAge(partialTick) / duration, 0.0F, 1.0F) : 0.0F;
    }

    private int tint(int color) {
        if (hurtFlash <= 0.001F) return color;
        int r = Mth.clamp(Math.round(Mth.lerp(hurtFlash, (color >> 16) & 0xFF, 255.0F)), 0, 255);
        int g = Mth.clamp(Math.round(Mth.lerp(hurtFlash, (color >> 8) & 0xFF, 82.0F)), 0, 255);
        int b = Mth.clamp(Math.round(Mth.lerp(hurtFlash, color & 0xFF, 72.0F)), 0, 255);
        return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    // ==================== 1. 铁蛛侦察机 (SCRAP_STRIDER — 六足机械蛛) ====================

    private void renderScrapStrider(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        striderPass(pose, cast, 0);
        VertexConsumer rib = buffers.getBuffer(RenderType.entitySolid(MECH_RIB));
        striderPass(pose, rib, 1);
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        striderPass(pose, copper, 2);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        striderGlow(pose, glow);
    }

    private void striderBodyPivot(PoseStack pose) {
        float windup = action(WildAnomalyEntity.AnimState.WINDUP, 10.0F);
        float strike = action(WildAnomalyEntity.AnimState.STRIKE, 9.0F);
        float bob = Mth.sin(limbSwing * 2.1F) * 0.032F * limbSwingAmount;
        float pitch = -16.0F * windup + 12.0F * Mth.sin(strike * Mth.PI);
        pose.translate(0.0F, 0.44F + bob + 0.06F * windup, 0.14F * Mth.sin(strike * Mth.PI));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
    }

    private void striderPass(PoseStack pose, VertexConsumer vc, int pass) {
        pose.pushPose();
        striderBodyPivot(pose);
        float windup = action(WildAnomalyEntity.AnimState.WINDUP, 10.0F);
        float strike = action(WildAnomalyEntity.AnimState.STRIKE, 9.0F);

        if (pass == 0) {
            // 主装甲六棱底盘与后腹熔炉舱
            box(pose, vc, 0xFFE2ECF4, 0.0F, 0.0F, 0.0F, 0.68F, 0.28F, 0.84F);
            box(pose, vc, 0xFFC8D6E2, 0.0F, 0.05F, -0.44F, 0.50F, 0.26F, 0.34F);
            // 前部旋转感官头罩
            box(pose, vc, 0xFFD8E4EE, 0.0F, 0.04F, 0.44F, 0.46F, 0.24F, 0.24F);
        } else if (pass == 1) {
            // 顶部钛钢甲壳与两侧装甲肋条
            box(pose, vc, 0xFFFFFFFF, 0.0F, 0.17F, -0.02F, 0.56F, 0.11F, 0.72F);
            box(pose, vc, 0xFFEAF2FA, -0.36F, 0.03F, 0.0F, 0.08F, 0.16F, 0.66F);
            box(pose, vc, 0xFFEAF2FA, 0.36F, 0.03F, 0.0F, 0.08F, 0.16F, 0.66F);
        } else if (pass == 2) {
            // 背部旋转铜雷达碟 + 双后置排汽铜管
            pose.pushPose();
            pose.translate(0.0F, 0.27F, -0.14F);
            pose.mulPose(Axis.YP.rotationDegrees(age * (entity.isHostileLocked() ? 9.5F : 3.4F)));
            box(pose, vc, 0xFFFFE6C4, 0.0F, 0.08F, 0.0F, 0.075F, 0.16F, 0.075F);
            box(pose, vc, 0xFFFFF0D4, 0.0F, 0.18F, 0.05F, 0.38F, 0.24F, 0.055F, -26.0F, 0.0F, 0.0F);
            pose.popPose();
            for (int side : new int[]{-1, 1}) {
                box(pose, vc, 0xFFFFE2BE, side * 0.20F, 0.20F, -0.52F, 0.09F, 0.26F, 0.09F, -28.0F, 0.0F, 0.0F);
            }
        }

        // 双液压钳颚：蓄力张大，扑击猛咬合
        float pincerYaw = 14.0F + 24.0F * windup - 32.0F * Mth.sin(strike * Mth.PI);
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            pose.translate(side * 0.22F, -0.02F, 0.44F);
            pose.mulPose(Axis.YP.rotationDegrees(side * pincerYaw));
            if (pass == 0) {
                box(pose, vc, 0xFFD2DFE8, 0.0F, 0.0F, 0.18F, 0.12F, 0.12F, 0.34F);
            } else if (pass == 1) {
                // 内弯钳刃尖
                box(pose, vc, 0xFFFFFFFF, -side * 0.06F, 0.0F, 0.38F, 0.16F, 0.09F, 0.16F, 0.0F, side * -32.0F, 0.0F);
            } else if (pass == 2) {
                box(pose, vc, 0xFFFFEAD0, side * 0.06F, 0.02F, 0.14F, 0.07F, 0.09F, 0.22F);
            }
            pose.popPose();
        }
        pose.popPose();

        // 六条独立双关节液压机械蛛足（严格交替三角步态 L1/R2/L3 vs R1/L2/R3，足尖精准踩地 y=0！）
        for (int side : new int[]{-1, 1}) {
            for (int idx = 0; idx < 3; idx++) {
                striderLeg(pose, vc, side, idx, pass);
            }
        }
    }

    private void striderLeg(PoseStack pose, VertexConsumer vc, int side, int idx, int pass) {
        boolean tripodA = ((idx % 2 == 0) == (side < 0));
        float phase = limbSwing * 1.35F + (tripodA ? 0.0F : Mth.PI);
        float swingYaw = Mth.sin(phase) * 20.0F * limbSwingAmount;
        float lift = Math.max(0.0F, Mth.cos(phase)) * 18.0F * limbSwingAmount;
        float windup = action(WildAnomalyEntity.AnimState.WINDUP, 10.0F);
        float rearLift = (idx == 0) ? windup * 38.0F : 0.0F;

        float baseSplayYaw = -(1 - idx) * 34.0F * side;
        float hipZ = (1 - idx) * 0.26F;
        pose.pushPose();
        pose.translate(side * 0.34F, 0.44F, hipZ);
        pose.mulPose(Axis.YP.rotationDegrees(baseSplayYaw + swingYaw));

        // 大腿股节向侧上方拱起（呈现经典机械蜘蛛高膝轮廓）
        pose.mulPose(Axis.ZP.rotationDegrees(side * (24.0F + lift + rearLift)));
        if (pass == 0) {
            box(pose, vc, 0xFFD4E0EC, side * 0.20F, 0.0F, 0.0F, 0.40F, 0.11F, 0.11F);
        } else if (pass == 2) {
            box(pose, vc, 0xFFFFE6C6, side * 0.18F, 0.065F, 0.0F, 0.24F, 0.055F, 0.075F);
        }

        // 膝关节向下折转，直落地面 y=0（股节端高约 y=0.60，胫节斜长 0.56 + 足垫精确贴地 y=0！）
        pose.translate(side * 0.40F, 0.0F, 0.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(side * (-106.0F - lift * 0.45F)));
        if (pass == 0) {
            box(pose, vc, 0xFFC2D0DC, side * 0.27F, 0.0F, 0.0F, 0.54F, 0.095F, 0.095F);
        } else if (pass == 1) {
            // 膝甲罩与接地机械足垫
            box(pose, vc, 0xFFFFFFFF, 0.0F, 0.03F, 0.0F, 0.14F, 0.14F, 0.14F);
            box(pose, vc, 0xFFE6EFF6, side * 0.55F, 0.0F, 0.0F, 0.09F, 0.16F, 0.16F);
        }
        pose.popPose();
    }

    private void striderGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        striderBodyPivot(pose);
        boolean locked = entity.isHostileLocked() || entity.animState() != WildAnomalyEntity.AnimState.IDLE;
        float pulse = 0.88F + 0.18F * Mth.sin(age * (locked ? 0.34F : 0.16F));
        // 锁敌时独眼由青蓝转为猩红警报色
        int eyeCol = locked ? 0xFFFF3840 : 0xFF5CEEFF;
        glowBox(pose, vc, eyeCol, 0.0F, 0.05F, 0.575F, 0.24F * pulse, 0.11F, 0.045F);
        // 腹部散热炉芯与背部雷达尖端指示灯
        glowBox(pose, vc, 0xFFFFA038, 0.0F, -0.145F, -0.06F, 0.32F * pulse, 0.05F, 0.36F);
        glowBox(pose, vc, locked ? 0xFFFF5248 : 0xFFFFBA48, 0.0F, 0.14F, -0.62F, 0.24F, 0.09F, 0.05F);
        pose.popPose();
    }

    // ==================== 2. 骨翼嗜血兽 (OSSUARY_STALKER — 四足骨翼凶兽) ====================

    private void renderOssuaryStalker(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer bone = buffers.getBuffer(RenderType.entitySolid(OSSIFIED_BONE));
        stalkerBoneAndMuscle(pose, bone);
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        stalkerCopper(pose, copper);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        stalkerGlow(pose, glow);
    }

    private void stalkerBodyPivot(PoseStack pose) {
        float coil = action(WildAnomalyEntity.AnimState.WINDUP, 12.0F);
        float pounce = action(WildAnomalyEntity.AnimState.POUNCE, 11.0F);
        float gallopBob = Math.abs(Mth.sin(limbSwing * 0.85F)) * 0.05F * limbSwingAmount;
        float pitch = 12.0F * coil - 18.0F * Mth.sin(pounce * Mth.PI);
        pose.translate(0.0F, 0.68F + gallopBob - 0.14F * coil + 0.16F * Mth.sin(pounce * Mth.PI), 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
    }

    private void stalkerBoneAndMuscle(PoseStack pose, VertexConsumer vc) {
        // 四条扎地四足兽腿（前腿/后腿反相奔袭，足底严格贴地 y=0！）
        for (int side : new int[]{-1, 1}) {
            stalkerLeg(pose, vc, side, true);
            stalkerLeg(pose, vc, side, false);
        }

        pose.pushPose();
        stalkerBodyPivot(pose);
        float coil = action(WildAnomalyEntity.AnimState.WINDUP, 12.0F);
        float pounce = action(WildAnomalyEntity.AnimState.POUNCE, 11.0F);
        float strike = action(WildAnomalyEntity.AnimState.STRIKE, 9.0F);
        float breath = Mth.sin(age * 0.18F) * 0.025F;

        // 暗红肌腱修长兽躯
        box(pose, vc, 0xFF962C34, 0.0F, 0.0F, 0.0F, 0.48F, 0.36F, 0.96F);
        box(pose, vc, 0xFFB03842, 0.0F, 0.06F, 0.24F, 0.54F, 0.34F, 0.44F);

        // 5 对随呼吸律动的外露弧形象牙骨肋
        for (int i = 0; i < 5; i++) {
            float z = 0.34F - i * 0.17F;
            box(pose, vc, 0xFFF2E2C0, -0.25F - breath, -0.02F, z, 0.08F, 0.30F, 0.075F, 0.0F, 0.0F, -18.0F);
            box(pose, vc, 0xFFF2E2C0, 0.25F + breath, -0.02F, z, 0.08F, 0.30F, 0.075F, 0.0F, 0.0F, 18.0F);
        }
        // 背部脊骨棘列
        for (int i = 0; i < 4; i++) {
            box(pose, vc, 0xFFF5E8CA, 0.0F, 0.22F, 0.28F - i * 0.20F, 0.08F, 0.16F, 0.10F, -22.0F, 0.0F, 0.0F);
        }

        // 双侧可动多羽象牙骨翼：平时微收贴背，蓄力/扑击时高张威慑！
        float flap = Mth.sin(age * (pounce > 0.0F ? 0.65F : 0.16F)) * (pounce > 0.0F ? 22.0F : 7.0F);
        float wingSpread = 28.0F + 48.0F * Math.max(coil, Mth.sin(pounce * Mth.PI)) + flap;
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            pose.translate(side * 0.26F, 0.18F, 0.16F);
            pose.mulPose(Axis.ZP.rotationDegrees(side * wingSpread));
            pose.mulPose(Axis.YP.rotationDegrees(side * (26.0F - 18.0F * Math.max(coil, pounce))));
            // 翼骨主梁
            box(pose, vc, 0xFFF2E2C0, side * 0.32F, 0.04F, 0.0F, 0.64F, 0.075F, 0.09F);
            // 3 根扇形展开的象牙翼刃
            for (int f = 0; f < 3; f++) {
                float fx = side * (0.20F + f * 0.18F);
                float len = 0.44F + f * 0.10F;
                box(pose, vc, 0xFFEAD9B4, fx, 0.02F, -len * 0.45F, 0.075F, 0.055F, len,
                        0.0F, side * (-8.0F - f * 7.0F), 0.0F);
            }
            pose.popPose();
        }

        // 四节铰接蛇形摆动骨尾（逐节累积旋转，尾部自然卷曲上翘！）
        pose.pushPose();
        pose.translate(0.0F, 0.06F, -0.46F);
        for (int seg = 0; seg < 4; seg++) {
            float sway = Mth.sin(age * 0.22F - seg * 0.85F) * (10.0F + 12.0F * coil);
            pose.mulPose(Axis.YP.rotationDegrees(sway));
            pose.mulPose(Axis.XP.rotationDegrees(14.0F + seg * 5.0F));
            float thickness = 0.13F - seg * 0.018F;
            box(pose, vc, seg % 2 == 0 ? 0xFF8C2830 : 0xFFF0DFBA, 0.0F, 0.0F, -0.11F, thickness, thickness, 0.24F);
            pose.translate(0.0F, 0.0F, -0.21F);
        }
        pose.popPose();

        // 带角骨颅 + 咬合下颚（追踪目标朝向，蓄力/撕咬张大血口！）
        pose.pushPose();
        pose.translate(0.0F, 0.18F, 0.52F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch - 10.0F * coil));
        // 上颅与突吻
        box(pose, vc, 0xFFF2E2C0, 0.0F, 0.06F, 0.08F, 0.36F, 0.22F, 0.38F);
        box(pose, vc, 0xFFEDE0C0, 0.0F, 0.02F, 0.32F, 0.24F, 0.13F, 0.22F);
        // 双后掠骨角
        for (int side : new int[]{-1, 1}) {
            box(pose, vc, 0xFFF6E8CC, side * 0.17F, 0.18F, -0.06F, 0.075F, 0.085F, 0.30F, 26.0F, side * 18.0F, 0.0F);
        }
        // 可动铰接下颚
        float jawOpen = 6.0F + 28.0F * Math.max(coil, Math.max(Mth.sin(pounce * Mth.PI), Mth.sin(strike * Mth.PI)));
        pose.pushPose();
        pose.translate(0.0F, -0.04F, 0.04F);
        pose.mulPose(Axis.XP.rotationDegrees(jawOpen));
        box(pose, vc, 0xFF84242C, 0.0F, -0.04F, 0.18F, 0.22F, 0.08F, 0.32F);
        box(pose, vc, 0xFFF4E6C8, -0.08F, 0.01F, 0.30F, 0.04F, 0.07F, 0.04F);
        box(pose, vc, 0xFFF4E6C8, 0.08F, 0.01F, 0.30F, 0.04F, 0.07F, 0.04F);
        pose.popPose();
        pose.popPose();
        pose.popPose();
    }

    private void stalkerLeg(PoseStack pose, VertexConsumer vc, int side, boolean front) {
        float phase = limbSwing * 0.90F + (front ? 0.0F : Mth.PI) + (side < 0 ? 0.0F : 0.7F);
        float stride = Mth.sin(phase) * 28.0F * limbSwingAmount;
        float pounce = Mth.sin(action(WildAnomalyEntity.AnimState.POUNCE, 11.0F) * Mth.PI);
        float pounceAngle = front ? -42.0F * pounce : 38.0F * pounce;
        float hipZ = front ? 0.32F : -0.34F;

        pose.pushPose();
        pose.translate(side * 0.27F, 0.62F, hipZ);
        pose.mulPose(Axis.XP.rotationDegrees(stride + pounceAngle));
        box(pose, vc, 0xFF8A262E, 0.0F, -0.16F, 0.0F, 0.18F, 0.32F, 0.20F);
        pose.translate(0.0F, -0.32F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(Math.max(0.0F, -stride * 0.5F)));
        box(pose, vc, 0xFF722028, 0.0F, -0.13F, 0.0F, 0.15F, 0.26F, 0.17F);
        // 膝棘与贴地骨爪足掌（中心 y=-0.25 -> 底面 y = 0.62 - 0.32 - 0.25 - 0.05 = 0.00!）
        box(pose, vc, 0xFFF0DFBA, 0.0F, 0.0F, 0.10F, 0.10F, 0.11F, 0.08F);
        box(pose, vc, 0xFFEAD9B4, 0.0F, -0.25F, 0.06F, 0.20F, 0.10F, 0.28F);
        pose.popPose();
    }

    private void stalkerCopper(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        stalkerBodyPivot(pose);
        // 肩脊手术束缚铜夹（突出改造生物而非普通野兽！）
        box(pose, vc, 0xFFFFE6C8, 0.0F, 0.20F, 0.22F, 0.58F, 0.075F, 0.14F);
        box(pose, vc, 0xFFFFE0BE, -0.28F, 0.06F, 0.22F, 0.075F, 0.28F, 0.14F);
        box(pose, vc, 0xFFFFE0BE, 0.28F, 0.06F, 0.22F, 0.075F, 0.28F, 0.14F);
        pose.popPose();
    }

    private void stalkerGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        stalkerBodyPivot(pose);
        float coil = action(WildAnomalyEntity.AnimState.WINDUP, 12.0F);
        float beat = 0.88F + 0.22F * (float) Math.pow(Math.max(0.0F, Mth.sin(age * 0.24F)), 2.0D);
        // 胸腔脉冲血核
        glowBox(pose, vc, 0xFFFF3240, 0.0F, -0.02F, 0.44F, 0.16F * beat, 0.16F * beat, 0.08F);
        // 兽首琥珀凶瞳
        pose.pushPose();
        pose.translate(0.0F, 0.18F, 0.52F);
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch - 10.0F * coil));
        glowBox(pose, vc, coil > 0.2F ? 0xFFFF4040 : 0xFFFFAE3A, -0.11F, 0.07F, 0.28F, 0.065F, 0.055F, 0.04F);
        glowBox(pose, vc, coil > 0.2F ? 0xFFFF4040 : 0xFFFFAE3A, 0.11F, 0.07F, 0.28F, 0.065F, 0.055F, 0.04F);
        pose.popPose();
        // 尾端发光血晶刺刃（跟随 4 节尾链末端）
        pose.pushPose();
        pose.translate(0.0F, 0.06F, -0.46F);
        for (int seg = 0; seg < 4; seg++) {
            float sway = Mth.sin(age * 0.22F - seg * 0.85F) * (10.0F + 12.0F * coil);
            pose.mulPose(Axis.YP.rotationDegrees(sway));
            pose.mulPose(Axis.XP.rotationDegrees(14.0F + seg * 5.0F));
            pose.translate(0.0F, 0.0F, -0.21F);
        }
        glowBox(pose, vc, 0xFFFF3E4A, 0.0F, 0.0F, -0.08F, 0.10F, 0.10F, 0.22F, 0.0F, 0.0F, 45.0F);
        pose.popPose();
        pose.popPose();
    }

    // ==================== 3. 星仪哨灯 (ASTROLABE_SENTINEL — 三环陀螺仪星瞳) ====================

    private void renderAstrolabeSentinel(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer obsidian = buffers.getBuffer(RenderType.entitySolid(MAGIC_OBSIDIAN));
        sentinelObsidian(pose, obsidian);
        VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
        sentinelGold(pose, gold);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        sentinelGlow(pose, glow);
    }

    private float sentinelCharge() {
        float windup = action(WildAnomalyEntity.AnimState.WINDUP, 14.0F);
        float cast = action(WildAnomalyEntity.AnimState.CAST_BEAM, 10.0F);
        return Math.max(windup, cast > 0.0F ? 1.0F - cast * 0.5F : 0.0F);
    }

    private void sentinelRoot(PoseStack pose) {
        float charge = sentinelCharge();
        float bob = Mth.sin(age * 0.095F) * 0.10F;
        pose.translate(0.0F, 0.92F + bob + 0.12F * charge, 0.0F);
    }

    private void sentinelObsidian(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        sentinelRoot(pose);
        float charge = sentinelCharge();
        // 中央浮空旋转紫曜石八面星核壳（随头部转动紧盯目标）
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        box(pose, vc, 0xFFE6DCFF, 0.0F, 0.0F, 0.0F, 0.36F, 0.36F, 0.34F, 0.0F, 0.0F, 45.0F);
        box(pose, vc, 0xFFD2C4F2, 0.0F, 0.25F, 0.0F, 0.14F, 0.14F, 0.14F, 0.0F, age * 2.4F, 0.0F);
        box(pose, vc, 0xFFD2C4F2, 0.0F, -0.25F, 0.0F, 0.14F, 0.14F, 0.14F, 0.0F, -age * 2.4F, 0.0F);
        pose.popPose();

        // 中层紫曜石 12 边形连续陀螺环（蓄力时三环自动对齐成同轴射线炮筒！）
        float midTiltX = Mth.lerp(charge, 54.0F, 90.0F);
        float midTiltZ = Mth.lerp(charge, -38.0F, 0.0F);
        continuousRing(pose, vc, 0xFFE8DCFF, 0.56F, midTiltZ, midTiltX, -age * (2.2F + 4.5F * charge), 0.045F, false, 0);

        // 4 枚环绕悬浮紫曜石导能羽棱（蓄力/发射时向前聚拢对准目标！）
        for (int i = 0; i < 4; i++) {
            float a = age * 0.045F + i * Mth.HALF_PI;
            float rad = Mth.lerp(charge, 0.94F, 0.62F);
            float vx = Mth.cos(a) * rad;
            float vy = Mth.sin(a) * rad * 0.65F;
            float vz = Mth.lerp(charge, 0.0F, 0.42F);
            pose.pushPose();
            pose.translate(vx, vy, vz);
            pose.mulPose(Axis.ZP.rotationDegrees(a * Mth.RAD_TO_DEG));
            box(pose, vc, 0xFFDFD2FA, 0.0F, 0.0F, 0.0F, 0.11F, 0.24F, 0.14F);
            pose.popPose();
        }
        pose.popPose();
    }

    private void sentinelGold(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        sentinelRoot(pose);
        float charge = sentinelCharge();
        // 外层辉金 12 边形连续陀螺环
        float outerTiltX = Mth.lerp(charge, 28.0F, 90.0F);
        float outerTiltZ = Mth.lerp(charge, 34.0F, 0.0F);
        continuousRing(pose, vc, 0xFFFFFFFF, 0.76F, outerTiltZ, outerTiltX, age * (1.5F + 3.8F * charge), 0.048F, false, 0);

        // 内层辉金 12 边形连续陀螺环
        float innerTiltX = Mth.lerp(charge, -62.0F, 90.0F);
        float innerTiltZ = Mth.lerp(charge, 24.0F, 0.0F);
        continuousRing(pose, vc, 0xFFFFF4D2, 0.39F, innerTiltZ, innerTiltX, age * (3.2F + 6.0F * charge), 0.036F, false, 0);
        pose.popPose();
    }

    private void sentinelGlow(PoseStack pose, VertexConsumer vc) {
        pose.pushPose();
        sentinelRoot(pose);
        float charge = sentinelCharge();
        float pulse = 0.90F + 0.18F * Mth.sin(age * (0.18F + 0.35F * charge));

        // 中央紧盯目标的全视星瞳核心（青紫双层发光晶面）
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(headPitch));
        glowBox(pose, vc, charge > 0.25F ? 0xFFA2F6FF : 0xFFD2A4FF, 0.0F, 0.0F, 0.19F,
                0.20F * pulse, 0.20F * pulse, 0.06F, 0.0F, 0.0F, 45.0F);
        glowBox(pose, vc, 0xFFFFFFFF, 0.0F, 0.0F, 0.23F, 0.06F, 0.15F * (1.0F + charge * 0.4F), 0.04F);
        pose.popPose();

        // 外环与中环发光符文晶点
        float outerTiltX = Mth.lerp(charge, 28.0F, 90.0F);
        float outerTiltZ = Mth.lerp(charge, 34.0F, 0.0F);
        continuousRing(pose, vc, 0xFF8CF2FF, 0.76F, outerTiltZ, outerTiltX, age * (1.5F + 3.8F * charge), 0.095F, true, 3);

        float midTiltX = Mth.lerp(charge, 54.0F, 90.0F);
        float midTiltZ = Mth.lerp(charge, -38.0F, 0.0F);
        continuousRing(pose, vc, 0xFFD8AEFF, 0.56F, midTiltZ, midTiltX, -age * (2.2F + 4.5F * charge), 0.085F, true, 3);

        // 4 枚导能羽棱前端发光尖晶
        for (int i = 0; i < 4; i++) {
            float a = age * 0.045F + i * Mth.HALF_PI;
            float rad = Mth.lerp(charge, 0.94F, 0.62F);
            float vx = Mth.cos(a) * rad;
            float vy = Mth.sin(a) * rad * 0.65F;
            float vz = Mth.lerp(charge, 0.0F, 0.42F) + 0.09F;
            glowBox(pose, vc, (i % 2 == 0) ? 0xFF8EF0FF : 0xFFD6A8FF, vx, vy, vz,
                    0.08F * pulse, 0.08F * pulse, 0.08F * pulse, 45.0F, 0.0F, a * Mth.RAD_TO_DEG);
        }
        pose.popPose();
    }

    /** 严格切向衔接的 12 边形连续 3D 环（或间隔发射发光晶点）。 */
    private void continuousRing(PoseStack pose, VertexConsumer vc, int color, float radius,
                                float tiltZ, float tiltX, float spinDeg, float thickness,
                                boolean emissiveNodes, int nodeStep) {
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
                            0.0F, -angle * Mth.RAD_TO_DEG, 45.0F);
                }
            } else {
                box(pose, vc, color, rx, 0.0F, rz, thickness, thickness, chord,
                        0.0F, -angle * Mth.RAD_TO_DEG, 0.0F);
            }
        }
        pose.popPose();
    }

    static float counterRevealScale(WildAnomalyEntity.AnimState state, float animAge) {
        if (state != WildAnomalyEntity.AnimState.COUNTER_GRAFT) {
            return 1.0F;
        }
        float t = Mth.clamp(animAge / 12.0F, 0.0F, 1.0F);
        if (t < 0.65F) {
            float u = t / 0.65F;
            float eased = 1.0F - (1.0F - u) * (1.0F - u);
            return Mth.lerp(eased, 0.08F, 1.16F);
        }
        float u = (t - 0.65F) / 0.35F;
        return Mth.lerp(u * u, 1.16F, 1.0F);
    }

    /**
     * 维度反制精英外显：根据维度强行植入的 {@link WildAnomalyEntity.CounterModule}，在实体躯干/头顶
     * 叠加可见的 3D 反制改造器官（严格分 RenderType 单趟提交，零交叉打断）。
     */
    private void renderCounterOrganOverlay(PoseStack pose, MultiBufferSource buffers,
                                           WildAnomalyEntity.CounterModule module) {
        float mountY = switch (entity.anomalySpec()) {
            case SCRAP_STRIDER -> 0.54F;
            case OSSUARY_STALKER -> 0.78F;
            case ASTROLABE_SENTINEL -> 0.92F + Mth.sin(age * 0.095F) * 0.10F;
        };
        float crownY = switch (entity.anomalySpec()) {
            case SCRAP_STRIDER -> 1.04F;
            case OSSUARY_STALKER -> 1.32F;
            case ASTROLABE_SENTINEL -> 1.72F + Mth.sin(age * 0.095F) * 0.10F;
        };
        float pulse = 0.88F + 0.20F * Mth.sin(age * 0.24F);
        float reveal = counterRevealScale(entity.animState(), entity.animAge(partialTick));

        switch (module) {
            case SHATTER_CLAMP -> {
                // 维度反制·震荡阻断甲：背部双侧倾斜铜刺反震翼 + 满亮琥珀过载尖刺
                VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
                pose.pushPose();
                pose.translate(0.0F, mountY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                pose.translate(0.0F, -mountY, 0.0F);
                for (int side : new int[]{-1, 1}) {
                    box(pose, copper, 0xFFFFE6C4, side * 0.44F, mountY + 0.16F, -0.06F,
                            0.11F, 0.36F, 0.16F, -18.0F, 0.0F, side * -32.0F);
                }
                pose.popPose();
                VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
                pose.pushPose();
                pose.translate(0.0F, mountY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                pose.translate(0.0F, -mountY, 0.0F);
                for (int side : new int[]{-1, 1}) {
                    glowBox(pose, glow, 0xFFFFAE38, side * 0.54F, mountY + 0.32F, -0.10F,
                            0.11F * pulse, 0.18F * pulse, 0.11F * pulse, -18.0F, 0.0F, side * -32.0F);
                }
                pose.popPose();
            }
            case CLOT_NEEDLE -> {
                // 维度反制·凝血骨枷：侧肩强固铜骨钳 + 双枚青红双色止血晶针
                VertexConsumer bone = buffers.getBuffer(RenderType.entitySolid(OSSIFIED_BONE));
                pose.pushPose();
                pose.translate(0.0F, mountY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                pose.translate(0.0F, -mountY, 0.0F);
                for (int side : new int[]{-1, 1}) {
                    box(pose, bone, 0xFFF2E4C4, side * 0.42F, mountY + 0.08F, 0.10F,
                            0.10F, 0.30F, 0.12F, 16.0F, 0.0F, side * -24.0F);
                }
                pose.popPose();
                VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
                pose.pushPose();
                pose.translate(0.0F, mountY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                pose.translate(0.0F, -mountY, 0.0F);
                for (int side : new int[]{-1, 1}) {
                    glowBox(pose, glow, 0xFF3EF2C8, side * 0.48F, mountY + 0.24F, 0.16F,
                            0.085F * pulse, 0.22F * pulse, 0.085F * pulse, 16.0F, 0.0F, side * -24.0F);
                    glowBox(pose, glow, 0xFFFF3848, side * 0.46F, mountY + 0.04F, 0.12F,
                            0.095F * pulse, 0.095F * pulse, 0.095F * pulse);
                }
                pose.popPose();
            }
            case ARCANE_DAMPENER -> {
                // 维度反制·抑魔星环：头顶倾斜逆旋 12 边形辉金抑魔冠环 + 紫晶抑魔节点
                VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
                pose.pushPose();
                pose.translate(0.0F, crownY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                continuousRing(pose, gold, 0xFFFFFFFF, 0.46F, 14.0F, -12.0F, -age * 3.0F, 0.042F, false, 0);
                pose.popPose();
                VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
                pose.pushPose();
                pose.translate(0.0F, crownY, 0.0F);
                pose.scale(reveal, reveal, reveal);
                continuousRing(pose, glow, 0xFFC88EFF, 0.46F, 14.0F, -12.0F, -age * 3.0F, 0.095F * pulse, true, 3);
                pose.popPose();
            }
            case NONE -> {
            }
        }
    }

    // ==================== 基础几何原语 ====================

    private void box(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                     float sx, float sy, float sz) {
        box(pose, vc, color, x, y, z, sx, sy, sz, 0.0F, 0.0F, 0.0F);
    }

    private void box(PoseStack pose, VertexConsumer vc, int color, float x, float y, float z,
                     float sx, float sy, float sz, float rx, float ry, float rz) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, light, tint(color), sx, sy, sz, normal);
        pose.popPose();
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
}
