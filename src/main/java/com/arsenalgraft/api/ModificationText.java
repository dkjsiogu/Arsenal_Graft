package com.arsenalgraft.api;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;

/**
 * 改造模板文本 key 的单一约定源。
 *
 * <p>数据加载器与客户端目录缓存都必须使用同一套 key 生成规则，
 * 避免服务端按项目命名空间走约定、客户端却对所有命名空间套约定的分叉。</p>
 */
public final class ModificationText {

    private ModificationText() {}

    /** 模板名称翻译 key。 */
    public static String nameKey(ResourceLocation id) {
        return "modification." + id.getNamespace() + "." + id.getPath();
    }

    /** 模板描述翻译 key。 */
    public static String descriptionKey(ResourceLocation id) {
        return nameKey(id) + ".desc";
    }

    /** 是否优先使用项目自带约定 key(只有本项目命名空间有全套语言文件)。 */
    public static boolean prefersProjectLanguageKey(ResourceLocation id) {
        return id.getNamespace().equals(ArsenalGraft.MODID);
    }
}
