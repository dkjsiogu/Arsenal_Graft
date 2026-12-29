package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.rift.conquest.ConquestDelivery;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 64 位资源仓库与批量加工界面:左边挑资源,右边看详情、母本定标状态、定数量、执行。 */
public final class ConquestStorageScreen extends ArsenalBaseScreen {
    private enum Page { STOCK, SOURCES, CRAFT }
    private static final long[] AMOUNTS = {1, 8, 64, 4096, 65536, 1048576};
    private static final String[] AMOUNT_LABELS = {"1", "8", "64", "4K", "64K", "1M"};
    private static final int INSET = 12;
    private static final int TAB_Y = 26;
    private static final int BODY_Y = 48;
    private static final int LIST_Y = 70;
    private static final int ROW_H = 20;
    private static final int FOOTER_H = 34;
    private static final int GAP = 8;
    private final Screen parent;
    private Page page = Page.STOCK;
    private int left, top, panelW, panelH, listW, scroll, quantity = 2, variant;
    private int craftQuantity;
    private boolean craftable;
    private boolean refreshRows = true;
    private Object lastSnapshot;
    private final List<Component> craftDetails = new java.util.ArrayList<>();
    private EditBox search;
    private ResourceLocation selected;
    private List<ResourceLocation> rows = List.of();
    private ArsenalButton primary, secondary, mode;
    private final ArsenalButton[] tabs = new ArsenalButton[3];
    private final ArsenalButton[] amounts = new ArsenalButton[AMOUNTS.length];

    public ConquestStorageScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.storage.title"));
        this.parent = parent;
    }

    /** 从行程卡打开相同的仓库和加工入口，仍须玩家查看并点击订单。 */
    public ConquestStorageScreen(Screen parent, ResourceLocation recipe) {
        this(parent);
        if (recipe != null && ConquestCrafting.recipe(recipe) != null) {
            page = Page.CRAFT;
            selected = recipe;
        }
    }

    @Override protected void init() {
        panelW = Math.min(464, width - 16);
        panelH = Math.min(276, height - 16);
        left = (width - panelW) / 2;
        top = (height - panelH) / 2;
        listW = (panelW - INSET * 2 - GAP) / 2;
        String[] keys = {
                "gui.arsenalgraft.storage.tab_stock",
                "gui.arsenalgraft.storage.tab_sources",
                "gui.arsenalgraft.storage.tab_craft"
        };
        for (int i = 0; i < 3; i++) {
            Page next = Page.values()[i];
            tabs[i] = addRenderableWidget(ArsenalButton.of(left + INSET + i * 80, top + TAB_Y, 76, 18,
                    Component.translatable(keys[i]), b -> {
                        page = next; selected = null; scroll = 0; variant = 0; refreshRows = true;
                    }));
        }
        String typed = search == null ? selected == null ? "" : name(display(selected)) : search.getValue();
        search = addRenderableWidget(new EditBox(font, left + INSET + 6, top + BODY_Y + 5, listW - 10, 12,
                Component.translatable("gui.arsenalgraft.storage.search")));
        search.setBordered(false);
        search.setMaxLength(128);
        search.setHint(Component.translatable("gui.arsenalgraft.storage.search_hint"));
        search.setValue(typed);
        search.setResponder(value -> {
            selected = null;
            refreshRows = true;
            scroll = 0;
            variant = 0;
        });
        int actionX = detailX() + 6;
        int actionW = detailW() - 12;
        int bottom = top + panelH - FOOTER_H;
        int pill = (actionW - 4 * (AMOUNTS.length - 1)) / AMOUNTS.length;
        for (int i = 0; i < AMOUNTS.length; i++) {
            int index = i;
            amounts[i] = addRenderableWidget(ArsenalButton.of(actionX + i * (pill + 4), bottom - 66, pill, 16,
                    Component.literal(AMOUNT_LABELS[i]), b -> {
                        if (page == Page.CRAFT) craftQuantity = index;
                        else quantity = index;
                    }));
        }
        mode = addRenderableWidget(ArsenalButton.of(actionX, bottom - 66, actionW, 16, Component.empty(), b -> changeMode()));
        primary = addRenderableWidget(ArsenalButton.primary(actionX, bottom - 45, actionW, 18, Component.empty(), b -> primary()));
        secondary = addRenderableWidget(ArsenalButton.of(actionX, bottom - 23, actionW, 18, Component.empty(), b -> secondary()));
        addRenderableWidget(ArsenalButton.of(left + INSET, top + panelH - 26, 108, 18,
                Component.translatable("gui.arsenalgraft.storage.deposit_common"),
                b -> send(Action.DEPOSIT, null, 0, 0)));
        addRenderableWidget(ArsenalButton.of(left + panelW - INSET - 88, top + panelH - 26, 88, 18,
                Component.translatable(parent instanceof OpeningJourneyScreen ? "gui.arsenalgraft.storage.back_guide"
                        : "gui.arsenalgraft.storage.back"), b -> onClose()));
        PacketDistributor.sendToServer(ConquestActionPacket.of(Action.SYNC));
    }

    private int detailX() { return left + INSET + listW + GAP; }

    private int detailW() { return panelW - INSET * 2 - listW - GAP; }

    private int listH() { return panelH - LIST_Y - FOOTER_H; }

    private int visibleRows() { return Math.max(1, (listH() - 4) / ROW_H); }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x62090D11);
        ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        ArsenalScreenStyle.drawTitleBar(g, font, left, top, panelW, title);
        ArsenalScreenStyle.hLine(g, left + INSET, top + panelH - FOOTER_H + 4, panelW - INSET * 2, ArsenalScreenStyle.LINE);
        if (refreshRows || (page != Page.CRAFT && lastSnapshot != ClientConquestState.snapshot())) {
            lastSnapshot = ClientConquestState.snapshot();
            rows = availableRows();
            refreshRows = false;
        }
        int visible = visibleRows();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        if (rows.isEmpty()) selected = null;
        else if (selected == null || !rows.contains(selected)) selected = rows.getFirst();
        ArsenalScreenStyle.drawCard(g, left + INSET, top + BODY_Y, listW, 18, false);
        if (search.isFocused()) {
            ArsenalScreenStyle.border1px(g, left + INSET, top + BODY_Y, listW, 18, ArsenalScreenStyle.ACCENT);
        }
        renderList(g, mouseX, mouseY, visible);
        craftDetails.clear();
        renderDetail(g);
        updateButtons();
        super.render(g, mouseX, mouseY, partialTick);
        if (!craftDetails.isEmpty() && mouseX >= detailX() && mouseX < detailX() + detailW()
                && mouseY >= top + BODY_Y + 24 && mouseY < top + panelH - FOOTER_H - 70) {
            g.renderComponentTooltip(font, craftDetails, mouseX, mouseY);
        }
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY, int visible) {
        int x = left + INSET, y = top + LIST_Y;
        ArsenalScreenStyle.drawInset(g, x, y, listW, listH());
        if (rows.isEmpty()) {
            ArsenalScreenStyle.drawEmptyState(g, font, x, y, listW, listH(),
                    Component.translatable("gui.arsenalgraft.storage.empty_title").getString(),
                    Component.translatable("gui.arsenalgraft.storage.empty").getString());
            return;
        }
        DimensionConquest currentDim = ClientConquestState.currentDimension();
        int dimStage = currentDim == null ? 0 : currentDim.stage();
        for (int i = 0; i < visible && i + scroll < rows.size(); i++) {
            ResourceLocation id = rows.get(i + scroll);
            ResourceLocation display = display(id);
            int cy = y + 2 + i * ROW_H;
            boolean hovered = mouseX >= x && mouseX < x + listW && mouseY >= cy && mouseY < cy + ROW_H;
            ConquestCatalog.Source src = page == Page.SOURCES ? sourceFor(id) : null;
            int indicator = rowIndicatorColor(display, src, currentDim, dimStage);
            ArsenalScreenStyle.drawListRow(g, x + 2, cy, listW - 8, ROW_H - 1, id.equals(selected), hovered, indicator);
            icon(g, display, x + 6, cy + 2);
            int right = x + listW - 10;
            if (page == Page.STOCK) {
                String amount = number(ClientConquestState.count(id));
                right -= font.width(amount);
                g.drawString(font, amount, right, cy + 6, ArsenalScreenStyle.COPPER, false);
                right -= 6;
            } else if (page == Page.SOURCES && src != null) {
                Component badge = sourceBadge(src, currentDim, dimStage);
                int badgeColor = sourceBadgeColor(src, currentDim, dimStage);
                right -= font.width(badge);
                g.drawString(font, badge, right, cy + 6, badgeColor, false);
                right -= 6;
            }
            g.drawString(font, font.plainSubstrByWidth(name(display), Math.max(24, right - x - 26)), x + 26, cy + 6,
                    ArsenalScreenStyle.TEXT, false);
        }
        ArsenalScreenStyle.drawScrollbar(g, x + listW - 4, y + 2, listH() - 4, scroll * ROW_H, rows.size() * ROW_H);
    }

    private static ConquestCatalog.Source sourceFor(ResourceLocation resource) {
        ConquestCatalog.Source best = null;
        for (ConquestCatalog.Source row : ClientConquestState.sources()) {
            if (!row.resource().equals(resource)) continue;
            if (best == null || row.stage() < best.stage()) best = row;
        }
        return best;
    }

    private static int rowIndicatorColor(ResourceLocation display, ConquestCatalog.Source src,
                                         DimensionConquest dim, int dimStage) {
        if (src != null) {
            return sourceBadgeColor(src, dim, dimStage);
        }
        return ClientConquestState.count(display) > 0 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT_DIM;
    }

    private static Component sourceBadge(ConquestCatalog.Source src, DimensionConquest dim, int dimStage) {
        if (ClientConquestState.producing().contains(src.resource())) {
            return Component.translatable("gui.arsenalgraft.storage.badge_sweeping");
        }
        if (dim != null && dim.exhausted(src)) return Component.translatable("gui.arsenalgraft.storage.exhausted");
        boolean seeded = !src.requiresSample() || (dim != null && dim.isSeeded(src.resource()));
        if (dimStage >= src.stage()) {
            return Component.translatable(seeded
                    ? "gui.arsenalgraft.storage.suspended"
                    : "gui.arsenalgraft.storage.badge_unseeded");
        }
        if (src.requiresSample()) {
            return Component.translatable(seeded
                    ? "gui.arsenalgraft.storage.badge_seeded_stage"
                    : "gui.arsenalgraft.storage.badge_need_sample_stage", src.stage());
        }
        return Component.translatable("gui.arsenalgraft.storage.badge_stage", src.stage());
    }

    private static int sourceBadgeColor(ConquestCatalog.Source src, DimensionConquest dim, int dimStage) {
        if (ClientConquestState.producing().contains(src.resource())) return ArsenalScreenStyle.OK;
        if (dim != null && dim.exhausted(src)) return ArsenalScreenStyle.DANGER;
        boolean seeded = !src.requiresSample() || (dim != null && dim.isSeeded(src.resource()));
        if (dimStage >= src.stage()) {
            return seeded ? ArsenalScreenStyle.TEXT_FAINT : ArsenalScreenStyle.COPPER;
        }
        if (src.requiresSample()) {
            return seeded ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.COPPER;
        }
        return ArsenalScreenStyle.TEXT_FAINT;
    }

    private void renderDetail(GuiGraphics g) {
        int x = detailX(), y = top + BODY_Y, w = detailW(), h = panelH - BODY_Y - FOOTER_H;
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        if (selected == null) {
            ArsenalScreenStyle.drawEmptyState(g, font, x, y, w, h,
                    Component.translatable("gui.arsenalgraft.storage.detail_title").getString(),
                    Component.translatable("gui.arsenalgraft.storage.detail_hint").getString());
            return;
        }
        ResourceLocation display = display(selected);
        icon(g, display, x + 6, y + 6);
        int cy = wrapped(g, Component.literal(name(display)), x + 28, y + 10, w - 34, ArsenalScreenStyle.TEXT);
        cy = Math.max(cy, y + 26) + 2;
        ArsenalScreenStyle.hLine(g, x + 6, cy, w - 12, ArsenalScreenStyle.LINE);
        cy += 5;
        int bottom = y + h - 72;
        if (page == Page.CRAFT) {
            var recipe = ConquestCrafting.recipe(selected);
            long batches = AMOUNTS[craftQuantity];
            var quote = recipe.quote(batches, id -> minecraft.player != null && minecraft.player.isCreative()
                    ? Long.MAX_VALUE : ClientConquestState.countExactWithInventory(id, minecraft.player));
            craftable = quote.affordable();
            cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.craft_total", number(recipe.count() * batches)),
                    x + 6, cy, w - 12, ArsenalScreenStyle.ACCENT);
            for (var line : quote.lines().stream().sorted(Comparator.comparing(ConquestCrafting.Line::enough)).toList()) {
                var options = line.options();
                boolean padding = options.contains(ResourceLocation.withDefaultNamespace("paper"))
                        && options.contains(ResourceLocation.withDefaultNamespace("leather"));
                String label = line.fuel() ? Component.translatable("gui.arsenalgraft.storage.fuels").getString()
                        : padding ? Component.translatable("gui.arsenalgraft.storage.padding").getString()
                        : options.size() > 1 ? Component.translatable("gui.arsenalgraft.storage.choice",
                                name(options.getFirst()), options.size()).getString() : name(options.getFirst());
                String amount = number(line.allocated()) + "/" + number(line.required());
                int color = line.enough() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.COPPER;
                craftDetails.add(Component.literal(label + "  " + amount).withColor(color));
                if (!padding && !line.fuel() && options.size() > 1) {
                    String names = options.stream().limit(8).map(ConquestStorageScreen::name)
                            .collect(java.util.stream.Collectors.joining(" / "));
                    craftDetails.add(Component.literal(names + (options.size() > 8 ? "…" : "")).withColor(ArsenalScreenStyle.TEXT_DIM));
                }
                if (cy > bottom - 10) continue;
                g.drawString(font, font.plainSubstrByWidth(label, Math.max(1, w - 18 - font.width(amount))), x + 6, cy, color, false);
                g.drawString(font, amount, x + w - 6 - font.width(amount), cy, color, false);
                cy += 11;
            }
            return;
        }
        cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.available_quota", number(ClientConquestState.count(selected))),
                x + 6, cy, w - 12, ArsenalScreenStyle.COPPER);
        var source = sourceFor(selected);
        if (source != null) {
            String catKey = switch (source.category()) {
                case LIVING, BOSS -> "gui.arsenalgraft.storage.cat_living";
                case SPECIAL -> "gui.arsenalgraft.storage.cat_special";
                case FLUID -> "gui.arsenalgraft.storage.cat_fluid";
                default -> "gui.arsenalgraft.storage.cat_default";
            };
            cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.source_stage",
                    source.stage(), Component.translatable(catKey)), x + 6, cy + 3, w - 12, ArsenalScreenStyle.TEXT_DIM);
            DimensionConquest dim = ClientConquestState.currentDimension();
            int dimStage = dim == null ? 0 : dim.stage();
            if (cy <= bottom - 10) {
                if (dim != null && !ClientConquestState.producing().contains(selected)
                        && (dim.exhausted(source) || (dimStage >= source.stage()
                        && (!source.requiresSample() || dim.isSeeded(selected))))) {
                    cy = wrapped(g, sourceBadge(source, dim, dimStage),
                            x + 6, cy + 2, w - 12, ArsenalScreenStyle.DANGER);
                } else if (!source.requiresSample()) {
                    cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.seed_auto", source.stage()),
                            x + 6, cy + 2, w - 12, dimStage >= source.stage() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT_FAINT);
                } else if (dim != null && dim.isSeeded(selected)) {
                    cy = wrapped(g, Component.translatable(dimStage >= source.stage()
                                    ? "gui.arsenalgraft.storage.seed_active"
                                    : "gui.arsenalgraft.storage.seed_ready_stage", source.stage()),
                            x + 6, cy + 2, w - 12, dimStage >= source.stage() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
                } else {
                    cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.seed_needed"),
                            x + 6, cy + 2, w - 12, ArsenalScreenStyle.COPPER);
                }
            }
        }
        if (cy <= bottom - 10 && (special("block/") || special("living/"))) {
            wrapped(g, Component.translatable("gui.arsenalgraft.storage.place_hint"), x + 6, cy + 2, w - 12, ArsenalScreenStyle.TEXT_DIM);
        }
    }

    private ResourceLocation display(ResourceLocation id) {
        return page == Page.CRAFT ? ConquestCrafting.recipe(id).output() : id;
    }

    /** 能对应到原版物品或方块的条目画图标;活体、流体这类抽象额度画一枚占位点。 */
    private static void icon(GuiGraphics g, ResourceLocation id, int x, int y) {
        ResourceLocation item = id;
        if (id.getNamespace().equals("arsenalgraft") && id.getPath().contains("/")) {
            item = ResourceLocation.withDefaultNamespace(id.getPath().substring(id.getPath().indexOf('/') + 1));
        }
        ItemStack stack = BuiltInRegistries.ITEM.containsKey(item)
                ? new ItemStack(BuiltInRegistries.ITEM.get(item)) : ItemStack.EMPTY;
        if (stack.isEmpty()) {
            g.fill(x + 5, y + 5, x + 11, y + 11, ArsenalScreenStyle.ACCENT_DIM);
        } else {
            g.renderItem(stack, x, y);
        }
    }

    private List<ResourceLocation> availableRows() {
        var ids = new java.util.LinkedHashSet<ResourceLocation>();
        if (page == Page.CRAFT) ConquestCrafting.recipes().forEach(recipe -> ids.add(recipe.id()));
        else if (page == Page.SOURCES) ClientConquestState.sources().forEach(source -> ids.add(source.resource()));
        else ClientConquestState.snapshot().getCompound("Stock").getAllKeys().forEach(key -> {
            ResourceLocation id = ResourceLocation.parse(key);
            if (ClientConquestState.count(id) > 0) ids.add(id);
        });
        String query = search == null ? "" : search.getValue().strip().toLowerCase(Locale.ROOT);
        return ids.stream().filter(id -> id.toString().contains(query) || display(id).toString().contains(query)
                        || name(display(id)).toLowerCase(Locale.ROOT).contains(query))
                .sorted(Comparator.comparingInt((ResourceLocation id) -> matchRank(query, id, display(id), name(display(id))))
                        .thenComparingInt(id -> page == Page.SOURCES ? sourceOrder(id) : 0)
                        .thenComparing(id -> name(display(id))))
                .toList();
    }

    static int matchRank(String query, ResourceLocation id, ResourceLocation output, String label) {
        if (query.isEmpty()) return 0;
        if (id.toString().equals(query) || id.getPath().equals(query)) return 0;
        if (output.toString().equals(query) || output.getPath().equals(query) || label.equalsIgnoreCase(query)) return 1;
        return 2;
    }

    private static int sourceOrder(ResourceLocation id) {
        ConquestCatalog.Source src = sourceFor(id);
        return src == null ? 99 : src.stage();
    }

    private void updateButtons() {
        primary.active = secondary.active = mode.active = selected != null;
        for (int i = 0; i < tabs.length; i++) tabs[i].setPrimary(page.ordinal() == i);
        boolean variantMode = selected != null && page != Page.CRAFT
                && (special("living/") || special("enchanted/") || special("potion/"));
        mode.visible = variantMode;
        primary.visible = secondary.visible = selected != null;
        for (int i = 0; i < amounts.length; i++) {
            amounts[i].visible = !variantMode && selected != null;
            amounts[i].setPrimary(i == (page == Page.CRAFT ? craftQuantity : quantity));
        }
        Component action = Component.translatable("gui.arsenalgraft.storage.btn_withdraw", number(AMOUNTS[quantity]));
        ConquestCatalog.Source source = selected == null || page == Page.CRAFT ? null : sourceFor(selected);
        DimensionConquest dim = ClientConquestState.currentDimension();
        boolean needsCalibration = source != null && source.requiresSample() && (dim == null || !dim.isSeeded(selected));
        Component second = Component.translatable(needsCalibration
                ? "gui.arsenalgraft.storage.btn_calibrate_sample"
                : "gui.arsenalgraft.storage.btn_deposit_item");
        Component choice = Component.empty();
        if (page == Page.CRAFT) {
            primary.active = selected != null && craftable;
            action = Component.translatable(craftable ? "gui.arsenalgraft.storage.btn_craft"
                    : "gui.arsenalgraft.storage.shortfall", number(AMOUNTS[craftQuantity]));
            long stored = selected == null ? 0 : ClientConquestState.count(display(selected));
            secondary.active = stored > 0;
            second = Component.translatable("gui.arsenalgraft.storage.take_result", number(Math.min(stored, 64L)));
        } else if (special("fluid/")) {
            action = Component.translatable("gui.arsenalgraft.storage.btn_fill_container");
            second = Component.translatable("gui.arsenalgraft.storage.btn_place_fluid");
        } else if (special("block/")) {
            action = Component.translatable("gui.arsenalgraft.storage.btn_place_block");
            second = Component.translatable("gui.arsenalgraft.storage.btn_refresh");
        } else if (special("living/")) {
            action = Component.translatable("gui.arsenalgraft.storage.btn_release_living");
            second = Component.translatable("gui.arsenalgraft.storage.btn_refresh");
            choice = Component.translatable(liveMode()
                    ? "gui.arsenalgraft.storage.btn_living_mode_live"
                    : "gui.arsenalgraft.storage.btn_living_mode_drop");
        } else if (special("enchanted/") || special("potion/")) {
            action = Component.translatable("gui.arsenalgraft.storage.btn_claim_variant");
            second = Component.translatable("gui.arsenalgraft.storage.btn_next_variant");
            var dimSource = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("DimensionSource"));
            var options = ConquestDelivery.variants(selected, dimSource == null ? dimension() : dimSource, minecraft.level.registryAccess());
            if (!options.isEmpty()) {
                variant = Math.floorMod(variant, options.size());
                choice = Component.literal(font.plainSubstrByWidth(Component.translatable((special("enchanted/") ? "enchantment.minecraft." : "item.minecraft.potion.effect.")
                        + options.get(variant).getPath()).getString(), mode.getWidth() - 8));
            } else {
                choice = Component.translatable("gui.arsenalgraft.storage.no_variant_source");
                primary.active = false;
            }
        }
        primary.setMessage(action);
        secondary.setMessage(second);
        mode.setMessage(choice);
    }

    private void primary() {
        if (selected == null) return;
        Action action = page == Page.CRAFT ? Action.CRAFT : special("fluid/") ? Action.FILL
                : special("living/") || special("block/") ? Action.PLACE
                : special("enchanted/") || special("potion/") ? Action.VARIANT : Action.WITHDRAW;
        send(action, selected, variant, AMOUNTS[page == Page.CRAFT ? craftQuantity : quantity]);
    }

    private void secondary() {
        if (selected == null) return;
        if (page == Page.CRAFT) {
            var output = display(selected);
            long amount = Math.min(64L, ClientConquestState.count(output));
            if (amount > 0) send(Action.WITHDRAW, output, 0, amount);
        }
        else if (special("enchanted/") || special("potion/")) variant++;
        else if (special("fluid/")) send(Action.PLACE, selected, 0, 1);
        else if (special("block/") || special("living/")) PacketDistributor.sendToServer(ConquestActionPacket.of(Action.SYNC));
        else send(Action.DEPOSIT, selected, 0, 0);
    }

    private void changeMode() {
        if (special("living/") && page != Page.CRAFT) send(Action.LIVING_MODE, selected, liveMode() ? 0 : 1, 0);
        else if (special("enchanted/") || special("potion/")) variant++;
    }

    private boolean liveMode() {
        String key = dimension() + "|" + selected.getPath().substring(7);
        return ClientConquestState.snapshot().getList("LivingModes", Tag.TAG_STRING).stream().anyMatch(tag -> tag.getAsString().equals(key));
    }

    private boolean special(String prefix) { return selected != null && selected.getNamespace().equals("arsenalgraft") && selected.getPath().startsWith(prefix); }
    private ResourceLocation dimension() { return minecraft.level.dimension().location(); }
    private int wrapped(GuiGraphics g, Component text, int x, int y, int width, int color) {
        for (var row : font.split(text, width)) { g.drawString(font, row, x, y, color, false); y += 10; }
        return y;
    }

    public static String name(ResourceLocation id) {
        String path = id.getPath();
        if (id.getNamespace().equals("arsenalgraft") && path.contains("/")) {
            String name = path.substring(path.indexOf('/') + 1);
            if (path.startsWith("living/")) {
                return Component.translatable("gui.arsenalgraft.storage.name_living",
                        BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.withDefaultNamespace(name)).getDescription()).getString();
            }
            if (path.startsWith("block/")) {
                return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(name)).getName().getString();
            }
            if (path.startsWith("enchanted/")) {
                return Component.translatable("gui.arsenalgraft.storage.name_enchanted",
                        BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(name)).getDescription()).getString();
            }
            if (path.startsWith("fluid/")) {
                return switch (name) {
                    case "water" -> Component.translatable("gui.arsenalgraft.storage.fluid_water").getString();
                    case "lava" -> Component.translatable("gui.arsenalgraft.storage.fluid_lava").getString();
                    case "milk" -> Component.translatable("gui.arsenalgraft.storage.fluid_milk").getString();
                    case "honey" -> Component.translatable("gui.arsenalgraft.storage.fluid_honey").getString();
                    default -> name;
                };
            }
        }
        return BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.get(id).getDescription().getString() : id.getPath();
    }

    private static String number(long value) { return String.format(Locale.ROOT, "%,d", value); }
    private static void send(Action action, ResourceLocation id, int value, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, new UUID(0, 0), id == null ? "" : id.toString(), amount, UUID.randomUUID()));
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        int y = top + LIST_Y;
        if (button == 0 && mx >= left + INSET && mx < left + INSET + listW && my >= y + 2 && my < y + 2 + visibleRows() * ROW_H) {
            int index = scroll + ((int) my - y - 2) / ROW_H;
            if (index < rows.size()) { selected = rows.get(index); variant = 0; return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) sy * 3); return true; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
