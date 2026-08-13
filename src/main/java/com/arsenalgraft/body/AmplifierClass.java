package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 放大器类目表(数据驱动,见 {@code data/arsenalgraft/arsenal_amplifier_classes/amplifier_classes.json})。
 * 一个类目声明它命中哪些事件总线与哪些路线身份:
 * 类目 K 命中事件 ⟺ {@code event.type()} ∈ buses 且 {@code event.route().id()} ∈ routes。
 */
public record AmplifierClass(String id, Set<String> buses, Set<String> routes) {

    public AmplifierClass {
        id = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        Set<String> copyBuses = new LinkedHashSet<>();
        for (String bus : buses) {
            copyBuses.add(bus.trim().toLowerCase(Locale.ROOT));
        }
        buses = Set.copyOf(copyBuses);
        Set<String> copyRoutes = new LinkedHashSet<>();
        for (String route : routes) {
            copyRoutes.add(route.trim().toLowerCase(Locale.ROOT));
        }
        routes = Set.copyOf(copyRoutes);
    }

    /** 玩家可见的翻译键:body_amp_class.arsenalgraft.&lt;id&gt;。 */
    @Nonnull
    public String translationKey() {
        return "body_amp_class.arsenalgraft." + id;
    }
}
