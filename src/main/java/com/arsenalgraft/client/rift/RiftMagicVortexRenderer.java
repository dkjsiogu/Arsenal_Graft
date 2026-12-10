package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 魔法核心极简宏伟双环天幕：以大留白与清晰主次取代繁杂叠阵——仅保留远距外展单层地平大法阵、高悬单层星仪天冠、八柱冰蓝晶灯与 6 张缓旋魔导页。 */
final class RiftMagicVortexRenderer {
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float STAR_Y = RiftMagicCorePrimitiveRenderer.STAR_Y;

    private RiftMagicVortexRenderer() {}

    static void renderFocusedPreview(PoseStack poseStack, MultiBufferSource buffer, float time, Vec3 localCameraPos) {
        render(poseStack, buffer, time, 0.72F, 0.78F, RiftRitualPhase.RUNNING, false, localCameraPos);
    }

    static void render(PoseStack poseStack, MultiBufferSource buffer, float time,
                       float extraction, float fill, RiftRitualPhase phase, boolean danger,
                       Vec3 localCameraPos) {
        render(poseStack, buffer, time, extraction, fill, phase, danger, localCameraPos, false, 0.0F);
    }

    static void render(PoseStack poseStack, MultiBufferSource buffer, float time,
                       float extraction, float fill, RiftRitualPhase phase, boolean danger,
                       Vec3 localCameraPos, boolean conquest, float floorOffsetY) {
        float activity = phase == RiftRitualPhase.INACTIVE ? 0.35F : 0.74F + Math.min(1.0F, extraction) * 0.26F;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.052F);
        float speed = 0.55F + extraction * 1.15F;
        Matrix4f m = poseStack.last().pose();

        int primaryR = danger ? 236 : 164;
        int primaryG = danger ? 108 : 194;
        int primaryB = 255;

        // 1. 仅保留一道远距外展地平大法阵（中空外沿纤细星轨，内缘 r≈15.0，与八柱核心 r=6.8 之间留出广袤通透空域！）
        VertexConsumer plinthVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("magic_plinth", CoreVfxMesh.TEX_MAGIC_PLINTH));
        float outerRadius = conquest ? 18.8F : 11.4F;
        float outerY = conquest ? 2.45F : 0.14F;
        CoreVfxMesh.horizontalDisc(m, plinthVc, 0.0F, outerY, 0.0F, outerRadius, time * 0.0024F * speed,
                primaryR, primaryG, primaryB, (int) ((174 + pulse * 26) * activity));

        // 2. 仅保留一道高悬天际的远距星仪天冠（与八柱顶 y=6.4 拉开整整近 8 个模型单位的纯蓝天幕，绝无多层叠阵杂乱感！）
        VertexConsumer crownVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("magic_crown", CoreVfxMesh.TEX_MAGIC_CROWN));
        float hover = (float) Math.sin(time * 0.020F) * 0.12F;
        float crownY = conquest ? 14.40F : 9.80F;
        float crownR = conquest ? 15.6F : 9.6F;
        CoreVfxMesh.horizontalDisc(m, crownVc, 0.0F, crownY + hover, 0.0F, crownR, -time * 0.0034F * speed,
                194, 206, 255, (int) ((186 + pulse * 26) * activity));

        boolean sculpted = ObjMonumentMesh.hasMonument(com.arsenalgraft.rift.RiftRitualRoute.VisualSide.MAGIC);
        float starY = RiftMagicCorePrimitiveRenderer.starY();

        // 3. 精炼实体多面晶簇：四对角飞扶壁晶灯塔（r=6.65, Y=7.45）+ 四正方高位冠顶圣龛晶灯（r=4.65, Y=11.20，彻底敞开四向大阶梯视野！）
        VertexConsumer crystalVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveSolid(CoreVfxMesh.TEX_MAGIC_FACET, true));
        for (int i = 0; i < 8; i++) {
            float ang = TWO_PI * i / 8.0F;
            boolean cardinal = (i % 2 == 0);
            float lr = sculpted ? (cardinal ? 4.65F : 6.65F) : 6.80F;
            float ly = sculpted ? (cardinal ? 11.20F : 7.45F) : 6.38F;
            float px = (float) Math.sin(ang) * lr;
            float pz = (float) Math.cos(ang) * lr;
            float bob = (float) Math.sin(time * 0.038F + i * 0.85F) * 0.07F;
            float spin = time * 0.022F + i * 0.6F;
            CoreVfxMesh.crystalOctahedron(m, crystalVc, px, ly + bob, pz,
                    0.40F, 0.76F, 0.64F, 0.40F, spin, 148, 232, 255, 255);
            if (cardinal) {
                // 仅在四正方台座底保留沉稳紫晶坠，并在高悬天冠外沿点缀 4 枚星界锚晶
                float ux = (float) Math.sin(ang) * 5.60F;
                float uz = (float) Math.cos(ang) * 5.60F;
                CoreVfxMesh.crystalOctahedron(m, crystalVc, ux, -0.58F - bob * 0.6F, uz,
                        0.20F, 0.28F, 0.68F, 0.20F, spin * 0.7F, 166, 128, 255, 255);
                float anchorR = crownR * 0.88F;
                float cx = (float) Math.sin(ang) * anchorR;
                float cz = (float) Math.cos(ang) * anchorR;
                CoreVfxMesh.crystalOctahedron(m, crystalVc, cx, crownY + hover + bob, cz,
                        0.32F, 0.78F, 0.56F, 0.32F, -spin * 0.9F, 188, 224, 255, 255);
            }
        }

        // 4. 仅保留 6 张大尺幅、疏朗缓旋的曲面像素羊皮纸魔导页（位于核心与远距法阵之间的静谧空域）
        VertexConsumer pageVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("magic_orbit_pages", CoreVfxMesh.TEX_MAGIC_PAGE));
        for (int i = 0; i < 6; i++) {
            float baseAng = TWO_PI * i / 6.0F + 0.35F + time * 0.0024F * speed;
            float rad = 9.55F + (i % 2) * 0.65F;
            float py = 4.65F + (i % 2) * 0.75F + (float) Math.sin(time * 0.028F + i * 1.25F) * 0.24F;
            float px = (float) Math.sin(baseAng) * rad;
            float pz = (float) Math.cos(baseAng) * rad;
            float tangent = baseAng + (float) (Math.PI * 0.5)
                    + (float) Math.sin(time * 0.020F + i) * 0.16F;
            float curl = (i % 2 == 0 ? 1.0F : -1.0F) * (0.14F + (float) Math.sin(time * 0.036F + i) * 0.035F);
            CoreVfxMesh.curvedPage(m, pageVc, px, py, pz, tangent, 0.42F, 0.60F, curl,
                    238, 222, 194, 226);
        }

        // 5. 克制星核耀芒、八柱晶灯微芒与稀疏缓升星尘（彻底去除 20 条蛛网白线，让视觉焦点归于黑曜石圣殿与远距双环！）
        VertexConsumer flareVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("magic_star_flare", CoreVfxMesh.TEX_MAGIC_FLARE));
        float starFlareR = 2.45F + pulse * 0.28F + fill * 0.20F;
        CoreVfxMesh.billboard(m, flareVc, localCameraPos, 0.0F, starY, 0.0F,
                starFlareR, starFlareR, time * 0.006F,
                218, 242, 255, (int) ((192 + pulse * 28) * activity));
        for (int i = 0; i < 8; i++) {
            float ang = TWO_PI * i / 8.0F;
            boolean cardinal = (i % 2 == 0);
            float lr = sculpted ? (cardinal ? 4.65F : 6.65F) : 6.80F;
            float ly = sculpted ? (cardinal ? 11.20F : 7.45F) : 6.38F;
            float px = (float) Math.sin(ang) * lr;
            float pz = (float) Math.cos(ang) * lr;
            float bob = (float) Math.sin(time * 0.038F + i * 0.85F) * 0.07F;
            CoreVfxMesh.billboard(m, flareVc, localCameraPos, px, ly + bob, pz,
                    0.62F + pulse * 0.08F, 0.62F + pulse * 0.08F, time * 0.008F + i,
                    156, 232, 255, (int) ((132 + pulse * 28) * activity));
        }
        for (int i = 0; i < 12; i++) {
            float life = ((time * 0.0075F * speed) + i / 12.0F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI);
            float ang = i * 2.39996F + time * 0.007F;
            float rad = 5.6F + (i % 4) * 2.6F - life * 0.6F;
            float sy = 1.6F + life * (crownY - 1.2F);
            float sc = 0.085F + (i % 2) * 0.028F;
            CoreVfxMesh.billboard(m, flareVc, localCameraPos,
                    (float) Math.sin(ang) * rad, sy, (float) Math.cos(ang) * rad,
                    sc, sc, 0.0F,
                    i % 3 == 0 ? 255 : 168, i % 3 == 0 ? 226 : 216, i % 3 == 0 ? 156 : 255,
                    (int) (fade * 142 * activity));
        }
    }
}
