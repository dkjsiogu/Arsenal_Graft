package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.client.gui.ArsenalScreenStyle;

import java.util.ArrayList;
import java.util.List;

/** Pure layout checks for the rift terminal acceptance screenshots. */
public final class RiftPanelLayoutValidation {
    private static final int STATUS_STACK_H = RiftPanelLayout.STATUS_STACK_H;
    private static final int BARS_H = 62;
    private static final int CARD_TEXT_INSET = 14;

    private RiftPanelLayoutValidation() {
    }

    public record TextFit(String label, int width, int maxWidth) {
    }

    private record Box(String label, int x, int y, int w, int h) {
        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }

        boolean overlaps(Box other) {
            return x < other.right() && right() > other.x
                    && y < other.bottom() && bottom() > other.y;
        }

        boolean inside(Box parent) {
            return x >= parent.x && y >= parent.y
                    && right() <= parent.right() && bottom() <= parent.bottom();
        }
    }

    public static void requireTerminalGeometry(int leftPos, int footerY) {
        int topPos = RiftPanelLayout.terminalTop(footerY);
        int rightEdge = leftPos + RiftPanelLayout.TERMINAL_W;
        int contentX = RiftPanelLayout.contentX(leftPos);
        int contentY = RiftPanelLayout.contentY(topPos);
        int contentW = RiftPanelLayout.contentW();
        int contentH = RiftPanelLayout.contentH(footerY, contentY);
        Box terminal = new Box("terminal", leftPos, topPos,
                RiftPanelLayout.TERMINAL_W, RiftPanelLayout.TERMINAL_H);
        Box content = new Box("content", contentX, contentY, contentW, contentH);

        List<Box> routeButtons = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            routeButtons.add(new Box("route_" + i, RiftPanelLayout.routeX(leftPos, i), footerY,
                    RiftPanelLayout.BUTTON_W, ArsenalScreenStyle.BUTTON_H));
        }
        routeButtons.add(new Box("close", RiftPanelLayout.closeX(rightEdge), footerY,
                RiftPanelLayout.CLOSE_W, ArsenalScreenStyle.BUTTON_H));
        List<Box> actionButtons = List.of(
                new Box("interrupt", RiftPanelLayout.interruptX(rightEdge), RiftPanelLayout.actionY(footerY),
                        RiftPanelLayout.BUTTON_W, ArsenalScreenStyle.BUTTON_H),
                new Box("stabilize", RiftPanelLayout.stabilizeX(rightEdge), RiftPanelLayout.actionY(footerY),
                        RiftPanelLayout.BUTTON_W, ArsenalScreenStyle.BUTTON_H),
                new Box("maintain", RiftPanelLayout.maintainX(rightEdge), RiftPanelLayout.actionY(footerY),
                        RiftPanelLayout.BUTTON_W, ArsenalScreenStyle.BUTTON_H),
                new Box("return", RiftPanelLayout.returnX(rightEdge), RiftPanelLayout.actionY(footerY),
                        RiftPanelLayout.BUTTON_W, ArsenalScreenStyle.BUTTON_H)
        );

        requireInside(routeButtons, terminal);
        requireInside(actionButtons, terminal);
        Box viewport = new Box("viewport", contentX, contentY, contentW,
                RiftPanelLayout.viewportHeight(contentY, contentH, footerY));
        requireInside(List.of(viewport), content);
        for (Box button : actionButtons) requireNoOverlap(List.of(viewport, button));
        requireNoOverlap(routeButtons);
        requireNoOverlap(actionButtons);
        for (Box action : actionButtons) {
            for (Box route : routeButtons) {
                if (action.overlaps(route)) {
                    throw new IllegalStateException("rift terminal footer rows overlap: "
                            + action.label + " with " + route.label);
                }
            }
        }

        Box status = new Box("status", content.x + 8, content.y + 8,
                RiftPanelLayout.STATUS_COLUMN_W, STATUS_STACK_H);
        int rightColumnX = RiftPanelLayout.rightColumnX(content.x);
        int rightColumnW = RiftPanelLayout.rightColumnW(content.w);
        Box bars = new Box("bars", rightColumnX, content.y + 8, rightColumnW, BARS_H);
        Box hosts = new Box("hosts", rightColumnX, RiftPanelLayout.hostCardY(content.y),
                rightColumnW, RiftPanelLayout.HOST_CARD_H);
        requireInside(List.of(status, bars, hosts), content);
        requireNoOverlap(List.of(status, bars));
        requireNoOverlap(List.of(bars, hosts));
    }

    public static void requireTextFits(List<TextFit> fits) {
        for (TextFit fit : fits) {
            if (fit.width > fit.maxWidth) {
                throw new IllegalStateException("rift terminal text overflow: "
                        + fit.label + " width=" + fit.width + " max=" + fit.maxWidth);
            }
        }
    }

    public static List<TextFit> estimatedBilingualTextFits() {
        // 最紧的标签宽度出现在开发者标签(镇守)可见时的 7 标签布局。
        int tabW = RiftPanelLayout.tabWidth(7);
        int statusW = RiftPanelLayout.STATUS_COLUMN_W;
        int rightW = RiftPanelLayout.rightColumnW(RiftPanelLayout.contentW());
        int cardTextW = rightW - CARD_TEXT_INSET;
        List<TextFit> fits = new ArrayList<>();
        addSamples(fits, tabW, List.of("概览", "改造库", "宿主", "技能", "镇守", "机械侧", "魔法侧",
                "Overview", "Catalog", "Hosts", "Skills", "Rift", "Mech", "Magic"), "tab");
        addSamples(fits, RiftPanelLayout.BUTTON_W, List.of("机械", "魔法", "生体", "混合", "急停",
                "稳相", "维护", "归还", "Mech", "Arc", "Bio", "Tri", "Stop", "Align", "Fix", "Return"),
                "button");
        addSamples(fits, RiftPanelLayout.CLOSE_W, List.of("关闭", "Close"), "close");
        addSamples(fits, statusW, List.of("镇守状态", "维度: minecraft:the_nether", "侧: 机械侧",
                "阶段: 临界", "祭坛完整度 100%", "结构 25格/13节点", "管4 桩4 宿2 维1 稳1",
                "抽取 100% / 威胁 150%",
                "Rift Status", "Dim:minecraft:the_nether", "Side: Mechanical", "Phase: Critical",
                "Integrity 100%", "Struct 25/13", "P4 B4 H2 M1 G1",
                "Draw 100% / Threat 150%"), "status");
        addSamples(fits, rightW, List.of("抽取 100%", "瓮 100%", "枯竭 荒芜 100%",
                "Draw 100%", "Vessel 100%", "Depletion Barren 100%"), "bars");
        addSamples(fits, cardTextW, List.of("反击压力: 15", "已部署宿主: 3", "宿主链路: 中继激活",
                "1. 魔法傀儡 100% 中继", "2. 机械人 100% 自主", "3. 血肉傀儡 100% 中继",
                "Threat: 15", "Deployed hosts: 3", "Host link: relay active",
                "1. Arc Golem 100% relay", "2. Mech Unit 100% auto", "3. Flesh Host 100% relay",
                "Governor stability: 100%", "Routes: Mech / Arc / Bio"), "host");
        return fits;
    }

    public static int estimatedMinecraftWidth(String text) {
        return text.codePointCount(0, text.length()) * 6;
    }

    private static void addSamples(List<TextFit> fits, int maxWidth, List<String> samples, String prefix) {
        for (String sample : samples) {
            fits.add(new TextFit(prefix + ":" + sample, estimatedMinecraftWidth(sample), maxWidth));
        }
    }

    private static void requireInside(List<Box> boxes, Box parent) {
        for (Box box : boxes) {
            if (!box.inside(parent)) {
                throw new IllegalStateException("rift terminal box outside " + parent.label + ": " + box.label);
            }
        }
    }

    private static void requireNoOverlap(List<Box> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            for (int j = i + 1; j < boxes.size(); j++) {
                Box first = boxes.get(i);
                Box second = boxes.get(j);
                if (first.overlaps(second)) {
                    throw new IllegalStateException("rift terminal boxes overlap: "
                            + first.label + " with " + second.label);
                }
            }
        }
    }
}
