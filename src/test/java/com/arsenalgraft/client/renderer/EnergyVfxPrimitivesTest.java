package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EnergyVfxPrimitivesTest {
    @Test
    void primitiveVertexCountsAreStable() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();
        Matrix4f matrix = new Matrix4f();
        EnergyVfxPrimitives.GlowColor color = EnergyVfxPrimitives.rgb(1.0F, 0.2F, 0.4F);

        EnergyVfxPrimitives.flatSegment(matrix, consumer,
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 0.0F, 1.0F),
                color, 0.5F, 0.1F);
        assertEquals(4, consumer.vertices.size());

        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 0.0F, 1.0F),
                color, 0.5F, 0.1F);
        assertEquals(12, consumer.vertices.size());

        EnergyVfxPrimitives.spark(matrix, consumer,
                new Vector3f(0.0F, 0.0F, 0.0F),
                color, 0.5F, 0.1F);
        assertEquals(16, consumer.vertices.size());

        EnergyVfxPrimitives.quad(matrix, consumer,
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(1.0F, 0.0F, 0.0F),
                new Vector3f(1.0F, 1.0F, 0.0F),
                new Vector3f(0.0F, 1.0F, 0.0F),
                color, 0.5F);
        assertEquals(20, consumer.vertices.size());

        EnergyVfxPrimitives.segmentXY(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                color, 0.5F, 0.1F);
        assertEquals(24, consumer.vertices.size());

        EnergyVfxPrimitives.segmentYZ(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F,
                color, 0.5F, 0.1F);
        assertEquals(28, consumer.vertices.size());

        EnergyVfxPrimitives.segmentXZ(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                color, 0.5F, 0.1F);
        assertEquals(32, consumer.vertices.size());

        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, new Vec3(0.0D, 0.0D, 1.0D),
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                0.5F, 90, 120, 210, 70);
        assertEquals(44, consumer.vertices.size());
    }

    @Test
    void coloredVertexEmitsRawPositionAndColor() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();

        EnergyVfxPrimitives.coloredVertex(new Matrix4f(), consumer,
                0.25F, -0.5F, 1.5F, 11, 22, 33, 44);

        assertEquals(1, consumer.vertices.size());
        assertVertex(consumer.vertices.getFirst(), 0.25F, -0.5F, 1.5F);
        assertEquals(1, consumer.colors.size());
        assertColor(consumer.colors.getFirst(), 11, 22, 33, 44);
    }

    @Test
    void shadowedSegmentEmitsShadowBeforeCoreSegment() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();

        EnergyVfxPrimitives.shadowedSegment(new Matrix4f(), consumer,
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 0.0F, 1.0F),
                EnergyVfxPrimitives.rgb(0.0F, 0.0F, 0.0F),
                EnergyVfxPrimitives.rgb(1.0F, 0.5F, 0.25F),
                0.8F, 0.1F, 0.5F, 2.0F);

        assertEquals(8, consumer.vertices.size());
        assertVertex(consumer.vertices.get(0), -0.2F, 0.0F, 0.0F);
        assertVertex(consumer.vertices.get(3), -0.2F, 0.0F, 1.0F);
        assertVertex(consumer.vertices.get(4), -0.1F, 0.0F, 0.0F);
        assertVertex(consumer.vertices.get(7), -0.1F, 0.0F, 1.0F);
        assertEquals(8, consumer.floatColors.size());
        assertFloatColor(consumer.floatColors.get(0), 0.0F, 0.0F, 0.0F, 0.4F);
        assertFloatColor(consumer.floatColors.get(3), 0.0F, 0.0F, 0.0F, 0.4F);
        assertFloatColor(consumer.floatColors.get(4), 1.0F, 0.5F, 0.25F, 0.8F);
        assertFloatColor(consumer.floatColors.get(7), 1.0F, 0.5F, 0.25F, 0.8F);
    }

    @Test
    void planeSegmentsKeepTheirExpectedPlane() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();
        Matrix4f matrix = new Matrix4f();
        EnergyVfxPrimitives.GlowColor color = EnergyVfxPrimitives.rgb(0.4F, 0.8F, 1.0F);

        EnergyVfxPrimitives.segmentXY(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                color, 1.0F, 0.25F);
        assertVertex(consumer.vertices.get(0), 0.0F, 0.25F, 0.0F);
        assertVertex(consumer.vertices.get(1), 0.0F, -0.25F, 0.0F);
        assertVertex(consumer.vertices.get(2), 1.0F, -0.25F, 0.0F);
        assertVertex(consumer.vertices.get(3), 1.0F, 0.25F, 0.0F);

        EnergyVfxPrimitives.segmentYZ(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F,
                color, 1.0F, 0.25F);
        assertVertex(consumer.vertices.get(4), 0.0F, -0.25F, 0.0F);
        assertVertex(consumer.vertices.get(5), 0.0F, 0.25F, 0.0F);
        assertVertex(consumer.vertices.get(6), 0.0F, 0.25F, 1.0F);
        assertVertex(consumer.vertices.get(7), 0.0F, -0.25F, 1.0F);

        EnergyVfxPrimitives.segmentXZ(matrix, consumer,
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                color, 1.0F, 0.25F);
        assertVertex(consumer.vertices.get(8), 0.0F, 0.0F, 0.25F);
        assertVertex(consumer.vertices.get(9), 0.0F, 0.0F, -0.25F);
        assertVertex(consumer.vertices.get(10), 1.0F, 0.0F, -0.25F);
        assertVertex(consumer.vertices.get(11), 1.0F, 0.0F, 0.25F);
    }

    @Test
    void quadraticPointUsesControlPoint() {
        Vector3f point = EnergyVfxPrimitives.quadraticPoint(
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 2.0F, 0.0F),
                new Vector3f(2.0F, 0.0F, 0.0F),
                0.5F);

        assertEquals(0.5F, point.x(), 0.0001F);
        assertEquals(1.0F, point.y(), 0.0001F);
        assertEquals(0.0F, point.z(), 0.0001F);
    }

    @Test
    void quadraticSegmentsUseSharedCurvePoints() {
        List<Segment> segments = new ArrayList<>();

        EnergyVfxPrimitives.forQuadraticSegments(
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 2.0F, 0.0F),
                new Vector3f(2.0F, 0.0F, 0.0F),
                4,
                (index, t, previous, current) -> segments.add(new Segment(index, t,
                        new Vector3f(previous), new Vector3f(current))));

        assertEquals(4, segments.size());
        assertEquals(1, segments.get(0).index());
        assertEquals(0.25F, segments.get(0).t(), 0.0001F);
        assertVertex(segments.get(0).previous(), 0.0F, 0.0F, 0.0F);
        assertVertex(segments.get(0).current(), 0.125F, 0.75F, 0.0F);
        assertEquals(4, segments.get(3).index());
        assertEquals(1.0F, segments.get(3).t(), 0.0001F);
        assertVertex(segments.get(3).previous(), 1.125F, 0.75F, 0.0F);
        assertVertex(segments.get(3).current(), 2.0F, 0.0F, 0.0F);
    }

    @Test
    void quadraticSegmentsClampToAtLeastOneStep() {
        List<Segment> segments = new ArrayList<>();

        EnergyVfxPrimitives.forQuadraticSegments(
                new Vector3f(0.0F, 0.0F, 0.0F),
                new Vector3f(0.0F, 2.0F, 0.0F),
                new Vector3f(2.0F, 0.0F, 0.0F),
                0,
                (index, t, previous, current) -> segments.add(new Segment(index, t,
                        new Vector3f(previous), new Vector3f(current))));

        assertEquals(1, segments.size());
        assertEquals(1.0F, segments.getFirst().t(), 0.0001F);
        assertVertex(segments.getFirst().previous(), 0.0F, 0.0F, 0.0F);
        assertVertex(segments.getFirst().current(), 2.0F, 0.0F, 0.0F);
    }

    @Test
    void cameraFacingBeamKeepsVortexLayerShape() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();
        Matrix4f matrix = new Matrix4f();

        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, new Vec3(0.0D, 0.0D, 1.0D),
                0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                0.5F, 90, 120, 210, 70);

        assertEquals(12, consumer.vertices.size());
        assertVertex(consumer.vertices.get(0), 0.0F, -0.38F, 0.0F);
        assertColor(consumer.colors.get(0), 90, 120, 210, 10);
        assertVertex(consumer.vertices.get(2), 1.0F, 0.38F, 0.0F);
        assertColor(consumer.colors.get(2), 90, 120, 210, 17);
        assertVertex(consumer.vertices.get(6), 0.0F, -0.11F, 0.0F);
        assertColor(consumer.colors.get(6), 90, 120, 210, 23);
        assertVertex(consumer.vertices.get(11), 1.0F, -0.11F, 0.0F);
        assertColor(consumer.colors.get(11), 90, 120, 210, 70);
    }

    @Test
    void cameraFacingBeamSkipsDegenerateSegments() {
        CapturingVertexConsumer consumer = new CapturingVertexConsumer();

        EnergyVfxPrimitives.cameraFacingBeam(new Matrix4f(), consumer, new Vec3(0.0D, 0.0D, 1.0D),
                0.0F, 0.0F, 0.0F,
                0.0001F, 0.0F, 0.0F,
                0.5F, 90, 120, 210, 70);

        assertEquals(0, consumer.vertices.size());
    }

    private static void assertVertex(Vector3f vertex, float x, float y, float z) {
        assertEquals(x, vertex.x(), 0.0001F);
        assertEquals(y, vertex.y(), 0.0001F);
        assertEquals(z, vertex.z(), 0.0001F);
    }

    private static void assertColor(Color color, int red, int green, int blue, int alpha) {
        assertEquals(red, color.red());
        assertEquals(green, color.green());
        assertEquals(blue, color.blue());
        assertEquals(alpha, color.alpha());
    }

    private static void assertFloatColor(FloatColor color, float red, float green, float blue, float alpha) {
        assertEquals(red, color.red(), 0.0001F);
        assertEquals(green, color.green(), 0.0001F);
        assertEquals(blue, color.blue(), 0.0001F);
        assertEquals(alpha, color.alpha(), 0.0001F);
    }

    private static final class CapturingVertexConsumer implements VertexConsumer {
        private final List<Vector3f> vertices = new ArrayList<>();
        private final List<Color> colors = new ArrayList<>();
        private final List<FloatColor> floatColors = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Vector3f(x, y, z));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            colors.add(new Color(red, green, blue, alpha));
            return this;
        }

        @Override
        public VertexConsumer setColor(float red, float green, float blue, float alpha) {
            floatColors.add(new FloatColor(red, green, blue, alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }
    }

    private record Color(int red, int green, int blue, int alpha) {}

    private record FloatColor(float red, float green, float blue, float alpha) {}

    private record Segment(int index, float t, Vector3f previous, Vector3f current) {}
}
