package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;

/**
 * 镇守仪式渲染调色板的单一来源。
 *
 * <p>原先 RiftVesselRenderer 与 RiftMechanicalAltarRenderer 各自重复声明整组
 * 魔法/生体色值,一侧调整另一侧就失配。这里统一收敛:凡与流派主色/强调色重叠的,
 * 直接派生自 {@link RiftRitualRoute}(HUD/面板同源),其余细节色在此定义。
 */
public final class RiftPalette {
    private RiftPalette() {
    }

    /**
     * 魔法侧主色(紫晶)。
     * 注意:渲染器填充主色是 accent 色(紫晶),route 的 primary 是 HUD 展示用的冷白——
     * 两者语义不同,这里必须取 accent,否则魔法核心/容器会从紫晶变白。
     */
    public static final int MAGIC = RiftRitualRoute.MAGIC.accentColor();
    /** 魔法侧能量流(冷白)。 */
    public static final int MAGIC_FLOW = RiftRitualRoute.MAGIC.primaryColor();
    /** 魔法侧回响(蓝紫)。 */
    public static final int MAGIC_ECHO = 0xFF5D7DFF;
    /** 魔法核心蓝。 */
    public static final int MAGIC_CORE_BLUE = 0xFF8EF0FF;
    /** 治理器稳定蓝(Governor 激活/稳定态)。 */
    public static final int GOVERNOR_BLUE = 0xFF9FD8FF;
    /** 魔法容器边缘。 */
    public static final int MAGIC_VESSEL_RIM = 0xFF6B5AD1;
    /** 魔法虚空石。 */
    public static final int MAGIC_VOID_STONE = 0xFF4A3564;
    /** 魔法深石。 */
    public static final int MAGIC_DEEP_STONE = 0xFF664D7D;
    /** 魔法符文石。 */
    public static final int MAGIC_RUNE_STONE = 0xFF6A4E96;
    /** 魔法紫晶石。 */
    public static final int MAGIC_AMETHYST_STONE = 0xFF6049B6;
    /** 魔法危险(洋红)。 */
    public static final int MAGIC_DANGER = 0xFFE04BD8;

    /** 生体侧主色(暗红)。 */
    public static final int BIO = RiftRitualRoute.HETEROGRAFT.accentColor();
    /** 生体组织(肉粉)。 */
    public static final int BIO_TISSUE = RiftRitualRoute.SURVIVAL.accentColor();
    /** 生体抑制(冷绿)。 */
    public static final int BIO_GREEN = RiftRitualRoute.SURVIVAL.primaryColor();
    /** 生体危险(深紫红)。 */
    public static final int BIO_DARK = 0xFF5C1830;
}
