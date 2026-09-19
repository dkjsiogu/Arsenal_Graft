package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.ClientRealmState;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.realm.RealmShaping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/** 地形、天象、生态与局部移动区域共用正式报价和施工确认。 */
public final class RealmShapingScreen extends ArsenalBaseScreen {
    private final Screen parent;
    private String mode = "terrain";
    private int left, top, panelW, panelH, columnW, rows, page, ticks;
    private ResourceLocation dimension;
    private ArsenalButton quoteButton, confirm, preview, previous, next;

    public RealmShapingScreen(Screen parent) { super(text("title")); this.parent = parent; }
    public static Component text(String key, Object... args) { return Component.translatable("gui.arsenalgraft.shaping." + key, args); }

    @Override protected void init() {
        panelW = Math.min(480, width - 16); panelH = Math.min(280, height - 16);
        left = (width - panelW) / 2; top = (height - panelH) / 2; columnW = panelW / 2 - 14;
        rows = Math.max(1, Math.min(6, (panelH - 112) / 24));
        dimension = minecraft.level.dimension().location();
        previous = button(left + 8, top + panelH - 62, 28, "previous", b -> { page = Math.max(0, page - 1); query(); });
        next = button(left + columnW - 20, top + panelH - 62, 28, "next", b -> { page++; query(); });
        int size = (panelW - 28) / 4, y = top + panelH - 27;
        quoteButton = button(left + 8, y, size, "quote", b -> send(Action.REALM_WORK_QUOTE, UUID.randomUUID()));
        confirm = button(left + 12 + size, y, size, "confirm", b -> send(Action.REALM_WORK_CONFIRM, state().getCompound("Quote").getUUID("Id")));
        preview = button(left + 16 + size * 2, y, size, "preview", b -> minecraft.setScreen(null));
        button(left + 20 + size * 3, y, size, "back", b -> onClose());
        query(); update();
    }

    private ArsenalButton button(int x, int y, int width, String key, net.minecraft.client.gui.components.Button.OnPress action) {
        return addRenderableWidget(ArsenalButton.of(x, y, width, 18, text(key), action));
    }
    private void query() {
        var current = ClientRealmState.get().getCompound("Current");
        UUID world = current.hasUUID("Id") ? current.getUUID("Id") : new UUID(0, 0);
        PacketDistributor.sendToServer(new ConquestActionPacket(Action.REALM_SYNC, page, world, "shaping", rows, UUID.randomUUID()));
    }
    private void send(Action action, UUID order) {
        var state = state();
        if (!state.hasUUID("World")) return;
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, state.getUUID("World"), mode, 0, order));
    }
    private CompoundTag state() { return ClientRealmState.get().getCompound("Shaping"); }
    private List<CompoundTag> entries() {
        return state().getList("Entries", Tag.TAG_COMPOUND).stream().map(tag -> (CompoundTag) tag).toList();
    }
    private void update() {
        var state = state(); var quote = state.getCompound("Quote");
        quoteButton.active = state.getBoolean("Allowed") && !state.getBoolean("Busy");
        confirm.active = quoteButton.active && quote.hasUUID("Id") && quote.getString("Mode").equals(mode) && quote.getBoolean("CanPay");
        preview.active = quote.hasUUID("Id");
        previous.active = state.getInt("Page") > 0; next.active = state.getInt("Page") + 1 < state.getInt("Pages");
    }

    @Override public void tick() {
        if (minecraft.level == null || minecraft.player == null || !minecraft.level.dimension().location().equals(dimension)) {
            minecraft.setScreen(null); return;
        }
        if (++ticks % 40 == 0) query();
        update();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x70101620); ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        line(g, title, left + 8, top + 8, panelW - 16, ArsenalScreenStyle.TEXT);
        line(g, text("select_hint"), left + 8, top + 25, panelW - 16, ArsenalScreenStyle.TEXT_DIM);
        ArsenalScreenStyle.drawInset(g, left + 6, top + 43, columnW + 4, rows * 24 + 4);
        var entries = entries();
        for (int i = 0; i < Math.min(rows, entries.size()); i++) {
            String entry = entries.get(i).getString("Mode"); int y = top + 45 + i * 24;
            if (entry.equals(mode)) g.fill(left + 7, y, left + columnW + 9, y + 23, 0x604A6970);
            line(g, RealmShaping.name(entry), left + 11, y + 7, columnW - 12, ArsenalScreenStyle.TEXT);
        }
        int right = left + panelW / 2 + 5;
        line(g, RealmShaping.name(mode), right, top + 47, columnW, ArsenalScreenStyle.ACCENT);
        String kind = mode.startsWith("biome:") ? "biome" : mode;
        wrapped(g, text(kind + "_hint"), right, top + 64, columnW, top + 111, ArsenalScreenStyle.TEXT_DIM);
        var state = state(); var quote = state.getCompound("Quote");
        if (quote.hasUUID("Id") && quote.getString("Mode").equals(mode)) {
            BlockPos anchor = BlockPos.of(quote.getLong("Anchor"));
            boolean global = java.util.Set.of("day", "night", "cycle", "clear", "rain", "weather").contains(mode);
            line(g, global ? text("whole_home") : text("area", anchor.getX(), anchor.getZ(), anchor.getY() + 3),
                    right, top + 117, columnW, ArsenalScreenStyle.TEXT);
            Component detail = mode.equals("terrain") ? text("blocks", quote.getInt("Blocks"))
                    : mode.equals("flow") ? text("direction", text(quote.getString("Direction")))
                    : mode.startsWith("biome:") ? text("no_ores") : text("field_area");
            if (!global) line(g, detail, right, top + 130, columnW, ArsenalScreenStyle.TEXT_DIM);
            int y = top + (global ? 134 : 146);
            var costs = quote.getList("Costs", Tag.TAG_COMPOUND);
            if (costs.isEmpty()) line(g, text("free_restore"), right, y, columnW, ArsenalScreenStyle.TEXT_DIM);
            for (Tag value : costs) {
                if (y + 9 > top + panelH - 66) break;
                var cost = (CompoundTag) value;
                line(g, RealmScreen.text("cost", ConquestStorageScreen.name(ResourceLocation.parse(cost.getString("Item"))),
                        cost.getLong("Count"), cost.getLong("Available")), right, y, columnW,
                        cost.getLong("Available") >= cost.getLong("Count") ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.DANGER);
                y += 11;
            }
        } else wrapped(g, text(state.getBoolean("Allowed") ? "quote_hint" : "need_home"), right, top + 121, columnW,
                top + panelH - 66, ArsenalScreenStyle.TEXT_DIM);
        line(g, RealmScreen.text("page", state.getInt("Page") + 1, Math.max(1, state.getInt("Pages"))), left + 43,
                top + panelH - 57, columnW - 68, ArsenalScreenStyle.TEXT_DIM);
        Component status = state.getBoolean("Busy") ? text("working", RealmShaping.name(state.getString("PendingMode")), state.getInt("Progress"), state.getInt("Total"))
                : quote.hasUUID("Id") ? text("expires", quote.getInt("Seconds")) : text("preserve");
        line(g, status, left + 8, top + panelH - 42, panelW - 16, ArsenalScreenStyle.ACCENT);
        super.render(g, mouseX, mouseY, partial);
    }

    private void line(GuiGraphics g, Component text, int x, int y, int width, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), width), x, y, color, false);
    }
    private void wrapped(GuiGraphics g, Component text, int x, int y, int width, int bottom, int color) {
        for (var line : font.split(text, width)) {
            if (y + 9 > bottom) break;
            g.drawString(font, line, x, y, color, false); y += 11;
        }
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = (int) ((y - top - 45) / 24); var entries = entries();
        if (button == 0 && x >= left + 7 && x < left + columnW + 10 && y >= top + 45 && y < top + 45 + rows * 24
                && index < entries.size()) { mode = entries.get(index).getString("Mode"); update(); return true; }
        return super.mouseClicked(x, y, button);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
