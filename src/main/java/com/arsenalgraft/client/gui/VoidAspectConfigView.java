package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.VoidAspectAccess;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.integration.spell.IronsSpellsCompat;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.network.SelectVoidAspectSpellPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 虚相法术通道配置子视图。
 *
 * <p>通道卡片与法术行的绘制和命中检测共用同一套几何坐标；左键点击优先选中法术行，
 * 其次切换通道，点在法术书物品槽本体上时仍交回容器界面处理拿放。</p>
 */
final class VoidAspectConfigView {
    static final int PANEL_W = 384;

    private static final int CHANNEL_X = 10;
    private static final int CHANNEL_Y = 26;
    private static final int CHANNEL_W = 176;
    private static final int CHANNEL_CARD_W = 40;
    private static final int CHANNEL_CARD_H = 54;
    private static final int SPELL_X = 196;
    private static final int SPELL_Y = 26;
    private static final int SPELL_W = 178;
    private static final int SPELL_H = 92;
    private static final int SPELL_ROW_W = SPELL_W - 16;
    private static final int SPELL_ROW_H = 12;
    private static final int MAX_VISIBLE_SPELL_ROWS = (SPELL_H - 24) / SPELL_ROW_H;
    private static final int PLAYER_SLOT_BG = 0xFF0F1519;

    private final ModificationComponentMenu menu;

    VoidAspectConfigView(ModificationComponentMenu menu) {
        this.menu = menu;
    }

    void renderBackground(GuiGraphics graphics, Font font, ScreenRectangle panel,
                          int screenWidth, int screenHeight, int mouseX, int mouseY) {
        int leftPos = panel.left();
        int topPos = panel.top();
        graphics.fill(0, 0, screenWidth, screenHeight, 0xF2000000);
        ArsenalScreenStyle.drawMagicPanel(graphics, leftPos, topPos, panel.width(), panel.height());
        ArsenalScreenStyle.drawMagicInset(graphics, leftPos + CHANNEL_X, topPos + CHANNEL_Y, CHANNEL_W, 94);
        ArsenalScreenStyle.drawMagicInset(graphics, leftPos + SPELL_X, topPos + SPELL_Y, SPELL_W, SPELL_H);
        ArsenalScreenStyle.drawMagicInset(graphics, leftPos + 8, topPos + menu.playerInventoryTop() - 8, 162, 82);
        drawSlotCells(graphics, leftPos, topPos);
        drawChannelCards(graphics, font, leftPos, topPos, mouseX, mouseY);
        drawSpellRows(graphics, font, leftPos, topPos, mouseX, mouseY);
    }

    void renderLabels(GuiGraphics graphics, Font font, Component title, int titleLabelX, int titleLabelY,
                      int inventoryLabelX, int inventoryLabelY, int imageWidth) {
        graphics.drawString(font, ClientTextUtil.trimToWidth(font, title.getString(), imageWidth - 16),
                titleLabelX, titleLabelY, ArsenalScreenStyle.MAGIC_TEXT, false);
        graphics.drawString(font, Component.translatable("gui.arsenalgraft.void_config_spells"),
                SPELL_X + 8, SPELL_Y + 6, ArsenalScreenStyle.MAGIC_ACCENT, false);
        graphics.drawString(font, Component.translatable("gui.arsenalgraft.config_inventory"),
                inventoryLabelX, inventoryLabelY, ArsenalScreenStyle.MAGIC_DIM, false);
    }

    void renderSlotBorder(GuiGraphics graphics, Slot slot, boolean hovered) {
        int border = hovered ? ArsenalScreenStyle.MAGIC_ACCENT : ArsenalScreenStyle.MAGIC_LINE_SOFT;
        ArsenalScreenStyle.border1px(graphics, slot.x - 1, slot.y - 1, 18, 18, border);
    }

    boolean renderTooltip(GuiGraphics graphics, Font font, int leftPos, int topPos, int mouseX, int mouseY) {
        int bookSlot = selectedBookSlot(voidAspectInstance());
        int row = hoveredSpellRow(leftPos, topPos, mouseX, mouseY);
        if (row < 0 || !isBookSlot(bookSlot)) {
            return false;
        }
        List<IronsSpellsCompat.SpellEntry> spells = activeSpells(bookSlot);
        if (row >= spells.size()) {
            return false;
        }
        IronsSpellsCompat.SpellEntry spell = spells.get(row);
        graphics.renderTooltip(font, List.of(
                Component.literal(readableSpellName(spell.spellId())).withStyle(ChatFormatting.AQUA),
                Component.literal(spell.spellId().toString()).withStyle(ChatFormatting.DARK_GRAY)
        ), Optional.empty(), mouseX, mouseY);
        return true;
    }

    boolean handleLeftClick(int leftPos, int topPos, int mouseX, int mouseY, boolean onComponentSlot) {
        int selectedSlot = selectedBookSlot(voidAspectInstance());
        int spellRow = hoveredSpellRow(leftPos, topPos, mouseX, mouseY);
        if (spellRow >= 0 && isBookSlot(selectedSlot) && spellRow < activeSpells(selectedSlot).size()) {
            PacketDistributor.sendToServer(new SelectVoidAspectSpellPacket(selectedSlot, spellRow));
            return true;
        }
        int channel = hoveredChannelCard(leftPos, topPos, mouseX, mouseY);
        if (channel >= 0) {
            PacketDistributor.sendToServer(new SelectVoidAspectSpellPacket(channel, -1));
            return !onComponentSlot;
        }
        return false;
    }

    private int hoveredChannelCard(int leftPos, int topPos, int mouseX, int mouseY) {
        for (int i = 0; i < menu.componentSlots(); i++) {
            if (channelCardBounds(menu.slots.get(i), leftPos, topPos).containsPoint(mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }

    private static int hoveredSpellRow(int leftPos, int topPos, int mouseX, int mouseY) {
        int row = spellRows(leftPos, topPos).rowAt(mouseX, mouseY);
        return row < MAX_VISIBLE_SPELL_ROWS ? row : -1;
    }

    private static int selectedBookSlot(@Nullable VoidAspectAccess.Instance instance) {
        return instance == null ? -1 : VoidAspectAccess.selectedBookSlot(instance);
    }

    private void drawSlotCells(GuiGraphics graphics, int leftPos, int topPos) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            boolean component = i < menu.componentSlots();
            int gx = leftPos + slot.x - 1;
            int gy = topPos + slot.y - 1;
            int bg = component ? 0xFF1A1230 : PLAYER_SLOT_BG;
            int border = component ? ArsenalScreenStyle.MAGIC_LINE_SOFT : ArsenalScreenStyle.LINE;
            graphics.fill(gx, gy, gx + 18, gy + 18, bg);
            ArsenalScreenStyle.border1px(graphics, gx, gy, 18, 18, border);
            if (component && slot.getItem().isEmpty()) {
                graphics.fill(gx + 7, gy + 7, gx + 11, gy + 11, 0x706F5A8A);
            }
        }
    }

    private void drawChannelCards(GuiGraphics graphics, Font font, int leftPos, int topPos, int mouseX, int mouseY) {
        int selectedSlot = selectedBookSlot(voidAspectInstance());
        for (int i = 0; i < menu.componentSlots(); i++) {
            Slot slot = menu.slots.get(i);
            ScreenRectangle card = channelCardBounds(slot, leftPos, topPos);
            int cardX = card.left();
            int cardY = card.top();
            boolean selected = selectedSlot == i;
            boolean hovered = card.containsPoint(mouseX, mouseY);
            int bg = selected ? 0x99302258 : hovered ? 0x66251B42 : 0x55150F25;
            graphics.fill(cardX, cardY, card.right(), card.bottom(), bg);
            ArsenalScreenStyle.border1px(graphics, cardX, cardY, card.width(), card.height(),
                    selected ? ArsenalScreenStyle.MAGIC_ACCENT : ArsenalScreenStyle.MAGIC_LINE);
            graphics.drawString(font, Component.translatable("gui.arsenalgraft.void_config_channel", i + 1),
                    cardX + 4, cardY + 4, selected ? ArsenalScreenStyle.MAGIC_TEXT : ArsenalScreenStyle.MAGIC_DIM, false);
            if (slot.getItem().isEmpty()) {
                graphics.drawString(font, Component.translatable("gui.arsenalgraft.void_config_empty_channel"),
                        cardX + 5, cardY + 36, ArsenalScreenStyle.TEXT_FAINT, false);
            } else {
                graphics.drawString(font, ClientTextUtil.trimToWidth(font, slot.getItem().getHoverName().getString(),
                                card.width() - 6),
                        cardX + 3, cardY + 36, ArsenalScreenStyle.MAGIC_RUNE, false);
            }
        }
    }

    private void drawSpellRows(GuiGraphics graphics, Font font, int leftPos, int topPos, int mouseX, int mouseY) {
        VoidAspectAccess.Instance instance = voidAspectInstance();
        int bookSlot = selectedBookSlot(instance);
        if (instance == null || !isBookSlot(bookSlot)) {
            graphics.drawString(font, Component.translatable("gui.arsenalgraft.void_config_no_book"),
                    leftPos + SPELL_X + 10, topPos + SPELL_Y + 28, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        List<IronsSpellsCompat.SpellEntry> spells = activeSpells(bookSlot);
        if (spells.isEmpty()) {
            graphics.drawString(font, Component.translatable("gui.arsenalgraft.void_config_no_spell"),
                    leftPos + SPELL_X + 10, topPos + SPELL_Y + 28, ArsenalScreenStyle.TEXT_FAINT, false);
            return;
        }
        int selectedSpell = instance.aspect().getSpellIndexForSlot(bookSlot);
        SpellRows rows = spellRows(leftPos, topPos);
        int rowX = rows.x();
        int hoveredRow = rows.rowAt(mouseX, mouseY);
        int visibleRows = Math.min(spells.size(), MAX_VISIBLE_SPELL_ROWS);
        for (int i = 0; i < visibleRows; i++) {
            int y = rows.rowY(i);
            boolean selected = i == selectedSpell;
            boolean hovered = i == hoveredRow;
            int bg = selected ? 0x80302258 : hovered ? 0x50251B42 : 0x28150F25;
            graphics.fill(rowX, y, rowX + SPELL_ROW_W, y + SPELL_ROW_H - 1, bg);
            graphics.fill(rowX, y, rowX + 2, y + SPELL_ROW_H - 1,
                    selected ? ArsenalScreenStyle.MAGIC_RUNE : ArsenalScreenStyle.MAGIC_LINE_SOFT);
            IronsSpellsCompat.SpellEntry spell = spells.get(i);
            String name = readableSpellName(spell.spellId());
            graphics.drawString(font, ClientTextUtil.trimToWidth(font, name, SPELL_ROW_W - 18),
                    rowX + 6, y + 2, selected ? ArsenalScreenStyle.MAGIC_TEXT : ArsenalScreenStyle.MAGIC_DIM, false);
            graphics.drawString(font, Integer.toString(spell.level()), rowX + SPELL_ROW_W - 10, y + 2,
                    ArsenalScreenStyle.MAGIC_GOLD, false);
        }
    }

    private static ScreenRectangle channelCardBounds(Slot slot, int leftPos, int topPos) {
        return new ScreenRectangle(leftPos + slot.x - 10, topPos + slot.y - 22, CHANNEL_CARD_W, CHANNEL_CARD_H);
    }

    private static SpellRows spellRows(int leftPos, int topPos) {
        return new SpellRows(leftPos + SPELL_X + 8, topPos + SPELL_Y + 20);
    }

    private record SpellRows(int x, int y) {
        int rowY(int row) {
            return y + row * SPELL_ROW_H;
        }

        int rowAt(int mouseX, int mouseY) {
            if (mouseX < x || mouseX >= x + SPELL_ROW_W || mouseY < y) {
                return -1;
            }
            return (mouseY - y) / SPELL_ROW_H;
        }
    }

    private boolean isBookSlot(int bookSlot) {
        return bookSlot >= 0 && bookSlot < menu.componentSlots();
    }

    private List<IronsSpellsCompat.SpellEntry> activeSpells(int bookSlot) {
        return SpellBridge.getActiveSpells(menu.slots.get(bookSlot).getItem());
    }

    @Nullable
    private VoidAspectAccess.Instance voidAspectInstance() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        PlayerModificationData data = mc.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification modification = data.getModification(menu.modificationId());
        if (modification == null) {
            return null;
        }
        if (modification.getComponent(VoidAspectComponent.TYPE) instanceof VoidAspectComponent aspect
                && modification.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory) {
            return new VoidAspectAccess.Instance(modification, aspect, inventory);
        }
        return null;
    }

    private static String readableSpellName(ResourceLocation spellId) {
        String key = "spell." + spellId.getNamespace() + "." + spellId.getPath();
        String translated = Component.translatable(key).getString();
        if (!key.equals(translated)) {
            return translated;
        }
        String path = spellId.getPath().replace('_', ' ');
        if (path.isBlank()) {
            return spellId.toString();
        }
        return path.substring(0, 1).toUpperCase(Locale.ROOT) + path.substring(1);
    }
}
