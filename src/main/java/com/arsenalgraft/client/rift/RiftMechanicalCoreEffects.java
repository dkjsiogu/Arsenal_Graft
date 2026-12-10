package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 融入原版 MC 建筑语言的浑然一体重工机械核心：零外挂割裂部件、单一锻铁炉芯破碎滚筒、无缝衔接炉腹的多级实心体素装甲钻锥与像素化营火黑烟余烬。 */
final class RiftMechanicalCoreEffects {
    private RiftMechanicalCoreEffects() {}

    static void render(PoseStack pose, MultiBufferSource buffer, RiftCuboidRenderer cube,
                       Vec3 camera, float time, RiftRitualVisualState state) {
        render(pose, buffer, cube, camera, time, state, false, 0.0F, false);
    }

    static void render(PoseStack pose, MultiBufferSource buffer, RiftCuboidRenderer cube,
                       Vec3 camera, float time, RiftRitualVisualState state,
                       boolean conquest, float floorOffsetY) {
        render(pose, buffer, cube, camera, time, state, conquest, floorOffsetY, false);
    }

    static void render(PoseStack pose, MultiBufferSource buffer, RiftCuboidRenderer cube,
                       Vec3 camera, float time, RiftRitualVisualState state,
                       boolean conquest, float floorOffsetY, boolean sculpted) {
        float activity = Math.max(0.25F, activity(state.phase(), state.phaseTicks()));
        float stress = state.dangerIntensity();
        float pulse = (float) Math.sin(time * (0.12F + stress * 0.22F));
        float breath = 0.5F + 0.5F * pulse;
        float aperture = 0.48F + activity * 0.52F;
        float speed = 0.60F + activity * (1.05F + state.extractionRate() * 2.0F);
        int fullBright = RiftCuboidRenderer.FULL_BRIGHT;
        int worldLight = cube.packedLight();
        int glowTint = stress > 0.55F ? 0xFFFF5A28 : 0xFFF2A438;

        RiftCuboidRenderer darkAlloy = RiftCuboidRenderer.textured(pose, buffer, worldLight, CoreVfxMesh.TEX_DARK_ALLOY);
        RiftCuboidRenderer steel = RiftCuboidRenderer.textured(pose, buffer, worldLight, CoreVfxMesh.TEX_MACHINED_STEEL);
        RiftCuboidRenderer brass = RiftCuboidRenderer.textured(pose, buffer, worldLight, CoreVfxMesh.TEX_AGED_BRASS);
        RiftCuboidRenderer emitter = RiftCuboidRenderer.textured(pose, buffer, fullBright, CoreVfxMesh.TEX_THERMAL_EMITTER);
        RiftCuboidRenderer glowStrip = RiftCuboidRenderer.textured(pose, buffer, fullBright, CoreVfxMesh.TEX_PRESSURE_LIGHT);

        if (sculpted) {
            renderSculptedEffects(pose, buffer, darkAlloy, glowStrip, camera, time,
                    activity, stress, breath, aperture, speed, fullBright, conquest, floorOffsetY);
            return;
        }

        float drillTop = 2.86F;
        float drillTip = conquest ? Math.max(-2.60F, floorOffsetY) : 0.26F;
        float bodySpan = Math.max(1.20F, (drillTop - 0.54F) - (drillTip + 0.34F) - 0.24F);

        // =========================================================================
        // 1. 浑然一体的实体体素重工结构（全部严丝合缝贴合原机身，零悬空散件、零外挂圆轮！）
        // =========================================================================

        // --- 1A. 暗钢主体：炉腔重型锻铁破碎主轴、锁销套筒、与炉腹无缝咬合的 4 级渐缩体素装甲钻锥 ---
        for (int side = -1; side <= 1; side += 2) {
            float lock = state.maintenanceTicks() > 0 ? -0.18F
                    : pulse * (0.045F + stress * 0.10F) - (1.0F - activity) * 0.16F;
            for (int face = -1; face <= 1; face += 2) {
                darkAlloy.boxAt(0xFFC4C2C0, side * 1.78F, 6.12F + lock, face * 1.14F, 0.54F, 1.54F, 0.44F);
            }
        }
        // 炉膛正中精悍厚重的锻铁破碎主轴（让炽热岩浆炉膛完整透出，主轴在烈焰前形成醒目剪影！）
        pose.pushPose();
        pose.translate(0.0F, 4.08F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(time * speed * 1.85F));
        darkAlloy.boxAt(0xFFC0BEB8, 0.0F, 0.0F, 0.0F, 5.55F, 0.36F, 0.36F);
        for (int i = -2; i <= 2; i++) {
            float bx = i * 1.05F;
            darkAlloy.boxAt(0xFFC8C6C0, bx, 0.0F, 0.0F, 0.28F, 0.82F, 0.26F);
            darkAlloy.boxAt(0xFFC0BEB8, bx, 0.0F, 0.0F, 0.28F, 0.26F, 0.82F);
        }
        pose.popPose();

        // 炉腹下方无缝衔接的巨型体素阶梯式掘地钻锥（直接还原概念图厚重下探体素钻头，严丝合缝零悬空件！）
        // 顶座：厚实暗钢方座直接咬进炉腹底面
        darkAlloy.boxAt(0xFFC4C2BC, 0.0F, drillTop - 0.22F, 0.0F, 2.75F, 0.68F, 2.75F);
        darkAlloy.boxAtRotated(0xFFBCBAB4, 0.0F, drillTop - 0.34F, 0.0F, 0.0F, 45.0F, 0.0F, 2.55F, 0.52F, 2.55F);

        // 4 级实心体素渐缩反旋装甲钻节（双 45° 交错方块组成厚重体素八棱钻体，节间留炽热岩浆散热缝）
        float[] tierW = {1.98F, 1.50F, 1.04F, 0.62F};
        float[] tierHFrac = {0.27F, 0.26F, 0.25F, 0.22F};
        float cursorY = drillTop - 0.54F;
        for (int tier = 0; tier < 4; tier++) {
            float th = Math.max(0.28F, bodySpan * tierHFrac[tier]);
            float cy = cursorY - th * 0.5F;
            float w = tierW[tier];
            float dir = (tier % 2 == 0) ? 1.0F : -1.0F;
            float rot = dir * time * speed * (1.2F + tier * 0.55F);

            pose.pushPose();
            pose.translate(0.0F, cy, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(rot));
            darkAlloy.boxAt(0xFFC0BEB8, 0.0F, 0.0F, 0.0F, w, th, w);
            pose.mulPose(Axis.YP.rotationDegrees(45.0F));
            steel.boxAt(0xFFD8D4CE, 0.0F, 0.0F, 0.0F, w * 0.96F, th * 0.88F, w * 0.96F);
            pose.popPose();

            // 节间紧致古黄铜压箍（把每节钻体牢牢箍成一体，绝无零散漂浮感）
            pose.pushPose();
            pose.translate(0.0F, cy + th * 0.42F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(-rot * 0.5F));
            brass.boxAt(0xFFF0DEC0, 0.0F, 0.0F, 0.0F, w + 0.14F, 0.14F, w + 0.14F);
            pose.popPose();

            // 节间深槽内透出的饱满岩浆热缝（昼夜都能一眼读到钻头内部的熔融核心！）
            if (tier < 3) {
                glowStrip.boxAt(fullBright, 0xFFFFA838, 0.0F, cy - th * 0.52F, 0.0F,
                        w * 0.94F, 0.18F, w * 0.94F);
            }
            cursorY -= (th + 0.08F);
        }
        // 最底端刺入熔渣坑的炽白钻尖方块体素矛头
        pose.pushPose();
        pose.translate(0.0F, drillTip + 0.24F, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(time * speed * 3.2F));
        glowStrip.boxAt(fullBright, 0xFFFFD878, 0.0F, 0.0F, 0.0F, 0.36F, 0.56F, 0.36F);
        pose.mulPose(Axis.YP.rotationDegrees(45.0F));
        darkAlloy.boxAt(0xFFC2C0BA, 0.0F, 0.22F, 0.0F, 0.48F, 0.30F, 0.48F);
        pose.popPose();

        // --- 1B. 机身齐平机械动件：锁销滑块、顶部黄铜调速十字轮、肩轴承内齐平黄铜转阀（绝不外突割裂！） ---
        for (int side = -1; side <= 1; side += 2) {
            float lock = state.maintenanceTicks() > 0 ? -0.18F
                    : pulse * (0.045F + stress * 0.10F) - (1.0F - activity) * 0.16F;
            for (int face = -1; face <= 1; face += 2) {
                steel.boxAt(0xFFDCD8D2, side * 1.78F, 5.56F + lock, face * 1.38F, 0.68F, 0.28F, 0.22F);
                brass.boxAt(0xFFF0DEC0, side * 1.78F, 6.55F + lock, face * 1.38F, 0.58F, 0.16F, 0.20F);
                // 紧嵌在原肩部圆轴承中心、完全齐平机身的慢转黄铜十字阀（与原模型浑然一体！）
                pose.pushPose();
                pose.translate(side * 4.94F, 6.86F, face * 1.24F);
                pose.mulPose(Axis.ZP.rotationDegrees(side * time * speed * 1.25F));
                brass.boxAt(0xFFF0DEC0, 0.0F, 0.0F, 0.0F, 0.62F, 0.14F, 0.10F);
                brass.boxAt(0xFFF0DEC0, 0.0F, 0.0F, 0.0F, 0.14F, 0.62F, 0.10F);
                pose.popPose();
            }
            pose.pushPose();
            pose.translate(side * 2.15F, 7.56F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(side * time * speed * 2.2F));
            brass.boxAt(0xFFF0DEC0, 0.0F, 0.0F, 0.0F, 0.86F, 0.14F, 0.20F);
            brass.boxAt(0xFFF0DEC0, 0.0F, 0.0F, 0.0F, 0.20F, 0.14F, 0.86F);
            pose.popPose();
        }

        // --- 1C. 克制嵌入式高温仪表槽、烟囱顶口与散热百叶内光 ---
        for (int side = -1; side <= 1; side += 2) {
            float lock = state.maintenanceTicks() > 0 ? -0.18F
                    : pulse * (0.045F + stress * 0.10F) - (1.0F - activity) * 0.16F;
            for (int face = -1; face <= 1; face += 2) {
                glowStrip.boxAt(fullBright, glowTint, side * 1.78F, 6.08F + lock, face * 1.40F,
                        0.12F, 0.70F * activity, 0.08F);
                glowStrip.boxAt(fullBright, 0xFFFF9A34, side * 2.75F, 9.04F, face * 0.68F,
                        0.28F, 0.08F, 0.28F);
                emitter.boxAt(fullBright, 0xFFFFB24A, side * 0.82F, 6.62F, face * 1.12F,
                        0.96F, 0.42F, 0.06F);
            }
        }
        float level = Math.max(0.20F, state.vesselFill());
        glowStrip.boxAt(fullBright, glowTint, -0.90F + level * 0.90F, 6.08F, -1.24F,
                Math.max(0.32F, level * 1.82F), 0.18F, 0.12F);
        glowStrip.boxAt(fullBright, glowTint, -0.90F + level * 0.90F, 6.08F, 1.24F,
                Math.max(0.32F, level * 1.82F), 0.18F, 0.12F);

        // =========================================================================
        // 2. 纯正原版像素化熔炉火幕、岩浆钻坑、方块烟羽与铁砧火星（ZERO 模糊 CGI！）
        // =========================================================================
        Matrix4f baseM = pose.last().pose();

        // 2A. 深层像素黑炭炉膛背板
        VertexConsumer dark = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_OCCLUSION);
        fillQuadTri(baseM, dark, -3.14F, 3.24F, 0.0F, 3.14F, 3.24F, 0.0F,
                3.14F, 4.94F, 0.0F, -3.14F, 4.94F, 0.0F, 10, 4, 4, 244);

        // 2B. 炽烈像素化岩浆炉膛火幕（双层纵深：内腔炉壁 z=±0.24 与近口热幕 z=±0.62，昼夜炉火通明！）
        VertexConsumer mawVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_maw", CoreVfxMesh.TEX_MECH_MAW));
        int mawGreen = (int) (220 - stress * 68);
        int mawBlue = (int) (142 - stress * 56);
        int mawAlpha = (int) (222 + activity * 30 + breath * 8);
        float mawHalfH = 0.88F + aperture * 0.18F + breath * 0.04F;
        for (float zLayer : new float[]{-0.26F, 0.26F, -0.66F, 0.66F}) {
            float layerScale = Math.abs(zLayer) > 0.4F ? 0.72F : 1.0F;
            CoreVfxMesh.quad(baseM, mawVc,
                    -3.14F, 4.08F - mawHalfH * layerScale, zLayer, 0, 1,
                    3.14F, 4.08F - mawHalfH * layerScale, zLayer, 1, 1,
                    3.14F, 4.08F + mawHalfH * layerScale, zLayer, 1, 0,
                    -3.14F, 4.08F + mawHalfH * layerScale, zLayer, 0, 0,
                    255, mawGreen, mawBlue, (int) (mawAlpha * (Math.abs(zLayer) > 0.4F ? 0.78F : 1.0F)));
        }

        // 2C. 钻尖落点像素岩浆裂池 + 概念图风格飞溅熔岩小方块
        VertexConsumer poolVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_pool", CoreVfxMesh.TEX_MECH_POOL));
        float poolY = conquest ? floorOffsetY : (drillTip - 0.06F);
        float poolSize = (conquest ? 2.65F : 1.65F) + breath * 0.14F;
        CoreVfxMesh.horizontalDisc(baseM, poolVc, 0.0F, poolY, 0.0F, poolSize, time * 0.008F,
                255, 178, 76, (int) (192 + activity * 48));
        CoreVfxMesh.horizontalDisc(baseM, poolVc, 0.0F, poolY + 0.014F, 0.0F, poolSize * 0.52F, -time * 0.015F,
                255, 242, 176, (int) (208 + breath * 36));
        // 钻坑边沿弹跳起落的体素化炙热碎岩块（呼应概念图从熔岩坑迸裂而出的像素立方块！）
        for (int chunk = 0; chunk < 8; chunk++) {
            float life = ((time * (0.014F + (chunk % 3) * 0.003F) * speed) + chunk * 0.137F) % 1.0F;
            float ang = chunk * 0.785F + time * 0.018F;
            float rad = 0.65F + life * 1.55F;
            float cy = drillTip + 0.12F + (float) Math.sin(life * Math.PI) * (0.75F + (chunk % 3) * 0.35F);
            float sz = (0.14F + (chunk % 3) * 0.05F) * (1.0F - life * 0.45F);
            glowStrip.boxAtRotated(fullBright, chunk % 2 == 0 ? 0xFFFFB442 : 0xFFFF6E24,
                    (float) Math.cos(ang) * rad, cy, (float) Math.sin(ang) * rad,
                    time * 2.2F + chunk * 45, time * 1.7F, 0, sz, sz, sz);
        }

        // 2D. 轻盈原版营火风格像素烟羽（紧贴四座烟囱顶口柔缓飘散，绝不出现突兀黑斑块！）
        VertexConsumer smokeVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("mech_smoke", CoreVfxMesh.TEX_MECH_SMOKE));
        for (int i = 0; i < 16; i++) {
            float life = ((time * (0.0085F + (i % 3) * 0.002F) * speed) + i * 0.213F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI) * (1.0F - life * 0.35F);
            int stack = i % 4;
            float sideX = (stack % 2 == 0 ? -1.0F : 1.0F) * 2.75F;
            float faceZ = (stack < 2 ? -1.0F : 1.0F) * 0.68F;
            float sx = sideX + (float) Math.sin(time * 0.035F + i * 1.7F) * (0.06F + life * 0.24F) + life * 0.22F;
            float sz = faceZ + (float) Math.cos(time * 0.030F + i * 2.1F) * (0.05F + life * 0.20F);
            float sy = 9.08F + life * 2.15F;
            float sc = 0.24F + life * 0.34F;
            CoreVfxMesh.billboard(baseM, smokeVc, camera, sx, sy, sz, sc, sc, 0.0F,
                    212, 206, 198, (int) (fade * 112 * activity));
        }

        // 2E. 像素铁砧火星与烟囱余烬（16x16 锐利像素点，零模糊光斑）
        VertexConsumer sparkVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_sparks", CoreVfxMesh.TEX_MECH_SPARK));
        for (int i = 0; i < 28; i++) {
            float life = ((time * (0.015F + (i % 4) * 0.004F) * speed) + i * 0.173F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI);
            if (i < 12) {
                float face = (i % 2 == 0) ? -1.0F : 1.0F;
                float sx = ((i * 1.37F % 5.0F) - 2.5F) * (1.0F + life * 0.16F);
                float sy = 3.76F + life * 2.65F;
                float sz = face * (1.28F + life * 0.85F);
                float sc = 0.095F + (i % 3) * 0.025F;
                CoreVfxMesh.billboard(baseM, sparkVc, camera, sx, sy, sz, sc, sc, 0.0F,
                        255, 196, 86, (int) (fade * 225 * activity));
            } else if (i < 20) {
                float ang = i * 1.18F + time * 0.075F * speed;
                float rad = 0.45F + life * 2.05F;
                float sy = drillTip + 0.10F + (float) Math.sin(life * Math.PI) * 1.20F;
                float sc = 0.10F + (i % 2) * 0.03F;
                CoreVfxMesh.billboard(baseM, sparkVc, camera,
                        (float) Math.cos(ang) * rad, sy, (float) Math.sin(ang) * rad, sc, sc, 0.0F,
                        255, 180, 68, (int) (fade * 225 * activity));
            } else {
                int stack = i % 4;
                float sideX = (stack % 2 == 0 ? -1.0F : 1.0F) * 2.75F;
                float faceZ = (stack < 2 ? -1.0F : 1.0F) * 0.68F;
                float sx = sideX + (float) Math.sin(time * 0.05F + i * 1.9F) * (0.08F + life * 0.20F);
                float sz = faceZ + (float) Math.cos(time * 0.04F + i * 2.3F) * (0.08F + life * 0.18F);
                float sy = 9.10F + life * 1.95F;
                float sc = 0.090F + (i % 2) * 0.025F;
                CoreVfxMesh.billboard(baseM, sparkVc, camera, sx, sy, sz, sc, sc, 0.0F,
                        255, 168, 52, (int) (fade * 215 * activity));
            }
        }
    }

    /**
     * 雕塑级 Blender 机械堡垒专属动态特效：精准对齐熔炉巨口（Y=base+4.80）、
     * 底部熔渣坑（Y=base+0.08）与顶部双斜烟囱（X=±2.20, Y=base+10.35），不叠加旧版外挂方块。
     */
    private static void renderSculptedEffects(PoseStack pose, MultiBufferSource buffer,
                                              RiftCuboidRenderer darkAlloy, RiftCuboidRenderer glowStrip,
                                              Vec3 camera, float time, float activity, float stress,
                                              float breath, float aperture, float speed, int fullBright,
                                              boolean conquest, float floorOffsetY) {
        float baseY = conquest ? floorOffsetY : 0.0F;
        float mawY = baseY + 4.80F;
        float poolY = baseY + 0.10F;
        float chimneyY = baseY + 10.35F;

        // 1. 熔炉巨口内部缓慢滚转的锻铁破碎主轴
        pose.pushPose();
        pose.translate(0.0F, mawY, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(time * speed * 1.65F));
        darkAlloy.boxAt(0xFFC0BEB8, 0.0F, 0.0F, 0.0F, 4.70F, 0.34F, 0.34F);
        for (int i = -2; i <= 2; i++) {
            float bx = i * 0.92F;
            darkAlloy.boxAt(0xFFC8C6C0, bx, 0.0F, 0.0F, 0.24F, 0.78F, 0.24F);
            darkAlloy.boxAt(0xFFC0BEB8, bx, 0.0F, 0.0F, 0.24F, 0.24F, 0.78F);
        }
        pose.popPose();

        // 2. 双层纵深像素化熔炉火幕（透出獠牙炉口，昼夜通明）
        Matrix4f baseM = pose.last().pose();
        VertexConsumer mawVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_maw", CoreVfxMesh.TEX_MECH_MAW));
        int mawGreen = (int) (220 - stress * 68);
        int mawBlue = (int) (142 - stress * 56);
        int mawAlpha = (int) (218 + activity * 30 + breath * 8);
        float mawHalfH = 0.86F + aperture * 0.16F + breath * 0.04F;
        for (float zLayer : new float[]{-0.28F, 0.28F, -0.78F, 0.78F}) {
            float layerScale = Math.abs(zLayer) > 0.5F ? 0.78F : 1.0F;
            CoreVfxMesh.quad(baseM, mawVc,
                    -2.45F, mawY - mawHalfH * layerScale, zLayer, 0, 1,
                    2.45F, mawY - mawHalfH * layerScale, zLayer, 1, 1,
                    2.45F, mawY + mawHalfH * layerScale, zLayer, 1, 0,
                    -2.45F, mawY + mawHalfH * layerScale, zLayer, 0, 0,
                    255, mawGreen, mawBlue, (int) (mawAlpha * (Math.abs(zLayer) > 0.5F ? 0.72F : 1.0F)));
        }

        // 3. 底座中央熔渣坑炽热余烬池与迸射炙热碎岩
        VertexConsumer poolVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_pool", CoreVfxMesh.TEX_MECH_POOL));
        float poolSize = (conquest ? 2.45F : 1.85F) + breath * 0.12F;
        CoreVfxMesh.horizontalDisc(baseM, poolVc, 0.0F, poolY, 0.0F, poolSize, time * 0.008F,
                255, 178, 76, (int) (188 + activity * 44));
        CoreVfxMesh.horizontalDisc(baseM, poolVc, 0.0F, poolY + 0.02F, 0.0F, poolSize * 0.52F, -time * 0.015F,
                255, 242, 176, (int) (204 + breath * 36));
        for (int chunk = 0; chunk < 6; chunk++) {
            float life = ((time * (0.013F + (chunk % 3) * 0.003F) * speed) + chunk * 0.167F) % 1.0F;
            float ang = chunk * 1.047F + time * 0.018F;
            float rad = 0.55F + life * 1.45F;
            float cy = poolY + 0.14F + (float) Math.sin(life * Math.PI) * (0.72F + (chunk % 3) * 0.28F);
            float sz = (0.13F + (chunk % 2) * 0.04F) * (1.0F - life * 0.45F);
            glowStrip.boxAtRotated(fullBright, chunk % 2 == 0 ? 0xFFFFB442 : 0xFFFF6E24,
                    (float) Math.cos(ang) * rad, cy, (float) Math.sin(ang) * rad,
                    time * 2.2F + chunk * 45, time * 1.7F, 0, sz, sz, sz);
        }

        // 4. 顶部双斜烟囱飘散的像素化营火黑烟羽
        VertexConsumer smokeVc = buffer.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("mech_smoke", CoreVfxMesh.TEX_MECH_SMOKE));
        for (int i = 0; i < 16; i++) {
            float life = ((time * (0.0085F + (i % 3) * 0.002F) * speed) + i * 0.213F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI) * (1.0F - life * 0.35F);
            float sideX = (i % 2 == 0 ? -1.0F : 1.0F) * 2.20F;
            float sx = sideX + (float) Math.sin(time * 0.035F + i * 1.7F) * (0.08F + life * 0.26F) + life * 0.24F;
            float sz = (float) Math.cos(time * 0.030F + i * 2.1F) * (0.08F + life * 0.22F);
            float sy = chimneyY + life * 2.45F;
            float sc = 0.28F + life * 0.38F;
            CoreVfxMesh.billboard(baseM, smokeVc, camera, sx, sy, sz, sc, sc, 0.0F,
                    212, 206, 198, (int) (fade * 116 * activity));
        }

        // 5. 炉口与双烟囱迸发的像素铁砧火星
        VertexConsumer sparkVc = buffer.getBuffer(RiftVfxRenderTypes.emissiveAdditive("mech_sparks", CoreVfxMesh.TEX_MECH_SPARK));
        for (int i = 0; i < 24; i++) {
            float life = ((time * (0.015F + (i % 4) * 0.004F) * speed) + i * 0.173F) % 1.0F;
            float fade = (float) Math.sin(life * Math.PI);
            if (i < 12) {
                float face = (i % 2 == 0) ? -1.0F : 1.0F;
                float sx = ((i * 1.37F % 4.4F) - 2.2F) * (1.0F + life * 0.15F);
                float sy = mawY - 0.35F + life * 2.35F;
                float sz = face * (2.15F + life * 0.95F);
                float sc = 0.10F + (i % 3) * 0.025F;
                CoreVfxMesh.billboard(baseM, sparkVc, camera, sx, sy, sz, sc, sc, 0.0F,
                        255, 196, 86, (int) (fade * 225 * activity));
            } else {
                float sideX = (i % 2 == 0 ? -1.0F : 1.0F) * 2.20F;
                float sx = sideX + (float) Math.sin(time * 0.05F + i * 1.9F) * (0.09F + life * 0.24F);
                float sz = (float) Math.cos(time * 0.04F + i * 2.3F) * (0.09F + life * 0.22F);
                float sy = chimneyY + 0.05F + life * 2.15F;
                float sc = 0.095F + (i % 2) * 0.025F;
                CoreVfxMesh.billboard(baseM, sparkVc, camera, sx, sy, sz, sc, sc, 0.0F,
                        255, 168, 52, (int) (fade * 215 * activity));
            }
        }
    }

    private static void fillQuadTri(Matrix4f m, VertexConsumer vc,
                                    float x0, float y0, float z0, float x1, float y1, float z1,
                                    float x2, float y2, float z2, float x3, float y3, float z3,
                                    int r, int g, int b, int a) {
        EnergyVfxPrimitives.coloredVertex(m, vc, x0, y0, z0, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(m, vc, x1, y1, z1, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(m, vc, x2, y2, z2, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(m, vc, x0, y0, z0, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(m, vc, x2, y2, z2, r, g, b, a);
        EnergyVfxPrimitives.coloredVertex(m, vc, x3, y3, z3, r, g, b, a);
    }

    static float seamHeight(int point) {
        if (point == 0 || point == 16) {
            return 0.10F;
        }
        float taper = Math.min(1, Math.min(point, 16 - point) / 2.0F);
        return taper * (0.70F + (point % 2 == 0 ? 0.13F : -0.10F));
    }

    static float activity(RiftRitualPhase phase, int phaseTicks) {
        return switch (phase) {
            case INACTIVE -> 0;
            case INTERRUPTED -> Math.max(0, 1 - phaseTicks / 24.0F) * 0.25F;
            case PRIMING -> Math.min(1, phaseTicks / 60.0F);
            case RETURNING -> 0.36F;
            default -> 1;
        };
    }
}
