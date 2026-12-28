package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.chrono.CameraSpringShake;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * 大型原生术式渲染器（天坠、引力黑洞与法身奥术射线）：
 * 以像素星轨法阵、多层体积天柱、螺旋吸积盘与蓄力→顿挫爆发动作曲线取代纯细线白模。
 */
public final class ArcaneSpellRenderer extends EntityRenderer<ArcaneSpellEntity> {

    private static final ResourceLocation TEX_CATACLYSM_SIGIL = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/vfx/arcane_cataclysm_sigil.png");
    private static final ResourceLocation TEX_GRAVITY_VORTEX = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/vfx/arcane_gravity_vortex.png");
    private static final ResourceLocation TEX_IMPACT_RING = WorldVfxRenderer.TEX_IMPACT_RING;

    private static final Set<Integer> SHAKEN_SPELLS = new HashSet<>();

    public ArcaneSpellRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static void clearShakeCache() {
        SHAKEN_SPELLS.clear();
    }

    @Override
    public ResourceLocation getTextureLocation(ArcaneSpellEntity entity) {
        return TEX_CATACLYSM_SIGIL;
    }

    @Override
    public void render(ArcaneSpellEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int light) {
        float age = entity.age() + partialTick;
        float windup = Math.max(1.0F, entity.spell().windup());
        float lifetime = Math.max(windup + 1.0F, entity.spell().lifetime());
        float charge = Mth.clamp(age / windup, 0.0F, 1.0F);
        float release = Math.max(0.0F, age - windup);
        float releaseNorm = Mth.clamp(release / (lifetime - windup), 0.0F, 1.0F);
        float fade = release <= 0.0F ? 1.0F : VfxEasings.holdThenFade(releaseNorm, 0.22F);

        if (entity.spell() == ArcaneSpellEntity.Spell.LANCE) {
            renderLance(entity, pose, buffer, charge, release, fade);
            return;
        }
        if (entity.spell() == ArcaneSpellEntity.Spell.CATACLYSM) {
            renderCataclysm(entity, pose, buffer, age, charge, release, releaseNorm, fade);
        } else {
            renderGravity(entity, pose, buffer, age, charge, release, releaseNorm, fade);
        }
    }

    private static void renderLance(ArcaneSpellEntity entity, PoseStack pose, MultiBufferSource buffer,
                                    float charge, float release, float fade) {
        VertexConsumer vertex = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = pose.last().pose();
        var end = entity.end();
        float w = release == 0.0F ? 0.018F + 0.025F * charge : (0.14F * fade + 0.02F);
        ArcaneGlyphRenderer.line(matrix, vertex, 0, 0, 0, end.x, end.y, end.z,
                ArcaneGlyphRenderer.VIOLET, release == 0.0F ? 0.35F * charge : fade * 0.85F, w);
        if (release > 0.0F) {
            ArcaneGlyphRenderer.line(matrix, vertex, 0, 0, 0, end.x, end.y, end.z,
                    ArcaneGlyphRenderer.WHITE, fade, w * 0.38F);
            EnergyVfxPrimitives.spark(matrix, vertex, (float) end.x, (float) end.y, (float) end.z,
                    ArcaneGlyphRenderer.GOLD, fade, 0.35F * VfxEasings.easeOutQuart(1.0F - fade));
        }
        EnergyVfxPrimitives.spark(matrix, vertex, 0, 0, 0, ArcaneGlyphRenderer.GOLD, 0.85F * fade, 0.20F * charge);
    }

    private static void renderCataclysm(ArcaneSpellEntity entity, PoseStack pose, MultiBufferSource buffer,
                                        float age, float charge, float release, float releaseNorm, float fade) {
        float radius = (float) entity.radius();
        float height = 38.0F;
        Matrix4f m = pose.last().pose();

        // 1. 地面高对比金紫像素星轨法阵：前摇旋转向内聚焦，释放瞬间猛然外扩爆裂
        VertexConsumer sigilVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("spell_cataclysm_sigil", TEX_CATACLYSM_SIGIL));
        float sigilScale = release <= 0.0F
                ? radius * Mth.lerp(VfxEasings.easeOutQuart(charge), 1.32F, 1.0F)
                : radius * (1.0F + 0.24F * VfxEasings.easeOutQuart(releaseNorm));
        int sigilAlpha = (int) ((release <= 0.0F ? (110 + 135 * charge) : 245 * fade));
        WorldVfxRenderer.horizontalDisc(m, sigilVc, 0.0F, 0.08F, 0.0F,
                sigilScale, age * 0.024F, 255, 224, 152, sigilAlpha);
        // 高悬天顶星盘（随前摇下压蓄力）
        float skyY = height - 4.0F * VfxEasings.easeInCubic(charge);
        WorldVfxRenderer.horizontalDisc(m, sigilVc, 0.0F, skyY, 0.0F,
                radius * 0.82F, -age * 0.038F, 176, 156, 255, (int) (sigilAlpha * 0.85F));

        // 2. 释放瞬间触发一次镜头震动 + 地面裂岩星辉冲击波
        if (release > 0.0F) {
            if (SHAKEN_SPELLS.size() > 64) SHAKEN_SPELLS.clear();
            if (SHAKEN_SPELLS.add(entity.getId())) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    float falloff = (float) Math.max(0.0D, 1.0D - mc.player.position().distanceTo(entity.position()) / 48.0D);
                    if (falloff > 0.05F) {
                        CameraSpringShake.impulse(2.1F * falloff, 0.55F * falloff, 1.0F * falloff);
                    }
                }
            }
            VertexConsumer ringVc = buffer.getBuffer(
                    RiftVfxRenderTypes.emissiveAdditive("spell_cataclysm_ring", TEX_IMPACT_RING));
            float waveR = radius * (0.30F + 1.12F * VfxEasings.easeOutQuart(releaseNorm));
            WorldVfxRenderer.horizontalDisc(m, ringVc, 0.0F, 0.14F, 0.0F,
                    waveR, -age * 0.03F, 212, 232, 255, (int) (245 * fade));
        }

        // 3. 多层体积天柱（彻底取代单根细线：炽白核心柱 + 紫金半透明体积外柱 + 6 道汇聚星矢）
        VertexConsumer glow = buffer.getBuffer(RenderType.lightning());
        if (release <= 0.0F) {
            float previewR = 0.08F + 0.24F * VfxEasings.easeInCubic(charge);
            emitVerticalPrism(m, glow, previewR, height, 0.92F, 0.88F, 1.0F, 0.35F * charge, age * 0.06F);
        } else {
            // 释放前 18% 爆亮极粗，随后干脆收束
            float widthEnvelope = releaseNorm < 0.18F
                    ? 1.0F + 0.35F * VfxEasings.easeOutQuart(releaseNorm / 0.18F)
                    : Math.max(0.15F, 1.35F * fade);
            float outerR = radius * 0.36F * widthEnvelope;
            float innerR = radius * 0.16F * widthEnvelope;
            emitVerticalPrism(m, glow, outerR, height, 0.62F, 0.48F, 1.0F, 0.52F * fade, age * 0.08F);
            emitVerticalPrism(m, glow, innerR, height, 0.98F, 0.98F, 1.0F, 0.92F * fade, -age * 0.12F);
        }
        // 6 道向心斜射星矢
        for (int i = 0; i < 6; i++) {
            float angle = i * (Mth.TWO_PI / 6.0F) + age * 0.035F;
            float sx = Mth.cos(angle) * radius * 0.68F;
            float sz = Mth.sin(angle) * radius * 0.68F;
            float topY = release <= 0.0F ? height - height * 0.75F * VfxEasings.easeInCubic(charge) : height;
            ArcaneGlyphRenderer.line(m, glow, sx, topY, sz, sx * 0.16F, 0.18F, sz * 0.16F,
                    i % 2 == 0 ? ArcaneGlyphRenderer.VIOLET : ArcaneGlyphRenderer.GOLD,
                    fade * (release <= 0.0F ? 0.30F : 0.78F), release <= 0.0F ? 0.028F : 0.095F);
        }
    }

    private static void renderGravity(ArcaneSpellEntity entity, PoseStack pose, MultiBufferSource buffer,
                                      float age, float charge, float release, float releaseNorm, float fade) {
        float radius = (float) entity.radius();
        float expand = release <= 0.0F
                ? 0.25F + 0.75F * VfxEasings.easeOutBack(charge, 1.1F)
                : 1.0F + 0.06F * Mth.sin(age * 0.15F);
        int alpha = (int) (235 * (release <= 0.0F ? (0.35F + 0.65F * charge) : fade));

        // 1. 地面范围约束细星环 + 倾斜旋转的 3 臂像素黑洞吸积盘（一眼看出向心漩涡吸力！）
        VertexConsumer vortexVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("spell_gravity_vortex", TEX_GRAVITY_VORTEX));
        WorldVfxRenderer.horizontalDisc(pose.last().pose(), vortexVc, 0.0F, 0.10F, 0.0F,
                radius * 0.96F * expand, -age * 0.065F, 186, 138, 255, (int) (alpha * 0.85F));

        pose.pushPose();
        pose.translate(0.0F, 1.65F, 0.0F);
        // 倾斜 22° 立体吸积盘
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(22.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(-12.0F));
        WorldVfxRenderer.horizontalDisc(pose.last().pose(), vortexVc, 0.0F, 0.0F, 0.0F,
                radius * 0.72F * expand, -age * 0.11F, 224, 186, 255, alpha);
        pose.popPose();

        // 双轴陀螺引力星环 + 中心暗紫奇点辉核
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(age * (1.8F + i * 0.8F) + i * 75.0F));
            pose.mulPose(Axis.XP.rotationDegrees(52.0F + i * 42.0F));
            ArcaneGlyphRenderer.ring(pose, buffer, radius * 0.42F * expand, 0.0F, age * 0.04F,
                    fade * 0.68F, i == 0 ? ArcaneGlyphRenderer.GOLD : ArcaneGlyphRenderer.VIOLET, true);
            pose.popPose();
        }
        VertexConsumer coreVc = buffer.getBuffer(RenderType.lightning());
        EnergyVfxPrimitives.spark(pose.last().pose(), coreVc, new Vector3f(), ArcaneGlyphRenderer.VIOLET,
                fade * 0.75F, 0.28F + charge * 0.42F);
        EnergyVfxPrimitives.spark(pose.last().pose(), coreVc, new Vector3f(), ArcaneGlyphRenderer.WHITE,
                fade * 0.85F, 0.14F + charge * 0.18F);
        pose.popPose();
    }

    /** 6 棱体积光柱（替代单根细线，任何视角都有厚实光柱体积感）。 */
    private static void emitVerticalPrism(Matrix4f m, VertexConsumer vc, float radius, float height,
                                          float r, float g, float b, float alpha, float rot) {
        if (alpha <= 0.02F || radius <= 0.01F) return;
        int sides = 6;
        for (int i = 0; i < sides; i++) {
            float a0 = rot + i * (Mth.TWO_PI / sides);
            float a1 = rot + (i + 1) * (Mth.TWO_PI / sides);
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;
            vc.addVertex(m, x0, 0.08F, z0).setColor(r, g, b, alpha);
            vc.addVertex(m, x1, 0.08F, z1).setColor(r, g, b, alpha);
            vc.addVertex(m, x1 * 0.78F, height, z1 * 0.78F).setColor(r, g, b, alpha * 0.35F);
            vc.addVertex(m, x0 * 0.78F, height, z0 * 0.78F).setColor(r, g, b, alpha * 0.35F);
        }
    }
}
