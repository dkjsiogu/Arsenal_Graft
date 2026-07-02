package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.network.SelectBodyHostPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Terminal page for selecting the active body host capacity profile. */
public class HostPanel extends ArsenalPanel {
    private static final BodyHostType[] ORDER = {
            BodyHostType.PLAYER_BODY,
            BodyHostType.MAGIC_GOLEM,
            BodyHostType.MECHANICAL_AUTOMATON,
            BodyHostType.FLESH_GOLEM
    };
    private static final int ROW_H = 34;
    private static final int ROW_GAP = 4;

    public HostPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        BodyHostType selected = selectedType();
        g.drawString(font, Component.translatable("gui.arsenalgraft.host_protocol"),
                x + 8, y + 6, ArsenalScreenStyle.ACCENT, false);
        String selectedLine = Component.translatable("gui.arsenalgraft.selected_host",
                Component.translatable(selected.translationKey())).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, selectedLine, w - 130),
                x + 110, y + 6, ArsenalScreenStyle.TEXT_DIM, false);

        int rowY = y + 18;
        for (BodyHostType type : ORDER) {
            renderHostRow(g, mouseX, mouseY, type, rowY, type == selected);
            rowY += ROW_H + ROW_GAP;
        }
    }

    private void renderHostRow(GuiGraphics g, int mouseX, int mouseY, BodyHostType type, int rowY, boolean selected) {
        BodyHostProfile profile = BodyHostProfile.forType(type);
        boolean hovered = contains(mouseX, mouseY, x + 6, rowY, w - 12, ROW_H);
        int rowX = x + 6;
        int rowW = w - 12;
        ArsenalScreenStyle.drawListRow(g, rowX, rowY, rowW, ROW_H, selected, hovered,
                selected ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM);

        int textX = rowX + 8;
        g.drawString(font, Component.translatable(type.translationKey()),
                textX, rowY + 4, selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM, false);
        String control = Component.translatable("gui.arsenalgraft.host_control_line",
                Component.translatable(profile.controlMode().translationKey())).getString();
        g.drawString(font, ClientTextUtil.trimToWidth(font, control, 104),
                textX, rowY + 17, ArsenalScreenStyle.TEXT_FAINT, false);

        int detailX = rowX + 116;
        int detailW = rowW - 174;
        g.drawString(font, ClientTextUtil.trimToWidth(font, capacityLine(profile), detailW),
                detailX, rowY + 5, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, ClientTextUtil.trimToWidth(font, slotsLine(profile), detailW),
                detailX, rowY + 18, ArsenalScreenStyle.TEXT_FAINT, false);

        int buttonW = 48;
        int buttonX = rowX + rowW - buttonW - 6;
        ArsenalScreenStyle.drawButton(g, buttonX, rowY + 9, buttonW, ArsenalScreenStyle.BUTTON_H,
                hovered, !selected, selected ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
        g.drawCenteredString(font, Component.translatable(selected
                        ? "gui.arsenalgraft.host_selected"
                        : "gui.arsenalgraft.select_host"),
                buttonX + buttonW / 2, rowY + 13,
                selected ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.TEXT_DIM);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        int rowY = y + 18;
        for (BodyHostType type : ORDER) {
            if (contains(mouseX, mouseY, x + 6, rowY, w - 12, ROW_H)) {
                selectHost(type);
                return true;
            }
            rowY += ROW_H + ROW_GAP;
        }
        return false;
    }

    private void selectHost(BodyHostType type) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        data.setSelectedBodyHostType(type);
        PacketDistributor.sendToServer(new SelectBodyHostPacket(type));
    }

    private static BodyHostType selectedType() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return BodyHostType.PLAYER_BODY;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getSelectedBodyHostType();
    }

    private String capacityLine(BodyHostProfile profile) {
        return Component.translatable("gui.arsenalgraft.host_capacity_line",
                profile.capacity(BodyResource.NEURAL_CAPACITY),
                profile.capacity(BodyResource.STRUCTURAL_LOAD),
                profile.capacity(BodyResource.METABOLIC_LOAD),
                profile.capacity(BodyResource.ARCANE_STABILITY)).getString();
    }

    private String slotsLine(BodyHostProfile profile) {
        List<String> names = new ArrayList<>();
        for (SlotType slot : SlotType.values()) {
            if (profile.slots().contains(slot)) {
                names.add(Component.translatable(slot.getTranslationKey()).getString());
            }
        }
        return Component.translatable("gui.arsenalgraft.host_slots_line",
                String.join(", ", names)).getString();
    }

    private static boolean contains(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
