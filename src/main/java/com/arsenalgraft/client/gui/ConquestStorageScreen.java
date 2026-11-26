package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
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

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 64 位资源仓库与批量加工界面。 */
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
        super(Component.translatable("gui.arsenalgraft.storage.title"));
        this.parent = parent;
    }

    @Override protected void init() {
        panelW = Math.min(470, width - 16);
        panelH = Math.min(270, height - 16);
        left = (width - panelW) / 2;
        top = (height - panelH) / 2;
        listW = panelW / 2;
        String[] keys = {
                "gui.arsenalgraft.storage.tab_stock",
                "gui.arsenalgraft.storage.tab_sources",
                "gui.arsenalgraft.storage.tab_craft"
        };
        for (int i = 0; i < 3; i++) {
            Page next = Page.values()[i];
            addRenderableWidget(ArsenalButton.of(left + 8 + i * 72, top + 22, 68, 18, Component.translatable(keys[i]), b -> {
                page = next; selected = null; scroll = 0; variant = 0;
            }));
        }
        search = addRenderableWidget(new EditBox(font, left + 8, top + 44, listW - 12, 18,
                Component.translatable("gui.arsenalgraft.storage.search")));
        search.setHint(Component.translatable("gui.arsenalgraft.storage.search_hint"));
        int right = left + listW + 6;
        int rw = panelW - listW - 14;
        primary = addRenderableWidget(ArsenalButton.of(right, top + panelH - 70, rw, 18, Component.empty(), b -> primary()));
        secondary = addRenderableWidget(ArsenalButton.of(right, top + panelH - 48, rw, 18, Component.empty(), b -> secondary()));
        mode = addRenderableWidget(ArsenalButton.of(right, top + panelH - 92, rw, 18, Component.empty(), b -> changeMode()));
        addRenderableWidget(ArsenalButton.of(left + 8, top + panelH - 24, 98, 18,
                Component.translatable("gui.arsenalgraft.storage.deposit_common"),
                b -> send(Action.DEPOSIT, null, 0, 0)));
        addRenderableWidget(ArsenalButton.of(left + 112, top + panelH - 24, 88, 18,
                Component.translatable("gui.arsenalgraft.storage.back"), b -> onClose()));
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
            String suffix = page == Page.STOCK ? " - " + number(ClientConquestState.count(id)) : "";
            ResourceLocation display = page == Page.CRAFT ? ConquestCrafting.recipe(id).output() : id;
            g.drawString(font, font.plainSubstrByWidth(name(display) + suffix, listW - 18), left + 10, cy + 4, ArsenalScreenStyle.TEXT, false);
        }
        int dx = left + listW + 6, rw = panelW - listW - 14;
        if (selected != null) {
            ResourceLocation display = page == Page.CRAFT ? ConquestCrafting.recipe(selected).output() : selected;
            int cy = wrapped(g, Component.literal(name(display)), dx, top + 47, rw, ArsenalScreenStyle.ACCENT);
            if (page == Page.CRAFT) {
                var recipe = ConquestCrafting.recipe(selected);
                cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.craft_output", recipe.count()), dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
                for (var ingredient : recipe.ingredients()) {
                    if (cy > top + panelH - 112) break;
                    Component row = ingredient.options().size() > 1
                            ? Component.translatable("gui.arsenalgraft.storage.craft_ingredient_alt", name(ingredient.options().getFirst()), ingredient.count())
                            : Component.translatable("gui.arsenalgraft.storage.craft_ingredient", name(ingredient.options().getFirst()), ingredient.count());
                    cy = wrapped(g, row, dx, cy, rw, ArsenalScreenStyle.TEXT_DIM);
                }
            } else {
                cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.available_quota", number(ClientConquestState.count(selected))),
                        dx, cy + 3, rw, ArsenalScreenStyle.TEXT);
                var source = ClientConquestState.sources().stream().filter(row -> row.resource().equals(selected)).findFirst().orElse(null);
                if (source != null) {
                    String catKey = switch (source.category()) {
                        case LIVING, BOSS -> "gui.arsenalgraft.storage.cat_living";
                        case SPECIAL -> "gui.arsenalgraft.storage.cat_special";
                        case FLUID -> "gui.arsenalgraft.storage.cat_fluid";
                        default -> "gui.arsenalgraft.storage.cat_default";
                    };
                    cy = wrapped(g, Component.translatable("gui.arsenalgraft.storage.source_stage",
                            source.stage(), Component.translatable(catKey)), dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
                }
                if (special("block/") || special("living/")) {
                    wrapped(g, Component.translatable("gui.arsenalgraft.storage.place_hint"), dx, cy + 3, rw, ArsenalScreenStyle.TEXT_DIM);
                }
            }
        } else {
            wrapped(g, Component.translatable("gui.arsenalgraft.storage.empty"), dx, top + 48, rw, ArsenalScreenStyle.TEXT_DIM);
        }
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
        Component action = Component.translatable("gui.arsenalgraft.storage.btn_withdraw", number(AMOUNTS[quantity]));
        Component second = Component.translatable("gui.arsenalgraft.storage.btn_deposit_item");
        Component choice = Component.translatable("gui.arsenalgraft.storage.btn_quantity", number(AMOUNTS[quantity]));
        if (page == Page.CRAFT) {
            action = Component.translatable("gui.arsenalgraft.storage.btn_craft", number(AMOUNTS[quantity]));
            second = Component.translatable("gui.arsenalgraft.storage.btn_next_recipe");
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
            var source = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("DimensionSource"));
            var options = ConquestDelivery.variants(selected, source == null ? dimension() : source, minecraft.level.registryAccess());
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
        if (button == 0 && mx >= left + 6 && mx < left + listW - 2 && my >= top + 68 && my < top + panelH - 30) {
            int index = scroll + ((int) my - top - 68) / 18;
            if (index < rows.size()) { selected = rows.get(index); variant = 0; return true; }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) sy * 3); return true; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
