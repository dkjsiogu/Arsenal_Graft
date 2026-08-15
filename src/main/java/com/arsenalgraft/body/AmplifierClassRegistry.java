package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;

/**
 * 放大器类目注册表:由 {@link AmplifierClassDataLoader} 从 datapack 填充。
 * 初始为内置默认表(与随模组打包的 amplifier_classes.json 同构),reload 时整体替换——
 * 类目表缺失时默认表兜底,放大器类目不会静默失效。
 */
public final class AmplifierClassRegistry {

    private static volatile Map<String, AmplifierClass> CLASSES = defaults();

    private AmplifierClassRegistry() {
    }

    /** 内置默认类目表(与 data/arsenalgraft/arsenal_amplifier_classes/amplifier_classes.json 一致)。 */
    @Nonnull
    public static Map<String, AmplifierClass> defaults() {
        return Map.of(
                "kinetic", new AmplifierClass("kinetic",
                        Set.of("attack", "mine"), Set.of("mechanical")),
                "arcane", new AmplifierClass("arcane",
                        Set.of("cast"), Set.of("magic")),
                "flesh", new AmplifierClass("flesh",
                        Set.of("attack", "defend", "move"), Set.of("survival", "flesh")),
                "governor", new AmplifierClass("governor",
                        Set.of("defend"), Set.of()),
                "amplifier", new AmplifierClass("amplifier",
                        Set.of("attack", "cast", "defend", "mine", "place", "move"), Set.of())
        );
    }

    /** 用新的类目表替换旧表(reload 时调用)。 */
    public static void accept(@Nonnull Map<String, AmplifierClass> classes) {
        CLASSES = Map.copyOf(classes);
    }

    /** 按 id 查类目(未知类目返回 null——该放大器声明在事件总线上永不命中)。 */
    @Nullable
    public static AmplifierClass byId(@Nonnull String id) {
        return CLASSES.get(id == null ? "" : id.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** 全部类目。 */
    @Nonnull
    public static Map<String, AmplifierClass> all() {
        return CLASSES;
    }

    /** 清空(测试隔离用)。 */
    public static void clear() {
        CLASSES = Map.of();
    }
}
