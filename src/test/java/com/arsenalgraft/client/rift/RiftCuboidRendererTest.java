package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCuboidRendererTest {
    private static final ResourceLocation IRON_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    private static final ResourceLocation RIFT_SURFACE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/pylon_shoulder_surface.png");
    private static final ResourceLocation RIFT_ALPHA_RUNE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/pylon_glowing_rune.png");
    private static final ResourceLocation RIFT_RING_RUNE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/ring_segment_runes.png");
    private static final ResourceLocation RIFT_DYNAMIC_LAYER_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/dynamic_state_layer.png");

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
        assertEquals(RenderType.entitySolid(RIFT_SURFACE_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_SURFACE_TEXTURE, 0xFFFFFFFF, false).toString());
        assertEquals(RenderType.entityCutoutNoCull(RIFT_SURFACE_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_SURFACE_TEXTURE, 0xFFFFFFFF, true).toString());
        assertEquals(RenderType.entityCutout(RIFT_ALPHA_RUNE_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_ALPHA_RUNE_TEXTURE, 0xFFFFFFFF, false).toString());
        assertEquals(RenderType.entityCutoutNoCull(RIFT_ALPHA_RUNE_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_ALPHA_RUNE_TEXTURE, 0xFFFFFFFF, true).toString());
        assertEquals(RenderType.entitySolid(RIFT_RING_RUNE_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_RING_RUNE_TEXTURE, 0xFFFFFFFF, false).toString());
        assertEquals(RenderType.entitySolid(RIFT_DYNAMIC_LAYER_TEXTURE).toString(),
                RiftCuboidRenderer.renderTypeFor(RIFT_DYNAMIC_LAYER_TEXTURE, 0xFFFFFFFF, false).toString());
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

    @Test
    void riftOverlayTexturesUseTextureColorInsteadOfDoubleTinting() {
        CapturingBufferSource vanillaBuffer = new CapturingBufferSource();
        RiftCuboidRenderer vanilla = RiftCuboidRenderer.textured(new PoseStack(), vanillaBuffer, 0, IRON_TEXTURE);
        vanilla.box(0x80304A96, 1.0F, 1.0F, 1.0F);

        CapturingBufferSource riftSurfaceBuffer = new CapturingBufferSource();
        RiftCuboidRenderer riftSurface = RiftCuboidRenderer.textured(
                new PoseStack(), riftSurfaceBuffer, 0, RIFT_SURFACE_TEXTURE);
        riftSurface.box(0x80304A96, 1.0F, 1.0F, 1.0F);

        CapturingBufferSource alphaRuneBuffer = new CapturingBufferSource();
        RiftCuboidRenderer alphaRune = RiftCuboidRenderer.textured(
                new PoseStack(), alphaRuneBuffer, 0, RIFT_ALPHA_RUNE_TEXTURE);
        alphaRune.box(0x80304A96, 1.0F, 1.0F, 1.0F);

        CapturingBufferSource ringRuneBuffer = new CapturingBufferSource();
        RiftCuboidRenderer ringRune = RiftCuboidRenderer.textured(
                new PoseStack(), ringRuneBuffer, 0, RIFT_RING_RUNE_TEXTURE);
        ringRune.box(0x80304A96, 1.0F, 1.0F, 1.0F);

        assertEquals(0x80304A96, vanillaBuffer.consumer.vertices.getFirst().color);
        assertEquals(0x80304A96, riftSurfaceBuffer.consumer.vertices.getFirst().color);
        assertEquals(0x80FFFFFF, alphaRuneBuffer.consumer.vertices.getFirst().color);
        assertEquals(0x80304A96, ringRuneBuffer.consumer.vertices.getFirst().color);
    }

    @Test
    void semanticRunePanelsStayWholeWhenTheCoreIsEnlarged() {
        CapturingBufferSource vanillaBuffer = new CapturingBufferSource();
        RiftCuboidRenderer vanilla = RiftCuboidRenderer.textured(new PoseStack(), vanillaBuffer, 0, IRON_TEXTURE);
        vanilla.box(0xFFFFFFFF, 2.0F, 3.0F, 4.0F);

        CapturingBufferSource riftSurfaceBuffer = new CapturingBufferSource();
        RiftCuboidRenderer riftSurface = RiftCuboidRenderer.textured(
                new PoseStack(), riftSurfaceBuffer, 0, RIFT_SURFACE_TEXTURE);
        riftSurface.box(0xFFFFFFFF, 2.0F, 3.0F, 4.0F);

        CapturingBufferSource alphaRuneBuffer = new CapturingBufferSource();
        RiftCuboidRenderer alphaRune = RiftCuboidRenderer.textured(
                new PoseStack(), alphaRuneBuffer, 0, RIFT_ALPHA_RUNE_TEXTURE);
        alphaRune.box(0xFFFFFFFF, 2.0F, 3.0F, 4.0F);

        CapturingBufferSource ringRuneBuffer = new CapturingBufferSource();
        RiftCuboidRenderer ringRune = RiftCuboidRenderer.textured(
                new PoseStack(), ringRuneBuffer, 0, RIFT_RING_RUNE_TEXTURE);
        ringRune.box(0xFFFFFFFF, 2.0F, 3.0F, 4.0F);

        assertEquals(2.0F, vanillaBuffer.consumer.vertices.get(1).u);
        assertEquals(4.0F, vanillaBuffer.consumer.vertices.get(2).v);
        assertEquals(2.0F, riftSurfaceBuffer.consumer.vertices.get(1).u);
        assertEquals(4.0F, riftSurfaceBuffer.consumer.vertices.get(2).v);
        assertEquals(1.0F, alphaRuneBuffer.consumer.vertices.get(1).u);
        assertEquals(1.0F, alphaRuneBuffer.consumer.vertices.get(2).v);
        assertEquals(1.0F, ringRuneBuffer.consumer.vertices.get(1).u);
        assertEquals(1.0F, ringRuneBuffer.consumer.vertices.get(2).v);
        CapturingBufferSource pageBuffer = new CapturingBufferSource();
        RiftCuboidRenderer.textured(new PoseStack(), pageBuffer, 0,
                ResourceLocation.parse("arsenalgraft:textures/rift_core/floating_page_runes.png"))
                .box(0xB8FFFFFF, 12, 18, .4f);
        assertEquals(1.0F, pageBuffer.consumer.vertices.get(1).u);
        assertEquals(1.0F, pageBuffer.consumer.vertices.get(2).v);
    }

    @Test
    void curvedSurfacesHaveOutwardWindingAndMatchTheCollisionSections() {
        for (String tag : List.of("ellipsoid", "round_tube", "membrane")) {
            var tags = java.util.Set.of(tag);
            var shape = com.arsenalgraft.rift.model.CoreModelShape.of(tags);
            CapturingBufferSource buffer = new CapturingBufferSource();
            var part = new RiftCorePartTemplate.Part("surface", "steel", 0xFFFFFFFF, false, IRON_TEXTURE,
                    0, 0, 0, 2, 2, 2, 0, 0, 0, tags);
            CoreCurvedMesh.render(new PoseStack(), buffer, 0, part);
            var vertices = buffer.consumer.vertices;
            assertTrue(vertices.size() > 24);
            for (var vertex : vertices) {
                assertTrue(shape.contains(vertex.x, vertex.y, vertex.z), "绘制点应在同源碰撞边界上");
                assertTrue(Float.isFinite(vertex.nx) && Float.isFinite(vertex.ny) && Float.isFinite(vertex.nz));
            }
            for (int i = 0; i < vertices.size(); i += 4) {
                var a = vertices.get(i); var b = vertices.get(i + 1); var c = vertices.get(i + 2);
                var normal = new org.joml.Vector3f(b.x - a.x, b.y - a.y, b.z - a.z)
                        .cross(c.x - a.x, c.y - a.y, c.z - a.z);
                assertTrue(normal.dot(a.nx, a.ny, a.nz) >= -1e-6, tag + " 表面绕序不可反向");
            }
        }
    }

    @Test
    void riftOverlayTextureAssetsExposeTransparentBackgrounds() throws Exception {
        assertHasTransparentPixels("assets/arsenalgraft/textures/rift_core/pylon_glowing_rune.png");
    }

    @Test
    void onlyAlphaCutoutRuneRendersAsTwoSidedPlate() {
        CapturingBufferSource riftSurfaceBuffer = new CapturingBufferSource();
        RiftCuboidRenderer riftSurface = RiftCuboidRenderer.textured(
                new PoseStack(), riftSurfaceBuffer, 0, RIFT_SURFACE_TEXTURE);
        riftSurface.box(0xFFFFFFFF, 1.0F, 0.1F, 1.0F);

        CapturingBufferSource ringRuneBuffer = new CapturingBufferSource();
        RiftCuboidRenderer ringRune = RiftCuboidRenderer.textured(
                new PoseStack(), ringRuneBuffer, 0, RIFT_RING_RUNE_TEXTURE);
        ringRune.box(0xFFFFFFFF, 1.0F, 0.1F, 1.0F);

        assertEquals(24, riftSurfaceBuffer.consumer.vertices.size());
        assertEquals(24, ringRuneBuffer.consumer.vertices.size());
    }

    @Test
    void magicPlinthVerticesStayAboveThePlatformAtEveryScale() {
        for (boolean low : new boolean[]{false, true}) for (int stage = 1; stage <= 6; stage++) {
            var layout = new com.arsenalgraft.rift.conquest.CoreLayout(net.minecraft.core.BlockPos.ZERO,
                    com.arsenalgraft.rift.RiftRitualRoute.MAGIC, stage, low, 0);
            var model = com.arsenalgraft.rift.model.CoreModelAssembly.of(layout);
            float floor = ConquestCoreRenderer.floorOffset(model);
            float origin = ConquestCoreRenderer.magicBaseY(floor, -1.98F);
            var pose = new PoseStack();
            pose.translate(model.shiftX(), model.shiftY(), model.shiftZ());
            pose.scale(model.scale(), model.scale(), model.scale());
            pose.translate(0, origin, 0);
            var buffer = new CapturingBufferSource();
            RiftMagicVortexRenderer.render(pose, buffer, 0F, 1F, 1F,
                    com.arsenalgraft.rift.RiftRitualPhase.RUNNING, false,
                    new net.minecraft.world.phys.Vec3(0, 1, 10), true, floor - origin);
            for (var v : buffer.consumer.vertices.subList(0, 4)) assertEquals(1.12F, v.y, 1.0e-4F);
        }
    }

    private static void assertHasTransparentPixels(String path) throws Exception {
        BufferedImage image = ImageIO.read(Thread.currentThread().getContextClassLoader().getResource(path));
        int transparentPixels = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (((image.getRGB(x, y) >>> 24) & 0xFF) == 0) {
                    transparentPixels++;
                }
            }
        }
        assertTrue(transparentPixels > 0, path + " must keep a transparent background for cutout rendering");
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
            CapturedVertex vertex = vertices.get(vertices.size() - 1);
            vertex.color = ((alpha & 0xFF) << 24)
                    | ((red & 0xFF) << 16)
                    | ((green & 0xFF) << 8)
                    | (blue & 0xFF);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            CapturedVertex vertex = vertices.get(vertices.size() - 1);
            vertex.u = u;
            vertex.v = v;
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
        private int color;
        private float nx;
        private float ny;
        private float nz;
        private float u;
        private float v;

        private CapturedVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
