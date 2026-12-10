package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 巨构核心雕塑级 OBJ/MTL 网格缓存与渲染器。
 *
 * <p>直接从客户端资源包加载 Blender 导出的多部件一体化 {@code .obj/.mtl} 模型，
 * 解析扩展顶点环境光遮蔽（{@code v x y z r g b}）与发光材质标记（{@code Ka >= 0.5}），
 * 预烘焙为紧凑基本类型数组，渲染时零每帧堆分配。</p>
 */
final class ObjMonumentMesh {
    private static final float MIN_AO_CLAMP = 0.42F;

    private static ResourceManager loadedFrom;
    private static final Map<RiftRitualRoute.VisualSide, Monument> CACHE =
            new EnumMap<>(RiftRitualRoute.VisualSide.class);

    private ObjMonumentMesh() {}

    static void clearCache() {
        loadedFrom = null;
        CACHE.clear();
    }

    /** 检查指定路线是否已具备雕塑级 OBJ 巨构资产。 */
    static boolean hasMonument(RiftRitualRoute.VisualSide side) {
        return get(side) != null;
    }

    /** 返回模型局部坐标最低点 Y，用于祭坛/地面精确落位。 */
    static float minY(RiftRitualRoute.VisualSide side) {
        Monument m = get(side);
        return m == null ? 0.0F : m.minY;
    }

    /** 绘制整座巨构（先绘制受光 PBR/原版建筑材质组，再绘制满亮自发光材质组）。 */
    static boolean render(RiftRitualRoute.VisualSide side, PoseStack poseStack,
                          MultiBufferSource buffers, int packedLight) {
        Monument monument = get(side);
        if (monument == null) return false;

        PoseStack.Pose pose = poseStack.last();
        Matrix4f posMat = pose.pose();
        Matrix3f normMat = pose.normal();
        boolean pbr = RiftCoreShaders.isPbrReady();
        Vector3f nScratch = new Vector3f();

        // 先画全部不透明受光建筑材质，再画自发光炉膛/晶棱/符文/血珀材质，保证深度遮挡清晰
        for (int pass = 0; pass < 2; pass++) {
            boolean wantEmissive = pass == 1;
            for (MaterialBatch batch : monument.batches) {
                if (batch.emissive != wantEmissive || batch.quadCount == 0) continue;
                RenderType rt = batch.emissive
                        ? RiftVfxRenderTypes.emissiveSolid(batch.texture, false)
                        : (pbr ? RiftVfxRenderTypes.corePbrSolid(batch.texture, false)
                                : RenderType.entitySolid(batch.texture));
                VertexConsumer vc = buffers.getBuffer(rt);
                int light = batch.emissive ? LightTexture.FULL_BRIGHT : packedLight;
                emitBatch(posMat, normMat, vc, batch, light, nScratch);
            }
        }
        return true;
    }

    private static void emitBatch(Matrix4f posMat, Matrix3f normMat, VertexConsumer vc,
                                  MaterialBatch batch, int light, Vector3f nScratch) {
        float[] pos = batch.pos;
        float[] uv = batch.uv;
        float[] norm = batch.norm;
        int[] col = batch.col;
        int vertCount = batch.quadCount * 4;

        for (int i = 0; i < vertCount; i++) {
            int pIdx = i * 3;
            int tIdx = i * 2;
            nScratch.set(norm[pIdx], norm[pIdx + 1], norm[pIdx + 2]);
            normMat.transform(nScratch);
            float nl = nScratch.length();
            if (nl > 1e-4F) {
                nScratch.div(nl);
            } else {
                nScratch.set(0.0F, 1.0F, 0.0F);
            }
            int rgb = col[i];
            int r = (rgb >>> 16) & 0xFF;
            int g = (rgb >>> 8) & 0xFF;
            int b = rgb & 0xFF;
            vc.addVertex(posMat, pos[pIdx], pos[pIdx + 1], pos[pIdx + 2])
                    .setColor(r, g, b, 255)
                    .setUv(uv[tIdx], uv[tIdx + 1])
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(nScratch.x, nScratch.y, nScratch.z);
        }
    }

    private static Monument get(RiftRitualRoute.VisualSide side) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        ResourceManager rm = mc.getResourceManager();
        if (rm != loadedFrom) {
            CACHE.clear();
            loadedFrom = rm;
        }
        if (CACHE.containsKey(side)) {
            return CACHE.get(side);
        }
        Monument loaded = loadMonument(rm, side);
        CACHE.put(side, loaded);
        return loaded;
    }

    private static ResourceLocation objLocation(RiftRitualRoute.VisualSide side) {
        String file = switch (side) {
            case MECHANICAL -> "models/rift_core/mechanical_core.obj";
            case MAGIC -> "models/rift_core/magic_core.obj";
            case FLESH -> "models/rift_core/flesh_core.obj";
        };
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, file);
    }

    private static Monument loadMonument(ResourceManager rm, RiftRitualRoute.VisualSide side) {
        ResourceLocation objId = objLocation(side);
        Optional<Resource> opt = rm.getResource(objId);
        if (opt.isEmpty()) {
            return null;
        }
        try {
            List<float[]> positions = new ArrayList<>(4096);
            List<int[]> colors = new ArrayList<>(4096);
            List<float[]> texCoords = new ArrayList<>(4096);
            List<float[]> normals = new ArrayList<>(4096);
            Map<String, MaterialSpec> materials = new HashMap<>();
            Map<String, BatchBuilder> builders = new LinkedHashMap<>();

            float minY = Float.POSITIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;
            String currentMat = null;

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(opt.get().open(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.startsWith("mtllib ")) {
                        String mtlFile = line.substring(7).trim();
                        loadMtl(rm, siblingLocation(objId, mtlFile), materials);
                    } else if (line.startsWith("usemtl ")) {
                        currentMat = line.substring(7).trim();
                    } else if (line.startsWith("v ")) {
                        String[] tok = splitWs(line);
                        if (tok.length >= 4) {
                            float x = Float.parseFloat(tok[1]);
                            float y = Float.parseFloat(tok[2]);
                            float z = Float.parseFloat(tok[3]);
                            positions.add(new float[]{x, y, z});
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                            if (tok.length >= 7) {
                                float r = clampAo(Float.parseFloat(tok[4]));
                                float g = clampAo(Float.parseFloat(tok[5]));
                                float b = clampAo(Float.parseFloat(tok[6]));
                                colors.add(new int[]{toByte(r), toByte(g), toByte(b)});
                            } else {
                                colors.add(new int[]{255, 255, 255});
                            }
                        }
                    } else if (line.startsWith("vt ")) {
                        String[] tok = splitWs(line);
                        if (tok.length >= 3) {
                            float u = Float.parseFloat(tok[1]);
                            // Blender UV 原点在左下，Minecraft 纹理原点在左上，翻转 V
                            float v = 1.0F - Float.parseFloat(tok[2]);
                            texCoords.add(new float[]{u, v});
                        }
                    } else if (line.startsWith("vn ")) {
                        String[] tok = splitWs(line);
                        if (tok.length >= 4) {
                            normals.add(new float[]{
                                    Float.parseFloat(tok[1]),
                                    Float.parseFloat(tok[2]),
                                    Float.parseFloat(tok[3])
                            });
                        }
                    } else if (line.startsWith("f ")) {
                        String[] tok = splitWs(line);
                        int n = tok.length - 1;
                        if (n < 3) continue;
                        MaterialSpec spec = currentMat == null ? null : materials.get(currentMat);
                        if (spec == null) continue;
                        BatchBuilder builder = builders.computeIfAbsent(currentMat, ignored -> new BatchBuilder(spec));

                        int[] vIdx = new int[n];
                        int[] tIdx = new int[n];
                        int[] nIdx = new int[n];
                        for (int i = 0; i < n; i++) {
                            String[] parts = tok[i + 1].split("/", -1);
                            vIdx[i] = resolveIndex(parts[0], positions.size());
                            tIdx[i] = parts.length > 1 && !parts[1].isEmpty()
                                    ? resolveIndex(parts[1], texCoords.size()) : -1;
                            nIdx[i] = parts.length > 2 && !parts[2].isEmpty()
                                    ? resolveIndex(parts[2], normals.size()) : -1;
                        }

                        if (n == 4) {
                            builder.addQuad(positions, colors, texCoords, normals,
                                    vIdx[0], tIdx[0], nIdx[0],
                                    vIdx[1], tIdx[1], nIdx[1],
                                    vIdx[2], tIdx[2], nIdx[2],
                                    vIdx[3], tIdx[3], nIdx[3]);
                        } else {
                            // 三角形与多边形扇形拆分并写入 QUADS 退化四边形（v0, v1, v2, v2）
                            for (int i = 1; i + 1 < n; i++) {
                                builder.addQuad(positions, colors, texCoords, normals,
                                        vIdx[0], tIdx[0], nIdx[0],
                                        vIdx[i], tIdx[i], nIdx[i],
                                        vIdx[i + 1], tIdx[i + 1], nIdx[i + 1],
                                        vIdx[i + 1], tIdx[i + 1], nIdx[i + 1]);
                            }
                        }
                    }
                }
            }

            List<MaterialBatch> finalized = new ArrayList<>(builders.size());
            int totalQuads = 0;
            for (BatchBuilder bb : builders.values()) {
                MaterialBatch batch = bb.build();
                if (batch.quadCount > 0) {
                    finalized.add(batch);
                    totalQuads += batch.quadCount;
                }
            }
            if (finalized.isEmpty()) {
                ArsenalGraft.LOGGER.warn("Monument OBJ {} produced zero drawable quads", objId);
                return null;
            }
            ArsenalGraft.LOGGER.info("Loaded sculpted monument OBJ {}: {} material batches, {} quads (Y=[{}, {}])",
                    objId, finalized.size(), totalQuads,
                    String.format(java.util.Locale.ROOT, "%.2f", minY),
                    String.format(java.util.Locale.ROOT, "%.2f", maxY));
            return new Monument(finalized.toArray(MaterialBatch[]::new),
                    Float.isFinite(minY) ? minY : 0.0F,
                    Float.isFinite(maxY) ? maxY : 10.0F);
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to load sculpted monument OBJ {}", objId, ex);
            return null;
        }
    }

    private static void loadMtl(ResourceManager rm, ResourceLocation mtlId, Map<String, MaterialSpec> out) {
        Optional<Resource> opt = rm.getResource(mtlId);
        if (opt.isEmpty()) {
            ArsenalGraft.LOGGER.warn("Missing monument MTL {}", mtlId);
            return;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(opt.get().open(), StandardCharsets.UTF_8))) {
            String name = null;
            boolean emissive = false;
            ResourceLocation texture = null;
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("newmtl ")) {
                    commitMaterial(out, name, texture, emissive);
                    name = line.substring(7).trim();
                    emissive = false;
                    texture = null;
                } else if (line.startsWith("Ka ")) {
                    String[] tok = splitWs(line);
                    if (tok.length >= 4) {
                        float maxKa = Math.max(Float.parseFloat(tok[1]),
                                Math.max(Float.parseFloat(tok[2]), Float.parseFloat(tok[3])));
                        emissive = maxKa >= 0.5F;
                    }
                } else if (line.startsWith("map_Kd ")) {
                    texture = resolveTexture(line.substring(7).trim());
                }
            }
            commitMaterial(out, name, texture, emissive);
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to parse monument MTL {}", mtlId, ex);
        }
    }

    private static void commitMaterial(Map<String, MaterialSpec> out, String name,
                                       ResourceLocation texture, boolean emissive) {
        if (name != null && texture != null) {
            out.put(name, new MaterialSpec(texture, emissive));
        }
    }

    private static ResourceLocation siblingLocation(ResourceLocation base, String fileName) {
        String path = base.getPath();
        int slash = path.lastIndexOf('/');
        String dir = slash >= 0 ? path.substring(0, slash + 1) : "";
        return ResourceLocation.fromNamespaceAndPath(base.getNamespace(), dir + fileName);
    }

    private static ResourceLocation resolveTexture(String raw) {
        String cleaned = raw.trim();
        ResourceLocation parsed = cleaned.contains(":")
                ? ResourceLocation.parse(cleaned)
                : ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, cleaned);
        String p = parsed.getPath();
        if (!p.startsWith("textures/")) {
            p = "textures/" + p;
        }
        if (!p.endsWith(".png")) {
            p = p + ".png";
        }
        return ResourceLocation.fromNamespaceAndPath(parsed.getNamespace(), p);
    }

    private static int resolveIndex(String token, int size) {
        int raw = Integer.parseInt(token);
        return raw > 0 ? raw - 1 : size + raw;
    }

    private static String[] splitWs(String line) {
        return line.split("\\s+");
    }

    private static float clampAo(float v) {
        return Math.max(MIN_AO_CLAMP, Math.min(1.0F, v));
    }

    private static int toByte(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255.0F)));
    }

    private record MaterialSpec(ResourceLocation texture, boolean emissive) {}

    private record Monument(MaterialBatch[] batches, float minY, float maxY) {}

    private record MaterialBatch(ResourceLocation texture, boolean emissive, int quadCount,
                                 float[] pos, float[] uv, float[] norm, int[] col) {}

    private static final class BatchBuilder {
        private final MaterialSpec spec;
        private final List<Float> pos = new ArrayList<>(1024);
        private final List<Float> uv = new ArrayList<>(512);
        private final List<Float> norm = new ArrayList<>(1024);
        private final List<Integer> col = new ArrayList<>(256);
        private int quads;

        private BatchBuilder(MaterialSpec spec) {
            this.spec = spec;
        }

        private void addQuad(List<float[]> positions, List<int[]> colors,
                             List<float[]> texCoords, List<float[]> normals,
                             int v0, int t0, int n0,
                             int v1, int t1, int n1,
                             int v2, int t2, int n2,
                             int v3, int t3, int n3) {
            float[] p0 = positions.get(v0);
            float[] p1 = positions.get(v1);
            float[] p2 = positions.get(v2);
            float[] faceNorm = computeFaceNormal(p0, p1, p2);
            pushVert(positions, colors, texCoords, normals, v0, t0, n0, faceNorm);
            pushVert(positions, colors, texCoords, normals, v1, t1, n1, faceNorm);
            pushVert(positions, colors, texCoords, normals, v2, t2, n2, faceNorm);
            pushVert(positions, colors, texCoords, normals, v3, t3, n3, faceNorm);
            quads++;
        }

        private void pushVert(List<float[]> positions, List<int[]> colors,
                              List<float[]> texCoords, List<float[]> normals,
                              int vi, int ti, int ni, float[] fallbackNorm) {
            float[] p = positions.get(vi);
            pos.add(p[0]);
            pos.add(p[1]);
            pos.add(p[2]);
            if (ti >= 0 && ti < texCoords.size()) {
                float[] t = texCoords.get(ti);
                uv.add(t[0]);
                uv.add(t[1]);
            } else {
                uv.add(0.0F);
                uv.add(0.0F);
            }
            float[] n = (ni >= 0 && ni < normals.size()) ? normals.get(ni) : fallbackNorm;
            norm.add(n[0]);
            norm.add(n[1]);
            norm.add(n[2]);
            if (spec.emissive) {
                col.add(0xFFFFFF);
            } else {
                int[] c = colors.get(vi);
                col.add((c[0] << 16) | (c[1] << 8) | c[2]);
            }
        }

        private static float[] computeFaceNormal(float[] a, float[] b, float[] c) {
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            float vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            return len > 1e-5F ? new float[]{nx / len, ny / len, nz / len} : new float[]{0.0F, 1.0F, 0.0F};
        }

        private MaterialBatch build() {
            float[] pArr = new float[pos.size()];
            for (int i = 0; i < pArr.length; i++) pArr[i] = pos.get(i);
            float[] tArr = new float[uv.size()];
            for (int i = 0; i < tArr.length; i++) tArr[i] = uv.get(i);
            float[] nArr = new float[norm.size()];
            for (int i = 0; i < nArr.length; i++) nArr[i] = norm.get(i);
            int[] cArr = new int[col.size()];
            for (int i = 0; i < cArr.length; i++) cArr[i] = col.get(i);
            return new MaterialBatch(spec.texture, spec.emissive, quads, pArr, tArr, nArr, cArr);
        }
    }
}
