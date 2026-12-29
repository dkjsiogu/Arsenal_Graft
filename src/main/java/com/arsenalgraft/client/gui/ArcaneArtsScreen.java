package com.arsenalgraft.client.gui;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArsenalKeyBindings;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.network.ArcaneCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** 主动技能自由配装与法身指令面板（Shift + R / G）：任意已解锁技能/法术书可绑定到 4 个快捷槽。 */
public final class ArcaneArtsScreen extends Screen {
    private static final int SLOT_PILL_W = 22;
    private static final int SLOT_PILL_GAP = 3;

    private int left, top, panelWidth, panelHeight, rows, scroll;
    private List<ActiveSkills.Choice> choices = List.of();
    private final java.util.List<ArsenalButton> commands = new java.util.ArrayList<>();

    public ArcaneArtsScreen() { super(Component.translatable("gui.arsenalgraft.arcane.title")); }

    @Override protected void init() {
        panelWidth = Math.min(410, width - 24);
        panelHeight = Math.min(284, height - 24);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        rows = Math.max(2, (panelHeight - 154) / 24);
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
            default -> "gui.arsenalgraft.arcane.select";
        });
    }

    @Override public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) { onClose(); return; }
        choices = ActiveSkills.choices(minecraft.player);
        scroll = Math.min(scroll, Math.max(0, choices.size() - rows));
        boolean present = projection() != null;
        for (var button : commands) button.active = present;
    }

    private ArcaneIncarnationEntity projection() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return null;
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof ArcaneIncarnationEntity projection
                    && projection.ownerId().equals(minecraft.player.getUUID())) return projection;
        }
        return null;
    }

    private int pillsStartX() {
        return left + panelWidth - 16 - (SLOT_PILL_W * 4 + SLOT_PILL_GAP * 3);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x70101620);
        ArsenalScreenStyle.drawMagicPanel(g, left, top, panelWidth, panelHeight);
        line(g, title, top + 12, ArsenalScreenStyle.MAGIC_TEXT);
        line(g, Component.translatable("gui.arsenalgraft.arcane.controls"), top + 27, ArsenalScreenStyle.MAGIC_DIM);

        var data = minecraft != null && minecraft.player != null
                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
        int pillsX = pillsStartX();
        int y = top + 45;
        if (choices.isEmpty()) {
            line(g, Component.translatable("gui.arsenalgraft.arcane.empty"), y + 8, ArsenalScreenStyle.MAGIC_DIM);
        }
        for (int i = scroll; i < Math.min(choices.size(), scroll + rows); i++) {
            var choice = choices.get(i);
            int boundSlot = data == null ? -1 : data.findQuickSkillSlot(choice.key());
            int accent = ActiveSkillWheelScreen.routeColor(choice);
            ArsenalScreenStyle.drawCard(g, left + 12, y, panelWidth - 24, 22, boundSlot >= 0);
            g.fill(left + 12, y + 1, left + 15, y + 21, accent);
            ActiveSkillWheelScreen.drawChoiceIcon(g, choice, left + 18, y + 4, 14);

            int maxNameW = Math.max(48, pillsX - (left + 38) - 8);
            g.drawString(font, ClientTextUtil.trimToWidth(font, choice.name().getString(), maxNameW),
                    left + 36, y + 7, boundSlot >= 0 ? accent : ArsenalScreenStyle.MAGIC_TEXT, false);

            // 4 个自由快捷槽绑定按钮 [R][G][Z][X]
            for (int slot = 0; slot < 4; slot++) {
                int px = pillsX + slot * (SLOT_PILL_W + SLOT_PILL_GAP);
                int py = y + 4;
                boolean assignedHere = boundSlot == slot;
                boolean hover = mouseX >= px && mouseX < px + SLOT_PILL_W && mouseY >= py && mouseY < py + 14;
                int bg = assignedHere ? 0xFF233845 : hover ? 0xFF1A2833 : 0xFF0D141B;
                int border = assignedHere ? accent : hover ? ArsenalScreenStyle.ACCENT_DIM : ArsenalScreenStyle.LINE;
                g.fill(px, py, px + SLOT_PILL_W, py + 14, bg);
                ArsenalScreenStyle.border1px(g, px, py, SLOT_PILL_W, 14, border);
                String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(slot));
                g.drawCenteredString(font, keyText, px + SLOT_PILL_W / 2, py + 3,
                        assignedHere ? accent : ArsenalScreenStyle.TEXT_DIM);
            }

            if (choice.entry() != null && choice.entry().cooldown() > 0 && choice.entry().maxCooldown() > 0) {
                float remaining = Math.min(1, (float) choice.entry().cooldown() / choice.entry().maxCooldown());
                g.fill(left + 13, y + 20, left + 13 + (int) ((panelWidth - 26) * remaining), y + 21, accent);
            }
            y += 24;
        }
        if (choices.size() > rows) {
            ArsenalScreenStyle.drawScrollbar(g, left + panelWidth - 10, top + 45, rows * 24 - 2,
                    scroll * 24, choices.size() * 24);
            g.drawString(font, (scroll + 1) + "–" + Math.min(scroll + rows, choices.size()) + "/" + choices.size(),
                    left + panelWidth - 60, top + panelHeight - 109, ArsenalScreenStyle.MAGIC_DIM, false);
        }
        var projection = projection();
        line(g, projection == null ? Component.translatable("gui.arsenalgraft.arcane.no_projection")
                : Component.translatable("gui.arsenalgraft.arcane.projection_state", commandName(
                        ArcaneCommandPacket.Action.valueOf(projection.command().name()))),
                top + panelHeight - 100, ArsenalScreenStyle.MAGIC_GOLD);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void line(GuiGraphics g, Component text, int y, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), panelWidth - 24), left + 12, y, color, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = scroll + (int) ((y - top - 45) / 24);
        if (button == 0 && x >= left + 12 && x < left + panelWidth - 12 && y >= top + 45
                && y < top + 45 + rows * 24 && index >= 0 && index < choices.size()) {
            ActiveSkills.Choice choice = choices.get(index);
            int pillsX = pillsStartX();
            if (x >= pillsX) {
                for (int slot = 0; slot < 4; slot++) {
                    int px = pillsX + slot * (SLOT_PILL_W + SLOT_PILL_GAP);
                    if (x >= px && x < px + SLOT_PILL_W) {
                        var data = minecraft != null && minecraft.player != null
                                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
                        boolean alreadyHere = data != null && choice.key().equals(data.getQuickSkillSlot(slot));
                        ArcaneCommandPacket.Action action = switch (slot) {
                            case 1 -> ArcaneCommandPacket.Action.BIND_SLOT_1;
                            case 2 -> ArcaneCommandPacket.Action.BIND_SLOT_2;
                            case 3 -> ArcaneCommandPacket.Action.BIND_SLOT_3;
                            default -> ArcaneCommandPacket.Action.BIND_SLOT_0;
                        };
                        PacketDistributor.sendToServer(new ArcaneCommandPacket(action, alreadyHere ? "" : choice.key()));
                        return true;
                    }
                }
            }
            // 点击整行左侧保持兼容既有主槽（Slot 0）选择
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, choice.key()));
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
