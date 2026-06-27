package com.arsenalgraft.client.guidance;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;

public class ArsenalGuidanceToast implements Toast {

    private static final int WIDTH = 180;
    private static final int HEIGHT = 48;
    private static final long DISPLAY_TIME_MS = 5000L;

    private final Component title;
    private final Component body;

    public ArsenalGuidanceToast(Component title, Component body) {
        this.title = title;
        this.body = body;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toastComponent, long timeSinceLastVisible) {
        Font font = toastComponent.getMinecraft().font;

        ArsenalScreenStyle.drawPanel(graphics, 0, 0, width(), height());
        graphics.drawString(font, title, 8, 7, ArsenalScreenStyle.TEXT, false);

        int y = 20;
        for (var line : font.split(body, width() - 16)) {
            graphics.drawString(font, line, 8, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += 10;
            if (y > height() - 10) {
                break;
            }
        }

        double displayTime = DISPLAY_TIME_MS * toastComponent.getNotificationDisplayTimeMultiplier();
        return timeSinceLastVisible >= displayTime ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return HEIGHT;
    }
}
