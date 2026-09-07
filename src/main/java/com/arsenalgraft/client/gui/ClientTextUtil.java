package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.Font;

public final class ClientTextUtil {

    private static final String ELLIPSIS = "...";

    private ClientTextUtil() {
    }

    public static String trimToWidth(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int suffixWidth = font.width(ELLIPSIS);
        if (suffixWidth >= maxWidth) return font.plainSubstrByWidth(ELLIPSIS, maxWidth);
        return font.plainSubstrByWidth(text, maxWidth - suffixWidth) + ELLIPSIS;
    }
}
