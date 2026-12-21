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

/** 展示本次与终局范围;持续按住并保持当前选址才能提交。 */
public final class ConquestBuildScreen extends ArsenalSubScreen {
    private static final int RANGE_H = 66;
    private static final int BACK_W = 100;
    private final UUID coreId;
    private final CoreLayout layout;
    private UUID press;
    private int held, scroll, maxScroll;

    public ConquestBuildScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.conquest_build.title"), parent);
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        coreId = core.hasUUID("Id") ? core.getUUID("Id") : null;
        layout = core.isEmpty() ? null : CoreRecord.loadLayout(core.getCompound("Requested"));
    }

    @Override protected void init() {
        cancelHold();
        layoutPanel();
        addRenderableWidget(ArsenalButton.of(contentX(), footerY(), BACK_W, 20,
                Component.translatable("gui.arsenalgraft.conquest_build.back"), button -> onClose()));
    }

    private int holdX() { return contentX() + BACK_W + GAP; }

    private int holdW() { return contentW() - BACK_W - GAP; }

    /** 按住条中心,供实机验收按同一位置下发真实鼠标事件。 */
    public int[] holdCenter() {
        return new int[]{holdX() + holdW() / 2, footerY() + 10};
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g);
        int warningsY = contentY();
        if (layout != null) {
            int cardW = (contentW() - GAP) / 2;
            range(g, contentX(), cardW, "gui.arsenalgraft.conquest_build.current_size", layout, ArsenalScreenStyle.ACCENT);
            range(g, contentX() + cardW + GAP, contentW() - cardW - GAP,
                    "gui.arsenalgraft.conquest_build.final_size", layout.terminal(), ArsenalScreenStyle.DANGER);
            warningsY += RANGE_H + 4;
        }
        renderWarnings(g, warningsY, contentY() + contentH() - warningsY);
        boolean tooFar = validCoreState() && !inConfirmRange();
        Component label = tooFar
                ? Component.translatable("gui.arsenalgraft.conquest_build.too_far")
                : press == null
                ? Component.translatable("gui.arsenalgraft.conquest_build.hold_prompt")
                : held < CoreBuildConfirmation.HOLD_TICKS
                ? Component.translatable("gui.arsenalgraft.conquest_build.hold_progress", held * 100 / CoreBuildConfirmation.HOLD_TICKS)
                : Component.translatable("gui.arsenalgraft.conquest_build.hold_waiting");
        drawHoldBar(g, holdX(), footerY(), holdW(), 20, current(), press == null ? 0 : Math.min(1.0F, held / 60.0F), label);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void range(GuiGraphics g, int x, int w, String key, CoreLayout value, int accent) {
        int y = contentY();
        ArsenalScreenStyle.drawCard(g, x, y, w, RANGE_H, false);
        g.fill(x, y, x + 2, y + RANGE_H, accent);
        g.drawString(font, Component.translatable(key, size(value)), x + 8, y + 6, accent, false);
        var box = value.bounds();
        int[][] axes = {{(int) box.minX, (int) box.maxX - 1}, {(int) box.minY, (int) box.maxY - 1},
                {(int) box.minZ, (int) box.maxZ - 1}};
        String[] names = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            g.drawString(font, Component.translatable("gui.arsenalgraft.conquest_build.axis", names[i], axes[i][0], axes[i][1]),
                    x + 8, y + 21 + i * 13, ArsenalScreenStyle.TEXT_DIM, false);
        }
    }

    private void renderWarnings(GuiGraphics g, int y, int h) {
        ArsenalScreenStyle.drawInset(g, contentX(), y, contentW(), h);
        g.enableScissor(contentX() + 2, y + 2, contentX() + contentW() - 4, y + h - 2);
        int cy = y + 6 - scroll;
        if (layout == null) {
            cy = warning(g, "gui.arsenalgraft.conquest_build.no_layout", cy, ArsenalScreenStyle.TEXT);
        } else {
            cy = warning(g, "gui.arsenalgraft.conquest_build.warn_home", cy, ArsenalScreenStyle.DANGER);
            cy = warning(g, softErase()
                    ? "gui.arsenalgraft.conquest_build.warn_area_soft"
                    : "gui.arsenalgraft.conquest_build.warn_area_hard", cy, ArsenalScreenStyle.TEXT);
            cy = warning(g, "gui.arsenalgraft.conquest_build.warn_future", cy, ArsenalScreenStyle.TEXT_DIM);
            cy = warning(g, "gui.arsenalgraft.conquest_build.warn_no_drops", cy, ArsenalScreenStyle.COPPER);
        }
        g.disableScissor();
        int content = cy + scroll - y;
        maxScroll = Math.max(0, content - h);
        ArsenalScreenStyle.drawScrollbar(g, contentX() + contentW() - 3, y + 2, h - 4, scroll, content);
    }

    private int warning(GuiGraphics g, String key, int y, int color) {
        g.fill(contentX() + 7, y + 2, contentX() + 10, y + 5, color);
        return wrapped(g, Component.translatable(key), contentX() + 15, y, contentW() - 24, Integer.MAX_VALUE, color) + 5;
    }

    /** 清场方式是服务端配置,联机时由服务器下发;私人界域始终硬清场。 */
    private boolean softErase() {
        return com.arsenalgraft.config.ArsenalConfig.coreSoftEraseMode() && minecraft.level != null
                && !minecraft.level.dimension().location().getPath().startsWith("realm/");
    }

    private static String size(CoreLayout value) { return value.width() + " x " + value.width() + " x " + value.height(); }

    private boolean validCoreState() {
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        if (layout == null || minecraft.player == null || !core.hasUUID("Id") || !coreId.equals(core.getUUID("Id"))) return false;
        return core.getUUID("Owner").equals(minecraft.player.getUUID())
                && layout.equals(CoreRecord.loadLayout(core.getCompound("Requested")))
                && (core.getString("Status").equals("PREVIEW") || core.getString("Status").equals("BLOCKED")
                    || core.getString("Status").equals("READY"));
    }

    private boolean inConfirmRange() {
        CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
        if (layout == null || minecraft.player == null || minecraft.level == null || core.isEmpty()) return false;
        String dim = core.getString("Dimension");
        if (!dim.isEmpty() && !dim.equals(minecraft.level.dimension().location().toString())) return false;
        return layout.bounds().inflate(32).contains(minecraft.player.position());
    }

    private boolean current() {
        return validCoreState() && inConfirmRange();
    }

    private boolean inside(double x, double y) {
        return x >= holdX() && x < holdX() + holdW() && y >= footerY() && y < footerY() + 20;
    }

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
        if (!minecraft.isWindowActive() || !current() || held >= CoreBuildConfirmation.HOLD_TICKS + 40) {
            cancelHold();
            return;
        }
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
    @Override public void onClose() { cancelHold(); super.onClose(); }

    private void cancelHold() { if (press != null) send(Action.BUILD_ARM, 0); press = null; held = 0; }
    private void send(Action action, int value) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, coreId, "", 0, press));
    }
}
