package com.arsenalgraft.client.render;

import com.arsenalgraft.client.SandboxClientCache;
import com.arsenalgraft.client.renderer.EnergyRenderTypes;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.realm.RealmMarker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * 门框沙盘上的光点：标记的世界坐标按取样窗精确映射到沙盘平面（不做格心吸附，误差只来自 1 格采样本身），
 * 在对应格的地面上立一根细光柱、柱顶一颗发光珠：自己是青色、其他玩家是琥珀色、重要结构是紫色。
 * 光柱顶高过整张地形的起伏上限，前排地形挡不住；用加色发光渲染状态，不写深度、也不走天气缓冲。
 */
public final class RealmSandboxMarkers {
    private static final int SELF_RGB = 0x9FF7FF;
    private static final int PLAYER_RGB = 0xFFC766;
    private static final int STRUCTURE_RGB = 0xC490FF;
    private static final float CORE_WIDTH = 0.013f;
    private static final Vector3f DOT_A = new Vector3f();
    private static final Vector3f DOT_B = new Vector3f();
    private static final Vector3f DOT_C = new Vector3f();
    private static final Vector3f DOT_D = new Vector3f();
    private static int drawn;

    private RealmSandboxMarkers() {}

    /** 最近一次门框渲染里真的画出去的光点数（实机断言「光点确实画在门框里」用）。 */
    public static int drawn() { return drawn; }

    static void reset() { drawn = 0; }

    /** 标记的世界 X → 沙盘局部 X（0 在取样窗中心，右为＋）。 */
    public static float localX(SandboxClientCache.Snapshot snapshot, double worldX) {
        return RealmSandboxMesh.localX(snapshot, worldX);
    }

    /** 标记的世界 Z → 沙盘局部 Z（沙盘平面自身的纵向坐标，与地形同一条换算）。 */
    public static float localZ(SandboxClientCache.Snapshot snapshot, double worldZ) {
        return RealmSandboxMesh.localZ(snapshot, worldZ);
    }

    static void render(PoseStack pose, MultiBufferSource buffers, SandboxClientCache.Snapshot snapshot,
                       RealmSandboxMesh.Mesh mesh, float time) {
        List<RealmMarker> markers = snapshot.markers();
        if (markers.isEmpty()) return;
        Matrix4f matrix = pose.last().pose();
        VertexConsumer glow = buffers.getBuffer(EnergyRenderTypes.GLOW);
        float pulse = 1f + 0.10f * (float) Math.sin(time * 0.12f);
        for (RealmMarker marker : markers) {
            int cellX = Math.floorDiv(marker.x() - snapshot.originX(), snapshot.step());
            int cellZ = Math.floorDiv(marker.z() - snapshot.originZ(), snapshot.step());
            if (cellX < 0 || cellZ < 0 || cellX >= snapshot.size() || cellZ >= snapshot.size()) continue;
            float x = localX(snapshot, marker.x());
            float z = localZ(snapshot, marker.z());
            float ground = mesh.topAt(cellX, cellZ) + 0.02f;
            var color = EnergyVfxPrimitives.argb(rgb(marker.kind()));
            float dot = switch (marker.kind()) {
                case SELF -> 0.055f;
                case PLAYER -> 0.048f;
                case STRUCTURE -> 0.042f;
            } * pulse;
            float top = Math.max(ground + 0.34f, mesh.relief() + dot + 0.06f);
            float lift = top - 0.04f - ground;
            column(matrix, glow, x, ground, z, lift, dot, color,
                    marker.kind() == RealmMarker.Kind.SELF ? 0.46f : 0.36f);
            EnergyVfxPrimitives.quad(matrix, glow,
                    DOT_A.set(x - dot, top, z), DOT_B.set(x, top + dot, z),
                    DOT_C.set(x + dot, top, z), DOT_D.set(x, top - dot, z), color, 0.78f);
            halo(matrix, glow, x, top, z, dot * 2.4f, color, 0.20f);
            EnergyVfxPrimitives.quad(matrix, glow,
                    DOT_A.set(x - dot * 2.3f, ground, z), DOT_B.set(x, ground + dot * 0.55f, z),
                    DOT_C.set(x + dot * 2.3f, ground, z), DOT_D.set(x, ground - dot * 0.55f, z),
                    color, 0.16f);
            drawn++;
        }
    }

    /** 上细下粗的锥形光柱：底宽顶窄，读起来像从地面往上打的能量，而不是一根等宽的棍子。 */
    private static void column(Matrix4f matrix, VertexConsumer glow, float x, float ground, float z, float lift,
                               float dot, EnergyVfxPrimitives.GlowColor color, float alpha) {
        float base = CORE_WIDTH * 1.9f;
        float tip = CORE_WIDTH * 0.55f;
        float top = ground + lift;
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x - base, ground, z), new Vector3f(x + base, ground, z),
                new Vector3f(x + tip, top, z), new Vector3f(x - tip, top, z), color, alpha * 0.55f);
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x, ground, z - base), new Vector3f(x, ground, z + base),
                new Vector3f(x, top, z + tip), new Vector3f(x, top, z - tip), color, alpha * 0.55f);
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x - tip, ground, z), new Vector3f(x + tip, ground, z),
                new Vector3f(x + tip * 0.4f, top, z), new Vector3f(x - tip * 0.4f, top, z), color, alpha);
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x, ground, z - tip), new Vector3f(x, ground, z + tip),
                new Vector3f(x, top, z + tip * 0.4f), new Vector3f(x, top, z - tip * 0.4f), color, alpha);
        EnergyVfxPrimitives.spark(matrix, glow, x, ground + dot * 0.6f, z, color, alpha * 0.5f, dot * 1.6f);
    }

    /** 柱顶光点外面的一圈菱形光晕：正面看是四片薄光，让光点在远处也能被一眼找到。 */
    private static void halo(Matrix4f matrix, VertexConsumer glow, float x, float y, float z, float radius,
                             EnergyVfxPrimitives.GlowColor color, float alpha) {
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x - radius, y, z), new Vector3f(x, y + radius, z),
                new Vector3f(x + radius, y, z), new Vector3f(x, y - radius, z), color, alpha);
        EnergyVfxPrimitives.quad(matrix, glow,
                new Vector3f(x, y, z - radius), new Vector3f(x, y + radius, z),
                new Vector3f(x, y, z + radius), new Vector3f(x, y - radius, z), color, alpha);
    }

    private static int rgb(RealmMarker.Kind kind) {
        return switch (kind) {
            case SELF -> SELF_RGB;
            case PLAYER -> PLAYER_RGB;
            case STRUCTURE -> STRUCTURE_RGB;
        };
    }
}
