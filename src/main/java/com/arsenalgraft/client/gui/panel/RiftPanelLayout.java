package com.arsenalgraft.client.gui.panel;

/** Shared rift terminal button geometry used by rendering and validation. */
public final class RiftPanelLayout {
    public static final int BUTTON_W = 38;
    public static final int BUTTON_STEP = 42;
    public static final int ROUTE_LEFT_OFFSET = 8;
    public static final int INTERRUPT_RIGHT_OFFSET = 182;
    public static final int MAINTAIN_RIGHT_OFFSET = 140;
    public static final int RETURN_RIGHT_OFFSET = 98;
    public static final int CLOSE_RIGHT_OFFSET = 58;
    public static final int CLOSE_W = 50;

    private RiftPanelLayout() {
    }

    public static int routeX(int leftPos, int index) {
        return leftPos + ROUTE_LEFT_OFFSET + index * BUTTON_STEP;
    }

    public static int interruptX(int rightEdge) {
        return rightEdge - INTERRUPT_RIGHT_OFFSET;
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

    public static int centerX(int x) {
        return x + BUTTON_W / 2;
    }

    public static int centerX(int x, int width) {
        return x + width / 2;
    }
}
