package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.model.CoreModelShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** 固定单位网格只生成一次；器官保留低多边形轮廓，管道具有真实圆截面。 */
final class CoreCurvedMesh {
    private static final List<Vertex> ORGAN = mesh(CoreModelShape.ELLIPSOID);
    private static final List<Vertex> TUBE = mesh(CoreModelShape.ROUND_TUBE);
    private static final List<Vertex> MEMBRANE = membrane();

    private CoreCurvedMesh() {}

    static void render(PoseStack pose, MultiBufferSource buffer, int light, RiftCorePartTemplate.Part part) {
        render(pose, buffer, light, RiftCorePartTemplate.RenderPart.of(part, 0));
    }

    static void render(PoseStack pose, MultiBufferSource buffer, int light, RiftCorePartTemplate.RenderPart prepared) {
        var part = prepared.part();
        CoreModelShape shape = prepared.shape();
        var vertices = switch (shape) { case ELLIPSOID -> ORGAN; case MEMBRANE -> MEMBRANE; default -> TUBE; };
        boolean bioOrb = prepared.bioOrb();
        boolean secondaryOrb = prepared.secondaryOrb();
        // 外层孢子囊（secondary_glow）走真实受光 entitySolid + 温和内发光底噪，保留真实立体明暗体积，彻底消除荧光塑料球感；
        // 仅主液窗（fullBright && !secondary_glow）走无光自发光并克制明度。
        boolean unlitEmissive = part.fullBright() && !secondaryOrb;
        boolean translucent = ((part.color() >>> 24) & 0xFF) < 0xFF;
        boolean noCull = prepared.noCull();
        var renderType = unlitEmissive
                ? (translucent
                        ? RiftVfxRenderTypes.emissiveTranslucent("curved", part.texture())
                        : RiftVfxRenderTypes.emissiveSolid(part.texture(), noCull))
                : RiftCuboidRenderer.renderTypeFor(part.texture(), part.color(), noCull, false);
        VertexConsumer consumer = buffer.getBuffer(renderType);
        int color = part.color();
        int finalLight = light;
        float pulseScale = 1.0F;
        if (bioOrb || unlitEmissive) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            double time = level == null ? 0 : level.getGameTime();
            double phase = (time * 0.036 - part.y() * 0.030) % 1.0;
            if (phase < 0.0) phase += 1.0;
            double lub = Math.exp(-Math.pow((phase - 0.16) / 0.065, 2.0));
            double dub = Math.exp(-Math.pow((phase - 0.34) / 0.085, 2.0)) * 0.62;
            double wave = Math.min(1.0, lub + dub);
            // 克制的深层血珀搏动范围：外层囊体吃真实 3D 立体明暗（午夜透出 12 级暖红次表面光），主液窗 0.74..0.98 清晰心跳
            double beat = secondaryOrb ? (0.80 + 0.20 * wave) : (0.74 + 0.24 * wave);
            pulseScale = shape == CoreModelShape.ELLIPSOID ? (float) (0.97 + 0.055 * wave) : 1.0F;
            color = (color & 0xFF000000)
                    | Math.min(255, (int) (((color >> 16) & 255) * beat)) << 16
                    | Math.min(255, (int) (((color >> 8) & 255) * beat)) << 8
                    | Math.min(255, (int) ((color & 255) * beat));
            if (unlitEmissive) {
                finalLight = RiftCuboidRenderer.FULL_BRIGHT;
            } else if (secondaryOrb) {
                int blockL = Math.max(12, net.minecraft.client.renderer.LightTexture.block(light));
                int skyL = net.minecraft.client.renderer.LightTexture.sky(light);
                finalLight = net.minecraft.client.renderer.LightTexture.pack(blockL, skyL);
            }
        }
        pose.pushPose();
        pose.translate(part.x(), part.y(), part.z());
        pose.mulPose(Axis.YP.rotationDegrees(part.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(part.pitch()));
        pose.mulPose(Axis.ZP.rotationDegrees(part.roll()));
        var transform = pose.last();
        Vector3f normal = new Vector3f();
        float uScale = shape == CoreModelShape.MEMBRANE ? 1.0F : (float) (Math.PI * (part.sx() + part.sz()) / 9);
        float vScale = shape == CoreModelShape.MEMBRANE ? 1.0F : part.sy() / 4.5F;
        float sx = part.sx() * pulseScale;
        float sy = part.sy() * pulseScale;
        float sz = part.sz() * pulseScale;
        for (Vertex vertex : vertices) {
            normal.set(vertex.nx / sx, vertex.ny / sy, vertex.nz / sz);
            transform.normal().transform(normal).normalize();
            consumer.addVertex(transform.pose(), vertex.x * sx / 2,
                            vertex.y * sy / 2, vertex.z * sz / 2)
                    .setColor(color).setUv(vertex.u * uScale, vertex.v * vScale)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(finalLight)
                    .setNormal(normal.x, normal.y, normal.z);
        }
        pose.popPose();
    }

    private static List<Vertex> mesh(CoreModelShape shape) {
        List<Vertex> vertices = new ArrayList<>();
        int bands = shape == CoreModelShape.ELLIPSOID ? CoreModelShape.BANDS : 1;
        for (int band = 0; band < bands; band++) for (int side = 0; side < CoreModelShape.SIDES; side++) {
            Vertex a = point(shape, band, side), b = point(shape, band, side + 1);
            Vertex c = point(shape, band + 1, side + 1), d = point(shape, band + 1, side);
            // 底极点是三角形，以重复末点适配 Minecraft 的 QUADS 缓冲。
            if (shape == CoreModelShape.ELLIPSOID && band == 0) quad(vertices, a, c, d, d);
            else quad(vertices, a, b, c, d);
        }
        if (shape == CoreModelShape.ROUND_TUBE) {
            for (int end = 0; end <= 1; end++) for (int side = 0; side < CoreModelShape.SIDES; side++) {
                float y = end * 2 - 1;
                Vertex middle = new Vertex(0, y, 0, .5f, .5f, 0, y, 0);
                Vertex a = point(shape, end, side), b = point(shape, end, side + 1);
                a = new Vertex(a.x, a.y, a.z, (a.x + 1) / 2, (a.z + 1) / 2, 0, y, 0);
                b = new Vertex(b.x, b.y, b.z, (b.x + 1) / 2, (b.z + 1) / 2, 0, y, 0);
                quad(vertices, middle, a, b, b);
            }
        }
        return List.copyOf(vertices);
    }

    private static Vertex point(CoreModelShape shape, int band, int side) {
        double angle = side * Math.PI * 2 / CoreModelShape.SIDES;
        double r = shape == CoreModelShape.ELLIPSOID ? CoreModelShape.latitudeRadius(band) : 1;
        float y = shape == CoreModelShape.ELLIPSOID ? (float) CoreModelShape.latitudeY(band) : band * 2 - 1;
        float x = (float) (Math.cos(angle) * r), z = (float) (Math.sin(angle) * r);
        return new Vertex(x, y, z, side / (float) CoreModelShape.SIDES,
                shape == CoreModelShape.ELLIPSOID ? band / (float) CoreModelShape.BANDS : band,
                x, shape == CoreModelShape.ELLIPSOID ? y : 0, z);
    }

    private static List<Vertex> membrane() {
        List<Vertex> out = new ArrayList<>();
        for (int i = 0; i < CoreModelShape.WEB_SEGMENTS; i++) {
            float x0 = i * 2f / CoreModelShape.WEB_SEGMENTS - 1, x1 = (i + 1) * 2f / CoreModelShape.WEB_SEGMENTS - 1;
            float lo0 = (float) CoreModelShape.membraneBottom(x0), lo1 = (float) CoreModelShape.membraneBottom(x1);
            float hi0 = (float) CoreModelShape.membraneTop(x0), hi1 = (float) CoreModelShape.membraneTop(x1);
            for (int z : new int[]{-1, 1}) quad(out,
                    webPoint(x0, lo0, z, 0, 0, z), webPoint(x1, lo1, z, 0, 0, z),
                    webPoint(x1, hi1, z, 0, 0, z), webPoint(x0, hi0, z, 0, 0, z));
            float topSlope = (hi1 - hi0) / (x1 - x0), bottomSlope = (lo1 - lo0) / (x1 - x0);
            quad(out, webPoint(x0, hi0, -1, -topSlope, 1, 0), webPoint(x1, hi1, -1, -topSlope, 1, 0),
                    webPoint(x1, hi1, 1, -topSlope, 1, 0), webPoint(x0, hi0, 1, -topSlope, 1, 0));
            quad(out, webPoint(x0, lo0, -1, bottomSlope, -1, 0), webPoint(x1, lo1, -1, bottomSlope, -1, 0),
                    webPoint(x1, lo1, 1, bottomSlope, -1, 0), webPoint(x0, lo0, 1, bottomSlope, -1, 0));
        }
        for (int x : new int[]{-1, 1}) quad(out,
                webPoint(x, .55f, -1, x, 0, 0), webPoint(x, 1, -1, x, 0, 0),
                webPoint(x, 1, 1, x, 0, 0), webPoint(x, .55f, 1, x, 0, 0));
        return List.copyOf(out);
    }

    private static Vertex webPoint(float x, float y, float z, float nx, float ny, float nz) {
        return new Vertex(x, y, z, (x + 1) / 2, (y + 1) / 2, nx, ny, nz);
    }

    private static void quad(List<Vertex> out, Vertex a, Vertex b, Vertex c, Vertex d) {
        Vector3f normal = new Vector3f(b.x - a.x, b.y - a.y, b.z - a.z)
                .cross(c.x - a.x, c.y - a.y, c.z - a.z);
        float outward = normal.dot(a.nx + b.nx + c.nx, a.ny + b.ny + c.ny, a.nz + b.nz + c.nz);
        out.add(a);
        if (outward < 0) { out.add(d); out.add(c); out.add(b); }
        else { out.add(b); out.add(c); out.add(d); }
    }

    private record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {}
}
