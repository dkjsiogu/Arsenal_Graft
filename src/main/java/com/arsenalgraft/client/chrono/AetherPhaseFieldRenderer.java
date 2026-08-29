package com.arsenalgraft.client.chrono;

import com.arsenalgraft.chrono.AetherPhaseSubjectiveTime;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * 以太相时间缓滞领域——世界内视觉。
 *
 * <p>三层结构:</p>
 * <ol>
 *   <li><b>穹顶</b>:经纬线球壳,把"领域"画成一个体积而不是地上一个圈。纬线越靠近
 *       中心越亮,直观对应场强 1/(1+kd²) 的衰减。</li>
 *   <li><b>钟盘</b>:地面一圈 12 刻度 + 一根扫描指针。指针转速按<b>本地参考系</b>取——
 *       主人看到自己的指针正常转、别人被冻住;被罩住的人看到指针飞转。</li>
 *   <li><b>实体残影</b>(核心):沿实体运动方向排布若干半透明轮廓。方向按参考系取反——
 *       主人看到残影<b>滞后</b>在实体身后(它们卡在过去),被罩住的人看到残影<b>超前</b>
 *       在前方(世界跑在自己前面)。同一套代码,两种读法。</li>
 * </ol>
 *
 * <p>换算依据见 {@link AetherPhaseSubjectiveTime}。</p>
 */
@EventBusSubscriber(modid = "arsenalgraft", value = Dist.CLIENT)
public final class AetherPhaseFieldRenderer {

    /**
     * 几何诊断开关:{@code -Darsenalgraft.aetherPhaseDiag=true} 时每 40 tick 打印一次
     * 领域中心/半径/玩家坐标/眼高。
     *
     * <p>保留而不是删掉:调这类大尺度世界内特效时,"看不见"有两类完全不同的原因——
     * 渲染没发生,或者发生了但不在视野/被地形挡住。靠改参数试错分不开这两者
     * (本效果为此空转了三轮);一行坐标就能定位到底是几何错了还是构图错了。</p>
     */
    private static final boolean DIAG = Boolean.getBoolean("arsenalgraft.aetherPhaseDiag");

    private static final int GLOW = 0xFF7FE3FF;
    private static final int GLOW_DEEP = 0xFF2E6E86;

    /** 每个实体最多画几个残影。再多只是糊,且逐实体成本线性上升。 */
    private static final int MAX_GHOSTS = 4;
    /** 残影参与渲染的最小观感强度,低于此不画(避免边缘处一堆几乎不可见的框)。 */
    private static final double GHOST_MIN_INTENSITY = 0.08;
    /** 单帧最多处理的实体数,防止实体密集时拖帧。 */
    private static final int MAX_ENTITIES = 48;
    /**
     * 穹顶的垂直压扁系数。
     *
     * <p>取 0.85 而不是 1.0(正球)或 0.55:压到 0.55 时纬线环全落在视平线附近,而领域中心
     * 就是玩家脚下——一个与眼睛等高的水平圆环投影出来就是横贯屏幕的一条直线,读不出体积。
     * 0.85 让纬线明显张开在头顶上方,同时仍比正球扁一点,不至于堆成漏斗。</p>
     */
    private static final float DOME_SQUASH = 0.85F;
    /**
     * 穹顶/钟盘的线宽。
     *
     * <p>这些是半径 8 格、视距 8~16 格的大结构,不能沿用近距离特效那套 0.02~0.05 的线宽——
     * 实机第三轮里整个穹顶只剩一两个像素宽的淡线,几乎看不见。按视距放大约 2.5 倍后
     * 才有"结构"的分量。</p>
     */
    private static final float EQUATOR_WIDTH = 0.13F;
    private static final float LAT_WIDTH = 0.085F;
    private static final float MERIDIAN_WIDTH = 0.075F;
    private static final float DIAL_WIDTH = 0.09F;

    private AetherPhaseFieldRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || AetherPhaseClientField.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        PoseStack poseStack = event.getPoseStack();
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float ticks = mc.player.tickCount + partial;

        AetherPhaseClientField.LocalFrame local = AetherPhaseClientField.localFrame();

        poseStack.pushPose();
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        Matrix4f matrix = poseStack.last().pose();
        for (AetherPhaseClientField.FieldEntry field : AetherPhaseClientField.fields()) {
            // 领域中心取**领域主人实体的实时插值位置**,而不是同步包里的坐标。
            // 包每 10 tick 才广播一次,直接用包里的坐标会让整个穹顶滞后最多半秒——
            // 实机表现就是"特效不在玩家脚下"。客户端本来就有这个实体,直接问它即可。
            Vec3 live = liveCenter(mc, field, partial);
            if (DIAG && mc.player.tickCount % 40 == 0) {
                com.arsenalgraft.ArsenalGraft.LOGGER.info(
                        "[aetherDiag] frame={} center={} r={} playerPos={} eyeY={}",
                        local.frame(), field.center(), field.radius(),
                        mc.player.position(), mc.player.getEyeY());
            }
            renderDome(matrix, consumer, live, (float) field.radius(), ticks, local);
            renderClockFace(matrix, consumer, live, (float) field.radius(), ticks, local);
        }
        renderEntityGhosts(matrix, consumer, mc.level, partial, local);
        poseStack.popPose();
        buffer.endBatch(RenderType.lightning());
    }

    /**
     * 穹顶:纬线环 + 经线弧,构成一个可读的球壳边界。
     *
     * <p>纬线间距按 cos 分布(球面等角切分),所以赤道稀、极点密,视觉上自然收口。
     * 垂直方向压扁到 {@link #DOME_SQUASH}——实机验收发现正球在第一人称下会在头顶
     * 堆成一个漏斗,压扁成穹丘才读得出"罩住地面这一片"。</p>
     */
    private static void renderDome(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                   float radius, float ticks, AetherPhaseClientField.LocalFrame local) {
        var glow = EnergyVfxPrimitives.argb(GLOW);
        var deep = EnergyVfxPrimitives.argb(GLOW_DEEP);
        // 参考系决定穹顶的呼吸速度:主人看到近乎静止的壳,被罩住的人看到它急促搏动。
        float breath = (float) breathRate(local);
        float pulse = 0.72F + 0.28F * (float) Math.sin(ticks * 0.05F * breath);
        // 赤道环贴地(而不是抬到胸高)。按视角几何算:眼高 1.62,环在 8 格外——
        // 贴地时位于水平线下 11.6°,清楚地落在视野中下部;抬到 1.1 格则只剩 3.7°,
        // 正好压在地平线上糊成一条线。埋进地形的问题靠"半径内地面较平"解决,不靠抬高。
        Vec3 base = center.add(0.0, 0.15, 0.0);

        final int lats = 4;
        final int segs = 24;
        for (int i = 1; i <= lats; i++) {
            // theta 从赤道(0)向上到接近极点,cos 给出该纬度的水平半径。
            double theta = (Math.PI * 0.5) * i / (lats + 1.0);
            float ringRadius = radius * (float) Math.cos(theta);
            float dy = radius * (float) Math.sin(theta) * DOME_SQUASH;
            float alpha = (0.22F + 0.26F * (1.0F - (float) i / lats)) * pulse;
            ring(matrix, consumer, base.add(0, dy, 0), ringRadius, segs, glow, alpha, LAT_WIDTH);
        }
        // 赤道环最粗最亮:这是"领域边界在哪"的主读线,必须一眼看到。
        ring(matrix, consumer, base, radius, segs, glow, 0.62F * pulse, EQUATOR_WIDTH);
        ring(matrix, consumer, base.add(0, 0.06, 0), radius * 0.97F, segs, deep, 0.34F * pulse, EQUATOR_WIDTH * 0.6F);

        // 经线弧:八条,从赤道爬到顶点,把穹顶的体积立起来。
        for (int m = 0; m < 8; m++) {
            double az = Math.PI * m / 8.0;
            double cx = Math.cos(az);
            double cz = Math.sin(az);
            Vec3 prev = null;
            for (int i = 0; i <= 10; i++) {
                double t = (Math.PI * 0.5) * i / 10.0;
                Vec3 cur = base.add(cx * radius * Math.cos(t),
                        radius * Math.sin(t) * DOME_SQUASH,
                        cz * radius * Math.cos(t));
                if (prev != null) {
                    doubleSided(matrix, consumer, prev, cur, deep, 0.34F * pulse, MERIDIAN_WIDTH);
                }
                prev = cur;
            }
        }
    }

    /**
     * 钟盘:地面刻度环 + 扫描指针。指针转速直接编码本地参考系的时间流速。
     */
    private static void renderClockFace(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                        float radius, float ticks,
                                        AetherPhaseClientField.LocalFrame local) {
        var glow = EnergyVfxPrimitives.argb(GLOW);
        // 抬高 0.12:再低会与地面方块顶面 z-fighting,环会一闪一闪。
        Vec3 plate = center.add(0.0, 0.12, 0.0);
        // 半径取 0.28 而不是 0.55:钟盘要在低头时进画面。0.55(4.4 格)时环的近边在
        // 水平线下仅 20°,俯视 40~55° 会整个滑出画面上沿——第五轮"钟盘不见了"就是这个,
        // 不是没画。0.28(2.2 格)时近边约 36°,稳稳落在俯视视野里。
        float dial = radius * 0.38F;
        ring(matrix, consumer, plate, dial, 24, glow, 0.60F, DIAL_WIDTH);

        // 12 刻度,正点位加长。
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2.0 * i / 12.0;
            float inner = dial - (i % 3 == 0 ? 0.75F : 0.38F);
            Vec3 p0 = plate.add(Math.cos(a) * inner, 0, Math.sin(a) * inner);
            Vec3 p1 = plate.add(Math.cos(a) * dial, 0, Math.sin(a) * dial);
            doubleSided(matrix, consumer, p0, p1, glow,
                    i % 3 == 0 ? 0.58F : 0.34F, DIAL_WIDTH);
        }

        // 指针:OBSERVER 看到它几乎不动(世界被冻住),SUBJECT 看到它飞转(世界在赶路)。
        double sweep = ticks * 0.02 * sweepRate(local);
        Vec3 hand = plate.add(Math.cos(sweep) * dial * 0.92, 0, Math.sin(sweep) * dial * 0.92);
        doubleSided(matrix, consumer, plate, hand, glow, 0.70F, DIAL_WIDTH * 1.4F);
        EnergyVfxPrimitives.spark(matrix, consumer, plate.add(0, 0.02, 0), glow, 0.6F, 0.18F);
    }

    /**
     * 实体残影——本效果的核心读点。
     *
     * <p>取实体本 tick 的位移作为速度向量,沿它排布 N 个逐级淡出的轮廓框:</p>
     * <ul>
     *   <li>OBSERVER(主人):残影排在<b>身后</b>,像被拖长的尾迹——"它还卡在刚才"。</li>
     *   <li>SUBJECT(被罩住):残影排在<b>前方</b>,像超前的预兆——"它已经跑到那儿了"。</li>
     * </ul>
     * 残影间距按表观速率放大,所以越靠近场心、时间差越大,残影拉得越开。
     */
    private static void renderEntityGhosts(Matrix4f matrix, VertexConsumer consumer, ClientLevel level,
                                           float partial, AetherPhaseClientField.LocalFrame local) {
        if (!local.active()) {
            return;
        }
        // 参考系决定残影朝向:主人看到过去(-1),被罩住的人看到未来(+1)。
        double direction = local.frame() == AetherPhaseClientField.Frame.OBSERVER ? -1.0 : 1.0;
        double spread = local.frame() == AetherPhaseClientField.Frame.OBSERVER
                ? 1.0
                : AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale()) * 0.35;

        var glow = EnergyVfxPrimitives.argb(GLOW);
        int handled = 0;
        for (Entity entity : level.entitiesForRendering()) {
            if (handled >= MAX_ENTITIES) {
                break;
            }
            if (entity == null || entity.isRemoved() || entity == Minecraft.getInstance().player) {
                continue;
            }
            double scale = AetherPhaseClientField.renderScaleFor(entity);
            if (scale >= 1.0) {
                continue;
            }
            // 残影强度：主人按"这东西慢了多少"，被罩住的人按"世界快了多少"取。
            double intensity = local.frame() == AetherPhaseClientField.Frame.OBSERVER
                    ? AetherPhaseSubjectiveTime.observerIntensity(scale)
                    : local.intensity();
            if (intensity < GHOST_MIN_INTENSITY) {
                continue;
            }
            handled++;

            Vec3 pos = entity.getPosition(partial);
            Vec3 step = new Vec3(entity.getX() - entity.xOld,
                    entity.getY() - entity.yOld,
                    entity.getZ() - entity.zOld);
            double speed = step.length();
            AABB box = entity.getBoundingBox();
            double w = Math.max(0.25, (box.getXsize() + box.getZsize()) * 0.25);
            double h = Math.max(0.4, box.getYsize());

            if (speed < 1.0E-4) {
                // 静止实体没有方向可拖,改画一个"被钉住"的地面标记。
                anchorMark(matrix, consumer, pos, w, glow, (float) (intensity * 0.5));
                continue;
            }
            Vec3 dir = step.normalize();
            for (int i = 1; i <= MAX_GHOSTS; i++) {
                double t = (double) i / MAX_GHOSTS;
                double offset = speed * spread * i * 2.2 * direction;
                Vec3 gp = pos.add(dir.scale(offset));
                float alpha = (float) (intensity * 0.42 * (1.0 - t * 0.75));
                if (alpha <= 0.01F) {
                    continue;
                }
                ghostSilhouette(matrix, consumer, gp, w, h, glow, alpha);
            }
        }
    }

    /** 残影轮廓:四条竖边 + 顶底两个方框,足够读出"这是个实体的复制"。 */
    private static void ghostSilhouette(Matrix4f matrix, VertexConsumer consumer, Vec3 pos,
                                        double w, double h, EnergyVfxPrimitives.GlowColor color, float alpha) {
        double y0 = pos.y;
        double y1 = pos.y + h;
        double[][] corners = {{-w, -w}, {w, -w}, {w, w}, {-w, w}};
        for (int i = 0; i < 4; i++) {
            double[] c = corners[i];
            double[] n = corners[(i + 1) % 4];
            Vec3 a0 = new Vec3(pos.x + c[0], y0, pos.z + c[1]);
            Vec3 a1 = new Vec3(pos.x + c[0], y1, pos.z + c[1]);
            Vec3 b0 = new Vec3(pos.x + n[0], y0, pos.z + n[1]);
            Vec3 b1 = new Vec3(pos.x + n[0], y1, pos.z + n[1]);
            EnergyVfxPrimitives.flatSegment(matrix, consumer, a0, b0, color, alpha, 0.022F);
            EnergyVfxPrimitives.flatSegment(matrix, consumer, a1, b1, color, alpha, 0.022F);
            EnergyVfxPrimitives.crossSegment(matrix, consumer,
                    (float) a0.x, (float) a0.y, (float) a0.z,
                    (float) a1.x, (float) a1.y, (float) a1.z, color, alpha * 0.8F, 0.018F);
        }
    }

    /** 静止实体的"被时间钉住"标记:脚下十字 + 一点光。 */
    private static void anchorMark(Matrix4f matrix, VertexConsumer consumer, Vec3 pos,
                                   double w, EnergyVfxPrimitives.GlowColor color, float alpha) {
        double r = w * 1.6;
        Vec3 y = pos.add(0, 0.05, 0);
        EnergyVfxPrimitives.flatSegment(matrix, consumer,
                y.add(-r, 0, 0), y.add(r, 0, 0), color, alpha, 0.028F);
        EnergyVfxPrimitives.flatSegment(matrix, consumer,
                y.add(0, 0, -r), y.add(0, 0, r), color, alpha, 0.028F);
        EnergyVfxPrimitives.spark(matrix, consumer, y, color, alpha, 0.10F);
    }

    /**
     * 水平圆环(双面)。
     *
     * <p>两个必须的细节,都是实机验收里踩出来的:</p>
     * <ol>
     *   <li>用 {@link EnergyVfxPrimitives#crossSegment} 而不是 {@code flatSegment}:后者生成的
     *       四边形完全躺在 XZ 平面内,水平环从平视角度看是零厚度的边。</li>
     *   <li><b>每段正反各发一次</b>:{@code RenderType.lightning()} 没有 {@code NO_CULL},
     *       默认开启背面剔除,而 {@code emitSegmentQuad} 每段只发一个固定绕序的四边形。
     *       领域中心就是玩家脚下,玩家<b>永远从内侧看这些环</b>——只发一遍的话看到的全是
     *       背面,整个穹顶和钟盘会彻底消失。反向再发一次即等价于双面。</li>
     * </ol>
     */
    private static void ring(Matrix4f matrix, VertexConsumer consumer, Vec3 center, float radius,
                             int segments, EnergyVfxPrimitives.GlowColor color, float alpha, float width) {
        if (radius <= 0.01F || alpha <= 0.005F) {
            return;
        }
        Vec3 prev = center.add(radius, 0.0, 0.0);
        for (int i = 1; i <= segments; i++) {
            double a = Math.PI * 2.0 * i / segments;
            Vec3 cur = center.add(Math.cos(a) * radius, 0.0, Math.sin(a) * radius);
            doubleSided(matrix, consumer, prev, cur, color, alpha, width);
            prev = cur;
        }
    }

    /** 正反各发一次,抵消 {@code RenderType.lightning()} 的背面剔除。 */
    private static void doubleSided(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                    EnergyVfxPrimitives.GlowColor color, float alpha, float width) {
        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                (float) a.x, (float) a.y, (float) a.z,
                (float) b.x, (float) b.y, (float) b.z, color, alpha, width);
        EnergyVfxPrimitives.crossSegment(matrix, consumer,
                (float) b.x, (float) b.y, (float) b.z,
                (float) a.x, (float) a.y, (float) a.z, color, alpha, width);
    }

    /** 穹顶呼吸速率:主人看到近乎静止,被罩住的人看到急促搏动。 */
    private static double breathRate(AetherPhaseClientField.LocalFrame local) {
        return switch (local.frame()) {
            case OBSERVER -> 0.35;
            case SUBJECT -> AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale());
            case NONE -> 1.0;
        };
    }

    /** 钟盘指针转速,同上但幅度更大——指针是最直白的"时间流速"读数。 */
    private static double sweepRate(AetherPhaseClientField.LocalFrame local) {
        return switch (local.frame()) {
            case OBSERVER -> 0.15;
            case SUBJECT -> AetherPhaseSubjectiveTime.apparentWorldSpeed(local.timeScale()) * 1.5;
            case NONE -> 1.0;
        };
    }

    /**
     * 领域中心的实时位置:优先用主人实体的插值坐标,拿不到实体时回退到同步包坐标。
     *
     * <p>同步包按 10 tick 节流,只用它的坐标会让穹顶滞后最多 0.5 秒。而主人实体本来就在
     * 客户端世界里、且有插值,直接读它就能做到逐帧跟随。包里的坐标仍然有用——
     * 主人跑出视野被移除实体时,它是唯一的回退。</p>
     */
    private static Vec3 liveCenter(Minecraft mc, AetherPhaseClientField.FieldEntry field, float partial) {
        if (mc.level != null) {
            Entity owner = mc.level.getEntity(field.playerId());
            if (owner != null) {
                return owner.getPosition(partial);
            }
        }
        return field.center();
    }

}
