package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ClientRealmState;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.WorldPart;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** 凝结仪式：先看前置清单与损失告知，再选世界部分与受益实例，最后由受益人二次确认提交。 */
public final class RealmCondenseScreen extends Screen {
    private final Screen parent;
    private final UUID world;
    private int left, top, panelW, panelH, columnW, ticks, armedAt = -1, instanceIndex;
    private String part = "";
    private ArsenalButton partButton, instanceButton, applyButton, agreeButton, confirmButton, backButton;

    public RealmCondenseScreen(Screen parent, UUID world) {
        super(Component.translatable("gui.arsenalgraft.realm.condense.title"));
        this.parent = parent;
        this.world = world;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.arsenalgraft.realm.condense." + key, args);
    }

    @Override protected void init() {
        panelW = Math.min(460, width - 16); panelH = Math.min(280, height - 16);
        left = (width - panelW) / 2; top = (height - panelH) / 2; columnW = panelW / 2 - 12;
        int row = top + panelH - 48, w = (panelW - 16) / 3;
        partButton = button(left + 8, row, w, "pick_part", () -> {
            var parts = parts();
            if (parts.isEmpty()) return;
            int now = indexOfPart(parts);
            part = parts.get((now + 1) % parts.size()).getString("Id");
            instanceIndex = 0;
        });
        instanceButton = button(left + 8 + w + 4, row, w, "pick_instance", () -> instanceIndex++);
        applyButton = button(left + 8 + (w + 4) * 2, row, w, "apply", this::apply);
        agreeButton = button(left + 8, row + 22, w, "agree", () -> send(Action.REALM_CONDENSE_APPROVE, "", null, approved() ? 0 : 1));
        confirmButton = button(left + 8 + w + 4, row + 22, w, "confirm", this::confirm);
        backButton = button(left + 8 + (w + 4) * 2, row + 22, w, "back", this::onClose);
        query(); update();
    }

    private ArsenalButton button(int x, int y, int w, String key, Runnable action) {
        return addRenderableWidget(ArsenalButton.of(x, y, w, 18, text(key), ignored -> action.run()));
    }

    private CompoundTag state() { return ClientRealmState.get().getCompound("Condense"); }
    private List<CompoundTag> parts() {
        return state().getList("Parts", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(row -> row.getBoolean("Ok")).toList();
    }
    private int indexOfPart(List<CompoundTag> parts) {
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).getString("Id").equals(part)) return i;
        return -1;
    }
    private WorldPart chosenPart() { return WorldPart.ALL.get(part); }

    private List<InstalledModification> instances() {
        WorldPart choice = chosenPart();
        if (choice == null || minecraft == null || minecraft.player == null) return List.of();
        var own = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return Stream.concat(own.getAllModifications().stream(), own.getStoredModifications().stream())
                .filter(mod -> mod.worldPart().isEmpty() && mod.getTemplateId().equals(choice.template())
                        && mod.getLevel() >= choice.minimumLevel())
                .toList();
    }
    private InstalledModification chosenInstance() {
        var list = instances();
        return list.isEmpty() ? null : list.get(Math.floorMod(instanceIndex, list.size()));
    }
    private List<CompoundTag> owners() {
        return state().getList("Owners", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }
    private boolean approved() {
        return minecraft.player != null && owners().stream().anyMatch(row ->
                row.getUUID("Id").equals(minecraft.player.getUUID()) && row.getBoolean("Approved"));
    }
    private boolean isOwner() {
        return minecraft.player != null && owners().stream().anyMatch(row -> row.getUUID("Id").equals(minecraft.player.getUUID()));
    }
    private boolean condensed() { return state().getBoolean("Condensed"); }

    private void apply() {
        InstalledModification mod = chosenInstance();
        if (mod == null || chosenPart() == null) return;
        send(Action.REALM_CONDENSE_TARGET, chosenPart().id(), mod.getSlotId(), 0);
        armedAt = -1;
    }

    private void confirm() {
        if (condensed()) return;
        if (armedAt < 0) {
            armedAt = ticks;
            send(Action.REALM_CONDENSE_ARM, "", null, 1);
            return;
        }
        if (ticks - armedAt < 25) return;
        send(Action.REALM_CONDENSE_COMMIT, "", null, 0);
    }

    private void send(Action action, String key, UUID order, int value) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, value, world, key, 0,
                order == null ? UUID.randomUUID() : order));
    }

    private void query() {
        PacketDistributor.sendToServer(new ConquestActionPacket(Action.REALM_SYNC, 0, world, "condense", 0, UUID.randomUUID()));
    }

    @Override public void tick() {
        if (minecraft.level == null || minecraft.player == null) { minecraft.setScreen(null); return; }
        if (++ticks % 40 == 0) query();
        update();
    }

    private void update() {
        CompoundTag state = state();
        if (state.isEmpty()) {
            partButton.active = instanceButton.active = applyButton.active = false;
            agreeButton.active = confirmButton.active = false;
            return;
        }
        if (part.isEmpty()) part = state.getString("Part");
        if (part.isEmpty() && !parts().isEmpty()) part = parts().getFirst().getString("Id");
        boolean mine = state.getBoolean("Author");
        partButton.active = !condensed();
        instanceButton.active = !condensed() && !instances().isEmpty();
        applyButton.active = !condensed() && chosenPart() != null && chosenInstance() != null;
        agreeButton.active = !condensed() && isOwner();
        confirmButton.active = !condensed() && mine && (armedAt < 0 || ticks - armedAt >= 25);
        confirmButton.setMessage(text(condensed() ? "condensed" : armedAt < 0 ? "confirm" : ticks - armedAt < 25 ? "confirm_wait" : "confirm_again"));
        partButton.setMessage(text("part", chosenPart() == null ? text("no_part") : Component.literal(chosenPart().name())));
        InstalledModification mod = chosenInstance();
        instanceButton.setMessage(text("instance", mod == null ? text("no_instance")
                : Component.literal(mod.getTemplateId().getPath() + " Lv" + mod.getLevel() + " · " + mod.getSlotId().toString().substring(0, 4))));
        agreeButton.setMessage(text(approved() ? "revoke" : "agree"));
        agreeButton.setTooltip(Tooltip.create(text("agree_hint")));
        confirmButton.setTooltip(Tooltip.create(text("confirm_hint")));
        backButton.setMessage(text("back"));
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x70101620);
        ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        CompoundTag state = state();
        g.drawString(font, title, left + 8, top + 8, ArsenalScreenStyle.TEXT, false);
        var selected = ClientRealmState.get().getCompound("Selected");
        if (!selected.isEmpty()) {
            g.drawString(font, RealmScreen.worldName(selected), left + 8, top + 20, ArsenalScreenStyle.ACCENT, false);
            g.drawString(font, text(selected.getBoolean("Condensed") ? "status_condensed" : "status_live"),
                    left + 8, top + 31, selected.getBoolean("Condensed") ? ArsenalScreenStyle.DANGER : ArsenalScreenStyle.TEXT_DIM, false);
        }
        int right = left + panelW / 2 + 2;
        int y = top + 46;
        if (condensed()) {
            y = wrap(g, text("condensed_note"), left + 8, y, columnW, ArsenalScreenStyle.OK, top + panelH - 52);
            y = wrap(g, text("receipt", state.getString("BoundPart"),
                    state.hasUUID("Bound") ? state.getUUID("Bound").toString().substring(0, 8) : "—",
                    state.hasUUID("Result") ? state.getUUID("Result").toString().substring(0, 8) : "—"),
                    left + 8, y + 4, columnW, ArsenalScreenStyle.TEXT, top + panelH - 52);
            wrap(g, text("frozen"), left + 8, y + 4, columnW, ArsenalScreenStyle.DANGER, top + panelH - 52);
            super.render(g, mouseX, mouseY, partial);
            return;
        }
        g.drawString(font, text("checks"), left + 8, y, ArsenalScreenStyle.ACCENT, false);
        y += 12;
        for (Tag entry : state.getList("Checks", Tag.TAG_COMPOUND)) {
            CompoundTag check = (CompoundTag) entry;
            Component line = text("check." + check.getString("Key"));
            if (!check.getString("Detail").isEmpty()) line = line.copy().append(" · " + check.getString("Detail"));
            y = wrap(g, line, left + 8, y, columnW, check.getBoolean("Ok") ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.DANGER, top + panelH - 52);
        }
        int ry = top + 46;
        g.drawString(font, text("warning_title"), right, ry, ArsenalScreenStyle.DANGER, false);
        ry = wrap(g, text("warning"), right, ry + 12, columnW, ArsenalScreenStyle.DANGER, top + panelH - 52);
        ry = wrap(g, text("owners"), right, ry + 4, columnW, ArsenalScreenStyle.ACCENT, top + panelH - 52);
        for (CompoundTag owner : owners()) {
            if (ry > top + panelH - 60) break;
            g.drawString(font, Component.literal(owner.getString("Name")).append(" · ")
                    .append(text(owner.getBoolean("Approved") ? "yes" : "no")), right, ry, ArsenalScreenStyle.TEXT, false);
            ry += 11;
        }
        wrap(g, text("arrangement", chosenPart() == null ? text("no_part") : Component.literal(chosenPart().name()),
                chosenInstance() == null ? text("no_instance") : Component.literal(chosenInstance().getSlotId().toString().substring(0, 8))),
                right, ry + 4, columnW, ArsenalScreenStyle.TEXT, top + panelH - 52);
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

    @Override public void onClose() {
        if (armedAt >= 0) send(Action.REALM_CONDENSE_ARM, "", null, 0);
        minecraft.setScreen(parent);
    }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}
    @Override public boolean isPauseScreen() { return false; }
}
