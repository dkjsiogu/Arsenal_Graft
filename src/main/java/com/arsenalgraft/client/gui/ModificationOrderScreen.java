package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ModificationActionPacket;
import com.arsenalgraft.rift.conquest.MaterialPayment;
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

/** 购买前展示整单大额报价，升级不会悄悄沿用制造价。 */
public final class ModificationOrderScreen extends ArsenalBaseScreen {
    private final Screen parent;
    private final TemplateSummary template;
    private final String instance;
    private final ModificationActionPacket order;
    private int left, top, panelH, scroll;

    public ModificationOrderScreen(Screen parent, TemplateSummary template, String instance) {
        super(Component.literal(instance == null ? "制造新件" : "升级此件"));
        this.parent = parent;
        this.template = template;
        this.instance = instance;
        order = instance == null ? ModificationActionPacket.install(template.id()) : ModificationActionPacket.upgrade(instance);
    }

    @Override protected void init() {
        left = (width - 360) / 2;
        panelH = Math.min(230, height - 16);
        top = (height - panelH) / 2;
        addRenderableWidget(ArsenalButton.of(left + 8, top + panelH - 26, 156, 18, Component.literal("确认付款"), b -> {
            PacketDistributor.sendToServer(order);
            onClose();
        }));
        addRenderableWidget(ArsenalButton.of(left + 172, top + panelH - 26, 180, 18, Component.literal("返回，不付款"), b -> onClose()));
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x60101418);
        ArsenalScreenStyle.drawPanel(g, left, top, 360, panelH);
        g.drawString(font, title.getString() + " · " + template.name(), left + 8, top + 8, ArsenalScreenStyle.ACCENT, false);
        g.drawString(font, "优先扣库存，再补主背包；组件物品随实例保留。", left + 8, top + 26, ArsenalScreenStyle.TEXT_DIM, false);
        Map<ResourceLocation, Long> costs = new LinkedHashMap<>();
        ResourceLocation chip;
        if (instance == null) {
            template.requirements().forEach(row -> costs.merge(row.itemId(), row.count(), Long::sum));
            chip = ResourceLocation.fromNamespaceAndPath("arsenalgraft", GraftTier.requiredFor(template.id(), template.bodyProfile().stage(), 1).itemName());
            costs.put(chip, (long) template.chipCost());
        } else {
            CompoundTag offer = ClientConquestState.snapshot().getCompound("UpgradeOffers").getCompound(instance);
            if (!offer.getBoolean("Available")) {
                g.drawString(font, "已满级或此实例不可升级", left + 8, top + 46, ArsenalScreenStyle.DANGER, false);
                super.render(g, mouseX, mouseY, partialTick);
                return;
            }
            CompoundTag materials = offer.getCompound("Costs");
            materials.getAllKeys().forEach(key -> costs.put(ResourceLocation.parse(key), materials.getLong(key)));
            chip = ResourceLocation.parse(offer.getString("Chip"));
            costs.put(chip, offer.getLong("Chips"));
        }
        int rows = Math.max(1, (panelH - 88) / 16);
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
            String label = ConquestStorageScreen.name(entry.getKey());
            String values = String.format(Locale.ROOT, "%,d / %,d", available, entry.getValue());
            int cy = top + 48 + (i - scroll - 1) * 16;
            g.drawString(font, font.plainSubstrByWidth(label, 120), left + 8, cy, ArsenalScreenStyle.TEXT, false);
            g.drawString(font, values, left + 348 - font.width(values), cy,
                    available >= entry.getValue() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER, false);
        }
        g.drawString(font, "制造买下实例；以后卸下、再装备免费。", left + 8, top + panelH - 42, ArsenalScreenStyle.TEXT_DIM, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private long count(ResourceLocation id) {
        long count = ClientConquestState.count(id);
        if (minecraft.player != null) for (var stack : minecraft.player.getInventory().items) {
            if (MaterialPayment.fungible(stack) && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id)) count += stack.getCount();
        }
        return count;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) { scroll = Math.max(0, scroll - (int) dy); return true; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
