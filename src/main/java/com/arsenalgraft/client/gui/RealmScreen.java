package com.arsenalgraft.client.gui;

import com.arsenalgraft.client.ClientRealmState;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.network.ConquestActionPacket;
import com.arsenalgraft.network.ConquestActionPacket.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/** 从镇守终端进入可重访的个人世界；价格、印记和权限均来自服务端当前分页。 */
public final class RealmScreen extends ArsenalBaseScreen {
    private static final UUID NONE = new UUID(0, 0);
    private final Screen parent;
    /** 右侧缩略图边长：休眠世界也能看最后一份沙盘快照。 */
    private static final int PREVIEW = 64;
    /** 这一帧画出去的缩略图格数：实机断言「缩略图真的画在世界列表里」用。 */
    private static int previewCells;

    /** 最近一次渲染画出的缩略图格数（0 表示这一刻没有可显示的沙盘快照）。 */
    public static int previewCells() { return previewCells; }
    /** 验收夹具用：等价于玩家在世界列表里点中某一行，供实机脚本走到指定世界的入口。 */
    public void select(UUID world) { selected = world; query(); update(); }
    private String view = "worlds", source = "";
    private UUID selected = NONE, member = NONE;
    private String memberName = "";
    private int left, top, panelW, panelH, columnW, rows, page, ticks;
    private ArsenalButton home, primary, secondary, guest, shaping, condense, reserve, previous, next, returnGate, escape, closeGate;
    private EditBox memberInput;
    private ResourceLocation dimension;

    public RealmScreen(Screen parent) { super(text("title")); this.parent = parent; }

    @Override protected void init() {
        panelW = Math.min(480, width - 16); panelH = Math.min(280, height - 16);
        left = (width - panelW) / 2; top = (height - panelH) / 2; columnW = panelW / 2 - 14;
        rows = Math.max(1, Math.min(6, (panelH - 138) / 28));
        if (minecraft.level != null) dimension = minecraft.level.dimension().location();
        button(left + 8, top + 25, 76, "worlds", b -> changeView("worlds"));
        button(left + 88, top + 25, 76, "sources", b -> changeView("sources"));
        int right = left + panelW / 2 + 5;
        home = button(right, top + 25, columnW, "create_home", b -> {
            var state = ClientRealmState.get();
            if (state.hasUUID("Home")) send(Action.REALM_OPEN, state.getUUID("Home"), "", true);
            else send(Action.REALM_HOME, NONE, "", false);
        });
        primary = button(right, top + panelH - 96, columnW, "open", b -> primary());
        secondary = button(right, top + panelH - 74, columnW, "access", b -> secondary());
        guest = button(right, top + panelH - 118, columnW, "guest", b -> send(Action.REALM_GUEST, selected, memberKey(), false));
        shaping = button(right, top + panelH - 118, columnW, "shape", b -> minecraft.setScreen(new RealmShapingScreen(this)));
        condense = button(right, top + panelH - 118, columnW, "condense", b -> minecraft.setScreen(new RealmCondenseScreen(this, selected)));
        reserve = button(right, top + panelH - 140, columnW, "reserve", b -> minecraft.setScreen(new RealmReserveScreen(this, selected)));
        memberInput = addRenderableWidget(new EditBox(font, right, top + 68, columnW, 18, text("member_name")));
        memberInput.setMaxLength(36); memberInput.setHint(text("member_name"));
        previous = button(left + 8, top + panelH - 74, 28, "previous", b -> { page = Math.max(0, page - 1); query(); });
        next = button(left + columnW - 20, top + panelH - 74, 28, "next", b -> { page++; query(); });
        int size = (panelW - 28) / 4, y = top + panelH - 27;
        returnGate = button(left + 8, y, size, "return_gate", b -> send(Action.REALM_RETURN, NONE, "", true));
        escape = button(left + 12 + size, y, size, "escape", b -> send(Action.REALM_ESCAPE, NONE, "", true));
        escape.setTooltip(Tooltip.create(Component.translatable("realm.arsenalgraft.return_channel")));
        closeGate = button(left + 16 + size * 2, y, size, "close_gate", b -> send(Action.REALM_CLOSE, NONE, "", false));
        button(left + 20 + size * 3, y, size, "back", b -> onClose());
        query(); update();
    }

    private ArsenalButton button(int x, int y, int width, String key, net.minecraft.client.gui.components.Button.OnPress action) {
        return addRenderableWidget(ArsenalButton.of(x, y, width, 18, text(key), action));
    }
    public static Component text(String key, Object... args) { return Component.translatable("gui.arsenalgraft.realm." + key, args); }
    private void changeView(String next) { view = next; page = 0; query(); update(); }
    private void query() {
        PacketDistributor.sendToServer(new ConquestActionPacket(Action.REALM_SYNC, page, selected, view, rows, UUID.randomUUID()));
    }
    private void send(Action action, UUID target, String key, boolean close) {
        PacketDistributor.sendToServer(new ConquestActionPacket(action, 0, target, key, 0, UUID.randomUUID()));
        if (close) minecraft.setScreen(null);
    }

    @Override public void tick() {
        if (minecraft.level == null || minecraft.player == null) { minecraft.setScreen(null); return; }
        if (!minecraft.level.dimension().location().equals(dimension)) { minecraft.setScreen(null); return; }
        if (++ticks % 40 == 0) query();
        update();
    }

    private List<CompoundTag> entries() {
        var state = ClientRealmState.get();
        return !view.equals(state.getString("View")) ? List.of() : state.getList("Entries", Tag.TAG_COMPOUND).stream()
                .map(tag -> (CompoundTag) tag).toList();
    }
    private CompoundTag choice() {
        if (view.equals("worlds")) {
            var state = ClientRealmState.get().getCompound("Selected");
            if (state.hasUUID("Id") && state.getUUID("Id").equals(selected)) return state;
            return entries().stream().filter(row -> row.hasUUID("Id") && row.getUUID("Id").equals(selected)).findFirst().orElse(new CompoundTag());
        }
        return entries().stream().filter(row -> view.equals("sources") ? row.getString("Source").equals(source)
                : row.hasUUID("Id") && row.getUUID("Id").equals(member)).findFirst().orElse(new CompoundTag());
    }
    private void update() {
        memberInput.visible = guest.visible = view.equals("access");
        var state = ClientRealmState.get();
        shaping.visible = view.equals("worlds") && state.getBoolean("InHome");
        condense.visible = view.equals("worlds") && !shaping.visible;
        reserve.visible = view.equals("worlds") && !shaping.visible;
        if (state.isEmpty()) {
            home.active = primary.active = secondary.active = returnGate.active = escape.active = closeGate.active = false;
            previous.active = next.active = false; condense.active = false; condense.visible = false;
            reserve.active = false; reserve.visible = false; return;
        }
        if (view.equals("worlds") && selected.equals(NONE)) {
            if (state.getCompound("Selected").hasUUID("Id")) selected = state.getCompound("Selected").getUUID("Id");
            else if (!entries().isEmpty()) { selected = entries().getFirst().getUUID("Id"); query(); }
        }
        if (view.equals("sources") && entries().stream().noneMatch(row -> row.getString("Source").equals(source)) && !entries().isEmpty())
            source = entries().getFirst().getString("Source");
        var selectedRow = choice();
        boolean access = view.equals("access"), sources = view.equals("sources");
        memberInput.visible = guest.visible = access;
        home.setMessage(text(state.hasUUID("Home") ? "home" : "create_home"));
        home.active = state.hasUUID("Home") ? !state.getCompound("Current").hasUUID("Id")
                || !state.getCompound("Current").getUUID("Id").equals(state.getUUID("Home")) : state.getBoolean("CanCreateHome");
        home.setTooltip(Tooltip.create(text(state.getBoolean("Unlocked") ? "home_cost" : "locked")
                .copy().append("\n").append(costText(state.getList("HomeCost", Tag.TAG_COMPOUND)))));
        primary.setMessage(text(access ? "builder" : sources ? "manifest" : "open"));
        secondary.setMessage(text(access ? "revoke" : sources ? "research" : "access"));
        primary.active = access ? !memberKey().isBlank() : sources ? selectedRow.getBoolean("CanCreate")
                : !selectedRow.isEmpty() && !selectedRow.getString("Dimension").equals(state.getString("Dimension"));
        secondary.active = access ? !memberKey().isBlank() : sources ? selectedRow.getBoolean("CanResearch") : selectedRow.getBoolean("Own");
        guest.active = !memberKey().isBlank();
        condense.active = condense.visible && selectedRow.getBoolean("Unit");
        condense.setMessage(text(selectedRow.getBoolean("Condensed") ? "condense_view" : "condense"));
        condense.setTooltip(Tooltip.create(text(selectedRow.getBoolean("Condensed") ? "condense_view_hint" : "condense_hint")));
        reserve.visible = reserve.visible && selectedRow.hasUUID("Id");
        reserve.active = reserve.visible && selectedRow.getBoolean("Unit") && !selectedRow.getBoolean("Condensed");
        reserve.setTooltip(Tooltip.create(text("reserve_hint")));
        returnGate.active = escape.active = !state.getCompound("Current").isEmpty() && !state.getBoolean("Returning");
        closeGate.active = !state.getCompound("Gate").isEmpty();
        previous.active = state.getInt("Page") > 0; next.active = state.getInt("Page") + 1 < state.getInt("Pages");
        primary.setTooltip(Tooltip.create(text(sources ? "manifest_hint" : access ? "builder_hint" : "open_hint")));
        secondary.setTooltip(Tooltip.create(text(sources ? "research_hint" : access ? "revoke_hint" : "access_hint")));
        guest.setTooltip(Tooltip.create(text("guest_hint")));
    }

    private void primary() {
        if (view.equals("sources")) send(Action.REALM_MANIFEST, NONE, source, false);
        else if (view.equals("access")) send(Action.REALM_BUILDER, selected, memberKey(), false);
        else send(Action.REALM_OPEN, selected, "", true);
    }
    private void secondary() {
        if (view.equals("sources")) send(Action.REALM_RESEARCH, NONE, source, false);
        else if (view.equals("access")) send(Action.REALM_REVOKE, selected, memberKey(), false);
        else changeView("access");
    }
    private String memberKey() {
        if (memberInput == null) return "";
        return !member.equals(NONE) && memberName.equals(memberInput.getValue()) ? member.toString() : memberInput.getValue().trim();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x70101620); ArsenalScreenStyle.drawPanel(g, left, top, panelW, panelH);
        line(g, title, left + 8, top + 8, panelW - 16, ArsenalScreenStyle.TEXT);
        var state = ClientRealmState.get();
        ArsenalScreenStyle.drawInset(g, left + 6, top + 52, columnW + 4, rows * 28 + 4);
        var entries = entries();
        for (int i = 0; i < Math.min(rows, entries.size()); i++) {
            var row = entries.get(i); int y = top + 54 + i * 28;
            boolean active = view.equals("sources") ? source.equals(row.getString("Source"))
                    : row.hasUUID("Id") && row.getUUID("Id").equals(view.equals("access") ? member : selected);
            if (active) g.fill(left + 7, y, left + columnW + 9, y + 27, 0x604A6970);
            Component name = view.equals("sources") ? Component.translatable(row.getString("Name"))
                    : view.equals("access") ? Component.literal(row.getString("Name")) : worldName(row);
            Component detail = view.equals("sources") ? text(row.getBoolean("Learned") ? "known" : row.getBoolean("Discovered") ? "researchable" : "unknown")
                    : view.equals("access") ? text(row.getBoolean("Builder") ? "builder_role" : "guest_role")
                    : text("world_status", row.getInt("Stage"), text(row.getBoolean("Active") ? "active" : "sleeping"), row.getUUID("Id").toString().substring(0, 4));
            line(g, name, left + 11, y + 1, columnW - 10, ArsenalScreenStyle.TEXT);
            line(g, detail, left + 11, y + 10, columnW - 10, ArsenalScreenStyle.TEXT_DIM);
            if (!view.equals("access")) line(g, reserveLine(row), left + 11, y + 19, columnW - 10, ArsenalScreenStyle.ACCENT);
        }
        if (entries.isEmpty()) {
            var empty = text(state.isEmpty() ? "loading" : view.equals("access") ? "no_guests" : "no_worlds");
            int y = top + 60;
            for (var row : font.split(empty, columnW - 12)) {
                if (y + 9 > top + 54 + rows * 28) break;
                g.drawString(font, row, left + 12, y, ArsenalScreenStyle.TEXT_DIM, false); y += 11;
            }
        }
        int right = left + panelW / 2 + 5;
        var choice = choice();
        if (view.equals("access")) line(g, text("access"), right, top + 54, columnW, ArsenalScreenStyle.ACCENT);
        else if (view.equals("sources")) {
            line(g, Component.translatable(choice.getString("Name")), right, top + 55, columnW, ArsenalScreenStyle.ACCENT);
            int y = top + 71;
            if (registered(choice.getCompound("Reserve"))) {
                line(g, reserveText(choice.getCompound("Reserve")), right, y, columnW, ArsenalScreenStyle.ACCENT);
                y += 11;
            }
            for (Tag entry : choice.getList("Costs", Tag.TAG_COMPOUND)) {
                if (y + 9 > primary.getY() - 14) break;
                var cost = (CompoundTag) entry;
                line(g, costLine(cost), right, y, columnW, cost.getLong("Available") >= cost.getLong("Count")
                        ? ArsenalScreenStyle.TEXT_DIM : ArsenalScreenStyle.DANGER); y += 11;
            }
            line(g, text(!choice.getBoolean("Manifestation") ? "unsupported" : state.getBoolean("InHome") ? "independent" : "need_home"),
                    right, primary.getY() - 11, columnW, ArsenalScreenStyle.TEXT_DIM);
        } else {
            var preview = choice.isEmpty() ? null : com.arsenalgraft.client.SandboxClientCache.get(
                    ResourceLocation.tryParse(choice.getString("Dimension")));
            int textWidth = preview == null ? columnW : columnW - PREVIEW - 8;
            line(g, choice.isEmpty() ? text("start_home") : worldName(choice), right, top + 55, textWidth, ArsenalScreenStyle.ACCENT);
            line(g, choice.isEmpty() ? text(state.getBoolean("Unlocked") ? "home_cost" : "locked")
                    : text("owner", choice.getString("OwnerName")), right, top + 72, textWidth, ArsenalScreenStyle.TEXT_DIM);
            if (preview != null) {
                int px = right + columnW - PREVIEW;
                drawPreview(g, preview, px, top + 52);
                line(g, text(preview.dormant() ? "preview_sleeping" : "preview_active"), px, top + 52 + PREVIEW + 3,
                        PREVIEW, ArsenalScreenStyle.TEXT_DIM);
            }
            if (!choice.isEmpty()) {
                int y = top + 86;
                if (choice.contains("Reserve") && choice.getCompound("Reserve").getBoolean("Registered")) {
                    line(g, reserveText(choice.getCompound("Reserve")), right, y, textWidth, ArsenalScreenStyle.ACCENT);
                    y += 11;
                }
                for (var row : font.split(text(choice.getBoolean("CanBuild") ? "builder_hint" : "guest_hint"), textWidth)) {
                    if (y + 9 > Math.min(reserve.getY(), primary.getY()) - 4) break;
                    g.drawString(font, row, right, y, ArsenalScreenStyle.TEXT_DIM, false); y += 11;
                }
            }
            else {
                int y = top + 88;
                for (Tag entry : state.getList("HomeCost", Tag.TAG_COMPOUND)) {
                    if (y + 9 > primary.getY() - 3) break;
                    line(g, costLine((CompoundTag) entry), right, y, columnW, ArsenalScreenStyle.TEXT_DIM); y += 11;
                }
            }
        }
        line(g, text("page", state.getInt("Page") + 1, Math.max(1, state.getInt("Pages"))), left + 43,
                top + panelH - 69, columnW - 68, ArsenalScreenStyle.TEXT_DIM);
        CompoundTag gate = state.getCompound("Gate");
        Component status = state.getBoolean("RecoveryPending") ? text("recovering") : state.getBoolean("Returning") ? text("returning")
                : gate.isEmpty() ? text("gate_idle") : gate.getBoolean("Ready") ? text("gate_ready") : text("gate_progress", gate.getInt("Progress"));
        line(g, status, left + 8, top + panelH - 48, panelW - 16, ArsenalScreenStyle.ACCENT);
        super.render(g, mouseX, mouseY, partial);
    }

    public static Component worldName(CompoundTag row) {
        return row.getString("Kind").equals("HOME") ? text("home_name", row.getString("OwnerName"))
                : text("manifest_name", Component.translatable(row.getString("Name")));
    }

    /** 世界／来源行的储量读数：剩余／已交付／永久失效（各原料池合计，明细见抽取通道界面）。 */
    private Component reserveLine(CompoundTag row) {
        CompoundTag reserve = row.getCompound("Reserve");
        return registered(reserve) ? reserveText(reserve) : text("reserve_unregistered");
    }

    private static boolean registered(CompoundTag reserve) {
        return reserve != null && reserve.getBoolean("Registered");
    }

    private Component reserveText(CompoundTag reserve) {
        return text("reserve_row", compact(reserve.getLong("Remaining")),
                compact(reserve.getLong("Delivered")), compact(reserve.getLong("Voided")));
    }

    /** 大数缩写：104.9k／8.05b，避免长数字把整行挤掉。 */
    public static String compact(long value) {
        long magnitude = Math.abs(value);
        if (magnitude < 10_000L) return Long.toString(value);
        if (magnitude < 10_000_000L) return oneDecimal(value, 1_000L, "k");
        if (magnitude < 10_000_000_000L) return oneDecimal(value, 1_000_000L, "m");
        return oneDecimal(value, 1_000_000_000L, "b");
    }

    private static String oneDecimal(long value, long unit, String suffix) {
        return (value / unit) + "." + Math.abs(value % unit) * 10L / unit + suffix;
    }
    /** 选中世界的俯视缩略图：直接读客户端缓存里那一份沙盘快照（休眠时就是从存档直读的最后一份）。 */
    private void drawPreview(GuiGraphics g, com.arsenalgraft.client.SandboxClientCache.Snapshot snapshot, int x, int y) {
        var grid = snapshot.grid();
        int cells = grid.size();
        if (cells <= 0) return;
        previewCells = 0;
        g.fill(x - 1, y - 1, x + PREVIEW + 1, y + PREVIEW + 1, 0xC0101418);
        var palette = snapshot.palette();
        for (int gz = 0; gz < cells; gz++) for (int gx = 0; gx < cells; gx++) {
            int x0 = x + gx * PREVIEW / cells, x1 = Math.max(x0 + 1, x + (gx + 1) * PREVIEW / cells);
            int y0 = y + gz * PREVIEW / cells, y1 = Math.max(y0 + 1, y + (gz + 1) * PREVIEW / cells);
            int cell = grid.cell(gx, gz);
            int rgb;
            if (cell == 0) rgb = 0x1B2028;
            else if (com.arsenalgraft.realm.RealmSurvey.empty(cell)) rgb = 0x262C36;
            else {
                int id = com.arsenalgraft.realm.RealmSurvey.material(cell);
                var state = id >= 0 && id < palette.size() ? palette.get(id) : null;
                boolean colored = state != null && (state.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                        || state.is(net.minecraft.tags.BlockTags.LEAVES)
                        || state.is(net.minecraft.world.level.block.Blocks.SHORT_GRASS));
                if (com.arsenalgraft.realm.RealmSurvey.marked(cell, com.arsenalgraft.realm.RealmSurvey.WATER))
                    rgb = 0x3F76E4;
                else if (colored) rgb = com.arsenalgraft.realm.RealmSurvey.BIOME_TINTS[
                        com.arsenalgraft.realm.RealmSurvey.tint(cell) & 15];
                else rgb = state == null || minecraft.level == null ? 0x4A4A4A
                        : state.getMapColor(minecraft.level, net.minecraft.core.BlockPos.ZERO).col;
            }
            g.fill(x0, y0, x1, y1, 0xFF000000 | rgb);
            previewCells++;
        }
    }

    private Component costLine(CompoundTag row) {
        var id = ResourceLocation.tryParse(row.getString("Item"));
        return text("cost", id == null ? row.getString("Item") : ConquestStorageScreen.name(id), row.getLong("Count"), row.getLong("Available"));
    }
    private Component costText(net.minecraft.nbt.ListTag costs) {
        var result = Component.empty();
        for (Tag entry : costs) { if (!result.getString().isEmpty()) result.append(" · "); result.append(costLine((CompoundTag) entry)); }
        return result;
    }
    private void line(GuiGraphics g, Component text, int x, int y, int width, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), width), x, y, color, false);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = (int) ((y - top - 54) / 28);
        var entries = entries();
        if (button == 0 && x >= left + 7 && x < left + columnW + 10 && y >= top + 54
                && y < top + 54 + rows * 28 && index < entries.size()) {
            var row = entries.get(index);
            if (view.equals("sources")) source = row.getString("Source");
            else if (view.equals("access")) {
                member = row.getUUID("Id"); memberName = row.getString("Name"); memberInput.setValue(memberName);
            } else { selected = row.getUUID("Id"); query(); }
            update(); return true;
        }
        return super.mouseClicked(x, y, button);
    }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
