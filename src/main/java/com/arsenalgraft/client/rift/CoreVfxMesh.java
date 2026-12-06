package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 镇守核心共用高精程序化网格原语（NEW_ENTITY 顶点格式，专配无光自发光与纹理加性管线）。 */
final class CoreVfxMesh {
    static final ResourceLocation TEX_MAGIC_PLINTH = tex("vfx/magic_plinth_circle.png");
    static final ResourceLocation TEX_MAGIC_CROWN = tex("vfx/magic_crown_sigil.png");
    static final ResourceLocation TEX_MAGIC_FLARE = tex("vfx/magic_star_flare.png");
    static final ResourceLocation TEX_MAGIC_PAGE = tex("floating_page_runes.png");
    static final ResourceLocation TEX_MAGIC_FACET = tex("glowing_facet.png");
    static final ResourceLocation TEX_MECH_MAW = tex("vfx/mech_magma_maw.png");
    static final ResourceLocation TEX_MECH_POOL = tex("vfx/mech_furnace_pool.png");
    static final ResourceLocation TEX_MECH_SPARK = tex("vfx/mech_spark_ember.png");
    static final ResourceLocation TEX_MECH_SMOKE = tex("vfx/mech_smoke_plume.png");
    static final ResourceLocation TEX_PRESSURE_LIGHT = tex("conquest/pressure_light.png");
    static final ResourceLocation TEX_DARK_ALLOY = tex("conquest/dark_alloy.png");
    static final ResourceLocation TEX_MACHINED_STEEL = tex("conquest/machined_steel.png");
    static final ResourceLocation TEX_AGED_BRASS = tex("conquest/aged_brass.png");
    static final ResourceLocation TEX_PRESSURE_COPPER = tex("conquest/pressure_copper.png");
    static final ResourceLocation TEX_THERMAL_EMITTER = tex("conquest/thermal_emitter.png");
    static final ResourceLocation TEX_BIO_ICHOR = tex("conquest/ichor.png");
    static final ResourceLocation TEX_BIO_ARTERIAL = tex("conquest/arterial_wall.png");
    static final ResourceLocation TEX_BIO_TENDON = tex("conquest/dark_tendon.png");
    static final ResourceLocation TEX_BIO_BONE = tex("conquest/aged_bone.png");
    static final ResourceLocation TEX_BIO_MEMBRANE = tex("vfx/bio_membrane_web.png");
    static final ResourceLocation TEX_BIO_SPORE = tex("vfx/bio_spore_mote.png");

    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final int FULL_BRIGHT = 0x00F000F0;

    private CoreVfxMesh() {}

    private static ResourceLocation tex(String sub) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/" + sub);
    }

    static void quad(Matrix4f m, VertexConsumer vc,
                     float x0, float y0, float z0, float u0, float v0,
                     float x1, float y1, float z1, float u1, float v1,
                     float x2, float y2, float z2, float u2, float v2,
                     float x3, float y3, float z3, float u3, float v3,
                     int r, int g, int b, int a) {
        vertex(m, vc, x0, y0, z0, u0, v0, r, g, b, a);
        vertex(m, vc, x1, y1, z1, u1, v1, r, g, b, a);
        vertex(m, vc, x2, y2, z2, u2, v2, r, g, b, a);
        vertex(m, vc, x3, y3, z3, u3, v3, r, g, b, a);
    }

    static void horizontalDisc(Matrix4f m, VertexConsumer vc,
                               float cx, float y, float cz, float halfSize, float rotRadians,
                               int r, int g, int b, int a) {
        float c = (float) Math.cos(rotRadians) * halfSize;
        float s = (float) Math.sin(rotRadians) * halfSize;
        quad(m, vc,
                cx - c + s, y, cz - s - c, 0, 0,
                cx + c + s, y, cz + s - c, 1, 0,
                cx + c - s, y, cz + s + c, 1, 1,
                cx - c - s, y, cz - s + c, 0, 1,
                r, g, b, a);
    }

    static void billboard(Matrix4f m, VertexConsumer vc, Vec3 localCamera,
                          float cx, float cy, float cz, float halfW, float halfH, float rollRadians,
                          int r, int g, int b, int a) {
        float fx = (float) localCamera.x - cx;
        float fy = (float) localCamera.y - cy;
        float fz = (float) localCamera.z - cz;
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (fl < 1e-4F) return;
        fx /= fl; fy /= fl; fz /= fl;
        // right = normalize(worldUp × forward)
        float rx = fz;
        float ry = 0.0F;
        float rz = -fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl < 1e-4F) {
            rx = 1.0F; ry = 0.0F; rz = 0.0F;
        } else {
            rx /= rl; rz /= rl;
        }
        // up = forward × right
        float ux = fy * rz - fz * ry;
        float uy = fz * rx - fx * rz;
        float uz = fx * ry - fy * rx;
        float cr = (float) Math.cos(rollRadians);
        float sr = (float) Math.sin(rollRadians);
        float wx = (rx * cr + ux * sr) * halfW;
        float wy = (ry * cr + uy * sr) * halfW;
        float wz = (rz * cr + uz * sr) * halfW;
        float hx = (-rx * sr + ux * cr) * halfH;
        float hy = (-ry * sr + uy * cr) * halfH;
        float hz = (-rz * sr + uz * cr) * halfH;
        quad(m, vc,
                cx - wx - hx, cy - wy - hy, cz - wz - hz, 0, 1,
                cx + wx - hx, cy + wy - hy, cz + wz - hz, 1, 1,
                cx + wx + hx, cy + wy + hy, cz + wz + hz, 1, 0,
                cx - wx + hx, cy - wy + hy, cz - wz + hz, 0, 0,
                r, g, b, a);
    }

    /** 朝向相机的带贴图光束，UV 沿长度 0..1。 */
    static void cameraBeam(Matrix4f m, VertexConsumer vc, Vec3 localCamera,
                           float x0, float y0, float z0, float x1, float y1, float z1,
                           float halfWidth, int r, int g, int b, int a0, int a1) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4F) return;
        float bx = dx / len, by = dy / len, bz = dz / len;
        float mx = (x0 + x1) * 0.5F, my = (y0 + y1) * 0.5F, mz = (z0 + z1) * 0.5F;
        float tx = (float) localCamera.x - mx, ty = (float) localCamera.y - my, tz = (float) localCamera.z - mz;
        float px = by * tz - bz * ty;
        float py = bz * tx - bx * tz;
        float pz = bx * ty - by * tx;
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1e-4F) { px = 1; py = 0; pz = 0; } else { px /= pl; py /= pl; pz /= pl; }
        float ox = px * halfWidth, oy = py * halfWidth, oz = pz * halfWidth;
        vertex(m, vc, x0 - ox, y0 - oy, z0 - oz, 0, 0, r, g, b, a0);
        vertex(m, vc, x0 + ox, y0 + oy, z0 + oz, 1, 0, r, g, b, a0);
        vertex(m, vc, x1 + ox, y1 + oy, z1 + oz, 1, 1, r, g, b, a1);
        vertex(m, vc, x1 - ox, y1 - oy, z1 - oz, 0, 1, r, g, b, a1);
    }

    /** 3D 雕刻双锥晶体（八面体 / 尖晶），带明暗分面色彩层次。 */
    static void crystalOctahedron(Matrix4f m, VertexConsumer vc,
                                  float cx, float cy, float cz,
                                  float rx, float ryTop, float ryBot, float rz,
                                  float yawRadians, int r, int g, int b, int a) {
        float[] px = new float[4];
        float[] pz = new float[4];
        for (int i = 0; i < 4; i++) {
            float ang = yawRadians + i * (float) (Math.PI * 0.5);
            px[i] = cx + (float) Math.cos(ang) * rx;
            pz[i] = cz + (float) Math.sin(ang) * rz;
        }
        for (int i = 0; i < 4; i++) {
            int n = (i + 1) & 3;
            float shadeTop = i % 2 == 0 ? 1.00F : 0.84F;
            float shadeBot = i % 2 == 0 ? 0.78F : 0.64F;
            int rt = clamp255(r * shadeTop), gt = clamp255(g * shadeTop), bt = clamp255(b * shadeTop);
            int rb = clamp255(r * shadeBot), gb = clamp255(g * shadeBot), bb = clamp255(b * shadeBot);
            // Upper triangular face emitted as degenerate quad for QUADS mode
            quad(m, vc,
                    px[i], cy, pz[i], 0, 1,
                    px[n], cy, pz[n], 1, 1,
                    cx, cy + ryTop, cz, 0.5F, 0,
                    cx, cy + ryTop, cz, 0.5F, 0,
                    rt, gt, bt, a);
            quad(m, vc,
                    px[n], cy, pz[n], 1, 0,
                    px[i], cy, pz[i], 0, 0,
                    cx, cy - ryBot, cz, 0.5F, 1,
                    cx, cy - ryBot, cz, 0.5F, 1,
                    rb, gb, bb, a);
        }
    }

    /** 沿任意方向延伸的 3D 四棱星芒尖刺（用于造物星核八向长晶刺）。 */
    static void crystalSpike(Matrix4f m, VertexConsumer vc,
                             float cx, float cy, float cz,
                             float dirX, float dirY, float dirZ,
                             float length, float baseRadius,
                             int r, int g, int b, int a) {
        Vector3f dir = new Vector3f(dirX, dirY, dirZ).normalize();
        Vector3f ref = Math.abs(dir.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f u = new Vector3f(dir).cross(ref).normalize().mul(baseRadius);
        Vector3f v = new Vector3f(dir).cross(u).normalize().mul(baseRadius);
        float tipX = cx + dir.x * length, tipY = cy + dir.y * length, tipZ = cz + dir.z * length;
        float bx0 = cx + u.x, by0 = cy + u.y, bz0 = cz + u.z;
        float bx1 = cx + v.x, by1 = cy + v.y, bz1 = cz + v.z;
        float bx2 = cx - u.x, by2 = cy - u.y, bz2 = cz - u.z;
        float bx3 = cx - v.x, by3 = cy - v.y, bz3 = cz - v.z;
        float[][] ring = {{bx0, by0, bz0}, {bx1, by1, bz1}, {bx2, by2, bz2}, {bx3, by3, bz3}};
        for (int i = 0; i < 4; i++) {
            int n = (i + 1) & 3;
            float sh = i % 2 == 0 ? 1.0F : 0.80F;
            quad(m, vc,
                    ring[i][0], ring[i][1], ring[i][2], 0, 1,
                    ring[n][0], ring[n][1], ring[n][2], 1, 1,
                    tipX, tipY, tipZ, 0.5F, 0,
                    tipX, tipY, tipZ, 0.5F, 0,
                    clamp255(r * sh), clamp255(g * sh), clamp255(b * sh), a);
        }
    }

    /** 3D 圆柱/圆台管壁（用于下探熔岩钻柱、能量柱、动脉搏动环）。 */
    static void taperedCylinder(Matrix4f m, VertexConsumer vc,
                                float cx, float yBot, float yTop, float cz,
                                float rBot, float rTop, int segments, float rotRadians,
                                int r, int g, int b, int aBot, int aTop) {
        for (int i = 0; i < segments; i++) {
            float ang0 = rotRadians + TWO_PI * i / segments;
            float ang1 = rotRadians + TWO_PI * (i + 1) / segments;
            float c0 = (float) Math.cos(ang0), s0 = (float) Math.sin(ang0);
            float c1 = (float) Math.cos(ang1), s1 = (float) Math.sin(ang1);
            float u0 = i / (float) segments, u1 = (i + 1) / (float) segments;
            vertex(m, vc, cx + c0 * rBot, yBot, cz + s0 * rBot, u0, 1, r, g, b, aBot);
            vertex(m, vc, cx + c1 * rBot, yBot, cz + s1 * rBot, u1, 1, r, g, b, aBot);
            vertex(m, vc, cx + c1 * rTop, yTop, cz + s1 * rTop, u1, 0, r, g, b, aTop);
            vertex(m, vc, cx + c0 * rTop, yTop, cz + s0 * rTop, u0, 0, r, g, b, aTop);
        }
    }

    /** 倾斜 3D 星仪细环带（用于造物星核周边自转星轨与机械反应炉旋转热环）。 */
    static void tiltedRing(PoseStack pose, VertexConsumer vc,
                           float innerR, float outerR, float thickness, int segments,
                           int r, int g, int b, int a) {
        Matrix4f m = pose.last().pose();
        float halfT = thickness * 0.5F;
        for (int i = 0; i < segments; i++) {
            float a0 = TWO_PI * i / segments;
            float a1 = TWO_PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float u0 = i / (float) segments, u1 = (i + 1) / (float) segments;
            // Top & bottom flat band
            quad(m, vc,
                    c0 * innerR, halfT, s0 * innerR, u0, 0,
                    c1 * innerR, halfT, s1 * innerR, u1, 0,
                    c1 * outerR, halfT, s1 * outerR, u1, 1,
                    c0 * outerR, halfT, s0 * outerR, u0, 1,
                    r, g, b, a);
            quad(m, vc,
                    c0 * outerR, -halfT, s0 * outerR, u0, 1,
                    c1 * outerR, -halfT, s1 * outerR, u1, 1,
                    c1 * innerR, -halfT, s1 * innerR, u1, 0,
                    c0 * innerR, -halfT, s0 * innerR, u0, 0,
                    clamp255(r * 0.85F), clamp255(g * 0.85F), clamp255(b * 0.85F), a);
            // Outer rim strip
            quad(m, vc,
                    c0 * outerR, -halfT, s0 * outerR, u0, 0,
                    c1 * outerR, -halfT, s1 * outerR, u1, 0,
                    c1 * outerR, halfT, s1 * outerR, u1, 1,
                    c0 * outerR, halfT, s0 * outerR, u0, 1,
                    r, g, b, a);
        }
    }

    /** 3D 弯曲漂浮的破边羊皮纸魔导页（带弧度，不再是僵硬平面方块）。 */
    static void curvedPage(Matrix4f m, VertexConsumer vc,
                           float cx, float cy, float cz, float tangentYaw,
                           float halfW, float halfH, float bendDepth,
                           int r, int g, int b, int a) {
        float ux = (float) Math.cos(tangentYaw);
        float uz = (float) Math.sin(tangentYaw);
        float nx = -uz;
        float nz = ux;
        // 3 vertical strips for graceful S-curl
        float[] t = {-1.0F, -0.33F, 0.33F, 1.0F};
        float[] v = {1.0F, 0.667F, 0.333F, 0.0F};
        float[] curl = {bendDepth * 0.65F, -bendDepth * 0.35F, bendDepth * 0.25F, -bendDepth * 0.70F};
        for (int i = 0; i < 3; i++) {
            float y0 = cy + t[i] * halfH;
            float y1 = cy + t[i + 1] * halfH;
            float o0 = curl[i];
            float o1 = curl[i + 1];
            quad(m, vc,
                    cx - ux * halfW + nx * o0, y0, cz - uz * halfW + nz * o0, 0, v[i],
                    cx + ux * halfW + nx * o0, y0, cz + uz * halfW + nz * o0, 1, v[i],
                    cx + ux * halfW + nx * o1, y1, cz + uz * halfW + nz * o1, 1, v[i + 1],
                    cx - ux * halfW + nx * o1, y1, cz - uz * halfW + nz * o1, 0, v[i + 1],
                    r, g, b, a);
        }
    }

    /** 曲面多瓣有机心囊（平滑经纬网格 + 五瓣肌棱起伏 + 真实世界法线变换，专配 core_pbr 湿润高光与次表面透光）。 */
    static void organicHeartSac(PoseStack.Pose pose, VertexConsumer vc,
                                float cx, float cy, float cz,
                                float rx, float ry, float rz,
                                int lobes, float lobeAmp, float yawRadians,
                                int r, int g, int b, int a, int light) {
        Matrix4f m = pose.pose();
        Vector3f nScratch = new Vector3f();
        int segs = 18;
        int bands = 12;
        for (int band = 0; band < bands; band++) {
            float v0 = band / (float) bands;
            float v1 = (band + 1) / (float) bands;
            float phi0 = (v0 - 0.5F) * (float) Math.PI;
            float phi1 = (v1 - 0.5F) * (float) Math.PI;
            float y0 = (float) Math.sin(phi0) * ry;
            float y1 = (float) Math.sin(phi1) * ry;
            float taper0 = 0.88F + 0.18F * (float) Math.sin(phi0);
            float taper1 = 0.88F + 0.18F * (float) Math.sin(phi1);
            float rad0 = (float) Math.cos(phi0) * taper0;
            float rad1 = (float) Math.cos(phi1) * taper1;
            float ny0 = (float) Math.sin(phi0);
            float ny1 = (float) Math.sin(phi1);
            float sh0 = 0.80F + 0.20F * (0.5F + 0.5F * ny0);
            for (int seg = 0; seg < segs; seg++) {
                float u0 = seg / (float) segs;
                float u1 = (seg + 1) / (float) segs;
                float th0 = yawRadians + u0 * TWO_PI;
                float th1 = yawRadians + u1 * TWO_PI;
                float c0 = (float) Math.cos(th0), s0 = (float) Math.sin(th0);
                float c1 = (float) Math.cos(th1), s1 = (float) Math.sin(th1);
                float m0 = 1.0F + lobeAmp * (float) Math.cos(lobes * (th0 - yawRadians));
                float m1 = 1.0F + lobeAmp * (float) Math.cos(lobes * (th1 - yawRadians));
                float lobeShade = sh0 * (0.90F + 0.10F * (float) Math.cos(lobes * (th0 - yawRadians)));
                int cr = clamp255(r * lobeShade);
                int cg = clamp255(g * lobeShade);
                int cb = clamp255(b * lobeShade);
                vertexLit(pose, m, vc, cx + c0 * rx * rad0 * m0, cy + y0, cz + s0 * rz * rad0 * m0,
                        u0 * 2.0F, v0 * 1.5F, cr, cg, cb, a, light, c0 * rad0, ny0, s0 * rad0, nScratch);
                vertexLit(pose, m, vc, cx + c1 * rx * rad0 * m1, cy + y0, cz + s1 * rz * rad0 * m1,
                        u1 * 2.0F, v0 * 1.5F, cr, cg, cb, a, light, c1 * rad0, ny0, s1 * rad0, nScratch);
                vertexLit(pose, m, vc, cx + c1 * rx * rad1 * m1, cy + y1, cz + s1 * rz * rad1 * m1,
                        u1 * 2.0F, v1 * 1.5F, cr, cg, cb, a, light, c1 * rad1, ny1, s1 * rad1, nScratch);
                vertexLit(pose, m, vc, cx + c0 * rx * rad1 * m0, cy + y1, cz + s0 * rz * rad1 * m0,
                        u0 * 2.0F, v1 * 1.5F, cr, cg, cb, a, light, c0 * rad1, ny1, s0 * rad1, nScratch);
            }
        }
    }

    /** 两点之间平滑受光圆柱管（用于血肉冠缘垂挂筋索、冠状动脉血管与机械液压斜撑管）。 */
    static void litTubeBetween(PoseStack.Pose pose, VertexConsumer vc,
                               float x0, float y0, float z0, float x1, float y1, float z1,
                               float r0, float r1, int segments,
                               int r, int g, int b, int a, int light) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4F) return;
        Vector3f axis = new Vector3f(dx / len, dy / len, dz / len);
        Vector3f ref = Math.abs(axis.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f u = new Vector3f(axis).cross(ref).normalize();
        Vector3f v = new Vector3f(axis).cross(u).normalize();
        Matrix4f m = pose.pose();
        Vector3f nScratch = new Vector3f();
        float vTile = Math.max(0.5F, len * 0.65F);
        for (int i = 0; i < segments; i++) {
            float a0 = TWO_PI * i / segments;
            float a1 = TWO_PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float n0x = u.x * c0 + v.x * s0, n0y = u.y * c0 + v.y * s0, n0z = u.z * c0 + v.z * s0;
            float n1x = u.x * c1 + v.x * s1, n1y = u.y * c1 + v.y * s1, n1z = u.z * c1 + v.z * s1;
            float u0 = i / (float) segments, u1 = (i + 1) / (float) segments;
            vertexLit(pose, m, vc, x0 + n0x * r0, y0 + n0y * r0, z0 + n0z * r0, u0, 0, r, g, b, a, light, n0x, n0y, n0z, nScratch);
            vertexLit(pose, m, vc, x0 + n1x * r0, y0 + n1y * r0, z0 + n1z * r0, u1, 0, r, g, b, a, light, n1x, n1y, n1z, nScratch);
            vertexLit(pose, m, vc, x1 + n1x * r1, y1 + n1y * r1, z1 + n1z * r1, u1, vTile, r, g, b, a, light, n1x, n1y, n1z, nScratch);
            vertexLit(pose, m, vc, x1 + n0x * r1, y1 + n0y * r1, z1 + n0z * r1, u0, vTile, r, g, b, a, light, n0x, n0y, n0z, nScratch);
        }
    }

    /** 实体工业圆环（真实变换外法线，专配 core_pbr 金属高光与炉火回光）。 */
    static void solidCollarRing(PoseStack.Pose pose, VertexConsumer vc,
                                float cx, float cy, float cz,
                                float innerR, float outerR, float height, int segments, float rotRadians,
                                int r, int g, int b, int a, int light) {
        Matrix4f m = pose.pose();
        Vector3f nScratch = new Vector3f();
        float hh = height * 0.5F;
        for (int i = 0; i < segments; i++) {
            float a0 = rotRadians + TWO_PI * i / segments;
            float a1 = rotRadians + TWO_PI * (i + 1) / segments;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float u0 = i / (float) segments * 2.0F, u1 = (i + 1) / (float) segments * 2.0F;
            // Outer wall
            vertexLit(pose, m, vc, cx + c0 * outerR, cy - hh, cz + s0 * outerR, u0, 1, r, g, b, a, light, c0, 0, s0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * outerR, cy - hh, cz + s1 * outerR, u1, 1, r, g, b, a, light, c1, 0, s1, nScratch);
            vertexLit(pose, m, vc, cx + c1 * outerR, cy + hh, cz + s1 * outerR, u1, 0, r, g, b, a, light, c1, 0, s1, nScratch);
            vertexLit(pose, m, vc, cx + c0 * outerR, cy + hh, cz + s0 * outerR, u0, 0, r, g, b, a, light, c0, 0, s0, nScratch);
            // Inner wall
            vertexLit(pose, m, vc, cx + c1 * innerR, cy - hh, cz + s1 * innerR, u1, 1, r, g, b, a, light, -c1, 0, -s1, nScratch);
            vertexLit(pose, m, vc, cx + c0 * innerR, cy - hh, cz + s0 * innerR, u0, 1, r, g, b, a, light, -c0, 0, -s0, nScratch);
            vertexLit(pose, m, vc, cx + c0 * innerR, cy + hh, cz + s0 * innerR, u0, 0, r, g, b, a, light, -c0, 0, -s0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * innerR, cy + hh, cz + s1 * innerR, u1, 0, r, g, b, a, light, -c1, 0, -s1, nScratch);
            // Top & bottom cap
            vertexLit(pose, m, vc, cx + c0 * innerR, cy + hh, cz + s0 * innerR, u0, 0, r, g, b, a, light, 0, 1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * innerR, cy + hh, cz + s1 * innerR, u1, 0, r, g, b, a, light, 0, 1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * outerR, cy + hh, cz + s1 * outerR, u1, 1, r, g, b, a, light, 0, 1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c0 * outerR, cy + hh, cz + s0 * outerR, u0, 1, r, g, b, a, light, 0, 1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c0 * outerR, cy - hh, cz + s0 * outerR, u0, 1, r, g, b, a, light, 0, -1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * outerR, cy - hh, cz + s1 * outerR, u1, 1, r, g, b, a, light, 0, -1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * innerR, cy - hh, cz + s1 * innerR, u1, 0, r, g, b, a, light, 0, -1, 0, nScratch);
            vertexLit(pose, m, vc, cx + c0 * innerR, cy - hh, cz + s0 * innerR, u0, 0, r, g, b, a, light, 0, -1, 0, nScratch);
        }
    }

    static void taperedCylinderLit(PoseStack.Pose pose, VertexConsumer vc,
                                   float cx, float yBot, float yTop, float cz,
                                   float rBot, float rTop, int segments, float rotRadians,
                                   int r, int g, int b, int a, int light) {
        Matrix4f m = pose.pose();
        Vector3f nScratch = new Vector3f();
        float slopeY = (rBot - rTop) / Math.max(0.1F, yTop - yBot);
        for (int i = 0; i < segments; i++) {
            float ang0 = rotRadians + TWO_PI * i / segments;
            float ang1 = rotRadians + TWO_PI * (i + 1) / segments;
            float c0 = (float) Math.cos(ang0), s0 = (float) Math.sin(ang0);
            float c1 = (float) Math.cos(ang1), s1 = (float) Math.sin(ang1);
            float u0 = i / (float) segments * 2.0F, u1 = (i + 1) / (float) segments * 2.0F;
            vertexLit(pose, m, vc, cx + c0 * rBot, yBot, cz + s0 * rBot, u0, 1, r, g, b, a, light, c0, slopeY, s0, nScratch);
            vertexLit(pose, m, vc, cx + c1 * rBot, yBot, cz + s1 * rBot, u1, 1, r, g, b, a, light, c1, slopeY, s1, nScratch);
            vertexLit(pose, m, vc, cx + c1 * rTop, yTop, cz + s1 * rTop, u1, 0, r, g, b, a, light, c1, slopeY, s1, nScratch);
            vertexLit(pose, m, vc, cx + c0 * rTop, yTop, cz + s0 * rTop, u0, 0, r, g, b, a, light, c0, slopeY, s0, nScratch);
        }
    }

    private static void vertexLit(PoseStack.Pose pose, Matrix4f m, VertexConsumer vc,
                                  float x, float y, float z, float u, float v,
                                  int r, int g, int b, int a, int light,
                                  float nx, float ny, float nz, Vector3f scratch) {
        scratch.set(nx, ny, nz);
        pose.normal().transform(scratch);
        float nl = scratch.length();
        if (nl > 1e-4F) { scratch.div(nl); } else { scratch.set(0.0F, 1.0F, 0.0F); }
        vc.addVertex(m, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(scratch.x, scratch.y, scratch.z);
    }

    private static void vertex(Matrix4f m, VertexConsumer vc,
                               float x, float y, float z, float u, float v,
                               int r, int g, int b, int a) {
        vc.addVertex(m, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0.0F, 1.0F, 0.0F);
    }

    private static int clamp255(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}
