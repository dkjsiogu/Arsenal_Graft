package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.CoreBuildConfirmation;
import com.arsenalgraft.rift.conquest.CoreBuilder;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.conquest.CoreRecord;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** 展示本次与终局范围；持续按住并保持当前选址才能提交。 */
public final class ConquestBuildScreen extends Screen {
    private final Screen parent;
    private final UUID coreId;
    private final CoreLayout layout;
    private UUID press;
    private int held, left, panelWidth, holdX, scroll, maxScroll;

    public ConquestBuildScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.conquest_build.title"));
        this.parent = parent;
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        coreId = core.hasUUID("Id") ? core.getUUID("Id") : null;
        layout = core.isEmpty() ? null : CoreRecord.loadLayout(core.getCompound("Requested"));
    }

    @Override protected void init() {
        cancelHold();
        panelWidth = Math.min(500, width - 24);
        left = (width - panelWidth) / 2;
        holdX = left + panelWidth / 2;
        addRenderableWidget(ArsenalButton.of(left, height - 30, panelWidth / 2 - 8, 20,
                Component.translatable("gui.arsenalgraft.conquest_build.back"), button -> onClose()));
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF010141A);
        g.drawString(font, title, left, 16, ArsenalScreenStyle.DANGER, false);
        int cy = 40 - scroll;
        g.enableScissor(left, 36, left + panelWidth, height - 38);
        if (layout == null) {
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.no_layout"), cy, ArsenalScreenStyle.TEXT);
        } else {
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.warn_home"), cy, ArsenalScreenStyle.DANGER);
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.warn_area"), cy, ArsenalScreenStyle.TEXT);
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.current_size", size(layout)), cy, ArsenalScreenStyle.ACCENT);
            cy = text(g, coordinates(layout), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.final_size", size(layout.terminal())), cy, ArsenalScreenStyle.DANGER);
            cy = text(g, coordinates(layout.terminal()), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.warn_future"), cy, ArsenalScreenStyle.TEXT);
            cy = text(g, Component.translatable("gui.arsenalgraft.conquest_build.warn_no_drops"), cy, ArsenalScreenStyle.DANGER);
        }
        maxScroll = Math.max(0, cy + scroll - (height - 38));
        g.disableScissor();
        boolean available = current();
        g.fill(holdX, height - 30, left + panelWidth, height - 10, available ? 0xFF632828 : 0xFF36383B);
        if (press != null) g.fill(holdX, height - 30,
                holdX + (left + panelWidth - holdX) * Math.min(held, 60) / 60, height - 10, 0xFFAD4242);
        Component label = press == null
                ? Component.translatable("gui.arsenalgraft.conquest_build.hold_prompt")
                : held < 60
                ? Component.translatable("gui.arsenalgraft.conquest_build.hold_progress", held * 100 / 60)
                : Component.translatable("gui.arsenalgraft.conquest_build.hold_waiting");
        g.drawCenteredString(font, label, (holdX + left + panelWidth) / 2, height - 24, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private int text(GuiGraphics g, Component text, int cy, int color) {
        for (var line : font.split(text, panelWidth - 4)) {
            g.drawString(font, line, left + 2, cy, color, false); cy += 12;
        }
        return cy + 7;
    }

    private static String size(CoreLayout value) { return value.width() + " x " + value.width() + " x " + value.height(); }

    private static Component coordinates(CoreLayout value) {
        var box = value.bounds();
        return Component.translatable("gui.arsenalgraft.conquest_build.coords",
                (int) box.minX, (int) box.maxX - 1, (int) box.minY, (int) box.maxY - 1, (int) box.minZ, (int) box.maxZ - 1);
    }

    private boolean current() {
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        if (layout == null || minecraft.player == null || !core.hasUUID("Id") || !coreId.equals(core.getUUID("Id"))) return false;
        return core.getUUID("Owner").equals(minecraft.player.getUUID())
                && layout.equals(CoreRecord.loadLayout(core.getCompound("Requested")))
                && (core.getString("Status").equals("PREVIEW") || core.getString("Status").equals("BLOCKED")
                    || core.getString("Status").equals("READY"));
    }

    private boolean inside(double x, double y) { return x >= holdX && x < left + panelWidth && y >= height - 30 && y < height - 10; }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && inside(x, y) && current()) {
            cancelHold(); press = UUID.randomUUID(); held = 0;
            send(Action.BUILD_ARM, 1);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public void tick() {
        if (press == null) return;
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        if (core.hasUUID("Id") && core.getUUID("Id").equals(coreId) && CoreBuilder.working(CoreRecord.Status.valueOf(core.getString("Status")))) {
            onClose(); return;
        }
        if (!minecraft.isWindowActive() || !current()) { cancelHold(); return; }
        held++;
        if (held % 5 == 0) {
            send(Action.BUILD_ARM, 1);
            if (held >= CoreBuildConfirmation.HOLD_TICKS) send(Action.BUILD, 0);
        }
    }

    @Override public void mouseMoved(double x, double y) {
        if (press != null && !inside(x, y)) cancelHold();
        super.mouseMoved(x, y);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) cancelHold();
        return super.mouseReleased(x, y, button);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        cancelHold(); scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (vertical * 24))); return true;
    }
    @Override public void removed() { cancelHold(); }
    @Override public void onClose() { cancelHold(); minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    private void cancelHold() { if (press != null) send(Action.BUILD_ARM, 0); press = null; held = 0; }
    private void send(Action action, int value) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, coreId, "", 0, press));
    }
}
