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

    /**
     * 终端开着时立刻收起自己。
     *
     * <p>原版 toast 固定渲染在屏幕右上角、且盖在所有界面之上,压住终端面板的文字——
     * 实机反馈的"很多文字重叠"就是它。</p>
     *
     * <p>抑制点必须在<b>渲染时</b>而不是创建时:toast 一旦入队会持续显示数秒,
     * 玩家完全可能在它还在屏幕上时按 J 打开终端。只在创建时判断会漏掉这种情况——
     * 而这恰恰是最常见的一种(刚达成目标、正想去界面里操作)。</p>
     *
     * <p>只收起<b>本模组自己的</b>toast,原版成就 toast 不受影响。</p>
     */
    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toastComponent, long timeSinceLastVisible) {
        if (toastComponent.getMinecraft().screen
                instanceof com.arsenalgraft.client.gui.ArsenalTerminalScreen
                || toastComponent.getMinecraft().screen instanceof com.arsenalgraft.client.gui.ModificationComponentScreen) {
            return Visibility.HIDE;
        }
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
