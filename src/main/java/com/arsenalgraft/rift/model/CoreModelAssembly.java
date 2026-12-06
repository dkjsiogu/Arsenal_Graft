package com.arsenalgraft.rift.model;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.CoreLayout;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 原模型和连接结构等比成长，表面精细件保持玩家尺度。 */
public final class CoreModelAssembly {
    public static final int REVISION = 2;
    public static final float PASSAGE_HEIGHT = 12;
    private static final Map<Key, CoreModelAssembly> CACHE = new ConcurrentHashMap<>();

    private final float scale;
    private final float shiftX;
    private final float shiftY;
    private final float shiftZ;
    private final List<CoreModelAsset.Part> original;
    private final List<CoreModelAsset.Part> additions;
    private final CoreModelGeometry geometry;
    private final int height;

    private CoreModelAssembly(CoreLayout layout) {
        var source = CoreModelAsset.original(layout.route());
        AABB bounds = CoreModelGeometry.bounds(source);
        scale = (float) (layout.bodyWidth() / Math.max(bounds.getXsize(), bounds.getZsize()));
        shiftX = (float) (-(bounds.minX + bounds.maxX) / 2 * scale);
        shiftY = (float) (PASSAGE_HEIGHT - bounds.minY * scale);
        shiftZ = (float) (-(bounds.minZ + bounds.maxZ) / 2 * scale);
        original = source.stream().map(part -> part.transform(scale, shiftX, shiftY, shiftZ)).toList();
        List<CoreModelAsset.Part> extra = new ArrayList<>();
        var details = new CoreDetailBuilder(extra, scale, shiftX, shiftY, shiftZ, layout.route() == RiftRitualRoute.MAGIC);
        switch (layout.route()) {
            case FLESH -> FleshCoreDetails.build(details);
            case MECHANICAL -> MechanicalCoreDetails.build(details);
            case MAGIC -> MagicCoreDetails.build(details);
        }
        supports(layout, extra);
        surfaceDetails(layout, extra);
        additions = List.copyOf(extra);
        List<CoreModelAsset.Part> all = new ArrayList<>(original);
        all.addAll(additions);
        geometry = new CoreModelGeometry(all);
        // 魔法冠冕和光晕有原程序网格，预览预算同时包含这一层。
        double dynamicMargin = layout.route() == RiftRitualRoute.MAGIC ? scale * 1.5 : scale * 0.2;
        height = (int) Math.ceil(geometry.bounds().maxY + dynamicMargin + 1);
    }

    /** 缓存只有三路线、六阶段和两种顶高共 36 种规范化几何。 */
    public static CoreModelAssembly of(CoreLayout layout) {
        return CACHE.computeIfAbsent(new Key(layout.route(), layout.stage(), layout.lowCeiling()),
                ignored -> new CoreModelAssembly(layout));
    }

    public float scale() { return scale; }
    public float shiftX() { return shiftX; }
    public float shiftY() { return shiftY; }
    public float shiftZ() { return shiftZ; }
    public int height() { return height; }
    public List<CoreModelAsset.Part> original() { return original; }
    public List<CoreModelAsset.Part> additions() { return additions; }
    public CoreModelGeometry geometry() { return geometry; }

    private void supports(CoreLayout layout, List<CoreModelAsset.Part> out) {
        // S2 仍使用初阶占地，落地支撑要留在外围道路的内沿之内。
        float half = Math.min(layout.bodyWidth() / 2f, layout.width() / 2f - 8);
        switch (layout.route()) {
            case MECHANICAL -> {
                splitLandingStruts(layout, out);
                for (var foot : original) {
                    if (!foot.group().equals("world anchor pressure feet") || foot.fullBright()
                            || CoreModelGeometry.bounds(List.of(foot)).minY > PASSAGE_HEIGHT + scale * 0.4
                            || Math.abs(foot.x()) < 4.5 || Math.abs(foot.z()) < 4.5) continue;
                    float width = Math.max(2.0f, Math.min(3.6f, foot.sx() * 0.42f));
                    float depth = Math.max(2.0f, Math.min(3.6f, foot.sz() * 0.42f));
                    float innerLimitX = layout.width() / 2f - 12 - (width + 1.0f) / 2;
                    float innerLimitZ = layout.width() / 2f - 12 - (depth + 1.0f) / 2;
                    if (Math.abs(foot.x()) > innerLimitX || Math.abs(foot.z()) > innerLimitZ) {
                        float endX = Math.copySign(Math.min(Math.abs(foot.x()), innerLimitX), foot.x());
                        float endZ = Math.copySign(Math.min(Math.abs(foot.z()), innerLimitZ), foot.z());
                        float elbowY = PASSAGE_HEIGHT + Math.max(width, depth);
                        out.add(beam("pressure foot extension", "iron_dark", endX, 1.35f, endZ,
                                endX, elbowY, endZ, Math.min(width, depth)));
                        out.add(beam("pressure foot brace", "steel", endX, elbowY, endZ,
                                foot.x(), foot.y(), foot.z(), Math.min(width, depth)));
                        out.add(part("pressure foot sole", "steel", false, false,
                                endX, 1.35f, endZ, width + 1.0f, 0.7f, depth + 1.0f));
                        for (float y : new float[]{3.2f, 6.6f, 10.0f}) {
                            out.add(part("pressure foot collar", "brass", false, false,
                                    endX, y, endZ, width + 0.35f, 0.36f, depth + 0.35f));
                        }
                        continue;
                    }
                    float top = foot.y();
                    out.add(part("pressure foot extension", "iron_dark", false, false,
                            foot.x(), (top + 1) / 2, foot.z(), width, top - 1, depth));
                    out.add(part("pressure foot sole", "steel", false, false,
                            foot.x(), 1.35f, foot.z(), width + 1.0f, 0.7f, depth + 1.0f));
                    for (float y = 3; y < top; y += 3) {
                        out.add(part("pressure foot collar", "brass", false, false,
                                foot.x(), y, foot.z(), width + 0.35f, 0.32f, depth + 0.35f));
                    }
                }
            }
            case FLESH -> {
                for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
                    float width = 2.6f + layout.stage() * 0.34f;
                    out.add(beam("root descent", "bio_vein", x * half * 0.78f, 1.2f, z * half * 0.68f,
                            x * half * 0.50f, PASSAGE_HEIGHT + scale * 0.45f, z * half * 0.42f, width));
                    out.add(beam("root branching", "bio_dark", x * half * 0.80f, 1.15f, z * half * 0.38f,
                            x * half * 0.63f, 5.2f, z * half * 0.54f, width * 0.72f));
                    out.add(part("root knuckle", "bone", false, false,
                            x * half * 0.77f, 1.85f, z * half * 0.64f, width + 1.1f, 1.0f, width + 1.1f));
                }
            }
            case MAGIC -> {
                for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
                    float px = x * half * 0.77f, pz = z * half * 0.77f;
                    out.add(part("ground rune socket", "arcane_dark", false, true,
                            px, 1.28f, pz, 4.2f, 0.55f, 4.2f));
                    out.add(part("ground rune inset", "magic_echo", true, true,
                            px, 1.60f, pz, 3.6f, 0.08f, 3.6f));
                    out.add(part("suspended rune tether", "magic_flow", true, true,
                            px, 6.2f, pz, 0.16f, 9.2f, 0.16f));
                }
            }
        }
    }

    /** 主夹持脚分叉跨过东西道路，承力连续且不以实体堵住原有通路。 */
    private void splitLandingStruts(CoreLayout layout, List<CoreModelAsset.Part> out) {
        for (var foot : original) {
            if (!(foot.group().equals("world anchor pressure feet") || foot.group().equals("rear load bearing arms and pistons"))
                    || foot.sx() < scale * 1.6f || foot.sy() > scale * .60f
                    || foot.y() > PASSAGE_HEIGHT + scale * 1.4f) continue;
            float width = Math.min(4.2f, 2.2f + layout.stage() * .32f);
            float innerLimit = layout.width() / 2f - 12 - (width + 1.0f) / 2;
            float endX = Math.copySign(Math.min(Math.abs(foot.x()), innerLimit), foot.x());
            float lastZ = Float.NaN;
            for (int side : new int[]{-1, 1}) {
                float endZ = Math.abs(foot.z()) < 8 + width ? side * (7 + width) : foot.z() + side * 2;
                endZ = Math.copySign(Math.min(Math.abs(endZ), innerLimit), endZ);
                if (endZ == lastZ) continue;
                lastZ = endZ;
                float elbowY = PASSAGE_HEIGHT + width;
                out.add(beam("split load strut", "iron_dark", endX, 1.35f, endZ,
                        endX, elbowY, endZ, width));
                out.add(beam("split load shoulder", "steel", endX, elbowY, endZ,
                        foot.x(), foot.y() - foot.sy() * .25f, foot.z(), width));
                out.add(part("split load sole", "steel", false, false,
                        endX, 1.35f, endZ, width + 1.0f, .70f, width + 1.0f));
                for (float y : new float[]{3.4f, 6.8f, 10.2f}) {
                    out.add(part("split load collar", "brass", false, false,
                            endX, y, endZ, width + 0.35f, 0.36f, width + 0.35f));
                }
            }
        }
    }

    private void surfaceDetails(CoreLayout layout, List<CoreModelAsset.Part> out) {
        int panels = 6 + layout.stage() * 2;
        float minimumWidth = layout.route() == RiftRitualRoute.MECHANICAL ? 2.5f : 1.25f;
        original.stream().filter(part -> !part.fullBright() && !part.material().equals("glass")
                        && part.sx() >= minimumWidth && part.sy() >= 2.5 && part.sz() >= 0.4)
                .sorted(Comparator.comparingDouble((CoreModelAsset.Part part) -> part.sx() * part.sy()).reversed())
                .limit(panels).forEach(panel -> {
                    switch (layout.route()) {
                        case MECHANICAL -> {
                            if ((panel.material().equals("iron") || panel.material().equals("steel"))
                                    && panel.sx() >= 3.2 && panel.sy() >= 5) {
                                float panelWidth = panel.sx() * .55f;
                                out.add(onFace(panel, "inspection recess", "iron_dark", false,
                                        0, 0, panelWidth, panel.sy() * .57f, .08f));
                                int slats = Math.min(9, Math.max(3, (int) (panel.sy() / 2.2f)));
                                for (int row = 0; row < slats; row++) {
                                    float y = (row / (float) (slats - 1) - .5f) * panel.sy() * .46f;
                                    out.add(onFace(panel, "inspection louver", "steel", false,
                                            0, y, panelWidth * .92f, .18f, .26f));
                                }
                                out.add(onFace(panel, "inspection latch", "brass", false,
                                        panelWidth * .41f, 0, .23f, .88f, .34f));
                            }
                            int rows = Math.min(8, Math.max(2, (int) (panel.sy() / 2.4f)));
                            for (int side : new int[]{-1, 1}) for (int row = 0; row < rows; row++) {
                                float y = (row / (float) (rows - 1) - 0.5f) * (panel.sy() - 0.7f);
                                out.add(onFace(panel, "secondary rivets", "steel", false,
                                        side * (panel.sx() / 2 - 0.3f), y, 0.18f, 0.18f, 0.09f));
                                if (row < rows - 1) out.add(onFace(panel, "panel seam", "shadow", false,
                                        0, y + 0.25f, panel.sx() - 0.6f, 0.045f, 0.02f));
                            }
                        }
                        case FLESH -> {
                            out.add(onFace(panel, "secondary capillary", "bio_vein", false,
                                    0, 0, 0.09f, panel.sy() * 0.86f, 0.04f));
                            int scars = Math.min(7, 2 + layout.stage());
                            for (int i = 0; i < scars; i++) {
                                float y = (i / (float) scars - 0.45f) * panel.sy() * 0.8f;
                                out.add(onFace(panel, "fine scar stitch", "bone", false,
                                        0, y, 0.34f, 0.055f, 0.07f));
                            }
                        }
                        case MAGIC -> {
                            out.add(onFace(panel, "secondary rune channel", "magic_flow", true,
                                    0, 0, 0.07f, panel.sy() * 0.74f, 0.025f));
                            for (int i = 0; i < 3 + layout.stage(); i++) {
                                float y = (i / (float) (3 + layout.stage()) - 0.45f) * panel.sy() * 0.7f;
                                out.add(onFace(panel, "secondary rune teeth", "magic_echo", true,
                                        (i % 2 == 0 ? -1 : 1) * 0.12f, y, 0.32f, 0.07f, 0.03f));
                            }
                        }
                    }
                });
    }

    private static CoreModelAsset.Part onFace(CoreModelAsset.Part parent, String group, String material,
                                              boolean glow, float x, float y, float sx, float sy, float sz) {
        Vector3f offset = new Vector3f(x, y, parent.sz() / 2 + sz / 2 + 0.025f);
        new Matrix3f().rotationYXZ((float) Math.toRadians(parent.yaw()),
                (float) Math.toRadians(parent.pitch()), (float) Math.toRadians(parent.roll())).transform(offset);
        return new CoreModelAsset.Part(group, material, null, Set.of("added_detail"), glow, parent.modular(),
                parent.x() + offset.x, parent.y() + offset.y, parent.z() + offset.z,
                sx, sy, sz, parent.pitch(), parent.yaw(), parent.roll());
    }

    private static CoreModelAsset.Part part(String group, String material, boolean glow, boolean modular,
                                            float x, float y, float z, float sx, float sy, float sz) {
        return new CoreModelAsset.Part(group, material, null, Set.of("added_structure"), glow, modular,
                x, y, z, sx, sy, sz, 0, 0, 0);
    }

    private static CoreModelAsset.Part beam(String group, String material, float ax, float ay, float az,
                                            float bx, float by, float bz, float width) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new CoreModelAsset.Part(group, material, null, Set.of("added_structure", "round_tube"), false, false,
                (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2, width, length, width,
                (float) Math.toDegrees(Math.acos(dy / length)), (float) Math.toDegrees(Math.atan2(dx, dz)), 0);
    }

    private record Key(RiftRitualRoute route, int stage, boolean lowCeiling) {}
}
