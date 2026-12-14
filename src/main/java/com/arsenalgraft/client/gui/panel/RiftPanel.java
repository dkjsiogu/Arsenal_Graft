package com.arsenalgraft.client.gui.panel;

import net.minecraft.Util;
import net.minecraft.client.gui.components.Button;
import com.arsenalgraft.client.ClientRealmState;
import com.arsenalgraft.client.gui.ArsenalScreenStyle;
import com.arsenalgraft.client.gui.ArsenalTerminalScreen;
import com.arsenalgraft.client.gui.ClientTextUtil;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import com.arsenalgraft.rift.conquest.CoreRecord;
import com.arsenalgraft.rift.conquest.ConquestCombat;
import com.arsenalgraft.rift.conquest.DimensionConquest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import net.minecraft.client.gui.screens.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 三类巨构核心共享选址、镇守与节点通行面板:左栏看状态,右栏按「选址 → 镇守 → 通行」排动作。 */
public final class RiftPanel extends ArsenalPanel {
    private static final long DISMANTLE_CONFIRM_MS = 3000;
    private static final int LEFT_W = 178;
    private static final int GAP = 8;
    private static final int COL_GAP = 4;
    private static final int BTN_H = 18;
    private static final int PROGRESS_H = 34;
    private static final int CONDITIONS_H = 52;
    private static final int SUMMARY_H = 29;
    private static final int STAGES = 6;
    private static final int SITE_Y = 0;
    private static final int DEFENSE_Y = 80;
    private static final int TRANSIT_Y = 136;
    private static final Action[] ROUTES = {Action.PREVIEW_FLESH, Action.PREVIEW_MECHANICAL, Action.PREVIEW_MAGIC};
    private static final String[] ROUTE_KEYS = {
            "gui.arsenalgraft.rift_panel.route_flesh",
            "gui.arsenalgraft.rift_panel.route_mech",
            "gui.arsenalgraft.rift_panel.route_magic"
    };
    private static final int[] ROUTE_COLORS = {0xFFD06068, ArsenalScreenStyle.ACCENT, ArsenalScreenStyle.MAGIC_ACCENT};

    private final Button[] routeBtns = new Button[3];
    private final List<Button> ownCoreBtns = new ArrayList<>(4);
    private final List<Button> nodeBtns = new ArrayList<>(5);
    private ArsenalButton confirmBtn;
    private ArsenalButton nextBtn;
    private Button qualifierBtn;
    private Button abortBtn;
    private Button joinBtn;
    private Button dismantleBtn;
    private Button realmBtn;
    private long dismantleArmedAt;

    public RiftPanel(ArsenalTerminalScreen screen) { super(screen); }

    @Override public void init() {
        send(Action.SYNC, 0);
        send(Action.REALM_SYNC, 0);
        ownCoreBtns.clear();
        nodeBtns.clear();
        dismantleArmedAt = 0;
        int rx = rightX();
        int third = (rightW() - COL_GAP * 2) / 3;
        int wide = third * 2 + COL_GAP;
        int lastX = rx + (third + COL_GAP) * 2;
        int lastW = rx + rightW() - lastX;

        for (int i = 0; i < ROUTES.length; i++) {
            int bx = rx + i * (third + COL_GAP);
            routeBtns[i] = button(bx, y + SITE_Y + 11, i == 2 ? lastW : third, ROUTE_KEYS[i], ROUTES[i], 0);
        }
        ownCoreBtns.add(button(rx, y + SITE_Y + 33, third, "gui.arsenalgraft.rift_panel.raise_4", Action.HEIGHT, 4));
        ownCoreBtns.add(button(rx + third + COL_GAP, y + SITE_Y + 33, third,
                "gui.arsenalgraft.rift_panel.lower_4", Action.HEIGHT, -4));
        ownCoreBtns.add(button(lastX, y + SITE_Y + 33, lastW, "gui.arsenalgraft.rift_panel.rotate", Action.ROTATE, 0));
        confirmBtn = screen.addWidget(ArsenalButton.of(rx, y + SITE_Y + 55, wide, BTN_H,
                Component.translatable("gui.arsenalgraft.rift_panel.confirm_bounds"),
                b -> Minecraft.getInstance().setScreen(new com.arsenalgraft.client.gui.ConquestBuildScreen(screen))));
        dismantleBtn = screen.addWidget(ArsenalButton.of(lastX, y + SITE_Y + 55, lastW, BTN_H,
                Component.translatable("gui.arsenalgraft.rift_panel.dismantle"), b -> pressDismantle(),
                ArsenalScreenStyle.DANGER));

        nextBtn = screen.addWidget(ArsenalButton.of(rx, y + DEFENSE_Y + 11, wide, BTN_H,
                Component.translatable("gui.arsenalgraft.rift_panel.next_stage"), b -> send(Action.CHALLENGE, 0)));
        qualifierBtn = button(lastX, y + DEFENSE_Y + 11, lastW, "gui.arsenalgraft.rift_panel.s1_qualifier", Action.CHALLENGE, 1);
        abortBtn = button(rx, y + DEFENSE_Y + 33, third, "gui.arsenalgraft.rift_panel.abort", Action.ABORT, 0);
        joinBtn = screen.addWidget(ArsenalButton.of(rx + third + COL_GAP, y + DEFENSE_Y + 33, third, BTN_H,
                Component.translatable("gui.arsenalgraft.rift_panel.join_core"), b -> {
                    CompoundTag core = ClientConquestState.snapshot().getCompound("Core");
                    if (core.hasUUID("Owner")) PacketDistributor.sendToServer(new ConquestActionPacket(
                            Action.JOIN, 0, core.getUUID("Owner"), "", 0, UUID.randomUUID()));
                }));
        button(lastX, y + DEFENSE_Y + 33, lastW, "gui.arsenalgraft.rift_panel.leave_party", Action.LEAVE, 0);

        String[] nodeKeys = {
                "gui.arsenalgraft.rift_panel.node_center",
                "gui.arsenalgraft.rift_panel.node_north",
                "gui.arsenalgraft.rift_panel.node_east",
                "gui.arsenalgraft.rift_panel.node_south",
                "gui.arsenalgraft.rift_panel.node_west"
        };
        int node = (rightW() - COL_GAP * 4) / 5;
        for (int i = 0; i < nodeKeys.length; i++) {
            int bx = rx + i * (node + COL_GAP);
            nodeBtns.add(button(bx, y + TRANSIT_Y + 11, i == 4 ? rx + rightW() - bx : node, nodeKeys[i], Action.TRAVEL, i));
        }

        footerButton(0, "gui.arsenalgraft.rift_panel.storage",
                () -> new com.arsenalgraft.client.gui.ConquestStorageScreen(screen));
        footerButton(1, "gui.arsenalgraft.rift_panel.sacrifice",
                () -> new com.arsenalgraft.client.gui.ConquestSacrificeScreen(screen));
        footerButton(2, "gui.arsenalgraft.conquest.entry",
                () -> new com.arsenalgraft.client.gui.ConquestOwnershipScreen(screen));
        realmBtn = footerButton(3, "gui.arsenalgraft.realm.entry",
                () -> new com.arsenalgraft.client.gui.RealmScreen(screen));
        realmBtn.visible = false;
        refreshButtons();
    }

    private Button footerButton(int slot, String key, Supplier<Screen> target) {
        return screen.addWidget(ArsenalButton.of(x + slot * 76, screen.footerY(), 72, ArsenalScreenStyle.BUTTON_H,
                Component.translatable(key), b -> Minecraft.getInstance().setScreen(target.get())));
    }

    private Button button(int bx, int by, int width, String key, Action action, int value) {
        return screen.addWidget(ArsenalButton.of(bx, by, width, BTN_H, Component.translatable(key), b -> send(action, value)));
    }

    private int rightX() { return x + LEFT_W + GAP; }

    private int rightW() { return w - LEFT_W - GAP; }

    /** 拆核会立刻开始回收构件,第一下只上膛,三秒内再点一下才执行。 */
    private void pressDismantle() {
        long now = Util.getMillis();
        if (dismantleArmedAt != 0 && now - dismantleArmedAt <= DISMANTLE_CONFIRM_MS) {
            dismantleArmedAt = 0;
            send(Action.DISMANTLE, 0);
            return;
        }
        dismantleArmedAt = now;
    }

    /** 按当前核心与战斗状态决定哪些按钮可点、哪一枚是主行动。 */
    private void refreshButtons() {
        CompoundTag state = ClientConquestState.snapshot();
        CompoundTag core = state.getCompound("Core");
        CompoundTag battle = state.getCompound("Battle");
        var player = Minecraft.getInstance().player;
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        boolean hasCore = !core.isEmpty();
        boolean mine = hasCore && player != null && core.hasUUID("Owner") && core.getUUID("Owner").equals(player.getUUID());
        boolean ready = hasCore && core.getString("Status").equals("READY");
        for (Button route : routeBtns) route.active = !fighting;
        for (Button own : ownCoreBtns) own.active = mine && !fighting;
        confirmBtn.active = mine && !fighting;
        confirmBtn.setPrimary(mine && core.getString("Status").equals("PREVIEW"));
        dismantleBtn.active = mine && !fighting;
        nextBtn.active = mine && ready && !fighting;
        nextBtn.setPrimary(nextBtn.active);
        qualifierBtn.active = mine && ready && !fighting;
        abortBtn.active = fighting && mine;
        joinBtn.active = hasCore && !mine && !fighting;
        for (Button node : nodeBtns) node.active = ready;
        boolean armed = dismantleArmedAt != 0 && Util.getMillis() - dismantleArmedAt <= DISMANTLE_CONFIRM_MS;
        dismantleBtn.setMessage(Component.translatable(armed
                ? "gui.arsenalgraft.rift_panel.dismantle_confirm" : "gui.arsenalgraft.rift_panel.dismantle"));
        realmBtn.visible = ownsRealm();
    }

    /** 自有维度已封存:只对已经拥有或受邀进入过的玩家保留入口。 */
    private static boolean ownsRealm() {
        var level = Minecraft.getInstance().level;
        if (level != null && level.dimension().location().getPath().startsWith("realm/")) return true;
        CompoundTag realm = ClientRealmState.get();
        return realm.hasUUID("Home") || "worlds".equals(realm.getString("View"))
                && !realm.getList("Entries", Tag.TAG_COMPOUND).isEmpty();
    }

    private static void send(Action action, int value) { PacketDistributor.sendToServer(ConquestActionPacket.of(action, value)); }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refreshButtons();
        CompoundTag state = ClientConquestState.snapshot();
        DimensionConquest dimension = ClientConquestState.currentDimension();
        renderProgress(g, dimension);
        int conditionsY = y + PROGRESS_H + 4;
        renderConditions(g, state, conditionsY);
        int coreY = conditionsY + CONDITIONS_H + 4;
        renderCore(g, state, dimension, coreY, y + h - coreY);
        renderSummary(g, state, dimension, y + h - SUMMARY_H);
        renderActionColumn(g, state);
    }

    private void renderProgress(GuiGraphics g, DimensionConquest dimension) {
        ArsenalScreenStyle.drawCard(g, x, y, LEFT_W, PROGRESS_H, false);
        int stage = dimension == null ? 0 : dimension.stage();
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_panel.header", stage),
                x + 6, y + 6, ArsenalScreenStyle.TEXT, false);
        var player = Minecraft.getInstance().player;
        if (dimension != null && player != null) {
            Component share = Component.translatable("gui.arsenalgraft.conquest.rift_share",
                    dimension.heldUnits(player.getUUID()), dimension.activeUnits());
            g.drawString(font, share, x + LEFT_W - 6 - font.width(share), y + 6, ArsenalScreenStyle.TEXT_FAINT, false);
        }
        int pipW = (LEFT_W - 12 - (STAGES - 1) * 3) / STAGES;
        for (int i = 0; i < STAGES; i++) {
            int px = x + 6 + i * (pipW + 3);
            g.fill(px, y + 22, px + pipW, y + 27, i < stage ? ArsenalScreenStyle.OK
                    : i == stage ? ArsenalScreenStyle.COPPER : ArsenalScreenStyle.LINE);
        }
    }

    private void renderConditions(GuiGraphics g, CompoundTag state, int cy) {
        ArsenalScreenStyle.drawCard(g, x, cy, LEFT_W, CONDITIONS_H, false);
        int next = Math.max(1, state.getInt("NextStage"));
        g.drawString(font, Component.translatable("gui.arsenalgraft.rift_panel.conditions", next),
                x + 6, cy + 5, ArsenalScreenStyle.ACCENT, false);
        var player = Minecraft.getInstance().player;
        if (state.contains("HealthFloor") && player != null) {
            float health = player.getMaxHealth();
            int floor = state.getInt("HealthFloor");
            requirement(g, cy + 17, "gui.arsenalgraft.rift_panel.stat_health",
                    health, floor, ConquestCombat.displayHealth(health, floor));
        }
        if (state.getInt("OutputFloor") > 0) {
            requirement(g, cy + 34, state.getBoolean("OutputMeasured")
                            ? "gui.arsenalgraft.rift_panel.stat_output_peak" : "gui.arsenalgraft.rift_panel.stat_output",
                    state.getInt("OutputValue"), state.getInt("OutputFloor"));
        }
    }

    /** 一行门槛:名称、当前/要求、达成进度条;负值表示这套构筑还没测过。 */
    private void requirement(GuiGraphics g, int cy, String key, int value, int floor) {
        requirement(g, cy, key, value, floor, Integer.toString(value));
    }

    private void requirement(GuiGraphics g, int cy, String key, double value, int floor, String displayedValue) {
        boolean unknown = value < 0;
        boolean met = !unknown && value >= floor;
        int color = unknown ? ArsenalScreenStyle.COPPER : met ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER;
        g.drawString(font, Component.translatable(key), x + 6, cy, ArsenalScreenStyle.TEXT_DIM, false);
        Component amount = unknown
                ? Component.translatable("gui.arsenalgraft.rift_panel.stat_unmeasured", floor)
                : Component.literal(displayedValue + " / " + floor);
        g.drawString(font, amount, x + LEFT_W - 6 - font.width(amount), cy, color, false);
        ArsenalScreenStyle.drawProgressBar(g, x + 6, cy + 10, LEFT_W - 12, 4,
                unknown || floor <= 0 ? 0 : (float) value / floor, color);
    }

    private void renderCore(GuiGraphics g, CompoundTag state, DimensionConquest dimension, int top, int height) {
        ArsenalScreenStyle.drawInset(g, x, top, LEFT_W, height);
        int bottom = top + height - SUMMARY_H - 2;
        int cy = top + 5;
        CompoundTag battle = state.getCompound("Battle");
        if (!battle.isEmpty()) {
            cy = line(g, com.arsenalgraft.api.LocalText.decode(battle.getString("Result")), cy, bottom,
                    battle.getBoolean("Won") ? ArsenalScreenStyle.OK : ArsenalScreenStyle.ACCENT);
            if (!battle.getBoolean("Done")) {
                int integrity = battle.getInt("Integrity");
                cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.battle_integrity",
                        integrity, battle.getInt("Elapsed") / 20), cy, bottom, ArsenalScreenStyle.TEXT);
                ArsenalScreenStyle.drawProgressBar(g, x + 6, cy, LEFT_W - 12, 5, integrity / 100.0F,
                        integrity > 35 ? ArsenalScreenStyle.OK : ArsenalScreenStyle.DANGER);
                cy += 9;
            }
        }
        if (dimension != null) {
            for (var contention : ClientConquestState.contentions()) {
                if (!contention.dimension().equals(dimension.dimension())) continue;
                cy = contention.resolved()
                        ? line(g, Component.translatable("gui.arsenalgraft.conquest.rift_contest_settled",
                                contention.opponentName()), cy, bottom, ArsenalScreenStyle.OK)
                        : line(g, Component.translatable("gui.arsenalgraft.conquest.rift_contest", contention.opponentName(),
                                (contention.remainingTicks() + 19) / 20), cy, bottom, ArsenalScreenStyle.DANGER);
            }
        }
        CompoundTag core = state.getCompound("Core");
        if (core.isEmpty()) {
            if (battle.isEmpty()) {
                ArsenalScreenStyle.drawEmptyState(g, font, x, top, LEFT_W, height - SUMMARY_H,
                        Component.translatable("gui.arsenalgraft.rift_panel.no_core_title").getString(),
                        Component.translatable("gui.arsenalgraft.rift_panel.no_core_hint").getString());
            }
            return;
        }
        var layout = CoreRecord.loadLayout(core.getCompound("Requested"));
        Component type = Component.translatable(ROUTE_KEYS[switch (layout.route()) {
            case FLESH -> 0;
            case MECHANICAL -> 1;
            case MAGIC -> 2;
        }]);
        cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_size",
                type, layout.width(), layout.width(), layout.height()), cy, bottom, ArsenalScreenStyle.TEXT);
        if (!core.getString("Problem").isEmpty()) {
            cy = line(g, com.arsenalgraft.api.LocalText.decode(core.getString("Problem")), cy, bottom, ArsenalScreenStyle.DANGER);
        }
        cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_chunks",
                layout.chunks(), status(core.getString("Status"))), cy, bottom, ArsenalScreenStyle.TEXT_DIM);
        cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_center",
                layout.center().toShortString()), cy, bottom, ArsenalScreenStyle.TEXT_DIM);
        cy = line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_placed",
                core.getInt("PlacedCount")), cy, bottom, ArsenalScreenStyle.TEXT_DIM);
        line(g, Component.translatable("gui.arsenalgraft.rift_panel.core_terminal",
                layout.terminal().width(), layout.terminal().width(), layout.terminal().height()),
                cy, bottom, ArsenalScreenStyle.COPPER);
    }

    /** 左栏底部固定两行:这一档带来了什么产出、下一场有谁出战。 */
    private void renderSummary(GuiGraphics g, CompoundTag state, DimensionConquest dimension, int top) {
        ArsenalScreenStyle.hLine(g, x + 6, top, LEFT_W - 12, ArsenalScreenStyle.LINE);
        int stage = dimension == null ? 0 : dimension.stage();
        long supplied = ClientConquestState.sources().stream().filter(source -> source.stage() <= stage).count();
        Component supply = stage == 0
                ? Component.translatable("gui.arsenalgraft.rift_panel.supply_none")
                : Component.translatable("gui.arsenalgraft.rift_panel.supply", supplied);
        g.drawString(font, ClientTextUtil.trimToWidth(font, supply.getString(), LEFT_W - 12),
                x + 6, top + 5, ArsenalScreenStyle.TEXT_DIM, false);
        List<String> members = state.getList("Party", Tag.TAG_COMPOUND).stream()
                .map(row -> ((CompoundTag) row).getString("Name")).toList();
        Component party = Component.translatable("gui.arsenalgraft.rift_panel.party",
                Math.max(1, members.size()), String.join(", ", members));
        g.drawString(font, ClientTextUtil.trimToWidth(font, party.getString(), LEFT_W - 12),
                x + 6, top + 16, ArsenalScreenStyle.TEXT_FAINT, false);
    }

    private void renderActionColumn(GuiGraphics g, CompoundTag state) {
        int rx = rightX();
        ArsenalScreenStyle.drawSection(g, font, rx, y + SITE_Y, rightW(),
                Component.translatable("gui.arsenalgraft.rift_panel.section_site"));
        ArsenalScreenStyle.drawSection(g, font, rx, y + DEFENSE_Y, rightW(),
                Component.translatable("gui.arsenalgraft.rift_panel.section_defense"));
        ArsenalScreenStyle.drawSection(g, font, rx, y + TRANSIT_Y, rightW(),
                Component.translatable("gui.arsenalgraft.rift_panel.transit_header"));
        CompoundTag core = state.getCompound("Core");
        if (!core.isEmpty()) {
            int selected = switch (CoreRecord.loadLayout(core.getCompound("Requested")).route()) {
                case FLESH -> 0;
                case MECHANICAL -> 1;
                case MAGIC -> 2;
            };
            Button route = routeBtns[selected];
            g.fill(route.getX() + 2, route.getY() + BTN_H + 1, route.getX() + route.getWidth() - 2,
                    route.getY() + BTN_H + 3, ROUTE_COLORS[selected]);
        }
        int tipY = y + TRANSIT_Y + 35;
        for (var row : font.split(Component.translatable("gui.arsenalgraft.rift_panel.idle_tip"), rightW())) {
            if (tipY + 9 > y + h) break;
            g.drawString(font, row, rx, tipY, ArsenalScreenStyle.TEXT_FAINT, false);
            tipY += 11;
        }
    }

    private int line(GuiGraphics g, Component text, int cy, int bottom, int color) {
        for (var row : font.split(text, LEFT_W - 12)) {
            if (cy + 9 > bottom) return cy;
            g.drawString(font, row, x + 6, cy, color, false);
            cy += 11;
        }
        return cy;
    }

    public static DimensionConquest currentDimension(CompoundTag snapshot) {
        if (snapshot == ClientConquestState.snapshot()) return ClientConquestState.currentDimension();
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
