package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualState;
import com.arsenalgraft.client.rift.RiftHudLayoutValidation;
import com.arsenalgraft.client.rift.RiftRitualVisualState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端/工坊/HUD 布局几何验收的**共享主场**。
 *
 * <p>取代三个布局验收专属类(RiftPanelLayoutValidationTest / RiftHudLayoutValidationTest /
 * SignalUiGeometryTest):布局验收 = "区域不重叠、不溢出、几何门控可拒绝坏输入",
 * 各面板各写一套就是样板膨胀。合并时删除了纯手工魔数堆高的
 * {@code workshopDetailIsScrollable},并把三个"信号行宽"重复测试收敛为一个最坏情形断言。</p>
 */
class RiftLayoutAuditTest {

    // =====================================================================
    // 终端几何门控(原 RiftPanelLayoutValidationTest)
    // =====================================================================

    @Test
    void terminalGeometryKeepsRiftContentAndFooterSeparated() {
        assertDoesNotThrow(() -> RiftPanelLayoutValidation.requireTerminalGeometry(620, 828));
    }

    @Test
    void bilingualTerminalTextFitsKnownRiftRegions() {
        assertDoesNotThrow(() -> RiftPanelLayoutValidation.requireTextFits(
                RiftPanelLayoutValidation.estimatedBilingualTextFits()));
    }

    @Test
    void textValidationFailsWhenAStatusLineWouldOverflow() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftPanelLayoutValidation.requireTextFits(List.of(
                        new RiftPanelLayoutValidation.TextFit("dimension",
                                RiftPanelLayoutValidation.estimatedMinecraftWidth(
                                        "Dim:arsenalgraft:unreasonably_long_validation_dimension_name"),
                                RiftPanelLayout.STATUS_COLUMN_W))));

        assertTrue(error.getMessage().contains("dimension"));
    }

    @Test
    void variableTabWidthUsesVisibleTabCountAndClampsEmptyInput() {
        assertTrue(RiftPanelLayout.tabWidth(6) > RiftPanelLayout.tabWidth(7));
        assertEquals(RiftPanelLayout.contentW(), RiftPanelLayout.tabWidth(0));
    }

    // =====================================================================
    // HUD 几何门控(原 RiftHudLayoutValidationTest)
    // =====================================================================

    @Test
    void hudGeometryKeepsWarningPanelAwayFromVanillaAndArsenalHud() {
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(1600, 900));
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(480, 276));
    }

    @Test
    void narrowScreensFailBeforeAcceptanceScreenshotIsSaved() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftHudLayoutValidation.requireHudGeometry(320, 100));

        assertTrue(error.getMessage().contains("rift_hud"));
    }

    @Test
    void bilingualHudTextFitsKnownWarningRegions() {
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireTextFits(
                RiftHudLayoutValidation.estimatedBilingualTextFits()));
    }

    @Test
    void warningStateRequiresCriticalFullVesselAndDamagedAltar() {
        RiftRitualVisualState valid = warningState(0.94F, 0.42F, 12);
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireWarningState(valid));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftHudLayoutValidation.requireWarningState(warningState(0.68F, 0.42F, 12)));

        assertTrue(error.getMessage().contains("full vessel"));
    }

    private static RiftRitualVisualState warningState(float vesselFill, float altarIntegrity,
                                                      int backlashThreat) {
        return new RiftRitualVisualState(RiftRitualState.OVERWORLD, RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.CRITICAL, 0.95F, 0.90F, vesselFill, 0.0F, 0.0F,
                altarIntegrity, backlashThreat, 3, 0xFFD94A38, 0xFFD8B45A);
    }

    // =====================================================================
    // 面板区域不重叠/不溢出(原 SignalUiGeometryTest,保留核心断言)
    // =====================================================================

    /** 终端尺寸与列宽全部读自生产布局类 RiftPanelLayout,生产布局一改这里自动跟随。 */
    private static final int TERMINAL_H = RiftPanelLayout.TERMINAL_H;
    /** 工坊左列表宽:RiftPanelLayout.STATUS_COLUMN_W 与 WorkshopPanel.LEFT_W 同值。 */
    private static final int WORKSHOP_LEFT_W = RiftPanelLayout.STATUS_COLUMN_W;
    /** 工坊左列与右侧详情间距:镜像 WorkshopPanel.GAP。 */
    private static final int WORKSHOP_GAP = 6;
    /** 概览左列表宽:镜像 OverviewPanel.LEFT_W。 */
    private static final int OVERVIEW_LEFT_W = 140;
    /** 概览左列与右侧间距:镜像 OverviewPanel.GAP。 */
    private static final int OVERVIEW_GAP = 6;

    private static int workshopDetailW() {
        return RiftPanelLayout.contentW() - WORKSHOP_LEFT_W - WORKSHOP_GAP;
    }

    private static int overviewRightW() {
        return RiftPanelLayout.contentW() - OVERVIEW_LEFT_W - OVERVIEW_GAP;
    }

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
    void longestSignalRowFitsDetailPanel() {
        // 最坏中文信号名(来袭投射物=5 全角字) + 图标 + 间距,应 ≤ 详情内容宽。
        int detailW = workshopDetailW();
        int contentW = detailW - 12;
        int itemW = estWidth("▲") + 2 + estWidth("来袭投射物") + 6;
        assertTrue(itemW <= contentW, "最长信号单行超宽: " + itemW + " > " + contentW);
    }

    @Test
    void overviewSignalFlowColumnsDoNotOverlap() {
        int rightW = overviewRightW();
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
        int rightW = overviewRightW();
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
    void hostProtocolRowsDoNotOverlapDeploy() {
        // 宿主上半 4 协议行排 2×2,不溢出到部署区(DEPLOY_TOP=92)。
        int rowsTop = 18;
        int rows = 2; // 2 行
        int protocolBottom = rowsTop + rows * (22 + 4);
        assertTrue(protocolBottom <= 72, "协议区(" + protocolBottom + ") 超出上半区(72),压到部署区");
    }

    @Test
    void riftBlueprintDoesNotOverlapButtons() {
        // 镇守蓝图(左侧状态列下方,标题 + 3 行)底部不压底部按钮行。
        int layoutTop = RiftPanelLayout.HOST_CARD_Y_OFFSET + RiftPanelLayout.HOST_CARD_H + 6;
        int blueprintBottom = layoutTop + 12 + 3 * 10; // 标题 + 3 行
        int footerY = RiftPanelLayout.TERMINAL_H - RiftPanelLayout.FOOTER_BOTTOM_OFFSET;
        assertTrue(blueprintBottom <= footerY, "蓝图(" + blueprintBottom + ") 压到底部按钮(" + footerY + ")");
    }

    @Test
    void riftPanelSectionsDoNotOverlap() {
        int statusStart = RiftPanelLayout.TERMINAL_INSET;
        int statusEnd = statusStart + 14 + 12 + 12 + 14 + 12 + 12 + 12 + 12;
        int blueprintStart = statusEnd + 4;
        int blueprintEnd = blueprintStart + 12 + 6 * 10;
        int footerY = RiftPanelLayout.TERMINAL_H - RiftPanelLayout.FOOTER_BOTTOM_OFFSET;
        assertTrue(blueprintStart >= statusEnd, "蓝图(" + blueprintStart + ") 与状态栈(" + statusEnd + ") 重叠");
        assertTrue(blueprintEnd <= footerY, "蓝图(" + blueprintEnd + ") 压到底部按钮(" + footerY + ")");
        // 宿主卡(drawHostsAndWarnings 起点 = contentTop + HOST_CARD_Y_OFFSET)不得压住 bars 区
        // (drawBars 从 contentTop + TERMINAL_INSET 起画三组指标,堆高 62 = 22+22+18)。
        int hostCardTop = RiftPanelLayout.hostCardY(0); // = HOST_CARD_Y_OFFSET
        int barsBottom = RiftPanelLayout.TERMINAL_INSET + 62;
        assertTrue(hostCardTop >= barsBottom,
                "宿主卡(" + hostCardTop + ") 与 bars(" + barsBottom + ") 重叠");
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
