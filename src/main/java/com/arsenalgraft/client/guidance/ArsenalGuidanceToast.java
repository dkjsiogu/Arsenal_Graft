package com.arsenalgraft.client.guidance;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.hud.HudSkin;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

public class ArsenalGuidanceToast implements Toast {

    public static final int WIDTH = 220;
    public static final int HEIGHT = 58;
    /** 标题与正文距左右边缘的留白。 */
    public static final int PADDING = 10;
    private static final int BODY_TOP = 30;
    private static final int BODY_LINE_H = 10;
    private static final long DISPLAY_TIME_MS = 5000L;

    private final Component title;
    private final Component body;

    public ArsenalGuidanceToast(Component title, Component body) {
        this.title = title;
        this.body = body;
    }

    /** 只读访问器：验收侧要确认这条提示点名的是哪一个目标，不改变显示。 */
    public Component title() {
        return title;
    }

    /**
     * 正文最多画得下几行。
     *
     * <p>渲染到超出高度就停,所以超出的正文会被静默截断。开局那条提示是一句话正文,
     * 挑文案时必须先量一下——实测目标长正文会被截在"…按 J"这种半句话上。</p>
     */
    public static int bodyLineCapacity() {
        return (HEIGHT - 10 - BODY_TOP) / BODY_LINE_H + 1;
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
        if (toastComponent.getMinecraft().screen != null
                && toastComponent.getMinecraft().screen.getClass().getPackageName().startsWith("com.arsenalgraft.client.gui")) {
            return Visibility.HIDE;
        }
        Font font = toastComponent.getMinecraft().font;

        HudSkin.panel(graphics, 0, 0, width(), height());
        // 左侧铜条：和 HUD/终端同一套“器械”语言，而不是又一张白框 tooltip。
        graphics.fill(1, 6, 3, height() - 6, 0xB07A46);
        HudSkin.icon(graphics, HudSkin.ICON_GRAFT, 8, 8, 16);
        graphics.drawString(font, title.copy().withStyle(ChatFormatting.BOLD),
                28, 9, ArsenalScreenStyle.TEXT, false);
        graphics.fill(8, 26, width() - 8, 27, ArsenalScreenStyle.LINE);

        int y = BODY_TOP;
        for (var line : font.split(body, width() - PADDING * 2)) {
            graphics.drawString(font, line, PADDING, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += BODY_LINE_H;
            if (y > height() - BODY_LINE_H) {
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
