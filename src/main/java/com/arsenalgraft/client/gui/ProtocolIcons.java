package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.client.hud.HudSkin;
import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.magic.BodyProtocol;
import com.arsenalgraft.magic.ProtocolGrammar;
import com.arsenalgraft.magic.ProtocolGrantResolver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * 躯体反射弧复合剪影图标渲染器（严格整数像素对齐，50ms 内一眼分辨投射/动作/耦合）。
 *
 * <p>主体直接使用提供该动作动词的真实器官图标（缺失时回退为清晰几何徽记），左下角叠一枚
 * 投射形态微标，右下角叠 1~2 枚耦合色晶点（降级耦合自动置灰）。</p>
 */
public final class ProtocolIcons {
    private ProtocolIcons() {}

    /** 返回技能/协议的主色调（自定义协议优先取动作供给器官的路线色，离线回退暗灰）。 */
    public static int accentColor(Player player, ActiveSkills.Choice choice) {
        if (choice == null) return ArsenalScreenStyle.ACCENT;
        if (choice.entry() != null) {
            return routeColor(choice.entry().route());
        }
        if (choice.protocol() != null) {
            ProtocolGrantResolver.GrantedCapabilities grants = ProtocolGrantResolver.resolve(player);
            BodyProtocol.Availability avail = choice.protocol().availability(grants);
            if (!avail.castable()) return 0xFF6B7785;
            var src = grants.sourceOf(choice.protocol().verb());
            if (src != null) return 0xFF000000 | (ProtocolGrammar.routeAccent(src.route()) & 0x00FFFFFF);
            return 0xFF000000 | (choice.protocol().verb().accentColor() & 0x00FFFFFF);
        }
        return ArsenalScreenStyle.TIER_RESONANT;
    }

    public static int routeColor(BodyRoute route) {
        if (route == null) return ArsenalScreenStyle.ACCENT;
        return switch (route) {
            case MECHANICAL -> ArsenalScreenStyle.TIER_BASIC;
            case FLESH, HETEROGRAFT -> 0xFFE05248;
            case MAGIC -> ArsenalScreenStyle.TIER_AXIOM;
            case SURVIVAL -> 0xFF7AD67A;
            default -> ArsenalScreenStyle.ACCENT;
        };
    }

    /** 渲染统一技能/协议图标（兼容原生改造主动技、自定义反射弧与法术书）。 */
    public static void drawChoice(GuiGraphics g, Player player, ActiveSkills.Choice choice, int x, int y, int size) {
        if (choice == null) {
            HudSkin.icon(g, HudSkin.ICON_ARCANE, x, y, size);
            return;
        }
        if (choice.entry() != null) {
            if (!ModificationIcons.drawBare(g, choice.entry().templateId(), x, y, size)) {
                HudSkin.icon(g, HudSkin.ICON_ARCANE, x, y, size);
            }
            return;
        }
        if (choice.protocol() != null) {
            drawProtocol(g, player, choice.protocol(), x, y, size);
            return;
        }
        HudSkin.icon(g, HudSkin.ICON_ARCANE, x, y, size);
    }

    /** 渲染自定义躯体反射弧的复合图标：真实器官图 + 投射微标 + 耦合角标。 */
    public static void drawProtocol(GuiGraphics g, Player player, BodyProtocol protocol, int x, int y, int size) {
        ProtocolGrantResolver.GrantedCapabilities grants = ProtocolGrantResolver.resolve(player);
        BodyProtocol.Availability avail = protocol.availability(grants);
        boolean online = avail.castable();

        var verbGrant = grants.sourceOf(protocol.verb());
        ResourceLocation organId = verbGrant == null ? null : verbGrant.templateResourceId();
        boolean drewOrgan = organId != null && ModificationIcons.drawBare(g, organId, x, y, size);
        if (!drewOrgan) {
            drawVerbFallbackGlyph(g, protocol.verb(), x, y, size,
                    online ? (0xFF000000 | protocol.verb().accentColor()) : 0xFF6B7785);
        }

        // 左下角：投射方式 5×5 几何微标
        int deliveryColor = online ? (0xFF000000 | protocol.delivery().accentColor()) : 0xFF56606B;
        drawDeliveryBadge(g, protocol.delivery(), x, y + size - 5, deliveryColor);

        // 右下角：最多 2 枚耦合色点（降级耦合画空心灰框）
        List<ProtocolGrammar.Coupling> couplings = protocol.couplings();
        for (int i = 0; i < couplings.size() && i < 2; i++) {
            ProtocolGrammar.Coupling c = couplings.get(i);
            boolean active = avail.activeCouplings().contains(c);
            int px = x + size - 4 - i * 4;
            int py = y + size - 4;
            g.fill(px - 1, py - 1, px + 4, py + 4, 0xEE080D12);
            if (active) {
                g.fill(px, py, px + 3, py + 3, 0xFF000000 | c.accentColor());
            } else {
                ArsenalScreenStyle.border1px(g, px, py, 3, 3, 0xFF707C88);
            }
        }
    }

    /** 在编排器芯片左侧绘制小巧的投射几何徽记（5×5 像素）。 */
    public static void drawDeliveryBadge(GuiGraphics g, ProtocolGrammar.Delivery delivery, int x, int y, int color) {
        g.fill(x - 1, y - 1, x + 6, y + 6, 0xCC090E14);
        switch (delivery) {
            case SELF -> {
                ArsenalScreenStyle.border1px(g, x, y, 5, 5, color);
                g.fill(x + 2, y + 2, x + 3, y + 3, color);
            }
            case CONE -> {
                g.fill(x, y + 2, x + 2, y + 3, color);
                g.fill(x + 2, y + 1, x + 3, y + 4, color);
                g.fill(x + 3, y, x + 5, y + 5, color);
            }
            case AIM_POINT -> {
                g.fill(x + 2, y, x + 3, y + 5, color);
                g.fill(x, y + 2, x + 5, y + 3, color);
            }
            case RAY_LINE -> {
                for (int k = 0; k < 5; k++) g.fill(x + k, y + 4 - k, x + k + 1, y + 5 - k, color);
            }
            case ANCHOR -> {
                g.fill(x + 2, y, x + 3, y + 1, color);
                g.fill(x + 1, y + 1, x + 4, y + 2, color);
                g.fill(x, y + 2, x + 5, y + 3, color);
                g.fill(x + 1, y + 3, x + 4, y + 4, color);
                g.fill(x + 2, y + 4, x + 3, y + 5, color);
            }
        }
    }

    /** 无器官图时的动作动词像素几何兜底。 */
    private static void drawVerbFallbackGlyph(GuiGraphics g, ProtocolGrammar.Verb verb, int x, int y, int size, int color) {
        int m = Math.max(2, size / 4);
        ArsenalScreenStyle.border1px(g, x + 1, y + 1, size - 2, size - 2, color);
        switch (verb) {
            case STASIS_SHELL -> ArsenalScreenStyle.border1px(g, x + m, y + m, size - m * 2, size - m * 2, color);
            case WINCH_PULL -> {
                g.fill(x + 2, y + size / 2, x + size - 2, y + size / 2 + 1, color);
                g.fill(x + size - 4, y + 3, x + size - 2, y + size - 3, color);
            }
            case KINETIC_BLAST -> g.fill(x + m, y + m, x + size - m, y + size - m, color);
            case LUNGE_STEP -> {
                for (int k = 2; k < size - 2; k++) g.fill(x + k, y + size - k - 1, x + k + 2, y + size - k, color);
            }
            case SONAR_PING -> {
                ArsenalScreenStyle.border1px(g, x + 3, y + 3, size - 6, size - 6, color);
                g.fill(x + size / 2, y + size / 2, x + size / 2 + 1, y + size / 2 + 1, color);
            }
            case BLOOD_ROAR -> {
                g.fill(x + 3, y + 3, x + size - 3, y + 5, color);
                g.fill(x + 4, y + size - 5, x + size - 4, y + size - 3, color);
            }
            case TETHER_RECALL -> {
                g.fill(x + size / 2, y + 2, x + size / 2 + 1, y + size - 2, color);
                g.fill(x + 3, y + size / 2, x + size - 3, y + size / 2 + 1, color);
            }
            case GRAVITY_WELL -> {
                g.fill(x + m + 1, y + m + 1, x + size - m - 1, y + size - m - 1, color);
                ArsenalScreenStyle.border1px(g, x + 2, y + 2, size - 4, size - 4, color);
            }
        }
    }
}
