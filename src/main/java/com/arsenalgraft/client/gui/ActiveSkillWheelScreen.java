package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.OrganCapabilityResolver;
import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArsenalKeyBindings;
import com.arsenalgraft.client.ClientWillWorldState;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.magic.BodyProtocol;
import com.arsenalgraft.magic.ProtocolCost;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.arsenalgraft.network.WillWorldPacket;
import com.arsenalgraft.realm.SovereignDecree;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 双模式轮盘（默认 H，零新增按键）：
 * <ul>
 *   <li><b>主动技能</b>（默认打开）：鼠标轻甩左键施放、1~4 秒绑槽、右键解绑、松开 H 关闭；</li>
 *   <li><b>意志塑世</b>（顶部切换后固定展开，按 ESC 关闭）：投影开关、凭虚筑桥、平山整地、
 *       群系创世、一念回溯、维度主权法令及直达自有世界入口。</li>
 * </ul>
 */
public final class ActiveSkillWheelScreen extends Screen {
    private enum Mode { SKILLS, WORLDSHAPER }

    private record CardRect(int x, int y, int w, int h, Component title, Component sub,
                            Component tip, int accent, boolean enabled, Runnable action) {
        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int WHEEL_RADIUS = 94;
    private static final int DEADZONE_SQR = 18 * 18;
    private static final int NODE_W = 82;
    private static final int NODE_H = 34;

    private Mode mode = Mode.SKILLS;
    private List<ActiveSkills.Choice> choices = List.of();
    private List<CardRect> worldCards = List.of();
    private int hovered = -1;
    private boolean releasedByAction;
    private int flashSlot = -1;
    private long flashUntilMs;

    public ActiveSkillWheelScreen() {
        super(Component.translatable("ui.arsenalgraft.radial_wheel"));
    }

    @Override
    protected void init() {
        refreshChoices();
        PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.SYNC, ""));
    }

    private void refreshChoices() {
        if (minecraft == null || minecraft.player == null) {
            choices = List.of();
            return;
        }
        choices = ActiveSkills.choices(minecraft.player);
        if (hovered >= choices.size()) hovered = -1;
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null) {
            onClose();
            return;
        }
        refreshChoices();
        // 塑世页签常驻展开，方便连续预览、选群系与下达法令；按 ESC 关闭。
        if (mode == Mode.SKILLS && !isWheelKeyHeld()) {
            closeCleanly();
        }
    }

    private boolean isWheelKeyHeld() {
        if (minecraft == null) return false;
        InputConstants.Key key = ArsenalKeyBindings.ACTIVE_SKILL_WHEEL.getKey();
        if (key.getType() != InputConstants.Type.KEYSYM || key.getValue() == InputConstants.UNKNOWN.getValue()) {
            return true;
        }
        return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getValue());
    }

    private void closeCleanly() {
        if (releasedByAction) return;
        releasedByAction = true;
        onClose();
    }

    private int[] tabBounds(int index) {
        int tabW = 76;
        int gap = 4;
        int totalW = tabW * 2 + gap;
        int startX = width / 2 - totalW / 2;
        int y = Math.max(8, height / 2 - 148);
        return new int[]{startX + index * (tabW + gap), y, tabW, 17};
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft == null || minecraft.player == null) return;
        refreshChoices();
        int cx = width / 2;
        int cy = height / 2;

        // 轻度暗角突出主体，同时保持视野清晰
        g.fill(0, 0, width, height, mode == Mode.WORLDSHAPER ? 0x52080D12 : 0x38080D12);

        renderModeTabs(g, mouseX, mouseY);
        if (mode == Mode.WORLDSHAPER) {
            renderWorldshaperMode(g, cx, cy, mouseX, mouseY);
            return;
        }

        hovered = pickSlice(mouseX, mouseY, cx, cy);

        // 中心仪表盘（显示当前悬停技能/反射弧名、路线色、状态与冷却）
        int hubW = 98;
        int hubH = 56;
        int hx = cx - hubW / 2;
        int hy = cy - hubH / 2;
        ActiveSkills.Choice active = hovered >= 0 && hovered < choices.size() ? choices.get(hovered) : null;
        int hubAccent = active != null ? routeColor(active) : ArsenalScreenStyle.ACCENT_DIM;
        g.fill(hx, hy, hx + hubW, hy + hubH, 0xE80C1218);
        ArsenalScreenStyle.border1px(g, hx, hy, hubW, hubH, hubAccent);
        g.fill(hx + 4, hy + 1, hx + hubW - 4, hy + 3, hubAccent);

        if (choices.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.wheel.empty"),
                    cx, cy - 4, ArsenalScreenStyle.TEXT_DIM);
        } else if (active != null) {
            drawChoiceIcon(g, active, cx - 7, hy + 6, 14);
            String label = ClientTextUtil.trimToWidth(font, active.name().getString(), hubW - 8);
            g.drawCenteredString(font, label, cx, hy + 23, ArsenalScreenStyle.TEXT);
            String status = skillStatus(active);
            int statusColor = skillStatusColor(active, hubAccent);
            g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, status, hubW - 8), cx, hy + 38, statusColor);
        } else {
            g.drawCenteredString(font, Component.translatable("ui.arsenalgraft.radial_wheel"),
                    cx, cy - 10, ArsenalScreenStyle.TEXT);
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.wheel.count", choices.size()),
                    cx, cy + 4, ArsenalScreenStyle.TEXT_DIM);
        }

        // 外环技能节点（360° 均匀分布）
        int count = choices.size();
        int radius = count > 8 ? WHEEL_RADIUS + 18 : WHEEL_RADIUS;
        var data = minecraft != null && minecraft.player != null
                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
        long nowMs = System.currentTimeMillis();

        for (int i = 0; i < count; i++) {
            ActiveSkills.Choice choice = choices.get(i);
            double angle = -Math.PI / 2.0 + (i * Math.PI * 2.0 / count);
            int nx = cx + (int) Math.round(Math.cos(angle) * radius) - NODE_W / 2;
            int ny = cy + (int) Math.round(Math.sin(angle) * radius) - NODE_H / 2;
            boolean isHover = i == hovered;
            BodyProtocol.Availability avail = protocolAvailability(choice);
            boolean offline = avail != null && !avail.castable();
            boolean degraded = avail != null && avail.status() == BodyProtocol.Status.DEGRADED;
            int color = offline ? 0xFF6B7785 : routeColor(choice);
            int boundSlot = data == null ? -1 : data.findQuickSkillSlot(choice.key());
            boolean flashing = boundSlot >= 0 && boundSlot == flashSlot && nowMs < flashUntilMs;

            int bg = isHover ? 0xEE182632 : (offline ? 0xB80A0F14 : 0xD80D141B);
            int border = flashing ? 0xFFFFE07A : isHover ? color : (boundSlot >= 0 ? color : ArsenalScreenStyle.LINE);
            g.fill(nx, ny, nx + NODE_W, ny + NODE_H, bg);
            ArsenalScreenStyle.border1px(g, nx, ny, NODE_W, NODE_H, border);
            if (isHover || boundSlot >= 0) {
                g.fill(nx + 1, ny + 1, nx + NODE_W - 1, ny + 3, flashing ? 0xFFFFE07A : color);
            }

            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 0.45F);
            drawChoiceIcon(g, choice, nx + (NODE_W - 14) / 2, ny + 5, 14);
            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            String shortName = ClientTextUtil.trimToWidth(font, choice.name().getString(), NODE_W - 4);
            g.drawCenteredString(font, shortName, nx + NODE_W / 2, ny + 22,
                    offline ? ArsenalScreenStyle.TEXT_FAINT : (isHover ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM));

            if (boundSlot >= 0) {
                String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(boundSlot));
                int kw = Math.max(10, font.width(keyText) + 4);
                g.fill(nx + 1, ny + 1, nx + 1 + kw, ny + 11, 0xE0141C24);
                g.drawString(font, keyText, nx + 3, ny + 2, color, false);
            }
            if (degraded) {
                g.fill(nx + NODE_W - 6, ny + 3, nx + NODE_W - 2, ny + 7, 0xFFE6A23C);
            }

            int cooldown = cooldownTicks(choice);
            int maxCooldown = maxCooldownTicks(choice);
            if (cooldown > 0 && maxCooldown > 0) {
                float ratio = Mth.clamp((float) cooldown / maxCooldown, 0.0F, 1.0F);
                int h = Math.max(2, Math.round((NODE_H - 2) * ratio));
                g.fill(nx + 1, ny + NODE_H - 1 - h, nx + NODE_W - 1, ny + NODE_H - 1, 0x80080C10);
                String sec = String.format(java.util.Locale.ROOT, "%.1f", cooldown / 20.0F);
                g.drawCenteredString(font, sec, nx + NODE_W / 2, ny + 9, ArsenalScreenStyle.COPPER);
            }
        }

        Component hint = Component.translatable("gui.arsenalgraft.wheel.hint");
        int hintW = font.width(hint) + 14;
        int hintY = Math.min(height - 38, cy + radius + NODE_H / 2 + 10);
        g.fill(cx - hintW / 2, hintY - 3, cx + hintW / 2, hintY + 11, 0xCC0A1016);
        g.drawCenteredString(font, hint, cx, hintY, ArsenalScreenStyle.TEXT_DIM);

        int[] btn = composerButtonBounds(cx, cy, radius, hintY, choices.isEmpty());
        boolean hoverBtn = mouseX >= btn[0] && mouseX < btn[0] + btn[2] && mouseY >= btn[1] && mouseY < btn[1] + btn[3];
        g.fill(btn[0], btn[1], btn[0] + btn[2], btn[1] + btn[3], hoverBtn ? 0xEE1F3A48 : 0xEE0F1D26);
        ArsenalScreenStyle.border1px(g, btn[0], btn[1], btn[2], btn[3],
                hoverBtn ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.ACCENT_DIM);
        g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.wheel.open_composer"),
                btn[0] + btn[2] / 2, btn[1] + 4, hoverBtn ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.ACCENT);
    }

    private void renderModeTabs(GuiGraphics g, int mouseX, int mouseY) {
        Mode[] all = Mode.values();
        for (int i = 0; i < all.length; i++) {
            int[] b = tabBounds(i);
            boolean selected = all[i] == mode;
            boolean hov = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];
            int accent = all[i] == Mode.WORLDSHAPER ? 0xFF5CE6F5 : ArsenalScreenStyle.ACCENT;
            g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3],
                    selected ? 0xEE142A34 : (hov ? 0xDD10202A : 0xCC0B1218));
            ArsenalScreenStyle.border1px(g, b[0], b[1], b[2], b[3],
                    selected ? accent : (hov ? ArsenalScreenStyle.ACCENT_DIM : ArsenalScreenStyle.LINE));
            if (selected) g.fill(b[0] + 2, b[1] + b[3] - 2, b[0] + b[2] - 2, b[1] + b[3], accent);
            Component label = Component.translatable(all[i] == Mode.SKILLS
                    ? "gui.arsenalgraft.wheel.tab_skills"
                    : "gui.arsenalgraft.wheel.tab_worldshaper");
            g.drawCenteredString(font, label, b[0] + b[2] / 2, b[1] + 5,
                    selected ? accent : (hov ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM));
        }
    }

    private void renderWorldshaperMode(GuiGraphics g, int cx, int cy, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) return;
        var player = minecraft.player;
        boolean creative = player.isCreative();
        boolean inHome = ClientWillWorldState.inHome();
        int dimStage = ClientWillWorldState.dimensionStage();
        boolean canProject = creative || ClientWillWorldState.canProject();
        boolean canBridge = creative || ClientWillWorldState.canBridge();
        boolean canPlatform = creative || ClientWillWorldState.canPlatform();
        boolean canBiome = creative || ClientWillWorldState.canBiome();
        int biomeSpan = creative || inHome ? 32 : ClientWillWorldState.biomeSpan();
        boolean canDecree = creative || ClientWillWorldState.canIssueDecree();

        int panelW = 336;
        int panelH = 196;
        int px = cx - panelW / 2;
        int py = cy - panelH / 2 + 8;
        g.fill(px, py, px + panelW, py + panelH, 0xEA0B131A);
        ArsenalScreenStyle.border1px(g, px, py, panelW, panelH, 0xFF3E9AB0);
        g.fill(px + 2, py + 1, px + panelW - 2, py + 3, 0xFF5CE6F5);

        Component header = inHome
                ? Component.translatable("gui.arsenalgraft.wheel.world.header_home")
                : dimStage >= 1
                ? Component.translatable("gui.arsenalgraft.wheel.world.header_dim", dimStage)
                : Component.translatable("gui.arsenalgraft.wheel.world.header_body");
        g.drawCenteredString(font, header, cx, py + 8, 0xFF5CE6F5);

        List<CardRect> cards = new ArrayList<>();
        int cw = 104;
        int ch = 36;
        int gx = 6;
        int gy = 6;
        int sx = px + 6;
        int sy = py + 24;

        // Row 1: 投影开关 / 凭虚筑桥 / 平山整地
        boolean projOn = canProject && ClientWillWorldState.projectionEnabled();
        String projSub = !canProject
                ? "gui.arsenalgraft.wheel.world.need_project_organ"
                : projOn ? switch (ClientWillWorldState.previewMode()) {
            case BRIDGE -> "gui.arsenalgraft.wheel.world.preview_bridge";
            case PLATFORM -> "gui.arsenalgraft.wheel.world.preview_platform";
            case BIOME -> "gui.arsenalgraft.wheel.world.preview_biome";
        } : "gui.arsenalgraft.wheel.world.off";
        cards.add(new CardRect(sx, sy, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.projection"),
                Component.translatable(projSub),
                Component.translatable("gui.arsenalgraft.wheel.world.tip.project"),
                projOn ? 0xFF5CE6F5 : ArsenalScreenStyle.ACCENT_DIM, canProject,
                ClientWillWorldState::toggleProjection));

        cards.add(new CardRect(sx + cw + gx, sy, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.bridge"),
                Component.translatable(canBridge ? "gui.arsenalgraft.wheel.world.bridge_sub"
                        : "gui.arsenalgraft.wheel.world.need_bridge_organ"),
                Component.translatable("message.arsenalgraft.will_world.need_bridge_organ"),
                0xFF5CE6F5, canBridge,
                () -> {
                    ClientWillWorldState.setPreviewMode(ClientWillWorldState.PreviewMode.BRIDGE);
                    PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.BRIDGE, ""));
                }));

        cards.add(new CardRect(sx + (cw + gx) * 2, sy, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.platform"),
                Component.translatable(canPlatform ? "gui.arsenalgraft.wheel.world.platform_sub"
                        : "gui.arsenalgraft.wheel.world.need_platform_organ"),
                Component.translatable("message.arsenalgraft.will_world.need_platform_organ"),
                0xFF7CF6FF, canPlatform,
                () -> {
                    ClientWillWorldState.setPreviewMode(ClientWillWorldState.PreviewMode.PLATFORM);
                    PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.PLATFORM, ""));
                }));

        // Row 2: 切换生态 / 群系创世 / 一念回溯
        int r2 = sy + ch + gy;
        String biomeId = ClientWillWorldState.selectedBiome();
        Component biomeName = Component.translatable("biome.minecraft." + biomeId);
        cards.add(new CardRect(sx, r2, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.biome_select"),
                biomeName,
                Component.translatable("gui.arsenalgraft.wheel.world.tip.biome_select"),
                0xFF8CF5A2, true,
                () -> {
                    ClientWillWorldState.cycleBiome();
                    if (canProject) {
                        ClientWillWorldState.setPreviewMode(ClientWillWorldState.PreviewMode.BIOME);
                    }
                }));

        cards.add(new CardRect(sx + cw + gx, r2, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.biome_cast"),
                canBiome
                        ? Component.translatable("gui.arsenalgraft.wheel.world.biome_sub", biomeSpan, biomeSpan)
                        : Component.translatable("gui.arsenalgraft.wheel.world.need_biome_organ"),
                Component.translatable("message.arsenalgraft.will_world.need_biome_organ"),
                0xFF8CF5A2, canBiome,
                () -> PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.BIOME, biomeId))));

        int undoCount = ClientWillWorldState.undoCount();
        cards.add(new CardRect(sx + (cw + gx) * 2, r2, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.undo"),
                Component.translatable("gui.arsenalgraft.wheel.world.undo_sub", undoCount, WillWorldshaper.MAX_UNDO_HISTORY),
                Component.translatable("gui.arsenalgraft.wheel.world.tip.undo"),
                0xFFFFC866, undoCount > 0,
                () -> PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.UNDO, ""))));

        // Row 3: 天象法令（永昼/永夜/自然）/ 重力法令（微重力/疾风/常规）/ 主权净土
        int r3 = r2 + ch + gy + 12;
        g.drawString(font, Component.translatable("gui.arsenalgraft.wheel.world.decree_section"),
                sx + 2, r2 + ch + 4, ArsenalScreenStyle.COPPER, false);

        SovereignDecree.SkyMode nextSky = switch (ClientWillWorldState.sky()) {
            case NATURAL -> SovereignDecree.SkyMode.ETERNAL_DAY;
            case ETERNAL_DAY -> SovereignDecree.SkyMode.ETERNAL_NIGHT;
            case ETERNAL_NIGHT -> SovereignDecree.SkyMode.CLEAR;
            case CLEAR -> SovereignDecree.SkyMode.STORM;
            case STORM -> SovereignDecree.SkyMode.NATURAL;
        };
        cards.add(new CardRect(sx, r3, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.sky"),
                Component.translatable(canDecree ? ClientWillWorldState.sky().translationKey()
                        : "gui.arsenalgraft.wheel.world.need_decree_auth"),
                Component.translatable("message.arsenalgraft.decree.denied"),
                0xFFFFE07A, canDecree,
                () -> PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.SET_SKY, nextSky.name()))));

        SovereignDecree.GravityMode nextGrav = switch (ClientWillWorldState.gravity()) {
            case NORMAL -> SovereignDecree.GravityMode.LOW_GRAVITY;
            case LOW_GRAVITY -> SovereignDecree.GravityMode.STRIDER;
            case STRIDER -> SovereignDecree.GravityMode.NORMAL;
        };
        cards.add(new CardRect(sx + cw + gx, r3, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.gravity"),
                Component.translatable(canDecree ? ClientWillWorldState.gravity().translationKey()
                        : "gui.arsenalgraft.wheel.world.need_decree_auth"),
                Component.translatable("message.arsenalgraft.decree.denied"),
                0xFFC29BFF, canDecree,
                () -> PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.SET_GRAVITY, nextGrav.name()))));

        boolean sanctuary = ClientWillWorldState.sanctuary();
        cards.add(new CardRect(sx + (cw + gx) * 2, r3, cw, ch,
                Component.translatable("gui.arsenalgraft.wheel.world.sanctuary"),
                Component.translatable(!canDecree
                        ? "gui.arsenalgraft.wheel.world.need_decree_auth"
                        : sanctuary
                        ? "gui.arsenalgraft.decree.sanctuary_on"
                        : "gui.arsenalgraft.decree.sanctuary_off"),
                Component.translatable("message.arsenalgraft.decree.denied"),
                sanctuary ? 0xFF7BE8B0 : ArsenalScreenStyle.TEXT_DIM, canDecree,
                () -> PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.TOGGLE_SANCTUARY, ""))));

        // Bottom row: 直达自有世界 + 关闭
        int r4 = r3 + ch + gy;
        cards.add(new CardRect(sx, r4, cw * 2 + gx, 22,
                Component.translatable("gui.arsenalgraft.wheel.world.open_realm"),
                Component.literal(""),
                Component.empty(),
                0xFF5CE6F5, true,
                () -> {
                    releasedByAction = true;
                    minecraft.setScreen(new RealmScreen(null));
                }));
        cards.add(new CardRect(sx + (cw + gx) * 2, r4, cw, 22,
                Component.translatable("gui.arsenalgraft.close"),
                Component.literal(""),
                Component.empty(),
                ArsenalScreenStyle.DANGER, true,
                this::closeCleanly));

        worldCards = cards;
        CardRect hoveredCard = null;
        for (CardRect card : cards) {
            boolean pointerIn = card.hit(mouseX, mouseY);
            if (pointerIn) hoveredCard = card;
            boolean hov = card.enabled && pointerIn;
            int bg = !card.enabled ? 0xAA0A0F14 : (hov ? 0xEE182C38 : 0xDE0E1922);
            int border = !card.enabled ? 0xFF28343E : (hov ? card.accent : (card.accent & 0x00FFFFFF) | 0x88000000);
            g.fill(card.x, card.y, card.x + card.w, card.y + card.h, bg);
            ArsenalScreenStyle.border1px(g, card.x, card.y, card.w, card.h, border);
            if (card.h <= 24) {
                g.drawCenteredString(font, card.title, card.x + card.w / 2, card.y + 7,
                        card.enabled ? (hov ? ArsenalScreenStyle.TEXT : card.accent) : ArsenalScreenStyle.TEXT_FAINT);
            } else {
                g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, card.title.getString(), card.w - 6),
                        card.x + card.w / 2, card.y + 7,
                        card.enabled ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_FAINT);
                g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, card.sub.getString(), card.w - 6),
                        card.x + card.w / 2, card.y + 20,
                        card.enabled ? card.accent : ArsenalScreenStyle.TEXT_FAINT);
            }
        }
        if (hoveredCard != null && !hoveredCard.tip.getString().isEmpty()) {
            g.renderTooltip(font, font.split(hoveredCard.tip, 210), mouseX, mouseY);
        }
    }

    private int[] composerButtonBounds(int cx, int cy, int radius, int hintY, boolean empty) {
        int btnW = 128;
        int btnH = 16;
        int bx = cx - btnW / 2;
        int by = empty ? (cy + 36) : Math.min(height - btnH - 4, hintY + 16);
        return new int[]{bx, by, btnW, btnH};
    }

    private int pickSlice(int mouseX, int mouseY, int cx, int cy) {
        if (choices.isEmpty()) return -1;
        int dx = mouseX - cx;
        int dy = mouseY - cy;
        if (dx * dx + dy * dy < DEADZONE_SQR) return -1;
        double angle = Math.atan2(dy, dx) + Math.PI / 2.0;
        if (angle < 0) angle += Math.PI * 2.0;
        double sector = Math.PI * 2.0 / choices.size();
        return (int) Math.floor((angle + sector * 0.5) / sector) % choices.size();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (int i = 0; i < Mode.values().length; i++) {
                int[] b = tabBounds(i);
                if (mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3]) {
                    mode = Mode.values()[i];
                    if (mode == Mode.WORLDSHAPER) {
                        PacketDistributor.sendToServer(new WillWorldPacket(WillWorldPacket.Action.SYNC, ""));
                    }
                    return true;
                }
            }
        }
        if (mode == Mode.WORLDSHAPER) {
            if (button == 0) {
                for (CardRect card : worldCards) {
                    if (card.enabled && card.hit(mouseX, mouseY)) {
                        card.action.run();
                        return true;
                    }
                }
            }
            return true;
        }
        if (button == 0) {
            int cx = width / 2;
            int cy = height / 2;
            int radius = choices.size() > 8 ? WHEEL_RADIUS + 18 : WHEEL_RADIUS;
            int hintY = Math.min(height - 38, cy + radius + NODE_H / 2 + 10);
            int[] btn = composerButtonBounds(cx, cy, radius, hintY, choices.isEmpty());
            if (mouseX >= btn[0] && mouseX < btn[0] + btn[2] && mouseY >= btn[1] && mouseY < btn[1] + btn[3]) {
                releasedByAction = true;
                if (minecraft != null) minecraft.setScreen(new ArcaneArtsScreen());
                return true;
            }
        }
        int slice = pickSlice((int) mouseX, (int) mouseY, width / 2, height / 2);
        if (slice < 0 || slice >= choices.size()) return super.mouseClicked(mouseX, mouseY, button);
        ActiveSkills.Choice choice = choices.get(slice);
        if (button == 0) {
            BodyProtocol.Availability avail = protocolAvailability(choice);
            if (avail != null && !avail.castable()) return true;
            releasedByAction = true;
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.CAST_KEY, choice.key()));
            onClose();
            return true;
        }
        if (button == 1 && minecraft != null && minecraft.player != null) {
            int bound = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA)
                    .findQuickSkillSlot(choice.key());
            if (bound >= 0) {
                bindSlot(bound, "");
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeCleanly();
            return true;
        }
        if (mode == Mode.SKILLS) {
            int slot = switch (keyCode) {
                case GLFW.GLFW_KEY_1 -> 0;
                case GLFW.GLFW_KEY_2 -> 1;
                case GLFW.GLFW_KEY_3 -> 2;
                case GLFW.GLFW_KEY_4 -> 3;
                default -> -1;
            };
            if (slot >= 0 && hovered >= 0 && hovered < choices.size()) {
                bindSlot(slot, choices.get(hovered).key());
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (mode == Mode.SKILLS) {
            InputConstants.Key wheelKey = ArsenalKeyBindings.ACTIVE_SKILL_WHEEL.getKey();
            if (wheelKey.getType() == InputConstants.Type.KEYSYM && keyCode == wheelKey.getValue()) {
                closeCleanly();
                return true;
            }
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void bindSlot(int slot, String key) {
        ArcaneCommandPacket.Action action = switch (slot) {
            case 1 -> ArcaneCommandPacket.Action.BIND_SLOT_1;
            case 2 -> ArcaneCommandPacket.Action.BIND_SLOT_2;
            case 3 -> ArcaneCommandPacket.Action.BIND_SLOT_3;
            default -> ArcaneCommandPacket.Action.BIND_SLOT_0;
        };
        PacketDistributor.sendToServer(new ArcaneCommandPacket(action, key));
        flashSlot = slot;
        flashUntilMs = System.currentTimeMillis() + 550L;
    }

    private BodyProtocol.Availability protocolAvailability(ActiveSkills.Choice choice) {
        if (choice == null || choice.protocol() == null || minecraft == null || minecraft.player == null) return null;
        return choice.protocol().availability(minecraft.player);
    }

    private String skillStatus(ActiveSkills.Choice choice) {
        BodyProtocol.Availability avail = protocolAvailability(choice);
        if (avail != null) {
            if (!avail.castable()) return Component.translatable("gui.arsenalgraft.composer.offline").getString();
            if (avail.status() == BodyProtocol.Status.DEGRADED) {
                return Component.translatable("gui.arsenalgraft.composer.degraded").getString();
            }
        }
        int cooldown = cooldownTicks(choice);
        if (cooldown > 0) {
            return Component.translatable("gui.arsenalgraft.wheel.cd",
                    String.format(java.util.Locale.ROOT, "%.1f", cooldown / 20.0F)).getString();
        }
        return Component.translatable("gui.arsenalgraft.wheel.ready").getString();
    }

    private int skillStatusColor(ActiveSkills.Choice choice, int hubAccent) {
        BodyProtocol.Availability avail = protocolAvailability(choice);
        if (avail != null) {
            if (!avail.castable()) return 0xFF9EA8B4;
            if (avail.status() == BodyProtocol.Status.DEGRADED) return 0xFFE6A23C;
        }
        return cooldownTicks(choice) > 0 ? ArsenalScreenStyle.COPPER : hubAccent;
    }

    public static int cooldownTicks(ActiveSkills.Choice choice) {
        if (choice == null) return 0;
        if (choice.entry() != null) return choice.entry().cooldown();
        return choice.protocol() == null ? 0 : ActiveSkills.clientCooldown(choice.key());
    }

    public static int maxCooldownTicks(ActiveSkills.Choice choice) {
        if (choice == null) return 0;
        if (choice.entry() != null) return choice.entry().maxCooldown();
        return choice.protocol() == null ? 0 : ProtocolCost.compute(choice.protocol(), 1).cooldownTicks();
    }

    public static int routeColor(ActiveSkills.Choice choice) {
        Minecraft mc = Minecraft.getInstance();
        return ProtocolIcons.accentColor(mc.player, choice);
    }

    public static void drawChoiceIcon(GuiGraphics g, ActiveSkills.Choice choice, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        ProtocolIcons.drawChoice(g, mc.player, choice, x, y, size);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}
}
