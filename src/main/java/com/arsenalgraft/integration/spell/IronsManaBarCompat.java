package com.arsenalgraft.integration.spell;

import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Iron's Spellbooks 法力条与本模组体征板的客户端让位。
 *
 * <p>Iron's 默认把法力条锚在 {@code Hunger}，位置正好落在本模组自绘的饥饿段上；
 * 两家 HUD 各画各的，玩家看到的是“8/100”盖住“18/20”。本类只改 Iron's 自己公开的
 * 客户端配置（锚点 / 偏移），不碰它的渲染类，也不硬依赖它——Iron's 不在时整类不会生效。</p>
 *
 * <p>只处理“没动过”的配置：锚点仍是默认 {@code Hunger}、四个偏移都是 0。玩家只要改过
 * 其中任何一项，就视为有意摆放，原样保留。{@code manaBarDisplay=Never} 时没有条可让，
 * 同样不动。配置只在内存里改，不写回 Iron's 的 TOML，玩家下次启动仍能从默认状态复现。</p>
 */
public final class IronsManaBarCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger(IronsManaBarCompat.class);
    private static final String MOD_ID = "irons_spellbooks";
    private static final String CLIENT_CONFIGS = "io.redspace.ironsspellbooks.config.ClientConfigs";
    private static final long RECHECK_INTERVAL_NS = 500_000_000L;

    private static boolean relocated;
    private static boolean cachedTopLeft;
    private static long lastCheckNanos;
    private static long lastTopLeftCheckNanos;

    private IronsManaBarCompat() {
    }

    /** 周期性轻量复核：防止配置重载或重生重连后 Iron's 默认锚点回退到 Hunger 造成双条叠画。 */
    public static void ensureRelocated() {
        long now = System.nanoTime();
        if (now - lastCheckNanos < RECHECK_INTERVAL_NS) {
            return;
        }
        lastCheckNanos = now;
        relocateForVitalsHud();
    }

    /** 客户端启动时调用；Iron's 缺席、配置已自定义或反射失败都安全跳过。 */
    public static void relocateForVitalsHud() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        try {
            Class<?> configs = Class.forName(CLIENT_CONFIGS);
            Object anchorValue = configValue(configs, "MANA_BAR_ANCHOR");
            Object displayValue = configValue(configs, "MANA_BAR_DISPLAY");
            Object anchor = get(anchorValue);
            Object display = get(displayValue);
            String anchorName = String.valueOf(anchor);
            String displayName = String.valueOf(display);
            int xOffset = intValue(configValue(configs, "MANA_BAR_X_OFFSET"));
            int yOffset = intValue(configValue(configs, "MANA_BAR_Y_OFFSET"));
            int textXOffset = intValue(configValue(configs, "MANA_TEXT_X_OFFSET"));
            int textYOffset = intValue(configValue(configs, "MANA_TEXT_Y_OFFSET"));
            if (!shouldRelocate(anchorName, xOffset, yOffset, textXOffset, textYOffset, displayName)) {
                LOGGER.debug("Iron's 法力条保持玩家配置：anchor={}, display={}, offsets=({},{},{},{})",
                        anchorName, displayName, xOffset, yOffset, textXOffset, textYOffset);
                return;
            }
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object topLeft = Enum.valueOf((Class<? extends Enum>) anchor.getClass(), "TopLeft");
            anchorValue.getClass().getMethod("set", Object.class).invoke(anchorValue, topLeft);
            relocated = true;
            LOGGER.info("Iron's 法力条从默认 Hunger 锚点移到 TopLeft，为体征板让出饥饿段");
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("Iron's 法力条让位失败（不影响游戏）：{}", failure.toString());
        }
    }

    /**
     * 是否仍在会压住体征板的位置。
     *
     * <p>给实机验收用：Iron's 不在、玩家已经改过位置、或把法力条关掉，都算“不重叠”。</p>
     */
    public static boolean overlapsVitals() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return false;
        }
        try {
            Class<?> configs = Class.forName(CLIENT_CONFIGS);
            String anchor = String.valueOf(get(configValue(configs, "MANA_BAR_ANCHOR")));
            String display = String.valueOf(get(configValue(configs, "MANA_BAR_DISPLAY")));
            return "Hunger".equals(anchor) && !"Never".equals(display);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    /** 是否正占用左上角（TopLeft 且未关闭显示），供开荒微胶囊避让。 */
    public static boolean occupiesTopLeft() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return false;
        }
        long now = System.nanoTime();
        if (now - lastTopLeftCheckNanos < RECHECK_INTERVAL_NS) {
            return cachedTopLeft;
        }
        lastTopLeftCheckNanos = now;
        try {
            Class<?> configs = Class.forName(CLIENT_CONFIGS);
            String anchor = String.valueOf(get(configValue(configs, "MANA_BAR_ANCHOR")));
            String display = String.valueOf(get(configValue(configs, "MANA_BAR_DISPLAY")));
            cachedTopLeft = "TopLeft".equals(anchor) && !"Never".equals(display);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            cachedTopLeft = false;
        }
        return cachedTopLeft;
    }

    /** 本轮是否真的移动过（供日志和验收读数）。 */
    public static boolean relocated() {
        return relocated;
    }

    /**
     * 只接管默认摆放：Hunger + 四个偏移全 0，且没有把条关掉。
     *
     * <p>单独留成纯函数，测试不用启动客户端，也不用把 Iron's 拖进单测类路径。</p>
     */
    static boolean shouldRelocate(String anchor, int xOffset, int yOffset,
                                  int textXOffset, int textYOffset, String display) {
        if (!"Hunger".equals(anchor) || "Never".equals(display)) {
            return false;
        }
        return xOffset == 0 && yOffset == 0 && textXOffset == 0 && textYOffset == 0;
    }

    private static Object configValue(Class<?> configs, String field) throws ReflectiveOperationException {
        return configs.getField(field).get(null);
    }

    private static Object get(Object value) throws ReflectiveOperationException {
        return value.getClass().getMethod("get").invoke(value);
    }

    private static int intValue(Object value) throws ReflectiveOperationException {
        return ((Number) get(value)).intValue();
    }
}
