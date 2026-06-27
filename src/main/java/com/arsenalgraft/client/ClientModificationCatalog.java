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

    /** 用服务端下发的摘要列表整体替换缓存。 */
    public static void accept(List<TemplateSummary> list) {
        SUMMARIES.clear();
        for (TemplateSummary s : list) {
            SUMMARIES.put(s.id(), s);
        }
        revision++;
    }

    public static TemplateSummary get(ResourceLocation id) {
        return SUMMARIES.get(id);
    }

    /** 概览详情解析显示名：优先用缓存摘要，否则回退到 id 末段。 */
    public static String displayName(ResourceLocation id) {
        TemplateSummary s = SUMMARIES.get(id);
        return s != null ? s.name() : id.getPath();
    }

    public static List<TemplateSummary> all() {
        return Collections.unmodifiableList(new ArrayList<>(SUMMARIES.values()));
    }

    /** 按槽位筛选；slot 为 null 返回全部。 */
    public static List<TemplateSummary> bySlot(SlotType slot) {
        if (slot == null) {
            return all();
        }
        List<TemplateSummary> result = new ArrayList<>();
        for (TemplateSummary s : SUMMARIES.values()) {
            if (s.slot() == slot) {
                result.add(s);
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
