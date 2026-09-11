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

/** 精确展示损失、实例与共同出资；危险确认使用持续按住，不接受普通单击。 */
public final class ConquestSacrificeScreen extends Screen {
    private final Screen parent;
    private WorldPart part;
    private int instanceIndex, materialIndex, proposalIndex, scroll, held;
    private UUID holding;
    private int left, panelWidth, holdX;
    private int maxScroll;
    private WorldPart quotedPart;
    private List<String> cachedQuotes = List.of();

    public ConquestSacrificeScreen(Screen parent) { super(Component.literal("将世界融入身体")); this.parent = parent; }

    @Override protected void init() {
        quotedPart = null;
        left = Math.max(8, (width - 540) / 2);
        panelWidth = width - left * 2;
        var dimension = ResourceLocation.tryParse(ClientConquestState.snapshot().getString("Dimension"));
        List<WorldPart> parts = WorldPart.ALL.values().stream().filter(value -> value.dimension().equals(dimension)).toList();
        if (part == null && !parts.isEmpty()) part = parts.getFirst();
        for (int i = 0; i < parts.size(); i++) {
            WorldPart choice = parts.get(i);
            button(left + i * (panelWidth / 3), 32, panelWidth / 3 - 4, choice.name(), () -> {
                if (part == choice) proposalIndex++; else { part = choice; proposalIndex = 0; }
                scroll = 0; instanceIndex = 0; cancelHold();
            });
        }
        button(left, 54, panelWidth / 2 - 4, "切换已有实例", () -> { instanceIndex++; cancelHold(); });
        button(left + panelWidth / 2, 54, panelWidth / 2 - 4, "发起此实例的献祭", () -> {
            InstalledModification mod = selectedInstance();
            if (mod != null) send(Action.SACRIFICE_PROPOSE, mod.getSlotId(), part.id(), 0, 0);
        });
        button(left, 76, panelWidth / 2 - 4, "切换出资材料", () -> materialIndex++);
        button(left + panelWidth / 2, 76, panelWidth / 2 - 4, "按下方明确金额出资／撤回", this::pledge);
        button(left, height - 27, 52, "返回", this::onClose);
        button(left + 56, height - 27, 94, "同意／撤回同意", () -> {
            CompoundTag proposal = proposal();
            if (proposal.isEmpty()) return;
            boolean agreed = proposal.getList("Owners", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .anyMatch(person -> person.getUUID("Owner").equals(minecraft.player.getUUID()) && person.getBoolean("Approved"));
            send(Action.SACRIFICE_APPROVE, proposal.getUUID("Id"), "", 0, agreed ? 0 : 1);
        });
        holdX = left + panelWidth - Math.min(180, panelWidth - 158);
    }

    private void button(int x, int y, int w, String title, Runnable action) {
        addRenderableWidget(ArsenalButton.of(x, y, w, 18, Component.literal(title), ignored -> action.run()));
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
            cy = text(g, "世界：" + state.getString("World") + " · " + dimensionName(part.dimension()), cy, ArsenalScreenStyle.ACCENT);
            InstalledModification mod = selectedInstance();
            cy = text(g, "受益实例：" + (mod == null ? "尚无对应已制造实例" : part.template().getPath() + " Lv" + mod.getLevel()
                    + " · " + mod.getId().substring(0, 8)), cy, ArsenalScreenStyle.TEXT);
            cy = text(g, part.reward().replace("该模板激活时", "此改造启用时"), cy, ArsenalScreenStyle.OK);
            String blocks = part.blocks().stream().map(id -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).getName().getString())
                    .collect(java.util.stream.Collectors.joining("、"));
            String entities = part.entities().stream().map(id -> BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).getDescription().getString())
                    .collect(java.util.stream.Collectors.joining("、"));
            cy = text(g, "永久消失：" + blocks + entities, cy, ArsenalScreenStyle.DANGER);
            cy = text(g, "停止新增：" + part.products().stream().map(ResourceLocation::parse).map(this::name)
                    .collect(java.util.stream.Collectors.joining("、")) + "。已获得库存保留；其他维度不受影响。", cy, ArsenalScreenStyle.TEXT_DIM);
            for (var cost : part.costs().entrySet()) {
                long stock = state.getCompound("Stock").getLong(cost.getKey().toString());
                cy = text(g, name(cost.getKey()) + "：" + String.format("%,d", cost.getValue()) + "，本人库存 "
                        + String.format("%,d", stock), cy, stock >= cost.getValue() ? ArsenalScreenStyle.OK : ArsenalScreenStyle.TEXT);
            }
            if (proposal.isEmpty()) {
                cy = text(g, "达到 S6 后发起提案。所有产权人（包括休眠者）均须同意；剩余材料由受益人支付。", cy, ArsenalScreenStyle.TEXT_DIM);
            } else {
                cy = text(g, "提案 " + proposal.getUUID("Id").toString().substring(0, 8) + " · 受益人 "
                        + proposal.getUUID("Beneficiary").toString().substring(0, 8)
                        + (proposal.getBoolean("Valid") ? "" : " · 产权已变化，请重建提案"), cy, ArsenalScreenStyle.ACCENT);
                for (Tag tag : proposal.getList("Owners", Tag.TAG_COMPOUND)) {
                    CompoundTag person = (CompoundTag) tag;
                    cy = text(g, person.getString("Name") + (person.getBoolean("Approved") ? "：已同意" : "：未同意"), cy, ArsenalScreenStyle.TEXT);
                }
                ResourceLocation item = material();
                long own = proposal.getCompound("Pledges").getCompound(minecraft.player.getUUID().toString()).getLong(item.toString());
                cy = text(g, "本次出资选择：" + name(item) + " " + String.format("%,d", own > 0 ? own : contribution(proposal, item))
                        + (own > 0 ? "（点击撤回）" : "（点击提供）"), cy, ArsenalScreenStyle.ACCENT);
                for (var cost : part.costs().entrySet()) {
                    long provided = proposal.getCompound("Pledges").getAllKeys().stream()
                            .mapToLong(owner -> proposal.getCompound("Pledges").getCompound(owner).getLong(cost.getKey().toString())).sum();
                    cy = text(g, name(cost.getKey()) + "：共同提供 " + String.format("%,d", provided)
                            + "；受益人支付 " + String.format("%,d", cost.getValue() - provided), cy, ArsenalScreenStyle.TEXT_DIM);
                }
            }
            cy = text(g, "受影响的制造报价（这些材料将失去本维度的新供应；旧库存及其他维度来源仍可付款）：", cy, ArsenalScreenStyle.ACCENT);
            for (String quote : affectedQuotes()) cy = text(g, quote, cy, ArsenalScreenStyle.TEXT_DIM);
            cy = text(g, "献祭不可撤销。按住右下角 3 秒提交；松开取消。点击相同世界部分可切换共同提案。", cy, ArsenalScreenStyle.DANGER);
        }
        maxScroll = Math.max(0, cy + scroll - (height - 34));
        g.disableScissor();
        g.fill(holdX, height - 27, left + panelWidth, height - 9, 0xFF632828);
        if (held > 0) g.fill(holdX, height - 27, holdX + (left + panelWidth - holdX) * Math.min(held, 60) / 60, height - 9, 0xFFAD4242);
        g.drawCenteredString(font, held > 0 ? "确认献祭 " + Math.min(100, held * 100 / 60) + "%" : "按住 3 秒献祭", (holdX + left + panelWidth) / 2, height - 22, 0xFFFFFF);
    }

    private int text(GuiGraphics g, String text, int y, int color) {
        for (var line : font.split(Component.literal(text), panelWidth - 4)) { g.drawString(font, line, left + 2, y, color, false); y += 11; }
        return y + 4;
    }

    private String name(ResourceLocation id) { return BuiltInRegistries.ITEM.get(id).getDescription().getString(); }

    private List<String> affectedQuotes() {
        if (quotedPart == part) return cachedQuotes;
        java.util.ArrayList<String> quotes = new java.util.ArrayList<>();
        ModificationRegistry.getAllTemplates().stream().sorted(java.util.Comparator.comparing(template -> template.getId().toString()))
                .forEach(template -> {
                    affectedQuote(quotes, template.getDisplayName().getString() + " · 制造", template.getRequirements());
                    for (int level = 2; level <= template.getLevelable().maxLevel(); level++) {
                        affectedQuote(quotes, template.getDisplayName().getString() + " · 升级 Lv" + level,
                                template.getLevelable().requirementsFor(level));
                    }
                });
        quotedPart = part;
        cachedQuotes = quotes.isEmpty() ? List.of("当前改造报价未直接使用这些材料。") : List.copyOf(quotes);
        return cachedQuotes;
    }

    private void affectedQuote(List<String> quotes, String title, java.util.Collection<TemplateRequirement> requirements) {
        String materials = requirements.stream().filter(cost -> part.products().contains(cost.itemId().toString()))
                .map(cost -> name(cost.itemId()) + " ×" + String.format("%,d", cost.count()))
                .collect(java.util.stream.Collectors.joining("、"));
        if (!materials.isEmpty()) quotes.add(title + "：" + materials);
    }

    private String dimensionName(ResourceLocation id) {
        return switch (id.getPath()) { case "overworld" -> "主世界"; case "the_nether" -> "下界"; case "the_end" -> "末地"; default -> id.toString(); };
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
