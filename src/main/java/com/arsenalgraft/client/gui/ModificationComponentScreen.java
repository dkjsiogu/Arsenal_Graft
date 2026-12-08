package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.menu.ModificationComponentMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 改造组件配置界面：承接通用容器、异体臂槽位配置与虚相法术通道视图。
 *
 * <p>当菜单为虚相组件时，背景绘制、悬停提示与左键交互统一委派给 {@link VoidAspectConfigView}。</p>
 */
public class ModificationComponentScreen extends AbstractContainerScreen<ModificationComponentMenu> {

    private static final int PANEL_W = 336;
    private static final int LEFT_PANE_W = 176;
    private static final int SIDE_X = 188;
    private static final int SIDE_W = 140;
    private static final int RULE_ROW_H = 12;
    private static final int PLAYER_AREA_H = 86;
    private static final int RULE_ROW_START_Y = 104;

    private static final int COMPONENT_SLOT_BG = 0xFF10191D;
    private static final int PLAYER_SLOT_BG = 0xFF0F1519;
    private static final int EMPTY_SLOT_DOT = 0x503A474E;
    private static final int RULE_ROW_HOVER_BG = 0x6632492F;
    private static final int RULE_ROW_BG = 0x38111A1F;
    private static final int BADGE_BG = 0xD00E1316;
    private static final int CONSUMABLE_COLOR = 0xFFC7B37A;

    private final VoidAspectConfigView voidAspectView;

    public ModificationComponentScreen(ModificationComponentMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.voidAspectView = new VoidAspectConfigView(menu);
        this.imageWidth = isVoidAspectMenu(menu) ? VoidAspectConfigView.PANEL_W : PANEL_W;
        this.imageHeight = menu.playerInventoryTop() + PLAYER_AREA_H;
        this.titleLabelX = 8;
        this.titleLabelY = 7;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = menu.playerInventoryTop() - 12;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        super.renderSlot(graphics, slot);
        int slotIndex = menu.slots.indexOf(slot);
        if (slotIndex >= 0 && slotIndex < menu.componentSlots()) {
            boolean hovered = slot == hoveredSlot;
            if (isVoidAspectConfig()) {
                voidAspectView.renderSlotBorder(graphics, slot, hovered);
            } else {
                int border = hovered ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE_SOFT;
                ArsenalScreenStyle.border1px(graphics, slot.x - 1, slot.y - 1, 18, 18, border);
                renderSlotBadge(graphics, slot, slotIndex, hovered);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        if (isVoidAspectConfig()) {
            voidAspectView.renderBackground(graphics, font, new ScreenRectangle(leftPos, topPos, imageWidth, imageHeight),
                    width, height, mouseX, mouseY);
            return;
        }
        graphics.fill(0, 0, width, height, 0xE8000000);
        ArsenalScreenStyle.drawPanel(graphics, leftPos, topPos, imageWidth, imageHeight);
        drawHeaderBand(graphics);
        drawWorkAreas(graphics);
        drawSlotCells(graphics);
        drawRuleRows(graphics, focusedComponentIndex(mouseX, mouseY));
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (isVoidAspectConfig()) {
            voidAspectView.renderLabels(graphics, font, title, titleLabelX, titleLabelY,
                    inventoryLabelX, inventoryLabelY, imageWidth);
            return;
        }
        String slotCount = Component.translatable("gui.arsenalgraft.config_slot_count", menu.componentSlots()).getString();
        int countW = font.width(slotCount);
        drawTrimmed(graphics, title, titleLabelX, titleLabelY, imageWidth - countW - 24, ArsenalScreenStyle.TEXT);
        graphics.drawString(font, slotCount, imageWidth - countW - 8, titleLabelY,
                ArsenalScreenStyle.TEXT_DIM, false);

        graphics.drawString(font, Component.translatable("gui.arsenalgraft.config_loadout"),
                8, 22, ArsenalScreenStyle.ACCENT, false);
        graphics.drawString(font, Component.translatable("gui.arsenalgraft.config_inventory"),
                inventoryLabelX, inventoryLabelY, ArsenalScreenStyle.TEXT_DIM, false);

        drawSideLabels(graphics, focusedComponentIndex(mouseX, mouseY));
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (isVoidAspectConfig() && voidAspectView.renderTooltip(graphics, font, leftPos, topPos, mouseX, mouseY)) {
            return;
        }
        int hoveredIndex = hoveredSlot != null ? menu.slots.indexOf(hoveredSlot) : -1;
        if (hoveredIndex >= 0 && hoveredIndex < menu.componentSlots()) {
            List<Component> lines = new ArrayList<>();
            ItemStack stack = hoveredSlot.getItem();
            if (!stack.isEmpty()) {
                lines.addAll(getTooltipFromContainerItem(stack));
                lines.add(Component.empty());
            } else {
                lines.add(Component.translatable("gui.arsenalgraft.empty_slot").withStyle(ChatFormatting.GRAY));
            }

            ModificationComponentMenu.SlotInfo info = menu.componentSlotInfo().get(hoveredIndex);
            lines.add(Component.translatable("gui.arsenalgraft.slot_config", hoveredIndex + 1)
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("gui.arsenalgraft.accepts",
                    Component.translatable(info.filter().getTranslationKey())).withStyle(ChatFormatting.DARK_AQUA));
            if (info.gripType() != null) {
                lines.add(Component.translatable("gui.arsenalgraft.grip",
                        Component.translatable(info.gripType().getTranslationKey())).withStyle(ChatFormatting.GRAY));
            }
            graphics.renderTooltip(font, lines, java.util.Optional.empty(), mouseX, mouseY);
            return;
        }
        super.renderTooltip(graphics, mouseX, mouseY);
    }

    private void drawHeaderBand(GuiGraphics graphics) {
        graphics.fill(leftPos + 1, topPos + 17, leftPos + imageWidth - 1, topPos + 18, ArsenalScreenStyle.LINE);
        graphics.fill(leftPos + SIDE_X - 8, topPos + 18, leftPos + SIDE_X - 7,
                topPos + imageHeight - 8, ArsenalScreenStyle.LINE);
        graphics.fill(leftPos + 6, topPos + menu.playerInventoryTop() - 15,
                leftPos + LEFT_PANE_W - 6, topPos + menu.playerInventoryTop() - 14, ArsenalScreenStyle.LINE);
    }

    private void drawWorkAreas(GuiGraphics graphics) {
        int componentAreaH = menu.componentRows() * 18 + 20;
        ArsenalScreenStyle.drawInset(graphics, leftPos + 6, topPos + 26, LEFT_PANE_W - 12, componentAreaH);
        ArsenalScreenStyle.drawInset(graphics, leftPos + 6, topPos + menu.playerInventoryTop() - 8,
                LEFT_PANE_W - 12, 82);
        ArsenalScreenStyle.drawInset(graphics, leftPos + SIDE_X, topPos + 22, SIDE_W, 62);
        ArsenalScreenStyle.drawInset(graphics, leftPos + SIDE_X, topPos + 90,
                SIDE_W, imageHeight - 98);
    }

    private void drawSlotCells(GuiGraphics graphics) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            boolean component = i < menu.componentSlots();
            int gx = leftPos + slot.x - 1;
            int gy = topPos + slot.y - 1;
            int bg = component ? COMPONENT_SLOT_BG : PLAYER_SLOT_BG;
            int border = component ? colorFor(menu.componentSlotInfo().get(i)) : ArsenalScreenStyle.LINE;
            graphics.fill(gx, gy, gx + 18, gy + 18, bg);
            ArsenalScreenStyle.border1px(graphics, gx, gy, 18, 18, border);
            if (component && slot.getItem().isEmpty()) {
                graphics.fill(gx + 7, gy + 7, gx + 11, gy + 11, EMPTY_SLOT_DOT);
            }
        }
    }

    private void drawRuleRows(GuiGraphics graphics, int hoveredIndex) {
        int maxRows = visibleRuleRows();
        for (int i = 0; i < Math.min(menu.componentSlots(), maxRows); i++) {
            ModificationComponentMenu.SlotInfo info = menu.componentSlotInfo().get(i);
            int y = topPos + ruleRowY(i);
            int rowBg = i == hoveredIndex ? RULE_ROW_HOVER_BG : RULE_ROW_BG;
            graphics.fill(leftPos + SIDE_X + 6, y, leftPos + SIDE_X + SIDE_W - 6, y + RULE_ROW_H - 1, rowBg);
            graphics.fill(leftPos + SIDE_X + 6, y, leftPos + SIDE_X + 9, y + RULE_ROW_H - 1, colorFor(info));
            ArsenalScreenStyle.hLine(graphics, leftPos + SIDE_X + 9, y + RULE_ROW_H - 1,
                    SIDE_W - 15, ArsenalScreenStyle.LINE);
        }
    }

    private void drawSideLabels(GuiGraphics graphics, int focusedIndex) {
        drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.config_slot_detail"),
                SIDE_X + 8, 27, SIDE_W - 16, ArsenalScreenStyle.ACCENT);
        drawTrimmed(graphics, Component.translatable(componentKindKey()),
                SIDE_X + 8, 38, SIDE_W - 16, ArsenalScreenStyle.TEXT_FAINT);

        if (focusedIndex >= 0 && focusedIndex < menu.componentSlots()) {
            ModificationComponentMenu.SlotInfo info = menu.componentSlotInfo().get(focusedIndex);
            drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.slot_config", slotNumber(focusedIndex)),
                    SIDE_X + 8, 51, SIDE_W - 16, ArsenalScreenStyle.TEXT);
            drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.accepts",
                            Component.translatable(info.filter().getTranslationKey())),
                    SIDE_X + 8, 62, SIDE_W - 16, ArsenalScreenStyle.TEXT_DIM);
            Component grip = info.gripType() == null
                    ? Component.translatable("gui.arsenalgraft.generic_container")
                    : Component.translatable(info.gripType().getTranslationKey());
            drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.grip", grip),
                    SIDE_X + 8, 73, SIDE_W - 16, capabilityColor(info));
        } else {
            drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.config_hover_slot"),
                    SIDE_X + 8, 55, SIDE_W - 16, ArsenalScreenStyle.TEXT_FAINT);
            drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.config_drag_item"),
                    SIDE_X + 8, 67, SIDE_W - 16, ArsenalScreenStyle.TEXT_FAINT);
        }

        drawTrimmed(graphics, Component.translatable("gui.arsenalgraft.config_rules"),
                SIDE_X + 8, 94, SIDE_W - 16, ArsenalScreenStyle.ACCENT);

        int maxRows = visibleRuleRows();
        for (int i = 0; i < Math.min(menu.componentSlots(), maxRows); i++) {
            ModificationComponentMenu.SlotInfo info = menu.componentSlotInfo().get(i);
            int y = ruleRowY(i) + 2;
            int color = i == focusedIndex ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM;
            graphics.drawString(font, slotNumber(i), SIDE_X + 12, y, ArsenalScreenStyle.TEXT_FAINT, false);
            drawTrimmed(graphics, Component.translatable(info.labelKey()), SIDE_X + 34, y,
                    SIDE_W - 42, color);
        }
        if (menu.componentSlots() > maxRows) {
            graphics.drawString(font, "...", SIDE_X + 12, ruleRowY(maxRows) + 3,
                    ArsenalScreenStyle.TEXT_FAINT, false);
        }
    }

    private void renderSlotBadge(GuiGraphics graphics, Slot slot, int slotIndex, boolean hovered) {
        ModificationComponentMenu.SlotInfo info = menu.componentSlotInfo().get(slotIndex);
        String label = shortLabel(info);
        int tx = slot.x + 13;
        int ty = slot.y - 3;
        int color = hovered ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.ACCENT;
        graphics.fill(tx - 1, ty - 1, tx + 7, ty + 8, BADGE_BG);
        graphics.drawString(font, label, tx, ty, color, false);
    }

    private int hoveredComponentIndex(int mouseX, int mouseY) {
        for (int i = 0; i < menu.componentSlots(); i++) {
            Slot slot = menu.slots.get(i);
            int gx = leftPos + slot.x - 1;
            int gy = topPos + slot.y - 1;
            if (mouseX >= gx && mouseX < gx + 18 && mouseY >= gy && mouseY < gy + 18) {
                return i;
            }
        }
        return -1;
    }

    private int hoveredRuleIndex(int mouseX, int mouseY) {
        int maxRows = Math.min(menu.componentSlots(), visibleRuleRows());
        int x0 = leftPos + SIDE_X + 6;
        int x1 = leftPos + SIDE_X + SIDE_W - 6;
        if (mouseX < x0 || mouseX >= x1) {
            return -1;
        }
        for (int i = 0; i < maxRows; i++) {
            int y = topPos + ruleRowY(i);
            if (mouseY >= y && mouseY < y + RULE_ROW_H) {
                return i;
            }
        }
        return -1;
    }

    private int focusedComponentIndex(int mouseX, int mouseY) {
        int slotIndex = hoveredComponentIndex(mouseX, mouseY);
        return slotIndex >= 0 ? slotIndex : hoveredRuleIndex(mouseX, mouseY);
    }

    private int visibleRuleRows() {
        return Math.max(1, (imageHeight - RULE_ROW_START_Y - 12) / RULE_ROW_H);
    }

    private int ruleRowY(int row) {
        return RULE_ROW_START_Y + row * RULE_ROW_H;
    }

    private String componentKindKey() {
        if (ModificationComponentMenu.COMPONENT_HETEROGRAFT.equals(menu.componentType())) {
            return "gui.arsenalgraft.configure_arms_short";
        }
        if (isVoidAspectConfig()) {
            return "gui.arsenalgraft.configure_void_aspect_short";
        }
        boolean spellBookOnly = menu.componentSlotInfo().stream()
                .allMatch(info -> info.filter() == SlotFilter.SPELL_BOOK);
        return spellBookOnly
                ? "gui.arsenalgraft.configure_void_aspect_short"
                : "gui.arsenalgraft.configure_inventory_short";
    }

    private static boolean isVoidAspectMenu(ModificationComponentMenu menu) {
        return ModificationComponentMenu.COMPONENT_VOID_ASPECT.equals(menu.componentType());
    }

    private boolean isVoidAspectConfig() {
        return isVoidAspectMenu(menu);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (isVoidAspectConfig() && button == 0
                && voidAspectView.handleLeftClick(leftPos, topPos, (int) mouseX, (int) mouseY,
                        hoveredComponentIndex((int) mouseX, (int) mouseY) >= 0)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private int colorFor(ModificationComponentMenu.SlotInfo info) {
        GripType grip = info.gripType();
        if (grip != null) {
            if (grip.canAttack()) {
                return ArsenalScreenStyle.DANGER;
            }
            if (grip.canCast()) {
                return ArsenalScreenStyle.ACCENT;
            }
            if (grip.triggersPassive()) {
                return ArsenalScreenStyle.OK;
            }
        }
        SlotFilter filter = info.filter();
        return switch (filter) {
            case WEAPON -> ArsenalScreenStyle.DANGER;
            case ARMOR -> ArsenalScreenStyle.OK;
            case TOOL -> ArsenalScreenStyle.ACCENT;
            case CONSUMABLE -> CONSUMABLE_COLOR;
            case SPELL_BOOK -> ArsenalScreenStyle.ACCENT;
            case STACKABLE -> ArsenalScreenStyle.TEXT_DIM;
            default -> ArsenalScreenStyle.ACCENT_DIM;
        };
    }

    private int capabilityColor(ModificationComponentMenu.SlotInfo info) {
        GripType grip = info.gripType();
        if (grip == null) {
            return ArsenalScreenStyle.TEXT_DIM;
        }
        if (grip.canAttack()) {
            return ArsenalScreenStyle.DANGER;
        }
        if (grip.canCast()) {
            return ArsenalScreenStyle.ACCENT;
        }
        if (grip.triggersPassive()) {
            return ArsenalScreenStyle.OK;
        }
        return ArsenalScreenStyle.TEXT_DIM;
    }

    private static String shortLabel(ModificationComponentMenu.SlotInfo info) {
        if (info.gripType() == null) {
            return switch (info.filter()) {
                case WEAPON -> "W";
                case ARMOR -> "A";
                case TOOL -> "T";
                case CONSUMABLE -> "C";
                case SPELL_BOOK -> "B";
                case STACKABLE -> "S";
                default -> "*";
            };
        }
        return switch (info.gripType()) {
            case WEAPON_ACTIVE -> "W";
            case PHANTOM_GRIP -> "P";
            case CASTING_FOCUS -> "F";
            case TOOL_GRIP -> "T";
            case SHIELD_GRIP -> "S";
            case HYBRID -> "H";
        };
    }

    private static String slotNumber(int index) {
        int number = index + 1;
        return number < 10 ? "0" + number : Integer.toString(number);
    }

    private void drawTrimmed(GuiGraphics graphics, Component component, int x, int y, int maxWidth, int color) {
        graphics.drawString(font, ClientTextUtil.trimToWidth(font, component.getString(), maxWidth), x, y, color, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
