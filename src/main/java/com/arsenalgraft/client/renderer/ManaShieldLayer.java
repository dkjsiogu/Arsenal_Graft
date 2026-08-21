package com.arsenalgraft.client.renderer;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.capability.RemotePlayerModifications;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 魔力护盾渲染层——玩家受击时由 mana_shield 效果触发,在玩家周围渲染
 * 半透明发光护盾(六边形/蜂窝状能量场)。
 *
 * <p>渲染分两层:
 * <ol>
 *   <li><b>内层发光</b>:靠近身体的半透明弧面,使用 ADDITIVE 叠加,颜色随 mana_ratio 变化</li>
 *   <li><b>外层网格</b>:略大的六边形网格,使用 TRANSLUCENT 透明度,在受击瞬间闪烁</li>
 * </ol>
 * 护盾强度(alpha/半径/闪烁)由服务端下发的 mana_shield_absorb 事件驱动。
 */
public class ManaShieldLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    /** 护盾状态:玩家 UUID → 当前护盾强度(0..1,0=透明/无盾) + 闪烁计时。 */
    private static final Map<UUID, ShieldState> SHIELD_STATES = new HashMap<>();

    private static final float SHIELD_RADIUS = 0.55F;      // 略大于玩家碰撞箱
    private static final float SHIELD_HEIGHT = 1.6F;        // 从脚到胸
    private static final int FLASH_TICKS = 6;               // 受击闪白持续时间
    private static final float DOME_RINGS = 5;              // 穹顶环数
    private static final float DOME_SEGMENTS = 12;          // 每环分段数

    /** 护盾颜色:紫晶色(魔法侧主色)。 */
    private static final float R = 0.6F, G = 0.2F, B = 0.8F;  // 紫晶色
    private static final float FLASH_R = 1.0F, FLASH_G = 1.0F, FLASH_B = 1.0F;  // 闪白

    public ManaShieldLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    public static void clear() {
        SHIELD_STATES.clear();
    }

    /**
     * 服务端 mana_shield 效果回调:记录护盾吸收事件,触发闪烁。
     * 由 BodyRuleContext 在 mana_shield 效果执行后调用。
     */
    public static void onAbsorb(UUID playerUuid, float absorbed, float manaRatio) {
        ShieldState state = SHIELD_STATES.computeIfAbsent(playerUuid, k -> new ShieldState());
        state.intensity = Math.max(state.intensity, Math.min(1.0F, manaRatio * 1.5F));
        state.flashTicks = FLASH_TICKS;
        state.lastAbsorbed = absorbed;
    }

    /** 每 tick 衰减护盾强度和闪烁计时。由 ClientEventHandler 调用。 */
    public static void tick() {
        SHIELD_STATES.values().removeIf(s -> {
            if (s.flashTicks > 0) {
                s.flashTicks--;
            }
            if (s.intensity > 0) {
                s.intensity -= 0.005F;  // 缓慢衰减
            }
            // 强度极低且不在闪烁时移除
            return s.intensity < 0.01F && s.flashTicks <= 0;
        });
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
        ShieldState state = SHIELD_STATES.get(player.getUUID());
        if (state == null || (state.intensity < 0.01F && state.flashTicks <= 0)) {
            return;
        }

        // 第一人称不渲染(挡视野)
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player && mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        float intensity = state.intensity;
        boolean flashing = state.flashTicks > 0;
        float flashAlpha = flashing ? (float) state.flashTicks / FLASH_TICKS : 0.0F;

        poseStack.pushPose();
        // 定位到玩家脚部
        getParentModel().body.translateAndRotate(poseStack);
        // 偏移到玩家中心脚下
        poseStack.translate(0.0, -0.75, 0.0);

        Matrix4f matrix = poseStack.last().pose();
        Vec3 cameraPos = mc.getEntityRenderDispatcher().camera.getPosition();
        Vector3f localCamera = new Vector3f(
                (float) (cameraPos.x - player.getX()),
                (float) (cameraPos.y - player.getY()),
                (float) (cameraPos.z - player.getZ()));

        // === 内层:发光穹顶(ADDITIVE) ===
        VertexConsumer glowConsumer = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        renderDome(matrix, glowConsumer, localCamera, intensity, 0.0F,
                R, G, B, 0.3F * intensity);

        // === 外层:六边形网格(TRANSLUCENT) ===
        VertexConsumer meshConsumer = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_TRANSLUCENT);
        renderDomeMesh(matrix, meshConsumer, localCamera, intensity, flashAlpha,
                R, G, B, FLASH_R, FLASH_G, FLASH_B);

        // === 闪烁层:闪白覆盖 ===
        if (flashing) {
            VertexConsumer flashConsumer = buffer.getBuffer(RenderType.lightning());
            renderDome(matrix, flashConsumer, localCamera, flashAlpha, 0.02F,
                    FLASH_R, FLASH_G, FLASH_B, flashAlpha * 0.5F);
        }

        poseStack.popPose();
    }

    /** 渲染穹顶(半透明弧面)。 */
    private void renderDome(Matrix4f matrix, VertexConsumer consumer, Vector3f localCamera,
                            float alpha, float radiusOffset,
                            float r, float g, float b, float finalAlpha) {
        float radius = SHIELD_RADIUS + radiusOffset;
        for (int ring = 0; ring < DOME_RINGS; ring++) {
            float v = (ring + 1.0F) / (DOME_RINGS + 1.0F);  // 0..1,底部密集
            float ringRadius = radius * (float) Math.sin(v * Math.PI);
            float ringHeight = SHIELD_HEIGHT * v;
            float ringAlpha = finalAlpha * (1.0F - v * 0.5F);  // 顶部淡出

            for (int seg = 0; seg < DOME_SEGMENTS; seg++) {
                float t0 = (float) seg / DOME_SEGMENTS;
                float t1 = (float) (seg + 1) / DOME_SEGMENTS;
                float angle0 = t0 * 2.0F * (float) Math.PI;
                float angle1 = t1 * 2.0F * (float) Math.PI;
                float x0 = ringRadius * (float) Math.cos(angle0);
                float z0 = ringRadius * (float) Math.sin(angle0);
                float x1 = ringRadius * (float) Math.cos(angle1);
                float z1 = ringRadius * (float) Math.sin(angle1);

                // 上下两圈形成四边形
                float nextRingRadius = radius * (float) Math.sin((v + 1.0F / (DOME_RINGS + 1.0F)) * Math.PI);
                float nextRingHeight = SHIELD_HEIGHT * (v + 1.0F / (DOME_RINGS + 1.0F));
                float nx0 = nextRingRadius * (float) Math.cos(angle0);
                float nz0 = nextRingRadius * (float) Math.sin(angle0);
                float nx1 = nextRingRadius * (float) Math.cos(angle1);
                float nz1 = nextRingRadius * (float) Math.sin(angle1);

                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x0, ringHeight, z0, r, g, b, ringAlpha);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, x1, ringHeight, z1, r, g, b, ringAlpha);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, nx1, nextRingHeight, nz1, r, g, b, ringAlpha * 0.7F);
                EnergyVfxPrimitives.coloredVertex(matrix, consumer, nx0, nextRingHeight, nz0, r, g, b, ringAlpha * 0.7F);
            }
        }
    }

    /** 渲染六边形网格线(外层)。 */
    private void renderDomeMesh(Matrix4f matrix, VertexConsumer consumer, Vector3f localCamera,
                                float intensity, float flashAlpha,
                                float r, float g, float b,
                                float flashR, float flashG, float flashB) {
        float radius = SHIELD_RADIUS + 0.05F;
        float meshAlpha = 0.2F * intensity;

        // 水平环线
        for (int ring = 0; ring < DOME_RINGS; ring++) {
            float v = (ring + 1.0F) / (DOME_RINGS + 1.0F);
            float ringRadius = radius * (float) Math.sin(v * Math.PI);
            float ringHeight = SHIELD_HEIGHT * v;

            for (int seg = 0; seg < DOME_SEGMENTS; seg++) {
                float t0 = (float) seg / DOME_SEGMENTS;
                float t1 = (float) (seg + 1) / DOME_SEGMENTS;
                float angle0 = t0 * 2.0F * (float) Math.PI;
                float angle1 = t1 * 2.0F * (float) Math.PI;
                float x0 = ringRadius * (float) Math.cos(angle0);
                float z0 = ringRadius * (float) Math.sin(angle0);
                float x1 = ringRadius * (float) Math.cos(angle1);
                float z1 = ringRadius * (float) Math.sin(angle1);

                float lineAlpha = (seg % 2 == 0) ? meshAlpha : meshAlpha * 0.5F;
                if (flashAlpha > 0) {
                    EnergyVfxPrimitives.flatSegment(matrix, consumer,
                            x0, ringHeight, z0, x1, ringHeight, z1,
                            EnergyVfxPrimitives.rgb(flashR, flashG, flashB),
                            flashAlpha * 0.8F, 0.03F);
                } else {
                    EnergyVfxPrimitives.flatSegment(matrix, consumer,
                            x0, ringHeight, z0, x1, ringHeight, z1,
                            EnergyVfxPrimitives.rgb(r, g, b),
                            lineAlpha, 0.02F);
                }
            }
        }

        // 纵向经线
        for (int seg = 0; seg < DOME_SEGMENTS; seg += 2) {
            float angle = (float) seg / DOME_SEGMENTS * 2.0F * (float) Math.PI;
            float prevX = 0, prevZ = 0, prevY = 0;
            boolean first = true;
            for (int ring = 0; ring <= DOME_RINGS; ring++) {
                float v = (ring + 1.0F) / (DOME_RINGS + 1.0F);
                float ringRadius = radius * (float) Math.sin(v * Math.PI);
                float ringHeight = SHIELD_HEIGHT * v;
                float x = ringRadius * (float) Math.cos(angle);
                float z = ringRadius * (float) Math.sin(angle);
                if (!first) {
                    if (flashAlpha > 0) {
                        EnergyVfxPrimitives.flatSegment(matrix, consumer,
                                prevX, prevY, prevZ, x, ringHeight, z,
                                EnergyVfxPrimitives.rgb(flashR, flashG, flashB),
                                flashAlpha * 0.6F, 0.02F);
                    } else {
                        EnergyVfxPrimitives.flatSegment(matrix, consumer,
                                prevX, prevY, prevZ, x, ringHeight, z,
                                EnergyVfxPrimitives.rgb(r, g, b),
                                meshAlpha * 0.5F, 0.015F);
                    }
                }
                prevX = x; prevZ = z; prevY = ringHeight;
                first = false;
            }
        }
    }

    private static class ShieldState {
        float intensity = 0.0F;       // 0..1,护盾可见度
        int flashTicks = 0;            // 受击闪烁剩余 tick
        float lastAbsorbed = 0.0F;     // 最近一次吸收量(用于音效/浮字)
    }
}