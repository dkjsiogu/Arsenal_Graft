package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.equipment.EquipmentAxiom;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import com.arsenalgraft.network.EquipmentAxiomPacket;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 展示装备载体、自由改道（Lv1+）、器官共鸣词条铭刻、磨损及完整报价的装备改造界面。 */
public final class EquipmentGraftScreen extends AbstractContainerScreen<EquipmentGraftMenu> {
    private RiftRitualRoute route = RiftRitualRoute.MECHANICAL;
    private boolean repair;
    private ArsenalButton pay;
    private final List<ArsenalButton> routes = new ArrayList<>();
    private final List<ArsenalButton> axiomButtons = new ArrayList<>();
    private java.util.UUID lastTooltipEquipId;
    private int lastTooltipRevision = -1;
    private int lastTooltipAuthMask = -1;
    private boolean lastTooltipActiveMaskValid;
    private int lastTooltipActiveMask = -1;

    public EquipmentGraftScreen(EquipmentGraftMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 360; imageHeight = 230;
    }

    @Override
    protected void init() {
        super.init();
        routes.clear();
        axiomButtons.clear();
        for (var value : RiftRitualRoute.values()) {
            routes.add(addRenderableWidget(ArsenalButton.of(leftPos + 10 + value.ordinal() * 114, topPos + 71, 110, 16,
                    Component.translatable(EquipmentGraft.routeNameKey(value)), button -> onRouteClicked(value))));
        }
        EquipmentAxiom[] allAxioms = EquipmentAxiom.values();
        for (int i = 0; i < allAxioms.length; i++) {
            EquipmentAxiom axiom = allAxioms[i];
            int bx = leftPos + 10 + i * 57;
            int bw = (i == allAxioms.length - 1) ? (leftPos + 350 - bx) : 54;
            ArsenalButton btn = ArsenalButton.of(bx, topPos + 90, bw, 16,
                    Component.translatable(axiom.shortKey()),
                    button -> onAxiomClicked(axiom), axiom.colorRgb());
            btn.setTooltip(Tooltip.create(Component.translatable(axiom.translationKey())
                    .append("\n").append(Component.translatable(axiom.descKey()))));
            axiomButtons.add(addRenderableWidget(btn));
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

    private void onRouteClicked(RiftRitualRoute target) {
        ItemStack stack = menu.equipment();
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(stack);
        if (imprint == null) {
            route = target;
            repair = false;
            return;
        }
        if (imprint.route() != target && canReforgeRoute()) {
            PacketDistributor.sendToServer(EquipmentAxiomPacket.reforge(menu.containerId, imprint.id(), target));
            route = target;
        }
    }

    private void onAxiomClicked(EquipmentAxiom axiom) {
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(menu.equipment());
        if (imprint == null) return;
        PacketDistributor.sendToServer(EquipmentAxiomPacket.toggleAxiom(menu.containerId, imprint.id(), axiom));
    }

    private boolean canReforgeRoute() {
        return minecraft != null && minecraft.player != null;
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
        ArsenalScreenStyle.drawCard(g, leftPos + 10, topPos + 36, 340, 32, false);
        ArsenalScreenStyle.drawInset(g, leftPos + 8, topPos + 109, 170, 81);
        ArsenalScreenStyle.drawInset(g, leftPos + 180, topPos + 109, 170, 81);
        for (var value : RiftRitualRoute.values()) {
            if (value == route) {
                int bx = leftPos + 12 + value.ordinal() * 114;
                g.fill(bx, topPos + 87, bx + 106, topPos + 89, routeColor(value));
            }
        }
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(menu.equipment());
        if (imprint != null) {
            EquipmentAxiom[] all = EquipmentAxiom.values();
            for (int i = 0; i < all.length; i++) {
                if (imprint.axioms().contains(all[i])) {
                    ArsenalButton btn = axiomButtons.get(i);
                    g.fill(btn.getX() + 2, topPos + 106, btn.getX() + btn.getWidth() - 2, topPos + 108, all[i].colorRgb());
                }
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
        var stack = menu.equipment();
        var imprint = EquipmentGraft.readV2(stack);
        if (imprint != null) route = imprint.route();
        int maxSlots = EquipmentGraft.maxAxiomSlots(stack);
        int usedSlots = imprint == null ? 0 : imprint.axioms().size();
        Component axiomCounter = Component.translatable("gui.arsenalgraft.axiom.slots_header", usedSlots, maxSlots);
        int counterW = font.width(axiomCounter);
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("gui.arsenalgraft.equip.subtitle").getString(),
                        Math.max(80, 330 - counterW)),
                10, 24, ArsenalScreenStyle.TEXT_DIM, false);
        g.drawString(font, axiomCounter, 350 - counterW, 24, 0xFF5CE6F5, false);

        var quote = quote();
        String name = stack.isEmpty()
                ? Component.translatable("gui.arsenalgraft.equip.placeholder").getString()
                : stack.getHoverName().getString();
        g.drawString(font, font.plainSubstrByWidth(name, 290), 48, 41,
                stack.isEmpty() ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.TEXT, false);
        String state = imprint == null
                ? Component.translatable("gui.arsenalgraft.equip.choose_route").getString()
                : Component.translatable("gui.arsenalgraft.equip.route_level",
                        Component.translatable(EquipmentGraft.routeNameKey(route)), imprint.level()).getString();
        if (stack.isDamageableItem() && !stack.has(net.minecraft.core.component.DataComponents.UNBREAKABLE)) {
            state += Component.translatable("gui.arsenalgraft.equip.durability_suffix",
                    stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).getString();
        }
        g.drawString(font, font.plainSubstrByWidth(state, 290), 48, 54, ArsenalScreenStyle.TEXT_DIM, false);

        boolean allowReforge = canReforgeRoute();
        for (var value : RiftRitualRoute.values()) {
            ArsenalButton button = routes.get(value.ordinal());
            button.active = imprint == null || (allowReforge && value != imprint.route());
            button.setPrimary(value == route);
        }
        int equipLevel = imprint == null ? 0 : imprint.level();
        EquipmentAxiom[] allAxioms = EquipmentAxiom.values();
        int authMask = 0;
        int activeMask = 0;
        for (int i = 0; i < allAxioms.length; i++) {
            EquipmentAxiom axiom = allAxioms[i];
            ArsenalButton button = axiomButtons.get(i);
            boolean active = imprint != null && imprint.axioms().contains(axiom);
            boolean resonant = minecraft != null && minecraft.player != null
                    && EquipmentAxiom.isAuthorizedByBody(minecraft.player, axiom);
            if (active) activeMask |= (1 << i);
            if (resonant) authMask |= (1 << i);
            button.setPrimary(active);
            button.active = imprint != null && minecraft != null && minecraft.player != null
                    && EquipmentAxiom.canInscribe(minecraft.player, axiom, equipLevel, usedSlots, active);
        }
        java.util.UUID equipId = imprint == null ? null : imprint.id();
        int revision = imprint == null ? -1 : imprint.revision();
        if (!lastTooltipActiveMaskValid
                || !java.util.Objects.equals(equipId, lastTooltipEquipId)
                || revision != lastTooltipRevision
                || authMask != lastTooltipAuthMask
                || activeMask != lastTooltipActiveMask) {
            lastTooltipActiveMaskValid = true;
            lastTooltipEquipId = equipId;
            lastTooltipRevision = revision;
            lastTooltipAuthMask = authMask;
            lastTooltipActiveMask = activeMask;
            for (int i = 0; i < allAxioms.length; i++) {
                EquipmentAxiom axiom = allAxioms[i];
                boolean active = (activeMask & (1 << i)) != 0;
                boolean resonant = (authMask & (1 << i)) != 0;
                var tip = Component.translatable(axiom.translationKey()).copy()
                        .append("\n").append(Component.translatable(axiom.descKey()))
                        .append("\n").append(Component.translatable(axiom.requirementKey()));
                if (active && !resonant) {
                    tip.append("\n").append(Component.translatable("gui.arsenalgraft.axiom.status_dormant"));
                } else if (!active && equipLevel < axiom.minEquipLevel()) {
                    tip.append("\n").append(Component.translatable("gui.arsenalgraft.axiom.need_level", axiom.minEquipLevel()));
                }
                axiomButtons.get(i).setTooltip(Tooltip.create(tip));
            }
        }

        pay.active = quote != null;
        pay.setMessage(Component.translatable(repair
                ? "gui.arsenalgraft.equip.confirm_repair"
                : "gui.arsenalgraft.equip.confirm_graft"));
        if (quote == null) {
            Component hint = Component.translatable(stack.isEmpty()
                    ? "gui.arsenalgraft.equip.hint_insert"
                    : repair ? "gui.arsenalgraft.equip.hint_no_repair" : "gui.arsenalgraft.equip.hint_maxed");
            ArsenalScreenStyle.drawEmptyState(g, font, 8, 109, 170, 81, hint.getString(), "");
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
        g.drawString(font, font.plainSubstrByWidth(header.getString(), 162), 12, 112, ArsenalScreenStyle.ACCENT, false);
        int y = 123;
        boolean materialsReady = true;
        for (var cost : quote.materials()) {
            long available = count(cost.itemId());
            materialsReady &= available >= cost.count();
            drawCost(g, cost.itemId(), ConquestStorageScreen.name(cost.itemId()), cost.count(), available, y);
            y += 16;
        }
        if (quote.chips() > 0) {
            long chips = 0;
            for (GraftTier tier : GraftTier.values()) if (tier.satisfies(quote.tier())) chips += count(BuiltInRegistries.ITEM.getKey(tier.item()));
            materialsReady &= chips >= quote.chips();
            drawCost(g, BuiltInRegistries.ITEM.getKey(quote.tier().item()),
                    Component.translatable(quote.tier().translationKey()).getString(), quote.chips(), chips, y);
            y += 16;
        }
        pay.active = minecraft != null && minecraft.player != null
                && (minecraft.player.isCreative() || materialsReady);
        Component detail = Component.translatable(repair
                ? "gui.arsenalgraft.equip.detail_repair"
                : "gui.arsenalgraft.equip.detail_upgrade");
        for (var line : font.split(detail, 162)) {
            if (y + 10 > 189) break;
            g.drawString(font, line, 12, y + 1, ArsenalScreenStyle.TEXT_FAINT, false);
            y += 9;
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
        return ClientConquestState.countWithSubstitutes(requirement, minecraft.player);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
