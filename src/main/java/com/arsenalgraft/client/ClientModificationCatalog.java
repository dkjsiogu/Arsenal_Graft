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
 *
 * <p>服务端下发的摘要保留原始翻译 key（{@code nameKey}/{@code descriptionKeys}），
 * 本类维护一份「按当前语言解析好」的快照 {@link #LOCALIZED}：只在收包与语言/资源
 * 重载时重建一次。面板每帧读的是快照，不会为每个模板重复分配记录、重复查语言表。</p>
 */
public final class ClientModificationCatalog {

    /** 服务端原样下发的摘要（保留翻译 key，语言切换时据此重算）。 */
    private static final Map<ResourceLocation, TemplateSummary> SUMMARIES = new LinkedHashMap<>();
    /** 按当前语言解析好的快照，读取路径只读这里。 */
    private static final Map<ResourceLocation, TemplateSummary> LOCALIZED = new LinkedHashMap<>();
    private static List<TemplateSummary> localizedList = List.of();
    private static long revision = 0;

    private ClientModificationCatalog() {}

    /** 用服务端下发的摘要列表整体替换缓存，并立刻按当前语言重建本地化快照。 */
    public static void accept(List<TemplateSummary> list) {
        SUMMARIES.clear();
        for (TemplateSummary s : list) {
            SUMMARIES.put(s.id(), s);
        }
        rebuildLocalized();
    }

    /** 客户端语言/资源重载后按新语言重建快照，并撞 revision 让面板重取。 */
    public static void invalidateLocalization() {
        rebuildLocalized();
    }

    private static void rebuildLocalized() {
        LOCALIZED.clear();
        List<TemplateSummary> rebuilt = new ArrayList<>(SUMMARIES.size());
        for (TemplateSummary s : SUMMARIES.values()) {
            TemplateSummary l = localized(s);
            LOCALIZED.put(l.id(), l);
            rebuilt.add(l);
        }
        localizedList = Collections.unmodifiableList(rebuilt);
        revision++;
    }

    public static TemplateSummary get(ResourceLocation id) {
        return LOCALIZED.get(id);
    }

    /** 概览详情解析显示名：优先用本地化快照，否则按约定 key 翻译，最后回退 id 末段。 */
    public static String displayName(ResourceLocation id) {
        TemplateSummary s = LOCALIZED.get(id);
        if (s != null) {
            // 快照里的 name 已经过 localizedTranslationOrFallback，翻不到时是服务端文本而不是裸 key。
            return s.name();
        }
        String key = com.arsenalgraft.api.ModificationText.nameKey(id);
        return localizedTranslationOrFallback(key, id.getPath());
    }

    /** 按当前语言把一条摘要的名称/描述解析出来；翻不到的 key 回退服务端原文本。 */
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
        return localizedList;
    }

    /** 按槽位筛选；slot 为 null 返回全部。 */
    public static List<TemplateSummary> bySlot(SlotType slot) {
        if (slot == null) {
            return all();
        }
        List<TemplateSummary> result = new ArrayList<>();
        for (TemplateSummary s : localizedList) {
            if (s.slot() == slot) {
                result.add(s);
            }
        }
        return result;
    }

    public static int size() {
        return LOCALIZED.size();
    }

    public static long revision() {
        return revision;
    }
}
