package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArrowGripClient;
import com.arsenalgraft.client.ClientBodySignalTracker;
import com.arsenalgraft.client.renderer.BodySilhouetteLayer.SignatureGraft;
import com.arsenalgraft.client.renderer.BodySilhouetteLayer.SilhouetteCategory;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.equipment.EquipmentAxiom;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.network.BodySignalEventPacket.EventKind;
import com.arsenalgraft.network.EquipmentAxiomPacket;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SpyglassItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Vector3f;

import java.util.Set;

/**
 * 第一人称全时活体改造前臂/腕箍外显渲染器。
 *
 * <p>空手时由 {@link RenderArmEvent} 绘制全段机械/血肉/奥术/反制前臂；持械时由
 * {@link RenderHandEvent} 在低外侧腕根处叠加简洁立体的改装腕箍（避开准星、手持武器与地图/望远镜），
 * 并在服务端确认释放主动技/反射弧后驱动 14 tick 发力动作脉冲。</p>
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
        float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float age = player.tickCount + pt;
        var impulse = ClientBodySignalTracker.impulse(player, pt);
        float mechImp = impulse != null && (impulse.kind() == EventKind.SKILL_CAST_MECH
                || impulse.kind() == EventKind.COUNTER_TRIGGER) ? impulse.strength() : 0.0F;
        float fleshImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_FLESH ? impulse.strength() : 0.0F;
        float arcaneImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_ARCANE ? impulse.strength() : 0.0F;
        float phaseImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_PHASE ? impulse.strength() : 0.0F;
        float counterImp = impulse != null && impulse.kind() == EventKind.COUNTER_TRIGGER ? impulse.strength() : 0.0F;

        boolean gripping = ArrowGripClient.isReaching(player) || ArrowGripClient.isHoldingArrow(player);
        float recoil = ArrowGripClient.throwRecoilProgress(player, pt);
        float hpRatio = player.getMaxHealth() > 0 ? Mth.clamp(player.getHealth() / player.getMaxHealth(), 0.0F, 1.0F) : 1.0F;
        float swingWave = player.swinging ? Mth.sin(player.getAttackAnim(pt) * Mth.PI) : 0.0F;
        float pistonSlide = (gripping ? 0.85F : 0.0F) + swingWave * 1.1F + mechImp * 1.85F;
        float needleLunge = swingWave * 1.35F + fleshImp * 2.1F + counterImp * 0.9F;
        float wingFlare = (player.isSprinting() || !player.onGround() ? 0.35F : 0.0F) + phaseImp * 1.4F;

        pose.pushPose();
        if (gripping) {
            float hum = 0.004F * Mth.sin(age * 0.45F);
            pose.translate(outerSign * -0.024F, -0.032F + hum, -0.065F);
        } else if (recoil > 0.001F) {
            pose.translate(0.0F, 0.025F * recoil, 0.055F * recoil);
        }
        pose.translate(pivotX / 16.0F, pivotY / 16.0F, 0.0F);

        // Pass 1: 亮金属铸铁前臂护袖 & 光学腕表壳（近白直出防止二次乘黑！）
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                || categories.contains(SilhouetteCategory.SENSOR) || signatures.contains(SignatureGraft.MOUNTAIN_SURVEY)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MECH));
            if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                    || signatures.contains(SignatureGraft.MOUNTAIN_SURVEY)) {
                box(pose, vc, light, 0xFFDCE6EE, armCenterX, 5.2F, 0.0F, armW + 0.65F, 5.2F, 4.65F);
                box(pose, vc, light, 0xFFE6EFF6, armCenterX, 8.9F, -2.15F, armW + 0.35F, 1.6F, 0.65F);
            }
            if (categories.contains(SilhouetteCategory.SENSOR)) {
                // 光学腕表表壳
                box(pose, vc, light, 0xFFDCE6EE, armCenterX + outerSign * (armW * 0.5F + 0.30F),
                        8.3F, -0.6F, 0.72F, 2.0F, 2.1F);
            }
        }

        // Pass 2: 暖铜双箍圈、可伸缩液压活塞连杆、震荡反甲双铜刺与腕部罗盘
        if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                || signatures.contains(SignatureGraft.TESLA_COILS)
                || signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)
                || signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)
                || signatures.contains(SignatureGraft.COMPASS_BUCKLE)
                || signatures.contains(SignatureGraft.VITAL_CHAMBER)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_COPPER));
            if (categories.contains(SilhouetteCategory.MECHANICAL) || categories.contains(SilhouetteCategory.MOBILITY)
                    || signatures.contains(SignatureGraft.TESLA_COILS)) {
                box(pose, vc, light, 0xFFE39A4A, armCenterX, 7.6F, 0.0F, armW + 0.95F, 1.35F, 4.95F);
                box(pose, vc, light, 0xFFC47832, armCenterX, 2.7F, 0.0F, armW + 0.85F, 1.15F, 4.85F);
                box(pose, vc, light, 0xFFD9954A, armCenterX + outerSign * (armW * 0.5F + 0.45F),
                        5.6F + pistonSlide, -0.3F, 0.70F, 6.2F, 1.05F);
            }
            if (signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)) {
                // 前臂外侧双铜刺护板
                float shift = outerSign * (armW * 0.5F + 0.62F + mechImp * 0.35F);
                box(pose, vc, light, 0xFFFFE6C4, shift, 6.4F + mechImp * 0.8F, -0.95F, 0.82F, 4.2F, 1.15F);
                box(pose, vc, light, 0xFFFFDEC0, shift, 5.8F + mechImp * 0.8F, 0.95F, 0.82F, 3.8F, 1.15F);
            }
            if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
                // 腕部铜骨钳夹座
                box(pose, vc, light, 0xFFFFDEC0, armCenterX, 7.2F, -2.25F, armW * 0.82F, 1.25F, 0.95F);
            }
            if (signatures.contains(SignatureGraft.COMPASS_BUCKLE)) {
                // 腕部罗盘底座
                box(pose, vc, light, 0xFFE4A94B, armCenterX, 8.2F, -2.42F, 2.2F, 2.2F, 0.58F);
            }
            if (signatures.contains(SignatureGraft.VITAL_CHAMBER)) {
                box(pose, vc, light, 0xFFFFDEC0, armCenterX + outerSign * (armW * 0.5F + 0.25F),
                        4.8F, 0.4F, 0.65F, 3.2F, 1.15F);
            }
        }

        // Pass 3: 血肉骨脊、肌腱束带与凝血骨钳
        if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)
                || signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_FLESH));
            if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)) {
                box(pose, vc, light, 0xFFE4D4B8, armCenterX + outerSign * (armW * 0.5F + 0.25F),
                        5.8F + fleshImp * 1.1F, 0.0F, 0.85F, 5.8F, 1.7F);
                box(pose, vc, light, 0xFF8E2428, armCenterX, 6.5F, 0.0F, armW + 0.55F, 1.1F, 4.55F);
                box(pose, vc, light, 0xFF8E2428, armCenterX, 4.1F, 0.0F, armW + 0.55F, 1.0F, 4.55F);
            }
            if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
                box(pose, vc, light, 0xFFF2E4C4, armCenterX - 0.85F, 8.2F + needleLunge, -2.35F, 0.72F, 2.8F, 0.72F);
                box(pose, vc, light, 0xFFF2E4C4, armCenterX + 0.85F, 8.2F + needleLunge, -2.35F, 0.72F, 2.8F, 0.72F);
            }
        }

        // Pass 4: 奥术暗金浮空旋腕环、分段抑魔棱镜环与折翼棱鳍
        if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ECHO_HALO)
                || signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)
                || signatures.contains(SignatureGraft.COUNTER_WING_SHEAR)
                || signatures.contains(SignatureGraft.AETHER_ASTROLABE)) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MAGIC));
            float spinRate = 2.4F + arcaneImp * 11.0F;
            if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ECHO_HALO)
                    || signatures.contains(SignatureGraft.AETHER_ASTROLABE)) {
                pose.pushPose();
                pose.translate(armCenterX / 16.0F, 7.0F / 16.0F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(age * spinRate * (right ? 1.0F : -1.0F)));
                CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFD4B254,
                        (armW + 1.1F) / 16.0F, 0.9F / 16.0F, 5.1F / 16.0F, NORMAL_SCRATCH);
                pose.popPose();
            }
            if (signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
                // 分段紫金抑魔棱镜环
                pose.pushPose();
                pose.translate(armCenterX / 16.0F, 5.4F / 16.0F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(-age * (3.2F + arcaneImp * 12.0F)));
                for (int i = 0; i < 6; i++) {
                    float a = i * (Mth.TWO_PI / 6.0F);
                    pose.pushPose();
                    pose.translate(Mth.cos(a) * ((armW * 0.5F + 1.05F) / 16.0F), 0.0F,
                            Mth.sin(a) * (3.3F / 16.0F));
                    pose.mulPose(Axis.YP.rotationDegrees(-a * Mth.RAD_TO_DEG));
                    CuboidMeshEmitter.cube(pose.last(), vc, light, (i % 2 == 0) ? 0xFFFFF0C8 : 0xFFC29BFF,
                            0.65F / 16.0F, 0.85F / 16.0F, 1.45F / 16.0F, NORMAL_SCRATCH);
                    pose.popPose();
                }
                pose.popPose();
            }
            if (signatures.contains(SignatureGraft.COUNTER_WING_SHEAR)) {
                // 腕侧双叉虚空折翼晶鳍
                float flareX = outerSign * (armW * 0.5F + 0.65F + wingFlare * 0.85F);
                pose.pushPose();
                pose.translate(flareX / 16.0F, 6.2F / 16.0F, 0.3F / 16.0F);
                pose.mulPose(Axis.ZP.rotationDegrees(outerSign * (18.0F + wingFlare * 28.0F)));
                CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFFFFFFF,
                        0.72F / 16.0F, 4.4F / 16.0F, 1.15F / 16.0F, NORMAL_SCRATCH);
                pose.translate((outerSign * 0.65F) / 16.0F, -0.9F / 16.0F, 0.4F / 16.0F);
                CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFDAB8FF,
                        0.58F / 16.0F, 3.2F / 16.0F, 0.85F / 16.0F, NORMAL_SCRATCH);
                pose.popPose();
            }
        }

        // Pass 5: 立体满亮自发光导轨/反制晶核/腕表/罗盘针
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(BodySilhouetteLayer.TEX_EMISSIVE, true));
        if (categories.contains(SilhouetteCategory.MECHANICAL) || gripping) {
            int col = gripping ? 0xFF5CE6F5 : (mechImp > 0.2F ? 0xFFFFE66B : 0xFFFFB248);
            glowBox(pose, glow, col, armCenterX, 7.6F, -2.55F, 1.5F + mechImp * 0.6F, 0.75F, 0.40F);
        }
        if (signatures.contains(SignatureGraft.TESLA_COILS)) {
            float arc = 0.85F + 0.25F * Math.abs(Mth.sin(age * 0.40F)) + mechImp * 0.45F;
            glowBox(pose, glow, 0xFF66F0FF,
                    armCenterX + outerSign * (armW * 0.5F + 0.58F), 5.4F, -0.3F, 0.45F * arc, 3.8F, 0.55F * arc);
        }
        if (signatures.contains(SignatureGraft.PLEURA_RIBSHIELD)) {
            glowBox(pose, glow, 0xFF5CE89A, armCenterX, 8.9F, -2.45F, armW * 0.65F, 0.55F, 0.35F);
        }
        if (categories.contains(SilhouetteCategory.SENSOR)) {
            float scan = 0.90F + 0.14F * Mth.sin(age * 0.28F);
            glowBox(pose, glow, 0xFF66F4FF, armCenterX + outerSign * (armW * 0.5F + 0.68F),
                    8.3F, -0.6F, 0.24F, 1.15F * scan, 1.25F * scan);
        }
        if (signatures.contains(SignatureGraft.COMPASS_BUCKLE)) {
            pose.pushPose();
            pose.translate(armCenterX / 16.0F, 8.2F / 16.0F, -2.76F / 16.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(age * 3.0F));
            CuboidMeshEmitter.cube(pose.last(), glow, FULL_BRIGHT, 0xFF66EEFF,
                    0.40F / 16.0F, 1.65F / 16.0F, 0.28F / 16.0F, NORMAL_SCRATCH, true);
            pose.popPose();
        }
        if (categories.contains(SilhouetteCategory.FLESH) || signatures.contains(SignatureGraft.HEART_PUMP)) {
            float rate = hpRatio < 0.60F ? 0.36F : 0.18F;
            float beat = 0.85F + 0.25F * Math.max(0.0F, Mth.sin(age * rate)) + fleshImp * 0.5F;
            glowBox(pose, glow, fleshImp > 0.2F ? 0xFFFF2438 : 0xFFFF4858,
                    armCenterX, 5.3F, -2.42F, 0.75F * beat, 2.4F, 0.35F);
        }
        if (categories.contains(SilhouetteCategory.ARCANE) || signatures.contains(SignatureGraft.ECHO_HALO)) {
            float flare = 1.0F + arcaneImp * 0.65F;
            glowBox(pose, glow, arcaneImp > 0.2F ? 0xFFF0C8FF : 0xFFD2A8FF,
                    armCenterX, 6.2F, -2.52F, 1.25F * flare, 0.65F * flare, 0.35F);
        }
        if (signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)) {
            float pulse = 0.90F + 0.18F * Mth.sin(age * 0.24F) + mechImp * 0.5F;
            glowBox(pose, glow, mechImp > 0.2F ? 0xFFFFEE72 : 0xFFFFAE38,
                    armCenterX + outerSign * (armW * 0.5F + 1.06F + mechImp * 0.35F),
                    6.2F + mechImp * 0.8F, 0.0F, 0.32F * pulse, 2.8F * pulse, 1.65F);
        }
        if (signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE)) {
            float pulse = 0.90F + 0.18F * Mth.sin(age * 0.24F) + fleshImp * 0.45F;
            glowBox(pose, glow, 0xFF3EF2C8, armCenterX - 0.85F, 9.7F + needleLunge, -2.35F,
                    0.46F * pulse, 1.25F * pulse, 0.46F * pulse);
            glowBox(pose, glow, 0xFFFF3848, armCenterX + 0.85F, 9.7F + needleLunge, -2.35F,
                    0.46F * pulse, 1.25F * pulse, 0.46F * pulse);
        }
        if (signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)) {
            float pulse = 0.90F + 0.18F * Mth.sin(age * 0.24F) + arcaneImp * 0.6F;
            glowBox(pose, glow, arcaneImp > 0.2F ? 0xFFF2D0FF : 0xFFC88EFF,
                    armCenterX, 5.4F, -3.35F, 1.2F * pulse, 0.65F * pulse, 0.36F);
        }
        if (signatures.contains(SignatureGraft.COUNTER_WING_SHEAR)) {
            float flareX = outerSign * (armW * 0.5F + 0.65F + wingFlare * 0.85F);
            float pulse = 0.92F + 0.18F * Mth.sin(age * 0.28F) + phaseImp * 0.65F;
            glowBox(pose, glow, phaseImp > 0.2F ? 0xFF7CF6FF : 0xFFC87AFF,
                    flareX, 8.8F, 0.3F, 0.58F * pulse, 1.65F * pulse, 0.72F * pulse);
        }

        pose.popPose();
    }

    @SubscribeEvent
    public static void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(event.getItemStack());
        if (imprint != null && imprint.axioms().contains(EquipmentAxiom.CRESCENT_WAVE)
                && event.getEntity().getAttackStrengthScale(0.5F) >= 0.9F) {
            PacketDistributor.sendToServer(EquipmentAxiomPacket.swingWave());
        }
    }

    /**
     * 持械不断袖 + 第一人称立体 3D 嫁接神兵外显：严格按 RenderType 单趟批处理，
     * 腕箍与嫁接武器构件在同一材质趟内顺序绘制（每张贴图最多一次 getBuffer）。
     */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null || player.isInvisible() || player.isSpectator()
                || player.isScoping() || player.isUsingItem()) {
            return;
        }
        if (event.getItemStack().isEmpty()) {
            return;
        }
        Item heldItem = event.getItemStack().getItem();
        if (heldItem instanceof MapItem || heldItem instanceof ShieldItem
                || heldItem instanceof BowItem || heldItem instanceof CrossbowItem
                || heldItem instanceof SpyglassItem) {
            return;
        }
        EquipmentGraft.ImprintV2 weaponGraft = EquipmentGraft.readV2(event.getItemStack());
        var mods = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        Set<SilhouetteCategory> categories = BodySilhouetteLayer.classify(mods);
        Set<SignatureGraft> signatures = BodySilhouetteLayer.classifySignatures(mods);
        boolean drawCuff = !categories.isEmpty() || !signatures.isEmpty();
        if (!drawCuff && weaponGraft == null) {
            return;
        }

        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;
        float pt = event.getPartialTick();
        float age = player.tickCount + pt;
        float swing = event.getSwingProgress();
        float swingArc = Mth.sin(Mth.sqrt(swing) * Mth.PI);
        float equip = event.getEquipProgress();

        var impulse = ClientBodySignalTracker.impulse(player, pt);
        float mechImp = impulse != null && (impulse.kind() == EventKind.SKILL_CAST_MECH
                || impulse.kind() == EventKind.COUNTER_TRIGGER) ? impulse.strength() : 0.0F;
        float fleshImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_FLESH ? impulse.strength() : 0.0F;
        float arcaneImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_ARCANE ? impulse.strength() : 0.0F;
        float phaseImp = impulse != null && impulse.kind() == EventKind.SKILL_CAST_PHASE ? impulse.strength() : 0.0F;

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();

        boolean cuffMech = drawCuff && (categories.contains(SilhouetteCategory.MECHANICAL)
                || categories.contains(SilhouetteCategory.MOBILITY)
                || signatures.contains(SignatureGraft.MOUNTAIN_SURVEY));
        boolean cuffCopper = drawCuff && (categories.contains(SilhouetteCategory.MECHANICAL)
                || signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)
                || signatures.contains(SignatureGraft.COMPASS_BUCKLE));
        boolean cuffFlesh = drawCuff && (categories.contains(SilhouetteCategory.FLESH)
                || signatures.contains(SignatureGraft.COUNTER_CLOT_NEEDLE));
        boolean cuffMagic = drawCuff && (categories.contains(SilhouetteCategory.ARCANE)
                || signatures.contains(SignatureGraft.COUNTER_ARCANE_DAMPENER)
                || signatures.contains(SignatureGraft.COUNTER_WING_SHEAR));

        var weaponRoute = weaponGraft == null ? null : weaponGraft.route();
        boolean weaponMech = weaponRoute == com.arsenalgraft.rift.RiftRitualRoute.MECHANICAL;
        boolean weaponFlesh = weaponRoute == com.arsenalgraft.rift.RiftRitualRoute.FLESH;
        boolean weaponMagic = weaponRoute == com.arsenalgraft.rift.RiftRitualRoute.MAGIC;

        // Pass 1: 铸铁机械（TEX_MECH 单次 getBuffer）
        if (cuffMech || weaponMech) {
            VertexConsumer mech = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MECH));
            if (cuffMech) {
                pushCuffPose(pose, side, equip, swingArc, mechImp, fleshImp);
                box(pose, mech, light, 0xFFDCE6EE, 0.0F, 0.0F, 0.0F, 3.2F, 1.55F, 2.8F);
                pose.popPose();
            }
            if (weaponMech) {
                pushWeaponPose(pose, side, equip, swingArc);
                box(pose, mech, light, 0xFFDCE6EE, -0.85F, 0.05F, 0.0F, 0.48F, 0.88F, 1.35F);
                box(pose, mech, light, 0xFFDCE6EE, 0.85F, 0.05F, 0.0F, 0.48F, 0.88F, 1.35F);
                pose.popPose();
            }
        }

        // Pass 2: 暖铜箍环（TEX_COPPER 单次 getBuffer）
        if (cuffCopper || weaponMech) {
            VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_COPPER));
            if (cuffCopper) {
                pushCuffPose(pose, side, equip, swingArc, mechImp, fleshImp);
                box(pose, copper, light, 0xFFFFE6C4, 0.0F, 0.72F, 0.0F, 3.45F, 0.65F, 3.05F);
                if (signatures.contains(SignatureGraft.COUNTER_SHATTER_CLAMP)) {
                    box(pose, copper, light, 0xFFFFDEC0, side * 1.9F, 0.35F + mechImp * 0.4F, 0.0F, 0.65F, 1.65F, 1.1F);
                }
                pose.popPose();
            }
            if (weaponMech) {
                pushWeaponPose(pose, side, equip, swingArc);
                box(pose, copper, light, 0xFFFFE6C4, 0.0F, 0.22F, -0.15F, 2.25F, 0.46F, 0.65F);
                pose.popPose();
            }
        }

        // Pass 3: 血肉筋骨（TEX_FLESH 单次 getBuffer）
        if (cuffFlesh || weaponFlesh) {
            VertexConsumer flesh = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_FLESH));
            if (cuffFlesh) {
                pushCuffPose(pose, side, equip, swingArc, mechImp, fleshImp);
                box(pose, flesh, light, 0xFFE6D6BA, side * 1.65F, 0.2F + fleshImp * 0.45F, 0.0F, 0.72F, 1.95F, 1.1F);
                box(pose, flesh, light, 0xFF8E2428, 0.0F, -0.35F, 0.0F, 3.15F, 0.75F, 2.75F);
                pose.popPose();
            }
            if (weaponFlesh) {
                pushWeaponPose(pose, side, equip, swingArc);
                box(pose, flesh, light, 0xFFE8D8BE, -0.78F, 0.18F, 0.0F, 0.46F, 1.15F, 0.72F);
                box(pose, flesh, light, 0xFFE8D8BE, 0.78F, 0.18F, 0.0F, 0.46F, 1.15F, 0.72F);
                box(pose, flesh, light, 0xFF9C242C, 0.0F, -0.05F, 0.0F, 1.95F, 0.48F, 1.05F);
                pose.popPose();
            }
        }

        // Pass 4: 奥术辉金（TEX_MAGIC 单次 getBuffer）
        if (cuffMagic || weaponMagic) {
            VertexConsumer magic = buffers.getBuffer(RenderType.entitySolid(BodySilhouetteLayer.TEX_MAGIC));
            if (cuffMagic) {
                pushCuffPose(pose, side, equip, swingArc, mechImp, fleshImp);
                pose.pushPose();
                pose.translate(0.0F, 0.04F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(age * (2.6F + arcaneImp * 10.0F) * side));
                CuboidMeshEmitter.cube(pose.last(), magic, light, 0xFFE5C468,
                        3.6F / 16.0F, 0.55F / 16.0F, 3.2F / 16.0F, NORMAL_SCRATCH);
                pose.popPose();
                if (signatures.contains(SignatureGraft.COUNTER_WING_SHEAR)) {
                    pose.pushPose();
                    pose.translate((side * (1.8F + phaseImp * 0.6F)) / 16.0F, 0.05F, 0.02F);
                    pose.mulPose(Axis.ZP.rotationDegrees(side * (-26.0F - phaseImp * 24.0F)));
                    CuboidMeshEmitter.cube(pose.last(), magic, light, 0xFFFFFFFF,
                            0.55F / 16.0F, 2.4F / 16.0F, 0.85F / 16.0F, NORMAL_SCRATCH);
                    pose.popPose();
                }
                pose.popPose();
            }
            if (weaponMagic) {
                pushWeaponPose(pose, side, equip, swingArc);
                pose.pushPose();
                pose.translate(0.0F, 0.06F, -0.04F);
                pose.mulPose(Axis.YP.rotationDegrees(age * (3.0F + swingArc * 9.0F) * side));
                CuboidMeshEmitter.cube(pose.last(), magic, light, 0xFFF2D27A,
                        2.75F / 16.0F, 0.42F / 16.0F, 2.55F / 16.0F, NORMAL_SCRATCH);
                pose.popPose();
                pose.popPose();
            }
        }

        // Pass 5: 满亮自发光护手能源芯与镶嵌菱形词条晶钻（TEX_EMISSIVE 单次 getBuffer，严丝合缝贴合护手上缘）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(BodySilhouetteLayer.TEX_EMISSIVE, true));
        if (drawCuff) {
            pushCuffPose(pose, side, equip, swingArc, mechImp, fleshImp);
            int glowColor = phaseImp > 0.2F ? 0xFF7CF6FF
                    : arcaneImp > 0.2F ? 0xFFEAB8FF
                    : fleshImp > 0.2F ? 0xFFFF3848
                    : mechImp > 0.2F ? 0xFFFFE66B
                    : categories.contains(SilhouetteCategory.MECHANICAL) ? 0xFFFFB248
                    : categories.contains(SilhouetteCategory.FLESH) ? 0xFFFF4858
                    : categories.contains(SilhouetteCategory.ARCANE) ? 0xFFC88EFF
                    : 0xFF5CE6F5;
            float glowBoost = 1.0F + Math.max(Math.max(mechImp, fleshImp), Math.max(arcaneImp, phaseImp)) * 0.55F;
            glowBox(pose, glow, glowColor, side * 1.45F, 0.35F, 0.8F, 0.55F * glowBoost, 0.48F * glowBoost, 0.55F);
            pose.popPose();
        }
        if (weaponGraft != null) {
            pushWeaponPose(pose, side, equip, swingArc);
            float flare = 1.0F + swingArc * 0.45F;
            switch (weaponGraft.route()) {
                case MECHANICAL -> glowBox(pose, glow, swingArc > 0.2F ? 0xFFFFEA70 : 0xFFFFB248,
                        0.0F, 0.42F, -0.18F, 1.35F * flare, 0.34F, 0.38F);
                case FLESH -> {
                    float beat = 0.90F + 0.14F * Math.max(0.0F, Mth.sin(age * 0.22F)) + swingArc * 0.30F;
                    glowBox(pose, glow, 0xFFFF3848, 0.0F, 0.35F, -0.18F, 0.62F * beat, 0.56F * beat, 0.42F);
                }
                case MAGIC -> glowBox(pose, glow, 0xFFC88EFF, 0.0F, 0.42F, -0.18F,
                        0.52F * flare, 0.52F * flare, 0.44F);
            }
            // 词条徽晶：严丝合缝镶嵌在护手顶缘的小巧菱形晶钻，杜绝悬空长条
            var axioms = weaponGraft.axioms();
            for (int i = 0; i < Math.min(3, axioms.size()); i++) {
                float offsetX = (i - (Math.min(3, axioms.size()) - 1) * 0.5F) * 0.65F;
                glowDiamond(pose, glow, axioms.get(i).colorRgb(), offsetX, 0.68F, -0.18F, 0.38F, 0.42F, 0.38F);
            }
            pose.popPose();
        }
    }

    private static void glowDiamond(PoseStack pose, VertexConsumer vc, int color,
                                    float cx, float cy, float cz, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(cx / 16.0F, cy / 16.0F, cz / 16.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color,
                sx / 16.0F, sy / 16.0F, sz / 16.0F, NORMAL_SCRATCH, true);
        pose.popPose();
    }

    private static void pushCuffPose(PoseStack pose, float side, float equip, float swingArc,
                                     float mechImp, float fleshImp) {
        pose.pushPose();
        pose.translate(side * (0.48F + swingArc * 0.03F),
                -0.40F - equip * 0.24F - swingArc * 0.04F + (mechImp + fleshImp) * 0.025F,
                -0.66F - swingArc * 0.06F - (mechImp + fleshImp) * 0.03F);
        pose.mulPose(Axis.YP.rotationDegrees(side * (-26.0F - swingArc * 12.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(14.0F + swingArc * 18.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 12.0F));
    }

    /** 紧贴剑柄腕箍底座上方 +0.03F 的护手锚点，避免任何悬空漂浮。 */
    private static void pushWeaponPose(PoseStack pose, float side, float equip, float swingArc) {
        pose.pushPose();
        pose.translate(side * (0.50F + swingArc * 0.025F),
                -0.37F - equip * 0.24F - swingArc * 0.03F,
                -0.64F - swingArc * 0.05F);
        pose.mulPose(Axis.YP.rotationDegrees(side * (-26.0F - swingArc * 12.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(14.0F + swingArc * 18.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 12.0F));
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
