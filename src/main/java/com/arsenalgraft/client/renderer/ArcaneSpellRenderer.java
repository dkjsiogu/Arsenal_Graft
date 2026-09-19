package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.ArcaneSpellEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** 大型术式在真实作用范围内表现前摇刻环、天柱冲击与持续引力场。 */
public final class ArcaneSpellRenderer extends EntityRenderer<ArcaneSpellEntity> {
    public ArcaneSpellRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(ArcaneSpellEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }

    @Override public void render(ArcaneSpellEntity entity, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffer, int light) {
        float age = entity.age() + partialTick;
        float charge = Mth.clamp(age / entity.spell().windup(), 0, 1);
        float release = Math.max(0, age - entity.spell().windup());
        float fade = 1 - Mth.clamp(release / (entity.spell().lifetime() - entity.spell().windup()), 0, 1);
        var vertex = buffer.getBuffer(RenderType.lightning());
        var matrix = pose.last().pose();
        if (entity.spell() == ArcaneSpellEntity.Spell.LANCE) {
            var end = entity.end();
            ArcaneGlyphRenderer.line(matrix, vertex, 0, 0, 0, end.x, end.y, end.z,
                    ArcaneGlyphRenderer.VIOLET, release == 0 ? 0.25f * charge : fade, release == 0 ? 0.012f : 0.07f);
            if (release > 0) ArcaneGlyphRenderer.line(matrix, vertex, 0, 0, 0, end.x, end.y, end.z,
                    ArcaneGlyphRenderer.WHITE, fade, 0.02f);
            EnergyVfxPrimitives.spark(matrix, vertex, 0, 0, 0, ArcaneGlyphRenderer.GOLD, 0.8f * fade, 0.18f * charge);
            return;
        }
        float radius = (float) entity.radius();
        ArcaneGlyphRenderer.ring(pose, buffer, radius, 0.06f, age * 0.01f, 0.75f * fade, ArcaneGlyphRenderer.GOLD, true);
        ArcaneGlyphRenderer.ring(pose, buffer, radius * (0.2f + charge * 0.55f), 0.1f, -age * 0.02f,
                0.7f * fade, ArcaneGlyphRenderer.VIOLET, true);
        if (entity.spell() == ArcaneSpellEntity.Spell.CATACLYSM) {
            float height = 36;
            float beamRadius = release == 0 ? 0.08f + 0.2f * charge : radius * 0.35f * (0.7f + 0.3f * fade);
            ArcaneGlyphRenderer.line(matrix, vertex, 0, 0, 0, 0, height, 0,
                    ArcaneGlyphRenderer.WHITE, release == 0 ? 0.22f * charge : fade * 0.65f, beamRadius);
            for (int i = 0; i < 6; i++) {
                float angle = i * (float) Math.PI / 3 + age * 0.03f;
                float x = (float) Math.cos(angle) * radius * 0.65f, z = (float) Math.sin(angle) * radius * 0.65f;
                float head = release == 0 ? height - height * charge : height;
                ArcaneGlyphRenderer.line(matrix, vertex, x, head, z, x * 0.2f, 0.2f, z * 0.2f,
                        ArcaneGlyphRenderer.VIOLET, fade * (release == 0 ? 0.2f : 0.7f), release == 0 ? 0.02f : 0.08f);
            }
            ArcaneGlyphRenderer.ring(pose, buffer, radius * 0.7f, height - charge * 3, -age * 0.03f,
                    fade * 0.75f, ArcaneGlyphRenderer.GOLD, true);
            if (release > 0) ArcaneGlyphRenderer.ring(pose, buffer, radius * Math.min(1, release / 10), 0.2f,
                    age * 0.02f, fade, ArcaneGlyphRenderer.WHITE, false);
        } else {
            pose.pushPose(); pose.translate(0, 1.6, 0);
            for (int i = 0; i < 3; i++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(age * 1.5f + i * 60));
                pose.mulPose(Axis.XP.rotationDegrees(40 + i * 35));
                ArcaneGlyphRenderer.ring(pose, buffer, radius * (0.2f + charge * 0.25f), 0, age * 0.03f,
                        fade * 0.65f, i == 1 ? ArcaneGlyphRenderer.GOLD : ArcaneGlyphRenderer.VIOLET, true);
                pose.popPose();
            }
            var orbit = buffer.getBuffer(RenderType.lightning());
            EnergyVfxPrimitives.spark(pose.last().pose(), orbit, new Vector3f(), ArcaneGlyphRenderer.VIOLET,
                    fade * 0.6f, 0.2f + charge * 0.35f);
            pose.popPose();
        }
    }
}
