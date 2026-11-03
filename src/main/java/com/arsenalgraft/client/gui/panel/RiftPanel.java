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

/** 三类核心共享一套选址、征服和交通操作。 */
public final class RiftPanel extends ArsenalPanel {
    public RiftPanel(ArsenalTerminalScreen screen) { super(screen); }

    @Override public void init() {
        send(Action.SYNC, 0);
        int controls = x + 162;
        int step = 58;
        button(controls, y + 4, 54, "血肉", Action.PREVIEW_FLESH, 0);
        button(controls + step, y + 4, 54, "机械", Action.PREVIEW_MECHANICAL, 0);
        button(controls + step * 2, y + 4, 54, "魔法", Action.PREVIEW_MAGIC, 0);
        button(controls, y + 26, 54, "抬高 4", Action.HEIGHT, 4);
        button(controls + step, y + 26, 54, "降低 4", Action.HEIGHT, -4);
        button(controls + step * 2, y + 26, 54, "旋转", Action.ROTATE, 0);
        screen.addWidget(ArsenalButton.of(controls, y + 48, 84, 18, Component.literal("确认侵占范围"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestBuildScreen(screen))));
        button(controls + 88, y + 48, 82, "停止并拆除", Action.DISMANTLE, 0);
        button(controls, y + 78, 84, "下一阶段", Action.CHALLENGE, 0);
        button(controls + 88, y + 78, 82, "S1 资格战", Action.CHALLENGE, 1);
        button(controls, y + 100, 54, "结束挑战", Action.ABORT, 0);
        screen.addWidget(ArsenalButton.of(controls + 58, y + 100, 54, 18, Component.literal("加入此核心"), b -> {
            CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
            if (core.hasUUID("Owner")) PacketDistributor.sendToServer(new ConquestActionPacket(
                    Action.JOIN, 0, core.getUUID("Owner"), "", 0, UUID.randomUUID()));
        }));
        button(controls + 116, y + 100, 54, "退出组队", Action.LEAVE, 0);
        String[] nodes = {"中枢", "北", "东", "南", "西"};
        for (int i = 0; i < nodes.length; i++) button(controls + i * 35, y + 132, 31, nodes[i], Action.TRAVEL, i);
        screen.addWidget(ArsenalButton.of(x, screen.footerY(), 68, 18, Component.literal("资源仓库"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestStorageScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 72, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.realm.entry"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.RealmScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 144, screen.footerY(), 68, 18, Component.literal("世界献祭"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestSacrificeScreen(screen))));
        screen.addWidget(ArsenalButton.of(x + 216, screen.footerY(), 68, 18,
                Component.translatable("gui.arsenalgraft.conquest.entry"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestOwnershipScreen(screen))));
    }

    private void button(int bx, int by, int width, String label, Action action, int value) {
        screen.addWidget(ArsenalButton.of(bx, by, width, 18, Component.literal(label), b -> send(action, value)));
    }

    private static void send(Action action, int value) { PacketDistributor.sendToServer(ConquestActionPacket.of(action, value)); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ArsenalScreenStyle.drawInset(g, x, y, 154, h);
        CompoundTag state = ClientConquestState.snapshot();
        CompoundTag core = state.getCompound("Core");
        DimensionConquest dimension = currentDimension(state);
        int cy = line(g, "维度征服 · S" + (dimension == null ? 0 : dimension.stage()), y + 6, ArsenalScreenStyle.ACCENT);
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
            String type = switch (layout.route()) { case FLESH -> "血肉"; case MECHANICAL -> "机械"; case MAGIC -> "魔法"; };
            cy = line(g, type + "核心 · " + layout.width() + "×" + layout.width() + "×" + layout.height(), cy + 3, ArsenalScreenStyle.TEXT);
            cy = line(g, layout.chunks() + " 个区块 · " + status(core.getString("Status")), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, "中心 " + layout.center().toShortString(), cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, "已展开 " + core.getInt("PlacedCount") + " 块", cy, ArsenalScreenStyle.TEXT_DIM);
            cy = line(g, "终局 " + layout.terminal().width() + "×" + layout.terminal().width() + "×" + layout.terminal().height()
                    + " · 请勿在旁安家", cy, ArsenalScreenStyle.DANGER);
            if (!core.getString("Problem").isEmpty()) cy = line(g, core.getString("Problem"), cy, ArsenalScreenStyle.DANGER);
        } else {
            cy = line(g, "放置种核并右键，预览终局范围。核心会毁灭周边地形与建筑，请勿在旁安家。", cy + 5, ArsenalScreenStyle.TEXT_DIM);
        }
        CompoundTag battle = state.getCompound("Battle");
        if (!battle.isEmpty()) {
            cy = line(g, battle.getString("Result"), cy + 4, battle.getBoolean("Won") ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
            if (!battle.getBoolean("Done")) {
                line(g, "核心 " + battle.getInt("Integrity") + "/100 · " + battle.getInt("Elapsed") / 20 + " 秒", cy, ArsenalScreenStyle.TEXT);
            }
        } else if (cy < y + h - 32) {
            line(g, "每档赢一次，永久扫荡。交通需靠近节点，用时 2 秒。", cy + 5, ArsenalScreenStyle.TEXT_DIM);
        }
        g.drawString(font, "核心通行", x + 162, y + 122, ArsenalScreenStyle.TEXT_DIM, false);
    }

    private int line(GuiGraphics g, String text, int cy, int color) {
        for (var row : font.split(Component.literal(text), 142)) {
            if (cy + 9 > y + h - 3) return cy;
            g.drawString(font, row, x + 6, cy, color, false);
            cy += 11;
        }
        return cy;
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

    private static String status(String status) {
        return switch (status) {
            case "PREVIEW" -> "预览"; case "CHECKING" -> "核对选址"; case "WARNING" -> "撤离倒计时";
            case "REMOVING" -> "移除旧构件"; case "CLEARING" -> "毁灭清场";
            case "BUILDING" -> "展开中"; case "READY" -> "就绪"; case "BLOCKED" -> "受阻"; default -> "已拆除";
        };
    }
}
