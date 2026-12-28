package com.arsenalgraft.client.gui.panel;

import com.arsenalgraft.api.SlotType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 生产 UI 面板几何回归：确保终端、工坊与解剖剪影的区域不重叠、不溢出且点击命中一致。 */
class PanelLayoutTest {

    private static int workshopContentH() {
        return RiftPanelLayout.contentH(RiftPanelLayout.footerY(0), RiftPanelLayout.contentY(0));
    }

    @Test
    void terminalColumnsAndTabsStayWithinBounds() {
        assertTrue(RiftPanelLayout.tabWidth(4) > RiftPanelLayout.tabWidth(5));
        assertEquals(RiftPanelLayout.contentW(), RiftPanelLayout.tabWidth(0));
        int contentW = RiftPanelLayout.contentW();
        assertTrue(RiftPanelLayout.rightColumnX(0) > RiftPanelLayout.STATUS_COLUMN_W);
        assertTrue(RiftPanelLayout.rightColumnW(contentW) > 120);
        int hostCardTop = RiftPanelLayout.hostCardY(0);
        int barsBottom = RiftPanelLayout.TERMINAL_INSET + 62;
        assertTrue(hostCardTop >= barsBottom, "宿主卡不应压住顶部状态栏");
    }

    @Test
    void workshopLibraryAndRouteTabsFitInsideContentArea() {
        int h = workshopContentH();
        int libW = WorkshopLayout.libW(RiftPanelLayout.contentW());

        assertTrue(WorkshopLayout.detailBottom(0, h) <= WorkshopLayout.actionRowY(0, h),
                "详情卡片不应压到动作按钮行");
        assertTrue(WorkshopLayout.detailBottom(0, h) <= h, "详情卡片不应画出内容区外");
        assertTrue(WorkshopLayout.libraryH(0, h) > 0, "库区高度应大于 0");
        assertTrue(WorkshopLayout.libraryH(0, h) <= WorkshopLayout.detailY(0, h), "库区不应与详情卡片重叠");
        assertTrue(libW > WorkshopLayout.BODY_W / 2, "库区宽度过窄");

        int[] wide = new int[8];
        Arrays.fill(wide, 42);
        RouteTabStrip.Layout wrapped = RouteTabStrip.layout(wide, libW, 12, 2, 2);
        assertEquals(8, wrapped.boxes().size(), "路线页签放不下时必须换行而不是丢弃");
        assertTrue(wrapped.rows() > 1);
        assertEquals(wrapped.rows() * 12 + (wrapped.rows() - 1) * 2, wrapped.height());
        for (RouteTabStrip.Box box : wrapped.boxes()) {
            assertTrue(box.x() + box.w() <= libW, "页签探出库区: " + box);
        }

        int[] narrow = new int[8];
        Arrays.fill(narrow, 20);
        assertEquals(1, RouteTabStrip.layout(narrow, libW, 12, 2, 2).rows(), "窄页签不应无谓换行");
    }

    @Test
    void bodySilhouetteSlotDotsAreClickableAndNonOverlapping() {
        int bodyW = WorkshopLayout.BODY_W - 8;
        int bodyH = WorkshopLayout.bodyH(workshopContentH());

        List<int[]> boxes = new ArrayList<>();
        for (SlotType slot : BodySilhouette.renderedSlots()) {
            BodySilhouette.Layout at = BodySilhouette.layout(slot, 0, 0, bodyW, bodyH, 2, 4, 30);
            int[] box = at.dots();
            assertTrue(BodySilhouette.hit(box, box[0] + box[2] / 2.0, box[1] + box[3] / 2.0),
                    slot + " 槽位点中心应可命中");
            assertFalse(BodySilhouette.hit(box, box[0] - 20.0, box[1]),
                    slot + " 命中框不应漏到外部");
            assertTrue(box[0] >= 0 && box[0] + box[2] <= bodyW, slot + " 槽位点超出躯体列宽");
            assertTrue(box[1] >= 0 && box[1] + box[3] <= bodyH, slot + " 槽位点超出躯体列高");
            for (int[] other : boxes) {
                assertFalse(overlaps(box, other), slot + " 槽位点与其他部位重叠");
            }
            boxes.add(box);
            int[] content = at.content();
            assertTrue(content[0] >= 0 && content[1] >= 0
                    && content[0] + content[2] <= bodyW && content[1] + content[3] <= bodyH,
                    slot + " 部位标签跑出躯体列");
        }

        int[] widest = BodySilhouette.layout(SlotType.INTERNAL, 0, 0, bodyW, bodyH, 6, 10, 30).dots();
        assertTrue(widest[0] >= 0 && widest[0] + widest[2] <= bodyW, "INTERNAL 十个槽位点应排得进躯体列");
    }

    private static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }
}
