package com.arsenalgraft.client.gui.panel;

/** Shared rift terminal button geometry used by rendering and validation. */
public final class RiftPanelLayout {
    public static final int TERMINAL_W = 464;
    public static final int TERMINAL_H = 276;
    public static final int TERMINAL_INSET = 12;
    public static final int TAB_COUNT = 5;
    public static final int TAB_BAR_Y_OFFSET = 24;
    public static final int CONTENT_TOP_GAP = 6;
    public static final int CONTENT_FOOTER_GAP = 6;
    public static final int FOOTER_BOTTOM_OFFSET = 26;
    public static final int STATUS_COLUMN_W = 168;
    public static final int RIGHT_COLUMN_GAP = 16;
    public static final int RIGHT_COLUMN_TRAILING = 8;
    public static final int BUTTON_W = 38;
    public static final int BUTTON_STEP = 42;
    public static final int ROUTE_LEFT_OFFSET = 8;
    public static final int INTERRUPT_RIGHT_OFFSET = 224;
    public static final int STABILIZE_RIGHT_OFFSET = 182;
    public static final int MAINTAIN_RIGHT_OFFSET = 140;
    public static final int RETURN_RIGHT_OFFSET = 98;
    public static final int CLOSE_RIGHT_OFFSET = 62;
    public static final int CLOSE_W = 50;
    public static final int ACTION_ROW_Y_OFFSET = 20;
    public static final int HOST_CARD_Y_OFFSET = 74;
    public static final int HOST_CARD_H = 76;
    public static final int HOST_ROWS_VISIBLE = 3;
    public static final int STATUS_STACK_H = 112;

    /** 操作行上方的真实裁剪区域；长蓝图在此区域内滚动。 */
    public static int viewportHeight(int panelY, int panelH, int footerY) {
        return Math.max(0, Math.min(panelH, actionY(footerY) - CONTENT_FOOTER_GAP - panelY));
    }

    private RiftPanelLayout() {
    }

    public static int routeX(int leftPos, int index) {
        return leftPos + ROUTE_LEFT_OFFSET + index * BUTTON_STEP;
    }

    public static int terminalTop(int footerY) {
        return footerY - TERMINAL_H + FOOTER_BOTTOM_OFFSET;
    }

    public static int tabWidth() {
        return (TERMINAL_W - TERMINAL_INSET * 2) / TAB_COUNT;
    }

    /** Tab width for a variable number of visible tabs (the tab set is now player/dev dependent). */
    public static int tabWidth(int tabCount) {
        return (TERMINAL_W - TERMINAL_INSET * 2) / Math.max(1, tabCount);
    }

    public static int contentX(int leftPos) {
        return leftPos + TERMINAL_INSET;
    }

    public static int contentY(int topPos) {
        return topPos + TAB_BAR_Y_OFFSET + com.arsenalgraft.client.gui.ArsenalScreenStyle.TAB_H + CONTENT_TOP_GAP;
    }

    public static int contentW() {
        return TERMINAL_W - TERMINAL_INSET * 2;
    }

    public static int contentH(int footerY, int contentY) {
        return footerY - contentY - CONTENT_FOOTER_GAP;
    }

    public static int footerY(int topPos) {
        return topPos + TERMINAL_H - FOOTER_BOTTOM_OFFSET;
    }

    public static int rightColumnX(int panelX) {
        return panelX + STATUS_COLUMN_W + RIGHT_COLUMN_GAP;
    }

    public static int rightColumnW(int panelW) {
        return panelW - STATUS_COLUMN_W - RIGHT_COLUMN_GAP - RIGHT_COLUMN_TRAILING;
    }

    public static int interruptX(int rightEdge) {
        return rightEdge - INTERRUPT_RIGHT_OFFSET;
    }

    public static int stabilizeX(int rightEdge) {
        return rightEdge - STABILIZE_RIGHT_OFFSET;
    }

    public static int maintainX(int rightEdge) {
        return rightEdge - MAINTAIN_RIGHT_OFFSET;
    }

    public static int returnX(int rightEdge) {
        return rightEdge - RETURN_RIGHT_OFFSET;
    }

    public static int closeX(int rightEdge) {
        return rightEdge - CLOSE_RIGHT_OFFSET;
    }

    public static int actionY(int footerY) {
        return footerY - ACTION_ROW_Y_OFFSET;
    }

    public static int hostCardY(int panelY) {
        return panelY + HOST_CARD_Y_OFFSET;
    }

    public static int centerX(int x) {
        return x + BUTTON_W / 2;
    }

    public static int centerX(int x, int width) {
        return x + width / 2;
    }

    public static String hostShortNameKey(String entityId) {
        return "body_host.arsenalgraft." + entityId + ".short";
    }
}
