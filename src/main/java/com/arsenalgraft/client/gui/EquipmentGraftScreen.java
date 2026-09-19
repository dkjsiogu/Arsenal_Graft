package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 展示真实载体、当前磨损及完整报价的装备工坊。 */
public final class EquipmentGraftScreen extends AbstractContainerScreen<EquipmentGraftMenu> {
    private RiftRitualRoute route = RiftRitualRoute.MECHANICAL;
    private boolean repair;
    private Button pay;
    private final List<Button> routes = new ArrayList<>();

    public EquipmentGraftScreen(EquipmentGraftMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 360; imageHeight = 230;
    }

    @Override
    protected void init() {
        super.init();
        routes.clear();
        for (var value : RiftRitualRoute.values()) {
            routes.add(addRenderableWidget(ArsenalButton.of(leftPos + 10 + value.ordinal() * 114, topPos + 76, 110, 18,
                    Component.literal(EquipmentGraft.routeName(value)), button -> { route = value; repair = false; })));
        }
        pay = addRenderableWidget(ArsenalButton.of(leftPos + 10, topPos + 204, 164, 18,
                Component.literal("确认付款改造"), button -> {
                    var quote = quote();
                    if (quote != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, EquipmentGraftMenu.buttonId(quote));
                }, ArsenalScreenStyle.OK));
        addRenderableWidget(ArsenalButton.of(leftPos + 180, topPos + 204, 100, 18,
                Component.literal("切换维修报价"), button -> {
                    repair = !repair;
                    button.setMessage(Component.literal(repair ? "切换升级报价" : "切换维修报价"));
                }));
        addRenderableWidget(ArsenalButton.of(leftPos + 286, topPos + 204, 64, 18,
                Component.literal("关闭并取回"), button -> onClose()));
    }

    private EquipmentGraft.Quote quote() { return EquipmentGraft.quote(menu.equipment(), route, repair); }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBg(g, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(0, 0, width, height, 0x80101418);
        ArsenalScreenStyle.drawPanel(g, leftPos, topPos, imageWidth, imageHeight);
        for (var slot : menu.slots) ArsenalScreenStyle.drawInset(g, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 10, 8, ArsenalScreenStyle.ACCENT, false);
        g.drawString(font, "从背包放入武器或防具；名称、附魔与原有内容保留。", 10, 25, ArsenalScreenStyle.TEXT_DIM, false);
        var stack = menu.equipment();
        var imprint = EquipmentGraft.read(stack);
        if (imprint != null) route = imprint.route();
        var quote = quote();
        String name = stack.isEmpty() ? "待改造装备" : stack.getHoverName().getString();
        g.drawString(font, font.plainSubstrByWidth(name, 290), 48, 46, ArsenalScreenStyle.TEXT, false);
        String state = imprint == null ? "选择嵌入路线" : EquipmentGraft.routeName(route) + "改造 Lv" + imprint.level();
        if (stack.isDamageableItem()) state += " · 耐久 " + (stack.getMaxDamage() - stack.getDamageValue()) + "/" + stack.getMaxDamage();
        g.drawString(font, state, 48, 60, ArsenalScreenStyle.TEXT_DIM, false);
        for (var value : RiftRitualRoute.values()) {
            Button button = routes.get(value.ordinal());
            button.active = imprint == null;
            button.setMessage(Component.literal((value == route ? "● " : "") + EquipmentGraft.routeName(value)));
        }
        g.drawString(font, "背包", 184, 100, ArsenalScreenStyle.TEXT_DIM, false);
        pay.active = quote != null;
        pay.setMessage(Component.literal(repair ? "确认付款维修" : "确认付款改造"));
        if (quote == null) {
            String hint = stack.isEmpty() ? "请放入一件装备" : repair ? "此件无需维修" : "此件已满级或不支持改造";
            g.drawString(font, hint, 10, 116, ArsenalScreenStyle.TEXT_DIM, false);
        } else {
            g.drawString(font, repair ? "恢复全部耐久" : "升至 Lv" + quote.level() + " · 耐久容量 ×" + (quote.level() + 1),
                    10, 100, ArsenalScreenStyle.ACCENT, false);
            int y = 116;
            boolean affordable = minecraft.player.isCreative();
            boolean materialsReady = true;
            for (var cost : quote.materials()) {
                long available = count(cost.itemId());
                materialsReady &= available >= cost.count();
                drawCost(g, ConquestStorageScreen.name(cost.itemId()), cost.count(), available, y);
                y += 16;
            }
            if (quote.chips() > 0) {
                long chips = 0;
                for (GraftTier tier : GraftTier.values()) if (tier.satisfies(quote.tier())) chips += count(BuiltInRegistries.ITEM.getKey(tier.item()));
                materialsReady &= chips >= quote.chips();
                drawCost(g, Component.translatable(quote.tier().translationKey()).getString(), quote.chips(), chips, y);
            }
            pay.active = affordable || materialsReady;
            String detail = repair ? "按实际磨损计价，消耗材料修复。" : "升级保留磨损比例；换装免费。";
            int lineY = 169;
            for (var line : font.split(Component.literal(detail), 164)) {
                g.drawString(font, line, 10, lineY, ArsenalScreenStyle.TEXT_DIM, false);
                lineY += 10;
            }
        }
        String feedback = switch (menu.status()) {
            case 1 -> "已完成，取回装备即可使用。";
            case 2 -> "材料不足，尚未扣费。";
            case 3 -> "装备或报价已变化，请重新选择。";
            default -> quote != null && !repair ? EquipmentGraft.benefits(stack, quote.route(), quote.level())
                    : "优先使用资源仓库，再补主背包。";
        };
        g.drawString(font, font.plainSubstrByWidth(feedback, 340), 10, 191,
                menu.status() > 1 ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM, false);
    }

    private void drawCost(GuiGraphics g, String name, long required, long available, int y) {
        g.drawString(font, font.plainSubstrByWidth(name, 78), 10, y, ArsenalScreenStyle.TEXT, false);
        String amount = String.format(Locale.ROOT, "%,d", required);
        g.drawString(font, amount, 172 - font.width(amount), y,
                available >= required ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
    }

    private long count(ResourceLocation item) {
        long count = ClientConquestState.count(item);
        for (var stack : minecraft.player.getInventory().items)
            if (MaterialPayment.fungible(stack) && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item)) count += stack.getCount();
        return count;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
