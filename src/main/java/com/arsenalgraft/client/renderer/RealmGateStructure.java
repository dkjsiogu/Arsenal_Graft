package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.render.RealmSandboxMesh;
import com.arsenalgraft.realm.GateStyle;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * 界门的骨架与三套流派：门框不是砌起来的石头，而是一台把另一个世界夹在中间的「改造」装置。
 *
 * <p>公共骨架始终在场——两级底座、两根厚夹爪、外侧扶壁与门楣下的叠涩托石，用暗合金配钢线脚，
 * 靠「厚截面、深进深、阶梯收分」立住体量，再把视线让给门里的沙盘。真正随身体变的是三套流派层：
 * 机械侧是铆接钢板塔、外露液压台柱与正面交叉桁架，血肉侧是环抱门洞的骨肋、肌腱与嵌在肋间的心肌腔，
 * 魔法侧是贴框悬浮的符石面板、外环亮片与浮页。三层的存在感由业主身上三侧改造的比例连续决定
 * （不是三选一），改造总件数再决定纹样与能量答满的程度。</p>
 *
 * <p>所有流派构件都排在门框前平面附近（z ≥ −0.20）或门洞两侧，绝不探进门内沙盘所占的那块空间里，
 * 否则会与沙盘互相穿插。</p>
 */
final class RealmGateStructure {
    static final float OPENING_HALF = RealmSandboxMesh.OPENING_WIDTH * 0.5f;
    static final float OPENING_TOP = RealmSandboxMesh.OPENING_HEIGHT;
    static final float INNER = OPENING_HALF + 0.04f;

    private static final float BASE_BOTTOM = -0.52f;
    private static final float SILL_TOP = 0.14f;
    private static final float CROWN_BOTTOM = 2.94f;
    private static final float CROWN_TOP = 3.38f;
    private static final float JAW_CENTRE = INNER + 0.23f;
    private static final float JAW_WIDTH = 0.46f;
    private static final float WING = 3.42f;
    private static final float FRONT = 0.42f;
    private static final float BACK = -0.86f;
    private static final float MID_Z = (FRONT + BACK) * 0.5f;
    private static final float DEPTH = FRONT - BACK;
    private static final float RIB_BACK = 0.06f;
    private static final float RIB_FRONT = 0.40f;
    private static final float PIPE_Z = 0.44f;
    private static final float RAM_Z = 0.60f;
    private static final float HALO_Z = 0.74f;

    private static final ResourceLocation PLATED = gate("plated_hull");
    private static final ResourceLocation PISTON = gate("piston_body");
    private static final ResourceLocation RIB = gate("rib_bone");
    private static final ResourceLocation SINEW = gate("sinew");
    private static final ResourceLocation MYOCARDIUM = gate("myocardium");
    private static final ResourceLocation RUNE_BAND = gate("rune_band");
    private static final ResourceLocation STEEL = conquest("machined_steel");
    private static final ResourceLocation CAST = conquest("cast_alloy");
    private static final ResourceLocation DARK = conquest("dark_alloy");
    private static final ResourceLocation BRASS = conquest("aged_brass");
    private static final ResourceLocation COPPER = conquest("pressure_copper");
    private static final ResourceLocation HEAT = conquest("thermal_emitter");
    private static final ResourceLocation MEMBRANE = conquest("living_membrane");
    private static final ResourceLocation ARTERY = conquest("arterial_wall");
    private static final ResourceLocation BONE = conquest("aged_bone");
    private static final ResourceLocation ICHOR = conquest("ichor");
    private static final ResourceLocation INLAY = conquest("ritual_inlay");
    private static final ResourceLocation FACET = core("glowing_facet");
    private static final ResourceLocation PAGE = core("floating_page_runes");

    private static final int NEUTRAL_ACCENT = 0xB6F2E4;
    private static final int GLOW_LIGHT = RealmGateShell.FULL_BRIGHT;
    private static final int HEAT_TINT = 0xFFFB9D4C;
    private static final int MECHANICAL_TINT = 0xFFD2D9DE;
    private static final int FLESH_TINT = 0xFFE8D2CC;
    private static final int MAGIC_TINT = 0xFFD6CDF6;
    private static final int DARK_TINT = 0xFF98A1AA;
    private static final int BRIGHT = 0xFFF2F2F2;
    /** 发光件（符石面板、浮页、外环亮片）的亮度基准：它们自己发光，不该跟着「出现度」被压暗。 */
    private static final float EMISSIVE = 1.06f;

    private RealmGateStructure() {}

    /** 一帧的流派配比：三个权重都归一化到 0-1，{@code degree} 是改造度。 */
    static final class Style {
        final float mechanical;
        final float magic;
        final float flesh;
        final float degree;
        final int accent;

        private Style(float mechanical, float magic, float flesh, float degree, int accent) {
            this.mechanical = mechanical;
            this.magic = magic;
            this.flesh = flesh;
            this.degree = degree;
            this.accent = accent;
        }

        static Style of(int packed) {
            float mechanical = GateStyle.mechanicalWeight(packed) / 255f;
            float magic = GateStyle.magicWeight(packed) / 255f;
            float flesh = GateStyle.fleshWeight(packed) / 255f;
            float degree = GateStyle.degree(packed) / 255f;
            float charged = Math.min(1f, GateStyle.grafts(packed) / 4f);
            int accent = blend(NEUTRAL_ACCENT, mixed(mechanical, magic, flesh), charged);
            return new Style(mechanical, magic, flesh, degree, accent);
        }
    }

    /** 三套流派这一帧各自提交了多少个构件（验收用它证明门框真的分了三套，而不是换了个颜色）。 */
    static final class Parts {
        int mechanical;
        int flesh;
        int magic;
    }

    /** 公共骨架：两级底座、厚夹爪、外侧扶壁与门楣下的叠涩托石——体量全在这里。 */
    static void armature(PoseStack pose, MultiBufferSource buffers, int light, float grow) {
        part(pose, buffers, DARK, light, DARK_TINT, 0.86f, 0f, BASE_BOTTOM, MID_Z,
                WING * 2f, 0.36f, DEPTH + 0.04f, grow, 0.05f, 0.6f);
        part(pose, buffers, CAST, light, DARK_TINT, 1.02f, 0f, BASE_BOTTOM + 0.36f, MID_Z,
                WING * 2f - 0.24f, 0.22f, DEPTH - 0.14f, grow, 0.05f, 0.7f);
        part(pose, buffers, STEEL, light, BRIGHT, 1.10f, 0f, SILL_TOP - 0.08f, MID_Z,
                WING * 2f - 0.36f, 0.08f, DEPTH - 0.20f, grow, 0.05f, 0.8f);
        part(pose, buffers, BRASS, light, 0xFFE6C68C, 1.0f, 0f, SILL_TOP - 0.16f, FRONT - 0.03f,
                WING * 2f - 0.70f, 0.07f, 0.06f, grow, 0.05f, 1f);
        for (int side = -1; side <= 1; side += 2) {
            part(pose, buffers, CAST, light, DARK_TINT, 0.98f, side * JAW_CENTRE, BASE_BOTTOM + 0.38f, MID_Z,
                    JAW_WIDTH, CROWN_BOTTOM - BASE_BOTTOM - 0.46f, DEPTH - 0.10f, grow, 0.05f, 0.75f);
            part(pose, buffers, STEEL, light, BRIGHT, 1.12f, side * (INNER + 0.02f), BASE_BOTTOM + 0.44f, MID_Z,
                    0.06f, CROWN_BOTTOM - BASE_BOTTOM - 0.62f, DEPTH - 0.20f, grow, 0.05f, 0.85f);
            part(pose, buffers, CAST, light, DARK_TINT, 0.92f, side * (INNER - 0.02f), BASE_BOTTOM + 0.42f, 0.02f,
                    0.05f, OPENING_TOP - BASE_BOTTOM - 0.52f, 0.46f, grow, 0.05f, 0.9f);
            part(pose, buffers, CAST, light, DARK_TINT, 1.0f, side * 2.66f, BASE_BOTTOM + 0.36f, MID_Z,
                    0.30f, 1.32f, DEPTH - 0.24f, grow, 0.05f, 0.7f);
            part(pose, buffers, CAST, light, DARK_TINT, 1.04f, side * 2.62f, 1.68f, MID_Z,
                    0.24f, 1.04f, DEPTH - 0.30f, grow, 0.05f, 0.7f);
            part(pose, buffers, CAST, light, DARK_TINT, 1.06f, side * 2.58f, 2.72f, MID_Z,
                    0.18f, 0.24f, DEPTH - 0.36f, grow, 0.05f, 0.7f);
            part(pose, buffers, BRASS, light, 0xFFE0C182, 1.02f, side * 2.64f, 1.30f, MID_Z,
                    0.32f, 0.07f, DEPTH - 0.22f, grow, 0.05f, 0.9f);
            part(pose, buffers, BRASS, light, 0xFFE0C182, 1.02f, side * 2.60f, 2.40f, MID_Z,
                    0.26f, 0.06f, DEPTH - 0.28f, grow, 0.05f, 0.9f);
            part(pose, buffers, DARK, light, DARK_TINT, 0.90f, side * (INNER + 0.33f), 2.44f, MID_Z,
                    0.66f, 0.16f, DEPTH - 0.12f, grow, 0.05f, 0.6f);
            part(pose, buffers, CAST, light, DARK_TINT, 1.00f, side * (INNER + 0.22f), 2.60f, MID_Z,
                    0.44f, 0.16f, DEPTH - 0.16f, grow, 0.05f, 0.6f);
            part(pose, buffers, DARK, light, DARK_TINT, 1.06f, side * (INNER + 0.13f), 2.76f, MID_Z,
                    0.26f, 0.16f, DEPTH - 0.20f, grow, 0.05f, 0.6f);
            part(pose, buffers, STEEL, light, BRIGHT, 1.06f, side * 2.98f, BASE_BOTTOM + 0.52f, FRONT - 0.05f,
                    0.09f, 2.34f, 0.06f, grow, 0.05f, 0.9f);
            for (int socket = 0; socket < 3; socket++) {
                part(pose, buffers, BRASS, light, 0xFFE0C182, 1.04f, side * 2.98f, 0.52f + socket * 0.86f, FRONT - 0.03f,
                        0.26f, 0.26f, 0.09f, grow, 0.05f, 1f);
                part(pose, buffers, DARK, light, DARK_TINT, 0.70f, side * 2.98f, 0.59f + socket * 0.86f, FRONT,
                        0.13f, 0.13f, 0.07f, grow, 0.05f, 1f);
            }
        }
        part(pose, buffers, CAST, light, DARK_TINT, 1.00f, 0f, CROWN_BOTTOM, MID_Z,
                WING * 2f, CROWN_TOP - CROWN_BOTTOM - 0.12f, DEPTH, grow, 0.05f, 0.65f);
        part(pose, buffers, STEEL, light, BRIGHT, 1.12f, 0f, CROWN_TOP - 0.12f, MID_Z,
                WING * 2f + 0.12f, 0.12f, DEPTH + 0.08f, grow, 0.05f, 0.7f);
        part(pose, buffers, CAST, light, DARK_TINT, 1.08f, 0f, CROWN_BOTTOM + 0.04f, FRONT - 0.01f,
                0.56f, 0.30f, 0.08f, grow, 0.05f, 1f);
        for (int bolt = -3; bolt <= 3; bolt++) {
            if (bolt == 0) continue;
            part(pose, buffers, BRASS, light, 0xFFE6C68C, 1.04f, bolt * 0.92f, CROWN_BOTTOM + 0.08f, FRONT - 0.01f,
                    0.13f, 0.13f, 0.06f, grow, 0.05f, 1f);
        }
    }

    /** 机械侧：外侧铆接钢板塔、正面交叉桁架、外露液压台柱、底部热排与门楣上的压力表。 */
    static void mechanical(PoseStack pose, MultiBufferSource buffers, int light, Style style, float grow,
                           float progress, float time, Parts parts) {
        float weight = style.mechanical;
        if (weight <= 0.02f) return;
        float heat = 0.55f + 0.45f * (float) Math.sin(time * 0.06f);
        float stroke = Mth.clamp(progress, 0f, 1f) * 0.34f;
        for (int side = -1; side <= 1; side += 2) {
            for (int plate = 0; plate < 3; plate++) {
                float appear = ramp(weight, 0.02f + plate * 0.30f, 0.14f);
                if (appear <= 0.02f) continue;
                float floor = BASE_BOTTOM + 0.44f + plate * 1.02f;
                part(pose, buffers, PLATED, light, MECHANICAL_TINT, appear, side * 2.98f, floor, MID_Z,
                        0.84f, 0.94f, DEPTH - 0.28f, grow, 0.05f, 0.62f);
                part(pose, buffers, STEEL, light, BRIGHT, appear, side * 2.98f, floor + 0.94f, MID_Z,
                        0.90f, 0.06f, DEPTH - 0.22f, grow, 0.05f, 0.7f);
                for (int bolt = 0; bolt < 2; bolt++) {
                    part(pose, buffers, BRASS, light, 0xFFE6C68C, appear, side * (2.72f + bolt * 0.52f), floor + 0.72f,
                            FRONT - 0.05f, 0.15f, 0.15f, 0.07f, grow, 0.05f, 1f);
                    parts.mechanical++;
                }
                parts.mechanical++;
            }
            float truss = ramp(weight, 0.30f, 0.18f);
            if (truss > 0.02f) {
                for (int diagonal = -1; diagonal <= 1; diagonal += 2) {
                    partRot(pose, buffers, STEEL, light, MECHANICAL_TINT, truss, side * 2.98f, 1.52f, FRONT - 0.02f,
                            0f, 0f, diagonal * 23f, 0.17f, 2.90f, 0.22f, grow, 0.05f, 0.7f);
                    parts.mechanical++;
                }
            }
            for (int ram = 0; ram < 2; ram++) {
                float appear = ramp(weight, 0.14f + ram * 0.34f, 0.16f);
                if (appear <= 0.02f) continue;
                float x = side * (ram == 0 ? 2.34f : 2.72f);
                float body = ram == 0 ? 0.30f : 1.62f;
                part(pose, buffers, PISTON, light, MECHANICAL_TINT, appear, x, body, RAM_Z,
                        0.28f, 0.92f, 0.28f, grow, 0.05f, 0.9f);
                part(pose, buffers, STEEL, light, BRIGHT, appear, x, body + 0.16f, RAM_Z,
                        0.32f, 0.09f, 0.32f, grow, 0.05f, 1f);
                part(pose, buffers, STEEL, light, BRIGHT, appear, x, body + 0.68f, RAM_Z,
                        0.32f, 0.09f, 0.32f, grow, 0.05f, 1f);
                part(pose, buffers, STEEL, light, BRIGHT, appear, x, body + 0.92f, RAM_Z,
                        0.15f, 0.26f + stroke, 0.16f, grow, 0.05f, 1f);
                part(pose, buffers, BRASS, light, 0xFFE0C182, appear, x, body + 1.08f + stroke, RAM_Z,
                        0.34f, 0.12f, 0.34f, grow, 0.05f, 1f);
                parts.mechanical += 5;
            }
            float vent = ramp(weight, 0.10f, 0.16f);
            if (vent > 0.02f) {
                for (int slat = 0; slat < 3; slat++) {
                    part(pose, buffers, HEAT, GLOW_LIGHT, HEAT_TINT, vent * (0.45f + 0.55f * heat),
                            side * (2.30f + slat * 0.46f), BASE_BOTTOM + 0.14f, FRONT - 0.02f,
                            0.36f, 0.18f, 0.06f, grow, 0.05f, 1f);
                    part(pose, buffers, COPPER, light, MECHANICAL_TINT, vent, side * (2.30f + slat * 0.46f),
                            BASE_BOTTOM + 0.32f, FRONT - 0.03f, 0.42f, 0.06f, 0.07f, grow, 0.05f, 1f);
                    parts.mechanical += 2;
                }
            }
            float pipe = ramp(weight, 0.20f, 0.20f) * (0.5f + 0.5f * style.degree);
            if (pipe > 0.02f) {
                part(pose, buffers, COPPER, light, MECHANICAL_TINT, pipe, side * (INNER + 0.16f), 0.30f, PIPE_Z,
                        0.11f, 2.30f * pipe, 0.11f, grow, 0.05f, 1f);
                parts.mechanical++;
            }
        }
        float dial = ramp(weight, 0.56f, 0.18f);
        if (dial > 0.02f) {
            for (int side = -1; side <= 1; side += 2) {
                part(pose, buffers, BRASS, light, 0xFFE6CC94, dial, side * 1.42f, CROWN_BOTTOM + 0.06f, FRONT,
                        0.42f, 0.26f, 0.08f, grow, 0.05f, 1f);
                partRot(pose, buffers, STEEL, GLOW_LIGHT, HEAT_TINT, dial * (0.5f + 0.5f * heat), side * 1.42f,
                        CROWN_BOTTOM + 0.12f, FRONT + 0.06f, 0f, 0f, 26f * side, 0.05f, 0.22f, 0.05f, grow, 0.05f, 1f);
                parts.mechanical += 2;
            }
        }
    }

    /**
     * 机械侧的二级细节：一套外露的铜管路——立管沿钢板塔前面爬上去，段间横管接回塔身，弯头压在两处转角。
     *
     * <p>管路的长度与弯头数量随改造度增长：一件改造时只有一段短立管，答满时爬到门楣下并多出一路横跨管。
     * 排布刻意让开交叉桁架（z＝{@code FRONT}−0.02）与液压台柱（x 2.34／2.72），避免构件互相穿插。</p>
     */
    static void mechanicalPlumbing(PoseStack pose, MultiBufferSource buffers, int light, Style style,
                                   float grow, Parts parts) {
        float weight = style.mechanical;
        float pipe = ramp(weight, 0.30f, 0.20f);
        if (pipe <= 0.02f) return;
        float reach = 0.55f + 0.45f * style.degree;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 3.26f;
            part(pose, buffers, COPPER, light, MECHANICAL_TINT, pipe * reach, x, BASE_BOTTOM + 0.52f, PIPE_Z,
                    0.14f, 2.60f * reach, 0.14f, grow, 0.05f, 1f);
            part(pose, buffers, BRASS, light, 0xFFE6C68C, pipe, x, BASE_BOTTOM + 0.52f, PIPE_Z,
                    0.19f, 0.09f, 0.19f, grow, 0.05f, 1f);
            parts.mechanical += 2;
            for (int joint = 0; joint < 2; joint++) {
                float appear = ramp(weight, 0.34f + joint * 0.22f, 0.16f);
                if (appear <= 0.02f) continue;
                float y = BASE_BOTTOM + 0.94f + joint * 1.06f;
                part(pose, buffers, COPPER, light, MECHANICAL_TINT, appear, x - side * 0.14f, y, PIPE_Z,
                        0.30f, 0.12f, 0.12f, grow, 0.05f, 1f);
                part(pose, buffers, BRASS, light, 0xFFE6C68C, appear, x - side * 0.30f, y, PIPE_Z,
                        0.10f, 0.16f, 0.16f, grow, 0.05f, 1f);
                parts.mechanical += 2;
            }
        }
        float cross = ramp(weight, 0.62f, 0.18f);
        if (cross > 0.02f) {
            part(pose, buffers, COPPER, light, MECHANICAL_TINT, cross, 0f, CROWN_BOTTOM - 0.24f, PIPE_Z,
                    6.52f, 0.12f, 0.12f, grow, 0.05f, 1f);
            for (int side = -1; side <= 1; side += 2) {
                part(pose, buffers, BRASS, light, 0xFFE6C68C, cross, side * 1.10f, CROWN_BOTTOM - 0.24f, PIPE_Z,
                        0.11f, 0.17f, 0.17f, grow, 0.05f, 1f);
                parts.mechanical++;
            }
            parts.mechanical++;
        }
    }

    /** 血肉侧：三对环抱门洞的骨肋（前后两层）、肌腱、肋间的心肌腔，以及沿夹爪正面上行的动脉。 */
    static void flesh(PoseStack pose, MultiBufferSource buffers, int light, Style style, float grow,
                      float progress, float time, Parts parts) {
        float weight = style.flesh;
        if (weight <= 0.02f) return;
        float beat = 1f + 0.05f * heartbeat(time);
        for (int side = -1; side <= 1; side += 2) {
            for (int rib = 0; rib < 3; rib++) {
                float appear = ramp(weight, 0.02f + rib * 0.30f, 0.16f);
                if (appear <= 0.02f) continue;
                float startX = side * (3.26f - rib * 0.06f);
                float startY = 0.16f + rib * 0.14f;
                float endX = side * (2.34f - rib * 0.44f);
                float endY = 2.68f - rib * 0.10f;
                float controlX = side * (2.92f - rib * 0.10f);
                float controlY = (startY + endY) * 0.5f + 0.30f;
                for (int layer = 0; layer < 2; layer++) {
                    float z = layer == 0 ? RIB_BACK : RIB_FRONT;
                    float scale = layer == 0 ? 1f : 0.86f;
                    float previousX = startX;
                    float previousY = startY;
                    for (int step = 1; step <= 5; step++) {
                        float t = step / 5f;
                        float x = quadratic(startX, controlX, endX, t);
                        float y = quadratic(startY, controlY, endY, t);
                        float dx = x - previousX;
                        float dy = y - previousY;
                        float length = (float) Math.sqrt(dx * dx + dy * dy) * 1.20f;
                        float roll = (float) Math.toDegrees(Math.atan2(-dx, dy));
                        partRot(pose, buffers, RIB, light, FLESH_TINT, appear, (x + previousX) * 0.5f,
                                (y + previousY) * 0.5f, z, 0f, side * 6f, roll,
                                0.32f * scale, length, 0.34f * scale, grow, 0.04f, 0.85f);
                        previousX = x;
                        previousY = y;
                        parts.flesh++;
                    }
                    part(pose, buffers, BONE, light, 0xFFF0E4C8, appear, endX, endY - 0.12f, z,
                            0.36f * scale, 0.34f, 0.38f * scale, grow, 0.04f, 1f);
                    parts.flesh++;
                }
                float sinew = ramp(weight, 0.24f, 0.20f);
                if (sinew > 0.02f) {
                    partRot(pose, buffers, SINEW, light, FLESH_TINT, sinew, side * 2.96f, 1.02f + rib * 0.42f,
                            RIB_FRONT + 0.20f, 0f, side * 10f, side * 34f, 0.15f, 1.90f, 0.24f, grow, 0.04f, 0.9f);
                    parts.flesh++;
                }
            }
            float artery = ramp(weight, 0.10f, 0.18f);
            if (artery > 0.02f) {
                part(pose, buffers, ARTERY, light, FLESH_TINT, artery, side * (INNER + 0.14f), 0.62f, PIPE_Z,
                        0.17f, 2.16f, 0.17f, grow, 0.04f, 1f);
                partRot(pose, buffers, ARTERY, light, FLESH_TINT, artery, side * (INNER + 0.14f), 1.70f, PIPE_Z + 0.02f,
                        0f, 0f, side * 8f, 0.19f, 0.70f, 0.19f, grow, 0.04f, 1f);
                parts.flesh += 2;
            }
            float lining = ramp(weight, 0.06f, 0.18f);
            if (lining > 0.02f) {
                part(pose, buffers, MEMBRANE, light, FLESH_TINT, lining * beat, side * (INNER - 0.01f), 0.30f, 0.06f,
                        0.03f, 2.34f, 0.44f, grow, 0.04f, 1f);
                parts.flesh++;
            }
        }
        float chamber = ramp(weight, 0.08f, 0.18f);
        if (chamber > 0.02f) {
            part(pose, buffers, MYOCARDIUM, light, FLESH_TINT, chamber * beat, -2.92f, 0.92f, 0.34f,
                    0.86f * beat, 0.72f * beat, 0.54f, grow, 0.04f, 1f);
            part(pose, buffers, MYOCARDIUM, light, FLESH_TINT, chamber * beat, -2.86f, 1.54f, 0.30f,
                    0.62f, 0.42f * beat, 0.44f, grow, 0.04f, 1f);
            part(pose, buffers, MEMBRANE, light, FLESH_TINT, chamber * beat, -3.18f, 1.16f, 0.36f,
                    0.36f, 0.78f * beat, 0.40f, grow, 0.04f, 1f);
            part(pose, buffers, ARTERY, light, FLESH_TINT, chamber, -2.92f, 1.86f, 0.34f,
                    0.20f, 0.44f, 0.20f, grow, 0.04f, 1f);
            part(pose, buffers, ARTERY, light, FLESH_TINT, chamber, -2.62f, 1.72f, 0.30f,
                    0.16f, 0.60f, 0.16f, grow, 0.04f, 1f);
            part(pose, buffers, ICHOR, light, 0xFFC8D24A, chamber, -2.92f, 0.56f, 0.40f,
                    0.30f, 0.22f, 0.24f, grow, 0.04f, 1f);
            parts.flesh += 6;
        }
        fleshBridge(pose, buffers, light, style, grow, time, parts);
    }

    /**
     * 血肉侧的二级细节：右侧一面小一号的心肌腔，以及横跨门楣、把两侧腔体连起来的血管桥。
     *
     * <p>右侧腔体刻意比左侧小（重量仍在左），但整体不再是一边有一边空——这是对「左右重量不均」那条已知取舍的收口。
     * 血管桥挂得比门楣低、贴着门框前平面，搏动与两侧腔体同一条心跳曲线。</p>
     */
    private static void fleshBridge(PoseStack pose, MultiBufferSource buffers, int light, Style style,
                                    float grow, float time, Parts parts) {
        float weight = style.flesh;
        float beat = 1f + 0.05f * heartbeat(time);
        float mirror = ramp(weight, 0.18f, 0.22f);
        if (mirror > 0.02f) {
            part(pose, buffers, MYOCARDIUM, light, FLESH_TINT, mirror * beat, 2.94f, 1.06f, 0.34f,
                    0.62f * beat, 0.52f * beat, 0.44f, grow, 0.04f, 1f);
            part(pose, buffers, MEMBRANE, light, FLESH_TINT, mirror * beat, 3.16f, 1.24f, 0.36f,
                    0.26f, 0.54f * beat, 0.32f, grow, 0.04f, 1f);
            part(pose, buffers, ARTERY, light, FLESH_TINT, mirror, 2.92f, 1.52f, 0.34f,
                    0.16f, 0.36f, 0.16f, grow, 0.04f, 1f);
            part(pose, buffers, ICHOR, light, 0xFFC8D24A, mirror, 2.86f, 0.72f, 0.40f,
                    0.22f, 0.18f, 0.20f, grow, 0.04f, 1f);
            parts.flesh += 4;
        }
        float bridge = ramp(weight, 0.34f, 0.20f);
        if (bridge > 0.02f) {
            part(pose, buffers, ARTERY, light, FLESH_TINT, bridge * beat, 0f, CROWN_BOTTOM - 0.42f, 0.24f,
                    5.04f, 0.16f * beat, 0.16f, grow, 0.05f, 1f);
            for (int side = -1; side <= 1; side += 2) {
                part(pose, buffers, SINEW, light, FLESH_TINT, bridge, side * 2.42f, CROWN_BOTTOM - 0.70f, 0.26f,
                        0.10f, 0.42f, 0.22f, grow, 0.05f, 0.9f);
                parts.flesh++;
            }
            parts.flesh++;
        }
    }

    /** 魔法侧：贴着门框升起的一圈符石面板、外环亮片、浮页与门楣上的聚焦晶片。 */
    static void magic(PoseStack pose, MultiBufferSource buffers, int light, Style style, float grow,
                      float progress, float time, Parts parts) {
        float weight = style.magic;
        if (weight <= 0.02f) return;
        int panels = 6 + Math.round(weight * 5f);
        for (int index = 0; index < panels; index++) {
            float appear = ramp(weight, 0.02f + index * 0.07f, 0.14f);
            if (appear <= 0.02f) continue;
            float t = (index + 0.5f) / panels;
            float x = archX(t);
            float y = archY(t);
            float tangentX = archX(t + 0.015f) - archX(t - 0.015f);
            float tangentY = archY(t + 0.015f) - archY(t - 0.015f);
            float tilt = (float) Math.toDegrees(Math.atan2(-tangentX, tangentY));
            float bob = 0.04f * (float) Math.sin(time * 0.045f + index * 1.7f);
            float assemble = 1f - Mth.clamp(progress, 0f, 1f);
            float drift = assemble * 0.85f;
            float z = 0.10f + (float) Math.sin(time * 0.02f + index * 0.8f) * 0.06f;
            partRot(pose, buffers, RUNE_BAND, GLOW_LIGHT, MAGIC_TINT, appear, x + Math.signum(x) * drift * 0.6f,
                    y + bob + drift * 0.30f, z, 0f, 0f, tilt, 0.50f, 0.56f, 0.09f, 1f, 0f, 1f);
            partRot(pose, buffers, INLAY, GLOW_LIGHT, MAGIC_TINT, appear * 0.9f, x + Math.signum(x) * drift * 0.6f,
                    y + bob + drift * 0.30f, z + 0.05f, 0f, 0f, tilt, 0.30f, 0.34f, 0.03f, 1f, 0f, 1f);
            parts.magic += 2;
        }
        int shards = 9 + Math.round(weight * 4f);
        for (int index = 0; index < shards; index++) {
            float appear = ramp(weight, 0.02f + index * 0.05f, 0.12f);
            if (appear <= 0.02f) continue;
            double angle = Math.PI * 2d * index / shards + time * 0.030d;
            float x = (float) Math.cos(angle) * 3.92f;
            float y = 1.62f + (float) Math.sin(angle) * 1.52f;
            float size = 0.34f + 0.12f * weight;
            partRot(pose, buffers, FACET, GLOW_LIGHT, MAGIC_TINT, appear, x, y, HALO_Z,
                    0f, 0f, (float) Math.toDegrees(angle), size, size, 0.05f, 1f, 0f, 1f);
            parts.magic++;
        }
        for (int page = 0; page < 3; page++) {
            float appear = ramp(weight, 0.12f + page * 0.12f, 0.14f);
            if (appear <= 0.02f) continue;
            float phase = (time * 0.008f + page * 0.31f) % 1f;
            float y = 0.70f + phase * 2.35f;
            float sway = (float) Math.sin(time * 0.03f + page * 2.1f);
            float x = sway * 2.05f * (page % 2 == 0 ? 1f : -1f);
            partRot(pose, buffers, PAGE, GLOW_LIGHT, MAGIC_TINT, appear, x, y, 0.30f,
                    0f, 0f, 12f * sway, 0.48f, 0.38f, 0.03f, 1f, 0f, 1f);
            parts.magic++;
        }
        float lens = ramp(weight, 0.30f, 0.20f);
        if (lens > 0.02f) {
            partRot(pose, buffers, FACET, GLOW_LIGHT, MAGIC_TINT, lens, 0f, CROWN_BOTTOM + 0.19f, FRONT + 0.05f,
                    0f, 0f, 45f, 0.34f, 0.34f, 0.05f, grow, 0.05f, 1f);
            parts.magic++;
        }
        magicTracery(pose, buffers, light, style, grow, time, parts);
    }

    /**
     * 魔法侧的二级细节：套在外环里面的一圈小亮片，反向绕行、椭圆更扁，与外环一起把门框读成一个球壳。
     *
     * <p>夹在符石面板（z≈0.10）与外环（z＝{@code HALO_Z}）之间，因此正面看有前后两层，侧看能读出深度；
     * 片数随魔法权重增长，未就绪时同样跟着整环往门框上收拢。</p>
     */
    private static void magicTracery(PoseStack pose, MultiBufferSource buffers, int light, Style style,
                                     float grow, float time, Parts parts) {
        float weight = style.magic;
        int shards = 5 + Math.round(weight * 4f);
        for (int index = 0; index < shards; index++) {
            float appear = ramp(weight, 0.06f + index * 0.06f, 0.14f);
            if (appear <= 0.02f) continue;
            double angle = -Math.PI * 2d * index / shards + time * 0.018d;
            float size = 0.16f + 0.05f * weight;
            float x = (float) Math.cos(angle) * 2.90f;
            float y = 1.62f + (float) Math.sin(angle) * 1.06f;
            partRot(pose, buffers, INLAY, GLOW_LIGHT, MAGIC_TINT, appear, x, y, 0.42f,
                    0f, 0f, (float) Math.toDegrees(angle) + 45f, size, size, 0.04f, 1f, 0f, 1f);
            parts.magic++;
        }
    }

    /** 三套流派共用的能量细节：热排的火光、动脉里上行的血光、符石面板与外环的呼吸。 */
    static void glowDetails(Matrix4f matrix, VertexConsumer glow, Style style, float time, float progress) {
        float mechanical = style.mechanical;
        float flesh = style.flesh;
        float magic = style.magic;
        if (mechanical > 0.02f) {
            float heat = 0.5f + 0.5f * (float) Math.sin(time * 0.06f);
            for (int side = -1; side <= 1; side += 2) {
                for (int slat = 0; slat < 3; slat++) {
                    EnergyVfxPrimitives.spark(matrix, glow, side * (2.30f + slat * 0.46f), BASE_BOTTOM + 0.23f,
                            FRONT + 0.02f, EnergyVfxPrimitives.argb(0xFFB25A), mechanical * heat * 0.26f, 0.06f);
                }
                if (progress < 1f) {
                    for (int mark = 0; mark < 3; mark++) {
                        float lit = Mth.clamp(progress * 3f - mark, 0f, 1f);
                        if (lit <= 0.02f) continue;
                        EnergyVfxPrimitives.spark(matrix, glow, side * 2.98f, BASE_BOTTOM + 0.60f + mark * 1.02f,
                                FRONT + 0.06f, EnergyVfxPrimitives.argb(0xFFC77A), lit * mechanical * 0.40f, 0.07f);
                    }
                }
            }
        }
        if (flesh > 0.02f) {
            float beat = Math.max(0f, heartbeat(time));
            for (int side = -1; side <= 1; side += 2) {
                for (int bead = 0; bead < 4; bead++) {
                    float phase = (time * 0.020f + bead * 0.25f) % 1f;
                    EnergyVfxPrimitives.spark(matrix, glow, side * (INNER + 0.14f), 0.62f + phase * 2.16f, PIPE_Z + 0.09f,
                            EnergyVfxPrimitives.argb(0xFF7A86), flesh * (0.22f + 0.32f * beat), 0.05f);
                }
            }
            EnergyVfxPrimitives.spark(matrix, glow, -2.92f, 1.32f, 0.62f,
                    EnergyVfxPrimitives.argb(0xFF5A6A), flesh * (0.20f + 0.45f * beat), 0.11f);
            for (int drip = 0; drip < 3; drip++) {
                float fall = (time * 0.012f + drip * 0.33f) % 1f;
                EnergyVfxPrimitives.spark(matrix, glow, -2.92f + drip * 0.30f, 0.58f - fall * 0.42f, 0.52f,
                        EnergyVfxPrimitives.argb(0xC8D24A), flesh * (1f - fall) * 0.28f, 0.035f);
            }
            float mirror = ramp(flesh, 0.18f, 0.22f);
            if (mirror > 0.02f) {
                EnergyVfxPrimitives.spark(matrix, glow, 2.94f, 1.24f, 0.62f,
                        EnergyVfxPrimitives.argb(0xFF5A6A), mirror * (0.20f + 0.45f * beat), 0.09f);
            }
            float bridge = ramp(flesh, 0.34f, 0.20f);
            if (bridge > 0.02f) {
                for (int bead = 0; bead < 5; bead++) {
                    float t = (time * 0.026f + bead * 0.20f) % 1f;
                    EnergyVfxPrimitives.spark(matrix, glow, -2.40f + t * 4.80f, CROWN_BOTTOM - 0.42f, 0.34f,
                            EnergyVfxPrimitives.argb(0xFF7A86), bridge * (0.18f + 0.34f * beat), 0.05f);
                }
            }
        }
        if (magic > 0.02f) {
            int panels = 6 + Math.round(magic * 5f);
            for (int index = 0; index < panels; index++) {
                float appear = ramp(magic, 0.02f + index * 0.07f, 0.14f);
                if (appear <= 0.02f) continue;
                float t = (index + 0.5f) / panels;
                float breath = 0.55f + 0.45f * (float) Math.sin(time * 0.05f + index * 1.1f);
                EnergyVfxPrimitives.spark(matrix, glow, archX(t), archY(t), 0.22f,
                        EnergyVfxPrimitives.argb(0xC9B4FF), appear * breath * 0.34f, 0.08f);
            }
            int shards = 9 + Math.round(magic * 4f);
            for (int index = 0; index < shards; index += 3) {
                double angle = Math.PI * 2d * index / shards + time * 0.030d;
                EnergyVfxPrimitives.spark(matrix, glow, (float) Math.cos(angle) * 3.92f,
                        1.62f + (float) Math.sin(angle) * 1.52f, HALO_Z,
                        EnergyVfxPrimitives.argb(0xB7A6FF), magic * 0.24f, 0.09f);
            }
            int tracery = 5 + Math.round(magic * 4f);
            for (int index = 0; index < tracery; index += 2) {
                float appear = ramp(magic, 0.06f + index * 0.06f, 0.14f);
                if (appear <= 0.02f) continue;
                double angle = -Math.PI * 2d * index / tracery + time * 0.018d;
                EnergyVfxPrimitives.spark(matrix, glow, (float) Math.cos(angle) * 3.04f,
                        1.62f + (float) Math.sin(angle) * 1.16f, 0.48f,
                        EnergyVfxPrimitives.argb(0xD8CBFF), appear * 0.22f, 0.06f);
            }
        }
    }

    /** 符石面板的路径：贴着夹爪与托石外侧升起，翻过门楣上方再落回另一侧，塔尖高出门楣。 */
    private static float archX(float t) {
        if (t < 0.22f) return -2.68f;
        if (t < 0.40f) return quadratic(-2.68f, -2.68f, -1.32f, (t - 0.22f) / 0.18f);
        if (t < 0.60f) return quadratic(-1.32f, 0f, 1.32f, (t - 0.40f) / 0.20f);
        if (t < 0.78f) return quadratic(1.32f, 2.68f, 2.68f, (t - 0.60f) / 0.18f);
        return 2.68f;
    }

    private static float archY(float t) {
        if (t < 0.22f) return 0.36f + t / 0.22f * 1.98f;
        if (t < 0.40f) return quadratic(2.34f, 3.18f, 3.46f, (t - 0.22f) / 0.18f);
        if (t < 0.60f) return quadratic(3.46f, 3.88f, 3.46f, (t - 0.40f) / 0.20f);
        if (t < 0.78f) return quadratic(3.46f, 3.18f, 2.34f, (t - 0.60f) / 0.18f);
        return 2.34f - (t - 0.78f) / 0.22f * 1.98f;
    }

    private static float quadratic(float start, float control, float end, float t) {
        float inverse = 1f - t;
        return inverse * inverse * start + 2f * inverse * t * control + t * t * end;
    }

    /** 心跳：两下快收缩再休息，血肉侧的开合与动脉光都挂在这条曲线上。 */
    private static float heartbeat(float time) {
        float phase = time % 42f / 42f;
        float first = (float) Math.exp(-Math.pow((phase - 0.10f) / 0.07f, 2d));
        float second = 0.55f * (float) Math.exp(-Math.pow((phase - 0.26f) / 0.09f, 2d));
        return first + second;
    }

    private static float ramp(float weight, float from, float span) {
        return Mth.clamp((weight - from) / Math.max(0.0001f, span), 0f, 1f);
    }

    private static float scale(float grow, float floor, float k) {
        return Mth.clamp((grow - floor * k) * 3.2f, 0f, 1f);
    }

    private static void part(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture, int light,
                             int tint, float shade, float x, float floor, float z,
                             float width, float height, float depth, float grow, float k, float uvScale) {
        float factor = scale(grow, floor, k);
        if (factor <= 0.02f) return;
        RealmGateShell.box(pose, buffers, texture, light, tint, shade, x, floor + height * factor * 0.5f, z,
                width * factor, height * factor, depth, uvScale);
    }

    private static void partRot(PoseStack pose, MultiBufferSource buffers, ResourceLocation texture, int light,
                                int tint, float shade, float x, float y, float z,
                                float pitch, float yaw, float roll,
                                float width, float height, float depth, float grow, float k, float uvScale) {
        float factor = scale(grow, y, k);
        if (factor <= 0.02f) return;
        // 出现度只决定几何大小，不决定亮度：乘上去会让发光件变成一块黑石板（符石盘就是这么黑的）。
        float brightness = Mth.lerp(factor, shade, Math.max(shade, EMISSIVE));
        RealmGateShell.boxRot(pose, buffers, texture, light, tint, brightness, x, y, z, pitch, yaw, roll,
                width, height, depth, uvScale);
    }

    private static int mixed(float mechanical, float magic, float flesh) {
        float total = mechanical + magic + flesh;
        if (total <= 0.0001f) return NEUTRAL_ACCENT;
        return blend(blend(RiftRitualRoute.MECHANICAL.accentColor(), RiftRitualRoute.MAGIC.accentColor(),
                        magic / total),
                RiftRitualRoute.FLESH.accentColor(), flesh / total);
    }

    static int blend(int from, int to, float amount) {
        float mix = Mth.clamp(amount, 0f, 1f);
        int red = Math.round(Mth.lerp(mix, (from >> 16) & 0xFF, (to >> 16) & 0xFF));
        int green = Math.round(Mth.lerp(mix, (from >> 8) & 0xFF, (to >> 8) & 0xFF));
        int blue = Math.round(Mth.lerp(mix, from & 0xFF, to & 0xFF));
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static ResourceLocation gate(String name) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/realm_gate/" + name + ".png");
    }

    private static ResourceLocation conquest(String name) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/conquest/" + name + ".png");
    }

    private static ResourceLocation core(String name) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/" + name + ".png");
    }
}
