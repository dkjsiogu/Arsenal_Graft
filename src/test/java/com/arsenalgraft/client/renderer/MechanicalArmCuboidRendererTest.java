package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MechanicalArmCuboidRendererTest {
    @Test
    void emittedCubeFacesHaveWindingThatMatchesTheirNormals() {
        CapturingBufferSource buffer = new CapturingBufferSource();
        MechanicalArmCuboidRenderer renderer = MechanicalArmCuboidRenderer.metal(new PoseStack(), buffer, 0);

        renderer.box(0xFFFFFFFF, 2.0F, 2.0F, 2.0F);

        List<CapturedVertex> vertices = buffer.consumer.vertices;
        assertEquals(24, vertices.size());
        for (int i = 0; i < vertices.size(); i += 4) {
            CapturedVertex a = vertices.get(i);
            CapturedVertex b = vertices.get(i + 1);
            CapturedVertex c = vertices.get(i + 2);
            float ux = b.x - a.x;
            float uy = b.y - a.y;
            float uz = b.z - a.z;
            float vx = c.x - a.x;
            float vy = c.y - a.y;
            float vz = c.z - a.z;
            float cx = uy * vz - uz * vy;
            float cy = uz * vx - ux * vz;
            float cz = ux * vy - uy * vx;
            float dot = cx * a.nx + cy * a.ny + cz * a.nz;
            assertTrue(dot > 0.0F, "face " + (i / 4) + " winding must face its submitted normal");
        }
    }

    @Test
    void firstPersonFadeIsContinuousAndIndependentOfLookDirection() {
        assertEquals(0, FirstPersonArmBuffer.visibility(0, 0, 0));
        assertEquals(0, FirstPersonArmBuffer.visibility(0, 0, -0.9F));
        assertEquals(1, FirstPersonArmBuffer.visibility(0, 0, -1.6F));
        float previous = 0;
        for (float distance = 0.9F; distance < 1.7F; distance += 0.025F) {
            float opacity = FirstPersonArmBuffer.visibility(0, 0, -distance);
            assertTrue(opacity >= previous && opacity <= 1);
            assertEquals(opacity, FirstPersonArmBuffer.visibility(distance, 0, 0), 0.00001F);
            previous = opacity;
        }
    }

    @Test
    void firstPersonFadePreservesGeometryAndFarWeaponColor() {
        CapturingBufferSource buffer = new CapturingBufferSource();
        VertexConsumer faded = new FirstPersonArmBuffer(buffer).getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        faded.addVertex(0, 0, -0.5F).setColor(40, 80, 120, 255).setNormal(0, 1, 0);
        faded.addVertex(0, 0, -2).setColor(40, 80, 120, 200).setNormal(0, 1, 0);
        var near = buffer.consumer.vertices.getFirst();
        var far = buffer.consumer.vertices.getLast();
        assertEquals(-0.5F, near.z);
        assertEquals(-2, far.z);
        assertEquals(0, near.alpha);
        assertEquals(200, far.alpha);
        assertEquals(1, near.ny);
        assertEquals(1, far.ny);

        CapturingBufferSource metal = new CapturingBufferSource();
        var renderer = MechanicalArmCuboidRenderer.metal(new PoseStack(), new FirstPersonArmBuffer(metal), 0);
        renderer.boxAt(0xFFFFFFFF, 0, 0, -0.5F, 0.2F, 0.2F, 1.5F);
        assertTrue(metal.consumer.vertices.isEmpty(), "近镜头长条整块隐去，不留下逐顶点透明三角形");
        renderer.boxAt(0xFFFFFFFF, 0, 0, -2, 0.2F, 0.2F, 0.2F);
        assertEquals(24, metal.consumer.vertices.size());
        assertTrue(metal.consumer.vertices.stream().allMatch(vertex -> vertex.alpha == 255));
    }

    private static final class CapturingBufferSource implements MultiBufferSource {
        private final CapturingVertexConsumer consumer = new CapturingVertexConsumer();

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            return consumer;
        }
    }

    private static final class CapturingVertexConsumer implements VertexConsumer {
        private final List<CapturedVertex> vertices = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new CapturedVertex(x, y, z));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            vertices.getLast().alpha = alpha;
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
            CapturedVertex vertex = vertices.get(vertices.size() - 1);
            vertex.nx = normalX;
            vertex.ny = normalY;
            vertex.nz = normalZ;
            return this;
        }
    }

    private static final class CapturedVertex {
        private final float x;
        private final float y;
        private final float z;
        private float nx;
        private float ny;
        private float nz;
        private int alpha;

        private CapturedVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
