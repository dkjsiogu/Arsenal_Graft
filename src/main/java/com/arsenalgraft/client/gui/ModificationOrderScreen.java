package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.progression.OpeningJourney;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 手术与封装前展示整单耗材明细的改造确认界面。 */
public final class ModificationOrderScreen extends ArsenalSubScreen {
    private static final int ROW_H = 20;
    private static final int CANCEL_W = 140;
    private final TemplateSummary template;
    private final String instance;
    private final boolean craftAsPod;
    private final ModificationActionPacket order;
    private final OpeningJourney.Offer offer;
    private final com.arsenalgraft.body.BodySignal supply;
    private int scroll;

    public ModificationOrderScreen(Screen parent, TemplateSummary template, String instance) {
        this(parent, template, instance, false);
    }

    public ModificationOrderScreen(Screen parent, TemplateSummary template, String instance, boolean craftAsPod) {
        this(parent, template, instance, craftAsPod, null, null);
    }

    ModificationOrderScreen(Screen parent, TemplateSummary template, String instance, boolean craftAsPod,
                            OpeningJourney.Offer offer, com.arsenalgraft.body.BodySignal supply) {
        super(Component.translatable(instance != null
                ? "gui.arsenalgraft.order.title_upgrade"
                : craftAsPod ? "gui.arsenalgraft.order.title_pod"
                             : "gui.arsenalgraft.order.title_craft")
                .append(" · " + template.name()), parent);
        this.template = template;
        this.instance = instance;
        this.offer = offer;
        this.supply = supply;
        this.craftAsPod = instance == null && craftAsPod;
        this.order = offer != null
                ? (instance == null ? ModificationActionPacket.opening(offer, template.id())
                        : ModificationActionPacket.reinvestUpgrade(instance))
                : instance != null
                ? ModificationActionPacket.upgrade(instance)
                : this.craftAsPod ? ModificationActionPacket.craftPod(template.id())
                                  : ModificationActionPacket.install(template.id());
    }

    @Override protected void init() {
        layoutPanel();
        Component confirmLabel = Component.translatable(offer == OpeningJourney.Offer.PROTOTYPE
                ? "opening.arsenalgraft.confirm_field"
                : offer == OpeningJourney.Offer.REINVEST ? "opening.arsenalgraft.confirm_reward"
                : offer == OpeningJourney.Offer.SUPPORT ? "opening.arsenalgraft.confirm_support"
                : offer == OpeningJourney.Offer.S2 ? "opening.arsenalgraft.confirm_s2"
                : instance != null
                ? "gui.arsenalgraft.order.confirm_upgrade"
                : craftAsPod ? "gui.arsenalgraft.workshop.craft_pod"
                             : "gui.arsenalgraft.order.confirm");
        Component cancelLabel = Component.translatable(craftAsPod
                ? "gui.arsenalgraft.order.cancel_pod"
                : "gui.arsenalgraft.order.cancel");
        addRenderableWidget(ArsenalButton.of(contentX(), footerY(), CANCEL_W, 18,
                cancelLabel, b -> onClose()));
        addRenderableWidget(ArsenalButton.primary(contentX() + CANCEL_W + GAP, footerY(), contentW() - CANCEL_W - GAP, 18,
                confirmLabel, b -> {
                    PacketDistributor.sendToServer(order);
                    onClose();
                }));
    }

    private int listY() { return contentY() + 14; }

    private int listH() { return contentH() - 30 - (offer == null ? 0 : 41); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g);
        g.drawString(font, ClientTextUtil.trimToWidth(font,
                Component.translatable(offer == OpeningJourney.Offer.S2 ? "opening.arsenalgraft.s2_paid"
                        : "gui.arsenalgraft.order.payment_rule").getString(), contentW()), contentX(), contentY() + 2,
                ArsenalScreenStyle.TEXT_DIM, false);
        ArsenalScreenStyle.drawInset(g, contentX(), listY(), contentW(), listH());
        Component note = Component.translatable(offer != null ? "opening.arsenalgraft.confirm_note" : craftAsPod
                ? "gui.arsenalgraft.order.pod_note"
                : "gui.arsenalgraft.order.footer_note");
        int noteY = listY() + listH() + 4;
        if (offer != null) {
            Component advice = supply == null
                    ? com.arsenalgraft.client.guidance.OpeningCatalog.tryIt(template)
                    : com.arsenalgraft.client.guidance.OpeningCatalog.providers(supply);
            wrapped(g, advice, contentX(), noteY, contentW(), noteY + 22, supply == null
                    ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.COPPER);
            wrapped(g, note, contentX(), noteY + 23, contentW(), footerY() - 5, ArsenalScreenStyle.TEXT);
        } else {
            g.drawString(font, font.plainSubstrByWidth(note.getString(), contentW()), contentX(), noteY,
                    craftAsPod ? ArsenalScreenStyle.COPPER : ArsenalScreenStyle.TEXT_DIM, false);
        }
        renderCosts(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderCosts(GuiGraphics g) {
        if (offer == OpeningJourney.Offer.S2) {
            wrapped(g, Component.literal(String.join(" ", template.description())), contentX() + 8,
                    listY() + 8, contentW() - 16, listY() + listH() - 6, ArsenalScreenStyle.TEXT);
            return;
        }
        Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
        ResourceLocation chip;
        if (offer != null) {
            var price = OpeningJourney.cost(offer, template.requirements());
            price.materials().forEach(row -> costs.merge(row.itemId(), row.count(), Long::sum));
            chip = ResourceLocation.fromNamespaceAndPath("arsenalgraft", GraftTier.BASIC.itemName());
            if (price.chips() > 0) costs.merge(chip, (long) price.chips(), Long::sum);
        } else if (instance == null) {
            template.requirements().forEach(row -> costs.merge(row.itemId(), row.count(), Long::sum));
            chip = ResourceLocation.fromNamespaceAndPath("arsenalgraft", GraftTier.requiredFor(template.id(), template.bodyProfile().stage(), 1).itemName());
            costs.put(chip, (long) template.chipCost());
        } else {
            CompoundTag offer = ClientConquestState.snapshot().getCompound("UpgradeOffers").getCompound(instance);
            if (!offer.getBoolean("Available")) {
                g.drawString(font, Component.translatable("gui.arsenalgraft.order.unavailable"), contentX() + 8, listY() + 8,
                        ArsenalScreenStyle.DANGER, false);
                return;
            }
            CompoundTag materials = offer.getCompound("Costs");
            materials.getAllKeys().forEach(key -> costs.put(ResourceLocation.parse(key), materials.getLong(key)));
            chip = ResourceLocation.parse(offer.getString("Chip"));
            costs.put(chip, offer.getLong("Chips"));
        }
        int rows = Math.max(1, (listH() - 4) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, costs.size() - rows)));
        int i = 0;
        for (var entry : costs.entrySet()) {
            if (i++ < scroll) continue;
            if (i > scroll + rows) break;
            long available = count(entry.getKey());
            if (entry.getKey().equals(chip)) {
                available = 0;
                GraftTier required = java.util.Arrays.stream(GraftTier.values()).filter(tier -> tier.itemName().equals(chip.getPath())).findFirst().orElse(GraftTier.BASIC);
                for (GraftTier tier : GraftTier.values()) if (tier.satisfies(required)) available += count(BuiltInRegistries.ITEM.getKey(tier.item()));
            }
            var group = com.arsenalgraft.api.MaterialSubstitutes.groupName(entry.getKey());
            String label = group != null ? group.getString() : ConquestStorageScreen.name(entry.getKey());
            String values = String.format(Locale.ROOT, "%,d / %,d", available, entry.getValue());
            int cy = listY() + 2 + (i - scroll - 1) * ROW_H;
            boolean ok = available >= entry.getValue();
            ArsenalScreenStyle.drawListRow(g, contentX() + 2, cy, contentW() - 8, ROW_H - 1, false, false,
                    ok ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER);
            if (BuiltInRegistries.ITEM.containsKey(entry.getKey())) {
                g.renderItem(new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(entry.getKey())), contentX() + 6, cy + 2);
            }
            g.drawString(font, font.plainSubstrByWidth(label, contentW() / 2), contentX() + 28, cy + 6, ArsenalScreenStyle.TEXT, false);
            g.drawString(font, values, contentX() + contentW() - 12 - font.width(values), cy + 6,
                    ok ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        }
        ArsenalScreenStyle.drawScrollbar(g, contentX() + contentW() - 4, listY() + 2, listH() - 4,
                scroll * ROW_H, costs.size() * ROW_H);
    }

    private long count(ResourceLocation requirement) {
        return ClientConquestState.countWithSubstitutes(requirement, minecraft.player);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { scroll = Math.max(0, scroll - (int) dy); return true; }
}
