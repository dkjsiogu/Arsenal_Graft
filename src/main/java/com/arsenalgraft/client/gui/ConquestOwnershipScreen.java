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

/** 产权合作界面：自愿转让、本人份额与进行中争夺的可见面。 */
public final class ConquestOwnershipScreen extends Screen {
    private final Screen parent;
    private int left, panelWidth, recipientIndex, unitIndex, resourceIndex;
    private int titleY, recipientY, line1Y, unitY, line2Y, filterY, resourceY, line3Y, footY;
    private boolean compact;
    private EditBox filter, amount;

    public ConquestOwnershipScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.conquest.title"));
        this.parent = parent;
    }

    @Override protected void init() {
        panelWidth = Math.min(510, width - 20); left = (width - panelWidth) / 2;
        // 默认窗口（854×480、GUI 缩放 2）只有约 240 逻辑高：行距必须跟着高度收缩，
        // 否则份额／争夺区块会被挤到屏幕外（实机截图复核发现过）。
        compact = height < 320;
        int top = Math.max(4, Math.min(14, height / 32));
        int step = compact ? 16 : 22;
        titleY = top;
        recipientY = top + step;
        line1Y = recipientY + 19;
        unitY = line1Y + (compact ? 9 : 15);
        line2Y = unitY + 19;
        filterY = line2Y + (compact ? 9 : 15);
        resourceY = filterY + (compact ? 18 : 22);
        line3Y = resourceY + 19;
        footY = line3Y + (compact ? 8 : 14);
        button(left, recipientY, panelWidth, "gui.arsenalgraft.conquest.recipient_cycle", () -> recipientIndex++);
        button(left, unitY, panelWidth / 2 - 3, "gui.arsenalgraft.conquest.unit_cycle", () -> unitIndex++);
        button(left + panelWidth / 2, unitY, panelWidth / 2, "gui.arsenalgraft.conquest.unit_give", this::giveUnit);
        filter = new EditBox(font, left, filterY, panelWidth * 2 / 3 - 5, 18, key("gui.arsenalgraft.conquest.resource_hint"));
        filter.setMaxLength(128); filter.setHint(key("gui.arsenalgraft.conquest.resource_hint")); addRenderableWidget(filter);
        amount = new EditBox(font, left + panelWidth * 2 / 3, filterY, panelWidth / 3, 18, key("gui.arsenalgraft.conquest.amount_hint"));
        amount.setMaxLength(19); amount.setValue("64"); addRenderableWidget(amount);
        button(left, resourceY, panelWidth / 2 - 3, "gui.arsenalgraft.conquest.resource_cycle", () -> resourceIndex++);
        button(left + panelWidth / 2, resourceY, panelWidth / 2, "gui.arsenalgraft.conquest.resource_give", this::giveResource);
        addRenderableWidget(ArsenalButton.of(left, height - 44, panelWidth, 18,
                key("gui.arsenalgraft.conquest.declare"), ignored -> declareContest()));
        button(left, height - 24, 64, "gui.arsenalgraft.conquest.back", this::onClose);
    }

    private void button(int x, int y, int w, String key, Runnable action) {
        addRenderableWidget(ArsenalButton.of(x, y, w, 18, key(key), ignored -> action.run()));
    }

    private static net.minecraft.network.chat.MutableComponent key(String key) { return Component.translatable(key); }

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
        UUID unit = unit(); CompoundTag target = recipient(); DimensionConquest dimension = dimension();
        if (unit == null || target.isEmpty() || dimension == null) return;
        send(Action.GIVE_UNIT, target.getUUID("Id"), unit.toString(), dimension.ownershipVersion());
    }

    private void giveResource() {
        ResourceLocation resource = resource(); CompoundTag target = recipient();
        if (resource == null || target.isEmpty()) return;
        try { long count = Long.parseLong(amount.getValue()); if (count > 0) send(Action.GIVE_RESOURCE, target.getUUID("Id"), resource.toString(), count); }
        catch (NumberFormatException ignored) { amount.setValue("64"); }
    }

    private void declareContest() {
        CompoundTag target = recipient();
        if (target.isEmpty()) return;
        send(Action.CONTEST_OPEN, target.getUUID("Id"), "", 0L);
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF010141A);
        g.drawString(font, title, left, titleY, ArsenalScreenStyle.ACCENT, false);
        super.render(g, mouseX, mouseY, partialTick);
        CompoundTag recipient = recipient(); UUID unit = unit(); ResourceLocation resource = resource();
        line(g, recipient.isEmpty() ? key("gui.arsenalgraft.conquest.no_players")
                : Component.translatable("gui.arsenalgraft.conquest.recipient", recipient.getString("Name")), line1Y, ArsenalScreenStyle.TEXT);
        line(g, unit == null ? key("gui.arsenalgraft.conquest.no_unit")
                : Component.translatable("gui.arsenalgraft.conquest.give_unit_line", unit.toString().substring(0, 8)), line2Y, ArsenalScreenStyle.TEXT);
        line(g, resource == null ? key("gui.arsenalgraft.conquest.no_resource")
                : Component.translatable("gui.arsenalgraft.conquest.give_resource_line", name(resource), amount.getValue(),
                        String.format("%,d", ClientConquestState.count(resource))), line3Y, ArsenalScreenStyle.TEXT);
        int y = footY;
        Component pvp = key(ClientConquestState.snapshot().getBoolean("PvP")
                ? "gui.arsenalgraft.conquest.pvp_on" : "gui.arsenalgraft.conquest.pvp_off");
        if (compact) {
            // 紧凑模式：脚注让位给份额／争夺区块（只留一行 PvP 口径）。
            y = line(g, key(ClientConquestState.snapshot().getBoolean("PvP")
                    ? "gui.arsenalgraft.conquest.pvp_short_on" : "gui.arsenalgraft.conquest.pvp_short_off"), y, ArsenalScreenStyle.TEXT_DIM) + 2;
        } else {
            for (var text : font.split(key("gui.arsenalgraft.conquest.footnote").append(Component.literal(" ")).append(pvp), panelWidth)) {
                if (y + 9 > height - 52) break;
                g.drawString(font, text, left, y, ArsenalScreenStyle.TEXT_DIM, false);
                y += 11;
            }
            y += 3;
        }
        int room = Math.max(0, (height - 52 - y) / 11);
        if (room >= 3) {
            y = line(g, key("gui.arsenalgraft.conquest.shares_title"), y, ArsenalScreenStyle.ACCENT);
            room--;
            int shown = shares(g, y, Math.max(1, room - 2));
            if (shown == 0) { line(g, key("gui.arsenalgraft.conquest.shares_empty"), y, ArsenalScreenStyle.TEXT_DIM); room--; }
            else y = shown;
            if (room >= 1) y = line(g, key("gui.arsenalgraft.conquest.contest_title"), y, ArsenalScreenStyle.ACCENT);
            if (room >= 1) contests(g, y, room);
        } else {
            line(g, key("gui.arsenalgraft.conquest.shares_empty"), y, ArsenalScreenStyle.TEXT_DIM);
        }
        if (!compact) line(g, key("gui.arsenalgraft.conquest.declare_need"), Math.min(y + 4, height - 58), ArsenalScreenStyle.TEXT_DIM);
    }

    private int shares(GuiGraphics g, int y, int maxRows) {
        UUID me = minecraft == null || minecraft.player == null ? null : minecraft.player.getUUID();
        int drawn = 0;
        for (Tag tag : ClientConquestState.snapshot().getList("Dimensions", Tag.TAG_COMPOUND)) {
            DimensionConquest dimension = DimensionConquest.load((CompoundTag) tag);
            int owned = me == null ? 0 : dimension.heldUnits(me);
            if (owned <= 0) continue;
            if (drawn >= maxRows) break;
            y = line(g, Component.translatable("gui.arsenalgraft.conquest.shares_line",
                    ClientConquestState.dimensionName(dimension.dimension()), owned, dimension.units().size()), y, ArsenalScreenStyle.TEXT);
            drawn++;
        }
        return drawn == 0 ? 0 : y;
    }

    private void contests(GuiGraphics g, int y, int maxRows) {
        var contentions = ClientConquestState.contentions();
        if (contentions.isEmpty()) {
            line(g, key("gui.arsenalgraft.conquest.contest_none"), y, ArsenalScreenStyle.TEXT_DIM);
            return;
        }
        int drawn = 0;
        for (var row : contentions) {
            if (drawn >= maxRows) break;
            long seconds = (row.remainingTicks() + 19) / 20;
            String lineKey = row.resolved() ? "gui.arsenalgraft.conquest.contest_settled_line"
                    : row.remainingTicks() <= 0 ? "gui.arsenalgraft.conquest.contest_expired_line"
                    : row.issued() ? "gui.arsenalgraft.conquest.contest_line"
                    : "gui.arsenalgraft.conquest.contest_line_incoming";
            y = line(g, Component.translatable(lineKey, ClientConquestState.dimensionName(row.dimension()),
                    row.opponentName(), seconds), y, row.resolved() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
            drawn++;
        }
    }

    private int line(GuiGraphics g, Component text, int y, int color) {
        for (var row : font.split(text, panelWidth)) {
            if (y + 9 > height - 3) return y;
            g.drawString(font, row, left, y, color, false);
            y += 11;
        }
        return y;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    private static void send(Action action, UUID target, String key, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target, key, amount, UUID.randomUUID()));
    }
}
