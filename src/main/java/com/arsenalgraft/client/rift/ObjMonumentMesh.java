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
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 巨构核心雕塑级 OBJ/MTL 网格缓存与分层骨骼动画渲染器。
 *
 * <p>直接从客户端资源包加载 Blender 导出的多部件 {@code .obj/.mtl} 模型，
 * 支持按 {@code o <partName>} 切分动态子部件、解析声明式父子枢轴与动画通道
 * （{@code # rig_part} / {@code # rig_anim}：连续自转、倾摆、液压往复冲压、双峰心脏搏动缩放、自发光呼吸），
 * 同时解析扩展顶点环境光遮蔽（{@code v x y z r g b}）与发光材质标记（{@code Ka >= 0.5}），
 * 预烘焙为紧凑基本类型数组，渲染时零每帧堆分配。</p>
 */
final class ObjMonumentMesh {
    private static final float MIN_AO_CLAMP = 0.34F;
    private static final float TWO_PI = (float) (Math.PI * 2.0D);
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0D);
    private static final String DEFAULT_PART = "root";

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

    /** 兼容入口：以静止相位绘制整座巨构。 */
    static boolean render(RiftRitualRoute.VisualSide side, PoseStack poseStack,
                          MultiBufferSource buffers, int packedLight) {
        return render(side, poseStack, buffers, packedLight, 0.0F, 0.65F, false);
    }

    /**
     * 按当前时间与仪式活跃/危急状态，分层驱动全部动态子部件并绘制整座巨构。
     * 先绘制受光 PBR/原版材质，再绘制满亮自发光材质，确保深度遮挡与辉光层次清晰。
     */
    static boolean render(RiftRitualRoute.VisualSide side, PoseStack poseStack,
                          MultiBufferSource buffers, int packedLight,
                          float timeTicks, float activity, boolean danger) {
        Monument monument = get(side);
        if (monument == null) return false;

        PoseStack.Pose pose = poseStack.last();
        Matrix4f posePosMat = pose.pose();
        Matrix3f poseNormMat = pose.normal();
        boolean pbr = RiftCoreShaders.isPbrReady();

        float clampedActivity = Math.max(0.15F, Math.min(1.5F, activity));
        monument.evaluateTransforms(timeTicks, clampedActivity, danger);

        Matrix4f finalPosMat = monument.finalPosScratch;
        Matrix3f localNormMat = monument.localNormScratch;
        Matrix3f finalNormMat = monument.finalNormScratch;
        Vector3f nScratch = monument.normalVecScratch;

        for (int pass = 0; pass < 2; pass++) {
            boolean wantEmissive = pass == 1;
            for (int pi = 0; pi < monument.parts.length; pi++) {
                PartMesh part = monument.parts[pi];
                if (part.batches.length == 0) continue;

                Matrix4f drawPosMat;
                Matrix3f drawNormMat;
                if (monument.partMoved[pi]) {
                    finalPosMat.set(posePosMat).mul(monument.worldDeltas[pi]);
                    monument.worldDeltas[pi].normal(localNormMat);
                    finalNormMat.set(poseNormMat).mul(localNormMat);
                    drawPosMat = finalPosMat;
                    drawNormMat = finalNormMat;
                } else {
                    drawPosMat = posePosMat;
                    drawNormMat = poseNormMat;
                }

                float glowMul = wantEmissive ? monument.partGlow[pi] : 1.0F;
                for (MaterialBatch batch : part.batches) {
                    if (batch.emissive != wantEmissive || batch.quadCount == 0) continue;
                    RenderType rt = batch.emissive
                            ? RiftVfxRenderTypes.emissiveSolid(batch.texture, false)
                            : (pbr ? RiftVfxRenderTypes.corePbrSolid(batch.texture, false)
                                    : RenderType.entitySolid(batch.texture));
                    VertexConsumer vc = buffers.getBuffer(rt);
                    int light = batch.emissive ? LightTexture.FULL_BRIGHT : packedLight;
                    emitBatch(drawPosMat, drawNormMat, vc, batch, light, glowMul, nScratch);
                }
            }
        }
        return true;
    }

    private static void emitBatch(Matrix4f posMat, Matrix3f normMat, VertexConsumer vc,
                                  MaterialBatch batch, int light, float glowMul, Vector3f nScratch) {
        float[] pos = batch.pos;
        float[] uv = batch.uv;
        float[] norm = batch.norm;
        int[] col = batch.col;
        int vertCount = batch.quadCount * 4;
        boolean scaleColor = batch.emissive && Math.abs(glowMul - 1.0F) > 1e-3F;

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
            if (scaleColor) {
                r = clampByte(Math.round(r * glowMul));
                g = clampByte(Math.round(g * glowMul));
                b = clampByte(Math.round(b * glowMul));
            }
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
        try (Reader reader = new InputStreamReader(opt.get().open(), StandardCharsets.UTF_8)) {
            Monument monument = parseMonument(reader, objId.toString(),
                    mtlFile -> loadMtl(rm, siblingLocation(objId, mtlFile)));
            if (monument == null) {
                ArsenalGraft.LOGGER.warn("Monument OBJ {} produced zero drawable quads", objId);
                return null;
            }
            ArsenalGraft.LOGGER.info(
                    "Loaded sculpted monument OBJ {}: {} parts ({} animated), {} quads (Y=[{}, {}])",
                    objId, monument.parts.length, monument.animatedPartCount(), monument.totalQuads,
                    String.format(Locale.ROOT, "%.2f", monument.minY),
                    String.format(Locale.ROOT, "%.2f", monument.maxY));
            return monument;
        } catch (Exception ex) {
            ArsenalGraft.LOGGER.error("Failed to load sculpted monument OBJ {}", objId, ex);
            return null;
        }
    }

    /** 可脱离 Minecraft 资源管理器独立单测的 OBJ + Rig 解析入口。 */
    static Monument parseMonument(Reader source, String debugName, MtlLoader mtlLoader) throws IOException {
        List<float[]> positions = new ArrayList<>(4096);
        List<int[]> colors = new ArrayList<>(4096);
        List<float[]> texCoords = new ArrayList<>(4096);
        List<float[]> normals = new ArrayList<>(4096);
        Map<String, MaterialSpec> materials = new HashMap<>();
        Map<String, RigDef> rigDefs = new LinkedHashMap<>();
        Map<String, Map<String, BatchBuilder>> partBuilders = new LinkedHashMap<>();

        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        String currentMat = null;
        String currentPart = DEFAULT_PART;

        try (BufferedReader reader = (source instanceof BufferedReader br) ? br : new BufferedReader(source)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("#")) {
                    parseRigComment(line, rigDefs);
                    continue;
                }
                if (line.startsWith("mtllib ")) {
                    String mtlFile = line.substring(7).trim();
                    if (mtlLoader != null && !mtlFile.isEmpty()) {
                        materials.putAll(mtlLoader.load(mtlFile));
                    }
                } else if (line.startsWith("o ")) {
                    String name = line.substring(2).trim();
                    currentPart = name.isEmpty() ? DEFAULT_PART : name;
                    partBuilders.computeIfAbsent(currentPart, ignored -> new LinkedHashMap<>());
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
                    Map<String, BatchBuilder> matMap = partBuilders.computeIfAbsent(
                            currentPart, ignored -> new LinkedHashMap<>());
                    BatchBuilder builder = matMap.computeIfAbsent(currentMat, ignored -> new BatchBuilder(spec));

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

        // 汇总所有部件名（含纯枢轴虚节点 + 实际几何体部件）
        Map<String, MaterialBatch[]> finalizedBatches = new LinkedHashMap<>();
        int totalQuads = 0;
        for (Map.Entry<String, Map<String, BatchBuilder>> entry : partBuilders.entrySet()) {
            List<MaterialBatch> list = new ArrayList<>(entry.getValue().size());
            for (BatchBuilder bb : entry.getValue().values()) {
                MaterialBatch batch = bb.build();
                if (batch.quadCount > 0) {
                    list.add(batch);
                    totalQuads += batch.quadCount;
                }
            }
            if (!list.isEmpty()) {
                finalizedBatches.put(entry.getKey(), list.toArray(MaterialBatch[]::new));
            }
        }
        if (totalQuads == 0) {
            return null;
        }

        List<String> allPartNames = new ArrayList<>();
        for (String rigName : rigDefs.keySet()) {
            if (!allPartNames.contains(rigName)) {
                allPartNames.add(rigName);
            }
        }
        for (String meshName : finalizedBatches.keySet()) {
            if (!allPartNames.contains(meshName)) {
                allPartNames.add(meshName);
            }
        }

        // 拓扑排序，确保任意父节点严格位于子节点之前；遇环路自动断开回退为根节点
        List<String> ordered = topoSortParts(allPartNames, rigDefs, debugName);
        Map<String, Integer> indexOf = new HashMap<>(ordered.size() * 2);
        for (int i = 0; i < ordered.size(); i++) {
            indexOf.put(ordered.get(i), i);
        }

        PartMesh[] parts = new PartMesh[ordered.size()];
        for (int i = 0; i < ordered.size(); i++) {
            String name = ordered.get(i);
            RigDef rig = rigDefs.get(name);
            int parentIdx = -1;
            if (rig != null && rig.parent != null && !rig.parent.isEmpty() && !"none".equalsIgnoreCase(rig.parent)) {
                Integer resolved = indexOf.get(rig.parent);
                if (resolved != null && resolved < i) {
                    parentIdx = resolved;
                }
            }
            float px = rig == null ? 0.0F : rig.px;
            float py = rig == null ? 0.0F : rig.py;
            float pz = rig == null ? 0.0F : rig.pz;
            AnimTrack[] tracks = (rig == null || rig.tracks.isEmpty())
                    ? AnimTrack.EMPTY : rig.tracks.toArray(AnimTrack[]::new);
            MaterialBatch[] batches = finalizedBatches.getOrDefault(name, MaterialBatch.EMPTY);
            parts[i] = new PartMesh(name, parentIdx, px, py, pz, tracks, batches);
        }

        return new Monument(parts, totalQuads,
                Float.isFinite(minY) ? minY : 0.0F,
                Float.isFinite(maxY) ? maxY : 10.0F);
    }

    private static List<String> topoSortParts(List<String> names, Map<String, RigDef> rigDefs, String debugName) {
        List<String> out = new ArrayList<>(names.size());
        Map<String, Integer> state = new HashMap<>(names.size() * 2); // 0=unvisited, 1=visiting, 2=done
        for (String name : names) {
            visitTopo(name, rigDefs, state, out, debugName);
        }
        return out;
    }

    private static void visitTopo(String name, Map<String, RigDef> rigDefs,
                                  Map<String, Integer> state, List<String> out, String debugName) {
        int st = state.getOrDefault(name, 0);
        if (st == 2) return;
        if (st == 1) {
            ArsenalGraft.LOGGER.warn("Cycle detected in OBJ rig hierarchy of {} at part {}", debugName, name);
            return;
        }
        state.put(name, 1);
        RigDef rig = rigDefs.get(name);
        if (rig != null && rig.parent != null && !rig.parent.isEmpty() && !"none".equalsIgnoreCase(rig.parent)) {
            if (rigDefs.containsKey(rig.parent) || state.containsKey(rig.parent)) {
                visitTopo(rig.parent, rigDefs, state, out, debugName);
            }
        }
        state.put(name, 2);
        out.add(name);
    }

    private static void parseRigComment(String line, Map<String, RigDef> rigDefs) {
        if (line.startsWith("# rig_part ")) {
            String[] tok = splitWs(line.substring(11).trim());
            if (tok.length < 1 || tok[0].isEmpty()) return;
            RigDef def = rigDefs.computeIfAbsent(tok[0], RigDef::new);
            for (int i = 1; i < tok.length; i++) {
                int eq = tok[i].indexOf('=');
                if (eq <= 0) continue;
                String k = tok[i].substring(0, eq).toLowerCase(Locale.ROOT);
                String v = tok[i].substring(eq + 1);
                if ("parent".equals(k)) {
                    def.parent = "none".equalsIgnoreCase(v) ? null : v;
                } else if ("pivot".equals(k)) {
                    float[] vec = parseVec3(v, 0.0F, 0.0F, 0.0F);
                    def.px = vec[0];
                    def.py = vec[1];
                    def.pz = vec[2];
                }
            }
        } else if (line.startsWith("# rig_anim ")) {
            String[] tok = splitWs(line.substring(11).trim());
            if (tok.length < 2) return;
            String partName = tok[0];
            AnimKind kind = AnimKind.parse(tok[1]);
            if (kind == null) return;
            RigDef def = rigDefs.computeIfAbsent(partName, RigDef::new);

            float ax = 0.0F, ay = 1.0F, az = 0.0F;
            float speed = 0.0F, amp = 0.0F, freq = 0.25F, phase = 0.0F, bias = 0.0F;
            float minVal = 0.78F, maxVal = 1.0F;
            boolean scaleWithActivity = true;
            WaveShape wave = WaveShape.SINE;

            for (int i = 2; i < tok.length; i++) {
                int eq = tok[i].indexOf('=');
                if (eq <= 0) continue;
                String k = tok[i].substring(0, eq).toLowerCase(Locale.ROOT);
                String v = tok[i].substring(eq + 1);
                switch (k) {
                    case "axis", "scale" -> {
                        float[] vec = parseVec3(v, ax, ay, az);
                        ax = vec[0];
                        ay = vec[1];
                        az = vec[2];
                    }
                    case "speed" -> speed = Float.parseFloat(v);
                    case "amp" -> amp = Float.parseFloat(v);
                    case "freq" -> freq = Float.parseFloat(v);
                    case "phase" -> phase = Float.parseFloat(v);
                    case "bias" -> bias = Float.parseFloat(v);
                    case "min" -> minVal = Float.parseFloat(v);
                    case "max" -> maxVal = Float.parseFloat(v);
                    case "activity" -> scaleWithActivity = !"0".equals(v) && !"false".equalsIgnoreCase(v);
                    case "wave" -> wave = WaveShape.parse(v);
                    default -> { /* 忽略未知扩展键以保证前向兼容 */ }
                }
            }

            if (kind == AnimKind.SPIN || kind == AnimKind.SWAY) {
                float len = (float) Math.sqrt(ax * ax + ay * ay + az * az);
                if (len > 1e-5F) {
                    ax /= len;
                    ay /= len;
                    az /= len;
                } else {
                    ax = 0.0F;
                    ay = 1.0F;
                    az = 0.0F;
                }
            }
            def.tracks.add(new AnimTrack(kind, wave, ax, ay, az, speed, amp, freq, phase, bias,
                    minVal, maxVal, scaleWithActivity));
        }
    }

    private static float[] parseVec3(String raw, float dx, float dy, float dz) {
        String[] parts = raw.split(",");
        if (parts.length < 3) return new float[]{dx, dy, dz};
        return new float[]{
                Float.parseFloat(parts[0]),
                Float.parseFloat(parts[1]),
                Float.parseFloat(parts[2])
        };
    }

    private static Map<String, MaterialSpec> loadMtl(ResourceManager rm, ResourceLocation mtlId) {
        Map<String, MaterialSpec> out = new HashMap<>();
        Optional<Resource> opt = rm.getResource(mtlId);
        if (opt.isEmpty()) {
            ArsenalGraft.LOGGER.warn("Missing monument MTL {}", mtlId);
            return out;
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
        return out;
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
        return clampByte(Math.round(v * 255.0F));
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** 工业液压冲压波形（0..1）：高速猛冲 → 短暂保压撞击 → 稳步液压回缩 → 蓄压待发。 */
    static float pistonWave(float cycle) {
        float p = cycle % 1.0F;
        if (p < 0.0F) p += 1.0F;
        if (p < 0.16F) {
            float u = p / 0.16F;
            return u * u * (3.0F - 2.0F * u);
        }
        if (p < 0.26F) {
            return 1.0F;
        }
        if (p < 0.84F) {
            float u = (p - 0.26F) / 0.58F;
            return 1.0F - (u * u * (3.0F - 2.0F * u));
        }
        return 0.0F;
    }

    /** 真实双峰心电搏动波形（0..1）：主收缩“扑通” + 次瓣膜回弹，随后舒张静息。 */
    static float cardiacWave(float cycle) {
        float p = cycle % 1.0F;
        if (p < 0.0F) p += 1.0F;
        double lub = Math.exp(-Math.pow((p - 0.15D) / 0.058D, 2.0D));
        double dub = Math.exp(-Math.pow((p - 0.34D) / 0.080D, 2.0D)) * 0.62D;
        return (float) Math.min(1.0D, lub + dub);
    }

    static float sampleWave(WaveShape wave, float sec, float freq, float phaseRad) {
        return switch (wave) {
            case SINE -> (float) Math.sin(sec * freq * TWO_PI + phaseRad);
            case PISTON -> pistonWave(sec * freq + phaseRad / TWO_PI);
            case CARDIAC -> cardiacWave(sec * freq + phaseRad / TWO_PI);
        };
    }

    @FunctionalInterface
    interface MtlLoader {
        Map<String, MaterialSpec> load(String mtlFileName);
    }

    record MaterialSpec(ResourceLocation texture, boolean emissive) {}

    enum AnimKind {
        SPIN, SWAY, BOB, PULSE, GLOW;

        static AnimKind parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "spin" -> SPIN;
                case "sway" -> SWAY;
                case "bob", "piston" -> BOB;
                case "pulse", "heartbeat" -> PULSE;
                case "glow" -> GLOW;
                default -> null;
            };
        }
    }

    enum WaveShape {
        SINE, PISTON, CARDIAC;

        static WaveShape parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "piston", "slam" -> PISTON;
                case "cardiac", "heartbeat", "heart" -> CARDIAC;
                default -> SINE;
            };
        }
    }

    record AnimTrack(AnimKind kind, WaveShape wave,
                     float ax, float ay, float az,
                     float speed, float amp, float freq, float phase, float bias,
                     float minVal, float maxVal, boolean scaleWithActivity) {
        static final AnimTrack[] EMPTY = new AnimTrack[0];
    }

    private static final class RigDef {
        final String name;
        String parent;
        float px, py, pz;
        final List<AnimTrack> tracks = new ArrayList<>(2);

        RigDef(String name) {
            this.name = name;
        }
    }

    static final class PartMesh {
        final String name;
        final int parentIndex;
        final float px, py, pz;
        final AnimTrack[] tracks;
        final MaterialBatch[] batches;

        PartMesh(String name, int parentIndex, float px, float py, float pz,
                 AnimTrack[] tracks, MaterialBatch[] batches) {
            this.name = name;
            this.parentIndex = parentIndex;
            this.px = px;
            this.py = py;
            this.pz = pz;
            this.tracks = tracks;
            this.batches = batches;
        }
    }

    static final class Monument {
        final PartMesh[] parts;
        final int totalQuads;
        final float minY;
        final float maxY;

        // 单线程客户端渲染复用工作区，零每帧堆分配
        final Matrix4f[] worldDeltas;
        final boolean[] partMoved;
        final float[] partGlow;
        final Matrix4f localScratch = new Matrix4f();
        final Matrix4f finalPosScratch = new Matrix4f();
        final Matrix3f localNormScratch = new Matrix3f();
        final Matrix3f finalNormScratch = new Matrix3f();
        final Vector3f normalVecScratch = new Vector3f();

        Monument(PartMesh[] parts, int totalQuads, float minY, float maxY) {
            this.parts = parts;
            this.totalQuads = totalQuads;
            this.minY = minY;
            this.maxY = maxY;
            this.worldDeltas = new Matrix4f[parts.length];
            for (int i = 0; i < parts.length; i++) {
                this.worldDeltas[i] = new Matrix4f();
            }
            this.partMoved = new boolean[parts.length];
            this.partGlow = new float[parts.length];
        }

        int animatedPartCount() {
            int count = 0;
            for (PartMesh p : parts) {
                if (p.tracks.length > 0) count++;
            }
            return count;
        }

        void evaluateTransforms(float timeTicks, float activity, boolean danger) {
            float sec = timeTicks * 0.05F;
            float speedMul = danger ? 1.45F : (0.85F + activity * 0.30F);
            float ampMul = danger ? 1.18F : (0.88F + activity * 0.18F);

            for (int i = 0; i < parts.length; i++) {
                PartMesh part = parts[i];
                int parentIdx = part.parentIndex;
                boolean parentMoved = parentIdx >= 0 && partMoved[parentIdx];
                float glowMul = 1.0F;

                if (part.tracks.length == 0) {
                    if (parentMoved) {
                        worldDeltas[i].set(worldDeltas[parentIdx]);
                        partMoved[i] = true;
                    } else {
                        partMoved[i] = false;
                    }
                    partGlow[i] = glowMul;
                    continue;
                }

                float tx = 0.0F, ty = 0.0F, tz = 0.0F;
                float sx = 1.0F, sy = 1.0F, sz = 1.0F;
                boolean hasGeometryTransform = false;

                for (AnimTrack tr : part.tracks) {
                    float tEff = tr.scaleWithActivity ? sec * speedMul : sec;
                    switch (tr.kind) {
                        case BOB -> {
                            float w = sampleWave(tr.wave, tEff, tr.freq, tr.phase);
                            float dist = tr.amp * ampMul * w;
                            tx += tr.ax * dist;
                            ty += tr.ay * dist;
                            tz += tr.az * dist;
                            hasGeometryTransform = true;
                        }
                        case PULSE -> {
                            float w = sampleWave(tr.wave, tEff, tr.freq, tr.phase);
                            float s = ampMul * w;
                            sx *= 1.0F + tr.ax * s;
                            sy *= 1.0F + tr.ay * s;
                            sz *= 1.0F + tr.az * s;
                            hasGeometryTransform = true;
                        }
                        case SPIN, SWAY -> hasGeometryTransform = true;
                        case GLOW -> {
                            float w = sampleWave(tr.wave, tEff, tr.freq, tr.phase);
                            float norm01 = tr.wave == WaveShape.SINE ? (0.5F + 0.5F * w) : w;
                            glowMul *= tr.minVal + (tr.maxVal - tr.minVal) * Math.max(0.0F, Math.min(1.0F, norm01));
                        }
                    }
                }
                partGlow[i] = glowMul;

                if (!hasGeometryTransform) {
                    if (parentMoved) {
                        worldDeltas[i].set(worldDeltas[parentIdx]);
                        partMoved[i] = true;
                    } else {
                        partMoved[i] = false;
                    }
                    continue;
                }

                Matrix4f local = localScratch.identity();
                local.translate(part.px + tx, part.py + ty, part.pz + tz);
                for (AnimTrack tr : part.tracks) {
                    float tEff = tr.scaleWithActivity ? sec * speedMul : sec;
                    if (tr.kind == AnimKind.SPIN) {
                        float deg = tr.phase + tEff * tr.speed;
                        local.rotate(deg * DEG_TO_RAD, tr.ax, tr.ay, tr.az);
                    } else if (tr.kind == AnimKind.SWAY) {
                        float w = sampleWave(tr.wave, tEff, tr.freq, tr.phase);
                        float deg = tr.bias + tr.amp * ampMul * w;
                        local.rotate(deg * DEG_TO_RAD, tr.ax, tr.ay, tr.az);
                    }
                }
                if (sx != 1.0F || sy != 1.0F || sz != 1.0F) {
                    local.scale(sx, sy, sz);
                }
                local.translate(-part.px, -part.py, -part.pz);

                if (parentMoved) {
                    worldDeltas[i].set(worldDeltas[parentIdx]).mul(local);
                } else {
                    worldDeltas[i].set(local);
                }
                partMoved[i] = true;
            }
        }
    }

    record MaterialBatch(ResourceLocation texture, boolean emissive, int quadCount,
                         float[] pos, float[] uv, float[] norm, int[] col) {
        static final MaterialBatch[] EMPTY = new MaterialBatch[0];
    }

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
