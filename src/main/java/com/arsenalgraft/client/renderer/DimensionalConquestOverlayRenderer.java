package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * 巨构战 85% 护界主权者、S2+ 词条精英（脉冲猎手/谐振信标）与 S3+ 征服精英的 3D 维度寄生义体渲染器。
 *
 * <p>优先通过 {@link ClientConquestState#overlayUnit(int)} 读取服务端每 5 tick 同步的稳定状态表
 * （彻底消灭改名蓄力丢失覆层、恢复覆盖词条名与脉冲时钟错位）；战外/创造测试优雅回退到 customName 识别。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class DimensionalConquestOverlayRenderer {

    public enum OverlayKind {
        SOVEREIGN_OVERWORLD,
        SOVEREIGN_NETHER,
        SOVEREIGN_END,
        PULSE_HUNTER,
        RESONANCE_BEACON,
        CONQUEST_ELITE
    }

    public record ResolvedOverlay(OverlayKind kind, boolean charging, boolean exposed, boolean broken) {}

    static final ResourceLocation MECH_CAST = WildAnomalySculptedRenderer.MECH_CAST;
    static final ResourceLocation COPPER_CLAMP = WildAnomalySculptedRenderer.COPPER_CLAMP;
    static final ResourceLocation MAGIC_OBSIDIAN = WildAnomalySculptedRenderer.MAGIC_OBSIDIAN;
    static final ResourceLocation MAGIC_GOLD = WildAnomalySculptedRenderer.MAGIC_GOLD;
    static final ResourceLocation TEX_FACET = WildAnomalySculptedRenderer.TEX_FACET;

    private static final int FULL_BRIGHT = 0x00F000F0;

    private DimensionalConquestOverlayRenderer() {}

    static @Nullable OverlayKind parseKind(String key) {
        if (key == null || key.isEmpty()) return null;
        return switch (key) {
            case "SOVEREIGN_OVERWORLD", "SOVEREIGN" -> OverlayKind.SOVEREIGN_OVERWORLD;
            case "SOVEREIGN_NETHER" -> OverlayKind.SOVEREIGN_NETHER;
            case "SOVEREIGN_END" -> OverlayKind.SOVEREIGN_END;
            case "PULSE_HUNTER" -> OverlayKind.PULSE_HUNTER;
            case "RESONANCE_BEACON" -> OverlayKind.RESONANCE_BEACON;
            case "CONQUEST_ELITE" -> OverlayKind.CONQUEST_ELITE;
            default -> null;
        };
    }

    static @Nullable OverlayKind detectKind(@Nullable Component customName) {
        if (customName == null || !(customName.getContents() instanceof TranslatableContents tc)) {
            return null;
        }
        return switch (tc.getKey()) {
            case "conquest.arsenalgraft.title.sovereign.overworld",
                 "conquest.arsenalgraft.title.sovereign.custom",
                 "conquest.arsenalgraft.unit.boss.charging" -> OverlayKind.SOVEREIGN_OVERWORLD;
            case "conquest.arsenalgraft.title.sovereign.nether" -> OverlayKind.SOVEREIGN_NETHER;
            case "conquest.arsenalgraft.title.sovereign.end" -> OverlayKind.SOVEREIGN_END;
            case "entity.arsenalgraft.conquest_pulse_hunter" -> OverlayKind.PULSE_HUNTER;
            case "entity.arsenalgraft.conquest_resonance_beacon",
                 "entity.arsenalgraft.conquest_resonance_beacon_shield",
                 "entity.arsenalgraft.conquest_resonance_beacon_overload" -> OverlayKind.RESONANCE_BEACON;
            case "conquest.arsenalgraft.unit.elite.charging" -> OverlayKind.CONQUEST_ELITE;
            default -> null;
        };
    }

    static @Nullable ResolvedOverlay resolveOverlay(int entityId, @Nullable Component customName) {
        ClientConquestState.OverlayUnit synced = ClientConquestState.overlayUnit(entityId);
        if (synced != null) {
            OverlayKind kind = parseKind(synced.kind());
            if (kind != null) {
                return new ResolvedOverlay(kind, synced.charging(), synced.exposed(), synced.broken());
            }
        }
        OverlayKind fallback = detectKind(customName);
        if (fallback == null) return null;
        boolean charging = customName != null
                && customName.getContents() instanceof TranslatableContents tc
                && (tc.getKey().equals("conquest.arsenalgraft.unit.boss.charging")
                || tc.getKey().equals("conquest.arsenalgraft.unit.elite.charging"));
        boolean overloaded = isOverloadedBeacon(customName);
        return new ResolvedOverlay(fallback, charging, overloaded, false);
    }

    private static boolean isOverloadedBeacon(@Nullable Component customName) {
        return customName != null
                && customName.getContents() instanceof TranslatableContents tc
                && "entity.arsenalgraft.conquest_resonance_beacon_overload".equals(tc.getKey());
    }

    /** 自适应主体尺度：拒绝小牙签挂件，随真实碰撞盒宽/高平滑放大至 0.90..2.40。 */
    public static float sovereignScale(float w, float h) {
        return Mth.clamp(Math.max(w, h * 0.55F), 0.90F, 2.40F);
    }

    /** 四足宽体生物锚定背部 0.78×h，直立高体锚定肩背 0.68×h。 */
    public static float sovereignMountY(float w, float h) {
        return (w > h * 0.72F) ? h * 0.78F : h * 0.68F;
    }

    /** 脉冲扫描周期相位（0..79）：优先锁步服务端 battleElapsed，战外回退 entity.tickCount。 */
    public static int pulseCycle(int battleElapsed, int entityTickCount) {
        return Math.floorMod(battleElapsed >= 0 ? battleElapsed : entityTickCount, 80);
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (entity.isInvisible() || !entity.isAlive()) return;
        ResolvedOverlay resolved = resolveOverlay(entity.getId(), entity.getCustomName());
        if (resolved == null) return;

        float pt = event.getPartialTick();
        float age = entity.tickCount + pt;
        float bodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
        float w = Math.max(0.5F, entity.getBbWidth());
        float h = Math.max(0.8F, entity.getBbHeight());
        int light = event.getPackedLight();

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        Vector3f normal = new Vector3f();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        switch (resolved.kind()) {
            case SOVEREIGN_OVERWORLD, SOVEREIGN_NETHER, SOVEREIGN_END ->
                    renderSovereign(pose, buffers, light, age, w, h, resolved, normal);
            case PULSE_HUNTER ->
                    renderPulseHunter(pose, buffers, light, age, entity.tickCount, w, h, resolved.broken(), normal);
            case RESONANCE_BEACON ->
                    renderResonanceBeacon(pose, buffers, light, age, w, h,
                            resolved.exposed() || resolved.broken(), normal);
            case CONQUEST_ELITE ->
                    renderConquestElite(pose, buffers, light, age, w, h, resolved.charging(), normal);
        }
        pose.popPose();
    }

    private static void renderSovereign(PoseStack pose, MultiBufferSource buffers, int light,
                                        float age, float w, float h, ResolvedOverlay state, Vector3f normal) {
        OverlayKind kind = state.kind();
        boolean charging = state.charging();
        boolean exposed = state.exposed() || state.broken();

        float scale = sovereignScale(w, h);
        float mountY = sovereignMountY(w, h);
        float spanX = Math.max(w * 0.56F, 0.48F * scale);
        float backZ = -w * 0.36F;
        float outerR = Math.max(1.05F, 0.88F * scale) * (charging ? 0.78F : (exposed ? 1.12F : 1.0F));
        float innerR = Math.max(0.76F, 0.64F * scale) * (charging ? 0.76F : (exposed ? 1.14F : 1.0F));
        float ringY = mountY + 0.52F * scale;
        float ringZ = backZ - 0.18F * scale;

        float leanForward = charging ? 22.0F : 0.0F;
        float splayOut = charging ? 24.0F : (exposed ? 34.0F : 14.0F);
        float outerSpin = age * (charging ? 6.8F : (exposed ? 1.1F : 1.9F));
        float innerSpin = -age * (charging ? 8.5F : (exposed ? 1.5F : 2.8F));
        float ringTiltBias = exposed ? 28.0F : 0.0F;
        float flicker = exposed ? (0.55F + 0.55F * Math.abs(Mth.sin(age * 1.15F)))
                : (charging ? (1.05F + 0.25F * Mth.sin(age * 0.85F)) : (0.90F + 0.16F * Mth.sin(age * 0.22F)));

        // 按维度切换雕塑材质与配色：主世界黑曜石+辉金+青白 / 下界熔炉+精铜+炽橙 / 末地折翼+虚空紫金+炽紫
        ResourceLocation primaryTex = switch (kind) {
            case SOVEREIGN_NETHER -> MECH_CAST;
            default -> MAGIC_OBSIDIAN;
        };
        ResourceLocation secondaryTex = switch (kind) {
            case SOVEREIGN_NETHER -> COPPER_CLAMP;
            default -> MAGIC_GOLD;
        };
        int primaryColor = switch (kind) {
            case SOVEREIGN_OVERWORLD -> 0xFFE2DCF4;
            case SOVEREIGN_NETHER -> 0xFFD8D0CE;
            case SOVEREIGN_END -> 0xFFE8D8FF;
            default -> 0xFFE2DCF4;
        };
        int coreColor = charging ? 0xFFFF3A28
                : (exposed ? 0xFFFFEA66
                : switch (kind) {
                    case SOVEREIGN_NETHER -> 0xFFFF6E24;
                    case SOVEREIGN_END -> 0xFFC87AFF;
                    default -> 0xFF7CF4FF;
                });
        int accentNodeColor = charging ? 0xFFFFE252
                : switch (kind) {
                    case SOVEREIGN_NETHER -> 0xFFFFAE38;
                    case SOVEREIGN_END -> 0xFF5CE6F5;
                    default -> 0xFFFFE28A;
                };

        // Pass 1: 主体双棱柱/熔炉双排汽烟囱/折翼双棱鳍 + 同材质内层逆旋引力环（单趟提交不回切！）
        VertexConsumer primary = buffers.getBuffer(RenderType.entitySolid(primaryTex));
        if (kind == OverlayKind.SOVEREIGN_NETHER) {
            // 下界熔炉双排汽烟囱 + 中央炉体
            box(pose, primary, light, primaryColor, 0.0F, mountY + 0.24F * scale, backZ,
                    0.46F * scale, 0.56F * scale, 0.34F * scale, leanForward * 0.4F, 0.0F, 0.0F, normal);
            for (int side : new int[]{-1, 1}) {
                box(pose, primary, light, primaryColor, side * spanX, mountY + 0.36F * scale, backZ - 0.04F * scale,
                        0.22F * scale, 0.92F * scale, 0.22F * scale, -14.0F + leanForward, 0.0F, side * -splayOut, normal);
            }
        } else if (kind == OverlayKind.SOVEREIGN_END) {
            // 末地紫曜石折翼双棱鳍
            for (int side : new int[]{-1, 1}) {
                float wingX = side * (spanX + (charging ? 0.16F * scale : 0.0F));
                box(pose, primary, light, primaryColor, wingX, mountY + 0.30F * scale, backZ,
                        0.16F * scale, 1.02F * scale, 0.28F * scale, 12.0F + leanForward, 0.0F, side * -(splayOut + 12.0F), normal);
                box(pose, primary, light, 0xFFD2BCEE, wingX + side * 0.22F * scale, mountY + 0.48F * scale, backZ - 0.08F * scale,
                        0.12F * scale, 0.78F * scale, 0.22F * scale, 18.0F + leanForward, 0.0F, side * -(splayOut + 26.0F), normal);
            }
        } else {
            // 主世界黑曜石双棱柱
            for (int side : new int[]{-1, 1}) {
                box(pose, primary, light, primaryColor, side * spanX, mountY + 0.28F * scale, backZ + 0.04F * scale,
                        0.22F * scale, 0.96F * scale, 0.22F * scale, -8.0F + leanForward, 0.0F, side * -splayOut, normal);
            }
        }
        pose.pushPose();
        pose.translate(exposed ? 0.14F * scale : 0.0F, ringY + (exposed ? 0.10F * scale : 0.0F), ringZ - 0.06F * scale);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, primary, light, primaryColor, innerR,
                -12.0F - ringTiltBias, 14.0F + ringTiltBias * 0.5F, innerSpin, 0.054F * scale, false, 0, normal);
        pose.popPose();

        // Pass 2: 辉金/精铜双轴锁环与支撑箍
        VertexConsumer secondary = buffers.getBuffer(RenderType.entitySolid(secondaryTex));
        for (int side : new int[]{-1, 1}) {
            box(pose, secondary, light, 0xFFFFF0C8, side * spanX, mountY + 0.44F * scale, backZ + 0.02F * scale,
                    0.28F * scale, 0.12F * scale, 0.28F * scale, -8.0F + leanForward, 0.0F, side * -splayOut, normal);
        }
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, secondary, light, 0xFFFFFFFF, outerR,
                8.0F + ringTiltBias, -10.0F - ringTiltBias * 0.6F, outerSpin, 0.068F * scale, false, 0, normal);
        pose.popPose();

        // Pass 3: 满亮核心晶体与环节点（三态配色锐利可辨！）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ - 0.03F * scale);
        glowBox(pose, glow, coreColor, 0.0F, 0.0F, 0.0F,
                0.30F * scale * flicker, 0.30F * scale * flicker, 0.30F * scale * flicker,
                45.0F, age * (charging ? 8.0F : 3.0F), 45.0F, normal);
        pose.popPose();
        pose.pushPose();
        pose.translate(0.0F, ringY, ringZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, glow, FULL_BRIGHT, accentNodeColor, outerR,
                8.0F + ringTiltBias, -10.0F - ringTiltBias * 0.6F, outerSpin, 0.11F * scale * flicker, true, 3, normal);
        pose.popPose();
        pose.pushPose();
        pose.translate(exposed ? 0.14F * scale : 0.0F, ringY + (exposed ? 0.10F * scale : 0.0F), ringZ - 0.06F * scale);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        continuousRing(pose, glow, FULL_BRIGHT, coreColor, innerR,
                -12.0F - ringTiltBias, 14.0F + ringTiltBias * 0.5F, innerSpin, 0.095F * scale * flicker, true, 4, normal);
        pose.popPose();
        for (int side : new int[]{-1, 1}) {
            glowBox(pose, glow, accentNodeColor,
                    side * (spanX + 0.08F * scale), mountY + 0.78F * scale, backZ,
                    0.13F * scale * flicker, 0.17F * scale * flicker, 0.13F * scale * flicker,
                    -8.0F + leanForward, 0.0F, side * -splayOut, normal);
        }
    }

    private static void renderPulseHunter(PoseStack pose, MultiBufferSource buffers, int light,
                                          float age, int tickCount, float w, float h, boolean broken, Vector3f normal) {
        int cycle = pulseCycle(ClientConquestState.battleElapsed(), tickCount);
        boolean telegraph = !broken && cycle >= 60;
        float telegraphProgress = telegraph ? Mth.clamp((cycle - 60) / 20.0F, 0.0F, 1.0F) : 0.0F;
        float mountY = h * 0.72F;
        float backZ = -w * 0.40F;
        float spanX = w * 0.54F;
        float finRoll = broken ? 14.0F : (38.0F + 28.0F * telegraphProgress);
        float spin = age * (broken ? 1.0F : (telegraph ? 9.5F : 3.8F));
        float pulse = broken ? 0.52F : (telegraph ? (1.05F + 0.28F * Mth.sin(age * 0.78F)) : (0.92F + 0.12F * Mth.sin(age * 0.22F)));
        float wingRadius = Math.max(0.70F, w * 0.84F) * (broken ? 0.72F : (1.0F + 0.42F * telegraphProgress));
        // 预警期间青环从竖立（90°）平滑放平扩张成水平扫频（0°）！
        float ringTiltX = broken ? 90.0F : Mth.lerp(telegraphProgress, 90.0F, 8.0F);

        // Pass 1: 双侧倾斜铜脉冲感官翼鳍
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        for (int side : new int[]{-1, 1}) {
            box(pose, copper, light, broken ? 0xFFA29688 : 0xFFFFE6C4, side * spanX, mountY + 0.12F, backZ,
                    0.11F, 0.62F, 0.24F, -24.0F, side * -16.0F, side * -finRoll, normal);
        }

        // Pass 2: 铸铁背脊翼梁
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        for (int side : new int[]{-1, 1}) {
            box(pose, cast, light, 0xFFD8E4EE, side * (spanX * 0.74F), mountY, backZ - 0.06F,
                    0.095F, 0.44F, 0.12F, -18.0F, side * -12.0F, side * -(finRoll * 0.74F), normal);
        }

        // Pass 3: 连续 12 边形青蓝相位发光细环
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        int ringColor = broken ? 0xFF3E5A68 : (telegraph ? 0xFFE6FFFF : 0xFF3CE8FF);
        pose.pushPose();
        pose.translate(0.0F, mountY + 0.22F, backZ - 0.12F);
        pose.mulPose(Axis.XP.rotationDegrees(ringTiltX));
        continuousRing(pose, glow, FULL_BRIGHT, ringColor, wingRadius, 0.0F, 0.0F, spin,
                (telegraph ? 0.076F : 0.052F) * pulse, false, 0, normal);
        pose.popPose();
        for (int side : new int[]{-1, 1}) {
            glowBox(pose, glow, broken ? 0xFF42606C : (telegraph ? 0xFFFFFFFF : 0xFF5CEEFF),
                    side * (spanX + 0.18F), mountY + 0.34F, backZ - 0.04F,
                    0.10F * pulse, 0.19F * pulse, 0.10F * pulse, -24.0F, side * -16.0F, side * -finRoll, normal);
        }
    }

    private static void renderConquestElite(PoseStack pose, MultiBufferSource buffers, int light,
                                            float age, float w, float h, boolean charging, Vector3f normal) {
        float shoulderY = (w > h * 0.72F) ? h * 0.76F : h * 0.72F;
        float spanX = w * 0.54F;
        float chestY = h * 0.58F;
        float frontZ = w * 0.42F;
        float pulse = charging ? (1.05F + 0.28F * Mth.sin(age * 0.85F)) : (0.90F + 0.14F * Mth.sin(age * 0.20F));

        // Pass 1: 对称铸铁维度重肩甲
        VertexConsumer cast = buffers.getBuffer(RenderType.entitySolid(MECH_CAST));
        for (int side : new int[]{-1, 1}) {
            box(pose, cast, light, 0xFFDCE6EE, side * spanX, shoulderY, 0.0F,
                    0.22F * Math.max(0.85F, w), 0.26F * Math.max(0.85F, w), 0.38F * Math.max(0.85F, w),
                    0.0F, 0.0F, side * -18.0F, normal);
        }

        // Pass 2: 精铜护边
        VertexConsumer copper = buffers.getBuffer(RenderType.entitySolid(COPPER_CLAMP));
        for (int side : new int[]{-1, 1}) {
            box(pose, copper, light, 0xFFFFE6C4, side * (spanX + 0.04F), shoulderY + 0.10F, 0.0F,
                    0.24F * Math.max(0.85F, w), 0.08F, 0.40F * Math.max(0.85F, w),
                    0.0F, 0.0F, side * -18.0F, normal);
        }

        // Pass 3: 胸前脉冲槽（蓄力急闪亮红/金）
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        int slotCol = charging ? 0xFFFF422E : 0xFFFFAE38;
        glowBox(pose, glow, slotCol, 0.0F, chestY, frontZ,
                0.28F * pulse, 0.10F * pulse, 0.08F, 0.0F, 0.0F, 0.0F, normal);
    }

    private static void renderResonanceBeacon(PoseStack pose, MultiBufferSource buffers, int light,
                                              float age, float w, float h, boolean overloaded, Vector3f normal) {
        float centerY = h * 0.55F;
        float orbitRadius = Math.max(0.72F, w * 0.72F) + (overloaded ? 0.18F : 0.0F);
        float orbitSpeed = overloaded ? 0.13F : 0.048F;
        float pulse = overloaded ? (1.0F + 0.25F * Mth.sin(age * 0.55F)) : (0.90F + 0.12F * Mth.sin(age * 0.18F));

        // Pass 1: 3 枚公转靛紫黑曜岩护盾棱板
        VertexConsumer obsidian = buffers.getBuffer(RenderType.entitySolid(MAGIC_OBSIDIAN));
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * orbitRadius;
            float oz = Mth.sin(a) * orbitRadius;
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            box(pose, obsidian, light, overloaded ? 0xFFBA84CC : 0xFFE2D4FF, ox, oy, oz,
                    0.12F, 0.74F, 0.42F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
        }

        // Pass 2: 护盾棱板辉金包边
        VertexConsumer gold = buffers.getBuffer(RenderType.entitySolid(MAGIC_GOLD));
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * orbitRadius;
            float oz = Mth.sin(a) * orbitRadius;
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            box(pose, gold, light, 0xFFFFF0C8, ox, oy + 0.36F, oz,
                    0.15F, 0.08F, 0.46F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
            box(pose, gold, light, 0xFFFFF0C8, ox, oy - 0.36F, oz,
                    0.15F, 0.08F, 0.46F, 0.0F, -a * Mth.RAD_TO_DEG, overloaded ? 16.0F : 0.0F, normal);
        }

        // Pass 3: 中心紫红共振晶核 + 棱板发光芯
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        int coreColor = overloaded ? 0xFFFF9638 : 0xFFE048B8;
        glowBox(pose, glow, coreColor, 0.0F, h + 0.34F, 0.0F,
                0.24F * pulse, 0.32F * pulse, 0.24F * pulse, 45.0F, age * (overloaded ? 5.0F : 2.2F), 45.0F, normal);
        for (int i = 0; i < 3; i++) {
            float a = age * orbitSpeed + i * (Mth.TWO_PI / 3.0F);
            float ox = Mth.cos(a) * (orbitRadius + 0.02F);
            float oz = Mth.sin(a) * (orbitRadius + 0.02F);
            float oy = centerY + Mth.sin(age * 0.12F + i * 2.1F) * 0.10F;
            glowBox(pose, glow, overloaded ? 0xFFFFB248 : 0xFFD866FF, ox, oy, oz,
                    0.16F * pulse, 0.26F * pulse, 0.14F * pulse, 0.0F, -a * Mth.RAD_TO_DEG, 0.0F, normal);
        }
    }

    private static void continuousRing(PoseStack pose, VertexConsumer vc, int light, int color,
                                       float radius, float tiltZ, float tiltX, float spinDeg,
                                       float thickness, boolean emissiveNodes, int nodeStep, Vector3f normal) {
        int segments = 12;
        float chord = 2.0F * radius * Mth.sin(Mth.PI / segments) * 1.14F;
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(tiltZ));
        pose.mulPose(Axis.XP.rotationDegrees(tiltX));
        pose.mulPose(Axis.YP.rotationDegrees(spinDeg));
        for (int i = 0; i < segments; i++) {
            float angle = i * Mth.TWO_PI / segments;
            float rx = Mth.cos(angle) * radius;
            float rz = Mth.sin(angle) * radius;
            if (emissiveNodes) {
                if (nodeStep > 0 && i % nodeStep == 0) {
                    glowBox(pose, vc, color, rx, 0.0F, rz, thickness, thickness, thickness,
                            0.0F, -angle * Mth.RAD_TO_DEG, 45.0F, normal);
                }
            } else if (light == FULL_BRIGHT) {
                glowBox(pose, vc, color, rx, 0.0F, rz, thickness, thickness, chord,
                        0.0F, -angle * Mth.RAD_TO_DEG, 0.0F, normal);
            } else {
                box(pose, vc, light, color, rx, 0.0F, rz, thickness, thickness, chord,
                        0.0F, -angle * Mth.RAD_TO_DEG, 0.0F, normal);
            }
        }
        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, int light, int color,
                            float x, float y, float z, float sx, float sy, float sz,
                            float rx, float ry, float rz, Vector3f normal) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, light, color, sx, sy, sz, normal);
        pose.popPose();
    }

    private static void glowBox(PoseStack pose, VertexConsumer vc, int color,
                                float x, float y, float z, float sx, float sy, float sz,
                                float rx, float ry, float rz, Vector3f normal) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (rx != 0.0F) pose.mulPose(Axis.XP.rotationDegrees(rx));
        if (ry != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(ry));
        if (rz != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rz));
        CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, color, sx, sy, sz, normal, true);
        pose.popPose();
    }
}
