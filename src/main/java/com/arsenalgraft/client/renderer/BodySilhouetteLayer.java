package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * 玩家第三人称全身 6 区动态改造外显层（躯干 / 头 / 双臂 / 双腿 + 8 种标志性器官立体外挂）。
 *
 * <p>全部使用正方 32×32 高清像素材质与自发光晶面（杜绝 32×256 条带拉伸），严格按 RenderType
 * 分 5 个批次单趟提交，绝不触发 {@code Not building!}；所有动态外挂随奔跑、腾空、低血心跳与
 * 挥击实时驱动，让玩家装上不同器官后在全身轮廓与动态动作上立刻呈现出独一无二的改造体态。</p>
 */
public final class BodySilhouetteLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public enum SilhouetteCategory { MECHANICAL, FLESH, SENSOR, MOBILITY, ARCANE }

    /** 标志性器官专属外显：装入对应功能器官时在身体专属锚点长出可动立体工程部件。 */
    public enum SignatureGraft {
        ANTIGRAVITY_PENDULUM,
        TESLA_COILS,
        PLEURA_RIBSHIELD,
        ECHO_HALO,
        HEART_PUMP,
        STEAM_TURBINE,
        SENSOR_ANTENNAE,
        COMPASS_BUCKLE,
        COUNTER_SHATTER_CLAMP,
        COUNTER_CLOT_NEEDLE,
        COUNTER_ARCANE_DAMPENER
    }

    static final ResourceLocation TEX_MECH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_cast_iron.png");
    static final ResourceLocation TEX_COPPER = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/flesh_copper_clamp.png");
    static final ResourceLocation TEX_FLESH = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/flesh_ossified_bone.png");
    static final ResourceLocation TEX_MAGIC = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/magic_arcane_gold.png");
    static final ResourceLocation TEX_EMISSIVE = WorldVfxRenderer.TEX_FACET;
    private static final int FULL_BRIGHT = 0x00F000F0;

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
        if (slot == SlotType.LEGS || slot == SlotType.FEET
                || id.contains("inertial") || id.contains("antigravity") || id.contains("arcane_sprint")
                || id.contains("pendulum") || id.contains("propulsion") || id.contains("speed_boost")) {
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

    public static EnumSet<SignatureGraft> classifySignatures(Iterable<InstalledModification> modifications) {
        EnumSet<SignatureGraft> sigs = EnumSet.noneOf(SignatureGraft.class);
        for (InstalledModification mod : modifications) {
            if (mod == null || !mod.isActive()) continue;
            String id = mod.getTemplateId().getPath().toLowerCase(Locale.ROOT);
            var template = mod.getTemplate();
            Set<String> tags = template == null ? Set.of() : template.getTags();
            if (id.contains("antigravity") || id.contains("pendulum")) sigs.add(SignatureGraft.ANTIGRAVITY_PENDULUM);
            if (id.contains("chain_arc") || id.contains("capacitor") || id.contains("thunderstrike") || tags.contains("capacitor")) {
                sigs.add(SignatureGraft.TESLA_COILS);
            }
            if (id.contains("territory_pleura") || id.contains("bulwark") || id.contains("ironhide") || tags.contains("control")) {
                sigs.add(SignatureGraft.PLEURA_RIBSHIELD);
            }
            if (id.contains("echo") || id.contains("chrono")) sigs.add(SignatureGraft.ECHO_HALO);
            if (id.contains("blood_") || id.contains("grudge") || id.contains("devour") || id.contains("heart")) {
                if (!id.contains("return_compass")) sigs.add(SignatureGraft.HEART_PUMP);
            }
            if (id.contains("cooling") || id.contains("ember") || id.contains("vent") || tags.contains("steam")) {
                sigs.add(SignatureGraft.STEAM_TURBINE);
            }
            if (id.contains("whisker") || id.contains("owl_eye") || id.contains("stethoscope") || id.contains("hunter_ear")) {
                sigs.add(SignatureGraft.SENSOR_ANTENNAE);
            }
            if (id.contains("return_compass") || id.contains("lodestone") || tags.contains("memorial")) {
                sigs.add(SignatureGraft.COMPASS_BUCKLE);
            }
            if (id.contains("counter_shatter_clamp")) sigs.add(SignatureGraft.COUNTER_SHATTER_CLAMP);
            if (id.contains("counter_clot_needle")) sigs.add(SignatureGraft.COUNTER_CLOT_NEEDLE);
            if (id.contains("counter_arcane_dampener")) sigs.add(SignatureGraft.COUNTER_ARCANE_DAMPENER);
        }
        return sigs;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || player.isSpectator()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) return;
        Collection<InstalledModification> mods = RemotePlayerModifications.view(player).getAllModifications();
        Set<SilhouetteCategory> categories = classify(mods);
        Set<SignatureGraft> signatures = classifySignatures(mods);
        if (categories.isEmpty() && signatures.isEmpty()) return;

        boolean sprinting = player.isSprinting();
        boolean airborne = !player.onGround() && !player.isInWater();
        float hpRatio = player.getMaxHealth() > 0 ? Mth.clamp(player.getHealth() / player.getMaxHealth(), 0.0F, 1.0F) : 1.0F;
        float heartbeatSpeed = hpRatio < 0.60F ? 0.34F : 0.17F;
        float heartbeat = 1.0F + 0.18F * (float) Math.pow(Math.max(0.0F, Mth.sin(ageInTicks * heartbeatSpeed)), 3.0D);
        float pendulumSwing = Mth.sin(limbSwing * 0.65F) * Math.min(1.0F, limbSwingAmount) * 26.0F
                + Mth.clamp((float) -player.getDeltaMovement().y * 32.0F, -22.0F, 22.0F)
                + Mth.sin(ageInTicks * 0.07F) * 5.0F;
        float turbineSpin = ageInTicks * (sprinting ? 14.0F : 4.5F) + limbSwing * 18.0F;
        int activeSynergies = com.arsenalgraft.synergy.SynergyBehavior.activeSynergyIds(player).size();

        // ==================== Pass 1: 暗钢机械装甲（躯干/肩甲/腿甲/手臂外护/线圈基座） ====================
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                || signatures.contains(SignatureGraft.TESLA_COILS) || signatures.contains(SignatureGraft.STEAM_TURBINE)
                || signatures.contains(SignatureGraft.PLEURA_RIBSHIELD) || categories.contains(SilhouetteCategory.SENSOR)) {
            VertexConsumer mechVc = buffers.getBuffer(RenderType.entitySolid(TEX_MECH));
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            if (categories.contains(SilhouetteCategory.MECHANICAL)) renderMechanicalBody(pose, mechVc, packedLight);
            if (categories.contains(SilhouetteCategory.MOBILITY)) renderMobilityPacks(pose, mechVc, packedLight);
            if (signatures.contains(SignatureGraft.TESLA_COILS)) renderTeslaBases(pose, mechVc, packedLight);
            if (signatures.contains(SignatureGraft.STEAM_TURBINE)) renderTurbineHousing(pose, mechVc, packedLight);
            if (signatures.contains(SignatureGraft.PLEURA_RIBSHIELD)) renderPleuraFrame(pose, mechVc, packedLight, ageInTicks);
            pose.popPose();

            if (categories.contains(SilhouetteCategory.SENSOR)) {
                pose.pushPose();
                getParentModel().head.translateAndRotate(pose);
                box(pose, mechVc, packedLight, 0xFFC2D0DC, 0.0F, -4.3F, -4.22F, 8.35F, 1.55F, 0.72F);
                pose.popPose();
            }
            if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)) {
                renderMechanicalLegs(pose, mechVc, packedLight, limbSwing, limbSwingAmount);
            }
            if (categories.contains(SilhouetteCategory.MECHANICAL)) {
                renderMechanicalArms(pose, mechVc, packedLight);
            }
        }

        // ==================== Pass 2: 暖铜液压/线圈/涡轮扇叶/感官触须/罗盘扣/反制铜翼 ====================
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                || categories.contains(SilhouetteCategory.SENSOR) || signatures.contains(SignatureGraft.TESLA_COILS)
                || signatures.contains(SignatureGraft.STEAM_TURBINE) || signatures.contains(SignatureGraft.HEART_PUMP)
                || signatures.contains(SignatureGraft.SENSOR_ANTENNAE) || signatures.contains(SignatureGraft.COMPASS_BUCKLE)
                || signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)
                || signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
            VertexConsumer copperVc = buffers.getBuffer(RenderType.entitySolid(TEX_COPPER));
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            if (categories.contains(SilhouetteCategory.MECHANICAL)) {
                box(pose, copperVc, packedLight, 0xFFE39A4A, -5.7F, 1.2F, 0.0F, 2.4F, 1.15F, 5.15F);
                box(pose, copperVc, packedLight, 0xFFE39A4A, 5.7F, 1.2F, 0.0F, 2.4F, 1.15F, 5.15F);
            }
            if (categories.contains(SilhouetteCategory.MOBILITY)) {
                box(pose, copperVc, packedLight, 0xFFE39A4A, -2.7F, 5.6F, 3.15F, 2.45F, 0.85F, 2.05F);
                box(pose, copperVc, packedLight, 0xFFE39A4A, 2.7F, 5.6F, 3.15F, 2.45F, 0.85F, 2.05F);
            }
            if (signatures.contains(SignatureGraft.TESLA_COILS)) renderTeslaWindings(pose, copperVc, packedLight);
            if (signatures.contains(SignatureGraft.STEAM_TURBINE)) renderTurbineBlades(pose, copperVc, packedLight, turbineSpin);
            if (signatures.contains(SignatureGraft.HEART_PUMP)) {
                box(pose, copperVc, packedLight, 0xFFD98A42, -1.5F, 3.8F, -2.45F, 0.65F, 2.4F, 0.7F);
                box(pose, copperVc, packedLight, 0xFFD98A42, 1.5F, 3.8F, -2.45F, 0.65F, 2.4F, 0.7F);
            }
            if (signatures.contains(SignatureGraft.COMPASS_BUCKLE)) {
                box(pose, copperVc, packedLight, 0xFFE4A94B, 0.0F, 9.6F, -2.35F, 2.8F, 2.8F, 0.65F);
            }
            if (signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)) {
                for (int side : new int[]{-1, 1}) {
                    pose.pushPose();
                    pushCounterShatterPivot(pose, side);
                    box(pose, copperVc, packedLight, 0xFFFFE6C4, 0.0F, -1.8F, 0.0F, 1.4F, 4.4F, 1.9F);
                    pose.popPose();
                }
            }
            if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
                for (int side : new int[]{-1, 1}) {
                    pose.pushPose();
                    pushCounterClotPivot(pose, side);
                    box(pose, copperVc, packedLight, 0xFFFFDEC0, 0.0F, -0.9F, 0.0F, 1.45F, 1.3F, 1.75F);
                    pose.popPose();
                }
            }
            pose.popPose();

            if (categories.contains(SilhouetteCategory.SENSOR) || signatures.contains(SignatureGraft.SENSOR_ANTENNAE)) {
                pose.pushPose();
                getParentModel().head.translateAndRotate(pose);
                renderSensorAntennae(pose, copperVc, packedLight, ageInTicks, signatures.contains(SignatureGraft.SENSOR_ANTENNAE));
                pose.popPose();
            }
            if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)) {
                renderLegPistons(pose, copperVc, packedLight, limbSwing, limbSwingAmount);
            }
        }

        // ==================== Pass 3: 血肉骨脊、胸肋、外置心囊、反制骨钳与腿部骨刺 ====================
        if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)
                || signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
            VertexConsumer fleshVc = buffers.getBuffer(RenderType.entitySolid(TEX_FLESH));
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            if (categories.contains(SilhouetteCategory.FLESH)) renderFleshBody(pose, fleshVc, packedLight, ageInTicks);
            if (signatures.contains(SignatureGraft.HEART_PUMP)) {
                // 随心跳缩放的胸前外置脉动血泵心囊
                pose.pushPose();
                pose.translate(0.0F, 3.8F / 16.0F, -2.55F / 16.0F);
                pose.scale(heartbeat, heartbeat, heartbeat);
                CuboidMeshEmitter.cube(pose.last(), fleshVc, packedLight, 0xFF9C1E26,
                        2.5F / 16.0F, 2.6F / 16.0F, 1.35F / 16.0F, normalScratch);
                pose.popPose();
            }
            if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
                for (int side : new int[]{-1, 1}) {
                    pose.pushPose();
                    pushCounterClotPivot(pose, side);
                    box(pose, fleshVc, packedLight, 0xFFF2E4C4, 0.0F, -1.5F, 0.0F, 1.2F, 3.8F, 1.4F);
                    pose.popPose();
                }
            }
            pose.popPose();
            if (categories.contains(SilhouetteCategory.FLESH)) {
                renderFleshLegsAndArms(pose, fleshVc, packedLight);
            }
        }

        // ==================== Pass 4: 奥术暗金符文环、失重悬摆架、抑魔星冠与腿部浮空足环 ====================
        if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ANTIGRAVITY_PENDULUM)
                || signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
            VertexConsumer magicVc = buffers.getBuffer(RenderType.entitySolid(TEX_MAGIC));
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            if (categories.contains(SilhouetteCategory.ARCANE)) renderArcaneBody(pose, magicVc, packedLight, ageInTicks);
            if (signatures.contains(SignatureGraft.ANTIGRAVITY_PENDULUM)) {
                renderPendulumFrame(pose, magicVc, packedLight, pendulumSwing);
            }
            pose.popPose();
            if (signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
                pose.pushPose();
                getParentModel().head.translateAndRotate(pose);
                pose.translate(0.0F, -9.8F / 16.0F, 1.0F / 16.0F);
                renderCounterCrownRing(pose, magicVc, packedLight, 0xFFFFFFFF,
                        5.4F / 16.0F, 14.0F, -12.0F, -ageInTicks * 3.0F, 0.55F / 16.0F, false, 0);
                pose.popPose();
            }
            if (categories.contains(SilhouetteCategory.ARCANE)) {
                renderArcaneLegsAndArms(pose, magicVc, packedLight, ageInTicks);
            }
        }

        // ==================== Pass 5: 全身立体自发光晶核与能流（emissiveSolid 满亮，白昼洞穴皆锐利！） ====================
        VertexConsumer glowVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_EMISSIVE, true));
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        if (categories.contains(SilhouetteCategory.MECHANICAL)) {
            float p = 0.88F + 0.14F * Mth.sin(ageInTicks * 0.16F);
            glowBox(pose, glowVc, 0xFFFFB248, 0.0F, 4.8F, 3.05F, 1.6F * p, 2.0F * p, 0.55F);
        }
        if (signatures.contains(SignatureGraft.TESLA_COILS)) {
            float arc = 0.85F + 0.28F * Math.abs(Mth.sin(ageInTicks * 0.42F));
            for (int side : new int[]{-1, 1}) {
                glowBox(pose, glowVc, 0xFF6CEEFF, side * 4.55F, -3.1F, 2.85F, 1.35F * arc, 1.35F * arc, 1.35F * arc);
            }
        }
        if (signatures.contains(SignatureGraft.PLEURA_RIBSHIELD)) {
            float breathe = Mth.sin(ageInTicks * 0.12F) * 0.25F;
            for (int side : new int[]{-1, 1}) {
                glowBox(pose, glowVc, 0xFF5CE89A, side * (5.15F + breathe), 5.2F, 0.0F, 0.45F, 4.2F, 2.1F);
            }
        }
        if (signatures.contains(SignatureGraft.HEART_PUMP)) {
            int heartCol = hpRatio < 0.60F ? 0xFFFF3A48 : 0xFFE84852;
            glowBox(pose, glowVc, heartCol, 0.0F, 3.8F, -3.05F, 1.35F * heartbeat, 1.55F * heartbeat, 0.55F);
        }
        if (signatures.contains(SignatureGraft.STEAM_TURBINE)) {
            int heatCol = sprinting ? 0xFFFFA844 : 0xFFE87A32;
            glowBox(pose, glowVc, heatCol, 0.0F, 4.4F, 3.48F, 1.1F, 1.1F, 0.40F);
        }
        if (signatures.contains(SignatureGraft.ANTIGRAVITY_PENDULUM)) {
            pose.pushPose();
            pose.translate(0.0F, 9.8F / 16.0F, 3.45F / 16.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(pendulumSwing));
            pose.translate(0.0F, 3.5F / 16.0F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(ageInTicks * 4.5F));
            pose.mulPose(Axis.XP.rotationDegrees(45.0F));
            CuboidMeshEmitter.cube(pose.last(), glowVc, FULL_BRIGHT, 0xFF7BEBFF,
                    1.65F / 16.0F, 1.65F / 16.0F, 1.65F / 16.0F, normalScratch, true);
            pose.popPose();
        }
        if (signatures.contains(SignatureGraft.COMPASS_BUCKLE)) {
            pose.pushPose();
            pose.translate(0.0F, 9.6F / 16.0F, -2.72F / 16.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 3.0F));
            CuboidMeshEmitter.cube(pose.last(), glowVc, FULL_BRIGHT, 0xFF66EEFF,
                    0.55F / 16.0F, 2.0F / 16.0F, 0.35F / 16.0F, normalScratch, true);
            pose.popPose();
        }
        if (signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)) {
            float spikePulse = 0.88F + 0.20F * Mth.sin(ageInTicks * 0.24F);
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pushCounterShatterPivot(pose, side);
                glowBox(pose, glowVc, 0xFFFFAE38, 0.0F, -4.7F, 0.0F,
                        1.3F * spikePulse, 2.0F * spikePulse, 1.3F * spikePulse);
                pose.popPose();
            }
        }
        if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
            float needlePulse = 0.88F + 0.20F * Mth.sin(ageInTicks * 0.24F);
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pushCounterClotPivot(pose, side);
                glowBox(pose, glowVc, 0xFF3EF2C8, 0.0F, -4.4F, 0.0F,
                        0.95F * needlePulse, 2.6F * needlePulse, 0.95F * needlePulse);
                glowBox(pose, glowVc, 0xFFFF3848, 0.0F, -0.9F, -0.95F,
                        1.05F * needlePulse, 1.05F * needlePulse, 0.70F * needlePulse);
                pose.popPose();
            }
        }
        if (categories.contains(SilhouetteCategory.MOBILITY)) {
            float thrust = (sprinting || airborne) ? 1.45F : 0.85F;
            glowBox(pose, glowVc, 0xFF5DE7FF, -2.7F, 9.6F, 3.2F, 1.15F * thrust, 1.1F * thrust, 0.85F);
            glowBox(pose, glowVc, 0xFF5DE7FF, 2.7F, 9.6F, 3.2F, 1.15F * thrust, 1.1F * thrust, 0.85F);
        }
        if (activeSynergies >= 2) {
            int resColor = activeSynergies >= 4 ? 0xFFFFD86B : 0xFF5CE6F5;
            float bob = Mth.sin(ageInTicks * 0.12F) * (0.65F / 16.0F);
            float spin = ageInTicks * 3.2F;
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                pose.translate((side * 7.1F) / 16.0F, (-1.0F) / 16.0F + side * bob, 2.5F / 16.0F);
                pose.mulPose(Axis.YP.rotationDegrees(spin * side));
                pose.mulPose(Axis.ZP.rotationDegrees(side * 18.0F));
                CuboidMeshEmitter.cube(pose.last(), glowVc, FULL_BRIGHT, resColor,
                        1.65F / 16.0F, 2.95F / 16.0F, 1.65F / 16.0F, normalScratch, true);
                pose.popPose();
            }
        }
        pose.popPose();

        // 头部发光光学眼、后脑回响光环与抑魔星冠紫晶节点
        if (categories.contains(SilhouetteCategory.SENSOR) || signatures.contains(SignatureGraft.ECHO_HALO)
                || signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
            pose.pushPose();
            getParentModel().head.translateAndRotate(pose);
            if (categories.contains(SilhouetteCategory.SENSOR)) {
                float scanX = Mth.sin(ageInTicks * 0.16F) * 0.45F;
                glowBox(pose, glowVc, 0xFF66F4FF, -1.9F + scanX * 0.3F, -4.3F, -4.68F, 1.6F, 0.75F, 0.35F);
                glowBox(pose, glowVc, 0xFF66F4FF, 1.9F + scanX * 0.3F, -4.3F, -4.68F, 1.6F, 0.75F, 0.35F);
            }
            if (signatures.contains(SignatureGraft.ECHO_HALO)) {
                pose.pushPose();
                pose.translate(0.0F, -4.5F / 16.0F, 5.1F / 16.0F);
                pose.mulPose(Axis.XP.rotationDegrees(22.0F));
                pose.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 2.6F));
                for (int i = 0; i < 6; i++) {
                    float a = i * (Mth.TWO_PI / 6.0F);
                    pose.pushPose();
                    pose.translate(Mth.cos(a) * (4.4F / 16.0F), Mth.sin(a) * (4.4F / 16.0F), 0.0F);
                    pose.mulPose(Axis.ZP.rotation(a));
                    CuboidMeshEmitter.cube(pose.last(), glowVc, FULL_BRIGHT,
                            (i % 2 == 0) ? 0xFFD8B4FF : 0xFFFFD878,
                            1.15F / 16.0F, 0.65F / 16.0F, 0.65F / 16.0F, normalScratch, true);
                    pose.popPose();
                }
                pose.popPose();
            }
            if (signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
                float crownPulse = 0.90F + 0.18F * Mth.sin(ageInTicks * 0.24F);
                pose.pushPose();
                pose.translate(0.0F, -9.8F / 16.0F, 1.0F / 16.0F);
                renderCounterCrownRing(pose, glowVc, FULL_BRIGHT, 0xFFC88EFF,
                        5.4F / 16.0F, 14.0F, -12.0F, -ageInTicks * 3.0F,
                        (1.25F / 16.0F) * crownPulse, true, 3);
                pose.popPose();
            }
            pose.popPose();
        }

        // 足部推进尾焰（疾跑/腾空时高亮拉长！）
        if (categories.contains(SilhouetteCategory.MOBILITY)) {
            float flame = (sprinting || airborne) ? 1.55F : 0.70F;
            for (int side : new int[]{-1, 1}) {
                pose.pushPose();
                (side < 0 ? getParentModel().rightLeg : getParentModel().leftLeg).translateAndRotate(pose);
                glowBox(pose, glowVc, 0xFF5CE6F5, 0.0F, 10.2F, 2.35F, 1.35F, 1.2F * flame, 0.65F * flame);
                pose.popPose();
            }
        }
    }

    // ==================== 分区固体部件绘制 ====================

    private void renderMechanicalBody(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFFD4E0EC, 0.0F, 4.8F, 2.45F, 6.2F, 7.2F, 0.85F);
        box(pose, vc, light, 0xFFE6EFF6, 0.0F, 0.7F, 2.65F, 3.4F, 1.3F, 0.9F);
        box(pose, vc, light, 0xFFE6EFF6, 0.0F, 8.8F, 2.55F, 3.2F, 1.7F, 1.0F);
        box(pose, vc, light, 0xFFDCE6F0, -5.3F, 1.3F, 0.0F, 2.7F, 2.6F, 4.7F);
        box(pose, vc, light, 0xFFDCE6F0, 5.3F, 1.3F, 0.0F, 2.7F, 2.6F, 4.7F);
    }

    private void renderMobilityPacks(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFFD0DEE8, -2.7F, 7.4F, 2.95F, 2.1F, 3.6F, 1.55F);
        box(pose, vc, light, 0xFFD0DEE8, 2.7F, 7.4F, 2.95F, 2.1F, 3.6F, 1.55F);
    }

    private void renderTeslaBases(PoseStack pose, VertexConsumer vc, int light) {
        for (int side : new int[]{-1, 1}) {
            box(pose, vc, light, 0xFFD2DCE6, side * 4.55F, -0.8F, 2.85F, 1.35F, 3.5F, 1.35F);
        }
    }

    private void renderTeslaWindings(PoseStack pose, VertexConsumer vc, int light) {
        for (int side : new int[]{-1, 1}) {
            box(pose, vc, light, 0xFFFFEAD2, side * 4.55F, -1.9F, 2.85F, 1.85F, 0.65F, 1.85F);
            box(pose, vc, light, 0xFFFFDEC0, side * 4.55F, -0.7F, 2.85F, 1.85F, 0.65F, 1.85F);
        }
    }

    private void renderTurbineHousing(PoseStack pose, VertexConsumer vc, int light) {
        box(pose, vc, light, 0xFFC6D4E0, 0.0F, 4.4F, 2.95F, 3.3F, 3.3F, 0.80F);
    }

    private void renderTurbineBlades(PoseStack pose, VertexConsumer vc, int light, float spin) {
        pose.pushPose();
        pose.translate(0.0F, 4.4F / 16.0F, 3.38F / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(spin));
        CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFFFEDD6, 2.9F / 16.0F, 0.60F / 16.0F, 0.30F / 16.0F, normalScratch);
        CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFFFEDD6, 0.60F / 16.0F, 2.9F / 16.0F, 0.30F / 16.0F, normalScratch);
        pose.popPose();
    }

    private void renderPleuraFrame(PoseStack pose, VertexConsumer vc, int light, float age) {
        float breathe = Mth.sin(age * 0.12F) * 0.25F;
        for (int side : new int[]{-1, 1}) {
            box(pose, vc, light, 0xFF2A3B36, side * (4.75F + breathe), 5.2F, 0.0F, 0.75F, 5.2F, 3.1F);
        }
    }

    private void renderMechanicalLegs(PoseStack pose, VertexConsumer vc, int light, float limbSwing, float limbAmt) {
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightLeg : getParentModel().leftLeg).translateAndRotate(pose);
            // 膝甲与小腿重装护胫（近白直出铸铁拉丝原色！）
            box(pose, vc, light, 0xFFE6EEF6, 0.0F, 5.1F, -2.15F, 3.6F, 2.1F, 0.72F);
            box(pose, vc, light, 0xFFCFDCE8, 0.0F, 8.6F, 0.0F, 4.55F, 4.3F, 4.55F);
            pose.popPose();
        }
    }

    private void renderLegPistons(PoseStack pose, VertexConsumer vc, int light, float limbSwing, float limbAmt) {
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightLeg : getParentModel().leftLeg).translateAndRotate(pose);
            float compress = Mth.sin(limbSwing * 0.66F + (side < 0 ? 0.0F : Mth.PI)) * limbAmt * 0.65F;
            // 外侧液压连杆随迈步伸缩
            box(pose, vc, light, 0xFFFFEED4, side * 2.35F, 6.8F + compress, 0.2F, 0.72F, 5.3F, 0.95F);
            box(pose, vc, light, 0xFFFFDFC0, 0.0F, 10.6F, 0.0F, 4.72F, 0.95F, 4.72F);
            pose.popPose();
        }
    }

    private void renderMechanicalArms(PoseStack pose, VertexConsumer vc, int light) {
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightArm : getParentModel().leftArm).translateAndRotate(pose);
            float cx = side * 1.0F;
            box(pose, vc, light, 0xFFD8E4EE, cx, 6.2F, 0.0F, 4.55F, 3.7F, 4.55F);
            pose.popPose();
        }
    }

    private void renderSensorAntennae(PoseStack pose, VertexConsumer vc, int light, float age, boolean upgraded) {
        for (int side : new int[]{-1, 1}) {
            float twitch = Mth.sin(age * 0.17F + side * 1.4F) * (upgraded ? 9.0F : 4.0F);
            pose.pushPose();
            pose.translate((side * 4.45F) / 16.0F, -5.2F / 16.0F, -1.2F / 16.0F);
            pose.mulPose(Axis.XP.rotationDegrees(-24.0F + twitch));
            pose.mulPose(Axis.ZP.rotationDegrees(side * 14.0F));
            CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFE39A4A,
                    0.55F / 16.0F, (upgraded ? 5.2F : 3.4F) / 16.0F, 0.55F / 16.0F, normalScratch);
            pose.popPose();
        }
    }

    private void renderFleshBody(PoseStack pose, VertexConsumer vc, int light, float age) {
        float breathe = Mth.sin(age * 0.15F) * 0.22F;
        box(pose, vc, light, 0xFFE6D6BA, 0.0F, 5.2F, 2.35F, 1.85F, 8.6F, 0.9F);
        box(pose, vc, light, 0xFFD6C3A1, -(2.5F + breathe), 2.0F, 2.4F, 2.8F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, 2.5F + breathe, 2.0F, 2.4F, 2.8F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, -(2.2F + breathe), 4.6F, 2.4F, 2.4F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, 2.2F + breathe, 4.6F, 2.4F, 2.4F, 0.95F, 0.8F);
        box(pose, vc, light, 0xFFD6C3A1, -(1.8F + breathe), 7.2F, 2.4F, 1.8F, 0.9F, 0.75F);
        box(pose, vc, light, 0xFFD6C3A1, 1.8F + breathe, 7.2F, 2.4F, 1.8F, 0.9F, 0.75F);
        box(pose, vc, light, 0xFF8E2428, -3.1F, 2.6F, -2.18F, 1.4F, 4.6F, 0.45F);
        box(pose, vc, light, 0xFF8E2428, 3.1F, 2.6F, -2.18F, 1.4F, 4.6F, 0.45F);
    }

    private void renderFleshLegsAndArms(PoseStack pose, VertexConsumer vc, int light) {
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightLeg : getParentModel().leftLeg).translateAndRotate(pose);
            box(pose, vc, light, 0xFFE4D4B8, 0.0F, 5.8F, 2.25F, 1.1F, 3.4F, 0.95F);
            box(pose, vc, light, 0xFF8E2428, 0.0F, 8.4F, 0.0F, 4.45F, 1.3F, 4.45F);
            pose.popPose();
        }
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightArm : getParentModel().leftArm).translateAndRotate(pose);
            box(pose, vc, light, 0xFFE4D4B8, side * 3.25F, 5.8F, 0.0F, 0.85F, 4.6F, 1.4F);
            pose.popPose();
        }
    }

    private void renderArcaneBody(PoseStack pose, VertexConsumer vc, int light, float age) {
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

    private void renderPendulumFrame(PoseStack pose, VertexConsumer vc, int light, float swingDeg) {
        // 腰后失重悬摆支架 + 摆杆
        box(pose, vc, light, 0xFFD4B254, 0.0F, 9.6F, 2.85F, 4.2F, 1.1F, 1.2F);
        pose.pushPose();
        pose.translate(0.0F, 9.8F / 16.0F, 3.45F / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(swingDeg));
        box(pose, vc, light, 0xFFE5C468, 0.0F, 1.7F, 0.0F, 0.6F, 3.2F, 0.6F);
        pose.popPose();
    }

    private void renderArcaneLegsAndArms(PoseStack pose, VertexConsumer vc, int light, float age) {
        for (int side : new int[]{-1, 1}) {
            pose.pushPose();
            (side < 0 ? getParentModel().rightLeg : getParentModel().leftLeg).translateAndRotate(pose);
            pose.translate(0.0F, 9.2F / 16.0F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(age * 2.2F * side));
            box(pose, vc, light, 0xFFD4B254, 0.0F, 0.0F, 0.0F, 4.85F, 0.8F, 4.85F);
            pose.popPose();
        }
    }

    private void renderCounterCrownRing(PoseStack pose, VertexConsumer vc, int light, int color,
                                        float radius, float tiltZ, float tiltX, float spinDeg,
                                        float thickness, boolean emissiveNodes, int nodeStep) {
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
                    pose.pushPose();
                    pose.translate(rx, 0.0F, rz);
                    pose.mulPose(Axis.YP.rotationDegrees(-angle * Mth.RAD_TO_DEG));
                    pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
                    CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color,
                            thickness, thickness, thickness, normalScratch, true);
                    pose.popPose();
                }
            } else {
                pose.pushPose();
                pose.translate(rx, 0.0F, rz);
                pose.mulPose(Axis.YP.rotationDegrees(-angle * Mth.RAD_TO_DEG));
                CuboidMeshEmitter.cube(pose.last(), vc, light, color,
                        thickness, thickness, chord, normalScratch);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** 共享枢轴：PlayerModel.body 坐标系 +Y 向下，+side*32° Z 旋转将本地 -Y 翼尖严格向外上方展开。 */
    private static void pushCounterShatterPivot(PoseStack pose, int side) {
        pose.translate((side * 4.4F) / 16.0F, 2.8F / 16.0F, 2.8F / 16.0F);
        pose.mulPose(Axis.XP.rotationDegrees(18.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 32.0F));
    }

    /** 共享枢轴：PlayerModel.body 坐标系 +Y 向下，+side*24° Z / -16° X 将骨钳与晶针向外后上方展开。 */
    private static void pushCounterClotPivot(PoseStack pose, int side) {
        pose.translate((side * 4.6F) / 16.0F, 2.8F / 16.0F, -0.4F / 16.0F);
        pose.mulPose(Axis.XP.rotationDegrees(-16.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 24.0F));
    }

    private void box(PoseStack pose, VertexConsumer vc, int light, int color,
                     float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        CuboidMeshEmitter.cube(pose.last(), vc, light, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, normalScratch);
        pose.popPose();
    }

    private void glowBox(PoseStack pose, VertexConsumer vc, int color,
                         float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, normalScratch, true);
        pose.popPose();
    }
}
