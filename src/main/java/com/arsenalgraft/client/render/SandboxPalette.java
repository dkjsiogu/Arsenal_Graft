package com.arsenalgraft.client.render;

/**
 * 一个世界的「天与雾」——门内缩略图的色卡。
 *
 * <p>刻意不写死颜色：沙漠世界的天偏暖尘、雪原偏冷白、水乡偏青、密林偏湿绿、暗世界整体压暗。
 * 同一扇门里换一个世界，天幕、地平线与大气雾都要跟着换；这是「一眼认出是哪个世界」的一半，
 * 另一半在 {@link RealmSandboxMesh} 的高度尺度与树冠分层里。所有推导只吃快照自己的统计
 * （水／雪／沙／树占比、平均光照、主导群系染色），不引入任何新贴图或新资源。</p>
 *
 * <p>全部返回打包的 {@code 0xRRGGBB}；渲染侧只做乘性明暗，因此这里给的是「本来的颜色」。</p>
 */
final class SandboxPalette {
    /** 地平线的暖光（任何世界都有一点）。 */
    private static final int WARM = 0xF4D6B0;
    /** 雪原推到的冷白。 */
    private static final int SNOW_WHITE = 0xF6FAFF;
    /** 水乡推到的青。 */
    private static final int WATER_COOL = 0xCEE2EA;
    /** 干净天空的深蓝（晴天上方的本来颜色）。 */
    private static final int DEEP_BLUE = 0x6096D6;
    /** 沙／雪把天空推淡以后的浅蓝。 */
    private static final int PALE_BLUE = 0x96BEE8;
    /** 大气雾的冷灰。 */
    private static final int HAZE_COOL = 0xB0CEEC;
    /** 云的底色。 */
    private static final int CLOUD_BASE = 0xF4F7FB;

    private SandboxPalette() {}

    static int mix(int first, int second, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int r = (int) ((first >> 16 & 0xFF) + ((second >> 16 & 0xFF) - (first >> 16 & 0xFF)) * k);
        int g = (int) ((first >> 8 & 0xFF) + ((second >> 8 & 0xFF) - (first >> 8 & 0xFF)) * k);
        int b = (int) ((first & 0xFF) + ((second & 0xFF) - (first & 0xFF)) * k);
        return r << 16 | g << 8 | b;
    }

    static int shade(int rgb, float factor) {
        int r = (int) Math.min(255f, (rgb >> 16 & 0xFF) * factor);
        int g = (int) Math.min(255f, (rgb >> 8 & 0xFF) * factor);
        int b = (int) Math.min(255f, (rgb & 0xFF) * factor);
        return r << 16 | g << 8 | b;
    }

    /**
     * 由世界统计推出这一套天与雾。
     *
     * @param water 水面格占比         @param snow 雪／冰格占比
     * @param sand  沙格占比           @param tree 树冠格占比
     * @param light 平均光照（0–1）    @param dominant 出现最多的那一档群系染色
     */
    static Grade grade(float water, float snow, float sand, float tree, float light, int dominant) {
        int horizon = mix(WARM, SNOW_WHITE, Math.min(1f, snow * 3.2f));
        horizon = mix(horizon, WATER_COOL, Math.min(0.6f, water * 2.2f));
        int top = mix(DEEP_BLUE, PALE_BLUE, Math.min(0.7f, sand * 2.4f + snow * 1.4f));
        top = mix(top, shade(dominant, 0.82f), Math.min(0.45f, tree * 0.8f));
        int mid = mix(horizon, top, 0.55f);
        int low = mix(horizon, HAZE_COOL, 0.30f);
        int haze = mix(horizon, HAZE_COOL, 0.35f);
        int cloud = mix(CLOUD_BASE, horizon, 0.35f);
        float dim = 0.55f + 0.45f * Math.max(0f, Math.min(1f, light));
        return new Grade(top, mid, horizon, low, haze, cloud, dim, water, snow, sand, tree, light);
    }

    /**
     * 一个世界的天与雾：{@code top} 天顶、{@code mid} 中段、{@code horizon} 地平线暖光、
     * {@code low} 地平线以下、{@code haze} 大气雾、{@code cloud} 云色、{@code dim} 整体亮度；
     * 后面五项是推导用的统计，实机断言据此核对「天真的是从世界数据推出来的」。
     */
    record Grade(int top, int mid, int horizon, int low, int haze, int cloud, float dim,
                 float waterFraction, float snowFraction, float sandFraction, float treeFraction,
                 float lightFraction) {
    }
}
