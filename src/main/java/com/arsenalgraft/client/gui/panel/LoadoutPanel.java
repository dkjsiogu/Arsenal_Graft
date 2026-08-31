package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ClientSkillLoadouts;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.SkillLoadoutPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import com.arsenalgraft.client.gui.ModificationIcons;

public class LoadoutPanel extends ArsenalPanel {

    private static final int LEFT_W = 150;
    private static final int GAP = 6;
    private static final int ENTRY_H = 14;
    private static final int SLOT_H = 34;
    private static final int SLOT_GAP = 8;

    private final List<ResourceLocation> skills = new ArrayList<>();
    private ResourceLocation selectedSkill = null;
    private int scroll = 0;
    private int maxScroll = 0;
    private long skillsRefreshTick = Long.MIN_VALUE;
    private int cachedListHeight = -1;

    private Button clearSlot0;
    private Button clearSlot1;

    public LoadoutPanel(ArsenalTerminalScreen screen) {
        super(screen);
    }

    @Override
    public void init() {
        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        int btnW = (rightW - 4) / 2;
        int btnY = y + h - ArsenalScreenStyle.BUTTON_H;

        clearSlot0 = screen.addWidget(ArsenalButton.of(rightX, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.clear_slot", 1), b -> clearSlot(0),
                ArsenalScreenStyle.DANGER));
        clearSlot1 = screen.addWidget(ArsenalButton.of(rightX + btnW + 4, btnY, btnW, ArsenalScreenStyle.BUTTON_H,
                Component.translatable("gui.arsenalgraft.clear_slot", 2), b -> clearSlot(1),
                ArsenalScreenStyle.DANGER));
    }

    private void refresh() {
        Minecraft mc = Minecraft.getInstance();
        long tick = mc.level != null ? mc.level.getGameTime() : 0L;
        if (tick == skillsRefreshTick && cachedListHeight == h) {
            return;
        }

        skills.clear();
        if (mc.player != null) {
            skills.addAll(ClientSkillLoadouts.collectAvailableSkills(mc.player));
        }
        if (selectedSkill != null && !skills.contains(selectedSkill)) {
            selectedSkill = null;
        }

        int listH = h;
        maxScroll = Math.max(0, skills.size() * ENTRY_H - listH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        skillsRefreshTick = tick;
        cachedListHeight = h;
    }

    @Nullable
    private PlayerModificationData data() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refresh();

        PlayerModificationData data = data();
        renderSkillList(g, mouseX, mouseY, data);

        int rightX = x + LEFT_W + GAP;
        int rightW = w - LEFT_W - GAP;
        renderLoadoutSlots(g, rightX, y, rightW, mouseX, mouseY, data);

        if (clearSlot0 != null) {
            clearSlot0.visible = true;
            clearSlot0.active = data != null && data.getSkillLoadout(0) != null;
        }
        if (clearSlot1 != null) {
            clearSlot1.visible = true;
            clearSlot1.active = data != null && data.getSkillLoadout(1) != null;
        }
    }

    private void renderSkillList(GuiGraphics g, int mouseX, int mouseY, @Nullable PlayerModificationData data) {
        int listX = x;
        int listY = y;
        int listW = LEFT_W;
        int listH = h;
        ArsenalScreenStyle.drawInset(g, listX, listY, listW, listH);

        if (skills.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, listX, listY, listW, listH,
                    Component.translatable("gui.arsenalgraft.no_skills").getString(),
                    Component.translatable("gui.arsenalgraft.no_skills_hint").getString());
            return;
        }

        g.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int ry = listY + 2 - scroll;
        for (ResourceLocation skill : skills) {
            if (ry + ENTRY_H >= listY && ry < listY + listH) {
                boolean selected = skill.equals(selectedSkill);
                boolean hovered = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ENTRY_H;
                int statusColor = isBound(data, skill) ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM;
                ArsenalScreenStyle.drawListRow(g, listX + 1, ry, listW - 2, ENTRY_H - 1,
                        selected, hovered, statusColor);
                boolean hasIcon = com.arsenalgraft.client.gui.SkillIcons.draw(
                        g, skill, listX + 2, ry + (ENTRY_H - ModificationIcons.COMPACT) / 2,
                        ModificationIcons.COMPACT);
                int textX = hasIcon ? listX + 12 : listX + 7;
                g.drawString(font, ClientTextUtil.trimToWidth(font,
                                ClientSkillLoadouts.displayName(skill), listW - (textX - listX) - 6),
                        textX, ry + 3, ArsenalScreenStyle.TEXT, false);
            }
            ry += ENTRY_H;
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int barH = (int) ((float) listH / (listH + maxScroll) * listH);
            int barY = listY + (int) ((float) scroll / maxScroll * (listH - barH));
            g.fill(listX + listW - 3, barY, listX + listW - 1, barY + barH, ArsenalScreenStyle.ACCENT_DIM);
        }
    }

    private void renderLoadoutSlots(GuiGraphics g, int sx, int sy, int sw, int mouseX, int mouseY,
                                    @Nullable PlayerModificationData data) {
        g.drawString(font, Component.translatable("gui.arsenalgraft.loadout_slots"), sx, sy,
                ArsenalScreenStyle.ACCENT, false);
        String selected = selectedSkill != null ? ClientSkillLoadouts.displayName(selectedSkill) : "-";
        g.drawString(font, Component.translatable("gui.arsenalgraft.selected_skill", ClientTextUtil.trimToWidth(font, selected, sw - 60)),
                sx, sy + 12, ArsenalScreenStyle.TEXT_DIM, false);

        for (int slot = 0; slot < PlayerModificationData.SKILL_LOADOUT_SIZE; slot++) {
            int slotY = slotY(slot);
            boolean hovered = isSlotHit(mouseX, mouseY, slot);
            ResourceLocation bound = data != null ? data.getSkillLoadout(slot) : null;
            boolean valid = bound != null && skills.contains(bound);
            boolean selectedTarget = selectedSkill != null && selectedSkill.equals(bound);

            ArsenalScreenStyle.drawCard(g, sx, slotY, sw, SLOT_H, selectedTarget || hovered);
            int color = valid ? ArsenalScreenStyle.OK : bound != null ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_FAINT;
            g.drawString(font, Component.translatable("gui.arsenalgraft.skill_slot", slot + 1),
                    sx + 6, slotY + 5, color, false);

            if (bound != null && com.arsenalgraft.client.gui.SkillIcons.draw(g, bound, sx + 5, slotY + 10, 16)) {
                g.drawString(font, ClientTextUtil.trimToWidth(font, ClientSkillLoadouts.displayName(bound), sw - 28),
                        sx + 24, slotY + 18,
                        valid ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.DANGER, false);
            } else {
                Component skillText = bound != null
                        ? Component.literal(ClientTextUtil.trimToWidth(font, ClientSkillLoadouts.displayName(bound), sw - 12))
                        : Component.translatable("gui.arsenalgraft.unbound");
                g.drawString(font, skillText, sx + 6, slotY + 18,
                        bound == null ? ArsenalScreenStyle.TEXT_FAINT : valid ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.DANGER,
                        false);
            }
        }
    }

    private boolean isBound(@Nullable PlayerModificationData data, ResourceLocation skill) {
        if (data == null) {
            return false;
        }
        for (int slot = 0; slot < PlayerModificationData.SKILL_LOADOUT_SIZE; slot++) {
            if (skill.equals(data.getSkillLoadout(slot))) {
                return true;
            }
        }
        return false;
    }

    private int slotY(int slot) {
        return y + 30 + slot * (SLOT_H + SLOT_GAP);
    }

    private boolean isSlotHit(double mouseX, double mouseY, int slot) {
        int sx = x + LEFT_W + GAP;
        int sw = w - LEFT_W - GAP;
        int sy = slotY(slot);
        return mouseX >= sx && mouseX < sx + sw && mouseY >= sy && mouseY < sy + SLOT_H;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        refresh();

        int listX = x;
        int listY = y;
        int listW = LEFT_W;
        int listH = h;
        if (button == 0 && mouseX >= listX && mouseX < listX + listW
                && mouseY >= listY && mouseY < listY + listH) {
            int idx = (int) ((mouseY - listY - 2 + scroll) / ENTRY_H);
            if (idx >= 0 && idx < skills.size()) {
                selectedSkill = skills.get(idx);
                return true;
            }
        }

        for (int slot = 0; slot < PlayerModificationData.SKILL_LOADOUT_SIZE; slot++) {
            if (isSlotHit(mouseX, mouseY, slot)) {
                if (button == 1) {
                    clearSlot(slot);
                    return true;
                }
                if (button == 0 && selectedSkill != null && skills.contains(selectedSkill)) {
                    PacketDistributor.sendToServer(new SkillLoadoutPacket(slot, selectedSkill));
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listX = x;
        int listY = y;
        int listW = LEFT_W;
        int listH = h;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (scrollY * 12)));
            return true;
        }
        return false;
    }

    private void clearSlot(int slot) {
        PacketDistributor.sendToServer(new SkillLoadoutPacket(slot, null));
    }

}
