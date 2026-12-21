package com.arsenalgraft.combat;

import com.arsenalgraft.body.AmplifierClass;
import com.arsenalgraft.body.AmplifierClassRegistry;
import com.arsenalgraft.rule.BuildIndex;

import javax.annotation.Nonnull;
import java.util.Locale;
import java.util.Set;

/**
 * 构筑乘区出口（去纯倍率化后恒返回 1.0，信号与接线统一驱动物理与空间尺度）。
 */
public final class CombatAmplifiers {

    private static final Set<String> BUS_CATEGORIES =
            Set.of("attack", "cast", "defend", "mine", "place", "move");

    private CombatAmplifiers() {
    }

    /** 一个构筑在 (bus, route) 上的伤害乘区；去纯倍率化后恒返回 1.0。 */
    public static double multiplierFor(@Nonnull BuildIndex build, @Nonnull String bus,
                                       @Nonnull String route) {
        return 1.0D;
    }

    /** 类目 K 是否命中当前 (总线, 路线)。与 BuiltinValues.categoryHits 同一口径。 */
    public static boolean categoryHits(@Nonnull String category, @Nonnull String bus,
                                       @Nonnull String route) {
        String normalizedCategory = category.trim().toLowerCase(Locale.ROOT);
        String normalizedBus = bus.trim().toLowerCase(Locale.ROOT);
        String normalizedRoute = route.trim().toLowerCase(Locale.ROOT);
        if (BUS_CATEGORIES.contains(normalizedCategory)) {
            return normalizedCategory.equals(normalizedBus);
        }
        AmplifierClass clazz = AmplifierClassRegistry.byId(normalizedCategory);
        if (clazz == null || !clazz.buses().contains(normalizedBus)) {
            return false;
        }
        return clazz.routes().isEmpty() || clazz.routes().contains(normalizedRoute);
    }
}
