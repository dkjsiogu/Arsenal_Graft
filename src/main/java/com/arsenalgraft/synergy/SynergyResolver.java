package com.arsenalgraft.synergy;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 协同解析器:给定已装模板的标签集合,返回所有被激活的协同规则(纯函数)。
 */
public final class SynergyResolver {

    private SynergyResolver() {
    }

    /** 规则的 requires 是已装标签的子集即激活。 */
    @Nonnull
    public static List<SynergyRule> resolve(@Nonnull java.util.Set<String> tags) {
        List<SynergyRule> active = new ArrayList<>();
        for (SynergyRule rule : SynergyRegistry.all()) {
            if (tags.containsAll(rule.requires())) {
                active.add(rule);
            }
        }
        return active;
    }
}
