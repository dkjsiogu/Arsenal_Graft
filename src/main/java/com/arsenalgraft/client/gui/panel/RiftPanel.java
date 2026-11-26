package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** 三类巨构核心共享选址、镇守与节点通行面板。 */
public final class RiftPanel extends ArsenalPanel {
    public RiftPanel(ArsenalTerminalScreen screen) { super(screen); }

    @Override public void init() {
        send(Action.SYNC, 0);
        int controls = x + 162;
        int step = 58;
        button(controls, y + 4, 54, "gui.arsenalgraft.rift_panel.route_flesh", Action.PREVIEW_FLESH, 0);
        button(controls + step, y + 4, 54, "gui.arsenalgraft.rift_panel.route_mech", Action.PREVIEW_MECHANICAL, 0);
        button(controls + step * 2, y + 4, 54, "gui.arsenalgraft.rift_panel.route_magic", Action.PREVIEW_MAGIC, 0);
        button(controls, y + 26, 54, "gui.arsenalgraft.rift_panel.raise_4", Action.HEIGHT, 4);
        button(controls + step, y + 26, 54, "gui.arsenalgraft.rift_panel.lower_4", Action.HEIGHT, -4);
        button(controls + step * 2, y + 26, 54, "gui.arsenalgraft.rift_panel.rotate", Action.ROTATE, 0);
        screen.addWidget(ArsenalButton.of(controls, y + 48, 84, 18,
                Component.translatable("gui.arsenalgraft.rift_panel.confirm_bounds"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestBuildScreen(screen))));
        button(controls + 88, y + 48, 82, "gui.arsenalgraft.rift_panel.dismantle", Action.DISMANTLE, 0);
        button(controls, y + 78, 84, "gui.arsenalgraft.rift_panel.next_stage", Action.CHALLENGE, 0);
        button(controls + 88, y + 78, 82, "gui.arsenalgraft.rift_panel.s1_qualifier", Action.CHALLENGE, 1);
        button(controls, y + 100, 54, "gui.arsenalgraft.rift_panel.abort", Action.ABORT, 0);
        screen.addWidget(ArsenalButton.of(controls + 58, y + 100, 54, 18,
                Component.translatable("gui.arsenalgraft.rift_panel.join_core"), b -> {
                    CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
                    if (core.hasUUID("Owner")) PacketDistributor.sendToServer(new ConquestActionPacket(
                            Action.JOIN, 0, core.getUUID("Owner"), "", 0, UUID.randomUUID()));
                }));
        button(controls + 116, y + 100, 54, "gui.arsenalgraft.rift_panel.leave_party", Action.LEAVE, 0);
        String[] nodeKeys = {
                "gui.arsenalgraft.rift_panel.node_center",
                "gui.arsenalgraft.rift_panel.node_north",
                "gui.arsenalgraft.rift_panel.node_east",
                "gui.arsenalgraft.rift_panel.node_south",
                "gui.arsenalgraft.rift_panel.node_west"
        };
        for (int i = 0; i < nodeKeys.length; i++) button(controls + i * 35, y + 132, 31, nodeKeys[i], Action.TRAVEL, i);
        screen.addWidget(ArsenalButton.of(x, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.rift_panel.storage"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestStorageScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 72, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.realm.entry"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.RealmScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 144, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.rift_panel.sacrifice"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestSacrificeScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 216, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.conquest.entry"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestOwnershipScreen(screen))));
    }

    private void button(int bx, int by, int width, String key, Action action, int value) {
        screen.addWidget(ArsenalButton.of(bx, by, width, 18, Component.translatable(key), b -> send(action, value)));
    }

    private static void send(Action action, int value) { PacketDistributor.sendToServer(ConquestActionPacket.of(action, value)); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawInset(g, x, y, 154, h);
        CompoundTag state = ClientConquestState.snapshot();
        CompoundTag core = state.getCompound("Core");
        DimensionConquest dimension = currentDimension(state);
        int cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.header",
                dimension == null ? 0 : dimension.stage()), y + 6, ArsenalScreenStyle.ACCENT);
        if (dimension != null && Minecraft.getInstance().player != null) {
            int held = dimension.heldUnits(Minecraft.getInstance().player.getUUID());
            cy = line(g, Component.translatable("gui.arsenalgraft.conquest.rift_share", held, dimension.activeUnits()), cy, ArsenalScreenStyle.TEXT);
            for (var contention : ClientConquestState.contentions()) {
                if (!contention.dimension().equals(dimension.dimension())) continue;
                cy = contention.resolved()
                        ? line(g, Component.translatable("gui.arsenalgraft.conquest.rift_contest_settled", contention.opponentName()), cy, ArsenalScreenStyle.OK)
                        : line(g, Component.translatable("gui.arsenalgraft.conquest.rift_contest", contention.opponentName(),
                                (contention.remainingTicks() + 19) / 20), cy, ArsenalScreenStyle.DANGER);
            }
        }
        if (state.contains("HealthFloor") && Minecraft.getInstance().player != null) {
            int floor = state.getInt("HealthFloor"), health = (int) Minecraft.getInstance().player.getMaxHealth();
            cy = line(g, Component.translatable("gui.arsenalgraft.conquest.health_floor", state.getInt("NextStage"), floor, health),
                    cy, health >= floor ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER);
        }
        if (state.getInt("OutputFloor") > 0) {
            int floor = state.getInt("OutputFloor"), output = state.getInt("OutputValue");
            boolean measured = state.getBoolean("OutputMeasured");
            String key = output < 0 ? "gui.arsenalgraft.conquest.output_unmeasured"
                    : measured ? "gui.arsenalgraft.conquest.output_floor_measured" : "gui.arsenalgraft.conquest.output_floor";
            cy = line(g, Component.translatable(key, state.getInt("NextStage"), floor, output), cy,
                    output < 0 ? ArsenalScreenStyle.ACCENT : output >= floor ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER);
        }
        if (!core.isEmpty()) {
            var layout = CoreRecord.loadLayout(core.getCompound("Requested"));
            Component type = Component.translatable(switch (layout.route()) {
                case FLESH -> "gui.arsenalgraft.rift_panel.route_flesh";
                case MECHANICAL -> "gui.arsenalgraft.rift_panel.route_mech";
                case MAGIC -> "gui.arsenalgraft.rift_panel.route_magic";
            });
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_size",
                    type, layout.width(), layout.width(), layout.height()), cy + 3, ArsenalScreenStyle.TEXT);
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_chunks",
                    layout.chunks(), status(core.getString("Status"))), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_center",
                    layout.center().toShortString()), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_placed",
                    core.getInt("PlacedCount")), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_terminal",
                    layout.terminal().width(), layout.terminal().width(), layout.terminal().height()), cy, ArsenalScreenStyle.DANGER);
            if (!core.getString("Problem").isEmpty()) cy = line(g, Component.literal(core.getString("Problem")), cy, ArsenalScreenStyle.DANGER);
        } else {
            cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.no_core_hint"), cy + 5, ArsenalScreenStyle.TEXT_DIM);
        }
        CompoundTag battle = state.getCompound("Battle");
        if (!battle.isEmpty()) {
            cy = line(g, Component.literal(battle.getString("Result")), cy + 4, battle.getBoolean("Won") ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
            if (!battle.getBoolean("Done")) {
                line(g, Component.translatable("gui.arsenalgraft.rift_panel.battle_integrity",
                        battle.getInt("Integrity"), battle.getInt("Elapsed") / 20), cy, ArsenalScreenStyle.TEXT);
            }
        } else if (cy < y + h - 32) {
            line(g, Component.translatable("gui.arsenalgraft.rift_panel.idle_tip"), cy + 5, ArsenalScreenStyle.TEXT_DIM);
        }
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_panel.transit_header"), x + 162, y + 122, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private int line(GuiGraphics g, Component text, int cy, int color) {
        for (var row : font.split(text, 142)) {
            if (cy + 9 > y + h - 3) return cy;
            g.drawString(font, row, x + 6, cy, color, false);
            cy += 11;
        }
        return cy;
    }

    public static DimensionConquest currentDimension(CompoundTag snapshot) {
        for (Tag tag : snapshot.getList("Dimensions", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) tag;
            if (row.getString("Dimension").equals(snapshot.getString("Dimension"))) return DimensionConquest.load(row);
        }
        return null;
    }

    private static Component status(String status) {
        return Component.translatable(switch (status) {
            case "PREVIEW" -> "gui.arsenalgraft.rift_panel.status_preview";
            case "CHECKING" -> "gui.arsenalgraft.rift_panel.status_checking";
            case "WARNING" -> "gui.arsenalgraft.rift_panel.status_warning";
            case "REMOVING" -> "gui.arsenalgraft.rift_panel.status_removing";
            case "CLEARING" -> "gui.arsenalgraft.rift_panel.status_clearing";
            case "BUILDING" -> "gui.arsenalgraft.rift_panel.status_building";
            case "READY" -> "gui.arsenalgraft.rift_panel.status_ready";
            case "BLOCKED" -> "gui.arsenalgraft.rift_panel.status_blocked";
            default -> "gui.arsenalgraft.rift_panel.status_retired";
        });
    }
}
