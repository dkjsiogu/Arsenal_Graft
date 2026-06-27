package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.renderer.MechanicalArmDebug;
import com.arsenalgraft.client.renderer.MechanicalArmRenderConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

public class MechanicalArmDebugScreen extends ArsenalBaseScreen {

    private static final int PANEL_W = 620;
    private static final int PANEL_H = 252;

    public MechanicalArmDebugScreen() {
        super(Component.literal("Mechanical Arm Debug"));
    }

    public static void open() {
        MechanicalArmDebug.setEnabled(true);
        Minecraft.getInstance().setScreen(new MechanicalArmDebugScreen());
    }

    @Override
    protected void init() {
        MechanicalArmDebug.setEnabled(true);

        int panelW = Math.min(PANEL_W, width - 24);
        int panelH = Math.min(PANEL_H, height - 24);
        int x = (width - panelW) / 2;
        int y = (height - panelH) / 2;
        int top = y + 24;

        addRenderableWidget(ArsenalButton.of(x + 12, top, 76, 16, enabledMessage(), button -> {
            MechanicalArmDebug.setEnabled(!MechanicalArmDebug.enabled());
            button.setMessage(enabledMessage());
        }));
        addRenderableWidget(ArsenalButton.of(x + 96, top, 76, 16, axesMessage(), button -> {
            MechanicalArmDebug.setAxes(!MechanicalArmDebug.axes());
            button.setMessage(axesMessage());
        }));
        addRenderableWidget(ArsenalButton.of(x + panelW - 180, top, 76, 16,
                Component.literal("Reset"), button -> resetAndReopen()));
        addRenderableWidget(ArsenalButton.of(x + panelW - 96, top, 84, 16,
                Component.literal("Close"), button -> onClose()));

        int colW = (panelW - 36) / 2;
        int left = x + 12;
        int right = x + 24 + colW;
        int rowY = y + 50;
        int h = 16;
        int gap = 20;

        addSlider(left, rowY, colW, h, "Anchor X", 0.0, 0.45,
                MechanicalArmRenderConfig::anchorX, MechanicalArmRenderConfig::setAnchorX, false);
        addSlider(right, rowY, colW, h, "Anchor Y", -0.20, 0.75,
                MechanicalArmRenderConfig::anchorY, MechanicalArmRenderConfig::setAnchorY, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Anchor Z", -0.05, 0.45,
                MechanicalArmRenderConfig::anchorZ, MechanicalArmRenderConfig::setAnchorZ, false);
        addSlider(right, rowY, colW, h, "Scale", 0.55, 1.65,
                MechanicalArmRenderConfig::armScale, MechanicalArmRenderConfig::setArmScale, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Side Spacing", 0.0, 0.18,
                MechanicalArmRenderConfig::sideSpacing, MechanicalArmRenderConfig::setSideSpacing, false);
        addSlider(right, rowY, colW, h, "Vertical Spacing", -0.05, 0.20,
                MechanicalArmRenderConfig::verticalSpacing, MechanicalArmRenderConfig::setVerticalSpacing, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Depth Spacing", -0.05, 0.10,
                MechanicalArmRenderConfig::depthSpacing, MechanicalArmRenderConfig::setDepthSpacing, false);
        addSlider(right, rowY, colW, h, "Arm Count", 1.0, 6.0,
                MechanicalArmDebug::armCount, value -> MechanicalArmDebug.setArmCount((int) Math.round(value)), true);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Yaw Spread", 0.0, 60.0,
                MechanicalArmRenderConfig::yawSpread, MechanicalArmRenderConfig::setYawSpread, false);
        addSlider(right, rowY, colW, h, "Roll", -20.0, 20.0,
                MechanicalArmRenderConfig::roll, MechanicalArmRenderConfig::setRoll, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Outer Yaw Step", 0.0, 25.0,
                MechanicalArmRenderConfig::outerYawStep, MechanicalArmRenderConfig::setOuterYawStep, false);
        addSlider(right, rowY, colW, h, "Outer Roll Step", -12.0, 12.0,
                MechanicalArmRenderConfig::outerRollStep, MechanicalArmRenderConfig::setOuterRollStep, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Swing", 0.0, 1.0,
                MechanicalArmDebug::swing, MechanicalArmDebug::setSwing, false);
        addSlider(right, rowY, colW, h, "Deploy", 0.0, 1.0,
                MechanicalArmDebug::deploy, MechanicalArmDebug::setDeploy, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Strike Side", 0.0, 0.45,
                MechanicalArmRenderConfig::strikeSideOffset, MechanicalArmRenderConfig::setStrikeSideOffset, false);
        addSlider(right, rowY, colW, h, "Strike Lane", 0.0, 0.16,
                MechanicalArmRenderConfig::strikeSideLane, MechanicalArmRenderConfig::setStrikeSideLane, false);
        rowY += gap;
        addSlider(left, rowY, colW, h, "Strike Height", -0.08, 0.12,
                MechanicalArmRenderConfig::strikeVerticalLane, MechanicalArmRenderConfig::setStrikeVerticalLane, false);
        addSlider(right, rowY, colW, h, "Strike Depth", 0.0, 0.18,
                MechanicalArmRenderConfig::strikeDepthLane, MechanicalArmRenderConfig::setStrikeDepthLane, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int panelW = Math.min(PANEL_W, width - 24);
        int panelH = Math.min(PANEL_H, height - 24);
        int x = (width - panelW) / 2;
        int y = (height - panelH) / 2;

        ArsenalScreenStyle.drawPanel(graphics, x, y, panelW, panelH);
        graphics.drawString(font, title, x + 12, y + 10, ArsenalScreenStyle.TEXT, false);
        graphics.drawString(font,
                Component.literal("root %.3f %.3f %.3f | arms %d | swing %.2f".formatted(
                        MechanicalArmRenderConfig.anchorX(),
                        MechanicalArmRenderConfig.anchorY(),
                        MechanicalArmRenderConfig.anchorZ(),
                        MechanicalArmDebug.armCount(),
                        MechanicalArmDebug.swing())),
                x + 12, y + panelH - 16, ArsenalScreenStyle.TEXT_DIM, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void addSlider(int x, int y, int w, int h, String label, double min, double max,
                           DoubleSupplier reader, DoubleConsumer writer, boolean integer) {
        addRenderableWidget(new DebugSlider(x, y, w, h, label, min, max, reader, writer, integer));
    }

    private void resetAndReopen() {
        MechanicalArmRenderConfig.reset();
        MechanicalArmDebug.setEnabled(true);
        MechanicalArmDebug.setAxes(true);
        MechanicalArmDebug.setArmCount(MechanicalArmRenderConfig.DEFAULT_PREVIEW_ARM_COUNT);
        MechanicalArmDebug.setSwing(MechanicalArmRenderConfig.DEFAULT_PREVIEW_SWING);
        MechanicalArmDebug.setDeploy(1.0f);
        minecraft.setScreen(new MechanicalArmDebugScreen());
    }

    private static Component enabledMessage() {
        return Component.literal(MechanicalArmDebug.enabled() ? "Preview On" : "Preview Off");
    }

    private static Component axesMessage() {
        return Component.literal(MechanicalArmDebug.axes() ? "Axes On" : "Axes Off");
    }

    private static final class DebugSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleSupplier reader;
        private final DoubleConsumer writer;
        private final boolean integer;

        private DebugSlider(int x, int y, int w, int h, String label, double min, double max,
                            DoubleSupplier reader, DoubleConsumer writer, boolean integer) {
            super(x, y, w, h, Component.literal(format(label, reader.getAsDouble(), integer)),
                    normalized(reader.getAsDouble(), min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.reader = reader;
            this.writer = writer;
            this.integer = integer;
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(format(label, reader.getAsDouble(), integer)));
        }

        @Override
        protected void applyValue() {
            double raw = min + (max - min) * value;
            writer.accept(integer ? Math.round(raw) : raw);
            updateMessage();
        }

        private static double normalized(double value, double min, double max) {
            if (max <= min) {
                return 0.0;
            }
            return Math.max(0.0, Math.min(1.0, (value - min) / (max - min)));
        }

        private static String format(String label, double value, boolean integer) {
            if (integer) {
                return "%s: %d".formatted(label, Math.round(value));
            }
            return String.format(Locale.ROOT, "%s: %.3f", label, value);
        }
    }
}
