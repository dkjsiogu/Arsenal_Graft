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
    private boolean primary;

    public ArsenalButton(int x, int y, int w, int h, Component label,
                         OnPress onPress, int accentColor) {
        this(x, y, w, h, label, onPress, accentColor, false);
    }

    public ArsenalButton(int x, int y, int w, int h, Component label,
                         OnPress onPress, int accentColor, boolean primary) {
        super(x, y, w, h, label, onPress, DEFAULT_NARRATION);
        this.accentColor = accentColor;
        this.primary = primary;
    }

    /** 主行动随界面状态切换时用;同一屏只让当前该点的那一枚亮起来。 */
    public void setPrimary(boolean primary) {
        this.primary = primary;
    }

    public static ArsenalButton of(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new ArsenalButton(x, y, w, h, label, onPress, ArsenalScreenStyle.ACCENT, false);
    }

    public static ArsenalButton of(int x, int y, int w, int h, Component label,
                                   OnPress onPress, int accentColor) {
        return new ArsenalButton(x, y, w, h, label, onPress, accentColor, false);
    }

    public static ArsenalButton primary(int x, int y, int w, int h, Component label, OnPress onPress) {
        return new ArsenalButton(x, y, w, h, label, onPress, ArsenalScreenStyle.ACCENT, true);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawButton(graphics, getX(), getY(), getWidth(), getHeight(),
                isHoveredOrFocused(), this.active, this.primary, accentColor);

        int textColor = !this.active ? ArsenalScreenStyle.TEXT_FAINT
                : (this.primary || isHoveredOrFocused()) ? ArsenalScreenStyle.TEXT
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
