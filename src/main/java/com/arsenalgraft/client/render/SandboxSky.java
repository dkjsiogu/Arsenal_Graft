package com.arsenalgraft.client.render;

/**
 * 门里那片天：由「门通向的那个世界」自己的时刻／雨／雷推出来的颜色，**零 Minecraft 依赖**（可在单测里直接跑）。
 *
 * <p>口径（用户 2026-09-25）：透过界门看到的必须是**门里那个维度自己的天空**，与沉浸式传送门一致——
 * 也就是说，门里是白天就该亮、是夜里就该暗、下雨就该灰；而不是「你站着的这个维度的天」。
 * 那个世界的天气与时刻随沙盘快照一起下发，这里只负责把它算成三层颜色：天顶、中段、地平线，
 * 外加一层外沿暗边的底色（门洞四周压暗，画面才收得住）。</p>
 *
 * <p>三档颜色的取法：白天用偏冷的晴空蓝、夜里用近黑的深蓝、日出日落时把地平线染暖；
 * 雨天整体往灰蓝兑，天顶兑得最多（天顶最先被云压住），雷雨再压一档。</p>
 */
public final class SandboxSky {
    /** 门里这片天的四色：天顶／中段／地平线／外沿暗边。 */
    public record Grade(int top, int mid, int horizon, int rim) {}

    private static final int DAY_TOP = 0x5C8FD6;
    private static final int DAY_MID = 0x8FB8E8;
    private static final int DAY_HORIZON = 0xC8DCF2;
    private static final int NIGHT_TOP = 0x05070F;
    private static final int NIGHT_MID = 0x0A1226;
    private static final int NIGHT_HORIZON = 0x16203A;
    private static final int DUSK_HORIZON = 0xE9A163;
    private static final int WET = 0x6E7684;
    private static final int CEILING_TOP = 0x0A0A10;
    private static final int CEILING_MID = 0x141220;
    private static final int CEILING_HORIZON = 0x1E1A26;
    private static final int RIM = 0x04060A;

    private SandboxSky() {}

    /**
     * 一个世界此刻的天色。
     *
     * @param timeOfDay 该世界的时刻（当天第几刻，0=日出、6000=正午、12000=日落、18000=午夜）
     * @param rain      该世界的降雨强度 0–1
     * @param thunder   该世界的雷暴强度 0–1
     * @param ceiling   该维度有没有天顶（洞穴／下界那类没有天空的维度）：有就整幅压成暗底
     */
    public static Grade compute(int timeOfDay, float rain, float thunder, boolean ceiling) {
        float wet = clamp(rain * 0.55f + thunder * 0.45f, 0f, 1f);
        if (ceiling) {
            return new Grade(mix(CEILING_TOP, RIM, wet * 0.45f), mix(CEILING_MID, RIM, wet * 0.35f),
                    mix(CEILING_HORIZON, RIM, wet * 0.25f), RIM);
        }
        float sun = sunHeight(timeOfDay);
        float day = daylight(timeOfDay);
        float dusk = clamp(1f - Math.abs(sun) / 0.30f, 0f, 1f) * (1f - wet);
        int top = mix(NIGHT_TOP, DAY_TOP, day);
        int mid = mix(NIGHT_MID, DAY_MID, day);
        int horizon = mix(NIGHT_HORIZON, DAY_HORIZON, day);
        horizon = mix(horizon, DUSK_HORIZON, dusk * 0.75f);
        return new Grade(mix(top, WET, wet * 0.55f), mix(mid, WET, wet * 0.50f),
                mix(horizon, WET, wet * 0.40f), RIM);
    }

    /** 一天的时刻 → 太阳高度：-1 是午夜、0 是日出与日落、1 是正午（与游戏里天的亮暗同相位）。 */
    public static float sunHeight(int timeOfDay) {
        float t = Math.floorMod(timeOfDay, 24000) / 24000f;
        return (float) Math.sin(t * Math.PI * 2.0);
    }

    /** 白昼系数：0 是深夜、1 是正午。与 {@link #compute} 给天顶调色用的是同一条曲线，夜里出不出星也看它。 */
    public static float daylight(int timeOfDay) {
        return smooth(clamp((sunHeight(timeOfDay) + 0.12f) / 0.34f, 0f, 1f));
    }

    /** 一天的时刻 → 太阳的高度角（度）：负值是地平线以下（那时天上挂的是月亮）。 */
    public static float sunAltitude(int timeOfDay) {
        return (float) Math.toDegrees(Math.asin(clamp(sunHeight(timeOfDay), -1f, 1f)));
    }

    /**
     * 一个世界此刻太阳的方向（世界坐标轴：东＝＋X、上＝＋Y），单位向量，方位与游戏里那颗太阳同相位。
     *
     * <p>0 刻在正东地平线、6000 刻到天顶、12000 刻落正西、18000 刻在地平线以下（月亮出来）。
     * 门里那片天拿它定太阳／月亮盘的位置——方向只跟**门里那个世界**的时刻有关，与观察者站在哪儿无关，
     * 于是盘既不随走动滑动（远景物本该如此），也不会因为抄了「门外那个维度」的时刻而指错方向。</p>
     */
    public static float[] sunDirection(int timeOfDay) {
        double angle = Math.floorMod(timeOfDay, 24000) / 24000.0 * Math.PI * 2.0;
        return new float[]{(float) Math.cos(angle), (float) Math.sin(angle), 0f};
    }

    /** 三档色在同一高度上的插值：贴地取地平线、中段取 mid、天顶取 top。 */
    public static int at(Grade grade, float t) {
        float f = clamp(t, 0f, 1f);
        return f < 0.5f ? mix(grade.horizon(), grade.mid(), f * 2f) : mix(grade.mid(), grade.top(), (f - 0.5f) * 2f);
    }

    /** 亮度（0–765）：判据用「正午比午夜亮」「雨天比晴天暗」这类相对关系，不比具体色号。 */
    public static int luminance(int rgb) {
        return ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
    }

    static int mix(int a, int b, float t) {
        float f = clamp(t, 0f, 1f);
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
        return (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(bl);
    }

    private static int clamp255(int v) { return v < 0 ? 0 : Math.min(v, 255); }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : Math.min(v, hi); }

    private static float smooth(float t) { return t * t * (3f - 2f * t); }
}
