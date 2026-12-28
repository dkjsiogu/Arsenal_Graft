package com.arsenalgraft.client.renderer;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 动作缓动曲线与新增像素 VFX 贴图完整性回归。 */
class VfxEasingsTest {

    @Test
    void easingCurvesDeliverAnticipationAccelerationOvershootAndHitstop() {
        // 重力加速曲线前期蓄力慢、后期急速猛坠
        assertTrue(VfxEasings.easeInCubic(0.25F) < 0.05F);
        assertTrue(VfxEasings.easeInCubic(0.85F) > 0.60F);
        assertEquals(1.0F, VfxEasings.easeInCubic(1.0F), 1e-5F);

        // 爆发冲击曲线前 25% 冲出过半行程、后段平滑滑停
        assertTrue(VfxEasings.easeOutQuart(0.25F) > 0.65F);
        assertEquals(1.0F, VfxEasings.easeOutQuart(1.0F), 1e-5F);

        // 弹性过冲：中段超过 1.0，终点精确锁回 1.0
        assertTrue(VfxEasings.easeOutBack(0.65F, 1.5F) > 1.0F);
        assertEquals(1.0F, VfxEasings.easeOutBack(1.0F, 1.5F), 1e-5F);

        // 触地压扁：先压到 ~0.68 再弹性回弹到 ~0.92
        assertTrue(VfxEasings.impactSquashY(0.16F) < 0.72F);
        assertTrue(VfxEasings.impactSquashY(0.50F) > 0.88F);

        // Hitstop 停顿期严格保持 1.0，之后单调衰减至 0
        assertEquals(1.0F, VfxEasings.holdThenFade(0.15F, 0.20F), 1e-5F);
        assertEquals(0.0F, VfxEasings.holdThenFade(1.0F, 0.20F), 1e-5F);

        // 次级运动相位延迟确实让内翼与外翼错峰拍打
        float inner = VfxEasings.wingStroke(1.2F, 0.0F);
        float outer = VfxEasings.wingStroke(1.2F, 0.85F);
        assertTrue(Math.abs(inner - outer) > 0.2F);
    }

    @Test
    void allCombatAndMountainVfxTexturesExistAndLoadCleanly() throws Exception {
        List<String> files = List.of(
                "mountain_impact_ring.png",
                "mountain_lock_sigil.png",
                "blade_wave_arc.png",
                "hex_deflect_shield.png",
                "guillotine_slash.png",
                "steam_shock_ring.png",
                "arcane_cataclysm_sigil.png",
                "arcane_gravity_vortex.png",
                "wing_feather_vane.png",
                "mountain_rock_facade.png"
        );
        for (String name : files) {
            String path = "assets/arsenalgraft/textures/vfx/" + name;
            try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
                assertNotNull(in, "缺少 VFX 贴图: " + path);
                BufferedImage img = ImageIO.read(in);
                assertNotNull(img, "无法解析 VFX 贴图: " + path);
                assertTrue(img.getWidth() >= 64 && img.getHeight() >= 64, "贴图分辨率过小: " + name);
            }
        }
    }
}
