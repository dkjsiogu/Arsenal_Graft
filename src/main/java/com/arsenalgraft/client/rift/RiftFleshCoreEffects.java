package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 彻底打破对称、融入原版下界血肉语法的畸变活体核心：偏心歪斜搏动巨心、单侧突出的寄生囊泡、不规则斜攀粗动脉、残破骨刺与撕裂垂摆筋索。 */
final class RiftFleshCoreEffects {
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private RiftFleshCoreEffects() {}

    static void render(PoseStack pose, MultiBufferSource buffer, Vec3 camera, float time,
                       float extraction, RiftRitualPhase phase, boolean danger, boolean heterograft,
                       int packedLight) {
        render(pose, buffer, camera, time, extraction, phase, danger, heterograft, packedLight, false, 0.0F);
    }

    static void render(PoseStack pose, MultiBufferSource buffer, Vec3 camera, float time,
                       float extraction, RiftRitualPhase phase, boolean danger, boolean heterograft,
                       int packedLight, boolean sculpted, float floorOffsetY) {
        float activity = phase == RiftRitualPhase.INACTIVE ? 0.32F : 0.68F + Math.min(1.0F, extraction) * 0.32F;
        float speed = 0.030F + Math.min(1.0F, extraction) * 0.016F + (danger ? 0.015F : 0.0F);
        float beat0 = cardiacBeat(time * speed);
        float beatMid = cardiacBeat(time * speed - 0.16F);
        float beatCrown = cardiacBeat(time * speed - 0.30F);

        int emberR = danger ? 232 : (heterograft ? 192 : 210);
        int emberG = danger ? 60 : (heterograft ? 72 : 112);
        int emberB = danger ? 54 : (heterograft ? 92 : 44);
        int bloodR = danger ? 215 : 162;
        int bloodG = danger ? 42 : 36;
        int bloodB = danger ? 48 : 34;

        PoseStack.Pose basePose = pose.last();
        Matrix4f m = basePose.pose();
        if (sculpted) {
            renderSculptedLivingVfx(m, buffer, camera, time, activity, speed, beat0, beatMid, beatCrown,
                    emberR, emberG, emberB, bloodR, bloodG, bloodB, floorOffsetY);
            return;
        }
        boolean pbr = RiftCoreShaders.isPbrReady();

        // =========================================================================
        // 1. 偏心歪斜的畸变搏动巨心 + 3 枚大小不一、各向异性的寄生血囊肿块（零对称！）
        // =========================================================================
        VertexConsumer muscleVc = buffer.getBuffer(pbr
                ? RiftVfxRenderTypes.corePbrSolid(CoreVfxMesh.TEX_BIO_ARTERIAL, false)
                : RenderType.entitySolid(CoreVfxMesh.TEX_BIO_ARTERIAL));
        float heartS = 0.94F + beatCrown * 0.13F;

        // 偏心倾斜主心室（向右前倾斜 16°，打破居中花盆对称感）
        pose.pushPose();
        pose.translate(0.38F, 6.58F, -0.24F);
        pose.mulPose(Axis.ZP.rotationDegrees(-16.0F));
        pose.mulPose(Axis.XP.rotationDegrees(11.0F));
        CoreVfxMesh.organicHeartSac(pose.last(), muscleVc, 0.0F, 0.0F, 0.0F,
                1.42F * heartS, 1.24F * heartS, 1.18F * heartS,
                5, 0.22F, 0.4F, 210, 186, 188, 255, packedLight);
        pose.popPose();

        // 左侧偏低、紧附主干爆出的巨大畸变副心囊
        float cystBeatA = 0.94F + cardiacBeat(time * speed - 0.22F) * 0.14F;
        pose.pushPose();
        pose.translate(-1.08F, 5.45F, 0.88F);
        pose.mulPose(Axis.ZP.rotationDegrees(24.0F));
        CoreVfxMesh.organicHeartSac(pose.last(), muscleVc, 0.0F, 0.0F, 0.0F,
                0.86F * cystBeatA, 1.04F * cystBeatA, 0.78F * cystBeatA,
                4, 0.20F, 1.1F, 198, 174, 178, 255, packedLight);
        pose.popPose();

        // 后左高位突出的暗红肉瘤囊体
        pose.pushPose();
        pose.translate(-0.76F, 7.38F, -0.96F);
        pose.mulPose(Axis.XP.rotationDegrees(-19.0F));
        CoreVfxMesh.organicHeartSac(pose.last(), muscleVc, 0.0F, 0.0F, 0.0F,
                0.76F * heartS, 0.88F * heartS, 0.70F * heartS,
                5, 0.18F, 2.3F, 188, 164, 168, 255, packedLight);
        pose.popPose();

        // 右下腰腹不对称鼓出的寄生血包
        float cystBeatB = 0.95F + beatMid * 0.12F;
        CoreVfxMesh.organicHeartSac(basePose, muscleVc, 1.24F, 3.85F, 0.68F,
                0.66F * cystBeatB, 0.80F * cystBeatB, 0.60F * cystBeatB,
                4, 0.18F, 0.7F, 196, 170, 174, 255, packedLight);

        // 非对称活体底腹器官群（替代隐藏的平底方板，从地面仰望时呈现极具压迫感的肉囊、脉根与搏动底腔）
        float bellyBeat = 0.96F + beat0 * 0.10F;
        pose.pushPose();
        pose.translate(-0.24F, 0.86F, 0.18F);
        pose.mulPose(Axis.ZP.rotationDegrees(11.0F));
        pose.mulPose(Axis.XP.rotationDegrees(-8.0F));
        CoreVfxMesh.organicHeartSac(pose.last(), muscleVc, 0.0F, 0.0F, 0.0F,
                2.05F * bellyBeat, 0.82F * bellyBeat, 1.88F * bellyBeat,
                5, 0.24F, 1.5F, 176, 148, 152, 255, packedLight);
        pose.popPose();
        CoreVfxMesh.organicHeartSac(basePose, muscleVc, 1.38F, 0.72F, -1.06F,
                0.96F * bellyBeat, 0.64F * bellyBeat, 0.88F * bellyBeat,
                4, 0.20F, 2.7F, 166, 138, 142, 255, packedLight);
        CoreVfxMesh.organicHeartSac(basePose, muscleVc, -1.52F, 0.68F, -0.78F,
                0.84F * cystBeatB, 0.58F * cystBeatB, 0.92F * cystBeatB,
                4, 0.22F, 0.9F, 172, 142, 146, 255, packedLight);

        // =========================================================================
        // 2. 野生非对称暗筋结构：3 条斜攀粗动脉、4 道残存不均筋桥、6 条断落垂摆撕裂血筋
        // =========================================================================
        VertexConsumer tendonVc = buffer.getBuffer(pbr
                ? RiftVfxRenderTypes.corePbrSolid(CoreVfxMesh.TEX_BIO_TENDON, false)
                : RenderType.entitySolid(CoreVfxMesh.TEX_BIO_TENDON));

        // 巨型非对称斜攀主干动脉 #1（从左前根部斜跨整个腹腔、绕过歪斜主心、死死抓住右上骨肋！）
        renderOrganicVine(basePose, tendonVc, new float[][]{
                {-2.55F, 1.05F, 2.10F, 0.26F},
                {-1.82F, 2.35F, 1.52F, 0.22F},
                {-0.95F, 3.62F, 1.38F, 0.20F},
                {0.42F, 4.78F, 1.32F, 0.19F},
                {1.45F, 5.88F, 0.96F, 0.16F},
                {2.85F, 7.15F, 0.58F, 0.12F},
                {3.82F, 8.35F, 0.28F, 0.09F}
        }, packedLight);

        // 非对称斜攀粗动脉 #2（从右后根盘一路拧上左后冠骨）
        renderOrganicVine(basePose, tendonVc, new float[][]{
                {2.48F, 1.15F, -2.05F, 0.24F},
                {1.75F, 2.75F, -1.42F, 0.20F},
                {0.85F, 4.25F, -1.36F, 0.18F},
                {-0.45F, 5.65F, -1.28F, 0.16F},
                {-1.85F, 7.05F, -1.55F, 0.12F},
                {-3.15F, 8.10F, -2.18F, 0.085F}
        }, packedLight);

        // 非对称粗筋 #3（盘绕左前侧寄生巨囊并垂向口器）
        renderOrganicVine(basePose, tendonVc, new float[][]{
                {-1.58F, 2.05F, -0.88F, 0.20F},
                {-1.72F, 3.45F, 0.15F, 0.18F},
                {-1.45F, 4.95F, 1.08F, 0.15F},
                {-0.68F, 6.28F, 1.18F, 0.12F},
                {0.35F, 7.35F, 0.45F, 0.09F}
        }, packedLight);

        // 仅在 4 处不规则方位保留撕裂拉伸的冠缘筋索（粗细/下垂度/端点高度各不相同，彻底破除花环感！）
        int[][] bridges = {{0, 11}, {3, 4}, {6, 7}, {7, 8}};
        float[] bridgeSag = {0.82F, 1.18F, 0.56F, 0.96F};
        float[] bridgeThick = {0.095F, 0.072F, 0.105F, 0.065F};
        float[] bridgeY = {8.45F, 8.15F, 8.05F, 8.58F};
        for (int bi = 0; bi < bridges.length; bi++) {
            float a0 = (float) Math.toRadians(15.0F + bridges[bi][0] * 30.0F);
            float a1 = (float) Math.toRadians(15.0F + bridges[bi][1] * 30.0F);
            float ax = (float) (-Math.sin(a0) * 4.05F), az = (float) (Math.cos(a0) * 4.05F);
            float bx = (float) (-Math.sin(a1) * 4.05F), bz = (float) (Math.cos(a1) * 4.05F);
            int segs = 7;
            float sway = (float) Math.sin(time * 0.022F + bi * 1.7F) * 0.07F;
            for (int s = 0; s < segs; s++) {
                float u0 = s / (float) segs, u1 = (s + 1) / (float) segs;
                float sag0 = (float) Math.sin(u0 * Math.PI) * (bridgeSag[bi] + sway);
                float sag1 = (float) Math.sin(u1 * Math.PI) * (bridgeSag[bi] + sway);
                CoreVfxMesh.litTubeBetween(basePose, tendonVc,
                        ax + (bx - ax) * u0, bridgeY[bi] - sag0, az + (bz - az) * u0,
                        ax + (bx - ax) * u1, bridgeY[bi] - sag1, az + (bz - az) * u1,
                        bridgeThick[bi], bridgeThick[bi] * 0.92F, 6, 178, 146, 152, 255, packedLight);
            }
        }

        // 5 条顶端严丝合缝锚定在实体冠骨底托（r=2.55..2.85, y=5.20）与下腹肌壁内的垂落撕裂湿筋（零悬空漂浮！）
        float[][] dangles = {
                {2.35F, 5.26F, 1.35F, 1.65F, 0.080F},
                {-2.52F, 5.30F, 0.92F, 1.35F, 0.070F},
                {0.82F, 5.28F, -2.48F, 1.85F, 0.078F},
                {-1.85F, 5.24F, -1.92F, 1.20F, 0.064F},
                {1.42F, 3.85F, 0.72F, 1.40F, 0.068F}
        };
        for (int d = 0; d < dangles.length; d++) {
            float sx = dangles[d][0], sy = dangles[d][1], sz = dangles[d][2];
            float len = dangles[d][3], rad = dangles[d][4];
            float swayX = (float) Math.sin(time * 0.026F + d * 1.9F) * 0.18F;
            float swayZ = (float) Math.cos(time * 0.022F + d * 1.4F) * 0.14F;
            float midX = sx + swayX * 0.45F, midY = sy - len * 0.52F, midZ = sz + swayZ * 0.45F;
            float endX = sx + swayX, endY = sy - len, endZ = sz + swayZ;
            CoreVfxMesh.litTubeBetween(basePose, tendonVc, sx, sy, sz, midX, midY, midZ,
                    rad, rad * 0.62F, 6, 172, 138, 144, 255, packedLight);
            CoreVfxMesh.litTubeBetween(basePose, tendonVc, midX, midY, midZ, endX, endY, endZ,
                    rad * 0.62F, rad * 0.22F, 5, 152, 118, 124, 255, packedLight);
        }

        // =========================================================================
        // 3. 3 根不对称破体刺出的残暴化石骨刺（强化血肉畸变与“干骨 vs 湿肉”原版张力！）
        // =========================================================================
        VertexConsumer boneVc = buffer.getBuffer(pbr
                ? RiftVfxRenderTypes.corePbrSolid(CoreVfxMesh.TEX_BIO_BONE, false)
                : RenderType.entitySolid(CoreVfxMesh.TEX_BIO_BONE));
        // 骨刺 #1：从右肩斜向上撕裂肉壁刺出
        CoreVfxMesh.litTubeBetween(basePose, boneVc, 1.10F, 5.85F, 0.65F, 2.65F, 8.95F, 1.55F,
                0.24F, 0.04F, 6, 232, 224, 206, 255, packedLight);
        // 骨刺 #2：从左后冠缘逆斜刺出
        CoreVfxMesh.litTubeBetween(basePose, boneVc, -1.25F, 6.40F, -0.85F, -3.15F, 9.65F, -2.05F,
                0.22F, 0.035F, 6, 226, 218, 200, 255, packedLight);
        // 骨刺 #3：从右前下腹斜向下刺出
        CoreVfxMesh.litTubeBetween(basePose, boneVc, 1.35F, 3.25F, 0.95F, 2.85F, 1.95F, 2.25F,
                0.19F, 0.035F, 6, 224, 214, 196, 255, packedLight);
        // 底腹仰视破出的 3 根错落畸变骨牙（取代平底方板，令地面仰望极具威压）
        CoreVfxMesh.litTubeBetween(basePose, boneVc, 0.85F, 0.95F, 0.62F, 1.65F, 0.10F, 1.35F,
                0.22F, 0.045F, 6, 222, 212, 194, 255, packedLight);
        CoreVfxMesh.litTubeBetween(basePose, boneVc, -1.12F, 0.92F, -0.45F, -1.98F, 0.12F, -1.18F,
                0.20F, 0.040F, 6, 218, 208, 190, 255, packedLight);
        CoreVfxMesh.litTubeBetween(basePose, boneVc, -0.35F, 0.88F, 1.28F, -0.78F, 0.08F, 2.15F,
                0.18F, 0.038F, 6, 224, 214, 196, 255, packedLight);

        // =========================================================================
        // 4. 偏心心室裂口内的搏动血珀内腔（原版受光 + 午夜内温，不发白、不荧光）
        // =========================================================================
        VertexConsumer ichorLit = buffer.getBuffer(pbr
                ? RiftVfxRenderTypes.corePbrSolid(CoreVfxMesh.TEX_BIO_ICHOR, false)
                : RenderType.entitySolid(CoreVfxMesh.TEX_BIO_ICHOR));
        int deepLight = LightTexture.pack(Math.max(13, LightTexture.block(packedLight)), LightTexture.sky(packedLight));
        float innerGlow = 0.84F + beatCrown * 0.16F;
        int ir = (int) (242 * innerGlow), ig = (int) (204 * innerGlow), ib = (int) (170 * innerGlow);
        float sacR = 0.52F + beat0 * 0.09F;
        CoreVfxMesh.taperedCylinderLit(basePose, ichorLit, 0.0F, 1.50F, 6.05F, 0.0F,
                sacR * 0.86F, sacR, 10, 0.0F, ir, ig, ib, 255, deepLight);
        // 从偏心主心顶端裂口微露的血珀心核
        CoreVfxMesh.organicHeartSac(basePose, ichorLit, 0.62F, 7.62F, -0.34F,
                0.72F * (0.94F + beatCrown * 0.16F), 0.80F * (0.94F + beatCrown * 0.16F),
                0.66F * (0.94F + beatCrown * 0.16F),
                5, 0.16F, 0.5F, ir, ig, ib, 255, deepLight);

        // =========================================================================
        // 5. 纯正下界像素孢子微粒 + 克制深层血珀脉光（零模糊雾球、零霓虹线网）
        // =========================================================================
        VertexConsumer sporeVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("bio_spores", CoreVfxMesh.TEX_BIO_SPORE));
        CoreVfxMesh.billboard(m, sporeVc, camera, 0.62F, 7.62F, -0.34F,
                1.45F + beatCrown * 0.28F, 1.45F + beatCrown * 0.28F, 0.0F,
                emberR, emberG, emberB, (int) ((108 + beatCrown * 62) * activity));
        for (int i = 0; i < 4; i++) {
            float ang = (float) Math.toRadians(10.0F + i * 90.0F);
            float wx = (float) (-Math.sin(ang) * 1.66F);
            float wz = (float) (Math.cos(ang) * 1.66F);
            float r = 0.38F + beatMid * 0.12F;
            CoreVfxMesh.billboard(m, sporeVc, camera, wx, 3.80F, wz, r * 0.65F, r * 1.35F, 0.0F,
                    emberR, emberG, emberB, (int) ((88 + beatMid * 58) * activity));
        }
        // 26 枚非对称飘浮的下界血尘像素微粒
        for (int i = 0; i < 26; i++) {
            float life = ((time * (0.0055F + (i % 4) * 0.0018F)) + i * 0.173F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI);
            float ang = i * 2.39996F + (float) Math.sin(time * 0.014F + i) * 0.25F;
            float rad = 1.25F + (i % 5) * 0.72F + (float) Math.sin(life * TWO_PI + i) * 0.30F;
            float py = 1.85F + (i % 3) * 2.25F + life * 4.40F;
            float sc = 0.085F + (i % 3) * 0.028F;
            CoreVfxMesh.billboard(m, sporeVc, camera,
                    (float) Math.cos(ang) * rad, py, (float) Math.sin(ang) * rad,
                    sc, sc, 0.0F, emberR, emberG, emberB, (int) (fade * 165 * activity));
        }

        // 4 条顺不规则动脉爬升的暗血搏动脉波
        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        float[] veinAngles = {0.42F, 1.95F, 3.55F, 5.10F};
        for (int v = 0; v < veinAngles.length; v++) {
            float prog = (time * speed * 1.10F + v * 0.27F) % 1.0F;
            float y0 = 1.65F + prog * 4.45F;
            float y1 = Math.min(6.45F, y0 + 0.52F);
            float a0 = veinAngles[v] + (float) Math.sin(prog * 5.0F + v) * 0.28F;
            float a1 = veinAngles[v] + (float) Math.sin((prog + 0.08F) * 5.0F + v) * 0.28F;
            float r = 1.56F;
            EnergyVfxPrimitives.cameraFacingBeam(m, glow, camera,
                    (float) (-Math.sin(a0) * r), y0, (float) (Math.cos(a0) * r),
                    (float) (-Math.sin(a1) * r), y1, (float) (Math.cos(a1) * r),
                    0.052F, bloodR, bloodG, bloodB, (int) (Math.sin(prog * Math.PI) * 115 * activity));
        }
    }

    /**
     * 雕塑级 Blender 血肉骸骨圣心专属活体氛围：保留完整雕塑骨肋与圣心剪影，
     * 仅在心核裂隙（Y=base+5.00）与四角骨冠血珀囊（±1.85, base+8.95, ±1.85）叠加脉动辉光与漂浮孢子。
     */
    private static void renderSculptedLivingVfx(Matrix4f m, MultiBufferSource buffer, Vec3 camera,
                                                float time, float activity, float speed,
                                                float beat0, float beatMid, float beatCrown,
                                                int emberR, int emberG, int emberB,
                                                int bloodR, int bloodG, int bloodB, float floorOffsetY) {
        float baseY = floorOffsetY;
        float heartY = baseY + 5.00F;
        float crownSacY = baseY + 8.95F;

        VertexConsumer sporeVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("bio_spores", CoreVfxMesh.TEX_BIO_SPORE));
        // 圣心裂隙搏动温光
        CoreVfxMesh.billboard(m, sporeVc, camera, 0.0F, heartY, 0.0F,
                2.05F + beat0 * 0.36F, 2.15F + beat0 * 0.38F, 0.0F,
                emberR, emberG, emberB, (int) ((92 + beat0 * 58) * activity));
        // 四角骨冠血珀囊呼吸辉光
        for (int sx : new int[]{-1, 1}) {
            for (int sz : new int[]{-1, 1}) {
                float r = 0.72F + beatCrown * 0.16F;
                CoreVfxMesh.billboard(m, sporeVc, camera, sx * 1.85F, crownSacY, sz * 1.85F,
                        r, r, 0.0F, 255, 178, 62, (int) ((112 + beatCrown * 62) * activity));
            }
        }
        // 沿圣心与八骨肋缓缓上升的血珀孢子微粒
        for (int i = 0; i < 30; i++) {
            float life = ((time * (0.0052F + (i % 4) * 0.0016F)) + i * 0.173F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI);
            float ang = i * 2.39996F + (float) Math.sin(time * 0.014F + i) * 0.25F;
            float rad = 1.65F + (i % 5) * 0.68F + (float) Math.sin(life * TWO_PI + i) * 0.26F;
            float py = baseY + 1.40F + (i % 3) * 2.10F + life * 4.80F;
            float sc = 0.095F + (i % 3) * 0.030F;
            CoreVfxMesh.billboard(m, sporeVc, camera,
                    (float) Math.cos(ang) * rad, py, (float) Math.sin(ang) * rad,
                    sc, sc, 0.0F, emberR, emberG, emberB, (int) (fade * 168 * activity));
        }
        // 4 条沿八肋内缘爬升的暗血搏动脉波
        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        for (int v = 0; v < 4; v++) {
            float prog = (time * speed * 1.05F + v * 0.25F) % 1.0F;
            float y0 = baseY + 2.00F + prog * 5.80F;
            float y1 = Math.min(baseY + 8.20F, y0 + 0.62F);
            float ang = (float) Math.toRadians(22.5F + v * 90.0F);
            float r = 2.85F + (float) Math.sin(prog * Math.PI) * 0.65F;
            EnergyVfxPrimitives.cameraFacingBeam(m, glow, camera,
                    (float) Math.cos(ang) * r, y0, (float) Math.sin(ang) * r,
                    (float) Math.cos(ang) * r, y1, (float) Math.sin(ang) * r,
                    0.065F, bloodR, bloodG, bloodB, (int) ((85 + beatMid * 55) * Math.sin(prog * Math.PI) * activity));
        }
    }

    private static void renderOrganicVine(PoseStack.Pose pose, VertexConsumer vc,
                                          float[][] pts, int packedLight) {
        for (int i = 0; i < pts.length - 1; i++) {
            float[] a = pts[i], b = pts[i + 1];
            CoreVfxMesh.litTubeBetween(pose, vc, a[0], a[1], a[2], b[0], b[1], b[2],
                    a[3], b[3], 7, 184, 152, 158, 255, packedLight);
        }
    }

    static float cardiacBeat(float cycle) {
        float p = cycle % 1.0F;
        if (p < 0.0F) p += 1.0F;
        double lub = Math.exp(-Math.pow((p - 0.15) / 0.060, 2.0));
        double dub = Math.exp(-Math.pow((p - 0.34) / 0.082, 2.0)) * 0.62;
        return (float) Math.min(1.0, lub + dub);
    }
}
