package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.network.ArcaneCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** 现有施法键的展开面板，选择身体术式、虚相书与法身指令。 */
public final class ArcaneArtsScreen extends Screen {
    private int left, top, panelWidth, panelHeight, rows, scroll;
    private List<ArcaneArts.Choice> choices = List.of();
    private final java.util.List<ArsenalButton> commands = new java.util.ArrayList<>();

    public ArcaneArtsScreen() { super(Component.translatable("gui.arsenalgraft.arcane.title")); }

    @Override protected void init() {
        panelWidth = Math.min(380, width - 24);
        panelHeight = Math.min(278, height - 24);
        left = (width - panelWidth) / 2; top = (height - panelHeight) / 2;
        rows = Math.max(2, (panelHeight - 152) / 24);
        commands.clear();
        int buttonWidth = (panelWidth - 30) / 2;
        var actions = List.of(ArcaneCommandPacket.Action.FOLLOW, ArcaneCommandPacket.Action.GUARD,
                ArcaneCommandPacket.Action.FOCUS, ArcaneCommandPacket.Action.RETURN);
        for (int i = 0; i < actions.size(); i++) {
            var action = actions.get(i);
            var button = ArsenalButton.of(left + 12 + (i % 2) * (buttonWidth + 6),
                    top + panelHeight - 86 + (i / 2) * 24, buttonWidth, 20, commandName(action),
                    clicked -> { PacketDistributor.sendToServer(new ArcaneCommandPacket(action, "")); onClose(); });
            commands.add(addRenderableWidget(button));
        }
        addRenderableWidget(ArsenalButton.of(left + 12, top + panelHeight - 30, panelWidth - 24, 18,
                Component.translatable("gui.arsenalgraft.arcane.close"), clicked -> onClose()));
        tick();
    }

    public static Component commandName(ArcaneCommandPacket.Action action) {
        return Component.translatable(switch (action) {
            case FOLLOW -> "gui.arsenalgraft.arcane.follow";
            case GUARD -> "gui.arsenalgraft.arcane.guard";
            case FOCUS -> "gui.arsenalgraft.arcane.focus";
            case RETURN -> "gui.arsenalgraft.arcane.return";
            case SELECT -> "gui.arsenalgraft.arcane.select";
        });
    }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.level == null) { onClose(); return; }
        choices = ArcaneArts.choices(minecraft.player);
        scroll = Math.min(scroll, Math.max(0, choices.size() - rows));
        boolean present = projection() != null;
        for (var button : commands) button.active = present;
    }

    private ArcaneIncarnationEntity projection() {
        if (minecraft.player == null || minecraft.level == null) return null;
        for (var entity : minecraft.level.entitiesForRendering())
            if (entity instanceof ArcaneIncarnationEntity projection
                    && projection.ownerId().equals(minecraft.player.getUUID())) return projection;
        return null;
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x70101620);
        ArsenalScreenStyle.drawMagicPanel(g, left, top, panelWidth, panelHeight);
        line(g, title, top + 12, ArsenalScreenStyle.MAGIC_TEXT);
        line(g, Component.translatable("gui.arsenalgraft.arcane.controls"), top + 27, ArsenalScreenStyle.MAGIC_DIM);
        var selected = minecraft.player == null ? null : ArcaneArts.selected(minecraft.player);
        int y = top + 45;
        if (choices.isEmpty()) line(g, Component.translatable("gui.arsenalgraft.arcane.empty"), y + 8, ArsenalScreenStyle.MAGIC_DIM);
        for (int i = scroll; i < Math.min(choices.size(), scroll + rows); i++) {
            var choice = choices.get(i);
            boolean active = selected != null && choice.key().equals(selected.key());
            ArsenalScreenStyle.drawCard(g, left + 12, y, panelWidth - 24, 22, active);
            String cost = choice.entry() == null ? "" : Component.translatable("gui.arsenalgraft.arcane.cost",
                    Math.round(choice.entry().art().mana())).getString();
            int reserved = cost.isEmpty() ? 0 : font.width(cost) + 12;
            g.drawString(font, ClientTextUtil.trimToWidth(font, choice.name().getString(), panelWidth - 42 - reserved),
                    left + 18, y + 7, active ? ArsenalScreenStyle.MAGIC_GOLD : ArsenalScreenStyle.MAGIC_TEXT, false);
            g.drawString(font, cost, left + panelWidth - 18 - font.width(cost), y + 7, ArsenalScreenStyle.MAGIC_DIM, false);
            if (choice.entry() != null && choice.entry().art().cooldown() > 0) {
                float remaining = Math.min(1, (float) choice.entry().art().cooldown() / choice.entry().art().recovery());
                g.fill(left + 13, y + 20, left + 13 + (int) ((panelWidth - 26) * remaining), y + 21, ArsenalScreenStyle.MAGIC_ACCENT);
            }
            y += 24;
        }
        if (choices.size() > rows) g.drawString(font, (scroll + 1) + "–" + Math.min(scroll + rows, choices.size()) + "/" + choices.size(),
                left + panelWidth - 60, top + panelHeight - 109, ArsenalScreenStyle.MAGIC_DIM, false);
        var projection = projection();
        line(g, projection == null ? Component.translatable("gui.arsenalgraft.arcane.no_projection")
                : Component.translatable("gui.arsenalgraft.arcane.projection_state", commandName(
                        ArcaneCommandPacket.Action.valueOf(projection.command().name()))), top + panelHeight - 100, ArsenalScreenStyle.MAGIC_GOLD);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void line(GuiGraphics g, Component text, int y, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), panelWidth - 24), left + 12, y, color, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = scroll + (int) ((y - top - 45) / 24);
        if (button == 0 && x >= left + 12 && x < left + panelWidth - 12 && y >= top + 45
                && y < top + 45 + rows * 24 && index < choices.size()) {
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, choices.get(index).key()));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.max(0, Math.min(Math.max(0, choices.size() - rows), scroll - (int) Math.signum(vertical)));
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}
}
