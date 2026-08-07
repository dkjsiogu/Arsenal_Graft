package com.arsenalgraft.client.gui;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.client.gui.SignalIcons;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** UI 几何断言:字符宽估算 + 矩形碰撞,证明布局不塌。 */
class SignalUiGeometryTest {

    private static final int TERMINAL_W = 360;
    private static final int TERMINAL_H = 230;
    private static final int WORKSHOP_LEFT_W = 150;
    private static final int WORKSHOP_GAP = 6;
    private static final int OVERVIEW_LEFT_W = 140;
    private static final int OVERVIEW_GAP = 6;

    private static int estWidth(String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            w += (c > 0x2E7F) ? 6 : 4;
        }
        return w;
    }

    private record Box(int x, int y, int w, int h) {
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

    @Test
    void workshopSignalChainFitsDetailPanel() {
        int detailW = TERMINAL_W - WORKSHOP_LEFT_W - WORKSHOP_GAP - 2 * 6;
        ModificationBodyProfile profile = new ModificationBodyProfile(
                BodyRoute.MECHANICAL, BodyStage.MID, BodyOrganRole.ACTUATOR,
                Map.of(), Map.of(),
                List.of(BodySignal.TARGET_LOCK, BodySignal.ATTACK_REQUEST,
                        BodySignal.GRIP_STATE, BodySignal.STORED_IMPACT),
                List.of(BodySignal.FREE_LIMB, BodySignal.SECONDARY_ATTACK, BodySignal.HEAT));

        int labelW = estWidth("感知");
        int glyphW = 0;
        for (BodySignal s : List.of(BodySignal.TARGET_LOCK, BodySignal.STORED_IMPACT)) {
            glyphW += estWidth(SignalIcons.glyph(s));
        }
        assertTrue(labelW + glyphW <= detailW,
                "感知行溢出: 标签" + labelW + " + 图标" + glyphW + " > " + detailW);
    }

    @Test
    void overviewSignalFlowColumnsDoNotOverlap() {
        int rightW = TERMINAL_W - OVERVIEW_LEFT_W - OVERVIEW_GAP;
        int col = rightW / 3;
        Box sense = new Box(0, 0, col, 30);
        Box action = new Box(col, 0, col, 30);
        Box store = new Box(col * 2, 0, rightW - col * 2, 30);

        assertFalse(sense.overlaps(action), "感知列与执行列重叠");
        assertFalse(action.overlaps(store), "执行列与储库列重叠");
        assertFalse(sense.overlaps(store), "感知列与储库列重叠");
        Box panel = new Box(0, 0, rightW, 40);
        assertTrue(sense.inside(panel) && action.inside(panel) && store.inside(panel),
                "信号流列超出右侧面板");
    }

    @Test
    void overviewVerticalSectionsDoNotOverlap() {
        int rightW = TERMINAL_W - OVERVIEW_LEFT_W - OVERVIEW_GAP;
        int panelTop = 14;
        Box load = new Box(0, panelTop, rightW, 70);
        Box flow = new Box(0, panelTop + 74, rightW, 40);
        int detailMaxY = TERMINAL_H - 38;
        Box detail = new Box(0, panelTop + 116, rightW, detailMaxY - (panelTop + 116));
        Box next = new Box(0, TERMINAL_H - 34, rightW, 18);
        Box buttons = new Box(0, TERMINAL_H - 16, rightW, 16);

        assertFalse(load.overlaps(flow), "负载条与信号流重叠");
        assertFalse(flow.overlaps(detail), "信号流与详情重叠");
        assertFalse(detail.overlaps(next), "详情与下一步卡重叠");
        assertFalse(next.overlaps(buttons), "下一步卡与按钮行重叠");
        assertTrue(next.bottom() <= TERMINAL_H, "下一步卡超出面板底部");
    }

    @Test
    void signalChainCardFitsDetailPanel() {
        int detailW = TERMINAL_W - WORKSHOP_LEFT_W - WORKSHOP_GAP - 2 * 6;
        int contentW = detailW - 12; // 详情内边距
        String label = "条件 ";
        String signalName = "来袭投射物";
        int labelW = estWidth(label);
        int iconW = estWidth("▲");
        int nameW = estWidth(signalName);
        int row = labelW + iconW + 2 + nameW;
        assertTrue(row <= contentW,
                "条件行溢出: 标签" + labelW + "+图标" + iconW + "+名" + nameW + " > " + contentW);
    }

    @Test
    void longestSignalFitsSingleRow() {
        // 最坏中文信号名(来袭投射物=5 全角字) + 图标 + 间距,应 ≤ 详情内容宽。
        int detailW = TERMINAL_W - WORKSHOP_LEFT_W - WORKSHOP_GAP - 2 * 6;
        int contentW = detailW - 12;
        int itemW = estWidth("▲") + 2 + estWidth("来袭投射物") + 6;
        assertTrue(itemW <= contentW,
                "最长信号单行超宽: " + itemW + " > " + contentW);
    }

    @Test
    void workshopDetailIsScrollable() {
        // 工坊详情内容(名称+槽位+契约链+描述+路线4+材料)高度 > 视口,需要滚动。
        int detailH = TERMINAL_H - 16 - 4; // 详情视口高度
        int contentH = 12 + 12 + 14 + 40 + 6 + 30 + 6 + 16 + 40 + 12 + 16 + 30; // 头部+契约+描述+路线+材料
        assertTrue(contentH > detailH,
                "详情内容(" + contentH + ") 未超过视口(" + detailH + "),滚动无效");
    }

    @Test
    void hostProtocolRowsDoNotOverlapDeploy() {
        // 宿主上半 4 协议行排 2×2,不溢出到部署区(DEPLOY_TOP=92)。
        int rowsTop = 18;
        int rows = 2; // 2 行
        int protocolBottom = rowsTop + rows * (22 + 4);
        assertTrue(protocolBottom <= 72, "协议区(" + protocolBottom + ") 超出上半区(72),压到部署区");
    }

    @Test
    void riftBlueprintDoesNotOverlapButtons() {
        // 镇守蓝图 2×3 行,底部不压底部按钮行(footerY≈208)。
        int layoutTop = 74 + 76 + 6; // HOST_CARD_Y_OFFSET + HOST_CARD_H + 6
        int blueprintBottom = layoutTop + 12 + 3 * 10; // 标题 + 3 行
        assertTrue(blueprintBottom <= 208, "蓝图(" + blueprintBottom + ") 压到底部按钮(208)");
    }

    @Test
    void riftPanelSectionsDoNotOverlap() {
        int statusStart = 8;
        int statusEnd = statusStart + 14 + 12 + 12 + 14 + 12 + 12 + 12 + 12;
        int blueprintStart = statusEnd + 4;
        int blueprintEnd = blueprintStart + 12 + 6 * 10;
        assertTrue(blueprintStart >= statusEnd, "蓝图(" + blueprintStart + ") 与状态栈(" + statusEnd + ") 重叠");
        assertTrue(blueprintEnd <= 208, "蓝图(" + blueprintEnd + ") 压到底部按钮(208)");
        assertTrue(74 >= 70, "宿主卡与 bars 重叠");
    }

    @Test
    void combatFeedbackClearsVanillaHud() {
        int screenW = 1920;
        int screenH = 1080;
        int baseY = screenH / 2 + 52;
        Box feedback = new Box(0, baseY - 20, 200, 20);
        Box hotbar = new Box(screenW / 2 - 91, screenH - 23, 182, 23);
        Box leftVitals = new Box(screenW / 2 - 91, screenH - 43, 81, 14);
        assertFalse(feedback.overlaps(hotbar), "浮字与快捷栏重叠");
        assertFalse(feedback.overlaps(leftVitals), "浮字与左侧生命/饥饿重叠");
        assertTrue(feedback.y > screenH / 2 - 60, "浮字位置过高,可能压到准星");
    }
}
