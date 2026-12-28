package com.arsenalgraft.client;

import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ConquestBuildScreen;
import com.arsenalgraft.client.rift.ClientConquestState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import org.lwjgl.glfw.GLFW;

/** 通过正式终端按钮和确认屏输入驱动持续按住，不修改服务端授权或时钟。 */
final class ConquestBuildPilot {
    private static ConquestBuildScreen heldScreen;

    private ConquestBuildPilot() {}

    static void open(Minecraft mc) {
        if (mc.screen instanceof ConquestBuildScreen) return;
        mc.setScreen(new ArsenalTerminalScreen(ArsenalTerminalScreen.Tab.RIFT));
        for (var child : mc.screen.children()) {
            if (child instanceof AbstractWidget button && button.getMessage().getString().equals(
                    net.minecraft.network.chat.Component.translatable("gui.arsenalgraft.rift_panel.confirm_bounds").getString())) {
                mc.screen.mouseClicked(button.getX() + 3, button.getY() + 3, 0);
                break;
            }
        }
        if (!(mc.screen instanceof ConquestBuildScreen)) throw new IllegalStateException("镇守页未打开侵占确认屏");
    }

    static void press(Minecraft mc) {
        open(mc);
        var screen = (ConquestBuildScreen) mc.screen;
        int[] hold = screen.holdCenter();
        int x = hold[0];
        int y = hold[1];
        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * mc.getWindow().getGuiScale(), y * mc.getWindow().getGuiScale());
        screen.mouseMoved(x, y);
        if (!screen.mouseClicked(x, y, 0)) throw new IllegalStateException("侵占确认按钮没有接受按下事件");
        heldScreen = screen;
    }

    static void release(Minecraft mc) {
        if (heldScreen != null) heldScreen.mouseReleased(0, 0, 0);
        heldScreen = null;
    }

    static void confirm(Minecraft mc) {
        var core = ClientConquestState.snapshot().getCompound("Core");
        if (core.isEmpty()) return;
        if (!core.getString("Status").equals("PREVIEW")) {
            release(mc);
            if (mc.screen != null) mc.setScreen(null);
            return;
        }
        if (heldScreen != mc.screen || heldScreen == null) press(mc);
    }
}
