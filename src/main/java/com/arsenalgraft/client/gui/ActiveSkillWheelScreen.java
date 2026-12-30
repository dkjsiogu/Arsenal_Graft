package com.arsenalgraft.client.gui;

import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.client.ArsenalKeyBindings;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.magic.BodyProtocol;
import com.arsenalgraft.magic.ProtocolCost;
import com.arsenalgraft.network.ArcaneCommandPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 按住转轮键（默认 H）弹出的 360° 透明主动技能转轮，不暂停游戏：
 * <ul>
 *   <li>鼠标轻甩至任意技能 + <b>左键</b>：立即施放该技能并关闭转轮；</li>
 *   <li>悬停技能时按 <b>1 / 2 / 3 / 4</b>：秒绑到对应快捷槽（R / Z / X / C），转轮保持打开方便连续配装；</li>
 *   <li><b>右键</b>已绑定技能：从快捷槽清空；</li>
 *   <li><b>松开转轮键</b>或按 <b>ESC</b>：干净关闭（绝不误覆盖主槽 R）。</li>
 * </ul>
 */
public final class ActiveSkillWheelScreen extends Screen {
    private static final int WHEEL_RADIUS = 94;
    private static final int DEADZONE_SQR = 18 * 18;
    private static final int NODE_W = 82;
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        refreshChoices();
        int cx = width / 2;
        int cy = height / 2;
        hovered = pickSlice(mouseX, mouseY, cx, cy);

        // 轻度暗角突出转轮主体，同时保持视野清晰
        g.fill(0, 0, width, height, 0x38080D12);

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
            int iconX = cx - 7;
            drawChoiceIcon(g, active, iconX, hy + 6, 14);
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

            // 复合图标与短名
            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 0.45F);
            drawChoiceIcon(g, choice, nx + (NODE_W - 14) / 2, ny + 5, 14);
            if (offline) g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            String shortName = ClientTextUtil.trimToWidth(font, choice.name().getString(), NODE_W - 4);
            g.drawCenteredString(font, shortName, nx + NODE_W / 2, ny + 22,
                    offline ? ArsenalScreenStyle.TEXT_FAINT : (isHover ? ArsenalScreenStyle.TEXT : ArsenalScreenStyle.TEXT_DIM));

            // 快捷槽键帽标记（R / Z / X / C）
            if (boundSlot >= 0) {
                String keyText = ArsenalKeyBindings.shortKeyLabel(ArsenalKeyBindings.quickSlotKey(boundSlot));
                int kw = Math.max(10, font.width(keyText) + 4);
                g.fill(nx + 1, ny + 1, nx + 1 + kw, ny + 11, 0xE0141C24);
                g.drawString(font, keyText, nx + 3, ny + 2, color, false);
            }

            // 降级警示角标
            if (degraded) {
                g.fill(nx + NODE_W - 6, ny + 3, nx + NODE_W - 2, ny + 7, 0xFFE6A23C);
            }

            // 冷却遮罩条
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

        // 底部精简操作条 + 直达反射弧与键位编排按钮（消灭 Shift+R 暗门）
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
            closeCleanly();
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
            closeCleanly();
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
