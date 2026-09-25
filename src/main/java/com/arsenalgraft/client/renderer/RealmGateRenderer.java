package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.render.RealmSandboxMesh;
import com.arsenalgraft.entity.RealmGateEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 界门：一台把另一个世界夹在中间的「改造」装置，材料与构件全部来自本模组的材质族，不再拼原版方块。
 *
 * <p>骨架（底座、夹爪、顶梁）常驻并刻意压暗，把视线让给门里的微缩沙盘；外面那层则随业主身上的改造实时变——
 * 机械侧长出铆接钢架与液压台柱，血肉侧盘上骨肋与搏动心肌腔，魔法侧浮起符石段与外环亮片，
 * 三侧按比例同时在场，改造越多纹样与能量越答满。所有发光走加色状态并排在地形之后提交，
 * 否则不写深度的亮线会被沙盘盖掉；每种材料一次取缓冲、不跨材料复用顶点消费者，避免缓冲被反复收口。</p>
 */
public final class RealmGateRenderer extends EntityRenderer<RealmGateEntity> {
    private static final ResourceLocation SHELL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/realm_gate/plated_hull.png");
    private static final int FORMING_GLOW = 0xFFC77A;
    /** 素体门槛的待机火线：不为任何一侧站队，只说明装置在位。 */
    private static final int EMBER = 0xE0A05A;

    public RealmGateRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public ResourceLocation getTextureLocation(RealmGateEntity entity) {
        return SHELL_TEXTURE;
    }

    @Override public void render(RealmGateEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var player = Minecraft.getInstance().player;
        if (player == null || !entity.visibleTo(player.getUUID())) return;
        float progress = Mth.clamp(entity.progress() / 100f, 0f, 1f);
        float time = entity.tickCount + partial;
        boolean ready = entity.ready();
        int styleWord = entity.style();
        RealmGateStructure.Style style = RealmGateStructure.Style.of(styleWord);
        float grow = 0.30f + 0.70f * progress;
        RealmGateArtAudit.beginFrame();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        RealmGateStructure.armature(pose, buffers, light, grow);
        RealmGateStructure.Parts parts = new RealmGateStructure.Parts();
        RealmGateStructure.mechanical(pose, buffers, light, style, grow, progress, time, parts);
        RealmGateStructure.mechanicalPlumbing(pose, buffers, light, style, grow, parts);
        RealmGateStructure.flesh(pose, buffers, light, style, grow, progress, time, parts);
        RealmGateStructure.magic(pose, buffers, light, style, grow, progress, time, parts);
        if (ready) RealmSandboxMesh.render(pose, buffers, entity.display(), progress, time);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer glow = buffers.getBuffer(EnergyRenderTypes.GLOW);
        int tint = ready ? style.accent : FORMING_GLOW;
        var color = EnergyVfxPrimitives.argb(tint);
        float charge = 0.45f + 0.55f * style.degree;
        float pulse = ready ? charge * (0.55f + 0.18f * (float) Math.sin(time * 0.09f)) : 0.26f + 0.30f * progress;
        rim(glow, matrix, color, ready ? 1f : progress, pulse);
        threshold(glow, matrix, style.degree, ready, time, color);
        runes(glow, matrix, time, ready ? 1f : progress, color, style.degree);
        motes(glow, matrix, time, ready ? 1f : progress * 0.4f, ready, color, charge);
        RealmGateStructure.glowDetails(matrix, glow, style, time, progress);
        veil(buffers, pose, color, ready, progress, time, style);
        RealmGateArtAudit.parts(parts.mechanical, parts.flesh, parts.magic);
        RealmGateArtAudit.endFrame(styleWord);
        pose.popPose();
    }

    /** 开口内缘四条细亮线：门框与沙盘的交界，靠它把「里面是另一个世界」说清楚。 */
    private void rim(VertexConsumer glow, Matrix4f matrix, EnergyVfxPrimitives.GlowColor color, float open, float alpha) {
        float half = RealmGateStructure.INNER - 0.008f;
        float top = Mth.lerp(open, 0.22f, RealmGateStructure.OPENING_TOP - 0.06f);
        float bottom = 0.10f;
        float z = 0.12f;
        float width = 0.017f;
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, bottom, z, -half, top, z, color, alpha * 0.55f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, half, bottom, z, half, top, z, color, alpha * 0.55f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, top, z, half, top, z, color, alpha * 0.45f, width);
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, bottom, z, half, bottom, z, color, alpha * 0.45f, width);
    }

    /**
     * 门槛上的能量压条：素体（一件改造都没有）时门框不该只是个空架子，门槛留一条低伏的琥珀火线说明装置待机；
     * 有改造之后转成业主的强调色，亮度随改造度答满，并有一道自下而上扫过的充能线。
     */
    private void threshold(VertexConsumer glow, Matrix4f matrix, float degree, boolean ready, float time,
                           EnergyVfxPrimitives.GlowColor color) {
        var ember = EnergyVfxPrimitives.argb(EMBER);
        float idle = ready ? 0.55f + 0.45f * degree : 0.85f;
        float half = RealmGateStructure.INNER - 0.02f;
        float z = 0.16f;
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, 0.115f, z, half, 0.115f, z, ember,
                idle * (0.34f + 0.12f * (float) Math.sin(time * 0.05f)), 0.028f);
        if (ready) return;
        float sweep = (time * 0.011f) % 1f;
        float y = 0.12f + sweep * (RealmGateStructure.OPENING_TOP - 0.2f);
        EnergyVfxPrimitives.crossSegment(matrix, glow, -half, y, z, half, y, z, color,
                (1f - sweep) * 0.42f, 0.016f);
    }

    /** 两侧夹爪内缘的刻纹：自下而上亮起来，未就绪时是进度条，就绪后是随改造增多的呼吸刻痕。 */
    private void runes(VertexConsumer glow, Matrix4f matrix, float time, float open,
                       EnergyVfxPrimitives.GlowColor color, float degree) {
        int marks = 1 + Math.round(degree * 2f);
        for (int side = -1; side <= 1; side += 2) {
            float x = side * (RealmGateStructure.INNER - 0.012f);
            for (int mark = 0; mark < marks; mark++) {
                float lit = Mth.clamp(open * 3.4f - mark, 0f, 1f);
                if (lit <= 0.02f) continue;
                float y = 0.62f + mark * 0.74f;
                float breath = 0.55f + 0.35f * (float) Math.sin(time * 0.11f + mark * 1.3f);
                float alpha = lit * (0.38f + 0.28f * breath) * (0.55f + 0.45f * degree);
                glyph(glow, matrix, x, y, 0.26f, 0.14f, 0.028f, color, alpha);
                glyph(glow, matrix, x, y - 0.13f, 0.30f, 0.07f, 0.018f, color, alpha * 0.7f);
            }
        }
    }

    /** 夹爪面上的一个小刻纹：贴在 x＝±内缘的竖直平面上。 */
    private void glyph(VertexConsumer glow, Matrix4f matrix, float x, float y, float z, float halfY, float halfZ,
                       EnergyVfxPrimitives.GlowColor color, float alpha) {
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x, y + halfY, z - halfZ), new Vector3f(x, y + halfY, z + halfZ),
                new Vector3f(x, y - halfY, z + halfZ), new Vector3f(x, y - halfY, z - halfZ),
                color, alpha);
    }

    /** 门洞里缓缓上浮的碎光：给静止的装置一点「活着」的动静。 */
    private void motes(VertexConsumer glow, Matrix4f matrix, float time, float open, boolean ready,
                       EnergyVfxPrimitives.GlowColor color, float charge) {
        if (open <= 0.05f) return;
        for (int i = 0; i < 7; i++) {
            float phase = (time * 0.014f + i * 0.37f) % 1f;
            float y = 0.15f + phase * 2.5f;
            float swing = (float) Math.sin(time * 0.03f + i * 1.7f);
            float x = swing * (1.55f - 0.55f * phase);
            float alpha = open * 0.42f * charge * (1f - Math.abs(phase - 0.5f) * 1.3f);
            EnergyVfxPrimitives.spark(matrix, glow, x, y, -0.06f + 0.30f * swing, color, alpha, 0.022f);
        }
    }

    /**
     * 能量帘：开口上一层极薄的雾，颜色跟着业主的流派走，边缘略浓、底部带一点浮雾。
     *
     * <p>三侧各有自己的「流向」：机械侧是一道道细横纹（像扫描线），魔法侧是稀疏的竖条并缓慢上浮，
     * 血肉侧跟着心跳一起鼓起；三者按权重取最大值叠加，因此混搭身体能同时看到两种纹理，
     * 又不会因为相加而糊成一片。</p>
     */
    private void veil(MultiBufferSource buffers, PoseStack pose, EnergyVfxPrimitives.GlowColor color,
                      boolean ready, float progress, float time, RealmGateStructure.Style style) {
        VertexConsumer out = buffers.getBuffer(EnergyRenderTypes.VEIL);
        Matrix4f matrix = pose.last().pose();
        int cols = 6, rows = 6;
        float halfW = RealmGateStructure.OPENING_HALF;
        float top = RealmGateStructure.OPENING_TOP;
        float z = 0.30f;
        float degree = style.degree;
        float heatLine = Math.max(0f, (float) Math.sin(time * 0.06f));
        float beat = Math.max(0f, (float) Math.sin(time * 0.15f));
        float drift = (time * 0.02f) % 1f;
        float base = ready ? 0.014f : 0.009f + 0.014f * progress;
        base *= 0.6f + 0.4f * degree;
        float sway = 0.006f * (float) Math.sin(time * 0.05f);
        for (int cx = 0; cx < cols; cx++) for (int cy = 0; cy < rows; cy++) {
            float x0 = -halfW + 2f * halfW * cx / cols, x1 = -halfW + 2f * halfW * (cx + 1) / cols;
            float y0 = top * cy / rows, y1 = top * (cy + 1) / rows;
            float edge = Math.max(Math.abs((cx + 0.5f) / cols * 2f - 1f),
                    Math.abs((cy + 0.5f) / rows * 2f - 1f));
            float mist = cy == 0 ? 0.020f * (1f - edge * 0.4f) : 0f;
            float flow = 0.40f
                    + 0.55f * style.mechanical * heatLine * (cy % 2 == 0 ? 1f : 0.45f)
                    + 0.70f * style.magic * (1f - Math.abs(((cx * 0.37f + drift) % 1f) - 0.5f) * 2f)
                    + 0.85f * style.flesh * beat * (1f - cy / (float) rows);
            float alpha = base * flow * (0.40f + 1.60f * edge) + mist;
            float zz = z + sway * (1f - edge);
            EnergyVfxPrimitives.quad(matrix, out, new Vector3f(x0, y0, zz), new Vector3f(x1, y0, zz),
                    new Vector3f(x1, y1, zz), new Vector3f(x0, y1, zz), color, alpha);
        }
    }
}
