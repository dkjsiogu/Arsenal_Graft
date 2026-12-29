package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArsenalKeyBindings;
import com.arsenalgraft.client.hud.HudSkin;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 按住转轮键（默认 V）弹出的 360° 透明主动技能转轮，不暂停游戏：
 * <ul>
 *   <li>鼠标轻甩至任意技能 + <b>左键</b>：立即施放该技能并关闭转轮；</li>
 *   <li>鼠标轻甩至任意技能 + <b>松开转轮键</b>：将该技能切入快捷槽 1（R）并关闭；</li>
 *   <li>悬停技能时按 <b>1 / 2 / 3 / 4</b>：秒绑到对应快捷槽（R / G / Z / X），转轮保持打开方便连续配装；</li>
 *   <li><b>右键</b>已绑定技能：从快捷槽清空；<b>ESC</b>：取消。</li>
 * </ul>
 */
public final class ActiveSkillWheelScreen extends Screen {
    private static final int WHEEL_RADIUS = 82;
    private static final int DEADZONE_SQR = 18 * 18;
    private static final int NODE_W = 58;
    private static final int NODE_H = 34;

    private List<ActiveSkills.Choice> choices = List.of();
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
        if (!isWheelKeyHeld()) {
            confirmReleaseAndClose();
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

    private void confirmReleaseAndClose() {
        if (releasedByAction) return;
        releasedByAction = true;
        if (hovered >= 0 && hovered < choices.size()) {
            PacketDistributor.sendToServer(new ArcaneCommandPacket(
                    ArcaneCommandPacket.Action.BIND_SLOT_0, choices.get(hovered).key()));
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refreshChoices();
        int cx = width / 2;
        int cy = height / 2;
        hovered = pickSlice(mouseX, mouseY, cx, cy);

        // 轻度暗角突出转轮主体，同时保持视野清晰
        g.fill(0, 0, width, height, 0x38080D12);

        // 中心仪表盘（显示当前悬停技能名、路线色、冷却与快捷绑槽状态）
        int hubW = 92;
        int hubH = 54;
        int hx = cx - hubW / 2;
        int hy = cy - hubH / 2;
        ActiveSkills.Choice active = hovered >= 0 && hovered < choices.size() ? choices.get(hovered) : null;
        int hubAccent = active != null ? routeColor(active) : ArsenalScreenStyle.ACCENT_DIM;
        g.fill(hx, hy, hx + hubW, hy + hubH, 0xE60C1218);
        ArsenalScreenStyle.border1px(g, hx, hy, hubW, hubH, hubAccent);
        g.fill(hx + 4, hy + 1, hx + hubW - 4, hy + 3, hubAccent);

        if (choices.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.wheel.empty"),
                    cx, cy - 4, ArsenalScreenStyle.TEXT_DIM);
        } else if (active != null) {
            int iconX = cx - 7;
            drawChoiceIcon(g, active, iconX, hy + 6, 14);
            String label = ClientTextUtil.trimToWidth(font, active.name().getString(), hubW - 8);
            g.drawCenteredString(font, label, cx, hy + 23, ArsenalScreenStyle.TEXT);
            String status = skillStatus(active);
            int statusColor = active.entry() != null && !active.entry().ready()
                    ? ArsenalScreenStyle.COPPER : hubAccent;
            g.drawCenteredString(font, ClientTextUtil.trimToWidth(font, status, hubW - 8), cx, hy + 36, statusColor);
        } else {
            g.drawCenteredString(font, Component.translatable("ui.arsenalgraft.radial_wheel"),
                    cx, cy - 10, ArsenalScreenStyle.TEXT);
            g.drawCenteredString(font, Component.translatable("gui.arsenalgraft.wheel.count", choices.size()),
                    cx, cy + 4, ArsenalScreenStyle.TEXT_DIM);
        }

        // 外环技能节点（360° 均匀分布）
        int count = choices.size();
        int radius = count > 8 ? WHEEL_RADIUS + 14 : WHEEL_RADIUS;
        var data = minecraft != null && minecraft.player != null
                ? minecraft.player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA) : null;
        long nowMs = System.currentTimeMillis();

        for (int i = 0; i < count; i++) {
            ActiveSkills.Choice choice = choices.get(i);
            double angle = -Math.PI / 2.0 + (i * Math.PI * 2.0 / count);
            int nx = cx + (int) Math.round(Math.cos(angle) * radius) - NODE_W / 2;
            int ny = cy + (int) Math.round(Math.sin(angle) * radius) - NODE_H / 2;
            boolean isHover = i == hovered;
            int color = routeColor(choice);
            int boundSlot = data == null ? -1 : data.findQuickSkillSlot(choice.key());
            boolean flashing = boundSlot >= 0 && boundSlot == flashSlot && nowMs < flashUntilMs;

            int bg = isHover ? 0xEE182632 : 0xD80D141B;
            int border = flashing ? 0xFFFFE07A : isHover ? color : (boundSlot >= 0 ? color : ArsenalScreenStyle.LINE);
            g.fill(nx, ny, nx + NODE_W, ny + NODE_H, bg);
            ArsenalScreenStyle.border1px(g, nx, ny, NODE_W, NODE_H, border);
            if (isHover || boundSlot >= 0) {
                g.fill(nx + 1, ny + 1, nx + NODE_W - 1, ny + 3, flashing ? 0xFFFFE07A : color);
            }

            // 图标与短名
            drawChoiceIcon(g, choice, nx + (NODE_W - 14) / 2, ny + 5, 14);
            String shortName = ClientTextUtil.trimToWidth(font, choice.name().getString(), NODE_W - 4);
            g.drawCenteredString(font, shortName, nx + NODE_W / 2, ny + 22,
                    isHover ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM);

            // 快捷槽键帽标记（R / G / Z / X）
            if (boundSlot >= 0) {
                String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(boundSlot));
                int kw = Math.max(10, font.width(keyText) + 4);
                g.fill(nx + 1, ny + 1, nx + 1 + kw, ny + 11, 0xE0141C24);
                g.drawString(font, keyText, nx + 3, ny + 2, color, false);
            }

            // 冷却遮罩条
            if (choice.entry() != null && choice.entry().cooldown() > 0 && choice.entry().maxCooldown() > 0) {
                float ratio = Mth.clamp((float) choice.entry().cooldown() / choice.entry().maxCooldown(), 0.0F, 1.0F);
                int h = Math.max(2, Math.round((NODE_H - 2) * ratio));
                g.fill(nx + 1, ny + NODE_H - 1 - h, nx + NODE_W - 1, ny + NODE_H - 1, 0x80080C10);
                String sec = String.format(java.util.Locale.ROOT, "%.1f", choice.entry().cooldown() / 20.0F);
                g.drawCenteredString(font, sec, nx + NODE_W / 2, ny + 9, ArsenalScreenStyle.COPPER);
            }
        }

        // 底部精简操作条
        Component hint = Component.translatable("gui.arsenalgraft.wheel.hint");
        int hintW = font.width(hint) + 14;
        int hintY = Math.min(height - 20, cy + radius + NODE_H / 2 + 10);
        g.fill(cx - hintW / 2, hintY - 3, cx + hintW / 2, hintY + 11, 0xCC0A1016);
        g.drawCenteredString(font, hint, cx, hintY, ArsenalScreenStyle.TEXT_DIM);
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
        int slice = pickSlice((int) mouseX, (int) mouseY, width / 2, height / 2);
        if (slice < 0 || slice >= choices.size()) return super.mouseClicked(mouseX, mouseY, button);
        ActiveSkills.Choice choice = choices.get(slice);
        if (button == 0) {
            // 左键：直接施放所选技能并立即关闭
            releasedByAction = true;
            PacketDistributor.sendToServer(new ArcaneCommandPacket(ArcaneCommandPacket.Action.CAST_KEY, choice.key()));
            onClose();
            return true;
        }
        if (button == 1 && minecraft != null && minecraft.player != null) {
            // 右键：若该技能已绑在某个快捷槽，解除绑定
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
            releasedByAction = true;
            onClose();
            return true;
        }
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
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        InputConstants.Key wheelKey = ArsenalKeyBindings.ACTIVE_SKILL_WHEEL.getKey();
        if (wheelKey.getType() == InputConstants.Type.KEYSYM && keyCode == wheelKey.getValue()) {
            confirmReleaseAndClose();
            return true;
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

    private String skillStatus(ActiveSkills.Choice choice) {
        if (choice.entry() != null && choice.entry().cooldown() > 0) {
            return Component.translatable("gui.arsenalgraft.wheel.cd",
                    String.format(java.util.Locale.ROOT, "%.1f", choice.entry().cooldown() / 20.0F)).getString();
        }
        return Component.translatable("gui.arsenalgraft.wheel.ready").getString();
    }

    public static int routeColor(ActiveSkills.Choice choice) {
        if (choice == null || choice.entry() == null) return ArsenalScreenStyle.TIER_RESONANT;
        BodyRoute route = choice.entry().route();
        return switch (route) {
            case MECHANICAL -> ArsenalScreenStyle.TIER_BASIC;
            case FLESH -> 0xFFE05248;
            case MAGIC -> ArsenalScreenStyle.TIER_AXIOM;
            case SURVIVAL -> 0xFF7AD67A;
            default -> ArsenalScreenStyle.ACCENT;
        };
    }

    public static void drawChoiceIcon(GuiGraphics g, ActiveSkills.Choice choice, int x, int y, int size) {
        if (choice != null && choice.entry() != null) {
            if (ModificationIcons.drawBare(g, choice.entry().templateId(), x, y, size)) return;
        }
        HudSkin.icon(g, HudSkin.ICON_ARCANE, x, y, size);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}
}
