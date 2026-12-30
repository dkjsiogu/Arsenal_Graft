package com.arsenalgraft.api;

import com.arsenalgraft.body.BodyRoute;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.Function;

/**
 * 模板元数据（标签与流派）公共查询出口。
 *
 * <p>服务端与单人集成服优先直读 {@link ModificationRegistry}；
 * 专用服客户端本地注册表为空时，经客户端启动期注册的只读回退读取同步目录，
 * 避免公共包引用任何 client 类。</p>
 */
public final class TemplateMetadataLookup {

    private static volatile Function<ResourceLocation, Set<String>> clientTagsFallback;
    private static volatile Function<ResourceLocation, BodyRoute> clientRouteFallback;

    private TemplateMetadataLookup() {}

    public static void registerClientFallback(Function<ResourceLocation, Set<String>> tagsFallback,
                                              Function<ResourceLocation, BodyRoute> routeFallback) {
        clientTagsFallback = tagsFallback;
        clientRouteFallback = routeFallback;
    }

    public static Set<String> tagsOf(@Nullable ResourceLocation templateId) {
        if (templateId == null) return Set.of();
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template != null) {
            return template.getTags();
        }
        Function<ResourceLocation, Set<String>> fallback = clientTagsFallback;
        if (fallback != null) {
            Set<String> tags = fallback.apply(templateId);
            if (tags != null) return tags;
        }
        return Set.of();
    }

    @Nullable
    public static BodyRoute routeOf(@Nullable ResourceLocation templateId) {
        if (templateId == null) return null;
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template != null) {
            return template.getBodyProfile().route();
        }
        Function<ResourceLocation, BodyRoute> fallback = clientRouteFallback;
        return fallback != null ? fallback.apply(templateId) : null;
    }
}
