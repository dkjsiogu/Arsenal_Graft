package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 武器贴图形状分析 —— 从物品 GUI 图标的 alpha 轮廓算出握持姿态参数,
 * 取代"按物品类型(instanceof)硬编码朝向"。
 *
 * <p>两个产出:</p>
 * <ul>
 *   <li>{@code rollDegrees}:把图标长轴(PCA 主轴)旋正到末端 +Y(bladeForward)所需的 ZP 滚转。
 *       剑图标 45° 斜 → ≈45°;三叉戟竖直 → ≈0°。作用端(刃/尖/头,面积大→质心偏向它)朝前。</li>
 *   <li>{@code centerOffsetX/Y}:沿分析后的物品轴计算贴图包围盒中心偏移,让斧头、三叉戟等非均匀贴图仍夹在轴线上。</li>
 * </ul>
 *
 * <p>形状只取决于贴图,按 {@link Item} 缓存。读不到贴图时回退剑行为 (45°, 居中)。</p>
 */
@OnlyIn(Dist.CLIENT)
final class MechanicalArmWeaponShape {

    static final MechanicalArmWeaponShape FALLBACK =
            new MechanicalArmWeaponShape(45.0f, 0.0f, 0.0f);

    private static final Map<Item, MechanicalArmWeaponShape> CACHE = new ConcurrentHashMap<>();
    private static final int ALPHA_SOLID = 8;
    private static final float MAX_CENTER_OFFSET = 0.14f;

    final float rollDegrees;
    final float centerOffsetX;
    final float centerOffsetY;

    private MechanicalArmWeaponShape(float rollDegrees, float centerOffsetX, float centerOffsetY) {
        this.rollDegrees = rollDegrees;
        this.centerOffsetX = centerOffsetX;
        this.centerOffsetY = centerOffsetY;
    }

    static MechanicalArmWeaponShape of(ItemStack stack) {
        if (stack.isEmpty()) {
            return FALLBACK;
        }
        return CACHE.computeIfAbsent(stack.getItem(), item -> analyze(stack));
    }

    /** 资源包重载后调用,丢弃旧贴图算出的形状。 */
    static void clearCache() {
        CACHE.clear();
    }

    private static MechanicalArmWeaponShape analyze(ItemStack stack) {
        try {
            Minecraft mc = Minecraft.getInstance();
            BakedModel model = mc.getItemRenderer().getModel(stack, mc.level, null, 0);
            TextureAtlasSprite sprite = model.getParticleIcon();
            NativeImage image = sprite.contents().getOriginalImage();
            MechanicalArmWeaponShape shape = fromImage(image);
            ArsenalGraft.LOGGER.debug("[weaponShape] {} sprite={} img={}x{} -> roll={} offset=({}, {})",
                    stack.getItem(), sprite.contents().name(),
                    image.getWidth(), image.getHeight(),
                    String.format("%.1f", shape.rollDegrees),
                    String.format("%.3f", shape.centerOffsetX),
                    String.format("%.3f", shape.centerOffsetY));
            return shape;
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.warn("[weaponShape] analyze failed for {}, using fallback", stack.getItem(), ex);
            return FALLBACK;
        }
    }

    /**
     * 图像坐标系:x→右、y→下。返回的 rollDegrees 是把主轴旋正到模型 +Y 的 ZP 角度。
     */
    private static MechanicalArmWeaponShape fromImage(NativeImage image) {
        int w = image.getWidth();
        int h = Math.min(image.getHeight(), w);   // 防动画贴图(高=宽×帧数):只取首帧方形
        if (w <= 0 || h <= 0) {
            return FALLBACK;
        }

        // 1) 实心掩膜 + 质心
        boolean[] solid = new boolean[w * h];
        double n = 0, sumX = 0, sumY = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int alpha = (image.getPixelRGBA(x, y) >>> 24) & 0xFF;
                if (alpha >= ALPHA_SOLID) {
                    solid[y * w + x] = true;
                    n++;
                    sumX += x;
                    sumY += y;
                }
            }
        }
        if (n < 3) {
            return FALLBACK;
        }
        double mx = sumX / n, my = sumY / n;

        // 2) PCA 协方差 → 主轴角
        double sxx = 0, syy = 0, sxy = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!solid[y * w + x]) {
                    continue;
                }
                double dx = x - mx, dy = y - my;
                sxx += dx * dx;
                syy += dy * dy;
                sxy += dx * dy;
            }
        }
        double theta = 0.5 * Math.atan2(2.0 * sxy, sxx - syy);
        double ax = Math.cos(theta), ay = Math.sin(theta);

        // 3) 定朝向:MC 手持物品图标约定——手柄在左下、作用端(刃/尖/头)在右上(图像系 +x/-y)。
        //    令主轴正向指右上,使作用端朝末端 +Y 前伸。比"质心偏移"稳健:刀身过图标中心时质心≈0,
        //    dot 判据符号随机,会让同样对角的剑/三叉戟差 180°(刀尖朝后)。
        if (ax - ay < 0.0) {
            ax = -ax;
            ay = -ay;
        }

        // 4) 旋正到模型 +Y:NONE 上下文里贴图"上"(-imgY)=模型+Y,主轴模型方向=(ax,-ay)
        double phi = Math.toDegrees(Math.atan2(-ay, ax));
        float roll = snapToItemAxis(normalizeDegrees((float) (90.0 - phi)));

        // PCA only finds the rough long axis. Vanilla item sprites are authored
        // on canonical 45-degree axes, so snap before centering. This
        // keeps large heads and tines from pulling the held shaft out of line.
        double snappedPhi = Math.toRadians(90.0f - roll);
        ax = Math.cos(snappedPhi);
        ay = -Math.sin(snappedPhi);

        // 5) 对称度:沿主轴镜像(v → -v)后查重合
        double perpX = -ay, perpY = ax;
        double centerX = (w - 1) * 0.5;
        double centerY = (h - 1) * 0.5;
        double minU = Double.POSITIVE_INFINITY;
        double maxU = Double.NEGATIVE_INFINITY;
        double minV = Double.POSITIVE_INFINITY;
        double maxV = Double.NEGATIVE_INFINITY;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!solid[y * w + x]) {
                    continue;
                }
                double cx = x - centerX, cy = y - centerY;
                double itemU = cx * ax + cy * ay;
                double itemV = cx * perpX + cy * perpY;
                minU = Math.min(minU, itemU);
                maxU = Math.max(maxU, itemU);
                minV = Math.min(minV, itemV);
                maxV = Math.max(maxV, itemV);

            }
        }
        float centerOffsetY = clampOffset((float) -(((minU + maxU) * 0.5) / 16.0));
        float centerOffsetX = clampOffset((float) -(((minV + maxV) * 0.5) / 16.0));
        return new MechanicalArmWeaponShape(roll, centerOffsetX, centerOffsetY);
    }

    /** 归一到 (-180, 180]。 */
    private static float normalizeDegrees(float degrees) {
        float d = degrees;
        while (d > 180.0f) {
            d -= 360.0f;
        }
        while (d <= -180.0f) {
            d += 360.0f;
        }
        return d;
    }

    private static float snapToItemAxis(float degrees) {
        return Math.round(degrees / 45.0f) * 45.0f;
    }

    private static float clampOffset(float offset) {
        return Math.max(-MAX_CENTER_OFFSET, Math.min(MAX_CENTER_OFFSET, offset));
    }
}
