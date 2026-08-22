package com.arsenalgraft.client;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateSummary;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ClientModificationCatalog - 客户端改造库缓存
 *
 * 由 {@code SyncCatalogPacket} 在登录/重载后填充，供「改造库」界面与
 * 「概览」详情解析模板名称使用（解决专用服客户端注册表为空的问题）。
 */
public final class ClientModificationCatalog {

    private static final Map<ResourceLocation, TemplateSummary> SUMMARIES = new LinkedHashMap<>();
    private static long revision = 0;

    private ClientModificationCatalog() {}

    /** 用服务端下发的摘要列表整体替换缓存。传入的摘要保留原始 key 元数据，显示时惰性本地化。 */
    public static void accept(List<TemplateSummary> list) {
        SUMMARIES.clear();
        for (TemplateSummary s : list) {
            SUMMARIES.put(s.id(), s);
        }
        revision++;
    }

    /** 客户端语言/资源重载后让面板把本地化结果重新算一遍（缓存里的 key 仍是原始 key）。 */
    public static void invalidateLocalization() {
        revision++;
    }

    public static TemplateSummary get(ResourceLocation id) {
        TemplateSummary s = SUMMARIES.get(id);
        if (s == null) {
            return null;
        }
        return localized(s);
    }

    /** 概览详情解析显示名：优先用缓存摘要（按当前语言解析），否则按约定 key 翻译，最后回退 id 末段。 */
    public static String displayName(ResourceLocation id) {
        TemplateSummary s = SUMMARIES.get(id);
        if (s != null) {
            return s.nameKey() != null ? net.minecraft.network.chat.Component.translatable(s.nameKey()).getString() : s.name();
        }
        String key = com.arsenalgraft.api.ModificationText.nameKey(id);
        return localizedTranslationOrFallback(key, id.getPath());
    }

    /** 渲染/查询时按当前语言重新解析一次，避免语言切换后缓存里烤死旧翻译。 */
    private static TemplateSummary localized(TemplateSummary s) {
        String name = s.nameKey() != null
                ? localizedTranslationOrFallback(s.nameKey(), s.name())
                : s.name();
        List<String> desc = new ArrayList<>(s.description().size());
        for (int i = 0; i < s.description().size(); i++) {
            String key = i < s.descriptionKeys().size() ? s.descriptionKeys().get(i) : null;
            desc.add(key != null
                    ? localizedTranslationOrFallback(key, s.description().get(i))
                    : s.description().get(i));
        }
        return new TemplateSummary(
                s.id(),
                name,
                s.nameKey(),
                desc,
                s.descriptionKeys(),
                s.slot(),
                s.chipCost(),
                s.requirements(),
                s.requiresAxiomCore(),
                s.requiredMods(),
                s.componentTypes(),
                s.bodyProfile(),
                s.tags(),
                s.expandsSlots()
        );
    }

    /** 按翻译 key 尝试翻译；key 本身出现时回退 fallback（避免把裸 key 当显示文本）。 */
    private static String localizedTranslationOrFallback(String key, String fallback) {
        String translated = net.minecraft.network.chat.Component.translatable(key).getString();
        return translated.equals(key) ? fallback : translated;
    }

    public static List<TemplateSummary> all() {
        List<TemplateSummary> localizedList = new ArrayList<>(SUMMARIES.size());
        for (TemplateSummary s : SUMMARIES.values()) {
            localizedList.add(localized(s));
        }
        return Collections.unmodifiableList(localizedList);
    }

    /** 按槽位筛选；slot 为 null 返回全部。 */
    public static List<TemplateSummary> bySlot(SlotType slot) {
        if (slot == null) {
            return all();
        }
        List<TemplateSummary> result = new ArrayList<>();
        for (TemplateSummary s : SUMMARIES.values()) {
            if (s.slot() == slot) {
                result.add(localized(s));
            }
        }
        return result;
    }

    public static int size() {
        return SUMMARIES.size();
    }

    public static long revision() {
        return revision;
    }
}
