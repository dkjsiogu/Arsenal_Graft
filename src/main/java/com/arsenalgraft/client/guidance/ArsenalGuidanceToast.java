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
    /** 顶部额外下移 +12px，避开右上角状态图标与原版进度弹窗上缘重叠。 */
    public static final int TOP_OFFSET = 12;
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
     */
    public static int bodyLineCapacity() {
        return (HEIGHT - 10 - BODY_TOP) / BODY_LINE_H + 1;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toastComponent, long timeSinceLastVisible) {
        var battle = com.arsenalgraft.client.rift.ClientConquestState.snapshot().getCompound("Battle");
        if (!battle.isEmpty() && !battle.getBoolean("Done")) return Visibility.HIDE;
        if (title.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                && translated.getKey().startsWith("objective.arsenalgraft.")
                && !title.getString().equals(GuidedObjectives.currentTitle())) return Visibility.HIDE;
        if (toastComponent.getMinecraft().screen != null
                && toastComponent.getMinecraft().screen.getClass().getPackageName().startsWith("com.arsenalgraft.client.gui")) {
            return Visibility.HIDE;
        }
        Font font = toastComponent.getMinecraft().font;

        HudSkin.panel(graphics, 0, TOP_OFFSET, width(), HEIGHT);
        graphics.fill(1, TOP_OFFSET + 6, 3, TOP_OFFSET + HEIGHT - 6, 0xB07A46);
        HudSkin.icon(graphics, HudSkin.ICON_GRAFT, 8, TOP_OFFSET + 8, 16);
        graphics.drawString(font, title.copy().withStyle(ChatFormatting.BOLD),
                28, TOP_OFFSET + 9, ArsenalScreenStyle.TEXT, false);
        graphics.fill(8, TOP_OFFSET + 26, width() - 8, TOP_OFFSET + 27, ArsenalScreenStyle.LINE);

        int y = TOP_OFFSET + BODY_TOP;
        for (var line : font.split(body, width() - PADDING * 2)) {
            graphics.drawString(font, line, PADDING, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += BODY_LINE_H;
            if (y > TOP_OFFSET + HEIGHT - BODY_LINE_H) {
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
        return HEIGHT + TOP_OFFSET;
    }
}
