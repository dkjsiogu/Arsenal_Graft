package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.WorldPart;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** 展示世界献祭损失、受益实例与共同出资；危险确认使用持续按住。 */
public final class ConquestSacrificeScreen extends Screen {
    private final Screen parent;
    private WorldPart part;
    private int instanceIndex, materialIndex, proposalIndex, scroll, held;
    private UUID holding;
    private int left, panelWidth, holdX;
    private int maxScroll;
    private WorldPart quotedPart;
    private List<Component> cachedQuotes = List.of();

    public ConquestSacrificeScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.sacrifice.title"));
        this.parent = parent;
    }

    @Override protected void init() {
        quotedPart = null;
        left = Math.max(8, (width - 540) / 2);
        panelWidth = width - left * 2;
        var dimension = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("Dimension"));
        List<WorldPart> parts = WorldPart.ALL.values().stream().filter(value -> value.dimension().equals(dimension)).toList();
        if (part == null && !parts.isEmpty()) part = parts.getFirst();
        for (int i = 0; i < parts.size(); i++) {
            WorldPart choice = parts.get(i);
            button(left + i * (panelWidth / 3), 32, panelWidth / 3 - 4, Component.literal(choice.name()), () -> {
                if (part == choice) proposalIndex++; else { part = choice; proposalIndex = 0; }
                scroll = 0; instanceIndex = 0; cancelHold();
            });
        }
        button(left, 54, panelWidth / 2 - 4, Component.translatable("gui.arsenalgraft.sacrifice.switch_instance"),
                () -> { instanceIndex++; cancelHold(); });
        button(left + panelWidth / 2, 54, panelWidth / 2 - 4, Component.translatable("gui.arsenalgraft.sacrifice.propose"), () -> {
            InstalledModification mod = selectedInstance();
            if (mod != null) send(Action.SACRIFICE_PROPOSE, mod.getSlotId(), part.id(), 0, 0);
        });
        button(left, 76, panelWidth / 2 - 4, Component.translatable("gui.arsenalgraft.sacrifice.switch_material"), () -> materialIndex++);
        button(left + panelWidth / 2, 76, panelWidth / 2 - 4, Component.translatable("gui.arsenalgraft.sacrifice.pledge_toggle"), this::pledge);
        button(left, height - 27, 52, Component.translatable("gui.arsenalgraft.sacrifice.back"), this::onClose);
        button(left + 56, height - 27, 94, Component.translatable("gui.arsenalgraft.sacrifice.approve_toggle"), () -> {
            CompoundTag proposal = proposal();
            if (proposal.isEmpty()) return;
            boolean agreed = proposal.getList("Owners", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .anyMatch(person -> person.getUUID("Owner").equals(minecraft.player.getUUID()) && person.getBoolean("Approved"));
            send(Action.SACRIFICE_APPROVE, proposal.getUUID("Id"), "", 0, agreed ? 0 : 1);
        });
        holdX = left + panelWidth - Math.min(180, panelWidth - 158);
    }

    private void button(int x, int y, int w, Component title, Runnable action) {
        addRenderableWidget(ArsenalButton.of(x, y, w, 18, title, ignored -> action.run()));
    }

    private InstalledModification selectedInstance() {
        if (part == null || minecraft.player == null) return null;
        var own = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var instances = Stream.concat(own.getAllModifications().stream(), own.getStoredModifications().stream())
                .filter(mod -> mod.getTemplateId().equals(part.template()) && mod.worldPart().isEmpty()).toList();
        return instances.isEmpty() ? null : instances.get(Math.floorMod(instanceIndex, instances.size()));
    }

    private CompoundTag proposal() {
        if (part == null) return new CompoundTag();
        var proposals = ClientConquestState.snapshot().getList("Sacrifices", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast).filter(row -> row.getString("Part").equals(part.id())).toList();
        return proposals.isEmpty() ? new CompoundTag() : proposals.get(Math.floorMod(proposalIndex, proposals.size()));
    }

    private ResourceLocation material() { return part.costs().keySet().stream().toList().get(Math.floorMod(materialIndex, part.costs().size())); }

    private long contribution(CompoundTag proposal, ResourceLocation item) {
        long provided = proposal.getCompound("Pledges").getAllKeys().stream()
                .mapToLong(owner -> proposal.getCompound("Pledges").getCompound(owner).getLong(item.toString())).sum();
        long stock = ClientConquestState.snapshot().getCompound("Stock").getLong(item.toString());
        return Math.min(stock, Math.max(0, part.costs().get(item) - provided));
    }

    private void pledge() {
        CompoundTag proposal = proposal();
        if (proposal.isEmpty() || proposal.getUUID("Beneficiary").equals(minecraft.player.getUUID())) return;
        ResourceLocation item = material();
        long own = proposal.getCompound("Pledges").getCompound(minecraft.player.getUUID().toString()).getLong(item.toString());
        send(Action.SACRIFICE_PLEDGE, proposal.getUUID("Id"), item.toString(), own > 0 ? 0 : contribution(proposal, item), 0);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF010141A);
        g.drawString(font, title, left, 12, ArsenalScreenStyle.TEXT, false);
        super.render(g, mouseX, mouseY, partialTick);
        int cy = 102 - scroll;
        g.enableScissor(left, 99, left + panelWidth, height - 34);
        if (part != null) {
            CompoundTag state = ClientConquestState.snapshot(), proposal = proposal();
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.world_header",
                    state.getString("World"), dimensionName(part.dimension())), cy, ArsenalScreenStyle.ACCENT);
            InstalledModification mod = selectedInstance();
            Component targetText = mod == null
                    ? Component.translatable("gui.arsenalgraft.sacrifice.no_instance")
                    : Component.literal(part.template().getPath() + " Lv" + mod.getLevel() + " - " + mod.getId().substring(0, 8));
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.beneficiary_instance", targetText), cy, ArsenalScreenStyle.TEXT);
            cy = text(g, Component.literal(part.reward()), cy, ArsenalScreenStyle.OK);
            String sep = Component.translatable("gui.arsenalgraft.common.list_sep").getString();
            String blocks = part.blocks().stream().map(id -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).getName().getString())
                    .collect(java.util.stream.Collectors.joining(sep));
            String entities = part.entities().stream().map(id -> BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).getDescription().getString())
                    .collect(java.util.stream.Collectors.joining(sep));
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.permanent_loss", blocks + entities), cy, ArsenalScreenStyle.DANGER);
            String products = part.products().stream().map(ResourceLocation::parse).map(this::name)
                    .collect(java.util.stream.Collectors.joining(sep));
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.stop_supply", products), cy, ArsenalScreenStyle.TEXT_DIM);
            for (var cost : part.costs().entrySet()) {
                long stock = state.getCompound("Stock").getLong(cost.getKey().toString());
                cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.cost_row",
                        name(cost.getKey()), String.format("%,d", cost.getValue()), String.format("%,d", stock)),
                        cy, stock >= cost.getValue() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT);
            }
            if (proposal.isEmpty()) {
                cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.propose_hint"), cy, ArsenalScreenStyle.TEXT_DIM);
            } else {
                String propKey = proposal.getBoolean("Valid")
                        ? "gui.arsenalgraft.sacrifice.proposal_valid"
                        : "gui.arsenalgraft.sacrifice.proposal_invalid";
                cy = text(g, Component.translatable(propKey,
                        proposal.getUUID("Id").toString().substring(0, 8),
                        proposal.getUUID("Beneficiary").toString().substring(0, 8)), cy, ArsenalScreenStyle.ACCENT);
                for (Tag tag : proposal.getList("Owners", Tag.TAG_COMPOUND)) {
                    CompoundTag person = (CompoundTag) tag;
                    cy = text(g, Component.translatable(person.getBoolean("Approved")
                                    ? "gui.arsenalgraft.sacrifice.owner_approved"
                                    : "gui.arsenalgraft.sacrifice.owner_pending",
                            person.getString("Name")), cy, ArsenalScreenStyle.TEXT);
                }
                ResourceLocation item = material();
                long own = proposal.getCompound("Pledges").getCompound(minecraft.player.getUUID().toString()).getLong(item.toString());
                cy = text(g, Component.translatable(own > 0
                                ? "gui.arsenalgraft.sacrifice.pledge_withdraw"
                                : "gui.arsenalgraft.sacrifice.pledge_offer",
                        name(item), String.format("%,d", own > 0 ? own : contribution(proposal, item))),
                        cy, ArsenalScreenStyle.ACCENT);
                for (var cost : part.costs().entrySet()) {
                    long provided = proposal.getCompound("Pledges").getAllKeys().stream()
                            .mapToLong(owner -> proposal.getCompound("Pledges").getCompound(owner).getLong(cost.getKey().toString())).sum();
                    cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.pledge_summary",
                            name(cost.getKey()), String.format("%,d", provided), String.format("%,d", cost.getValue() - provided)),
                            cy, ArsenalScreenStyle.TEXT_DIM);
                }
            }
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.affected_quotes_header"), cy, ArsenalScreenStyle.ACCENT);
            for (Component quote : affectedQuotes()) cy = text(g, quote, cy, ArsenalScreenStyle.TEXT_DIM);
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.irreversible_hint"), cy, ArsenalScreenStyle.DANGER);
        }
        maxScroll = Math.max(0, cy + scroll - (height - 34));
        g.disableScissor();
        g.fill(holdX, height - 27, left + panelWidth, height - 9, 0xFF632828);
        if (held > 0) g.fill(holdX, height - 27, holdX + (left + panelWidth - holdX) * Math.min(held, 60) / 60, height - 9, 0xFFAD4242);
        Component holdLabel = held > 0
                ? Component.translatable("gui.arsenalgraft.sacrifice.hold_progress", Math.min(100, held * 100 / 60))
                : Component.translatable("gui.arsenalgraft.sacrifice.hold_prompt");
        g.drawCenteredString(font, holdLabel, (holdX + left + panelWidth) / 2, height - 22, 0xFFFFFF);
    }

    private int text(GuiGraphics g, Component text, int y, int color) {
        for (var line : font.split(text, panelWidth - 4)) { g.drawString(font, line, left + 2, y, color, false); y += 11; }
        return y + 4;
    }

    private String name(ResourceLocation id) { return BuiltInRegistries.ITEM.get(id).getDescription().getString(); }

    private List<Component> affectedQuotes() {
        if (quotedPart == part) return cachedQuotes;
        java.util.ArrayList<Component> quotes = new java.util.ArrayList<>();
        ModificationRegistry.getAllTemplates().stream().sorted(java.util.Comparator.comparing(template -> template.getId().toString()))
                .forEach(template -> {
                    affectedQuote(quotes, Component.translatable("gui.arsenalgraft.sacrifice.quote_craft",
                            template.getDisplayName()), template.getRequirements());
                    for (int level = 2; level <= template.getLevelable().maxLevel(); level++) {
                        affectedQuote(quotes, Component.translatable("gui.arsenalgraft.sacrifice.quote_upgrade",
                                template.getDisplayName(), level), template.getLevelable().requirementsFor(level));
                    }
                });
        quotedPart = part;
        cachedQuotes = quotes.isEmpty()
                ? List.of(Component.translatable("gui.arsenalgraft.sacrifice.no_affected_quotes"))
                : List.copyOf(quotes);
        return cachedQuotes;
    }

    private void affectedQuote(List<Component> quotes, Component title, java.util.Collection<TemplateRequirement> requirements) {
        String sep = Component.translatable("gui.arsenalgraft.common.list_sep").getString();
        String materials = requirements.stream().filter(cost -> part.products().contains(cost.itemId().toString()))
                .map(cost -> name(cost.itemId()) + " x" + String.format("%,d", cost.count()))
                .collect(java.util.stream.Collectors.joining(sep));
        if (!materials.isEmpty()) {
            quotes.add(Component.translatable("gui.arsenalgraft.sacrifice.quote_row", title, materials));
        }
    }

    private Component dimensionName(ResourceLocation id) {
        return switch (id.getPath()) {
            case "overworld" -> Component.translatable("gui.arsenalgraft.dim.overworld");
            case "the_nether" -> Component.translatable("gui.arsenalgraft.dim.nether");
            case "the_end" -> Component.translatable("gui.arsenalgraft.dim.end");
            default -> Component.literal(id.toString());
        };
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && x >= holdX && x < left + panelWidth && y >= height - 27 && y < height - 9) {
            CompoundTag proposal = proposal();
            if (!proposal.isEmpty() && proposal.getUUID("Beneficiary").equals(minecraft.player.getUUID())) {
                holding = proposal.getUUID("Id"); held = 1;
                send(Action.SACRIFICE_ARM, holding, "", 0, 1);
            }
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public void tick() {
        if (holding == null) return;
        if (proposal().isEmpty()) { cancelHold(); return; }
        held++;
        if (held >= 60 && held % 5 == 0) send(Action.SACRIFICE_COMMIT, holding, "", 0, 0);
    }

    @Override public boolean mouseReleased(double x, double y, int button) { cancelHold(); return super.mouseReleased(x, y, button); }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (vertical * 24))); return true;
    }
    private void cancelHold() { if (holding != null) send(Action.SACRIFICE_ARM, holding, "", 0, 0); holding = null; held = 0; }
    @Override public void onClose() { cancelHold(); minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
    private static void send(Action action, UUID target, String key, long amount, int value) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, target, key, amount, UUID.randomUUID()));
    }
}
