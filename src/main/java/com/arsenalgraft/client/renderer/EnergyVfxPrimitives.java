package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class EnergyVfxPrimitives {
    private EnergyVfxPrimitives() {
    }

    public static GlowColor rgb(float red, float green, float blue) {
        return new GlowColor(red, green, blue);
    }

    public static GlowColor argb(int color) {
        return new GlowColor(
                ((color >> 16) & 0xFF) / 255.0F,
                ((color >> 8) & 0xFF) / 255.0F,
                (color & 0xFF) / 255.0F);
    }

    public static Vector3f quadraticPoint(Vector3f a, Vector3f b, Vector3f c, float t) {
        float clamped = Math.max(0.0F, Math.min(1.0F, t));
        float inv = 1.0F - clamped;
        return new Vector3f(a).mul(inv * inv)
                .add(new Vector3f(b).mul(2.0F * inv * clamped))
                .add(new Vector3f(c).mul(clamped * clamped));
    }

    public static void forQuadraticSegments(Vector3f start, Vector3f control, Vector3f end,
                                            int segments, QuadraticSegmentConsumer consumer) {
        int steps = Math.max(1, segments);
        Vector3f previous = quadraticPoint(start, control, end, 0.0F);
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            Vector3f current = quadraticPoint(start, control, end, t);
            consumer.accept(i, t, previous, current);
            previous = current;
        }
    }

    public static void flatSegment(Matrix4f matrix, VertexConsumer consumer,
                                   Vec3 a, Vec3 b, GlowColor color, float alpha, float width) {
        flatSegment(matrix, consumer, vector(a), vector(b), color, alpha, width);
    }

    public static void flatSegment(Matrix4f matrix, VertexConsumer consumer,
                                   Vector3f a, Vector3f b, GlowColor color, float alpha, float width) {
        Vector3f side = sideVector(a, b, width);
        emitSegmentQuad(matrix, consumer, a, b, side, color, alpha);
    }

    public static void shadowedSegment(Matrix4f matrix, VertexConsumer consumer,
                                       Vec3 a, Vec3 b, GlowColor shadowColor, GlowColor color,
                                       float alpha, float width,
                                       float shadowAlphaScale, float shadowWidthScale) {
        shadowedSegment(matrix, consumer, vector(a), vector(b), shadowColor, color,
                alpha, width, shadowAlphaScale, shadowWidthScale);
    }

    public static void shadowedSegment(Matrix4f matrix, VertexConsumer consumer,
                                       Vector3f a, Vector3f b, GlowColor shadowColor, GlowColor color,
                                       float alpha, float width,
                                       float shadowAlphaScale, float shadowWidthScale) {
        flatSegment(matrix, consumer, a, b, shadowColor, alpha * shadowAlphaScale, width * shadowWidthScale);
        flatSegment(matrix, consumer, a, b, color, alpha, width);
    }

    public static void crossSegment(Matrix4f matrix, VertexConsumer consumer,
                                    Vector3f a, Vector3f b, GlowColor color, float alpha, float width) {
        Vector3f side = sideVector(a, b, width);
        emitSegmentQuad(matrix, consumer, a, b, side, color, alpha);

        Vector3f dir = new Vector3f(b).sub(a);
        Vector3f cross = new Vector3f(dir).cross(side);
        if (cross.lengthSquared() > 0.000001F) {
            cross.normalize(width * 0.72F);
            emitSegmentQuad(matrix, consumer, a, b, cross, color, alpha * 0.70F);
        }
    }

    public static void segmentXY(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        float dx = bx - ax;
        float dy = by - ay;
        Vector3f side = normalizedSide(-dy, dx, 0.0F, width);
        emitSegmentQuad(matrix, consumer,
                new Vector3f(ax, ay, az), new Vector3f(bx, by, bz), side, color, alpha);
    }

    public static void segmentYZ(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        float dy = by - ay;
        float dz = bz - az;
        Vector3f side = normalizedSide(0.0F, -dz, dy, width);
        emitSegmentQuad(matrix, consumer,
                new Vector3f(ax, ay, az), new Vector3f(bx, by, bz), side, color, alpha);
    }

    public static void segmentXZ(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        float dx = bx - ax;
        float dz = bz - az;
        Vector3f side = normalizedSide(-dz, 0.0F, dx, width);
        emitSegmentQuad(matrix, consumer,
                new Vector3f(ax, ay, az), new Vector3f(bx, by, bz), side, color, alpha);
    }

    public static void spark(Matrix4f matrix, VertexConsumer consumer,
                             Vec3 point, GlowColor color, float alpha, float radius) {
        spark(matrix, consumer, vector(point), color, alpha, radius);
    }

    public static void spark(Matrix4f matrix, VertexConsumer consumer,
                             Vector3f point, GlowColor color, float alpha, float radius) {
        Vector3f x = new Vector3f(radius, 0.0F, 0.0F);
        Vector3f y = new Vector3f(0.0F, radius, 0.0F);
        vertex(matrix, consumer, new Vector3f(point).sub(x), color, alpha);
        vertex(matrix, consumer, new Vector3f(point).add(y), color, alpha);
        vertex(matrix, consumer, new Vector3f(point).add(x), color, alpha);
        vertex(matrix, consumer, new Vector3f(point).sub(y), color, alpha);
    }

    public static void quad(Matrix4f matrix, VertexConsumer consumer,
                            Vec3 a, Vec3 b, Vec3 c, Vec3 d, GlowColor color, float alpha) {
        quad(matrix, consumer, vector(a), vector(b), vector(c), vector(d), color, alpha);
    }

    public static void quad(Matrix4f matrix, VertexConsumer consumer,
                            Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                            GlowColor color, float alpha) {
        vertex(matrix, consumer, a, color, alpha);
        vertex(matrix, consumer, b, color, alpha);
        vertex(matrix, consumer, c, color, alpha);
        vertex(matrix, consumer, d, color, alpha);
    }

    public static void cameraFacingBeam(Matrix4f matrix, VertexConsumer consumer, Vec3 cameraPosition,
                                        float x0, float y0, float z0,
                                        float x1, float y1, float z1,
                                        float width, int red, int green, int blue, int alpha) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.001F) {
            return;
        }
        float midX = (x0 + x1) * 0.5F;
        float midY = (y0 + y1) * 0.5F;
        float midZ = (z0 + z1) * 0.5F;
        Vector3f beamDir = new Vector3f(dx / len, dy / len, dz / len);
        Vector3f toCamera = new Vector3f(
                (float) cameraPosition.x - midX,
                (float) cameraPosition.y - midY,
                (float) cameraPosition.z - midZ);
        Vector3f perpendicular = new Vector3f();
        beamDir.cross(toCamera, perpendicular);
        if (perpendicular.lengthSquared() < 0.0001F) {
            perpendicular.set(0.0F, 1.0F, 0.0F);
        }
        perpendicular.normalize();
        beamTrianglePair(matrix, consumer, perpendicular, x0, y0, z0, x1, y1, z1,
                width * 0.76F, Math.max(0, alpha / 7), Math.max(0, alpha / 4),
                red, green, blue);
        beamTrianglePair(matrix, consumer, perpendicular, x0, y0, z0, x1, y1, z1,
                width * 0.22F, Math.max(0, alpha / 3), alpha, red, green, blue);
    }

    public static void coloredVertex(Matrix4f matrix, VertexConsumer consumer,
                                     float x, float y, float z,
                                     int red, int green, int blue, int alpha) {
        rawVertex(matrix, consumer, x, y, z).setColor(red, green, blue, alpha);
    }

    public static void coloredVertex(Matrix4f matrix, VertexConsumer consumer,
                                     float x, float y, float z,
                                     float red, float green, float blue, float alpha) {
        rawVertex(matrix, consumer, x, y, z).setColor(red, green, blue, alpha);
    }

    private static Vector3f sideVector(Vector3f a, Vector3f b, float width) {
        Vector3f dir = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(-dir.z, 0.0F, dir.x);
        if (side.lengthSquared() < 0.000001F) {
            side.set(width, 0.0F, 0.0F);
        } else {
            side.normalize(width);
        }
        return side;
    }

    private static Vector3f normalizedSide(float x, float y, float z, float width) {
        Vector3f side = new Vector3f(x, y, z);
        if (side.lengthSquared() < 0.000001F) {
            side.set(width, 0.0F, 0.0F);
        } else {
            side.normalize(width);
        }
        return side;
    }

    private static void emitSegmentQuad(Matrix4f matrix, VertexConsumer consumer,
                                        Vector3f a, Vector3f b, Vector3f side,
                                        GlowColor color, float alpha) {
        vertex(matrix, consumer, new Vector3f(a).add(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(a).sub(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(b).sub(side), color, alpha);
        vertex(matrix, consumer, new Vector3f(b).add(side), color, alpha);
    }

    private static void beamTrianglePair(Matrix4f matrix, VertexConsumer consumer, Vector3f normal,
                                         float x0, float y0, float z0, float x1, float y1, float z1,
                                         float halfWidth, int startAlpha, int endAlpha,
                                         int red, int green, int blue) {
        float ox = normal.x * halfWidth;
        float oy = normal.y * halfWidth;
        float oz = normal.z * halfWidth;
        coloredVertex(matrix, consumer, x0 + ox, y0 + oy, z0 + oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x0 - ox, y0 - oy, z0 - oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x1 - ox, y1 - oy, z1 - oz, red, green, blue, endAlpha);
        coloredVertex(matrix, consumer, x0 + ox, y0 + oy, z0 + oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x1 - ox, y1 - oy, z1 - oz, red, green, blue, endAlpha);
        coloredVertex(matrix, consumer, x1 + ox, y1 + oy, z1 + oz, red, green, blue, endAlpha);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer, Vector3f point,
                               GlowColor color, float alpha) {
        coloredVertex(matrix, consumer, point.x, point.y, point.z,
                color.red(), color.green(), color.blue(), clamp(alpha));
    }

    private static VertexConsumer rawVertex(Matrix4f matrix, VertexConsumer consumer,
                                            float x, float y, float z) {
        return consumer.addVertex(matrix, x, y, z);
    }

    private static Vector3f vector(Vec3 value) {
        return new Vector3f((float) value.x, (float) value.y, (float) value.z);
    }

    private static float clamp(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    public record GlowColor(float red, float green, float blue) {
        public GlowColor {
            red = clamp(red);
            green = clamp(green);
            blue = clamp(blue);
        }
    }

    @FunctionalInterface
    public interface QuadraticSegmentConsumer {
        void accept(int index, float t, Vector3f previous, Vector3f current);
    }
}
