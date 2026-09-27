package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.ClientRealmState;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.LinkedHashSet;
import java.util.UUID;

/** 抽取通道：储量读数（剩余／已交付／永久失效）、显式上限与本窗额度；抽取与切换都由服务端判定。 */
public final class RealmReserveScreen extends Screen {
    /** 数量档位：始终以服务端下发的单次上限收尾，界面本身发不出超限请求。 */
    private static final long[] LADDER = {1L, 8L, 64L, 256L, 1024L};
    private final Screen parent;
    private final UUID world;
    private int left, top, panelW, panelH, columnW, ticks, amountIndex, resourceIndex, poolPage;
    /** 一屏能画下的原料池行数；render 时按实际高度更新，翻页按钮用它算页数。 */
    private int poolRows = 7;
    private ArsenalButton material, amount, pull, bind, pools, back;

    public RealmReserveScreen(Screen parent, UUID world) {
        super(Component.translatable("gui.arsenalgraft.realm.reserve.title"));
        this.parent = parent;
        this.world = world;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.arsenalgraft.realm.reserve." + key, args);
    }

    @Override protected void init() {
        panelW = Math.min(460, width - 16); panelH = Math.min(280, height - 16);
        left = (width - panelW) / 2; top = (height - panelH) / 2; columnW = panelW / 2 - 12;
        int row = top + panelH - 48, w = (panelW - 16) / 3;
        material = button(left + 8, row, w, "material", () -> resourceIndex++);
        amount = button(left + 8 + w + 4, row, w, "amount", () -> amountIndex++);
        pull = button(left + 8 + (w + 4) * 2, row, w, "pull", this::pull);
        bind = button(left + 8, row + 22, w, "bind", () -> send(Action.REALM_CHANNEL_BIND, "", 0L));
        pools = button(left + 8 + w + 4, row + 22, w, "pool_page", () -> poolPage++);
        back = button(left + 8 + (w + 4) * 2, row + 22, w, "back", this::onClose);
        query(); update();
    }

    private ArsenalButton button(int x, int y, int w, String key, Runnable action) {
        return addRenderableWidget(ArsenalButton.of(x, y, w, 18, text(key), ignored -> action.run()));
    }

    private CompoundTag selected() { return ClientRealmState.get().getCompound("Selected"); }
    private CompoundTag extract() { return selected().getCompound("Extract"); }
    private CompoundTag reserve() { return selected().getCompound("Reserve"); }

    private java.util.List<CompoundTag> materials() {
        return extract().getList("Resources", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    private CompoundTag chosen() {
        var list = materials();
        return list.isEmpty() ? new CompoundTag() : list.get(Math.floorMod(resourceIndex, list.size()));
    }

    private long[] ladder() {
        long limit = Math.max(1L, extract().getLong("Limit"));
        LinkedHashSet<Long> steps = new LinkedHashSet<>();
        for (long value : LADDER) if (value < limit) steps.add(value);
        steps.add(limit);
        return steps.stream().mapToLong(Long::longValue).toArray();
    }

    private long chosenAmount() {
        long[] steps = ladder();
        return steps[Math.floorMod(amountIndex, steps.length)];
    }

    private int poolPages() {
        return Math.max(1, (reserve().getList("Pools", Tag.TAG_COMPOUND).size() + poolRows - 1) / poolRows);
    }

    private void pull() {
        ResourceLocation id = ResourceLocation.tryParse(chosen().getString("Resource"));
        if (id != null) send(Action.REALM_EXTRACT, id.toString(), chosenAmount());
    }

    private void send(Action action, String key, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, world, key, amount, UUID.randomUUID()));
    }

    private void query() {
        PacketDistributor.sendToServer(new ConquestActionPacket(Action.REALM_SYNC, 0, world, "worlds", 0, UUID.randomUUID()));
    }

    @Override public void tick() {
        if (minecraft.level == null || minecraft.player == null) { minecraft.setScreen(null); return; }
        if (++ticks % 40 == 0) query();
        update();
    }

    private void update() {
        CompoundTag extract = extract();
        boolean known = selected().hasUUID("Id");
        boolean stocked = reserve().getBoolean("Registered");
        boolean ready = known && stocked && extract.getBoolean("Own") && !extract.getBoolean("Condensed");
        material.active = ready && !materials().isEmpty();
        amount.active = ready;
        pull.active = ready && !materials().isEmpty();
        bind.active = ready && !extract.getBoolean("Bound");
        var chosen = chosen();
        material.setMessage(text("material", chosen.isEmpty() ? text("none")
                : Component.literal(ConquestStorageScreen.name(ResourceLocation.parse(chosen.getString("Resource"))))));
        amount.setMessage(text("amount", chosenAmount()));
        pull.setMessage(text("pull", chosenAmount()));
        bind.setMessage(text(extract.getBoolean("Bound") ? "bound" : "bind"));
        int pages = poolPages();
        pools.visible = ready && pages > 1;
        pools.active = pools.visible;
        pools.setMessage(text("pool_page", Math.floorMod(poolPage, pages) + 1, pages));
        pools.setTooltip(Tooltip.create(text("pool_page_hint")));
        material.setTooltip(Tooltip.create(text("material_hint")));
        pull.setTooltip(Tooltip.create(text("pull_hint")));
        bind.setTooltip(Tooltip.create(text("bind_hint")));
        amount.setTooltip(Tooltip.create(text("amount_hint")));
        back.setMessage(text("back"));
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x70101620);
        ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        g.drawString(font, title, left + 8, top + 8, ArsenalScreenStyle.TEXT, false);
        if (!selected().isEmpty()) g.drawString(font, RealmScreen.worldName(selected()), left + 8, top + 20,
                ArsenalScreenStyle.ACCENT, false);
        int row = top + panelH - 48, right = left + panelW / 2 + 2;
        CompoundTag reserve = reserve(), extract = extract();
        int y = top + 40;
        if (!reserve.getBoolean("Registered")) {
            y = wrap(g, text("none"), left + 8, y, columnW, ArsenalScreenStyle.DANGER, row - 8);
        } else {
            y = wrap(g, text("total", RealmScreen.compact(reserve.getLong("Remaining")),
                            RealmScreen.compact(reserve.getLong("Delivered")), RealmScreen.compact(reserve.getLong("Voided"))),
                    left + 8, y, columnW, ArsenalScreenStyle.ACCENT, row - 8);
            var poolTags = reserve.getList("Pools", Tag.TAG_COMPOUND);
            poolRows = Math.max(1, (row - 6 - y) / 23);
            int pages = poolPages();
            int page = Math.floorMod(poolPage, pages);
            for (int i = page * poolRows; i < Math.min(poolTags.size(), (page + 1) * poolRows); i++) {
                if (y + 22 > row - 6) break;
                CompoundTag pool = (CompoundTag) poolTags.get(i);
                g.drawString(font, text("pool." + pool.getString("Pool")), left + 8, y, ArsenalScreenStyle.TEXT, false);
                g.drawString(font, text("pool_row", RealmScreen.compact(pool.getLong("Remaining")),
                                RealmScreen.compact(pool.getLong("Delivered")), RealmScreen.compact(pool.getLong("Voided"))),
                        left + 16, y + 11, ArsenalScreenStyle.TEXT_DIM, false);
                y += 23;
            }
        }
        int ry = top + 40;
        CompoundTag chosen = chosen();
        ry = wrap(g, extract.getBoolean("Bound")
                        ? text("channel_here", RealmScreen.worldName(selected())) : text("channel_other"),
                right, ry, columnW, extract.getBoolean("Bound") ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_DIM, row - 8);
        ry = wrap(g, text("limit", extract.getLong("Limit")), right, ry + 2, columnW, ArsenalScreenStyle.TEXT, row - 8);
        ry = wrap(g, text("quota", extract.getLong("Left"), extract.getLong("Used")), right, ry, columnW, ArsenalScreenStyle.TEXT, row - 8);
        ry = wrap(g, text("last", extract.getLong("Last")), right, ry, columnW, ArsenalScreenStyle.TEXT_DIM, row - 8);
        if (!extract.getString("Detail").isEmpty())
            ry = wrap(g, text("refusal", Component.literal(extract.getString("Detail"))), right, ry + 2, columnW,
                    ArsenalScreenStyle.DANGER, row - 8);
        if (!chosen.isEmpty()) ry = wrap(g, text("material_state", Component.literal(ConquestStorageScreen.name(
                        ResourceLocation.parse(chosen.getString("Resource")))), chosen.getString("Category"),
                        RealmScreen.compact(chosen.getLong("Remaining"))), right, ry + 2, columnW, ArsenalScreenStyle.TEXT_DIM, row - 8);
        CompoundTag offline = ClientRealmState.get().getCompound("Offline");
        if (!offline.isEmpty()) wrap(g, text("offline", offline.getLong("Windows"), offline.getLong("Ticks")),
                right, ry + 2, columnW, ArsenalScreenStyle.TEXT_FAINT, row - 8);
        super.render(g, mouseX, mouseY, partial);
    }

    private int wrap(GuiGraphics g, Component text, int x, int y, int width, int color, int limit) {
        for (var line : font.split(text, width)) {
            if (y + 10 > limit) return y;
            g.drawString(font, line, x, y, color, false);
            y += 11;
        }
        return y;
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}
    @Override public boolean isPauseScreen() { return false; }
}
