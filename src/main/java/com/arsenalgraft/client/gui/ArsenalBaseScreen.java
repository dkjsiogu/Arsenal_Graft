package com.arsenalgraft.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * ArsenalBaseScreen - 改造终端所有界面的公共基类
 *
 * 提供：
 * - 去除 1.21 的背景模糊层（保持世界可见）
 * - 不暂停游戏
 *
 * 参照 AxiomCore 的 AxiomBaseScreen，签名已对齐 NeoForge 1.21.1。
 */
public abstract class ArsenalBaseScreen extends Screen {

    protected ArsenalBaseScreen(Component title) {
        super(title);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 故意留空：避免 Screen#render 调用产生 1.21 的模糊层；背景由各界面自绘。
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // 故意留空。
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
