package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.ClientModificationCatalog;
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

/** 展示世界献祭损失、受益实例与共同出资:左侧读清代价,右侧按顺序操作;危险确认使用持续按住。 */
public final class ConquestSacrificeScreen extends ArsenalSubScreen {
    private static final int ACTION_W = 124;
    private static final int PART_H = 18;
    private static final int BACK_W = 100;
    private WorldPart part;
    private int instanceIndex, materialIndex, proposalIndex, scroll, held;
    private UUID holding;
    private int maxScroll;
    private WorldPart quotedPart;
    private List<Component> cachedQuotes = List.of();
    private final java.util.Map<WorldPart, ArsenalButton> partButtons = new java.util.LinkedHashMap<>();
    private ArsenalButton instanceBtn, proposeBtn, materialBtn, pledgeBtn, approveBtn;

    public ConquestSacrificeScreen(Screen parent) {
        super(Component.translatable("gui.arsenalgraft.sacrifice.title"), parent);
    }

    @Override protected void init() {
        quotedPart = null;
        layoutPanel();
        partButtons.clear();
        var dimension = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("Dimension"));
        List<WorldPart> parts = WorldPart.ALL.values().stream().filter(value -> value.dimension().equals(dimension)).toList();
        if (part == null && !parts.isEmpty()) part = parts.getFirst();
        int count = Math.max(1, parts.size());
        int partW = (contentW() - (count - 1) * 4) / count;
        for (int i = 0; i < parts.size(); i++) {
            WorldPart choice = parts.get(i);
            partButtons.put(choice, button(contentX() + i * (partW + 4), contentY(), partW, Component.literal(choice.name()), () -> {
                if (part == choice) proposalIndex++; else { part = choice; proposalIndex = 0; }
                scroll = 0; instanceIndex = 0; cancelHold();
            }));
        }
        int ax = contentX() + contentW() - ACTION_W;
        int ay = contentY() + PART_H + 6;
        instanceBtn = button(ax, ay, ACTION_W, Component.translatable("gui.arsenalgraft.sacrifice.switch_instance"),
                () -> { instanceIndex++; cancelHold(); });
        proposeBtn = button(ax, ay + 22, ACTION_W, Component.translatable("gui.arsenalgraft.sacrifice.propose"), () -> {
            InstalledModification mod = selectedInstance();
            if (mod != null) send(Action.SACRIFICE_PROPOSE, mod.getSlotId(), part.id(), 0, 0);
        });
        materialBtn = button(ax, ay + 52, ACTION_W, Component.translatable("gui.arsenalgraft.sacrifice.switch_material"),
                () -> materialIndex++);
        pledgeBtn = button(ax, ay + 74, ACTION_W, Component.translatable("gui.arsenalgraft.sacrifice.pledge_toggle"), this::pledge);
        approveBtn = button(ax, ay + 96, ACTION_W, Component.translatable("gui.arsenalgraft.sacrifice.approve_toggle"), () -> {
            CompoundTag proposal = proposal();
            if (proposal.isEmpty()) return;
            boolean agreed = proposal.getList("Owners", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .anyMatch(person -> person.getUUID("Owner").equals(minecraft.player.getUUID()) && person.getBoolean("Approved"));
            send(Action.SACRIFICE_APPROVE, proposal.getUUID("Id"), "", 0, agreed ? 0 : 1);
        });
        button(contentX(), footerY(), BACK_W, Component.translatable("gui.arsenalgraft.sacrifice.back"), this::onClose);
    }

    private ArsenalButton button(int x, int y, int w, Component title, Runnable action) {
        return addRenderableWidget(ArsenalButton.of(x, y, w, 18, title, ignored -> action.run()));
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

    private void refreshButtons() {
        partButtons.forEach((choice, button) -> button.setPrimary(choice == part));
        CompoundTag proposal = proposal();
        boolean mine = !proposal.isEmpty() && proposal.getUUID("Beneficiary").equals(minecraft.player.getUUID());
        boolean instance = selectedInstance() != null;
        instanceBtn.active = instance;
        proposeBtn.active = instance;
        proposeBtn.setPrimary(instance && proposal.isEmpty());
        materialBtn.active = !proposal.isEmpty();
        pledgeBtn.active = !proposal.isEmpty() && !mine;
        approveBtn.active = !proposal.isEmpty();
    }

    private int holdX() { return contentX() + BACK_W + GAP; }

    private int holdW() { return contentW() - BACK_W - GAP; }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refreshButtons();
        drawFrame(g);
        int x = contentX(), y = contentY() + PART_H + 6;
        int w = contentW() - ACTION_W - GAP, h = contentY() + contentH() - y;
        ArsenalScreenStyle.drawInset(g, x, y, w, h);
        g.enableScissor(x + 2, y + 2, x + w - 4, y + h - 2);
        int cy = renderDetails(g, x + 6, y + 6 - scroll, w - 14);
        g.disableScissor();
        int content = cy + scroll - y;
        maxScroll = Math.max(0, content - h);
        ArsenalScreenStyle.drawScrollbar(g, x + w - 3, y + 2, h - 4, scroll, content);
        CompoundTag proposal = proposal();
        boolean mine = !proposal.isEmpty() && proposal.getUUID("Beneficiary").equals(minecraft.player.getUUID());
        Component holdLabel = held > 0
                ? Component.translatable("gui.arsenalgraft.sacrifice.hold_progress", Math.min(100, held * 100 / 60))
                : Component.translatable("gui.arsenalgraft.sacrifice.hold_prompt");
        drawHoldBar(g, holdX(), footerY(), holdW(), 18, mine, held / 60.0F, holdLabel);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private int renderDetails(GuiGraphics g, int x, int cy, int w) {
        if (part == null) return cy;
        CompoundTag state = ClientConquestState.snapshot(), proposal = proposal();
        cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.world_header",
                state.getString("World"), dimensionName(part.dimension())), x, cy, w, ArsenalScreenStyle.ACCENT);
        InstalledModification mod = selectedInstance();
        Component targetText = mod == null
                ? Component.translatable("gui.arsenalgraft.sacrifice.no_instance")
                : Component.literal(ClientModificationCatalog.displayName(part.template()) + " Lv" + mod.getLevel()
                        + " - " + mod.getId().substring(0, 8));
        cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.beneficiary_instance", targetText), x, cy, w, ArsenalScreenStyle.TEXT);
        cy = text(g, Component.literal(part.reward()), x, cy, w, ArsenalScreenStyle.OK);
        String sep = Component.translatable("gui.arsenalgraft.common.list_sep").getString();
        String blocks = part.blocks().stream().map(id -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).getName().getString())
                .collect(java.util.stream.Collectors.joining(sep));
        String entities = part.entities().stream().map(id -> BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).getDescription().getString())
                .collect(java.util.stream.Collectors.joining(sep));
        cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.permanent_loss", blocks + entities), x, cy, w, ArsenalScreenStyle.DANGER);
        String products = part.products().stream().map(ResourceLocation::parse).map(this::name)
                .collect(java.util.stream.Collectors.joining(sep));
        cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.stop_supply", products), x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        for (var cost : part.costs().entrySet()) {
            long stock = state.getCompound("Stock").getLong(cost.getKey().toString());
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.cost_row",
                    name(cost.getKey()), String.format("%,d", cost.getValue()), String.format("%,d", stock)),
                    x, cy, w, stock >= cost.getValue() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT);
        }
        cy = renderProposal(g, proposal, x, cy, w);
        cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.affected_quotes_header"), x, cy, w, ArsenalScreenStyle.ACCENT);
        for (Component quote : affectedQuotes()) cy = text(g, quote, x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        return text(g, Component.translatable("gui.arsenalgraft.sacrifice.irreversible_hint"), x, cy, w, ArsenalScreenStyle.DANGER);
    }

    private int renderProposal(GuiGraphics g, CompoundTag proposal, int x, int cy, int w) {
        if (proposal.isEmpty()) {
            return text(g, Component.translatable("gui.arsenalgraft.sacrifice.propose_hint"), x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        }
        String propKey = proposal.getBoolean("Valid")
                ? "gui.arsenalgraft.sacrifice.proposal_valid"
                : "gui.arsenalgraft.sacrifice.proposal_invalid";
        cy = text(g, Component.translatable(propKey,
                proposal.getUUID("Id").toString().substring(0, 8), beneficiaryName(proposal)), x, cy, w, ArsenalScreenStyle.ACCENT);
        for (Tag tag : proposal.getList("Owners", Tag.TAG_COMPOUND)) {
            CompoundTag person = (CompoundTag) tag;
            cy = text(g, Component.translatable(person.getBoolean("Approved")
                            ? "gui.arsenalgraft.sacrifice.owner_approved"
                            : "gui.arsenalgraft.sacrifice.owner_pending",
                    com.arsenalgraft.api.LocalText.decode(person.getString("Name"))), x, cy, w, ArsenalScreenStyle.TEXT);
        }
        ResourceLocation item = material();
        long own = proposal.getCompound("Pledges").getCompound(minecraft.player.getUUID().toString()).getLong(item.toString());
        cy = text(g, Component.translatable(own > 0
                        ? "gui.arsenalgraft.sacrifice.pledge_withdraw"
                        : "gui.arsenalgraft.sacrifice.pledge_offer",
                name(item), String.format("%,d", own > 0 ? own : contribution(proposal, item))),
                x, cy, w, ArsenalScreenStyle.COPPER);
        for (var cost : part.costs().entrySet()) {
            long provided = proposal.getCompound("Pledges").getAllKeys().stream()
                    .mapToLong(owner -> proposal.getCompound("Pledges").getCompound(owner).getLong(cost.getKey().toString())).sum();
            cy = text(g, Component.translatable("gui.arsenalgraft.sacrifice.pledge_summary",
                    name(cost.getKey()), String.format("%,d", provided), String.format("%,d", cost.getValue() - provided)),
                    x, cy, w, ArsenalScreenStyle.TEXT_DIM);
        }
        return cy;
    }

    /** 受益人本身也是产权人时用其名字;否则只有编号可用。 */
    private static Component beneficiaryName(CompoundTag proposal) {
        UUID beneficiary = proposal.getUUID("Beneficiary");
        return proposal.getList("Owners", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(person -> person.getUUID("Owner").equals(beneficiary))
                .findFirst().map(person -> com.arsenalgraft.api.LocalText.decode(person.getString("Name")))
                .orElseGet(() -> Component.literal(beneficiary.toString().substring(0, 8)));
    }

    private int text(GuiGraphics g, Component text, int x, int y, int w, int color) {
        return wrapped(g, text, x, y, w, Integer.MAX_VALUE, color) + 4;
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

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && x >= holdX() && x < holdX() + holdW() && y >= footerY() && y < footerY() + 18) {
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
    @Override public void onClose() { cancelHold(); super.onClose(); }
    private static void send(Action action, UUID target, String key, long amount, int value) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, target, key, amount, UUID.randomUUID()));
    }
}
