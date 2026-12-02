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

/** 产权合作界面:左侧选对象并转让产权或资源,右侧看本人份额与进行中的争夺。 */
public final class ConquestOwnershipScreen extends ArsenalSubScreen {
    private static final int FORM_W = 226;
    private static final int SMALL_W = 42;
    private static final int ROW_H = 18;
    private static final int RECIPIENT_Y = 0;
    private static final int UNIT_Y = 34;
    private static final int RESOURCE_Y = 68;
    private static final int BACK_W = 100;
    private int recipientIndex, unitIndex, resourceIndex;
    private EditBox filter, amount;
    private ArsenalButton recipientBtn, unitCycleBtn, unitGiveBtn, resourceCycleBtn, resourceGiveBtn, declareBtn;
    private int listWidth, listX, listBottom;

    public ConquestOwnershipScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.conquest.title"), parent);
    }

    @Override protected void init() {
        layoutPanel();
        String typedFilter = filter == null ? "" : filter.getValue();
        String typedAmount = amount == null ? "64" : amount.getValue();
        int x = contentX(), y = contentY();
        int giveX = x + FORM_W - SMALL_W;
        int cycleX = giveX - SMALL_W - 4;
        recipientBtn = small(giveX, y + RECIPIENT_Y + 11, "gui.arsenalgraft.conquest.cycle", () -> recipientIndex++);
        unitCycleBtn = small(cycleX, y + UNIT_Y + 11, "gui.arsenalgraft.conquest.cycle", () -> unitIndex++);
        unitGiveBtn = small(giveX, y + UNIT_Y + 11, "gui.arsenalgraft.conquest.give", this::giveUnit);
        int filterW = FORM_W * 2 / 3 - 4;
        filter = field(x + 5, y + RESOURCE_Y + 15, filterW - 10, "gui.arsenalgraft.conquest.resource_hint", 128, typedFilter);
        amount = field(x + filterW + 9, y + RESOURCE_Y + 15, FORM_W - filterW - 14,
                "gui.arsenalgraft.conquest.amount_hint", 19, typedAmount);
        resourceCycleBtn = small(cycleX, y + RESOURCE_Y + 31, "gui.arsenalgraft.conquest.cycle", () -> resourceIndex++);
        resourceGiveBtn = small(giveX, y + RESOURCE_Y + 31, "gui.arsenalgraft.conquest.give", this::giveResource);
        addRenderableWidget(ArsenalButton.of(x, footerY(), BACK_W, ROW_H,
                key("gui.arsenalgraft.conquest.back"), ignored -> onClose()));
        declareBtn = addRenderableWidget(ArsenalButton.of(x + BACK_W + GAP, footerY(), contentW() - BACK_W - GAP, ROW_H,
                key("gui.arsenalgraft.conquest.declare"), ignored -> declareContest(), ArsenalScreenStyle.DANGER));
    }

    private ArsenalButton small(int x, int y, String key, Runnable action) {
        return addRenderableWidget(ArsenalButton.of(x, y, SMALL_W, ROW_H, key(key), ignored -> action.run()));
    }

    private EditBox field(int x, int y, int w, String hint, int limit, String value) {
        EditBox box = new EditBox(font, x, y, w, 10, key(hint));
        box.setBordered(false);
        box.setMaxLength(limit);
        box.setHint(key(hint));
        box.setValue(value);
        return addRenderableWidget(box);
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

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g);
        CompoundTag recipient = recipient(); UUID unit = unit(); ResourceLocation resource = resource();
        boolean hasTarget = !recipient.isEmpty();
        recipientBtn.active = hasTarget;
        unitCycleBtn.active = unit != null;
        unitGiveBtn.active = unit != null && hasTarget;
        resourceCycleBtn.active = resource != null;
        resourceGiveBtn.active = resource != null && hasTarget;
        declareBtn.active = hasTarget;
        int x = contentX(), y = contentY();
        section(g, y + RECIPIENT_Y, "gui.arsenalgraft.conquest.section_target");
        value(g, y + RECIPIENT_Y + 11, FORM_W - SMALL_W - 4, hasTarget
                ? Component.literal(recipient.getString("Name")) : key("gui.arsenalgraft.conquest.no_players"), hasTarget);
        section(g, y + UNIT_Y, "gui.arsenalgraft.conquest.section_unit");
        value(g, y + UNIT_Y + 11, FORM_W - SMALL_W * 2 - 8, unit == null
                ? key("gui.arsenalgraft.conquest.unit_none")
                : Component.translatable("gui.arsenalgraft.conquest.unit_value", unit.toString().substring(0, 8)), unit != null);
        section(g, y + RESOURCE_Y, "gui.arsenalgraft.conquest.section_resource");
        int filterW = FORM_W * 2 / 3 - 4;
        ArsenalScreenStyle.drawCard(g, x, y + RESOURCE_Y + 11, filterW, 16, false);
        ArsenalScreenStyle.drawCard(g, x + filterW + 4, y + RESOURCE_Y + 11, FORM_W - filterW - 4, 16, false);
        value(g, y + RESOURCE_Y + 31, FORM_W - SMALL_W * 2 - 8, resource == null
                ? key("gui.arsenalgraft.conquest.resource_none")
                : Component.translatable("gui.arsenalgraft.conquest.resource_value", name(resource),
                        String.format("%,d", ClientConquestState.count(resource))), resource != null);
        int hintY = y + RESOURCE_Y + 55;
        wrapped(g, key("gui.arsenalgraft.conquest.form_hint"), x, hintY, FORM_W, y + contentH(), ArsenalScreenStyle.TEXT_FAINT);
        renderOverview(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void section(GuiGraphics g, int y, String key) {
        ArsenalScreenStyle.drawSection(g, font, contentX(), y, FORM_W, key(key));
    }

    private void value(GuiGraphics g, int y, int w, Component text, boolean present) {
        ArsenalScreenStyle.drawInset(g, contentX(), y, w, ROW_H);
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), w - 10), contentX() + 6, y + 5,
                present ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_FAINT, false);
    }

    private void renderOverview(GuiGraphics g) {
        int x = contentX() + FORM_W + GAP, y = contentY(), w = contentW() - FORM_W - GAP, h = contentH();
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        listX = x + 6;
        listWidth = w - 12;
        listBottom = y + h - 4;
        int cy = line(g, key("gui.arsenalgraft.conquest.shares_title"), y + 6, ArsenalScreenStyle.ACCENT) + 1;
        int shown = shares(g, cy, 4);
        cy = shown == 0 ? line(g, key("gui.arsenalgraft.conquest.shares_empty"), cy, ArsenalScreenStyle.TEXT_DIM) : shown;
        cy = line(g, key("gui.arsenalgraft.conquest.contest_title"), cy + 5, ArsenalScreenStyle.ACCENT) + 1;
        cy = contests(g, cy, 3) + 5;
        cy = line(g, key(ClientConquestState.snapshot().getBoolean("PvP")
                ? "gui.arsenalgraft.conquest.pvp_on" : "gui.arsenalgraft.conquest.pvp_off"), cy, ArsenalScreenStyle.TEXT_DIM) + 3;
        line(g, key("gui.arsenalgraft.conquest.declare_need"), cy, ArsenalScreenStyle.TEXT_FAINT);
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

    private int contests(GuiGraphics g, int y, int maxRows) {
        var contentions = ClientConquestState.contentions();
        if (contentions.isEmpty()) {
            return line(g, key("gui.arsenalgraft.conquest.contest_none"), y, ArsenalScreenStyle.TEXT_DIM);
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
        return y;
    }

    private int line(GuiGraphics g, Component text, int y, int color) {
        return wrapped(g, text, listX, y, listWidth, listBottom, color);
    }

    private static void send(Action action, UUID target, String key, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target, key, amount, UUID.randomUUID()));
    }
}
