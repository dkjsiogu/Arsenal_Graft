package com.arsenalgraft.rift.model;

import java.util.Set;

/** 新增器官与管道的同源截面；客户端网格与服务端碰撞使用相同的多边形。 */
public enum CoreModelShape {
    BOX, ELLIPSOID, ROUND_TUBE, MEMBRANE;

    public static final int SIDES = 16;
    public static final int BANDS = 12;
    public static final int WEB_SEGMENTS = 8;
    private static final double APOTHEM = Math.cos(Math.PI / SIDES);
    private static final double[] Y = new double[BANDS + 1];
    private static final double[] RADIUS = new double[BANDS + 1];
    private static final double[] NX = new double[SIDES / 4];
    private static final double[] NZ = new double[SIDES / 4];

    static {
        for (int i = 0; i <= BANDS; i++) {
            double latitude = -Math.PI / 2 + Math.PI * i / BANDS;
            Y[i] = Math.sin(latitude);
            RADIUS[i] = Math.cos(latitude);
        }
        for (int i = 0; i < NX.length; i++) {
            double angle = (i + 0.5) * Math.PI * 2 / SIDES;
            NX[i] = Math.cos(angle);
            NZ[i] = Math.sin(angle);
        }
    }

    public static CoreModelShape of(Set<String> tags) {
        if (tags.contains("ellipsoid")) return ELLIPSOID;
        if (tags.contains("membrane")) return MEMBRANE;
        return tags.contains("round_tube") ? ROUND_TUBE : BOX;
    }

    public static double latitudeY(int band) { return Y[band]; }
    public static double latitudeRadius(int band) { return RADIUS[band]; }

    public static double membraneTop(double x) {
        double offset = (Math.max(-1, Math.min(1, x)) + 1) * WEB_SEGMENTS / 2;
        int section = Math.min(WEB_SEGMENTS - 1, (int) offset);
        double a = section * 2d / WEB_SEGMENTS - 1, b = a + 2d / WEB_SEGMENTS;
        return .20 + .80 * (a * a + (b * b - a * a) * (offset - section));
    }

    public static double membraneBottom(double x) { return -1 + Math.abs(x) * 1.55; }

    /** 输入为部件逆旋转后除以半尺寸的坐标，范围为 [-1, 1]。 */
    public boolean contains(double x, double y, double z) {
        x = Math.abs(x); z = Math.abs(z);
        if (x > 1 + 1e-6 || Math.abs(y) > 1 + 1e-6 || z > 1 + 1e-6) return false;
        if (this == BOX) return true;
        if (this == MEMBRANE) return y <= membraneTop(x) + 1e-6 && y >= membraneBottom(x) - 1e-6;
        double radius = 1;
        if (this == ELLIPSOID) {
            int band = 0;
            while (band < BANDS - 1 && y > Y[band + 1]) band++;
            double mix = (y - Y[band]) / (Y[band + 1] - Y[band]);
            radius = RADIUS[band] + (RADIUS[band + 1] - RADIUS[band]) * mix;
        }
        double limit = radius * APOTHEM + 1e-6;
        for (int i = 0; i < NX.length; i++) {
            if (x * NX[i] + z * NZ[i] > limit) return false;
        }
        return true;
    }
}
