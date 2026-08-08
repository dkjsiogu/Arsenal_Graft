package com.arsenalgraft.synergy;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 协同规则注册表:由 SynergyDataLoader 填充,服务端效果与客户端 UI 各一份。
 */
public final class SynergyRegistry {

    private static volatile Map<ResourceLocation, SynergyRule> RULES = Map.of();

    private SynergyRegistry() {
    }

    /** 用新的规则表替换旧表(reload 时调用)。 */
    public static void accept(@Nonnull Map<ResourceLocation, SynergyRule> rules) {
        RULES = Map.copyOf(rules);
    }

    /** 全部协同规则。 */
    @Nonnull
    public static List<SynergyRule> all() {
        return new ArrayList<>(RULES.values());
    }

    /** 按 id 查规则。 */
    public static SynergyRule byId(ResourceLocation id) {
        return RULES.get(id);
    }

    /** 清空(测试隔离用)。 */
    public static void clear() {
        RULES = Map.of();
    }
}
