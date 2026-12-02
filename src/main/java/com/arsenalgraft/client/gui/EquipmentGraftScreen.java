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
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 展示装备载体、磨损及完整报价的装备改造界面。 */
public final class EquipmentGraftScreen extends AbstractContainerScreen<EquipmentGraftMenu> {
    private RiftRitualRoute route = RiftRitualRoute.MECHANICAL;
    private boolean repair;
    private ArsenalButton pay;
    private final List<ArsenalButton> routes = new ArrayList<>();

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
        pay = addRenderableWidget(ArsenalButton.primary(leftPos + 10, topPos + 204, 164, 18,
                Component.translatable("gui.arsenalgraft.equip.confirm_graft"), button -> {
                    var quote = quote();
                    if (quote != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, EquipmentGraftMenu.buttonId(quote));
                }));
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
        ArsenalScreenStyle.drawCard(g, leftPos + 10, topPos + 40, 340, 32, false);
        ArsenalScreenStyle.drawInset(g, leftPos + 8, topPos + 98, 170, 92);
        ArsenalScreenStyle.drawInset(g, leftPos + 180, topPos + 98, 170, 92);
        for (var value : RiftRitualRoute.values()) {
            if (value == route) {
                int bx = leftPos + 12 + value.ordinal() * 114;
                g.fill(bx, topPos + 95, bx + 106, topPos + 97, routeColor(value));
            }
        }
        for (var slot : menu.slots) ArsenalScreenStyle.drawInset(g, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
    }

    private static int routeColor(RiftRitualRoute value) {
        return switch (value) {
            case FLESH -> 0xFFD06068;
            case MAGIC -> ArsenalScreenStyle.MAGIC_ACCENT;
            case MECHANICAL -> ArsenalScreenStyle.ACCENT;
        };
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        ArsenalScreenStyle.drawTitleBar(g, font, 0, 0, imageWidth, title);
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("gui.arsenalgraft.equip.subtitle").getString(), 340),
                10, 28, ArsenalScreenStyle.TEXT_DIM, false);
        var stack = menu.equipment();
        var imprint = EquipmentGraft.read(stack);
        if (imprint != null) route = imprint.route();
        var quote = quote();
        String name = stack.isEmpty()
                ? Component.translatable("gui.arsenalgraft.equip.placeholder").getString()
                : stack.getHoverName().getString();
        g.drawString(font, font.plainSubstrByWidth(name, 290), 48, 45,
                stack.isEmpty() ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.TEXT, false);
        String state = imprint == null
                ? Component.translatable("gui.arsenalgraft.equip.choose_route").getString()
                : Component.translatable("gui.arsenalgraft.equip.route_level",
                        Component.translatable(EquipmentGraft.routeNameKey(route)), imprint.level()).getString();
        if (stack.isDamageableItem()) {
            state += Component.translatable("gui.arsenalgraft.equip.durability_suffix",
                    stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).getString();
        }
        g.drawString(font, state, 48, 58, ArsenalScreenStyle.TEXT_DIM, false);
        for (var value : RiftRitualRoute.values()) {
            ArsenalButton button = routes.get(value.ordinal());
            button.active = imprint == null;
            button.setPrimary(value == route);
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.equip.inventory"), 184, 101, ArsenalScreenStyle.ACCENT, false);
        pay.active = quote != null;
        pay.setMessage(Component.translatable(repair
                ? "gui.arsenalgraft.equip.confirm_repair"
                : "gui.arsenalgraft.equip.confirm_graft"));
        if (quote == null) {
            Component hint = Component.translatable(stack.isEmpty()
                    ? "gui.arsenalgraft.equip.hint_insert"
                    : repair ? "gui.arsenalgraft.equip.hint_no_repair" : "gui.arsenalgraft.equip.hint_maxed");
            ArsenalScreenStyle.drawEmptyState(g, font, 8, 98, 170, 92, hint.getString(), "");
        } else {
            drawQuote(g, quote);
        }
        Component feedback = switch (menu.status()) {
            case 1 -> Component.translatable("gui.arsenalgraft.equip.status_done");
            case 2 -> Component.translatable("gui.arsenalgraft.equip.status_insufficient");
            case 3 -> Component.translatable("gui.arsenalgraft.equip.status_changed");
            default -> quote != null && !repair ? EquipmentGraft.benefitsComponent(stack, quote.route(), quote.level())
                    : Component.translatable("gui.arsenalgraft.equip.status_default");
        };
        g.drawString(font, font.plainSubstrByWidth(feedback.getString(), 340), 10, 193,
                menu.status() > 1 ? ArsenalScreenStyle.DANGER
                        : menu.status() == 1 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM, false);
    }

    private void drawQuote(GuiGraphics g, EquipmentGraft.Quote quote) {
        Component header = repair
                ? Component.translatable("gui.arsenalgraft.equip.repair_header")
                : Component.translatable("gui.arsenalgraft.equip.upgrade_header", quote.level(), quote.level() + 1);
        g.drawString(font, font.plainSubstrByWidth(header.getString(), 162), 12, 101, ArsenalScreenStyle.ACCENT, false);
        int y = 113;
        boolean materialsReady = true;
        for (var cost : quote.materials()) {
            long available = count(cost.itemId());
            materialsReady &= available >= cost.count();
            drawCost(g, cost.itemId(), ConquestStorageScreen.name(cost.itemId()), cost.count(), available, y);
            y += 17;
        }
        if (quote.chips() > 0) {
            long chips = 0;
            for (GraftTier tier : GraftTier.values()) if (tier.satisfies(quote.tier())) chips += count(BuiltInRegistries.ITEM.getKey(tier.item()));
            materialsReady &= chips >= quote.chips();
            drawCost(g, BuiltInRegistries.ITEM.getKey(quote.tier().item()),
                    Component.translatable(quote.tier().translationKey()).getString(), quote.chips(), chips, y);
            y += 17;
        }
        pay.active = minecraft.player.isCreative() || materialsReady;
        Component detail = Component.translatable(repair
                ? "gui.arsenalgraft.equip.detail_repair"
                : "gui.arsenalgraft.equip.detail_upgrade");
        for (var line : font.split(detail, 162)) {
            if (y + 10 > 189) break;
            g.drawString(font, line, 12, y + 2, ArsenalScreenStyle.TEXT_FAINT, false);
            y += 10;
        }
    }

    private void drawCost(GuiGraphics g, ResourceLocation item, String name, long required, long available, int y) {
        if (BuiltInRegistries.ITEM.containsKey(item)) {
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(item)), 12, y);
        }
        String amount = String.format(Locale.ROOT, "%,d", required);
        g.drawString(font, font.plainSubstrByWidth(name, 172 - font.width(amount) - 36), 31, y + 4, ArsenalScreenStyle.TEXT, false);
        g.drawString(font, amount, 173 - font.width(amount), y + 4,
                available >= required ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
    }

    private long count(ResourceLocation requirement) {
        long count = 0;
        for (ResourceLocation id : com.arsenalgraft.api.MaterialSubstitutes.accepted(requirement)) {
            count += ClientConquestState.count(id);
            if (minecraft.player != null) for (var stack : minecraft.player.getInventory().items) {
                if (MaterialPayment.fungible(stack) && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id)) count += stack.getCount();
            }
        }
        return count;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
