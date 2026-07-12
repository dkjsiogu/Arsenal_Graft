package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 能量特效顶点原语。热路径(每帧大量调用)全部展开为 float 内联运算,
 * 不再为中间向量做每帧分配;仅渲染线程使用(内部 scratch 非线程安全)。
 */
public final class EnergyVfxPrimitives {
    /** {@link #forQuadraticSegments} 的回调 scratch:仅在回调期间有效,勿保存引用。 */
    private static final Vector3f QUAD_SEG_A = new Vector3f();
    private static final Vector3f QUAD_SEG_B = new Vector3f();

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
        return quadraticPoint(a, b, c, t, new Vector3f());
    }

    /** 写入 dest 的零分配变体;dest 可为复用 scratch。 */
    public static Vector3f quadraticPoint(Vector3f a, Vector3f b, Vector3f c, float t, Vector3f dest) {
        float clamped = Math.max(0.0F, Math.min(1.0F, t));
        float inv = 1.0F - clamped;
        float w0 = inv * inv;
        float w1 = 2.0F * inv * clamped;
        float w2 = clamped * clamped;
        return dest.set(
                a.x * w0 + b.x * w1 + c.x * w2,
                a.y * w0 + b.y * w1 + c.y * w2,
                a.z * w0 + b.z * w1 + c.z * w2);
    }

    /**
     * 逐段遍历二次贝塞尔曲线。回调收到的 previous/current 是内部复用的 scratch:
     * 仅当次回调内有效,不得保存引用,也不得在回调内再次调用本方法。
     */
    public static void forQuadraticSegments(Vector3f start, Vector3f control, Vector3f end,
                                            int segments, QuadraticSegmentConsumer consumer) {
        int steps = Math.max(1, segments);
        Vector3f previous = quadraticPoint(start, control, end, 0.0F, QUAD_SEG_A);
        Vector3f current = QUAD_SEG_B;
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            quadraticPoint(start, control, end, t, current);
            consumer.accept(i, t, previous, current);
            Vector3f swap = previous;
            previous = current;
            current = swap;
        }
    }

    public static void flatSegment(Matrix4f matrix, VertexConsumer consumer,
                                   Vec3 a, Vec3 b, GlowColor color, float alpha, float width) {
        flatSegment(matrix, consumer,
                (float) a.x, (float) a.y, (float) a.z,
                (float) b.x, (float) b.y, (float) b.z, color, alpha, width);
    }

    public static void flatSegment(Matrix4f matrix, VertexConsumer consumer,
                                   Vector3f a, Vector3f b, GlowColor color, float alpha, float width) {
        flatSegment(matrix, consumer, a.x, a.y, a.z, b.x, b.y, b.z, color, alpha, width);
    }

    public static void flatSegment(Matrix4f matrix, VertexConsumer consumer,
                                   float ax, float ay, float az, float bx, float by, float bz,
                                   GlowColor color, float alpha, float width) {
        float dx = bx - ax;
        float dz = bz - az;
        // side = normalize(-dz, 0, dx) * width(退化时取 (width, 0, 0))
        float sx;
        float sz;
        float lenSq = dz * dz + dx * dx;
        if (lenSq < 0.000001F) {
            sx = width;
            sz = 0.0F;
        } else {
            float scale = width / (float) Math.sqrt(lenSq);
            sx = -dz * scale;
            sz = dx * scale;
        }
        emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz, sx, 0.0F, sz, color, alpha);
    }

    public static void shadowedSegment(Matrix4f matrix, VertexConsumer consumer,
                                       Vec3 a, Vec3 b, GlowColor shadowColor, GlowColor color,
                                       float alpha, float width,
                                       float shadowAlphaScale, float shadowWidthScale) {
        float ax = (float) a.x;
        float ay = (float) a.y;
        float az = (float) a.z;
        float bx = (float) b.x;
        float by = (float) b.y;
        float bz = (float) b.z;
        flatSegment(matrix, consumer, ax, ay, az, bx, by, bz,
                shadowColor, alpha * shadowAlphaScale, width * shadowWidthScale);
        flatSegment(matrix, consumer, ax, ay, az, bx, by, bz, color, alpha, width);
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
        crossSegment(matrix, consumer, a.x, a.y, a.z, b.x, b.y, b.z, color, alpha, width);
    }

    public static void crossSegment(Matrix4f matrix, VertexConsumer consumer,
                                    float ax, float ay, float az, float bx, float by, float bz,
                                    GlowColor color, float alpha, float width) {
        float dx = bx - ax;
        float dy = by - ay;
        float dz = bz - az;
        float sx;
        float sz;
        float sideLenSq = dz * dz + dx * dx;
        if (sideLenSq < 0.000001F) {
            sx = width;
            sz = 0.0F;
        } else {
            float scale = width / (float) Math.sqrt(sideLenSq);
            sx = -dz * scale;
            sz = dx * scale;
        }
        emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz, sx, 0.0F, sz, color, alpha);

        // cross = dir × side(side.y = 0)
        float cx = dy * sz;
        float cy = dz * sx - dx * sz;
        float cz = -dy * sx;
        float crossLenSq = cx * cx + cy * cy + cz * cz;
        if (crossLenSq > 0.000001F) {
            float scale = (width * 0.72F) / (float) Math.sqrt(crossLenSq);
            emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz,
                    cx * scale, cy * scale, cz * scale, color, alpha * 0.70F);
        }
    }

    public static void segmentXY(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        float dx = bx - ax;
        float dy = by - ay;
        float sx;
        float sy;
        float lenSq = dy * dy + dx * dx;
        if (lenSq < 0.000001F) {
            sx = width;
            sy = 0.0F;
        } else {
            float scale = width / (float) Math.sqrt(lenSq);
            sx = -dy * scale;
            sy = dx * scale;
        }
        emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz, sx, sy, 0.0F, color, alpha);
    }

    public static void segmentYZ(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        float dy = by - ay;
        float dz = bz - az;
        float sy;
        float sz;
        float lenSq = dz * dz + dy * dy;
        if (lenSq < 0.000001F) {
            // 与旧实现 normalizedSide 的退化分支一致:回退到 (width, 0, 0)。
            emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz, width, 0.0F, 0.0F, color, alpha);
            return;
        }
        float scale = width / (float) Math.sqrt(lenSq);
        sy = -dz * scale;
        sz = dy * scale;
        emitSegmentQuad(matrix, consumer, ax, ay, az, bx, by, bz, 0.0F, sy, sz, color, alpha);
    }

    public static void segmentXZ(Matrix4f matrix, VertexConsumer consumer,
                                 float ax, float ay, float az, float bx, float by, float bz,
                                 GlowColor color, float alpha, float width) {
        flatSegment(matrix, consumer, ax, ay, az, bx, by, bz, color, alpha, width);
    }

    public static void spark(Matrix4f matrix, VertexConsumer consumer,
                             Vec3 point, GlowColor color, float alpha, float radius) {
        spark(matrix, consumer, (float) point.x, (float) point.y, (float) point.z, color, alpha, radius);
    }

    public static void spark(Matrix4f matrix, VertexConsumer consumer,
                             Vector3f point, GlowColor color, float alpha, float radius) {
        spark(matrix, consumer, point.x, point.y, point.z, color, alpha, radius);
    }

    public static void spark(Matrix4f matrix, VertexConsumer consumer,
                             float px, float py, float pz, GlowColor color, float alpha, float radius) {
        vertex(matrix, consumer, px - radius, py, pz, color, alpha);
        vertex(matrix, consumer, px, py + radius, pz, color, alpha);
        vertex(matrix, consumer, px + radius, py, pz, color, alpha);
        vertex(matrix, consumer, px, py - radius, pz, color, alpha);
    }

    public static void quad(Matrix4f matrix, VertexConsumer consumer,
                            Vec3 a, Vec3 b, Vec3 c, Vec3 d, GlowColor color, float alpha) {
        vertex(matrix, consumer, (float) a.x, (float) a.y, (float) a.z, color, alpha);
        vertex(matrix, consumer, (float) b.x, (float) b.y, (float) b.z, color, alpha);
        vertex(matrix, consumer, (float) c.x, (float) c.y, (float) c.z, color, alpha);
        vertex(matrix, consumer, (float) d.x, (float) d.y, (float) d.z, color, alpha);
    }

    public static void quad(Matrix4f matrix, VertexConsumer consumer,
                            Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                            GlowColor color, float alpha) {
        vertex(matrix, consumer, a.x, a.y, a.z, color, alpha);
        vertex(matrix, consumer, b.x, b.y, b.z, color, alpha);
        vertex(matrix, consumer, c.x, c.y, c.z, color, alpha);
        vertex(matrix, consumer, d.x, d.y, d.z, color, alpha);
    }

    /**
     * 朝向相机的双三角光束。
     *
     * <p><b>坐标空间契约:{@code cameraPosition} 必须与端点 (x0..z1) 处于同一坐标空间。</b>
     * 端点是 BER/局部坐标时必须传"局部相机"(= 相机世界坐标 - 该局部空间的世界原点);
     * 直接传 {@code camera.getPosition()} 世界坐标只在局部原点≈世界原点时碰巧正确,
     * 远离原点后 toCamera 方向错误,光束会侧棱化甚至消失。</p>
     */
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
        float beamX = dx / len;
        float beamY = dy / len;
        float beamZ = dz / len;
        float toCamX = (float) cameraPosition.x - midX;
        float toCamY = (float) cameraPosition.y - midY;
        float toCamZ = (float) cameraPosition.z - midZ;
        // perpendicular = beamDir × toCamera
        float perpX = beamY * toCamZ - beamZ * toCamY;
        float perpY = beamZ * toCamX - beamX * toCamZ;
        float perpZ = beamX * toCamY - beamY * toCamX;
        float perpLenSq = perpX * perpX + perpY * perpY + perpZ * perpZ;
        if (perpLenSq < 0.0001F) {
            perpX = 0.0F;
            perpY = 1.0F;
            perpZ = 0.0F;
        } else {
            float inv = 1.0F / (float) Math.sqrt(perpLenSq);
            perpX *= inv;
            perpY *= inv;
            perpZ *= inv;
        }
        beamTrianglePair(matrix, consumer, perpX, perpY, perpZ, x0, y0, z0, x1, y1, z1,
                width * 0.76F, Math.max(0, alpha / 7), Math.max(0, alpha / 4),
                red, green, blue);
        beamTrianglePair(matrix, consumer, perpX, perpY, perpZ, x0, y0, z0, x1, y1, z1,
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

    private static void emitSegmentQuad(Matrix4f matrix, VertexConsumer consumer,
                                        float ax, float ay, float az, float bx, float by, float bz,
                                        float sx, float sy, float sz,
                                        GlowColor color, float alpha) {
        vertex(matrix, consumer, ax + sx, ay + sy, az + sz, color, alpha);
        vertex(matrix, consumer, ax - sx, ay - sy, az - sz, color, alpha);
        vertex(matrix, consumer, bx - sx, by - sy, bz - sz, color, alpha);
        vertex(matrix, consumer, bx + sx, by + sy, bz + sz, color, alpha);
    }

    private static void beamTrianglePair(Matrix4f matrix, VertexConsumer consumer,
                                         float nx, float ny, float nz,
                                         float x0, float y0, float z0, float x1, float y1, float z1,
                                         float halfWidth, int startAlpha, int endAlpha,
                                         int red, int green, int blue) {
        float ox = nx * halfWidth;
        float oy = ny * halfWidth;
        float oz = nz * halfWidth;
        coloredVertex(matrix, consumer, x0 + ox, y0 + oy, z0 + oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x0 - ox, y0 - oy, z0 - oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x1 - ox, y1 - oy, z1 - oz, red, green, blue, endAlpha);
        coloredVertex(matrix, consumer, x0 + ox, y0 + oy, z0 + oz, red, green, blue, startAlpha);
        coloredVertex(matrix, consumer, x1 - ox, y1 - oy, z1 - oz, red, green, blue, endAlpha);
        coloredVertex(matrix, consumer, x1 + ox, y1 + oy, z1 + oz, red, green, blue, endAlpha);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer, float x, float y, float z,
                               GlowColor color, float alpha) {
        coloredVertex(matrix, consumer, x, y, z,
                color.red(), color.green(), color.blue(), clamp(alpha));
    }

    private static VertexConsumer rawVertex(Matrix4f matrix, VertexConsumer consumer,
                                            float x, float y, float z) {
        return consumer.addVertex(matrix, x, y, z);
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
