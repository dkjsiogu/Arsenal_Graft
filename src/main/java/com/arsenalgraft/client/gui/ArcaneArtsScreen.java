package com.arsenalgraft.client.gui;

import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.ArsenalKeyBindings;
import com.arsenalgraft.client.gui.widget.ArsenalButton;
import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.magic.BodyProtocol;
import com.arsenalgraft.magic.ProtocolCatalog;
import com.arsenalgraft.magic.ProtocolCost;
import com.arsenalgraft.magic.ProtocolGrammar;
import com.arsenalgraft.magic.ProtocolGrantResolver;
import com.arsenalgraft.network.ArcaneCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 躯体反射弧配装与三击编排面板（Shift + R）：
 * <ul>
 *   <li><b>反射弧列表页</b>：所有原生器官主动技、自定义反射弧与法术书可自由绑定至 R / Z / X / C；
 *       无法身时自动折叠法身指令区，腾出空间显示跨器官「一键试装」推荐卡片；</li>
 *   <li><b>+ 编排新弧页</b>：3 步点选「投射方式 → 动作动词 → 0~2 协同耦合」，实时预览图标、冷却与燃料，一键保存并绑槽。</li>
 * </ul>
 */
public final class ArcaneArtsScreen extends Screen {
    private static final int SLOT_PILL_W = 22;
    private static final int SLOT_PILL_GAP = 3;
    private static final int TAB_W = 86;
    private static final int TAB_H = 15;
    private static final int EDIT_BTN_W = 16;

    private int left, top, panelWidth, panelHeight, rows, scroll;
    private boolean composerMode;
    private String editingProtocolId = "";
    private ProtocolGrammar.Delivery selectedDelivery = ProtocolGrammar.Delivery.SELF;
    private ProtocolGrammar.Verb selectedVerb = ProtocolGrammar.Verb.STASIS_SHELL;
    private final List<ProtocolGrammar.Coupling> selectedCouplings = new ArrayList<>(2);
    private int targetSlot = 0;

    private List<ActiveSkills.Choice> choices = List.of();
    private ProtocolGrantResolver.GrantedCapabilities grants = ProtocolGrantResolver.resolve(List.of());
    private BodyProtocol starterRecommendation;
    private final List<ArsenalButton> commands = new ArrayList<>();

    public ArcaneArtsScreen() { super(Component.translatable("gui.arsenalgraft.composer.title")); }

    @Override protected void init() {
        panelWidth = Math.min(410, width - 24);
        panelHeight = Math.min(284, height - 24);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        commands.clear();
        int buttonWidth = (panelWidth - 30) / 2;
        var actions = List.of(ArcaneCommandPacket.Action.FOLLOW, ArcaneCommandPacket.Action.GUARD,
                ArcaneCommandPacket.Action.FOCUS, ArcaneCommandPacket.Action.RETURN);
        for (int i = 0; i < actions.size(); i++) {
            var action = actions.get(i);
            var button = ArsenalButton.of(left + 12 + (i % 2) * (buttonWidth + 6),
                    top + panelHeight - 86 + (i / 2) * 24, buttonWidth, 20, commandName(action),
                    clicked -> { PacketDistributor.sendToServer(new ArcaneCommandPacket(action, "")); onClose(); });
            commands.add(addRenderableWidget(button));
        }
        addRenderableWidget(ArsenalButton.of(left + 12, top + panelHeight - 30, panelWidth - 24, 18,
                Component.translatable("gui.arsenalgraft.arcane.close"), clicked -> onClose()));
        tick();
    }

    public static Component commandName(ArcaneCommandPacket.Action action) {
        return Component.translatable(switch (action) {
            case FOLLOW -> "gui.arsenalgraft.arcane.follow";
            case GUARD -> "gui.arsenalgraft.arcane.guard";
            case FOCUS -> "gui.arsenalgraft.arcane.focus";
            case RETURN -> "gui.arsenalgraft.arcane.return";
            default -> "gui.arsenalgraft.arcane.select";
        });
    }

    @Override public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) { onClose(); return; }
        choices = ActiveSkills.choices(minecraft.player);
        grants = ProtocolGrantResolver.resolve(minecraft.player);
        var data = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean hasProjection = projection() != null;
        starterRecommendation = !hasProjection && data.getCustomProtocols().size() < BodyProtocol.MAX_PROTOCOLS
                ? ProtocolCatalog.recommendStarter(minecraft.player) : null;

        int listReservedBottom = hasProjection ? 109 : (starterRecommendation != null ? 72 : 40);
        rows = Math.max(2, (panelHeight - 45 - listReservedBottom) / 24);
        scroll = Math.min(scroll, Math.max(0, choices.size() - rows));

        for (var button : commands) {
            button.visible = !composerMode && hasProjection;
            button.active = !composerMode && hasProjection;
        }
    }

    private ArcaneIncarnationEntity projection() {
        if (minecraft == null || minecraft.player == null || minecraft.level == null) return null;
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof ArcaneIncarnationEntity projection
                    && projection.ownerId().equals(minecraft.player.getUUID())) return projection;
        }
        return null;
    }

    private int pillsStartX() {
        return left + panelWidth - 16 - (SLOT_PILL_W * 4 + SLOT_PILL_GAP * 3);
    }

    private int tabListX() { return left + panelWidth - 12 - TAB_W * 2 - 4; }
    private int tabComposeX() { return left + panelWidth - 12 - TAB_W; }
    private int tabY() { return top + 9; }

    private void openComposer(BodyProtocol existing) {
        composerMode = true;
        selectedCouplings.clear();
        if (existing != null) {
            editingProtocolId = existing.id();
            selectedDelivery = existing.delivery();
            selectedVerb = existing.verb();
            for (var c : existing.couplings()) {
                if (grants.has(c) && selectedCouplings.size() < BodyProtocol.MAX_COUPLINGS) selectedCouplings.add(c);
            }
            var data = minecraft != null && minecraft.player != null
                    ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
            int bound = data == null ? -1 : data.findQuickSkillSlot(existing.id());
            targetSlot = bound >= 0 ? bound : firstFreeSlot(data);
        } else {
            editingProtocolId = "";
            selectedDelivery = firstUnlockedDelivery();
            selectedVerb = firstUnlockedVerb();
            var data = minecraft != null && minecraft.player != null
                    ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
            targetSlot = firstFreeSlot(data);
        }
        for (var button : commands) { button.visible = false; button.active = false; }
    }

    private int firstFreeSlot(PlayerModificationData data) {
        if (data == null) return 0;
        for (int i = 0; i < 4; i++) if (data.getQuickSkillSlot(i).isEmpty()) return i;
        return 0;
    }

    private ProtocolGrammar.Delivery firstUnlockedDelivery() {
        for (var d : ProtocolGrammar.Delivery.values()) {
            if (d != ProtocolGrammar.Delivery.SELF && grants.has(d)) return d;
        }
        return ProtocolGrammar.Delivery.SELF;
    }

    private ProtocolGrammar.Verb firstUnlockedVerb() {
        for (var v : ProtocolGrammar.Verb.values()) if (grants.has(v)) return v;
        return ProtocolGrammar.Verb.STASIS_SHELL;
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x70101620);
        ArsenalScreenStyle.drawMagicPanel(g, left, top, panelWidth, panelHeight);

        // 标题与右上双模式页签
        int titleMaxW = tabListX() - (left + 12) - 8;
        g.drawString(font, ClientTextUtil.trimToWidth(font, title.getString(), Math.max(40, titleMaxW)),
                left + 12, top + 12, ArsenalScreenStyle.MAGIC_TEXT, false);
        drawTab(g, tabListX(), tabY(), TAB_W, TAB_H,
                Component.translatable("gui.arsenalgraft.composer.tab_list"), !composerMode, mouseX, mouseY);
        drawTab(g, tabComposeX(), tabY(), TAB_W, TAB_H,
                Component.translatable(editingProtocolId.isEmpty()
                        ? "gui.arsenalgraft.composer.tab_new" : "gui.arsenalgraft.composer.edit"),
                composerMode, mouseX, mouseY);

        if (composerMode) {
            renderComposer(g, mouseX, mouseY);
        } else {
            renderList(g, mouseX, mouseY);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTab(GuiGraphics g, int x, int y, int w, int h, Component label, boolean active, int mx, int my) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = active ? 0xFF1F3644 : hover ? 0xFF16242E : 0xFF0C1219;
        int border = active ? ArsenalScreenStyle.ACCENT : hover ? ArsenalScreenStyle.ACCENT_DIM : ArsenalScreenStyle.LINE;
        g.fill(x, y, x + w, y + h, bg);
        ArsenalScreenStyle.border1px(g, x, y, w, h, border);
        if (active) g.fill(x + 1, y + 1, x + w - 1, y + 2, ArsenalScreenStyle.ACCENT);
        g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, label.getString(), w - 6),
                x + w / 2, y + 4, active ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM);
    }

    private void renderList(GuiGraphics g, int mouseX, int mouseY) {
        line(g, Component.translatable("gui.arsenalgraft.arcane.controls"), top + 28, ArsenalScreenStyle.MAGIC_DIM);

        var data = minecraft != null && minecraft.player != null
                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
        int pillsX = pillsStartX();
        int y = top + 45;
        if (choices.isEmpty()) {
            line(g, Component.translatable("gui.arsenalgraft.arcane.empty"), y + 8, ArsenalScreenStyle.MAGIC_DIM);
        }
        for (int i = scroll; i < Math.min(choices.size(), scroll + rows); i++) {
            var choice = choices.get(i);
            int boundSlot = data == null ? -1 : data.findQuickSkillSlot(choice.key());
            BodyProtocol.Availability avail = choice.protocol() != null && minecraft != null && minecraft.player != null
                    ? choice.protocol().availability(minecraft.player) : null;
            boolean offline = avail != null && !avail.castable();
            boolean degraded = avail != null && avail.status() == BodyProtocol.Status.DEGRADED;
            int accent = offline ? 0xFF6B7785 : ActiveSkillWheelScreen.routeColor(choice);

            ArsenalScreenStyle.drawCard(g, left + 12, y, panelWidth - 24, 22, boundSlot >= 0 && !offline);
            g.fill(left + 12, y + 1, left + 15, y + 21, accent);
            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 0.45F);
            ActiveSkillWheelScreen.drawChoiceIcon(g, choice, left + 18, y + 4, 14);
            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 1.0F);

            // 自定义协议行提供微型 [编] / [×] 按钮
            int rightReserve = pillsX;
            if (choice.isProtocol()) {
                int delX = pillsX - EDIT_BTN_W - 4;
                int editX = delX - EDIT_BTN_W - 2;
                drawMiniAction(g, editX, y + 4, EDIT_BTN_W, 14, "✎", ArsenalScreenStyle.ACCENT, mouseX, mouseY);
                drawMiniAction(g, delX, y + 4, EDIT_BTN_W, 14, "×", 0xFFE05248, mouseX, mouseY);
                rightReserve = editX - 4;
            }

            // 状态徽标（降级/离线）
            int badgeW = 0;
            if (offline || degraded) {
                String tag = Component.translatable(offline
                        ? "gui.arsenalgraft.composer.offline" : "gui.arsenalgraft.composer.degraded").getString();
                badgeW = font.width(tag) + 8;
                int bx = rightReserve - badgeW;
                int bColor = offline ? 0xFF8C96A4 : 0xFFE6A23C;
                g.fill(bx, y + 5, bx + badgeW, y + 17, offline ? 0xCC161C22 : 0xCC2A2012);
                ArsenalScreenStyle.border1px(g, bx, y + 5, badgeW, 12, bColor);
                g.drawCenteredString(font, tag, bx + badgeW / 2, y + 7, bColor);
                rightReserve = bx - 4;
            }

            int maxNameW = Math.max(40, rightReserve - (left + 38));
            String displayTitle = choice.name().getString();
            if (choice.protocol() != null && !choice.protocol().couplings().isEmpty()) {
                StringBuilder sb = new StringBuilder(displayTitle).append(" · ");
                var couplings = choice.protocol().couplings();
                for (int ci = 0; ci < couplings.size(); ci++) {
                    if (ci > 0) sb.append('+');
                    sb.append(Component.translatable(couplings.get(ci).translationKey()).getString());
                }
                displayTitle = sb.toString();
            }
            g.drawString(font, ClientTextUtil.trimToWidth(font, displayTitle, maxNameW),
                    left + 36, y + 7, offline ? ArsenalScreenStyle.TEXT_FAINT : (boundSlot >= 0 ? accent : ArsenalScreenStyle.MAGIC_TEXT), false);

            // 4 个自由快捷槽绑定按钮 [R][Z][X][C]
            for (int slot = 0; slot < 4; slot++) {
                int px = pillsX + slot * (SLOT_PILL_W + SLOT_PILL_GAP);
                int py = y + 4;
                boolean assignedHere = boundSlot == slot;
                boolean hover = mouseX >= px && mouseX < px + SLOT_PILL_W && mouseY >= py && mouseY < py + 14;
                int bg = assignedHere ? 0xFF233845 : hover ? 0xFF1A2833 : 0xFF0D141B;
                int border = assignedHere ? accent : hover ? ArsenalScreenStyle.ACCENT_DIM : ArsenalScreenStyle.LINE;
                g.fill(px, py, px + SLOT_PILL_W, py + 14, bg);
                ArsenalScreenStyle.border1px(g, px, py, SLOT_PILL_W, 14, border);
                String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(slot));
                g.drawCenteredString(font, keyText, px + SLOT_PILL_W / 2, py + 3,
                        assignedHere ? accent : ArsenalScreenStyle.TEXT_DIM);
            }

            int cooldown = ActiveSkillWheelScreen.cooldownTicks(choice);
            int maxCooldown = ActiveSkillWheelScreen.maxCooldownTicks(choice);
            if (cooldown > 0 && maxCooldown > 0) {
                float remaining = Math.min(1, (float) cooldown / maxCooldown);
                g.fill(left + 13, y + 20, left + 13 + (int) ((panelWidth - 26) * remaining), y + 21, accent);
            }
            y += 24;
        }
        if (choices.size() > rows) {
            ArsenalScreenStyle.drawScrollbar(g, left + panelWidth - 10, top + 45, rows * 24 - 2,
                    scroll * 24, choices.size() * 24);
        }

        // 底部区域：有法身时保留 4 指令按钮区（兼容 ArcaneArtsAutoShot），无法身时释放为「一键试装」推荐卡片
        var projection = projection();
        if (projection != null) {
            line(g, Component.translatable("gui.arsenalgraft.arcane.projection_state", commandName(
                    ArcaneCommandPacket.Action.valueOf(projection.command().name()))),
                    top + panelHeight - 100, ArsenalScreenStyle.MAGIC_GOLD);
        } else if (starterRecommendation != null && minecraft != null && minecraft.player != null) {
            int sy = top + panelHeight - 64;
            int sw = panelWidth - 24;
            int sh = 28;
            g.fill(left + 12, sy, left + 12 + sw, sy + sh, 0xEE101C26);
            ArsenalScreenStyle.border1px(g, left + 12, sy, sw, sh, ArsenalScreenStyle.ACCENT);
            g.fill(left + 12, sy + 1, left + 15, sy + sh - 1, ArsenalScreenStyle.MAGIC_GOLD);
            ProtocolIcons.drawProtocol(g, minecraft.player, starterRecommendation, left + 20, sy + 6, 16);

            int btnW = 78;
            int btnX = left + 12 + sw - btnW - 6;
            int btnY = sy + 5;
            boolean hoverBtn = mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + 18;
            g.fill(btnX, btnY, btnX + btnW, btnY + 18, hoverBtn ? 0xFF285064 : 0xFF1A3948);
            ArsenalScreenStyle.border1px(g, btnX, btnY, btnW, 18, ArsenalScreenStyle.ACCENT);
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.composer.starter"),
                    btnX + btnW / 2, btnY + 5, ArsenalScreenStyle.MAGIC_GOLD);

            String titleLine = starterRecommendation.displayName().getString();
            int availW = btnX - (left + 42) - 6;
            g.drawString(font, ClientTextUtil.trimToWidth(font, titleLine, availW),
                    left + 42, sy + 5, ArsenalScreenStyle.MAGIC_TEXT, false);
            ProtocolCost cost = ProtocolCost.compute(starterRecommendation, 1);
            String sub = Component.translatable("gui.arsenalgraft.composer.preview_cost",
                    String.format(Locale.ROOT, "%.1f", cost.cooldownTicks() / 20.0F),
                    Math.round(cost.fuelAmount())).getString();
            g.drawString(font, ClientTextUtil.trimToWidth(font, sub, availW),
                    left + 42, sy + 16, ArsenalScreenStyle.TEXT_DIM, false);
        }
    }

    private void renderComposer(GuiGraphics g, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.player == null) return;
        int innerW = panelWidth - 24;
        String hoveredHint = null;

        // 1. 投射方式 (Delivery · 5 枚横向一排)
        g.drawString(font, Component.translatable("gui.arsenalgraft.composer.delivery"),
                left + 12, top + 33, ArsenalScreenStyle.MAGIC_GOLD, false);
        var deliveries = ProtocolGrammar.Delivery.values();
        int dGap = 4;
        int dW = (innerW - dGap * (deliveries.length - 1)) / deliveries.length;
        int dY = top + 44;
        for (int i = 0; i < deliveries.length; i++) {
            var d = deliveries[i];
            int cx = left + 12 + i * (dW + dGap);
            boolean unlocked = grants.has(d);
            boolean selected = d == selectedDelivery;
            boolean hover = mouseX >= cx && mouseX < cx + dW && mouseY >= dY && mouseY < dY + 20;
            int color = unlocked ? (0xFF000000 | d.accentColor()) : 0xFF525E6A;
            drawChip(g, cx, dY, dW, 20, selected, unlocked, hover, color);
            ProtocolIcons.drawDeliveryBadge(g, d, cx + 5, dY + 8, color);
            String text = ClientTextUtil.trimToWidth(font, Component.translatable(d.translationKey()).getString(), dW - 16);
            g.drawString(font, text, cx + 14, dY + 6, unlocked ? (selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.MAGIC_TEXT) : ArsenalScreenStyle.TEXT_FAINT, false);
            if (hover) hoveredHint = grantHint(grants.sourceOf(d));
        }

        // 2. 动作动词 (Verb · 8 枚分 2 排 × 4 列)
        g.drawString(font, Component.translatable("gui.arsenalgraft.composer.verb"),
                left + 12, top + 70, ArsenalScreenStyle.MAGIC_GOLD, false);
        var verbs = ProtocolGrammar.Verb.values();
        int vGap = 4;
        int vW = (innerW - vGap * 3) / 4;
        int vBaseY = top + 81;
        for (int i = 0; i < verbs.length; i++) {
            var v = verbs[i];
            int col = i % 4, row = i / 4;
            int cx = left + 12 + col * (vW + vGap);
            int cy = vBaseY + row * 22;
            boolean unlocked = grants.has(v);
            boolean selected = v == selectedVerb;
            boolean hover = mouseX >= cx && mouseX < cx + vW && mouseY >= cy && mouseY < cy + 19;
            var src = grants.sourceOf(v);
            int color = unlocked ? (src != null ? (0xFF000000 | ProtocolGrammar.routeAccent(src.route())) : (0xFF000000 | v.accentColor())) : 0xFF525E6A;
            drawChip(g, cx, cy, vW, 19, selected, unlocked, hover, color);
            if (src != null && src.templateResourceId() != null) {
                ModificationIcons.drawBare(g, src.templateResourceId(), cx + 4, cy + 4, 11);
            } else {
                g.fill(cx + 5, cy + 6, cx + 11, cy + 12, color);
            }
            String text = ClientTextUtil.trimToWidth(font, Component.translatable(v.translationKey()).getString(), vW - 21);
            g.drawString(font, text, cx + 18, cy + 6, unlocked ? (selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.MAGIC_TEXT) : ArsenalScreenStyle.TEXT_FAINT, false);
            if (hover) hoveredHint = grantHint(src);
        }

        // 3. 协同耦合 (Couplings · 0~2 枚自由开关，2 排 × 4 列)
        g.drawString(font, Component.translatable("gui.arsenalgraft.composer.couplings").append(" (" + selectedCouplings.size() + "/2)"),
                left + 12, top + 129, ArsenalScreenStyle.MAGIC_GOLD, false);
        var couplings = ProtocolGrammar.Coupling.values();
        int cBaseY = top + 140;
        for (int i = 0; i < couplings.length; i++) {
            var c = couplings[i];
            int col = i % 4, row = i / 4;
            int cx = left + 12 + col * (vW + vGap);
            int cy = cBaseY + row * 21;
            boolean unlocked = grants.has(c);
            boolean selected = selectedCouplings.contains(c);
            boolean hover = mouseX >= cx && mouseX < cx + vW && mouseY >= cy && mouseY < cy + 18;
            int color = unlocked ? (0xFF000000 | c.accentColor()) : 0xFF525E6A;
            drawChip(g, cx, cy, vW, 18, selected, unlocked, hover, color);
            g.fill(cx + 5, cy + 7, cx + 9, cy + 11, color);
            String text = ClientTextUtil.trimToWidth(font, Component.translatable(c.translationKey()).getString(), vW - 16);
            g.drawString(font, text, cx + 13, cy + 5, unlocked ? (selected ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.MAGIC_TEXT) : ArsenalScreenStyle.TEXT_FAINT, false);
            if (hover) hoveredHint = grantHint(grants.sourceOf(c));
        }

        // 4. 实时预览卡 + 快捷槽目标 + [保存并装备]
        int py = top + 186;
        g.fill(left + 12, py, left + 12 + innerW, py + 34, 0xEE0D1620);
        boolean canSave = grants.has(selectedDelivery) && grants.has(selectedVerb);
        var data = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        boolean atLimit = editingProtocolId.isEmpty() && data.getCustomProtocols().size() >= BodyProtocol.MAX_PROTOCOLS;
        ArsenalScreenStyle.border1px(g, left + 12, py, innerW, 34, canSave && !atLimit ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE);

        BodyProtocol preview = new BodyProtocol(editingProtocolId.isEmpty() ? "proto:p0" : editingProtocolId,
                selectedDelivery, selectedVerb, selectedCouplings);
        ProtocolIcons.drawProtocol(g, minecraft.player, preview, left + 18, py + 9, 16);

        StringBuilder formula = new StringBuilder()
                .append(Component.translatable(selectedDelivery.translationKey()).getString())
                .append(" ➔ ")
                .append(Component.translatable(selectedVerb.translationKey()).getString());
        if (!selectedCouplings.isEmpty()) {
            formula.append(" (+");
            for (int i = 0; i < selectedCouplings.size(); i++) {
                if (i > 0) formula.append(" · ");
                formula.append(Component.translatable(selectedCouplings.get(i).translationKey()).getString());
            }
            formula.append(")");
        }
        g.drawString(font, ClientTextUtil.trimToWidth(font, formula.toString(), innerW - 34),
                left + 40, py + 6, ArsenalScreenStyle.MAGIC_TEXT, false);

        ProtocolCost cost = ProtocolCost.compute(preview, 1, selectedCouplings);
        String secondLine = hoveredHint != null ? hoveredHint : (atLimit
                ? Component.translatable("gui.arsenalgraft.composer.limit_reached").getString()
                : Component.translatable("gui.arsenalgraft.composer.preview_cost",
                String.format(Locale.ROOT, "%.1f", cost.cooldownTicks() / 20.0F),
                Math.round(cost.fuelAmount())).getString());
        g.drawString(font, ClientTextUtil.trimToWidth(font, secondLine, innerW - 34),
                left + 40, py + 19, hoveredHint != null ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_DIM, false);

        // 底部保存动作条（y = top + 226..244）
        int barY = top + 226;
        for (int slot = 0; slot < 4; slot++) {
            int sx = left + 12 + slot * (SLOT_PILL_W + 3);
            boolean sel = targetSlot == slot;
            boolean hover = mouseX >= sx && mouseX < sx + SLOT_PILL_W && mouseY >= barY && mouseY < barY + 18;
            g.fill(sx, barY, sx + SLOT_PILL_W, barY + 18, sel ? 0xFF233845 : hover ? 0xFF16242E : 0xFF0D141B);
            ArsenalScreenStyle.border1px(g, sx, barY, SLOT_PILL_W, 18, sel ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE);
            String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(slot));
            g.drawCenteredString(font, keyText, sx + SLOT_PILL_W / 2, barY + 5, sel ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.TEXT_DIM);
        }
        int saveBtnX = left + 12 + 4 * (SLOT_PILL_W + 3) + 6;
        int delBtnW = editingProtocolId.isEmpty() ? 0 : 54;
        int saveBtnW = left + panelWidth - 12 - saveBtnX - (delBtnW > 0 ? delBtnW + 4 : 0);
        boolean saveEnabled = canSave && !atLimit;
        boolean hoverSave = mouseX >= saveBtnX && mouseX < saveBtnX + saveBtnW && mouseY >= barY && mouseY < barY + 18;
        g.fill(saveBtnX, barY, saveBtnX + saveBtnW, barY + 18,
                !saveEnabled ? 0xFF14191F : hoverSave ? 0xFF28556B : 0xFF1A3E50);
        ArsenalScreenStyle.border1px(g, saveBtnX, barY, saveBtnW, 18,
                saveEnabled ? ArsenalScreenStyle.ACCENT : ArsenalScreenStyle.LINE);
        g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.composer.save_equip"),
                saveBtnX + saveBtnW / 2, barY + 5, saveEnabled ? ArsenalScreenStyle.MAGIC_GOLD : ArsenalScreenStyle.TEXT_FAINT);

        if (delBtnW > 0) {
            int delX = saveBtnX + saveBtnW + 4;
            boolean hoverDel = mouseX >= delX && mouseX < delX + delBtnW && mouseY >= barY && mouseY < barY + 18;
            g.fill(delX, barY, delX + delBtnW, barY + 18, hoverDel ? 0xFF4A1F26 : 0xFF2E1418);
            ArsenalScreenStyle.border1px(g, delX, barY, delBtnW, 18, 0xFFE05248);
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.composer.delete"),
                    delX + delBtnW / 2, barY + 5, 0xFFF28B82);
        }
    }

    private void drawChip(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean unlocked, boolean hover, int color) {
        int bg = !unlocked ? 0x990A0F14 : (selected ? 0xEE1A2E3A : (hover ? 0xEE14222B : 0xDD0D141B));
        int border = !unlocked ? 0xFF26313C : (selected ? color : (hover ? ArsenalScreenStyle.ACCENT_DIM : ArsenalScreenStyle.LINE));
        g.fill(x, y, x + w, y + h, bg);
        ArsenalScreenStyle.border1px(g, x, y, w, h, border);
        if (selected && unlocked) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        }
    }

    private void drawMiniAction(GuiGraphics g, int x, int y, int w, int h, String glyph, int accent, int mx, int my) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hover ? 0xFF1D2C36 : 0xFF0E151C);
        ArsenalScreenStyle.border1px(g, x, y, w, h, hover ? accent : ArsenalScreenStyle.LINE);
        g.drawCenteredString(font, glyph, x + w / 2, y + 3, hover ? accent : ArsenalScreenStyle.TEXT_DIM);
    }

    private String grantHint(ProtocolGrantResolver.OrganGrant src) {
        if (src == null) return Component.translatable("gui.arsenalgraft.composer.locked_hint").getString();
        var id = src.templateResourceId();
        var template = id == null ? null : ModificationRegistry.getTemplate(id);
        String name = template != null ? template.getDisplayName().getString()
                : (id != null ? id.getPath() : src.templateId());
        return Component.translatable("gui.arsenalgraft.composer.granted_by", name).getString();
    }

    private void line(GuiGraphics g, Component text, int y, int color) {
        g.drawString(font, ClientTextUtil.trimToWidth(font, text.getString(), panelWidth - 24), left + 12, y, color, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) {
            // 顶部页签点击
            if (y >= tabY() && y < tabY() + TAB_H) {
                if (x >= tabListX() && x < tabListX() + TAB_W) {
                    composerMode = false;
                    tick();
                    return true;
                }
                if (x >= tabComposeX() && x < tabComposeX() + TAB_W) {
                    if (!composerMode) openComposer(null);
                    return true;
                }
            }
            if (composerMode) {
                if (handleComposerClick(x, y)) return true;
            } else {
                if (handleListClick(x, y)) return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    private boolean handleListClick(double x, double y) {
        // 「一键试装」按钮点击
        if (starterRecommendation != null && projection() == null && minecraft != null && minecraft.player != null) {
            int sy = top + panelHeight - 64;
            int btnW = 78;
            int btnX = left + panelWidth - 12 - btnW - 6;
            int btnY = sy + 5;
            if (x >= btnX && x < btnX + btnW && y >= btnY && y < btnY + 18) {
                var data = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                int slot = firstFreeSlot(data);
                sendSaveProtocol("", starterRecommendation.delivery(), starterRecommendation.verb(),
                        starterRecommendation.couplings(), slot);
                return true;
            }
        }

        int index = scroll + (int) ((y - top - 45) / 24);
        if (x >= left + 12 && x < left + panelWidth - 12 && y >= top + 45
                && y < top + 45 + rows * 24 && index >= 0 && index < choices.size()) {
            ActiveSkills.Choice choice = choices.get(index);
            int pillsX = pillsStartX();
            if (x >= pillsX) {
                for (int slot = 0; slot < 4; slot++) {
                    int px = pillsX + slot * (SLOT_PILL_W + SLOT_PILL_GAP);
                    if (x >= px && x < px + SLOT_PILL_W) {
                        var data = minecraft != null && minecraft.player != null
                                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
                        boolean alreadyHere = data != null && choice.key().equals(data.getQuickSkillSlot(slot));
                        ArcaneCommandPacket.Action action = switch (slot) {
                            case 1 -> ArcaneCommandPacket.Action.BIND_SLOT_1;
                            case 2 -> ArcaneCommandPacket.Action.BIND_SLOT_2;
                            case 3 -> ArcaneCommandPacket.Action.BIND_SLOT_3;
                            default -> ArcaneCommandPacket.Action.BIND_SLOT_0;
                        };
                        PacketDistributor.sendToServer(new ArcaneCommandPacket(action, alreadyHere ? "" : choice.key()));
                        return true;
                    }
                }
            }
            if (choice.isProtocol()) {
                int delX = pillsX - EDIT_BTN_W - 4;
                int editX = delX - EDIT_BTN_W - 2;
                if (x >= editX && x < editX + EDIT_BTN_W) {
                    openComposer(choice.protocol());
                    return true;
                }
                if (x >= delX && x < delX + EDIT_BTN_W) {
                    PacketDistributor.sendToServer(new ArcaneCommandPacket(
                            ArcaneCommandPacket.Action.DELETE_PROTOCOL, choice.key()));
                    return true;
                }
            }
            // 点击整行左侧保持兼容既有主槽（Slot 0）选择与 ArcaneArtsAutoShot
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SELECT, choice.key()));
            return true;
        }
        return false;
    }

    private boolean handleComposerClick(double x, double y) {
        if (minecraft == null || minecraft.player == null) return false;
        int innerW = panelWidth - 24;

        // 1. Delivery chips
        var deliveries = ProtocolGrammar.Delivery.values();
        int dGap = 4;
        int dW = (innerW - dGap * (deliveries.length - 1)) / deliveries.length;
        int dY = top + 44;
        if (y >= dY && y < dY + 20) {
            for (int i = 0; i < deliveries.length; i++) {
                int cx = left + 12 + i * (dW + dGap);
                if (x >= cx && x < cx + dW) {
                    if (grants.has(deliveries[i])) selectedDelivery = deliveries[i];
                    return true;
                }
            }
        }

        // 2. Verb chips
        var verbs = ProtocolGrammar.Verb.values();
        int vGap = 4;
        int vW = (innerW - vGap * 3) / 4;
        int vBaseY = top + 81;
        for (int i = 0; i < verbs.length; i++) {
            int cx = left + 12 + (i % 4) * (vW + vGap);
            int cy = vBaseY + (i / 4) * 22;
            if (x >= cx && x < cx + vW && y >= cy && y < cy + 19) {
                if (grants.has(verbs[i])) selectedVerb = verbs[i];
                return true;
            }
        }

        // 3. Coupling chips (0..2 with oldest-swap)
        var couplings = ProtocolGrammar.Coupling.values();
        int cBaseY = top + 140;
        for (int i = 0; i < couplings.length; i++) {
            int cx = left + 12 + (i % 4) * (vW + vGap);
            int cy = cBaseY + (i / 4) * 21;
            if (x >= cx && x < cx + vW && y >= cy && y < cy + 18) {
                var c = couplings[i];
                if (!grants.has(c)) return true;
                if (selectedCouplings.contains(c)) {
                    selectedCouplings.remove(c);
                } else {
                    if (selectedCouplings.size() >= BodyProtocol.MAX_COUPLINGS) selectedCouplings.removeFirst();
                    selectedCouplings.add(c);
                }
                return true;
            }
        }

        // 4. Target slot pills & Save/Delete buttons
        int barY = top + 226;
        if (y >= barY && y < barY + 18) {
            for (int slot = 0; slot < 4; slot++) {
                int sx = left + 12 + slot * (SLOT_PILL_W + 3);
                if (x >= sx && x < sx + SLOT_PILL_W) {
                    targetSlot = slot;
                    return true;
                }
            }
            int saveBtnX = left + 12 + 4 * (SLOT_PILL_W + 3) + 6;
            int delBtnW = editingProtocolId.isEmpty() ? 0 : 54;
            int saveBtnW = left + panelWidth - 12 - saveBtnX - (delBtnW > 0 ? delBtnW + 4 : 0);
            if (x >= saveBtnX && x < saveBtnX + saveBtnW) {
                var data = minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                boolean atLimit = editingProtocolId.isEmpty() && data.getCustomProtocols().size() >= BodyProtocol.MAX_PROTOCOLS;
                if (!atLimit && grants.has(selectedDelivery) && grants.has(selectedVerb)) {
                    sendSaveProtocol(editingProtocolId, selectedDelivery, selectedVerb, selectedCouplings, targetSlot);
                    composerMode = false;
                    editingProtocolId = "";
                    tick();
                }
                return true;
            }
            if (delBtnW > 0) {
                int delX = saveBtnX + saveBtnW + 4;
                if (x >= delX && x < delX + delBtnW) {
                    PacketDistributor.sendToServer(new ArcaneCommandPacket(
                            ArcaneCommandPacket.Action.DELETE_PROTOCOL, editingProtocolId));
                    composerMode = false;
                    editingProtocolId = "";
                    tick();
                    return true;
                }
            }
        }
        return false;
    }

    private void sendSaveProtocol(String id, ProtocolGrammar.Delivery delivery, ProtocolGrammar.Verb verb,
                                  List<ProtocolGrammar.Coupling> couplings, int slot) {
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i < couplings.size(); i++) {
            if (i > 0) csv.append(',');
            csv.append(couplings.get(i).id());
        }
        String payload = (id == null ? "" : id) + "|" + delivery.id() + "|" + verb.id() + "|"
                + csv + "|" + slot + "|";
        PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.SAVE_PROTOCOL, payload));
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!composerMode) {
            scroll = Math.max(0, Math.min(Math.max(0, choices.size() - rows), scroll - (int) Math.signum(vertical)));
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}
}
