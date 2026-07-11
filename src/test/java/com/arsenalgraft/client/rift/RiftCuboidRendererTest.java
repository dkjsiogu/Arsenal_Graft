package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCuboidRendererTest {
    private static final ResourceLocation IRON_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");

    @Test
    void emittedCubeFacesHaveWindingThatMatchesTheirNormals() {
        CapturingBufferSource buffer = new CapturingBufferSource();
        RiftCuboidRenderer renderer = RiftCuboidRenderer.textured(new PoseStack(), buffer, 0, IRON_TEXTURE);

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
    void renderTypeSelectionKeepsCullFastPathAndUsesTransparencyOnlyWhenNeeded() {
        assertEquals(RenderType.entitySolid(IRON_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(IRON_TEXTURE, 0xFFFFFFFF, false).toString());
        assertEquals(RenderType.entityCutoutNoCull(IRON_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(IRON_TEXTURE, 0xFFFFFFFF, true).toString());
        assertEquals(RenderType.entityTranslucentCull(IRON_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(IRON_TEXTURE, 0x80FFFFFF, false).toString());
        assertEquals(RenderType.entityTranslucent(IRON_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(IRON_TEXTURE, 0x80FFFFFF, true).toString());
    }

    @Test
    void layeredCubeReusesOneBufferForBaseAndStrata() {
        CapturingBufferSource buffer = new CapturingBufferSource();
        RiftCuboidRenderer renderer = RiftCuboidRenderer.textured(new PoseStack(), buffer, 0, IRON_TEXTURE);

        renderer.layeredBoxAtRotated(0, 0xFFFFFFFF, 0.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);

        assertEquals(1, buffer.requests);
        assertTrue(buffer.consumer.vertices.size() > 24);
    }

    private static final class CapturingBufferSource implements MultiBufferSource {
        private final CapturingVertexConsumer consumer = new CapturingVertexConsumer();
        private int requests;

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            requests++;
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

        private CapturedVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
