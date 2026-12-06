package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.CuboidMeshEmitter;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

final class RiftCuboidRenderer {
    static final int FULL_BRIGHT = 0x00F000F0;
    static final int IRON = 0xFF5F6362;
    static final int IRON_DARK = 0xFF323638;
    static final int STEEL = 0xFF7C8384;
    static final int GOLD = RiftRitualRoute.MECHANICAL.primaryColor();
    static final int HEAT = RiftRitualRoute.MECHANICAL.accentColor();
    static final int DANGER = 0xFFD94A38;
    static final int GLASS = 0xAA9AA0A0;

    private static final ResourceLocation METAL_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");

    private final PoseStack poseStack;
    private final MultiBufferSource buffer;
    private final ResourceLocation texture;
    private final int packedLight;
    private final Vector3f normalScratch = new Vector3f();

    private RiftCuboidRenderer(PoseStack poseStack, MultiBufferSource buffer,
                               ResourceLocation texture, int packedLight) {
        this.poseStack = poseStack;
        this.buffer = buffer;
        this.texture = texture;
        this.packedLight = packedLight;
    }

    static RiftCuboidRenderer metal(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return textured(poseStack, buffer, packedLight, METAL_TEXTURE);
    }

    static RiftCuboidRenderer textured(PoseStack poseStack, MultiBufferSource buffer,
                                       int packedLight, ResourceLocation texture) {
        return new RiftCuboidRenderer(poseStack, buffer, texture, packedLight);
    }

    int packedLight() {
        return packedLight;
    }

    static RenderType renderTypeFor(ResourceLocation texture, int color, boolean noCull) {
        return renderTypeFor(texture, color, noCull, false, false);
    }

    static RenderType renderTypeFor(ResourceLocation texture, int color, boolean noCull, boolean emissive) {
        return renderTypeFor(texture, color, noCull, emissive, RiftCoreShaders.isPbrReady());
    }

    private static RenderType renderTypeFor(ResourceLocation texture, int color, boolean noCull,
                                            boolean emissive, boolean allowPbr) {
        boolean translucent = ((color >>> 24) & 0xFF) < 0xFF;
        if (emissive) {
            if (translucent || isSoftAlphaRiftTexture(texture)) {
                return RiftVfxRenderTypes.emissiveTranslucent(noCull ? "part_nc" : "part", texture);
            }
            return RiftVfxRenderTypes.emissiveSolid(texture, noCull);
        }
        if (allowPbr && isCorePbrTexture(texture)) {
            return translucent
                    ? RiftVfxRenderTypes.corePbrTranslucent(texture, noCull)
                    : RiftVfxRenderTypes.corePbrSolid(texture, noCull);
        }
        if (translucent) {
            return noCull ? RenderType.entityTranslucent(texture) : RenderType.entityTranslucentCull(texture);
        }
        if (isAlphaCutoutRiftTexture(texture)) {
            return noCull ? RenderType.entityCutoutNoCull(texture) : RenderType.entityCutout(texture);
        }
        return noCull ? RenderType.entityCutoutNoCull(texture) : RenderType.entitySolid(texture);
    }

    private static boolean isCorePbrTexture(ResourceLocation texture) {
        if (!"arsenalgraft".equals(texture.getNamespace())) return false;
        String path = texture.getPath();
        return path.startsWith("textures/rift_core/conquest/")
                || "textures/rift_core/vfx/bio_membrane_web.png".equals(path)
                || "textures/rift_core/pylon_shoulder_surface.png".equals(path)
                || "textures/rift_core/fractured_rune_panel.png".equals(path);
    }

    void boxAt(int color, float x, float y, float z, float sx, float sy, float sz) {
        boxAt(packedLight, color, x, y, z, sx, sy, sz);
    }

    void boxAt(int light, int color, float x, float y, float z, float sx, float sy, float sz) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        box(light, color, sx, sy, sz, false);
        poseStack.popPose();
    }

    void boxAtRotated(int color, float x, float y, float z,
                      float pitchDegrees, float yawDegrees, float rollDegrees,
                      float sx, float sy, float sz) {
        boxAtRotated(packedLight, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz);
    }

    void boxAtRotated(int light, int color, float x, float y, float z,
                      float pitchDegrees, float yawDegrees, float rollDegrees,
                      float sx, float sy, float sz) {
        boxAtRotated(light, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz, false, false);
    }

    void noCullBoxAtRotated(int light, int color, float x, float y, float z,
                            float pitchDegrees, float yawDegrees, float rollDegrees,
                            float sx, float sy, float sz) {
        boxAtRotated(light, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz, false, true);
    }

    void layeredBoxAtRotated(int light, int color, float x, float y, float z,
                             float pitchDegrees, float yawDegrees, float rollDegrees,
                             float sx, float sy, float sz) {
        boxAtRotated(light, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz, true, false);
    }

    void layeredNoCullBoxAtRotated(int light, int color, float x, float y, float z,
                                   float pitchDegrees, float yawDegrees, float rollDegrees,
                                   float sx, float sy, float sz) {
        boxAtRotated(light, color, x, y, z, pitchDegrees, yawDegrees, rollDegrees, sx, sy, sz, true, true);
    }

    private void boxAtRotated(int light, int color, float x, float y, float z,
                              float pitchDegrees, float yawDegrees, float rollDegrees,
                              float sx, float sy, float sz, boolean layered, boolean noCull) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        if (yawDegrees != 0.0F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDegrees));
        }
        if (pitchDegrees != 0.0F) {
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchDegrees));
        }
        if (rollDegrees != 0.0F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(rollDegrees));
        }
        if (layered) {
            layeredBox(light, color, sx, sy, sz, noCull);
        } else {
            box(light, color, sx, sy, sz, noCull);
        }
        poseStack.popPose();
    }

    void box(int color, float sx, float sy, float sz) {
        box(packedLight, color, sx, sy, sz);
    }

    void box(int light, int color, float sx, float sy, float sz) {
        box(light, color, sx, sy, sz, false);
    }

    private void box(int light, int color, float sx, float sy, float sz, boolean noCull) {
        poseStack.pushPose();
        renderCube(consumerFor(light, color, noCull), light, color, sx, sy, sz);
        poseStack.popPose();
    }

    private void layeredBox(int light, int color, float sx, float sy, float sz, boolean noCull) {
        poseStack.pushPose();
        VertexConsumer consumer = consumerFor(light, color, noCull);
        renderCube(consumer, light, color, sx, sy, sz);
        renderSurfaceStrata(consumer, light, shade(color, 0.48F), sx, sy, sz);
        poseStack.popPose();
    }

    private VertexConsumer consumerFor(int light, int color, boolean noCull) {
        return buffer.getBuffer(renderTypeFor(texture, color, noCull, light == FULL_BRIGHT));
    }

    private void renderCube(VertexConsumer consumer, int light, int color, float sx, float sy, float sz) {
        int vertexColor = vertexColor(color);
        if (isAlphaCutoutRiftTexture(texture)) {
            CuboidMeshEmitter.plate(poseStack.last(), consumer, light, vertexColor, sx, sy, sz, normalScratch);
            return;
        }
        // 符文是一整块语义面板，放大后仍只显示一份；巨构 32x32 像素表皮按 0.50F（严格 16 像素/格，与原版方块同像素密度）平铺，彻底融入 MC！
        boolean overlay = isRiftOverlayTexture(texture);
        float tileScale = isConquestSurfaceTexture(texture) ? 0.50F : 1.0F;
        CuboidMeshEmitter.cube(poseStack.last(), consumer, light, vertexColor,
                sx, sy, sz, normalScratch, overlay, tileScale);
    }

    private int vertexColor(int color) {
        if (!isAlphaCutoutRiftTexture(texture)) {
            return color;
        }
        return (color & 0xFF000000) | 0x00FFFFFF;
    }

    private static boolean isConquestSurfaceTexture(ResourceLocation texture) {
        return "arsenalgraft".equals(texture.getNamespace())
                && texture.getPath().startsWith("textures/rift_core/conquest/");
    }

    private static boolean isSoftAlphaRiftTexture(ResourceLocation texture) {
        if (!"arsenalgraft".equals(texture.getNamespace())) {
            return false;
        }
        String path = texture.getPath();
        return "textures/rift_core/floating_page_runes.png".equals(path)
                || "textures/rift_core/glowing_facet.png".equals(path)
                || "textures/rift_core/dynamic_state_layer.png".equals(path)
                || path.startsWith("textures/rift_core/vfx/");
    }

    private static boolean isRiftOverlayTexture(ResourceLocation texture) {
        if (!"arsenalgraft".equals(texture.getNamespace())) {
            return false;
        }
        String path = texture.getPath();
        return switch (path) {
            case "textures/rift_core/pylon_glowing_rune.png",
                    "textures/rift_core/pylon_rune_slot.png",
                    "textures/rift_core/ring_segment_runes.png",
                    "textures/rift_core/dynamic_state_layer.png",
                    "textures/rift_core/floating_page_runes.png",
                    "textures/rift_core/vessel_arch_runes.png",
                    "textures/rift_core/glowing_facet.png" -> true;
            default -> false;
        };
    }

    private static boolean isAlphaCutoutRiftTexture(ResourceLocation texture) {
        return isRiftOverlayTexture(texture)
                && "textures/rift_core/pylon_glowing_rune.png".equals(texture.getPath());
    }

    private void renderSurfaceStrata(VertexConsumer consumer, int light, int color,
                                     float sx, float sy, float sz) {
        float seam = Math.max(0.018F, Math.min(Math.min(sx, Math.min(sy, sz)) * 0.065F, 0.045F));
        float eps = seam * 0.54F;
        float hx = sx * 0.5F;
        float hy = sy * 0.5F;
        float hz = sz * 0.5F;
        int zCuts = cutCount(sz);
        int yCuts = cutCount(sy);

        for (int i = 1; i <= zCuts; i++) {
            float z = -hz + sz * i / (zCuts + 1.0F);
            renderStratum(consumer, light, color, 0.0F, hy + eps, z, sx + seam * 2.0F, seam, seam);
            renderStratum(consumer, light, color, 0.0F, -hy - eps, z, sx + seam * 2.0F, seam, seam);
            renderStratum(consumer, light, color, hx + eps, 0.0F, z, seam, sy + seam * 2.0F, seam);
            renderStratum(consumer, light, color, -hx - eps, 0.0F, z, seam, sy + seam * 2.0F, seam);
        }
        for (int i = 1; i <= yCuts; i++) {
            float y = -hy + sy * i / (yCuts + 1.0F);
            renderStratum(consumer, light, color, 0.0F, y, hz + eps, sx + seam * 2.0F, seam, seam);
            renderStratum(consumer, light, color, 0.0F, y, -hz - eps, sx + seam * 2.0F, seam, seam);
            renderStratum(consumer, light, color, hx + eps, y, 0.0F, seam, seam, sz + seam * 2.0F);
            renderStratum(consumer, light, color, -hx - eps, y, 0.0F, seam, seam, sz + seam * 2.0F);
        }
    }

    private void renderStratum(VertexConsumer consumer, int light, int color, float x, float y, float z,
                               float sx, float sy, float sz) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        renderCube(consumer, light, color, sx, sy, sz);
        poseStack.popPose();
    }

    private static int cutCount(float size) {
        return Math.max(1, Math.min(4, (int) (size / 0.42F)));
    }

    private static int shade(int color, float factor) {
        int a = (color >>> 24) & 0xFF;
        int r = Math.max(0, Math.min(255, Math.round(((color >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((color >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((color & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

}
