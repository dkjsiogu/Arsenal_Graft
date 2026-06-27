package com.arsenalgraft.client.gui.widget;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * ArsenalButton - 临床风自绘按钮，替换原版按钮渲染。
 */
public class ArsenalButton extends Button {

    private final int accentColor;

    public ArsenalButton(int x, int y, int w, int h, Component label,
                         OnPress onPress, int accentColor) {
        super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
        this.accentColor = accentColor;
    }

    /** 便捷工厂：默认淡青强调。 */
    public static ArsenalButton of(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new ArsenalButton(x, y, w, h, label, onPress, ArsenalScreenStyle.ACCENT);
    }

    public static ArsenalButton of(int x, int y, int w, int h, Component label,
                                   OnPress onPress, int accentColor) {
        return new ArsenalButton(x, y, w, h, label, onPress, accentColor);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawButton(graphics, getX(), getY(), getWidth(), getHeight(),
                isHoveredOrFocused(), this.active, accentColor);

        int textColor = !this.active     ? ArsenalScreenStyle.TEXT_FAINT
                      : isHoveredOrFocused() ? ArsenalScreenStyle.TEXT
                                             : ArsenalScreenStyle.TEXT_DIM;
        graphics.drawCenteredString(
                Minecraft.getInstance().font,
                getMessage(),
                getX() + getWidth() / 2,
                getY() + (getHeight() - 8) / 2,
                textColor
        );
    }
}
