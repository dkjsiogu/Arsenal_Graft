package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.Font;

public final class ClientTextUtil {

    private static final String ELLIPSIS = "...";

    private ClientTextUtil() {
    }

    public static String trimToWidth(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        while (text.length() > 1 && font.width(text + ELLIPSIS) > maxWidth) {
            text = text.substring(0, text.length() - 1);
        }
        return text + ELLIPSIS;
    }
}
