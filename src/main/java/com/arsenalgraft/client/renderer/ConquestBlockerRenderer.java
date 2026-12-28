package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Slime;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 镇守封锁晶核专属 3D 悬浮雕塑渲染器：取代原版放大史莱姆/岩浆怪占位模型。
 *
 * <p>根据服务端同步的实体名翻译键识别 6 种维度生态风味（古树根瘤、晶簇、幽匿核、黑石熔岩喷口、
 * 灵魂图腾、黑曜虚空水晶枢），绘制三层反向旋转像素晶核结构，并响应受击震颤与残血焦躁加速。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class ConquestBlockerRenderer {

    private static final int FULL_BRIGHT = 0x00F000F0;

    private static final ResourceLocation TEX_FACET = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/glowing_facet.png");
    private static final ResourceLocation TEX_OBSIDIAN = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/magic_obsidian_stone.png");
    private static final ResourceLocation TEX_HULL = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_hull_dark.png");
    private static final ResourceLocation TEX_BONE = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/flesh_ossified_bone.png");
    private static final ResourceLocation TEX_MOLTEN = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/mech_molten_emissive.png");
    private static final ResourceLocation TEX_CRYSTAL = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/monuments/magic_astral_crystal.png");

    private enum Style {
        ROOT_TUMOR(WorldVfxRenderer.TEX_ROCK_FACADE, TEX_FACET, 0xFF3C8252, 0xFF56EE88, 0x4CD97B),
        GEODE_CLUSTER(TEX_OBSIDIAN, TEX_CRYSTAL, 0xFF6A4E99, 0xFFB57CFF, 0xB57CFF),
        SCULK_NODE(TEX_HULL, TEX_FACET, 0xFF1A3A44, 0xFF19E4D8, 0x19C4C9),
        MAGMA_VENT(TEX_HULL, TEX_MOLTEN, 0xFF3A2C2A, 0xFFFF6622, 0xFF5522),
        SOUL_TOTEM(TEX_BONE, TEX_FACET, 0xFF4C5E6B, 0xFF47E2FF, 0x47D1E8),
        VOID_CRYSTAL(TEX_OBSIDIAN, TEX_CRYSTAL, 0xFF4E3A6E, 0xFFD966FF, 0xD966FF);

        final ResourceLocation shellTex;
        final ResourceLocation coreTex;
        final int shellTint;
        final int coreTint;
        final int glowRgb;

        Style(ResourceLocation shellTex, ResourceLocation coreTex, int shellTint, int coreTint, int glowRgb) {
            this.shellTex = shellTex;
            this.coreTex = coreTex;
            this.shellTint = shellTint;
            this.coreTint = coreTint;
            this.glowRgb = glowRgb;
        }
    }

    private ConquestBlockerRenderer() {}

    @SubscribeEvent
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Slime)) return;
        Style style = detectStyle(entity);
        if (style == null) return;

        event.setCanceled(true);
        renderBlocker(entity, style, event.getPartialTick(), event.getPoseStack(),
                event.getMultiBufferSource(), event.getPackedLight());
    }

    private static Style detectStyle(LivingEntity entity) {
        Component custom = entity.getCustomName();
        if (custom == null || !(custom.getContents() instanceof TranslatableContents tc)) return null;
        return switch (tc.getKey()) {
            case "conquest.arsenalgraft.blocker.root_tumor" -> Style.ROOT_TUMOR;
            case "conquest.arsenalgraft.blocker.geode_cluster" -> Style.GEODE_CLUSTER;
            case "conquest.arsenalgraft.blocker.sculk_node" -> Style.SCULK_NODE;
            case "conquest.arsenalgraft.blocker.magma_vent" -> Style.MAGMA_VENT;
            case "conquest.arsenalgraft.blocker.soul_totem" -> Style.SOUL_TOTEM;
            case "conquest.arsenalgraft.blocker.void_crystal" -> Style.VOID_CRYSTAL;
            default -> null;
        };
    }

    private static void renderBlocker(LivingEntity entity, Style style, float pt,
                                      PoseStack pose, MultiBufferSource buffers, int packedLight) {
        float age = entity.tickCount + pt;
        float hpRatio = entity.getMaxHealth() > 0.0F ? Mth.clamp(entity.getHealth() / entity.getMaxHealth(), 0.0F, 1.0F) : 1.0F;
        float stress = 1.0F - hpRatio;
        float hurt = entity.hurtTime > 0 ? Mth.clamp((entity.hurtTime - pt) / 10.0F, 0.0F, 1.0F) : 0.0F;

        // 悬浮呼吸 + 受击高频震颤 + 残血焦躁旋转加速
        float bob = Mth.sin(age * (0.085F + stress * 0.08F)) * 0.14F;
        float shakeX = hurt > 0.01F ? Mth.sin(age * 3.8F) * 0.11F * hurt : 0.0F;
        float shakeZ = hurt > 0.01F ? Mth.cos(age * 4.3F) * 0.11F * hurt : 0.0F;
        float spinSpeed = 1.6F + stress * 2.4F + hurt * 5.0F;
        float hurtKick = 1.0F + hurt * 0.16F;

        int r = (style.glowRgb >> 16) & 0xFF;
        int g = (style.glowRgb >> 8) & 0xFF;
        int b = style.glowRgb & 0xFF;
        int coreTint = hurt > 0.35F ? 0xFFFFFFFF : style.coreTint;
        int shellTint = hurt > 0.45F ? 0xFFE8EEF5 : style.shellTint;

        Vector3f normal = new Vector3f();

        // 1. 底座地脉锁相环（独立批次画完，避免与后续 RenderType 共用缓冲区冲突）
        VertexConsumer sigilVc = buffers.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("blocker_base_" + style.name(), WorldVfxRenderer.TEX_LOCK_SIGIL));
        WorldVfxRenderer.horizontalDisc(pose.last().pose(), sigilVc, 0.0F, 0.08F, 0.0F,
                1.35F + 0.12F * Mth.sin(age * 0.12F), age * 0.03F, r, g, b, 210);

        pose.pushPose();
        pose.translate(shakeX, 1.05F + bob, shakeZ);
        pose.scale(hurtKick, hurtKick, hurtKick);

        // 2. 先统一绘制所有外层生态护甲瓣与双轴星仪环（同一 shellTex 批次）
        VertexConsumer shellVc = buffers.getBuffer(RenderType.entitySolid(style.shellTex));
        int petals = (style == Style.VOID_CRYSTAL || style == Style.MAGMA_VENT) ? 6 : 5;
        float petalRadius = 0.72F + hurt * 0.18F + stress * 0.08F;
        for (int i = 0; i < petals; i++) {
            float ang = i * (Mth.TWO_PI / petals) + age * spinSpeed * 0.024F;
            float yWave = Mth.sin(age * 0.10F + i * 1.3F) * 0.12F;
            float tall = (i % 2 == 0) ? 0.96F : 0.72F;
            float tilt = (style == Style.ROOT_TUMOR || style == Style.SCULK_NODE) ? 20.0F : 12.0F;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(ang));
            pose.translate(petalRadius, yWave, 0.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(tilt + hurt * 14.0F));
            CuboidMeshEmitter.cube(pose.last(), shellVc, packedLight, shellTint,
                    0.22F, tall, 0.28F, normal, true);
            pose.popPose();
        }
        for (int ring = 0; ring < 2; ring++) {
            pose.pushPose();
            float sign = ring == 0 ? 1.0F : -1.0F;
            pose.mulPose(Axis.YP.rotationDegrees(sign * age * spinSpeed * 1.1F + ring * 60.0F));
            pose.mulPose(Axis.XP.rotationDegrees(ring == 0 ? 28.0F : -32.0F));
            float ringR = 0.96F + ring * 0.10F;
            for (int seg = 0; seg < 4; seg++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(seg * 90.0F));
                pose.translate(ringR, 0.0F, 0.0F);
                CuboidMeshEmitter.cube(pose.last(), shellVc, packedLight, shellTint,
                        0.10F, 0.10F, ringR * 1.15F, normal, true);
                pose.popPose();
            }
            pose.popPose();
        }

        // 3. 再统一绘制所有自发光核心与护瓣尖端晶粒（同一 coreTex 批次）
        VertexConsumer coreVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(style.coreTex, true));
        float corePulse = 1.0F + 0.09F * Mth.sin(age * (0.16F + stress * 0.14F));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(age * spinSpeed * 1.4F));
        pose.mulPose(Axis.XP.rotationDegrees(45.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
        pose.scale(corePulse, corePulse, corePulse);
        CuboidMeshEmitter.cube(pose.last(), coreVc, FULL_BRIGHT, coreTint, 0.56F, 0.56F, 0.56F, normal, true);
        pose.popPose();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-age * spinSpeed * 2.0F));
        pose.scale(corePulse, corePulse * 1.38F, corePulse);
        CuboidMeshEmitter.cube(pose.last(), coreVc, FULL_BRIGHT, coreTint, 0.34F, 0.62F, 0.34F, normal, true);
        pose.popPose();

        for (int i = 0; i < petals; i++) {
            float ang = i * (Mth.TWO_PI / petals) + age * spinSpeed * 0.024F;
            float yWave = Mth.sin(age * 0.10F + i * 1.3F) * 0.12F;
            float tall = (i % 2 == 0) ? 0.96F : 0.72F;
            float tilt = (style == Style.ROOT_TUMOR || style == Style.SCULK_NODE) ? 20.0F : 12.0F;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(ang));
            pose.translate(petalRadius, yWave, 0.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(tilt + hurt * 14.0F));
            pose.translate(0.0F, tall * 0.45F, 0.0F);
            CuboidMeshEmitter.cube(pose.last(), coreVc, FULL_BRIGHT, coreTint,
                    0.12F, 0.16F, 0.12F, normal, true);
            pose.popPose();
        }

        pose.popPose();

        // 5. 头顶自定义铭牌（保持清晰的生态封锁名称可读）
        Component name = entity.getCustomName();
        boolean closeOpening = com.arsenalgraft.client.rift.ClientConquestState.snapshot()
                .getCompound("Battle").contains("OpeningTarget")
                && entity.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 36;
        if (!closeOpening && name != null && entity.isCustomNameVisible()) {
            renderFloatingLabel(pose, buffers, name, 2.38F);
        }
    }

    private static void renderFloatingLabel(PoseStack pose, MultiBufferSource buffers, Component label, float yOffset) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        pose.pushPose();
        pose.translate(0.0F, yOffset, 0.0F);
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(0.025F, -0.025F, 0.025F);
        Matrix4f m = pose.last().pose();
        float x = -font.width(label) * 0.5F;
        int bg = (int) (mc.options.getBackgroundOpacity(0.25F) * 255.0F) << 24;
        font.drawInBatch(label, x, 0.0F, 0xFFFFFFFF, false, m, buffers, Font.DisplayMode.NORMAL, bg, FULL_BRIGHT);
        pose.popPose();
    }
}
