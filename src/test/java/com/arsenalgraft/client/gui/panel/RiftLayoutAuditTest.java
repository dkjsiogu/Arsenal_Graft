package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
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
        assertTrue(RiftPanelLayout.tabWidth(4) > RiftPanelLayout.tabWidth(5));
        assertEquals(RiftPanelLayout.contentW(), RiftPanelLayout.tabWidth(0));
    }

    // =====================================================================
    // HUD 几何门控(原 RiftHudLayoutValidationTest)
    // =====================================================================

    @Test
    void hudGeometryKeepsWarningPanelAwayFromVanillaAndArsenalHud() {
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(1600, 900));
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(480, 276));
        // 两把武器 + 基因 + 镇守全在场时，右侧四块从下往上叠，仍须让开动作栏。
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(640, 360, 2, true));
        assertDoesNotThrow(() -> RiftHudLayoutValidation.requireHudGeometry(853, 480, 2, true));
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
    /** 工坊左列(躯体图)宽:直接读生产常量,不再镜像一个会漂移的数。 */
    private static final int WORKSHOP_LEFT_W = WorkshopLayout.BODY_W;
    /** 工坊左列与右侧库区间距。 */
    private static final int WORKSHOP_GAP = WorkshopLayout.GAP;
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
        for (int top : new int[]{-3, 0, 120, 340}) {
            int panelY = RiftPanelLayout.contentY(top);
            int footerY = RiftPanelLayout.footerY(top);
            int panelH = RiftPanelLayout.contentH(footerY, panelY);
            int viewportH = RiftPanelLayout.viewportHeight(panelY, panelH, footerY);
            assertTrue(panelY + viewportH < RiftPanelLayout.actionY(footerY));
            // 六类外设各两行的最坏情况必须可滚到末尾，同时留在裁剪区域内。
            int contentH = 8 + RiftPanelLayout.STATUS_STACK_H + 4 + 12 + 6 * 20 + 6;
            int maxScroll = Math.max(0, contentH - viewportH);
            assertEquals(panelY + viewportH, panelY + contentH - maxScroll);
        }
    }

    @Test
    void riftPanelSectionsDoNotOverlap() {
        int statusStart = RiftPanelLayout.TERMINAL_INSET;
        int statusEnd = statusStart + RiftPanelLayout.STATUS_STACK_H;
        int blueprintStart = statusEnd + 4;
        int blueprintEnd = blueprintStart + 12 + 6 * 10;
        assertTrue(blueprintStart >= statusEnd, "蓝图(" + blueprintStart + ") 与状态栈(" + statusEnd + ") 重叠");
        assertTrue(blueprintEnd > statusEnd, "蓝图全部六行必须计入可滚动内容高度");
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

    // =====================================================================
    // 工坊改造库(躯体左 / 库右 / 详情卡片)
    // =====================================================================

    /** 工坊面板拿到的内容区高度,与 ArsenalTerminalScreen.rebuild 算法一致。 */
    private static int workshopContentH() {
        return RiftPanelLayout.contentH(RiftPanelLayout.footerY(0), RiftPanelLayout.contentY(0));
    }

    /**
     * 库区 / 详情卡片 / 按钮行三块各占各的,且都在内容区里。
     *
     * <p>钉的是一次真事故:渲染按"详情高 46"切位置,而 renderDetail 内部又按
     * {@code h - BUTTON_H - 4}(=146)画底板,详情一路画到内容区外 100px、盖住页脚。
     * 两处独立算同一个矩形就会这样,所以现在只有 WorkshopLayout 一份算式,这里验它。</p>
     *
     * <p>顺带钉住路线页签:八个页签(全部 + 七条路线)排不下时必须<b>换行</b>,
     * 不能像第一版那样排满就 break——被丢掉的路线玩家既看不到也点不到。</p>
     */
    @Test
    void workshopLibraryGeometryFitsTheContentBox() {
        int h = workshopContentH();
        int libW = WorkshopLayout.libW(RiftPanelLayout.contentW());

        assertTrue(WorkshopLayout.detailBottom(0, h) <= WorkshopLayout.actionRowY(0, h),
                "详情卡片(" + WorkshopLayout.detailBottom(0, h) + ") 压到动作按钮行("
                        + WorkshopLayout.actionRowY(0, h) + ")");
        assertTrue(WorkshopLayout.detailBottom(0, h) <= h,
                "详情卡片画到内容区外面: " + WorkshopLayout.detailBottom(0, h) + " > " + h);
        assertTrue(WorkshopLayout.libraryH(0, h) > 0, "库区高度被挤没了");
        assertTrue(WorkshopLayout.libraryH(0, h) <= WorkshopLayout.detailY(0, h),
                "库区与详情卡片重叠");
        assertTrue(libW > WorkshopLayout.BODY_W / 2, "库区比躯体图还窄,网格放不下几列");

        // 八个页签、每个 42 宽:一行 206 放不下,必须换行且一个都不能少。
        int[] wide = new int[8];
        java.util.Arrays.fill(wide, 42);
        RouteTabStrip.Layout wrapped = RouteTabStrip.layout(wide, libW, 12, 2, 2);
        assertEquals(8, wrapped.boxes().size(), "有路线页签被丢掉——玩家看不到也点不到");
        assertTrue(wrapped.rows() > 1, "放不下却没换行");
        assertEquals(wrapped.rows() * 12 + (wrapped.rows() - 1) * 2, wrapped.height(),
                "页签块高度与实际行数对不上,网格会压到页签上");
        for (RouteTabStrip.Box box : wrapped.boxes()) {
            assertTrue(box.x() + box.w() <= libW, "页签探出库区: " + box);
        }

        // 短标签放得下时不该白占两行——那会吃掉网格整整一行图标。
        int[] narrow = new int[8];
        java.util.Arrays.fill(narrow, 20);
        assertEquals(1, RouteTabStrip.layout(narrow, libW, 12, 2, 2).rows(), "窄页签被无谓换行");
    }

    /**
     * 躯体图的槽位点:画在哪儿就得点在哪儿,而且各组不许叠在一起。
     *
     * <p>"点身体部位 → 右边只剩装得进那儿的改造"是这次重写的核心联动,而截图验不了它
     * (静态图看不出点击)。测试用的是<b>渲染同一份算式</b>({@code BodySilhouette.layout}),
     * 而不是自己再算一遍坐标——后者只能验证"我算得和我算得一样"。</p>
     *
     * <p>第二版把这组点从"按面板比例漂着"改成"贴着部件摆",于是多了一条不变量:
     * 六组点 + 内置条两两不许重叠——否则点起来就分不清点到了谁。</p>
     */
    @Test
    void bodySilhouetteSlotDotsAreClickableWhereTheyAreDrawn() {
        int bodyW = WorkshopLayout.BODY_W - 8;
        int bodyH = WorkshopLayout.bodyH(workshopContentH());

        // 部位名与计数分两行:英文名比中文长,按最长的 "Chest"(30px)量,中文只会更宽松。
        java.util.List<int[]> boxes = new java.util.ArrayList<>();
        for (SlotType slot : BodySilhouette.renderedSlots()) {
            BodySilhouette.Layout at = BodySilhouette.layout(slot, 0, 0, bodyW, bodyH, 2, 4, 30);
                int[] box = at.dots();
                assertTrue(BodySilhouette.hit(box, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0),
                        slot + " 的槽位点中心点不中");
                assertFalse(BodySilhouette.hit(box, box[0] - 20.0, box[1]),
                        slot + " 的命中框漏到点外面去了");
                assertTrue(box[0] >= 0 && box[0] + box[2] <= bodyW,
                        slot + " 的槽位点超出躯体列: " + box[0] + ".." + (box[0] + box[2]) + " / " + bodyW);
                assertTrue(box[1] >= 0 && box[1] + box[3] <= bodyH,
                        slot + " 的槽位点超出躯体列高度: " + box[1] + ".." + (box[1] + box[3]) + " / " + bodyH);
                for (int[] other : boxes) {
                    assertFalse(overlaps(box, other),
                            slot + " 的点阵和别的部位叠在一起: " + java.util.Arrays.toString(box));
                }
                boxes.add(box);
            int[] content = at.content();
            assertTrue(content[0] >= 0 && content[1] >= 0
                            && content[0] + content[2] <= bodyW && content[1] + content[3] <= bodyH,
                    slot + " 的部位名与计数跑出躯体列: " + java.util.Arrays.toString(content));
        }

        // INTERNAL 容量 10,是最宽的一排;它放不下就得改布局,而不是让它探出去。
        int[] widest = BodySilhouette.layout(SlotType.INTERNAL, 0, 0, bodyW, bodyH, 6, 10, 30).dots();
        assertTrue(widest[0] >= 0 && widest[0] + widest[2] <= bodyW,
                "INTERNAL 十个点排不进躯体列: 宽 " + widest[2] + " / " + bodyW);
    }

    private static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }
}
