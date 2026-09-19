package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.ConquestCatalog;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.rift.conquest.ConquestDelivery;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 64 位资源仓库和批量加工，特殊交付仍扣同一份来源额度。 */
public final class ConquestStorageScreen extends ArsenalBaseScreen {
    private enum Page { STOCK, SOURCES, CRAFT }
    private static final long[] AMOUNTS = {1, 64, 4096, 65536, 1048576};
    private final Screen parent;
    private Page page = Page.STOCK;
    private int left, top, panelW, panelH, listW, scroll, quantity = 1, variant;
    private EditBox search;
    private ResourceLocation selected;
    private List<ResourceLocation> rows = List.of();
    private ArsenalButton primary, secondary, mode;

    public ConquestStorageScreen(Screen parent) {
        super(Component.literal("维度资源仓库"));
        this.parent = parent;
    }

    @Override protected void init() {
        panelW = Math.min(470, width - 16);
        panelH = Math.min(270, height - 16);
        left = (width - panelW) / 2;
        top = (height - panelH) / 2;
        listW = panelW / 2;
        String[] labels = {"我的库存", "维度目录", "批量加工"};
        for (int i = 0; i < 3; i++) {
            Page next = Page.values()[i];
            addRenderableWidget(ArsenalButton.of(left + 8 + i * 72, top + 22, 68, 18, Component.literal(labels[i]), b -> {
                page = next; selected = null; scroll = 0; variant = 0;
            }));
        }
        search = addRenderableWidget(new EditBox(font, left + 8, top + 44, listW - 12, 18, Component.literal("搜索资源")));
        search.setHint(Component.literal("输入名称或 ID"));
        int right = left + listW + 6;
        int rw = panelW - listW - 14;
        primary = addRenderableWidget(ArsenalButton.of(right, top + panelH - 70, rw, 18, Component.empty(), b -> primary()));
        secondary = addRenderableWidget(ArsenalButton.of(right, top + panelH - 48, rw, 18, Component.empty(), b -> secondary()));
        mode = addRenderableWidget(ArsenalButton.of(right, top + panelH - 92, rw, 18, Component.empty(), b -> changeMode()));
        addRenderableWidget(ArsenalButton.of(left + 8, top + panelH - 24, 98, 18, Component.literal("存入普通材料"),
                b -> send(Action.DEPOSIT, null, 0, 0)));
        addRenderableWidget(ArsenalButton.of(left + 112, top + panelH - 24, 88, 18, Component.literal("返回镇守"), b -> onClose()));
        PacketDistributor.sendToServer(ConquestActionPacket.of(Action.SYNC));
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x60101418);
        ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        g.drawString(font, title, left + 8, top + 7, ArsenalScreenStyle.TEXT, false);
        rows = availableRows();
        int visible = Math.max(1, (panelH - 98) / 18);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        if (selected == null && !rows.isEmpty()) selected = rows.getFirst();
        ArsenalScreenStyle.drawInset(g, left + 6, top + 66, listW - 8, panelH - 96);
        for (int i = 0; i < visible && i + scroll < rows.size(); i++) {
            ResourceLocation id = rows.get(i + scroll);
            int cy = top + 68 + i * 18;
            if (id.equals(selected)) g.fill(left + 7, cy, left + listW - 3, cy + 17, 0x603A6267);
            String suffix = page == Page.STOCK ? " · " + number(ClientConquestState.count(id)) : "";
            ResourceLocation display = page == Page.CRAFT ? ConquestCrafting.recipe(id).output() : id;
            g.drawString(font, font.plainSubstrByWidth(name(display) + suffix, listW - 18), left + 10, cy + 4, ArsenalScreenStyle.TEXT, false);
        }
        int dx = left + listW + 6, rw = panelW - listW - 14;
        if (selected != null) {
            ResourceLocation display = page == Page.CRAFT ? ConquestCrafting.recipe(selected).output() : selected;
            int cy = wrapped(g, name(display), dx, top + 47, rw, ArsenalScreenStyle.ACCENT);
            if (page == Page.CRAFT) {
                var recipe = ConquestCrafting.recipe(selected);
                cy = wrapped(g, "每批产出 " + recipe.count() + "；原料：", dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
                for (var ingredient : recipe.ingredients()) {
                    if (cy > top + panelH - 112) break;
                    cy = wrapped(g, name(ingredient.options().getFirst()) + " ×" + ingredient.count()
                            + (ingredient.options().size() > 1 ? "（可替换）" : ""), dx, cy, rw, ArsenalScreenStyle.TEXT_DIM);
                }
            } else {
                cy = wrapped(g, "可用额度 " + number(ClientConquestState.count(selected)), dx, cy + 3, rw, ArsenalScreenStyle.TEXT);
                var source = ClientConquestState.sources().stream().filter(row -> row.resource().equals(selected)).findFirst().orElse(null);
                if (source != null) cy = wrapped(g, "S" + source.stage() + " 开放 · " + switch (source.category()) {
                    case LIVING, BOSS -> "活体与本物种掉落互斥"; case SPECIAL -> "空对象，不附赠内容";
                    case FLUID -> "桶当量，容器需自备"; default -> "持续供给，余数保留";
                }, dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
                if (special("block/") || special("living/")) wrapped(g, "面向六格内的目标位置后放置／释放。", dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
            }
        } else wrapped(g, "暂无条目。完成首场镇守，或存入背包里的普通材料。", dx, top + 48, rw, ArsenalScreenStyle.TEXT_DIM);
        updateButtons();
        super.render(g, mouseX, mouseY, partialTick);
    }

    private List<ResourceLocation> availableRows() {
        var ids = new java.util.LinkedHashSet<ResourceLocation>();
        if (page == Page.CRAFT) ConquestCrafting.recipes().forEach(recipe -> ids.add(recipe.id()));
        else if (page == Page.SOURCES) ClientConquestState.sources().forEach(source -> ids.add(source.resource()));
        else ClientConquestState.snapshot().getCompound("Stock").getAllKeys().forEach(key -> {
            ResourceLocation id = ResourceLocation.parse(key);
            if (ClientConquestState.count(id) > 0) ids.add(id);
        });
        String query = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT);
        return ids.stream().filter(id -> id.toString().contains(query) || name(page == Page.CRAFT
                        ? ConquestCrafting.recipe(id).output() : id).toLowerCase(Locale.ROOT).contains(query))
                .sorted(Comparator.comparing(id -> name(page == Page.CRAFT ? ConquestCrafting.recipe(id).output() : id))).toList();
    }

    private void updateButtons() {
        primary.active = secondary.active = mode.active = selected != null;
        String action = "领取 ×" + number(AMOUNTS[quantity]);
        String second = "存入该材料";
        String choice = "数量：" + number(AMOUNTS[quantity]);
        if (page == Page.CRAFT) { action = "加工 " + number(AMOUNTS[quantity]) + " 批"; second = "查看下一配方"; }
        else if (special("fluid/")) { action = "装入自备容器"; second = "放置一份流体"; }
        else if (special("block/")) { action = "放置自然对象"; second = "刷新库存"; }
        else if (special("living/")) { action = "释放一只活体"; second = "刷新库存"; choice = liveMode() ? "供给：活体（切换）" : "供给：掉落（切换）"; }
        else if (special("enchanted/") || special("potion/")) {
            action = "领取选定成品"; second = "下一个合法结果";
            var source = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("DimensionSource"));
            var options = ConquestDelivery.variants(selected, source == null ? dimension() : source, minecraft.level.registryAccess());
            if (!options.isEmpty()) {
                variant = Math.floorMod(variant, options.size());
                choice = font.plainSubstrByWidth(Component.translatable((special("enchanted/") ? "enchantment.minecraft." : "item.minecraft.potion.effect.")
                        + options.get(variant).getPath()).getString(), mode.getWidth() - 8);
            } else { choice = "此维度没有该成品来源"; primary.active = false; }
        }
        primary.setMessage(Component.literal(action));
        secondary.setMessage(Component.literal(second));
        mode.setMessage(Component.literal(choice));
    }

    private void primary() {
        if (selected == null) return;
        Action action = page == Page.CRAFT ? Action.CRAFT : special("fluid/") ? Action.FILL
                : special("living/") || special("block/") ? Action.PLACE
                : special("enchanted/") || special("potion/") ? Action.VARIANT : Action.WITHDRAW;
        send(action, selected, variant, AMOUNTS[quantity]);
    }

    private void secondary() {
        if (selected == null) return;
        if (page == Page.CRAFT) { int index = rows.indexOf(selected); if (!rows.isEmpty()) selected = rows.get((index + 1) % rows.size()); }
        else if (special("enchanted/") || special("potion/")) variant++;
        else if (special("fluid/")) send(Action.PLACE, selected, 0, 1);
        else if (special("block/") || special("living/")) PacketDistributor.sendToServer(ConquestActionPacket.of(Action.SYNC));
        else send(Action.DEPOSIT, selected, 0, 0);
    }

    private void changeMode() {
        if (special("living/") && page != Page.CRAFT) send(Action.LIVING_MODE, selected, liveMode() ? 0 : 1, 0);
        else if (special("enchanted/") || special("potion/")) variant++;
        else quantity = (quantity + 1) % AMOUNTS.length;
    }

    private boolean liveMode() {
        String key = dimension() + "|" + selected.getPath().substring(7);
        return ClientConquestState.snapshot().getList("LivingModes", Tag.TAG_STRING).stream().anyMatch(tag -> tag.getAsString().equals(key));
    }

    private boolean special(String prefix) { return selected != null && selected.getNamespace().equals("arsenalgraft") && selected.getPath().startsWith(prefix); }
    private ResourceLocation dimension() { return minecraft.level.dimension().location(); }
    private int wrapped(GuiGraphics g, String text, int x, int y, int width, int color) {
        for (var row : font.split(Component.literal(text), width)) { g.drawString(font, row, x, y, color, false); y += 10; }
        return y;
    }

    public static String name(ResourceLocation id) {
        String path = id.getPath();
        if (id.getNamespace().equals("arsenalgraft") && path.contains("/")) {
            String name = path.substring(path.indexOf('/') + 1);
            if (path.startsWith("living/")) return BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.withDefaultNamespace(name)).getDescription().getString() + "（活体）";
            if (path.startsWith("block/")) return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(name)).getName().getString();
            if (path.startsWith("enchanted/")) return "附魔·" + BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(name)).getDescription().getString();
            if (path.startsWith("fluid/")) return switch (name) { case "water" -> "水"; case "lava" -> "熔岩"; case "milk" -> "牛奶"; case "honey" -> "蜂蜜"; default -> name; };
        }
        return BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.get(id).getDescription().getString() : id.getPath();
    }

    private static String number(long value) { return String.format(Locale.ROOT, "%,d", value); }
    private static void send(Action action, ResourceLocation id, int value, long amount) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, new UUID(0, 0), id == null ? "" : id.toString(), amount, UUID.randomUUID()));
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= left + 6 && mx < left + listW - 2 && my >= top + 68 && my < top + panelH - 30) {
            int index = scroll + ((int) my - top - 68) / 18;
            if (index < rows.size()) { selected = rows.get(index); variant = 0; return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) sy * 3); return true; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
