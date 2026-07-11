package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreStyleSheetValidationTest {
    @Test
    void distinctCoreShapesPassGrayscaleStyleValidation() {
        BufferedImage mechanical = image(Shape.MECHANICAL);
        BufferedImage magic = image(Shape.MAGIC);
        BufferedImage bio = image(Shape.BIO);
        BufferedImage hybrid = image(Shape.HYBRID);

        RiftCoreStyleSheetValidation.Analysis analysis = assertDoesNotThrow(() ->
                RiftCoreStyleSheetValidation.requireDistinctGrayscaleStyles(mechanical, magic, bio, hybrid));

        assertTrue(analysis.minGrayDistance() >= 9.0D);
        assertTrue(analysis.minEdgeDistance() >= 14.0D);
    }

    @Test
    void recoloredSameShapeFailsStyleValidation() {
        BufferedImage a = image(Shape.MECHANICAL);
        BufferedImage b = image(Shape.MECHANICAL);
        BufferedImage c = image(Shape.MECHANICAL);
        BufferedImage d = image(Shape.MECHANICAL);

        assertThrows(IllegalStateException.class, () ->
                RiftCoreStyleSheetValidation.requireDistinctGrayscaleStyles(a, b, c, d));
    }

    @Test
    void coreCropStaysInsideImage() {
        RiftCoreStyleSheetValidation.Crop crop = RiftCoreStyleSheetValidation.coreCrop(320, 180);

        assertEquals(0, crop.x());
        assertEquals(0, crop.y());
        assertEquals(320, crop.width());
        assertEquals(180, crop.height());
    }

    private static BufferedImage image(Shape shape) {
        BufferedImage image = new BufferedImage(1440, 827, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(118, 148, 188));
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.setColor(new Color(50, 50, 50));
        graphics.fillRect(0, 430, image.getWidth(), image.getHeight() - 430);
        int cx = image.getWidth() / 2;
        int cy = image.getHeight() / 2 - 48;
        switch (shape) {
            case MECHANICAL -> {
                graphics.setColor(new Color(24, 24, 24));
                graphics.fillRect(cx - 120, cy + 42, 240, 44);
                graphics.fillRect(cx - 82, cy - 96, 32, 168);
                graphics.fillRect(cx + 50, cy - 96, 32, 168);
                graphics.fillRect(cx - 120, cy - 70, 240, 28);
                graphics.fillRect(cx - 20, cy - 130, 40, 60);
            }
            case MAGIC -> {
                graphics.setColor(new Color(246, 246, 246));
                graphics.drawOval(cx - 150, cy - 96, 300, 180);
                graphics.drawOval(cx - 98, cy - 62, 196, 124);
                graphics.fillRect(cx - 35, cy - 122, 70, 112);
                graphics.fillRect(cx - 150, cy - 2, 300, 10);
            }
            case BIO -> {
                graphics.setColor(new Color(110, 110, 110));
                for (int i = -4; i <= 4; i++) {
                    graphics.fillRect(cx + i * 28, cy - 100 + Math.abs(i) * 10, 16, 180 - Math.abs(i) * 18);
                }
                graphics.fillOval(cx - 76, cy - 36, 152, 118);
                graphics.fillRect(cx - 150, cy + 55, 300, 18);
            }
            case HYBRID -> {
                graphics.setColor(new Color(26, 26, 26));
                int[] baseX = {cx, cx - 135, cx + 135};
                int[] baseY = {cy - 126, cy + 88, cy + 88};
                graphics.drawPolygon(baseX, baseY, 3);
                graphics.drawPolygon(new int[]{cx, cx - 92, cx + 92},
                        new int[]{cy - 82, cy + 62, cy + 62}, 3);
                graphics.fillRect(cx - 15, cy - 132, 30, 210);
                graphics.fillPolygon(new int[]{cx - 126, cx - 72, cx - 100},
                        new int[]{cy + 78, cy + 78, cy - 48}, 3);
                graphics.fillPolygon(new int[]{cx + 126, cx + 72, cx + 100},
                        new int[]{cy + 78, cy + 78, cy - 48}, 3);
                graphics.setColor(new Color(218, 218, 218));
                graphics.drawPolygon(new int[]{cx, cx - 116, cx + 116},
                        new int[]{cy - 104, cy + 78, cy + 78}, 3);
                graphics.setColor(new Color(110, 110, 110));
                graphics.fillPolygon(new int[]{cx, cx - 58, cx + 58},
                        new int[]{cy - 42, cy + 58, cy + 58}, 3);
                graphics.setColor(new Color(238, 238, 238));
                graphics.drawLine(cx - 132, cy + 86, cx + 20, cy - 118);
                graphics.drawLine(cx + 132, cy + 86, cx - 20, cy - 118);
                graphics.drawLine(cx - 84, cy + 24, cx + 92, cy + 24);
                graphics.drawLine(cx - 56, cy - 22, cx + 56, cy + 48);
            }
        }
        graphics.dispose();
        return image;
    }

    private enum Shape {
        MECHANICAL,
        MAGIC,
        BIO,
        HYBRID
    }
}
