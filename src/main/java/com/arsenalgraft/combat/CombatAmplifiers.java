package com.arsenalgraft.combat;

import com.arsenalgraft.body.AmplifierClass;
import com.arsenalgraft.body.AmplifierClassRegistry;
import com.arsenalgraft.body.AmplifierSolver;
import com.arsenalgraft.rule.BuildIndex;

import javax.annotation.Nonnull;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 构筑放大器乘区的纯函数出口。
 *
 * <p>{@code amp_multiplier} 表达式原本只在规则引擎内可用;铁魔法伤害事件不是身体事件,
 * 没有 {@code BodyEvent} 可挂,但同样该吃玩家的 CAST 放大器。这个类把
 * "求解 → 类目命中总线/路线 → 连乘 → 事件封顶"从 BuiltinValues 抽出来,
 * 供规则求值与 SpellDamageAmplifier 共用,保证两边同一个乘法。</p>
 */
public final class CombatAmplifiers {

    private static final Set<String> BUS_CATEGORIES =
            Set.of("attack", "cast", "defend", "mine", "place", "move");

    private CombatAmplifiers() {
    }

    /** 一个构筑在 (bus, route) 上的总乘区;没有放大器/没有命中类目 = 1.0。 */
    public static double multiplierFor(@Nonnull BuildIndex build, @Nonnull String bus,
                                       @Nonnull String route) {
        if (bus.isEmpty()) {
            return 1.0D;
        }
        double factor = 1.0D;
        for (Map.Entry<String, Double> multiplier : AmplifierSolver.solve(build.amplifierEntries()).entrySet()) {
            if (categoryHits(multiplier.getKey(), bus, route)) {
                factor *= multiplier.getValue();
            }
        }
        return Math.min(com.arsenalgraft.config.ArsenalConfig.amplifierEventCap(), factor);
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
        // routes 为空 = 命中任意路线(元类目 amplifier 用:放大器的放大器作用于所有事件)。
        return clazz.routes().isEmpty() || clazz.routes().contains(normalizedRoute);
    }
}
