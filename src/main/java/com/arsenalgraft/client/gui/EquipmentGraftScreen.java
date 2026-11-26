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

/** 展示装备载体、磨损及完整报价的装备改造界面。 */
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
                    Component.translatable(EquipmentGraft.routeNameKey(value)), button -> { route = value; repair = false; })));
        }
        pay = addRenderableWidget(ArsenalButton.of(leftPos + 10, topPos + 204, 164, 18,
                Component.translatable("gui.arsenalgraft.equip.confirm_graft"), button -> {
                    var quote = quote();
                    if (quote != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, EquipmentGraftMenu.buttonId(quote));
                }, ArsenalScreenStyle.OK));
        addRenderableWidget(ArsenalButton.of(leftPos + 180, topPos + 204, 100, 18,
                Component.translatable("gui.arsenalgraft.equip.switch_repair"), button -> {
                    repair = !repair;
                    button.setMessage(Component.translatable(repair
                            ? "gui.arsenalgraft.equip.switch_upgrade"
                            : "gui.arsenalgraft.equip.switch_repair"));
                }));
        addRenderableWidget(ArsenalButton.of(leftPos + 286, topPos + 204, 64, 18,
                Component.translatable("gui.arsenalgraft.equip.close_take"), button -> onClose()));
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
        g.drawString(font, Component.translatable("gui.arsenalgraft.equip.subtitle"), 10, 25, ArsenalScreenStyle.TEXT_DIM, false);
        var stack = menu.equipment();
        var imprint = EquipmentGraft.read(stack);
        if (imprint != null) route = imprint.route();
        var quote = quote();
        String name = stack.isEmpty()
                ? Component.translatable("gui.arsenalgraft.equip.placeholder").getString()
                : stack.getHoverName().getString();
        g.drawString(font, font.plainSubstrByWidth(name, 290), 48, 46, ArsenalScreenStyle.TEXT, false);
        String state = imprint == null
                ? Component.translatable("gui.arsenalgraft.equip.choose_route").getString()
                : Component.translatable("gui.arsenalgraft.equip.route_level",
                        Component.translatable(EquipmentGraft.routeNameKey(route)), imprint.level()).getString();
        if (stack.isDamageableItem()) {
            state += Component.translatable("gui.arsenalgraft.equip.durability_suffix",
                    stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).getString();
        }
        g.drawString(font, state, 48, 60, ArsenalScreenStyle.TEXT_DIM, false);
        for (var value : RiftRitualRoute.values()) {
            Button button = routes.get(value.ordinal());
            button.active = imprint == null;
            Component label = Component.translatable(EquipmentGraft.routeNameKey(value));
            button.setMessage(value == route ? Component.literal("* ").append(label) : label);
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.equip.inventory"), 184, 100, ArsenalScreenStyle.TEXT_DIM, false);
        pay.active = quote != null;
        pay.setMessage(Component.translatable(repair
                ? "gui.arsenalgraft.equip.confirm_repair"
                : "gui.arsenalgraft.equip.confirm_graft"));
        if (quote == null) {
            Component hint = Component.translatable(stack.isEmpty()
                    ? "gui.arsenalgraft.equip.hint_insert"
                    : repair ? "gui.arsenalgraft.equip.hint_no_repair" : "gui.arsenalgraft.equip.hint_maxed");
            g.drawString(font, hint, 10, 116, ArsenalScreenStyle.TEXT_DIM, false);
        } else {
            Component header = repair
                    ? Component.translatable("gui.arsenalgraft.equip.repair_header")
                    : Component.translatable("gui.arsenalgraft.equip.upgrade_header", quote.level(), quote.level() + 1);
            g.drawString(font, header, 10, 100, ArsenalScreenStyle.ACCENT, false);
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
            Component detail = Component.translatable(repair
                    ? "gui.arsenalgraft.equip.detail_repair"
                    : "gui.arsenalgraft.equip.detail_upgrade");
            int lineY = 169;
            for (var line : font.split(detail, 164)) {
                g.drawString(font, line, 10, lineY, ArsenalScreenStyle.TEXT_DIM, false);
                lineY += 10;
            }
        }
        Component feedback = switch (menu.status()) {
            case 1 -> Component.translatable("gui.arsenalgraft.equip.status_done");
            case 2 -> Component.translatable("gui.arsenalgraft.equip.status_insufficient");
            case 3 -> Component.translatable("gui.arsenalgraft.equip.status_changed");
            default -> quote != null && !repair ? EquipmentGraft.benefitsComponent(stack, quote.route(), quote.level())
                    : Component.translatable("gui.arsenalgraft.equip.status_default");
        };
        g.drawString(font, font.plainSubstrByWidth(feedback.getString(), 340), 10, 191,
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
