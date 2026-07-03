package com.arsenalgraft.client.rift;

import java.awt.image.BufferedImage;

/** 校验四侧镇守核心在灰度结构上不是同模换色。 */
public final class RiftCoreStyleSheetValidation {
    private static final int GRID_W = 104;
    private static final int GRID_H = 48;
    private static final double MIN_GRAY_DISTANCE = 9.0D;
    private static final double MIN_EDGE_DISTANCE = 14.0D;

    private RiftCoreStyleSheetValidation() {
    }

    public static Analysis requireDistinctGrayscaleStyles(BufferedImage mechanical, BufferedImage magic,
                                                          BufferedImage bio, BufferedImage hybrid) {
        Signature[] signatures = {
                signature(mechanical),
                signature(magic),
                signature(bio),
                signature(hybrid)
        };
        String[] names = {"mechanical", "magic", "bio", "hybrid"};
        double minGray = Double.MAX_VALUE;
        double minEdge = Double.MAX_VALUE;
        String weakest = "";
        for (int i = 0; i < signatures.length; i++) {
            for (int j = i + 1; j < signatures.length; j++) {
                double gray = distance(signatures[i].gray(), signatures[j].gray());
                double edge = distance(signatures[i].edge(), signatures[j].edge());
                if (edge < minEdge || edge == minEdge && gray < minGray) {
                    minGray = gray;
                    minEdge = edge;
                    weakest = names[i] + "/" + names[j];
                }
            }
        }
        if (minGray < MIN_GRAY_DISTANCE || minEdge < MIN_EDGE_DISTANCE) {
            throw new IllegalStateException("[riftCoreStyle] grayscale styles too similar weakest="
                    + weakest + " minGray=" + String.format("%.2f", minGray)
                    + " minEdge=" + String.format("%.2f", minEdge));
        }
        return new Analysis(minGray, minEdge, weakest);
    }

    public static Crop coreCrop(int width, int height) {
        int cropW = Math.min(width, 520);
        int cropH = Math.min(height, 240);
        int left = Math.max(0, width / 2 - cropW / 2);
        int top = Math.max(0, height / 2 - 180);
        if (top + cropH > height) {
            top = height - cropH;
        }
        return new Crop(left, top, cropW, cropH);
    }

    private static Signature signature(BufferedImage image) {
        Crop crop = coreCrop(image.getWidth(), image.getHeight());
        int[] gray = new int[GRID_W * GRID_H];
        for (int y = 0; y < GRID_H; y++) {
            int py = crop.y() + Math.min(crop.height() - 1,
                    Math.max(0, (int) ((y + 0.5D) * crop.height() / GRID_H)));
            for (int x = 0; x < GRID_W; x++) {
                int px = crop.x() + Math.min(crop.width() - 1,
                        Math.max(0, (int) ((x + 0.5D) * crop.width() / GRID_W)));
                gray[y * GRID_W + x] = luminance(image.getRGB(px, py));
            }
        }
        int[] edge = new int[gray.length];
        for (int y = 0; y < GRID_H; y++) {
            for (int x = 0; x < GRID_W; x++) {
                int left = gray[y * GRID_W + Math.max(0, x - 1)];
                int right = gray[y * GRID_W + Math.min(GRID_W - 1, x + 1)];
                int up = gray[Math.max(0, y - 1) * GRID_W + x];
                int down = gray[Math.min(GRID_H - 1, y + 1) * GRID_W + x];
                edge[y * GRID_W + x] = Math.min(255, Math.abs(right - left) + Math.abs(down - up));
            }
        }
        return new Signature(gray, edge);
    }

    private static int luminance(int rgb) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        return (r * 30 + g * 59 + b * 11) / 100;
    }

    private static double distance(int[] a, int[] b) {
        long total = 0L;
        for (int i = 0; i < a.length; i++) {
            total += Math.abs(a[i] - b[i]);
        }
        return total / (double) a.length;
    }

    private record Signature(int[] gray, int[] edge) {
    }

    public record Crop(int x, int y, int width, int height) {
    }

    public record Analysis(double minGrayDistance, double minEdgeDistance, String weakestPair) {
    }
}
