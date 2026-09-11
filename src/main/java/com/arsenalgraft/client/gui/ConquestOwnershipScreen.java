package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 直接转让一个产权单位或明确数量的库存，供合作制造使用。 */
public final class ConquestOwnershipScreen extends Screen {
    private final Screen parent;
    private int left, panelWidth, recipientIndex, unitIndex, resourceIndex;
    private EditBox filter, amount;

    public ConquestOwnershipScreen(Screen parent) { super(Component.literal("产权与合作出资")); this.parent = parent; }

    @Override protected void init() {
        panelWidth = Math.min(510, width - 20); left = (width - panelWidth) / 2;
        button(left, 38, panelWidth, "切换接收人（在线玩家）", () -> recipientIndex++);
        button(left, 80, panelWidth / 2 - 3, "切换本人产权单位", () -> unitIndex++);
        button(left + panelWidth / 2, 80, panelWidth / 2, "确认赠送下方这一份产权", this::giveUnit);
        filter = new EditBox(font, left, 125, panelWidth * 2 / 3 - 5, 18, Component.literal("资源名称或 ID"));
        filter.setMaxLength(128); filter.setHint(Component.literal("输入资源名称或 ID")); addRenderableWidget(filter);
        amount = new EditBox(font, left + panelWidth * 2 / 3, 125, panelWidth / 3, 18, Component.literal("数量"));
        amount.setMaxLength(19); amount.setValue("64"); addRenderableWidget(amount);
        button(left, 147, panelWidth / 2 - 3, "切换匹配资源", () -> resourceIndex++);
        button(left + panelWidth / 2, 147, panelWidth / 2, "确认转入对方资源仓库", this::giveResource);
        button(left, height - 26, 64, "返回", this::onClose);
    }

    private void button(int x, int y, int w, String label, Runnable action) {
        addRenderableWidget(ArsenalButton.of(x, y, w, 18, Component.literal(label), ignored -> action.run()));
    }

    private CompoundTag recipient() {
        if (minecraft.player == null) return new CompoundTag();
        var players = ClientConquestState.snapshot().getList("Players", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(row -> !row.getUUID("Id").equals(minecraft.player.getUUID())).toList();
        return players.isEmpty() ? new CompoundTag() : players.get(Math.floorMod(recipientIndex, players.size()));
    }

    private DimensionConquest dimension() {
        CompoundTag state = ClientConquestState.snapshot();
        return state.getList("Dimensions", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(row -> row.getString("Dimension").equals(state.getString("Dimension")))
                .findFirst().map(DimensionConquest::load).orElse(null);
    }

    private UUID unit() {
        DimensionConquest dimension = dimension();
        if (dimension == null || minecraft.player == null) return null;
        List<UUID> units = dimension.units().entrySet().stream().filter(entry -> entry.getValue().equals(minecraft.player.getUUID()))
                .map(java.util.Map.Entry::getKey).toList();
        return units.isEmpty() ? null : units.get(Math.floorMod(unitIndex, units.size()));
    }

    private ResourceLocation resource() {
        CompoundTag stock = ClientConquestState.snapshot().getCompound("Stock");
        String search = filter.getValue().toLowerCase(Locale.ROOT);
        var choices = stock.getAllKeys().stream().filter(key -> stock.getLong(key) > 0)
                .map(ResourceLocation::parse).filter(key -> key.toString().contains(search)
                        || name(key).toLowerCase(Locale.ROOT).contains(search)).sorted().toList();
        return choices.isEmpty() ? null : choices.get(Math.floorMod(resourceIndex, choices.size()));
    }

    private String name(ResourceLocation item) {
        return BuiltInRegistries.ITEM.containsKey(item) ? BuiltInRegistries.ITEM.get(item).getDescription().getString() : item.toString();
    }

    private void giveUnit() {
        UUID unit = unit(); CompoundTag target = recipient();
        if (unit != null && !target.isEmpty()) send(Action.GIVE_UNIT, target.getUUID("Id"), unit.toString(), dimension().ownershipVersion());
    }

    private void giveResource() {
        ResourceLocation resource = resource(); CompoundTag target = recipient();
        if (resource == null || target.isEmpty()) return;
        try { long count = Long.parseLong(amount.getValue()); if (count > 0) send(Action.GIVE_RESOURCE, target.getUUID("Id"), resource.toString(), count); }
        catch (NumberFormatException ignored) { amount.setValue("64"); }
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF010141A);
        g.drawString(font, title, left, 14, ArsenalScreenStyle.ACCENT, false);
        super.render(g, mouseX, mouseY, partialTick);
        CompoundTag recipient = recipient(); UUID unit = unit(); ResourceLocation resource = resource();
        line(g, recipient.isEmpty() ? "没有其他在线玩家" : "接收人：" + recipient.getString("Name"), 61);
        line(g, unit == null ? "当前维度没有可转让的本人产权" : "赠送此产权：" + unit.toString().substring(0, 8) + "；库存和改造仍归原主", 103);
        line(g, resource == null ? "没有匹配的库存资源" : "赠送 " + name(resource) + " × " + amount.getValue()
                + "；本人库存 " + String.format("%,d", ClientConquestState.count(resource)), 171);
        int y = 191;
        for (var text : font.split(Component.literal("资源转入对方仓库后可用于制造、升级与共同备料。产权只决定未来产能。"
                + (ClientConquestState.snapshot().getBoolean("PvP") ? "本服允许通过 PvP 夺取产权。" : "本服关闭 PvP 夺取，仍可自愿转让。")), panelWidth)) {
            if (y < height - 37) g.drawString(font, text, left, y, ArsenalScreenStyle.TEXT_DIM, false);
            y += 11;
        }
    }
    private void line(GuiGraphics g, String text, int y) {
        g.drawString(font, font.plainSubstrByWidth(text, panelWidth), left, y, ArsenalScreenStyle.TEXT, false);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    private static void send(Action action, UUID target, String key, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target, key, amount, UUID.randomUUID()));
    }
}
