package com.arsenalgraft.api;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

import javax.annotation.Nullable;

/** 需要以字符串落盘或进同步快照的玩家文案:存语言键和参数,到客户端再按它的语言拼出来。 */
public final class LocalText {

    private static final String MARK = "\u0001";
    private static final char SPLIT = '\u0002';

    private LocalText() {}

    /** 参数里以 {@link #key} 包装的值会再按语言键翻译,多个键按当前语言的顿号连接。 */
    public static String encode(String translationKey, Object... args) {
        StringBuilder out = new StringBuilder(MARK).append(translationKey);
        for (Object arg : args) out.append(SPLIT).append(arg);
        return out.toString();
    }

    public static String key(String... translationKeys) {
        return MARK + String.join("+", translationKeys);
    }

    /** 没有标记的字符串按原样显示,旧存档里的文字因此仍可读。 */
    public static Component decode(String text) {
        if (text == null || !text.startsWith(MARK)) return Component.literal(text == null ? "" : text);
        String[] parts = text.substring(1).split(String.valueOf(SPLIT), -1);
        Object[] args = new Object[parts.length - 1];
        for (int i = 1; i < parts.length; i++) {
            args[i - 1] = parts[i].startsWith(MARK) ? joined(parts[i].substring(1)) : parts[i];
        }
        return Component.translatable(parts[0], args);
    }

    private static Component joined(String keys) {
        MutableComponent out = Component.empty();
        String[] split = keys.split("\\+");
        for (int i = 0; i < split.length; i++) {
            if (i > 0) out.append(Component.translatable("conquest.arsenalgraft.list_separator"));
            out.append(Component.translatable(split[i]));
        }
        return out;
    }

    public static String keyOf(@Nullable Component component) {
        return component != null && component.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }
}
